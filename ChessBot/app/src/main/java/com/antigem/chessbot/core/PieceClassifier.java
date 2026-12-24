package com.antigem.chessbot.core;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Learns the piece artwork of one board theme from the starting position, then
 * reads any later position by matching each square against those 32 templates.
 *
 * Matching is background-independent: every tile gets a foreground mask and its
 * background colour estimated from the square itself. A template captured on a
 * light square can therefore be compared against a piece standing on a dark (or
 * highlighted) square.
 */
public final class PieceClassifier {
    private static final String MAGIC = "CBAI3";
    private static final float SHAPE_WEIGHT = 1.15f;
    private static final float COLOR_PENALTY = Float.parseFloat(System.getProperty("chessbot.colorpenalty", "0.010"));
    private static final float EMPTY_MASS_FLOOR = 0.060f;
    private static final float LOW_CONF_DIST = 0.62f;

    private static final String[] START_WHITE_BOTTOM = {
            "rnbqkbnr",
            "pppppppp",
            "........",
            "........",
            "........",
            "........",
            "PPPPPPPP",
            "RNBQKBNR"
    };

    public static final class Template {
        public char piece;
        public int parity;       // (row + col) & 1 on the screen where it was captured
        public float bgLum;
        public float colorScore;
        public float[] lum = new float[SquareSampler.NN];
        public float[] mask = new float[SquareSampler.NN];
    }

    public static final class BootstrapResult {
        public final boolean ok;
        public final String reason;
        public final boolean bottomIsWhite;
        BootstrapResult(boolean ok, String reason, boolean bottomIsWhite) {
            this.ok = ok; this.reason = reason; this.bottomIsWhite = bottomIsWhite;
        }
        public static BootstrapResult fail(String why) { return new BootstrapResult(false, why, true); }
        public static BootstrapResult success(boolean bottomWhite) { return new BootstrapResult(true, null, bottomWhite); }
    }

    public static final class Classification {
        public char[][] grid;       // [screen row 0..7 top->bottom][screen col 0..7 left->right]
        public int occupied;
        public int lowConfidence;
        public float avgCost;
        public float maxCost;
        public float[] costs = new float[64];
        public String debug;
    }

    private final List<Template> templates = new ArrayList<>();
    private boolean calibrated = false;
    private boolean bottomIsWhite = true;
    private final float[] whiteDelta = new float[2];
    private final float[] blackDelta = new float[2];
    private float emptyThreshold = EMPTY_MASS_FLOOR;
    // White/black pieces are told apart by the median brightness of their pixels.
    // Piece pixels do not change when a square is highlighted, so this is stable.
    private boolean useColorScore = true;
    private boolean useDeltaFilter = false;
    private float colorThreshold = 40f;

    // scratch buffers (classifier is used from one worker thread only)
    private final float[] synth = new float[SquareSampler.NN];

    public synchronized boolean isCalibrated() { return calibrated; }
    public synchronized boolean isBottomWhite() { return bottomIsWhite; }
    public synchronized int templateCount() { return templates.size(); }
    public synchronized void reset() {
        calibrated = false;
        templates.clear();
    }

    // ------------------------------------------------------------------ calibration

