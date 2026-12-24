package com.antigem.chessbot.core;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.Piece;
import com.github.bhlangonijr.chesslib.Side;
import com.github.bhlangonijr.chesslib.Square;
import com.github.bhlangonijr.chesslib.move.Move;
import com.github.bhlangonijr.chesslib.move.MoveList;

import java.util.List;

/** Chess legality, SAN generation and PV formatting, backed by the chesslib library. */
public final class ChessRules {
    private ChessRules() {}

    /** Exposes MoveList's protected SAN encoder. */
    private static final class San extends MoveList {
        static String of(Board board, Move move) {
            try {
                return encodeToSan(board, move);
            } catch (Throwable t) {
                return move.getFrom() + "" + move.getTo();
            }
        }
    }

    /**
     * chesslib's encodeToSan performs the move on the board to disambiguate it
     * and does not undo it, so always encode against a throwaway copy.
     */
    private static String sanOf(Board board, Move move) {
        Board copy = new Board();
        copy.loadFromFen(board.getFen());
        return San.of(copy, move);
    }

    public static final class PositionStatus {
        public boolean valid;
        public String error;
        public boolean checkmate;
        public boolean stalemate;
        public boolean draw;
        public boolean inCheck;
        public String gameOverText;
    }

    public static PositionStatus validate(String fen, boolean whiteToMove) {
        PositionStatus s = new PositionStatus();
        try {
            Board board = new Board();
            board.loadFromFen(fen);
            Side stm = whiteToMove ? Side.WHITE : Side.BLACK;
            board.setSideToMove(stm);
            s.inCheck = board.isKingAttacked();

            // If the side that is NOT to move is in check, the position cannot be
            // reached with this side to move (usually the user tapped on the
            // opponent's turn, or one piece was misread).
            board.setSideToMove(stm.flip());
            boolean otherInCheck = board.isKingAttacked();
            board.setSideToMove(stm);
            if (otherInCheck && s.inCheck) {
                s.valid = false;
                s.error = "Both kings are in check — I misread the board. Show the starting position again to re-learn, or try once more.";
                return s;
            }
            if (otherInCheck) {
                s.valid = false;
                s.error = "Your opponent's king is in check, so it is probably their turn. Wait for them to move, then tap ♞.";
                return s;
            }

            List<Move> legal = board.legalMoves();
            if (legal.isEmpty()) {
                if (s.inCheck) {
                    s.checkmate = true;
                    s.gameOverText = (whiteToMove ? "White" : "Black") + " is checkmated";
                } else {
                    s.stalemate = true;
                    s.gameOverText = "Stalemate — the game is drawn";
                }
                s.valid = true;
                return s;
            }
            // Draw by insufficient material / 50-move / repetition is not tracked here.
            s.valid = true;
            return s;
        } catch (Throwable t) {
            s.valid = false;
            s.error = "That board position is not legal chess (" + shortMsg(t) + ").";
            return s;
        }
    }

    /** Turns Stockfish's raw output into a user-facing MoveInfo. Returns null if the move is not legal. */
    public static MoveInfo decodeBestMove(String fen, boolean whiteToMove, String uci, boolean mate,
                                          int mateIn, int cp, int depth, String pvUci, long thinkMs) {
        if (uci == null || uci.length() < 4) return null;
        try {
            Board board = new Board();
            board.loadFromFen(fen);
            Side side = whiteToMove ? Side.WHITE : Side.BLACK;
            board.setSideToMove(side);
            Move best = null;
            for (Move m : board.legalMoves()) {
                if (m.toString().equals(uci)) { best = m; break; }
            }
            if (best == null) return null;

            MoveInfo info = new MoveInfo();
            info.fen = fen;
            info.uci = uci;
            info.from = best.getFrom().toString().toLowerCase();
            info.to = best.getTo().toString().toLowerCase();
            info.promotion = best.getPromotion() == null || best.getPromotion() == Piece.NONE
                    ? "" : best.getPromotion().getFenSymbol().toLowerCase();
            info.san = sanOf(board, best);
            info.mate = mate;
            info.mateIn = mateIn;
            info.cp = cp;
            info.depth = depth;
            info.thinkMs = thinkMs;
            info.userIsWhite = whiteToMove;
            info.pvUci = pvUci == null ? "" : pvUci;
            info.scoreText = formatScore(mate, mateIn, cp);
            info.pvSan = formatPv(fen, whiteToMove, pvUci, 6);
            return info;
        } catch (Throwable t) {
            return null;
        }
    }

