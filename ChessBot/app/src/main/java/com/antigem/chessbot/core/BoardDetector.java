package com.antigem.chessbot.core;

/**
 * Finds an 8x8 chess board on a phone screenshot, with no OpenCV / native code.
 *
 * 1. Coarse search on a downscaled copy: which square region has the strongest
 *    light/dark checker pattern? Corner patches of each square are sampled and
 *    median-filtered, which ignores pieces, arrows and coordinate labels.
 * 2. Precise alignment on the full-resolution image: the grid position and cell
 *    size are refined until the tiny patch at every square corner is uniform
 *    (the checker pattern is sharpest when every corner lands on a real square).
 * 3. The checkerboard pattern repeats every two cells, so the same score is
 *    also maximal one or two cells off. The four outer board borders (where
 *    squares meet the app background) decide which periodic copy is the real
 *    board.
 */
public final class BoardDetector {
    private static final int WORK_MAX_EDGE = 360;
    private static final double ACCEPT_SCORE = 16.0;

    private BoardDetector() {}

    public static BoardRect locate(PixelImage img) {
        if (img == null) return null;
        int w0 = img.width, h0 = img.height;
        if (Math.min(w0, h0) < 160) return null;

        // ---------- 1. coarse checker search on a downscaled copy ----------
        PixelImage work = img;
        double scale = 1.0;
        int maxEdge = Math.max(w0, h0);
        if (maxEdge > WORK_MAX_EDGE) {
            scale = (double) WORK_MAX_EDGE / maxEdge;
            work = img.scaledBox(Math.max(64, (int) Math.round(w0 * scale)),
                    Math.max(64, (int) Math.round(h0 * scale)));
        }
        int W = work.width, H = work.height;
        int[] gray = new int[W * H];
        for (int i = 0; i < gray.length; i++) {
            int p = work.pixels[i];
            gray[i] = ((p >> 16) & 0xFF) * 299 / 1000 + ((p >> 8) & 0xFF) * 587 / 1000 + (p & 0xFF) * 114 / 1000;
        }
        long[] ii = integral(gray, W, H);
        int Wp = W + 1;

        int minSide = Math.min(W, H);
        int sideMin = Math.max(80, (int) (minSide * 0.36));
        int sideMax = (int) (minSide * 0.995);
        Candidate best = null;
        int sizeStep = Math.max(2, (sideMax - sideMin) / 44);
        for (int side = sideMin; side <= sideMax; side += sizeStep) {
            double cell = side / 8.0;
            int samp = Math.max(1, (int) Math.round(cell * 0.10));
            double inset = Math.max(1.0, cell * 0.045);
            int posStep = Math.max(2, (int) Math.round(cell * 0.5));
            for (int y = 0; y + side <= H; y += posStep) {
                for (int x = 0; x + side <= W; x += posStep) {
                    double sc = checkerScore(ii, Wp, W, H, x, y, cell, samp, inset);
                    if (best == null || sc > best.score) best = new Candidate(x, y, side, sc);
                }
            }
        }
        if (best == null) return null;
        // Refine coarse candidate a little on the work image (same flat score, better seed).
        best = refineCheckerWork(ii, Wp, W, H, best);
        if (best.score < ACCEPT_SCORE) return null;

        // ---------- 2. precise alignment on the full-resolution image ----------
        int[] px = img.pixels;
        Grid g = new Grid(best.x / scale, best.y / scale, best.side / 8.0 / scale);
        g = refineCorner(img, g);

        // ---------- 3. resolve the 1-cell / 2-cell checkerboard ambiguity ----------
        Grid bestShift = g;
        double bestOuter = -1;
        for (int ky = -2; ky <= 2; ky++) {
            for (int kx = -2; kx <= 2; kx++) {
                Grid t = new Grid(g.x + kx * g.cell, g.y + ky * g.cell, g.cell);
                double os = outerBorderScore(px, w0, h0, t);
                if (os > bestOuter + 0.01) { bestOuter = os; bestShift = t; }
            }
        }
        if (bestOuter < 22.0) {
            // No convincing board border; fall back to the unshifted candidate.
            bestShift = g;
        }

        double score = cornerScore(px, w0, h0, bestShift.x, bestShift.y, bestShift.cell);
        return new BoardRect(bestShift.x, bestShift.y, bestShift.cell * 8.0, Math.max(best.score, score));
    }

