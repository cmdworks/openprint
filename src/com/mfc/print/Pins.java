package com.mfc.print;

import java.io.ByteArrayOutputStream;

/** ESC/P pictures for dot-matrix printers, so any script prints. Down the page the pins are the dots. */
final class Pins {
    static final int WIDE = 180, NINE_WIDE = 120, NINE_TALL = 216; // dots an inch; 24 pins are 180 both ways

    /**
     * @param dots one bit a dot, each row starting on a new byte.
     * @param nine a 9-pin head: its pins are 3/216 inch apart, so three passes fill the gaps.
     */
    static void page(ByteArrayOutputStream out, byte[] dots, int width, int height, boolean nine) {
        int stride = (width + 7) / 8, passes = nine ? 3 : 1, pins = nine ? 8 : 24;
        byte[] line = new byte[width * pins / 8];
        for (int top = 0; top < height; top += 24) {
            for (int pass = 0; pass < passes; pass++) {
                java.util.Arrays.fill(line, (byte) 0);
                int used = 0; // columns up to the last dot, so the head does not travel for nothing
                for (int pin = 0; pin < pins; pin++) {
                    int y = top + pass + pin * passes;
                    if (y >= height) break;
                    for (int x = 0; x < width; x++) {
                        if ((dots[y * stride + (x >> 3)] & 0x80 >> (x & 7)) == 0) continue;
                        line[x * pins / 8 + pin / 8] |= 0x80 >> (pin & 7);
                        used = Math.max(used, x + 1);
                    }
                }
                if (used > 0) {
                    out.write(0x1B); out.write('*'); out.write(nine ? 1 : 39);
                    out.write(used & 0xFF); out.write(used >> 8);
                    out.write(line, 0, used * pins / 8);
                    out.write('\r');
                }
                feed(out, pass < passes - 1 ? 1 : 25 - passes);
            }
        }
    }

    /** Moves the paper by 1/180 inch steps, or 1/216 on 9 pins; at most 255. */
    static void feed(ByteArrayOutputStream out, int steps) { out.write(0x1B); out.write('J'); out.write(steps); }
}
