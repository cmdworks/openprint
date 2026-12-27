package com.mfc.print;

/** Turns grey pixels into printer dots. No Android here, so it is tested on a computer. */
final class Dots {
    private static final int[] THRESHOLD = {130, 165, 205}; // Light, Normal, Dark
    private static final double[] GAMMA = {0.8, 1.0, 1.4};

    /**
     * One bit a dot, 1 is black, each row starting on a new byte.
     * Writing stays sharp; a photo becomes dot patterns (Floyd-Steinberg) so its greys show.
     */
    static byte[] pack(int[] grey, int width, int height, int dark, boolean photo) {
        int stride = (width + 7) / 8;
        byte[] out = new byte[stride * height];
        // The curve leaves pure white and pure black alone, so white paper stays clean.
        float[] curve = new float[256];
        for (int v = 0; v < 256; v++) curve[v] = (float) (255 * Math.pow(v / 255.0, GAMMA[dark]));
        float[] now = new float[width + 2], next = new float[width + 2]; // carried error, one cell spare each side
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int v = grey[y * width + x];
                boolean black;
                if (photo) {
                    float want = curve[v] + now[x + 1];
                    black = want < 128;
                    float error = want - (black ? 0 : 255);
                    now[x + 2] += error * 7 / 16;
                    next[x] += error * 3 / 16;
                    next[x + 1] += error * 5 / 16;
                    next[x + 2] += error / 16;
                } else {
                    black = v < THRESHOLD[dark] || (dark == 2 && x > 0 && grey[y * width + x - 1] < 128);
                }
                if (black) out[y * stride + (x >> 3)] |= 0x80 >> (x & 7);
            }
            float[] used = now;
            now = next;
            next = used;
            java.util.Arrays.fill(next, 0);
        }
        return out;
    }

    /** How light a colour looks, 0 to 255. */
    static int grey(int colour) {
        return ((colour >> 16 & 255) * 299 + (colour >> 8 & 255) * 587 + (colour & 255) * 114) / 1000;
    }

    /** The first unused time, so slips arriving together do not replace each other. */
    static long free(long time, java.util.function.LongPredicate taken) {
        while (taken.test(time)) time++;
        return time;
    }

    /** How much to shrink a picture while opening it: a power of two that keeps it at least as wide as the paper. */
    static int sample(int wide, int target) {
        int by = 1;
        while (wide / (by * 2) >= target) by *= 2;
        return by;
    }
}