    /**
     * Aligns a user-chosen board rectangle to the exact grid on the current
     * screenshot. If no convincing grid is found nearby the hint is returned unchanged.
     */
    public static BoardRect snapToBoard(PixelImage img, BoardRect hint) {
        if (img == null || hint == null || hint.side < 80) return hint;
        Grid g = new Grid(hint.left, hint.top, hint.side / 8.0);
        double before = cornerScore(img.pixels, img.width, img.height, g.x, g.y, g.cell);
        Grid r = refineCorner(img, g);
        double after = cornerScore(img.pixels, img.width, img.height, r.x, r.y, r.cell);
        if (after < 25.0 || after < before * 0.95) return hint;
        // Outer border check: shift by whole cells if that gives a clearly better border fit.
        Grid best = r;
        double bestOuter = outerBorderScore(img.pixels, img.width, img.height, r);
        for (int ky = -2; ky <= 2; ky++) {
            for (int kx = -2; kx <= 2; kx++) {
                if (kx == 0 && ky == 0) continue;
                Grid t = new Grid(r.x + kx * r.cell, r.y + ky * r.cell, r.cell);
                double os = outerBorderScore(img.pixels, img.width, img.height, t);
                if (os > bestOuter + 3.0) { bestOuter = os; best = t; }
            }
        }
        return new BoardRect(best.x, best.y, best.cell * 8.0, after);
    }

    private static final class Grid {
        final double x, y, cell;
        Grid(double x, double y, double cell) { this.x = x; this.y = y; this.cell = cell; }
    }

    // ------------------------------------------------------------------ corner-patch score

    /** Sharpness of the checker pattern when sampled from tiny patches at square corners. */
    static double cornerScore(int[] px, int W, int H, double x0, double y0, double cell) {
        if (cell < 6) return 0;
        int box = Math.max(2, (int) Math.round(cell * 0.07));
        double inset = Math.max(1.0, cell * 0.028);
        double[] light = new double[32];
        double[] dark = new double[32];
        double[] corners = new double[4];
        int li = 0, di = 0;
        for (int r = 0; r < 8; r++) {
            for (int f = 0; f < 8; f++) {
                double cx = x0 + f * cell, cy = y0 + r * cell;
                corners[0] = boxMeanLum(px, W, H, cx + inset, cy + inset, box, box);
                corners[1] = boxMeanLum(px, W, H, cx + cell - inset - box, cy + inset, box, box);
                corners[2] = boxMeanLum(px, W, H, cx + inset, cy + cell - inset - box, box, box);
                corners[3] = boxMeanLum(px, W, H, cx + cell - inset - box, cy + cell - inset - box, box, box);
                double med = median4(corners);
                if (((r + f) & 1) == 0) light[li++] = med; else dark[di++] = med;
            }
        }
        double mL = 0, mD = 0;
        for (int i = 0; i < 32; i++) { mL += light[i]; mD += dark[i]; }
        mL /= 32; mD /= 32;
        double vL = 0, vD = 0;
        for (int i = 0; i < 32; i++) { double a = light[i] - mL, b = dark[i] - mD; vL += a * a; vD += b * b; }
        double sigL = Math.sqrt(vL / 32), sigD = Math.sqrt(vD / 32);
        double sep = Math.abs(mL - mD);
        return sep * sep / (4.0 + sigL + sigD);
    }