    /**
     * Checks whether the board currently shows the standard starting position.
     * If it does, records all 32 piece tiles as templates and determines which
     * colour is at the bottom of the screen.
     */
    public synchronized BootstrapResult bootstrap(PixelImage img, BoardRect rect) {
        SquareSampler.Tile[] tiles = sampleAll(img, rect);
        if (tiles == null) return BootstrapResult.fail("Board area is too small to read");

        float innerMax = 0, innerSum = 0, outerMin = Float.MAX_VALUE, outerSum = 0;
        int innerN = 0, outerN = 0;
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                float m = tiles[r * 8 + c].fgMass;
                if (r >= 2 && r <= 5) {
                    if (m > innerMax) innerMax = m;
                    innerSum += m; innerN++;
                } else {
                    if (m < outerMin) outerMin = m;
                    outerSum += m; outerN++;
                }
            }
        }
        float innerAvg = innerSum / innerN, outerAvg = outerSum / outerN;

        // A starting position has all 4 outer rows full and all 4 middle rows empty.
        boolean looksStart = innerMax < 0.095f && outerMin > 0.095f
                && outerMin > innerMax * 2.0f + 0.035f
                && innerAvg + 0.06f < outerAvg;
        if (!looksStart) {
            return BootstrapResult.fail(String.format("Not a starting position (empty max %.3f, min piece %.3f)", innerMax, outerMin));
        }

        // Which colour sits at the bottom? White pieces are brighter than their square,
        // black pieces are darker, so compare the average luminance shift of top vs bottom.
        float topDelta = 0, bottomDelta = 0;
        int topN = 0, bottomN = 0;
        for (int r : new int[]{0, 1}) for (int c = 0; c < 8; c++) { topDelta += tiles[r * 8 + c].delta; topN++; }
        for (int r : new int[]{6, 7}) for (int c = 0; c < 8; c++) { bottomDelta += tiles[r * 8 + c].delta; bottomN++; }
        float topAvg = topDelta / topN, bottomAvg = bottomDelta / bottomN;
        boolean whiteAtBottom = bottomAvg > topAvg;

        String[] base = START_WHITE_BOTTOM;
        char[][] labels = new char[8][8];
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                char ch = base[r].charAt(c);
                labels[r][c] = whiteAtBottom ? ch : base[7 - r].charAt(7 - c);
            }
        }

        List<Template> newTemplates = new ArrayList<>();
        float[] wDelta = new float[2]; int[] wN = new int[2];
        float[] bDelta = new float[2]; int[] bN = new int[2];
        float[] wCol = new float[16], bCol = new float[16];
        int wPn = 0, bPn = 0;
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                char piece = labels[r][c];
                if (piece == '.') continue;
                SquareSampler.Tile tile = tiles[r * 8 + c];
                Template tpl = new Template();
                tpl.piece = piece;
                tpl.parity = (r + c) & 1;
                tpl.bgLum = tile.bgLum;
                tpl.colorScore = tile.colorScore;
                System.arraycopy(tile.lum, 0, tpl.lum, 0, SquareSampler.NN);
                System.arraycopy(tile.mask, 0, tpl.mask, 0, SquareSampler.NN);
                newTemplates.add(tpl);
                if (Character.isUpperCase(piece)) {
                    wDelta[tpl.parity] += tile.delta; wN[tpl.parity]++; wCol[wPn++] = tile.colorScore;
                } else {
                    bDelta[tpl.parity] += tile.delta; bN[tpl.parity]++; bCol[bPn++] = tile.colorScore;
                }
            }
        }
        if (newTemplates.size() != 32) return BootstrapResult.fail("Could not find all 32 pieces");
        java.util.Arrays.sort(wCol, 0, wPn);
        java.util.Arrays.sort(bCol, 0, bPn);
        // Only trust the colour rule if the two groups are cleanly separated.
        boolean colClean = wCol[0] > bCol[bPn - 1] + 8f;
        float colThr = (wCol[0] + bCol[bPn - 1]) * 0.5f;

        // Commit temporarily and verify that every piece classifies as itself.
        List<Template> old = new ArrayList<>(templates);
        boolean oldCal = calibrated; boolean oldBottom = bottomIsWhite;
        float oldW0 = whiteDelta[0], oldW1 = whiteDelta[1], oldB0 = blackDelta[0], oldB1 = blackDelta[1];
        float oldEmpty = emptyThreshold;
        float oldColThr = colorThreshold; boolean oldColMode = useColorScore; boolean oldDeltaMode = useDeltaFilter;

        templates.clear();
        templates.addAll(newTemplates);
        for (int p = 0; p < 2; p++) {
            if (wN[p] == 0 || bN[p] == 0) {
                restore(old, oldCal, oldBottom, oldW0, oldW1, oldB0, oldB1, oldEmpty, oldColMode, oldDeltaMode, oldColThr);
                return BootstrapResult.fail("Theme has an unusual piece contrast");
            }
            whiteDelta[p] = wDelta[p] / wN[p];
            blackDelta[p] = bDelta[p] / bN[p];
        }
        emptyThreshold = Math.min(0.105f, Math.max(EMPTY_MASS_FLOOR, innerMax * 1.7f + 0.025f));
        useColorScore = colClean;
        useDeltaFilter = !colClean && whiteDelta[0] > blackDelta[0] + 10f && whiteDelta[1] > blackDelta[1] + 10f;
        colorThreshold = colThr;
        calibrated = true;
        bottomIsWhite = whiteAtBottom;

        int wrong = 0;
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                char expected = labels[r][c];
                char got = '.';
                SquareSampler.Tile tile = tiles[r * 8 + c];
                if (tile.fgMass >= emptyThreshold) {
                    int parity = (r + c) & 1;
                    got = bestMatch(tile, parity, useColorScore ? Boolean.valueOf(tile.colorScore > colorThreshold)
                            : (useDeltaFilter ? Boolean.valueOf(isWhitePiece(tile, parity)) : null), null);
                }
                if (got != expected) {
                    wrong++;
                    if (System.getProperty("chessbot.debug") != null) {
                        System.err.println("selfcheck r" + r + "c" + c + " expected " + expected + " got " + got
                                + " mass=" + tile.fgMass + " delta=" + tile.delta);
                    }
                }
            }
        }
        if (wrong > 2) {
            restore(old, oldCal, oldBottom, oldW0, oldW1, oldB0, oldB1, oldEmpty, oldColMode, oldDeltaMode, oldColThr);
            return BootstrapResult.fail("Theme self-check failed (" + wrong + " squares)");
        }
        return BootstrapResult.success(whiteAtBottom);
    }

    private void restore(List<Template> old, boolean oldCal, boolean oldBottom,
                         float w0, float w1, float b0, float b1, float oldEmpty,
                         boolean oldColMode, boolean oldDeltaMode, float oldColThr) {
        templates.clear(); templates.addAll(old);
        calibrated = oldCal; bottomIsWhite = oldBottom;
        whiteDelta[0] = w0; whiteDelta[1] = w1; blackDelta[0] = b0; blackDelta[1] = b1;
        emptyThreshold = oldEmpty;
        useColorScore = oldColMode;
        useDeltaFilter = oldDeltaMode;
        colorThreshold = oldColThr;
    }

    // ------------------------------------------------------------------ classify

    public synchronized Classification classify(PixelImage img, BoardRect rect) {
        if (!calibrated) return null;
        SquareSampler.Tile[] tiles = sampleAll(img, rect);
        if (tiles == null) return null;
        Classification out = new Classification();
        out.grid = new char[8][8];
        float costSum = 0; int occ = 0; int low = 0; float max = 0;
        boolean debug = System.getProperty("chessbot.debug") != null;
        StringBuilder dbg = debug ? new StringBuilder() : null;

        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                SquareSampler.Tile tile = tiles[r * 8 + c];
                int parity = (r + c) & 1;
                int idx = r * 8 + c;
                float[] scoreOut = new float[2]; // [cost, margin to 2nd best]
                if (tile.fgMass < emptyThreshold) {
                    out.grid[r][c] = '.';
                    out.costs[idx] = 0;
                    if (dbg != null) dbg.append(r).append(c).append("=.(").append(String.format("%.3f", tile.fgMass)).append(") ");
                    continue;
                }
                Boolean wf = useColorScore ? Boolean.valueOf(tile.colorScore > colorThreshold)
                        : (useDeltaFilter ? Boolean.valueOf(isWhitePiece(tile, parity)) : null);
                char piece = bestMatch(tile, parity, wf, scoreOut);
                out.grid[r][c] = piece;
                float cost = scoreOut[0];
                out.costs[idx] = cost;
                costSum += cost; occ++;
                if (cost > max) max = cost;
                if (cost > LOW_CONF_DIST) low++;
                if (dbg != null) {
                    dbg.append(r).append(c).append("=").append(piece).append("(")
                            .append(String.format("%.2f/m%.2f/d%.0f/f%.2f", cost, scoreOut[1], tile.delta, tile.fgMass)).append(") ");
                }
            }
        }
        out.occupied = occ;
        out.lowConfidence = low;
        out.maxCost = max;
        out.avgCost = occ > 0 ? costSum / occ : 0;
        out.debug = dbg == null ? "" : dbg.toString();
        return out;
    }

    private boolean isWhitePiece(SquareSampler.Tile tile, int parity) {
        if (useColorScore) return tile.colorScore > colorThreshold;
        float dw = Math.abs(tile.delta - whiteDelta[parity]);
        float db = Math.abs(tile.delta - blackDelta[parity]);
        return dw <= db;
    }

    /**
     * Returns the best matching piece letter for a tile.
     * scoreOut[0] = match cost, scoreOut[1] = cost gap to the second best candidate.
     */
    private char bestMatch(SquareSampler.Tile tile, int parity, Boolean whiteFilter, float[] scoreOut) {
        char bestPiece = 'P';
        float bestCost = Float.MAX_VALUE;
        float secondCost = Float.MAX_VALUE;
        for (int k = 0; k < templates.size(); k++) {
            Template tpl = templates.get(k);
            if (whiteFilter != null && Character.isUpperCase(tpl.piece) != whiteFilter) continue;
            float cost = templateCost(tile, tpl);
            if (whiteFilter == null && useColorScore) {
                // Soft prior: piece pixels do not change when a square is highlighted,
                // so the colour score helps, but a clean silhouette match wins if the
                // colour clue is ambiguous.
                boolean tplWhite = Character.isUpperCase(tpl.piece);
                float disagree = tplWhite ? (colorThreshold - tile.colorScore) : (tile.colorScore - colorThreshold);
                if (disagree > 0) cost += COLOR_PENALTY * disagree;
            }
            if (cost < bestCost) {
                secondCost = bestCost;
                bestCost = cost;
                bestPiece = tpl.piece;
            } else if (cost < secondCost) {
                secondCost = cost;
            }
        }
        if (scoreOut != null) {
            scoreOut[0] = bestCost;
            scoreOut[1] = secondCost == Float.MAX_VALUE ? 9f : secondCost - bestCost;
        }
        return bestPiece;
    }

    /**
     * Compares a target tile with a template after moving the template onto the
     * target square's background colour. Luminance is then zero-mean/unit-variance
     * normalised (cancels last-move tints and brightness scaling); a silhouette
     * IoU term keeps two similarly shaded pieces (pawn vs knight, ...) apart.
     */
    private float templateCost(SquareSampler.Tile tile, Template tpl) {
        return templateCostParts(tile, tpl)[0];
    }

    /** [total cost, ssd, shapeDist, extra] for one template. */
    private float[] templateCostParts(SquareSampler.Tile tile, Template tpl) {
        float shift = tile.bgLum - tpl.bgLum;
        float mean = 0;
        for (int i = 0; i < SquareSampler.NN; i++) {
            float tm = tpl.mask[i];
            float v = tpl.lum[i] + shift * (1f - tm); // move only the bare background to the target square colour
            synth[i] = v;
            mean += v;
        }
        mean /= SquareSampler.NN;
        float var = 0;
        for (int i = 0; i < SquareSampler.NN; i++) {
            float d = synth[i] - mean;
            var += d * d;
        }
        float std = (float) Math.sqrt(var / SquareSampler.NN);
        if (std < 1e-3f) std = 1e-3f;
        float ssd = 0;
        for (int i = 0; i < SquareSampler.NN; i++) {
            float zs = (synth[i] - mean) / std;
            float d = tile.z[i] - zs;
            ssd += d * d;
        }
        ssd /= SquareSampler.NN;
        int inter = 0, uni = 0, tileFg = 0, explained = 0;
        for (int i = 0; i < SquareSampler.NN; i++) {
            boolean a = tile.mask[i] > 0.45f;
            boolean b = tpl.mask[i] > 0.45f;
            if (a || b) uni++;
            if (a && b) inter++;
            if (a) { tileFg++; if (b) explained++; }
        }
        float shapeDist = uni == 0 ? 1f : 1f - (float) inter / uni;
        float extra = tileFg == 0 ? 0f : 1f - (float) explained / tileFg;
        float total = ssd + SHAPE_WEIGHT * shapeDist;
        return new float[]{total, ssd, shapeDist, extra};
    }

    private SquareSampler.Tile[] sampleAll(PixelImage img, BoardRect rect) {
        if (rect == null || rect.side < 160) return null;
        SquareSampler.Tile[] tiles = new SquareSampler.Tile[64];
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                tiles[r * 8 + c] = SquareSampler.sample(img, rect, r, c);
            }
        }
        return tiles;
    }

    /** Diagnostic helper for tests: returns all template costs for one square, cheapest first. */
    public synchronized String debugCosts(PixelImage img, BoardRect rect, int row, int col) {
        SquareSampler.Tile tile = SquareSampler.sample(img, rect, row, col);
        List<Template> sorted = new ArrayList<>(templates);
        final SquareSampler.Tile t = tile;
        sorted.sort((a, b) -> Float.compare(templateCost(t, a), templateCost(t, b)));
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("tile r%dc%d mass=%.2f col=%.0f bg=%.0f delta=%.0f :", row, col, tile.fgMass, tile.colorScore, tile.bgLum, tile.delta));
        for (int i = 0; i < Math.min(8, sorted.size()); i++) {
            Template tp = sorted.get(i);
            float[] c = templateCostParts(tile, tp);
            sb.append(String.format(" %c(p%d,bg%.0f)=%.2f[s%.2f h%.2f]", tp.piece, tp.parity, tp.bgLum, c[0], c[1], c[2]));
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ persistence

    public synchronized byte[] exportBytes() {
        if (!calibrated) return null;
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bos);
            out.writeUTF(MAGIC);
            out.writeBoolean(bottomIsWhite);
            out.writeBoolean(useColorScore);
            out.writeBoolean(useDeltaFilter);
            out.writeFloat(colorThreshold);
            out.writeFloat(emptyThreshold);
            for (int i = 0; i < 2; i++) out.writeFloat(whiteDelta[i]);
            for (int i = 0; i < 2; i++) out.writeFloat(blackDelta[i]);
            out.writeInt(templates.size());
            for (Template t : templates) {
                out.writeChar(t.piece);
                out.writeByte(t.parity);
                out.writeFloat(t.bgLum);
                out.writeFloat(t.colorScore);
                for (int i = 0; i < SquareSampler.NN; i++) out.writeFloat(t.lum[i]);
                for (int i = 0; i < SquareSampler.NN; i++) out.writeFloat(t.mask[i]);
            }
            out.flush();
            return bos.toByteArray();
        } catch (IOException e) {
            return null;
        }
    }

    public synchronized boolean importBytes(byte[] data) {
        if (data == null || data.length < 16) return false;
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(data));
            String magic = in.readUTF();
            if (!MAGIC.equals(magic)) return false;
            boolean bottom = in.readBoolean();
            boolean colMode = in.readBoolean();
            boolean delMode = in.readBoolean();
            float colThr = in.readFloat();
            float empty = in.readFloat();
            float[] w = new float[2], b = new float[2];
            for (int i = 0; i < 2; i++) w[i] = in.readFloat();
            for (int i = 0; i < 2; i++) b[i] = in.readFloat();
            int count = in.readInt();
            if (count <= 0 || count > 64) return false;
            List<Template> list = new ArrayList<>();
            for (int k = 0; k < count; k++) {
                Template t = new Template();
                t.piece = in.readChar();
                t.parity = in.readByte();
                t.bgLum = in.readFloat();
                t.colorScore = in.readFloat();
                for (int i = 0; i < SquareSampler.NN; i++) t.lum[i] = in.readFloat();
                for (int i = 0; i < SquareSampler.NN; i++) t.mask[i] = in.readFloat();
                list.add(t);
            }
            templates.clear(); templates.addAll(list);
            bottomIsWhite = bottom;
            useColorScore = colMode;
            useDeltaFilter = delMode;
            colorThreshold = colThr;
            emptyThreshold = empty;
            System.arraycopy(w, 0, whiteDelta, 0, 2);
            System.arraycopy(b, 0, blackDelta, 0, 2);
            calibrated = true;
            return true;
        } catch (Throwable t) {
            calibrated = false;
            return false;
        }
    }
}
