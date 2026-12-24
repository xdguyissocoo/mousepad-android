package com.antigem.chessbot.core;

/**
 * A plain ARGB pixel buffer. The vision code in this package deliberately has no
 * Android dependency so it can be unit-tested on a desktop JVM with real screenshots.
 */
public final class PixelImage {
    public final int width;
    public final int height;
    public final int[] pixels;

    public PixelImage(int width, int height, int[] pixels) {
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("bad image size");
        if (pixels == null || pixels.length < width * height) throw new IllegalArgumentException("bad pixel buffer");
        this.width = width;
        this.height = height;
        this.pixels = pixels;
    }

    public static PixelImage copyOf(PixelImage other) {
        int[] p = new int[other.pixels.length];
        System.arraycopy(other.pixels, 0, p, 0, p.length);
        return new PixelImage(other.width, other.height, p);
    }

    public int get(int x, int y) {
        if (x < 0) x = 0; else if (x >= width) x = width - 1;
        if (y < 0) y = 0; else if (y >= height) y = height - 1;
        return pixels[y * width + x];
    }

    public static int red(int argb) { return (argb >> 16) & 0xFF; }
    public static int green(int argb) { return (argb >> 8) & 0xFF; }
    public static int blue(int argb) { return argb & 0xFF; }

    public static float lum(int argb) {
        return 0.299f * red(argb) + 0.587f * green(argb) + 0.114f * blue(argb);
    }

    /** Downscales by simple box averaging (used by the board detector). */
    public PixelImage scaledBox(int newW, int newH) {
        if (newW == width && newH == height) return this;
        int[] out = new int[newW * newH];
        float sx = (float) width / newW;
        float sy = (float) height / newH;
        for (int y = 0; y < newH; y++) {
            int y0 = (int) Math.floor(y * sy);
            int y1 = Math.max(y0 + 1, Math.min(height, (int) Math.ceil((y + 1) * sy)));
            for (int x = 0; x < newW; x++) {
                int x0 = (int) Math.floor(x * sx);
                int x1 = Math.max(x0 + 1, Math.min(width, (int) Math.ceil((x + 1) * sx)));
                long a = 0, r = 0, g = 0, b = 0;
                int n = 0;
                for (int yy = y0; yy < y1; yy++) {
                    int base = yy * width;
                    for (int xx = x0; xx < x1; xx++) {
                        int p = pixels[base + xx];
                        a += (p >>> 24) & 0xFF;
                        r += (p >> 16) & 0xFF;
                        g += (p >> 8) & 0xFF;
                        b += p & 0xFF;
                        n++;
                    }
                }
                out[y * newW + x] = (int) ((a / n) << 24 | (r / n) << 16 | (g / n) << 8 | (b / n));
            }
        }
        return new PixelImage(newW, newH, out);
    }
}