    private static Grid refineCorner(PixelImage img, Grid start) {
        int W = img.width, H = img.height;
        int[] px = img.pixels;
        double cell = Math.max(8.0, start.cell);
        double x = clampD(start.x, 0, W - 8 * cell);
        double y = clampD(start.y, 0, H - 8 * cell);
        double cur = cornerScore(px, W, H, x, y, cell);
        double posSpan = 0.48 * cell;
        double cellSpan = 0.16 * cell;
        double step = Math.max(1.0, cell / 32.0);
        double[] steps = {step, Math.max(0.75, step * 0.5), Math.max(0.5, step * 0.25), 0.5};
        for (int pass = 0; pass < steps.length; pass++) {
            double st = steps[pass];
            // x sweep
            double c = x, bestV = x, bestS = cur;
            int n = (int) Math.round(posSpan / st);
            for (int i = -n; i <= n; i++) {
                double nx = clampD(c + i * st, 0, W - 8 * cell);
                double s = cornerScore(px, W, H, nx, y, cell);
                if (s > bestS) { bestS = s; bestV = nx; }
            }
            x = bestV; cur = bestS;
            // y sweep
            c = y; bestV = y; bestS = cur;
            for (int i = -n; i <= n; i++) {
                double ny = clampD(c + i * st, 0, H - 8 * cell);
                double s = cornerScore(px, W, H, x, ny, cell);
                if (s > bestS) { bestS = s; bestV = ny; }
            }
            y = bestV; cur = bestS;
            // cell-size sweep, keeping the board centre fixed
            double cx = x + 4 * cell, cy = y + 4 * cell;
            c = cell; bestV = cell; bestS = cur;
            int cn = (int) Math.round(cellSpan / Math.max(0.5, st * 0.5));
            double cst = Math.max(0.5, st * 0.5);
            for (int i = -cn; i <= cn; i++) {
                double nc = c + i * cst;
                if (nc < 8) continue;
                double nx = cx - 4 * nc, ny = cy - 4 * nc;
                if (nx < -0.25 || ny < -0.25 || nx + 8 * nc > W + 0.25 || ny + 8 * nc > H + 0.25) continue;
                double s = cornerScore(px, W, H, nx, ny, nc);
                if (s > bestS) { bestS = s; bestV = nc; }
            }
            if (bestV != cell) {
                cell = bestV;
                x = clampD(cx - 4 * cell, 0, W - 8 * cell);
                y = clampD(cy - 4 * cell, 0, H - 8 * cell);
                cur = cornerScore(px, W, H, x, y, cell);
            }
            posSpan *= 0.42;
            cellSpan *= 0.42;
        }
        // One last global x/y/size polish centred on the result (handles coupling when
        // the initial seed was on the edge of the basin).
        double[] dxs = {-0.5, 0, 0.5};
        for (int round = 0; round < 2; round++) {
            double bx = x, by = y, bc = cell, bs = cur;
            for (double dx : dxs) for (double dy : dxs) {
                double nx = clampD(x + dx, 0, W - 8 * cell), ny = clampD(y + dy, 0, H - 8 * cell);
                double s = cornerScore(px, W, H, nx, ny, cell);
                if (s > bs) { bs = s; bx = nx; by = ny; }
            }
            x = bx; y = by; cur = bs;
        }
        return new Grid(x, y, cell);
    }

    private static double boxMeanLum(int[] px, int W, int H, double fx, double fy, int bw, int bh) {
        int x0 = (int) Math.round(fx), y0 = (int) Math.round(fy);
        int x1 = x0 + bw, y1 = y0 + bh;
        if (x0 < 0) x0 = 0; if (y0 < 0) y0 = 0;
        if (x1 > W) x1 = W; if (y1 > H) y1 = H;
        if (x1 <= x0 || y1 <= y0) return 0;
        long sum = 0; int n = 0;
        for (int y = y0; y < y1; y++) {
            int base = y * W;
            for (int x = x0; x < x1; x++) {
                int p = px[base + x];
                sum += ((p >> 16) & 0xFF) * 299 + ((p >> 8) & 0xFF) * 587 + (p & 0xFF) * 114;
                n++;
            }
        }
        return n == 0 ? 0 : sum / (n * 1000.0);
    }

    // ------------------------------------------------------------------ outer border score

