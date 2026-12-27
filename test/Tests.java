package com.mfc.print;

import java.util.Arrays;

/** Run with ./test.sh. */
public class Tests {
    public static void main(String[] args) throws Exception {
        dots();
        System.out.println("OK");
    }

    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    private static int[] grey(int width, int height, int value) {
        int[] g = new int[width * height];
        Arrays.fill(g, value);
        return g;
    }

    private static int ones(byte[] dots) {
        int n = 0;
        for (byte b : dots) n += Integer.bitCount(b & 0xFF);
        return n;
    }

    private static void dots() {
        int[] row = {0, 255, 150, 255, 255, 255, 255, 255};
        check(Dots.pack(row, 8, 1, 0, false)[0] == (byte) 0x80, "light");
        check(Dots.pack(row, 8, 1, 1, false)[0] == (byte) 0xA0, "normal");
        check(Dots.pack(row, 8, 1, 2, false)[0] == (byte) 0xE0, "dark thickens black, not grey");
        check(Dots.pack(grey(9, 2, 0), 9, 2, 1, false).length == 4, "rows start on a new byte");
        int half = ones(Dots.pack(grey(64, 64, 128), 64, 64, 1, true));
        check(half > 1800 && half < 2300, "mid grey: " + half);
        for (int dark = 0; dark < 3; dark++) {
            check(ones(Dots.pack(grey(64, 64, 255), 64, 64, dark, true)) == 0, "white stays white");
            check(ones(Dots.pack(grey(64, 64, 0), 64, 64, dark, true)) == 4096, "black stays black");
        }
        check(ones(Dots.pack(grey(64, 64, 128), 64, 64, 2, true)) > half, "dark prints more");
        check(Dots.sample(8160, 576) == 8, "50 megapixels");
        check(Dots.sample(400, 576) == 1, "small picture");
    }
}
