package com.mfc.print;

import java.io.IOException;
import java.io.OutputStream;

/** PCL 5, which most office lasers understand: black dots at 300 dpi on A4. */
final class Pcl {
    /** Reset; A4, upright, no top margin, no skipping at the fold; 300 dpi. */
    static final String START = "\u001bE\u001b&l26a0o0e0L\u001b*t300R", END = "\u001bE";

    /**
     * One sheet, from some rows of a picture.
     * @param dots one bit a dot, each row stride bytes.
     */
    static void page(OutputStream out, byte[] dots, int stride, int from, int rows, int left, int top) throws IOException {
        say(out, "\u001b*p" + left + "x" + top + "Y\u001b*r1A");
        for (int y = from; y < from + rows; y++) {
            int used = stride; // the printer fills a short row with white
            while (used > 0 && dots[y * stride + used - 1] == 0) used--;
            say(out, "\u001b*b" + used + "W");
            out.write(dots, y * stride, used);
        }
        say(out, "\u001b*rC\f");
    }

    private static void say(OutputStream out, String what) throws IOException { out.write(what.getBytes("US-ASCII")); }
}