    /**
     * Contrast between the strip just inside each of the 4 board edges and the
     * strip just outside. True board edges differ from the app background; an
     * edge that is shifted into the board separates two square colours but can
     * never score on all four sides at once.
     */
    static double outerBorderScore(int[] px, int W, int H, Grid g) {
        double cell = g.cell;
        if (cell < 8) return 0;
        double off = cell * 0.075;
        double halfP = Math.max(1.0, cell * 0.028);
        double halfT = Math.max(1.0, cell * 0.035);
        double total = 0;
        // Left & right edges: sample along y in cell centres.
        for (int side = 0; side < 2; side++) {
            double ex = side == 0 ? g.x : g.x + 8 * cell;
            for (int i = 0; i < 16; i++) {
                double sy = g.y + (i + 0.5) * cell * 0.5;
                double[] in = meanRGB(px, W, H, ex + (side == 0 ? off : -off) - halfP, sy - halfT, ex + (side == 0 ? off : -off) + halfP, sy + halfT);
                double[] out = meanRGB(px, W, H, ex + (side == 0 ? -off : off) - halfP, sy - halfT, ex + (side == 0 ? -off : off) + halfP, sy + halfT);
                if (in == null || out == null) continue;
                total += Math.min(110.0, colorDist(in, out));
            }
        }
        // Top & bottom edges: sample along x in cell centres.
        for (int side = 0; side < 2; side++) {
            double ey = side == 0 ? g.y : g.y + 8 * cell;
            for (int i = 0; i < 16; i++) {
                double sx = g.x + (i + 0.5) * cell * 0.5;
                double[] in = meanRGB(px, W, H, sx - halfT, ey + (side == 0 ? off : -off) - halfP, sx + halfT, ey + (side == 0 ? off : -off) + halfP);
                double[] out = meanRGB(px, W, H, sx - halfT, ey + (side == 0 ? -off : off) - halfP, sx + halfT, ey + (side == 0 ? -off : off) + halfP);
                if (in == null || out == null) continue;
                total += Math.min(110.0, colorDist(in, out));
            }
        }
        return total / 64.0;
    }

    /** Mean RGB of a box; null if the box is not fully inside the image. */
    private static double[] meanRGB(int[] px, int W, int H, double fx0, double fy0, double fx1, double fy1) {
        int x0 = (int) Math.round(fx0), y0 = (int) Math.round(fy0);
        int x1 = (int) Math.round(fx1), y1 = (int) Math.round(fy1);
        if (x0 < 0 || y0 < 0 || x1 > W || y1 > H || x1 <= x0 || y1 <= y0) return null;
        long r = 0, g = 0, b = 0; int n = 0;
        for (int y = y0; y < y1; y++) {
            int base = y * W;
            for (int x = x0; x < x1; x++) {
                int p = px[base + x];
                r += (p >> 16) & 0xFF; g += (p >> 8) & 0xFF; b += p & 0xFF; n++;
            }
        }
        return new double[]{r / (double) n, g / (double) n, b / (double) n};
    }

    private static double colorDist(double[] a, double[] b) {
        double dr = a[0] - b[0], dg = a[1] - b[1], db = a[2] - b[2];
        return Math.sqrt(dr * dr + dg * dg + db * db);
    }

    private static double clampD(double v, double lo, double hi) {
        if (hi < lo) return lo;
        return v < lo ? lo : (v > hi ? hi : v);
    }

    // ------------------------------------------------------------------ coarse checker helpers

    private static Candidate refineCheckerWork(long[] ii, int Wp, int W, int H, Candidate c) {
        Candidate best = c;
        double cell = best.side / 8.0;
        int samp = Math.max(1, (int) Math.round(cell * 0.10));
        double inset = Math.max(1.0, cell * 0.045);
        double posSpan = Math.max(2.0, cell * 0.55);
        double step = 1.0;
        for (double dy = -posSpan; dy <= posSpan + 1e-6; dy += step) {
            for (double dx = -posSpan; dx <= posSpan + 1e-6; dx += step) {
                double x = c.x + dx, y = c.y + dy;
                if (x < 0 || y < 0 || x + c.side > W || y + c.side > H) continue;
                double sc = checkerScore(ii, Wp, W, H, x, y, cell, samp, inset);
                if (sc > best.score) best = new Candidate(x, y, c.side, sc);
            }
        }
        double sizeSpan = Math.max(2.0, cell * 0.55);
        Candidate base = best;
        for (double ds = -sizeSpan; ds <= sizeSpan + 1e-6; ds += step) {
            double s = base.side + ds;
            if (s < 60 || s > Math.min(W, H)) continue;
            double sc = checkerScore(ii, Wp, W, H, base.x, base.y, s / 8.0, samp, inset);
            if (sc > best.score) best = new Candidate(base.x, base.y, s, sc);
        }
        return best;
    }

