package com.mfc.print;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Pages for inkjet and laser printers, in 8-bit grey or 24-bit colour: PWG Raster (PWG 5102.4), which
 * every IPP Everywhere printer takes, or Apple Raster, which every AirPrint one does.
 */
final class Raster {
    /** Fills one row: a byte a dot (0 black, 255 white), or red, green and blue bytes in colour. */
    interface Rows { void row(int y, byte[] into); }

    static void page(OutputStream out, Can can, int width, int height, Rows rows) throws IOException {
        int each = can.colour ? 3 : 1;
        out.write(can.format.equals("urf") ? urf(can, each, width, height) : pwg(can, each, width, height));
        byte[] row = new byte[width * each], next = new byte[width * each];
        if (height > 0) rows.row(0, row);
        for (int y = 0; y < height; ) {
            int same = 1; // equal rows are sent once
            while (y + same < height) {
                rows.row(y + same, next);
                if (same == 256 || !Arrays.equals(row, next)) break;
                same++;
            }
            out.write(same - 1);
            pack(out, row, each);
            y += same;
            byte[] spare = row;
            row = next;
            next = spare;
        }
    }

    private static byte[] pwg(Can can, int each, int width, int height) throws IOException {
        ByteBuffer h = ByteBuffer.allocate(1796);
        h.put("PwgRaster".getBytes("US-ASCII"));
        h.putInt(276, can.dpi).putInt(280, can.dpi);
        h.putInt(352, width * 72 / can.dpi).putInt(356, height * 72 / can.dpi); // page size in points
        h.putInt(372, width).putInt(376, height);
        h.putInt(384, 8).putInt(388, 8 * each).putInt(392, width * each); // bits a colour, bits a dot, bytes a row
        h.putInt(400, each == 3 ? 19 : 18).putInt(420, each); // sRGB or grey, and how many colours
        h.putInt(456, 1).putInt(460, 1); // not mirrored
        h.putInt(480, 0xFFFFFF);
        h.position(1732);
        h.put("iso_a4_210x297mm".getBytes("US-ASCII"));
        return h.array();
    }

    private static byte[] urf(Can can, int each, int width, int height) {
        ByteBuffer h = ByteBuffer.allocate(32);
        h.put((byte) (8 * each)).put((byte) (each == 3 ? 1 : 0)).put((byte) 1).put((byte) 4); // sRGB or grey, one-sided, normal quality
        h.putInt(12, width).putInt(16, height).putInt(20, can.dpi);
        return h.array();
    }

    /** Runs of one dot as a count and the dot; other stretches as they are. */
    private static void pack(OutputStream out, byte[] row, int each) throws IOException {
        int width = row.length / each;
        for (int x = 0; x < width; ) {
            int run = 1;
            while (x + run < width && run < 128 && same(row, x + run, x, each)) run++;
            if (run > 1 || x + 1 == width) {
                out.write(run - 1);
                out.write(row, x * each, each);
                x += run;
                continue;
            }
            int end = x + 1;
            while (end < width && end - x < 128 && (end + 1 == width || !same(row, end, end + 1, each))) end++;
            if (end - x == 1) out.write(0);
            else out.write(257 - (end - x));
            out.write(row, x * each, (end - x) * each);
            x = end;
        }
    }

    private static boolean same(byte[] row, int a, int b, int each) {
        for (int i = 0; i < each; i++) if (row[a * each + i] != row[b * each + i]) return false;
        return true;
    }
}
