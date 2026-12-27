package com.mfc.print;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;

/**
 * PWG Raster (PWG 5102.4), the page format every IPP Everywhere printer takes, in 8-bit grey.
 * A file is the word "RaS2" and then any number of pages.
 */
final class Raster {
    static final byte[] START = {'R', 'a', 'S', '2'};

    /** Fills one row, a byte a dot, 0 black and 255 white. */
    interface Rows { void row(int y, byte[] into); }

    static void page(OutputStream out, int width, int height, int dpi, Rows rows) throws IOException {
        ByteBuffer h = ByteBuffer.allocate(1796);
        h.put("PwgRaster".getBytes("US-ASCII"));
        h.putInt(276, dpi).putInt(280, dpi);
        h.putInt(352, width * 72 / dpi).putInt(356, height * 72 / dpi); // page size in points
        h.putInt(372, width).putInt(376, height);
        h.putInt(384, 8).putInt(388, 8).putInt(392, width); // bits a colour, bits a dot, bytes a row
        h.putInt(400, 18).putInt(420, 1); // grey, one colour
        h.putInt(456, 1).putInt(460, 1); // not mirrored
        h.putInt(480, 0xFFFFFF);
        h.position(1732);
        h.put("iso_a4_210x297mm".getBytes("US-ASCII"));
        out.write(h.array());

        byte[] row = new byte[width], next = new byte[width];
        if (height > 0) rows.row(0, row);
        for (int y = 0; y < height; ) {
            int same = 1; // equal rows are sent once
            while (y + same < height) {
                rows.row(y + same, next);
                if (same == 256 || !java.util.Arrays.equals(row, next)) break;
                same++;
            }
            out.write(same - 1);
            pack(out, row);
            y += same;
            byte[] spare = row;
            row = next;
            next = spare;
        }
    }

    /** Runs of one value as a count and the value; other stretches as they are. */
    private static void pack(OutputStream out, byte[] row) throws IOException {
        for (int x = 0; x < row.length; ) {
            int run = 1;
            while (x + run < row.length && run < 128 && row[x + run] == row[x]) run++;
            if (run > 1 || x + 1 == row.length) {
                out.write(run - 1);
                out.write(row[x]);
                x += run;
                continue;
            }
            int end = x + 1;
            while (end < row.length && end - x < 128 && (end + 1 == row.length || row[end] != row[end + 1])) end++;
            if (end - x == 1) out.write(0);
            else out.write(257 - (end - x));
            out.write(row, x, end - x);
            x = end;
        }
    }
}