    private static long[] integral(int[] gray, int W, int H) {
        int Wp = W + 1;
        long[] ii = new long[Wp * (H + 1)];
        for (int y = 0; y < H; y++) {
            long row = 0;
            int srcBase = y * W, dstBase = (y + 1) * Wp, prevBase = y * Wp;
            for (int x = 0; x < W; x++) {
                row += gray[srcBase + x];
                ii[dstBase + x + 1] = ii[prevBase + x + 1] + row;
            }
        }
        return ii;
    }

    private static double checkerScore(long[] ii, int Wp, int W, int H,
                                       double x0, double y0, double cell, int samp, double inset) {
        double[] light = new double[32];
        double[] dark = new double[32];
        int li = 0, di = 0;
        for (int r = 0; r < 8; r++) {
            for (int f = 0; f < 8; f++) {
                double cx = x0 + f * cell, cy = y0 + r * cell;
                double[] corners = new double[4];
                corners[0] = boxMean(ii, Wp, W, H, cx + inset, cy + inset, samp);
                corners[1] = boxMean(ii, Wp, W, H, cx + cell - inset - samp, cy + inset, samp);
                corners[2] = boxMean(ii, Wp, W, H, cx + inset, cy + cell - inset - samp, samp);
                corners[3] = boxMean(ii, Wp, W, H, cx + cell - inset - samp, cy + cell - inset - samp, samp);
                double med = median4(corners);
                if (((r + f) & 1) == 0) light[li++] = med; else dark[di++] = med;
            }
        }
        double mL = 0, mD = 0;
        for (int i = 0; i < 32; i++) { mL += light[i]; mD += dark[i]; }
        mL /= 32; mD /= 32;
        double vL = 0, vD = 0;
        for (int i = 0; i < 32; i++) { double a = light[i] - mL, b = dark[i] - mD; vL += a * a; vD += b * b; }
        double sigL = Math.sqrt(vL / 32), sigD = Math.sqrt(vD / 32);
        double sep = Math.abs(mL - mD);
        return sep * sep / (4.0 + sigL + sigD);
    }

    private static double boxMean(long[] ii, int Wp, int W, int H, double x, double y, int s) {
        int x0 = (int) Math.round(x), y0 = (int) Math.round(y);
        int x1 = x0 + s, y1 = y0 + s;
        if (x0 < 0) x0 = 0; if (y0 < 0) y0 = 0; if (x1 > W) x1 = W; if (y1 > H) y1 = H;
        if (x1 <= x0 || y1 <= y0) return 0.0;
        long sum = ii[y1 * Wp + x1] - ii[y0 * Wp + x1] - ii[y1 * Wp + x0] + ii[y0 * Wp + x0];
        return (double) sum / ((x1 - x0) * (y1 - y0));
    }

    private static double median4(double[] a) {
        double t;
        if (a[0] > a[1]) { t = a[0]; a[0] = a[1]; a[1] = t; }
        if (a[2] > a[3]) { t = a[2]; a[2] = a[3]; a[3] = t; }
        if (a[0] > a[2]) { t = a[0]; a[0] = a[2]; a[2] = t; }
        if (a[1] > a[3]) { t = a[1]; a[1] = a[3]; a[3] = t; }
        if (a[1] > a[2]) { t = a[1]; a[1] = a[2]; a[2] = t; }
        return (a[1] + a[2]) * 0.5;
    }

    private static final class Candidate {
        final double x, y, side, score;
        Candidate(double x, double y, double side, double score) {
            this.x = x; this.y = y; this.side = side; this.score = score;
        }
    }
}
