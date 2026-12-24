package com.antigem.chessbot.core;

/**
 * Turns one board square into a small fixed-size tile (24x24 luminance + soft
 * foreground mask). Everything is sampled from the central 76% of the square,
 * so board borders and coordinate labels are ignored.
 */
public final class SquareSampler {
    public static final int N = 24;
    public static final int NN = N * N;
    private static final float HALF_FRACTION = 0.38f; // central 76% of the square
    private static final float DIST_LO = 26f;  // RGB distance where a pixel starts counting as piece
    private static final float DIST_HI = 68f;  // ... and where it is fully foreground

    public static final class Tile {
        public final float[] lum = new float[NN];   // luminance 0..255
        public final float[] mask = new float[NN];  // soft foreground 0..1
        public final float[] z = new float[NN];     // zero-mean / unit-variance luminance
        public float bgR, bgG, bgB, bgLum;
        public float fgLum;
        public float fgMass;
        public float p75diff;    // 75th percentile of (lum - bgLum) among pixels differing from background
        public float brightFrac; // fraction of pixels brighter than the square background
        public float colorScore; // combined white-piece evidence (background/highlight independent)
        public float delta;      // fgLum - bgLum
    }

    private SquareSampler() {}

    public static Tile sample(PixelImage img, BoardRect rect, int row, int col) {
        Tile t = new Tile();
        double cell = rect.side / 8.0;
        double cx = rect.left + (col + 0.5) * cell;
        double cy = rect.top + (row + 0.5) * cell;
        double half = cell * HALF_FRACTION;
        double step = (2.0 * half) / N;

        float[] rArr = new float[NN];
        float[] gArr = new float[NN];
        float[] bArr = new float[NN];
        int W = img.width, H = img.height;
        int[] px = img.pixels;

        int idx = 0;
        for (int j = 0; j < N; j++) {
            double y = cy - half + (j + 0.5) * step;
            for (int i = 0; i < N; i++, idx++) {
                double x = cx - half + (i + 0.5) * step;
                // Bilinear sample
                double fx = x - 0.5, fy = y - 0.5;
                int x0 = (int) Math.floor(fx), y0 = (int) Math.floor(fy);
                float ax = (float) (fx - x0), ay = (float) (fy - y0);
                int xa = clamp(x0, 0, W - 1), xb = clamp(x0 + 1, 0, W - 1);
                int ya = clamp(y0, 0, H - 1), yb = clamp(y0 + 1, 0, H - 1);
                int p00 = px[ya * W + xa], p10 = px[ya * W + xb];
                int p01 = px[yb * W + xa], p11 = px[yb * W + xb];
                float w00 = (1 - ax) * (1 - ay), w10 = ax * (1 - ay), w01 = (1 - ax) * ay, w11 = ax * ay;
                float r = ((p00 >> 16) & 0xFF) * w00 + ((p10 >> 16) & 0xFF) * w10 + ((p01 >> 16) & 0xFF) * w01 + ((p11 >> 16) & 0xFF) * w11;
                float g = ((p00 >> 8) & 0xFF) * w00 + ((p10 >> 8) & 0xFF) * w10 + ((p01 >> 8) & 0xFF) * w01 + ((p11 >> 8) & 0xFF) * w11;
                float b = (p00 & 0xFF) * w00 + (p10 & 0xFF) * w10 + (p01 & 0xFF) * w01 + (p11 & 0xFF) * w11;
                rArr[idx] = r; gArr[idx] = g; bArr[idx] = b;
                t.lum[idx] = 0.299f * r + 0.587f * g + 0.114f * b;
            }
        }

        // Background colour: pieces (and their drop shadows) are drawn around the
        // square centre, so the four corner patches of the tile show the bare square
        // colour. A per-channel median rejects a stray pixel / coordinate label.
        final int CORNER = 5;
        float[] cr = new float[CORNER * CORNER * 4], cg = new float[cr.length], cb = new float[cr.length];
        int cn = 0;
        for (int cj = 0; cj < CORNER; cj++) {
            for (int ci = 0; ci < CORNER; ci++) {
                int[] js = {cj, cj, N - 1 - cj, N - 1 - cj};
                int[] is = {ci, N - 1 - ci, ci, N - 1 - ci};
                for (int k = 0; k < 4; k++) {
                    int p = js[k] * N + is[k];
                    cr[cn] = rArr[p]; cg[cn] = gArr[p]; cb[cn] = bArr[p]; cn++;
                }
            }
        }
        java.util.Arrays.sort(cr);
        java.util.Arrays.sort(cg);
        java.util.Arrays.sort(cb);
        t.bgR = cr[cn / 2]; t.bgG = cg[cn / 2]; t.bgB = cb[cn / 2];
        t.bgLum = 0.299f * t.bgR + 0.587f * t.bgG + 0.114f * t.bgB;

        float massSum = 0, lumWeighted = 0, maskSum = 0;
        double mean = 0;
        for (int i = 0; i < NN; i++) {
            float dr = rArr[i] - t.bgR, dg = gArr[i] - t.bgG, db = bArr[i] - t.bgB;
            float dist = (float) Math.sqrt(dr * dr + dg * dg + db * db);
            float m = (dist - DIST_LO) / (DIST_HI - DIST_LO);
            if (m < 0) m = 0; else if (m > 1) m = 1;
            t.mask[i] = m;
            massSum += m;
            if (m > 0.5f) {
                lumWeighted += t.lum[i] * m; maskSum += m;
            }
            mean += t.lum[i];
        }
        t.fgMass = massSum / NN;
        t.fgLum = maskSum > 0 ? lumWeighted / maskSum : t.bgLum;
        t.delta = t.fgLum - t.bgLum;
        // Piece colour evidence: white pieces have a bright body (positive luminance
        // deviation from the square), black pieces are mostly much darker. Using a
        // high percentile plus the bright-pixel fraction ignores thin light outlines
        // on black pieces and survives last-move highlights.
        float[] diffs = new float[NN + 1]; int dn = 0; int bright = 0;
        for (int i = 0; i < NN; i++) {
            float d = t.lum[i] - t.bgLum;
            if (t.lum[i] > t.bgLum + 18f) bright++;
            if (Math.abs(d) > 18f) diffs[dn++] = d;
        }
        t.brightFrac = bright / (float) NN;
        if (dn > 0) {
            java.util.Arrays.sort(diffs, 0, dn);
            t.p75diff = diffs[Math.min(dn - 1, (int) (0.75 * (dn - 1)))];
        }
        t.colorScore = t.p75diff + 60f * t.brightFrac;

        mean /= NN;
        double var = 0;
        for (int i = 0; i < NN; i++) { double d = t.lum[i] - mean; var += d * d; }
        float std = (float) Math.sqrt(var / NN);
        if (std < 1e-3f) std = 1e-3f;
        for (int i = 0; i < NN; i++) t.z[i] = (float) ((t.lum[i] - mean) / std);
        return t;
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
