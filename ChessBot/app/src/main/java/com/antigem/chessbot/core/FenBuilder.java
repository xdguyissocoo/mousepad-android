package com.antigem.chessbot.core;

/** Screen grid -> chess board -> FEN, validation and coordinate mapping helpers. */
public final class FenBuilder {
    private FenBuilder() {}

    /** Converts the 8x8 screen-perspective grid into real chess coordinates (row 0 = rank 8, col 0 = file a). */
    public static char[][] toChessGrid(char[][] screenGrid, boolean bottomIsWhite) {
        char[][] b = new char[8][8];
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                b[r][c] = bottomIsWhite ? screenGrid[r][c] : screenGrid[7 - r][7 - c];
            }
        }
        return b;
    }

    public static String buildFen(char[][] chessGrid, boolean whiteToMove) {
        StringBuilder sb = new StringBuilder();
        for (int r = 0; r < 8; r++) {
            int run = 0;
            for (int c = 0; c < 8; c++) {
                char ch = chessGrid[r][c];
                if (ch == 0) ch = '.';
                if (ch == '.') { run++; continue; }
                if (run > 0) { sb.append(run); run = 0; }
                sb.append(ch);
            }
            if (run > 0) sb.append(run);
            if (r < 7) sb.append('/');
        }
        sb.append(' ').append(whiteToMove ? 'w' : 'b');
        sb.append(' ').append(castlingRights(chessGrid));
        sb.append(" - 0 1");
        return sb.toString();
    }

    /**
     * Castling rights from piece placement alone (the usual heuristic for a
     * stateless screen reader): rights exist while king and rook still sit on
     * their original squares.
     */
    public static String castlingRights(char[][] b) {
        StringBuilder sb = new StringBuilder();
        if (b[7][4] == 'K') {
            if (b[7][7] == 'R') sb.append('K');
            if (b[7][0] == 'R') sb.append('Q');
        }
        if (b[0][4] == 'k') {
            if (b[0][7] == 'r') sb.append('k');
            if (b[0][0] == 'r') sb.append('q');
        }
        return sb.length() == 0 ? "-" : sb.toString();
    }

    /** Generic placement sanity check; detailed legality is checked with the chess library. */
    public static String placementError(char[][] b) {
        int wk = 0, bk = 0, wp = 0, bp = 0, wAll = 0, bAll = 0;
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                char ch = b[r][c];
                if (ch == 0 || ch == '.') continue;
                boolean white = Character.isUpperCase(ch);
                char lo = Character.toLowerCase(ch);
                if (white) wAll++; else bAll++;
                if (lo == 'k') { if (white) wk++; else bk++; }
                else if (lo == 'p') {
                    if (r == 0 || r == 7) return (white ? "White" : "Black") + " pawn on the back rank";
                    if (white) wp++; else bp++;
                } else if ("nbrq".indexOf(lo) < 0) {
                    return "Unknown piece on the board";
                }
            }
        }
        if (wk != 1 || bk != 1) return "Found " + wk + " white king(s) and " + bk + " black king(s)";
        if (wp > 8 || bp > 8) return "Too many pawns";
        if (wAll > 16 || bAll > 16) return "Too many pieces";
        // Kings may never stand next to each other.
        int wr = -1, wc = -1, br = -1, bc = -1;
        for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) {
            if (b[r][c] == 'K') { wr = r; wc = c; }
            else if (b[r][c] == 'k') { br = r; bc = c; }
        }
        if (Math.abs(wr - br) <= 1 && Math.abs(wc - bc) <= 1) return "Kings are next to each other";
        return null;
    }

    /** Maps a screen square (row, col from top-left) to algebra like "e4". */
    public static String algebra(int screenRow, int screenCol, boolean bottomIsWhite) {
        int file = bottomIsWhite ? screenCol : 7 - screenCol;
        int rank = bottomIsWhite ? 8 - screenRow : screenRow + 1;
        return "" + (char) ('a' + file) + rank;
    }

    public static int[] screenSquare(String square, boolean bottomIsWhite) {
        int file = square.charAt(0) - 'a';
        int rank = square.charAt(1) - '0';
        int col = bottomIsWhite ? file : 7 - file;
        int row = bottomIsWhite ? 8 - rank : rank - 1;
        return new int[]{row, col};
    }
}