    public static String formatPv(String fen, boolean whiteToMove, String pvUci, int maxPlies) {
        if (pvUci == null || pvUci.trim().isEmpty()) return "";
        try {
            Board board = new Board();
            board.loadFromFen(fen);
            board.setSideToMove(whiteToMove ? Side.WHITE : Side.BLACK);
            String[] parts = pvUci.trim().split("\\s+");
            StringBuilder sb = new StringBuilder();
            int n = 0;
            for (String u : parts) {
                if (n >= maxPlies) break;
                if (u.length() < 4) break;
                Move chosen = null;
                for (Move m : board.legalMoves()) {
                    if (m.toString().equals(u)) { chosen = m; break; }
                }
                if (chosen == null) break;
                String san = sanOf(board, chosen);
                if (sb.length() > 0) sb.append(' ');
                sb.append(san);
                board.doMove(chosen);
                n++;
            }
            return sb.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    /**
     * Tries to fix a handful of misread squares so one bad tile does not ruin the
     * whole analysis. Edits are attempted on the least-certain squares first, in
     * descending order of match cost, and the first legal position is returned.
     */
    public static RepairResult repairScreenGrid(char[][] screenGrid, float[] costs,
                                                boolean bottomIsWhite, boolean whiteToMove) {
        char[][] work = copy(screenGrid);
        RepairResult out = new RepairResult();
        out.status = check(work, bottomIsWhite, whiteToMove);
        if (out.status.valid) {
            out.grid = work;
            out.fen = FenBuilder.buildFen(FenBuilder.toChessGrid(work, bottomIsWhite), whiteToMove);
            return out;
        }
        out.originalError = out.status.error;

        Integer[] order = new Integer[64];
        for (int i = 0; i < 64; i++) order[i] = i;
        final float[] c = costs == null ? new float[64] : costs;
        java.util.Arrays.sort(order, (a, b) -> Float.compare(c[b], c[a]));

        char[] all = new char[]{'.', 'Q', 'R', 'B', 'N', 'P', 'K', 'q', 'r', 'b', 'n', 'p', 'k'};
        float curPen = penalty(out.status, work);
        StringBuilder repairs = new StringBuilder();
        for (int step = 0; step < 3 && curPen > 0; step++) {
            int bestIdx = -1; char bestCh = 0;
            float bestPen = curPen;
            PositionStatus bestStatus = null;
            for (int k = 0; k < 24; k++) {
                int idx = order[k];
                int r = idx / 8, col = idx % 8;
                char old = work[r][col];
                for (char ch : all) {
                    if (ch == old) continue;
                    work[r][col] = ch;
                    PositionStatus st = check(work, bottomIsWhite, whiteToMove);
                    float p = st.valid ? 0f : penalty(st, work);
                    if (p < bestPen) {
                        bestPen = p; bestIdx = idx; bestCh = ch; bestStatus = st;
                        if (st.valid) break;
                    }
                    work[r][col] = old;
                }
                if (bestStatus != null && bestStatus.valid) break;
            }
            if (bestIdx < 0) break;
            int r = bestIdx / 8, col = bestIdx % 8;
            char old = screenGrid[r][col];
            work[r][col] = bestCh;
            if (repairs.length() > 0) repairs.append("; ");
            repairs.append(FenBuilder.algebra(r, col, bottomIsWhite)).append(':')
                    .append(old).append("->").append(bestCh);
            curPen = bestPen;
            out.status = bestStatus;
            if (bestStatus != null && bestStatus.valid) break;
        }
        out.grid = copy(work);
        out.fen = FenBuilder.buildFen(FenBuilder.toChessGrid(work, bottomIsWhite), whiteToMove);
        out.status = check(work, bottomIsWhite, whiteToMove);
        if (out.status.valid && repairs.length() > 0) out.repairs = repairs.toString();
        return out;
    }

    private static float penalty(PositionStatus st, char[][] screen) {
        // Only used when placementError already caught basic issues, or for
        // king counts / back-rank pawns.
        int wk = 0, bk = 0, badPawns = 0, wAll = 0, bAll = 0;
        char[][] b = FenBuilder.toChessGrid(screen, true); // orientation doesn't affect counts
        for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) {
            char ch = b[r][c];
            if (ch == '.' || ch == 0) continue;
            if (Character.isUpperCase(ch)) wAll++; else bAll++;
            char lo = Character.toLowerCase(ch);
            if (lo == 'k') { if (Character.isUpperCase(ch)) wk++; else bk++; }
            else if (lo == 'p' && (r == 0 || r == 7)) badPawns++;
        }
        float p = 40f * (Math.abs(wk - 1) + Math.abs(bk - 1))
                + 16f * badPawns
                + 5f * Math.max(0, wAll - 16) + 5f * Math.max(0, bAll - 16);
        if (p > 0) return p;
        // Placement sane but chesslib rejected it (e.g. impossible check state).
        return st.valid ? 0f : (st.error != null && st.error.contains("both kings") ? 2.5f : 1.5f);
    }

    public static final class RepairResult {
        public char[][] grid;
        public String fen;
        public PositionStatus status;
        public String originalError;
        public String repairs; // non-null when one or more squares were adjusted
    }

    private static char[][] copy(char[][] g) {
        char[][] out = new char[8][8];
        for (int r = 0; r < 8; r++) System.arraycopy(g[r], 0, out[r], 0, 8);
        return out;
    }

    private static PositionStatus check(char[][] screenGrid, boolean bottomIsWhite, boolean whiteToMove) {
        char[][] chess = FenBuilder.toChessGrid(screenGrid, bottomIsWhite);
        String err = FenBuilder.placementError(chess);
        PositionStatus s = new PositionStatus();
        if (err != null) {
            s.valid = false;
            s.error = err;
            return s;
        }
        return validate(FenBuilder.buildFen(chess, whiteToMove), whiteToMove);
    }

    public static String formatScore(boolean mate, int mateIn, int cp) {
        if (mate) {
            int abs = Math.abs(mateIn);
            return (mateIn >= 0 ? "M" : "-M") + abs;
        }
        double pawns = cp / 100.0;
        String sign = pawns > 0 ? "+" : "";
        return sign + String.format(java.util.Locale.US, "%.2f", pawns);
    }

    private static String shortMsg(Throwable t) {
        String m = t.getMessage();
        if (m == null || m.isEmpty()) return t.getClass().getSimpleName();
        int nl = m.indexOf('\n');
        return nl > 0 ? m.substring(0, nl) : m;
    }
}
