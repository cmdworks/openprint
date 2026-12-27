package com.mfc.print;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import java.io.ByteArrayOutputStream;

/** Turns a page, drawn as a picture so any script prints, into what the printer takes. */
final class Slip {
    /** The box round everything written on the page, or null if it is blank. */
    static Rect ink(Bitmap bmp) {
        int width = bmp.getWidth(), left = width, right = -1, top = -1, bottom = -1;
        int[] px = new int[width];
        for (int y = 0; y < bmp.getHeight(); y++) {
            bmp.getPixels(px, 0, width, 0, y, width, 1);
            for (int x = 0; x < width; x++) {
                if (Dots.grey(px[x]) >= 235) continue;
                if (top < 0) top = y;
                bottom = y;
                if (x < left) left = x;
                if (x > right) right = x;
            }
        }
        return top < 0 ? null : new Rect(left, top, right + 1, bottom + 1);
    }

    /** Cuts the blank paper above and below the writing. */
    static Bitmap trim(Bitmap bmp) {
        int width = bmp.getWidth(), top = -1, bottom = -1;
        int[] px = new int[width];
        for (int y = 0; y < bmp.getHeight(); y++) {
            bmp.getPixels(px, 0, width, 0, y, width, 1);
            for (int c : px) {
                if (Dots.grey(c) < 200) {
                    if (top < 0) top = y;
                    bottom = y;
                    break;
                }
            }
        }
        if (top < 0) return null; // nothing on the page
        int from = Math.max(0, top - 8), to = Math.min(bmp.getHeight(), bottom + 9);
        return Bitmap.createBitmap(bmp, 0, from, width, to - from);
    }

    /** The page as printer dots, read a band at a time to save memory. */
    private static byte[] dots(Bitmap bmp, int dark, boolean photo) {
        int width = bmp.getWidth(), height = bmp.getHeight(), stride = (width + 7) / 8;
        int band = photo ? height : Math.min(128, height); // a photo's dots depend on the rows above
        byte[] all = new byte[stride * height];
        int[] px = new int[width * band];
        for (int top = 0; top < height; top += band) {
            int h = Math.min(band, height - top);
            bmp.getPixels(px, 0, width, 0, top, width, h);
            for (int i = 0; i < width * h; i++) {
                int c = px[i];
                px[i] = Dots.grey(c);
            }
            System.arraycopy(Dots.pack(px, width, h, dark, photo), 0, all, stride * top, stride * h);
        }
        return all;
    }

    /** The page exactly as it will print, for the preview. */
    static Bitmap shown(Bitmap bmp, int dark, boolean photo) {
        int width = bmp.getWidth(), height = bmp.getHeight(), stride = (width + 7) / 8;
        byte[] dots = dots(bmp, dark, photo);
        Bitmap out = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565);
        int[] px = new int[width];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) px[x] = (dots[y * stride + (x >> 3)] & (0x80 >> (x & 7))) != 0 ? Color.BLACK : Color.WHITE;
            out.setPixels(px, 0, width, 0, y, width, 1);
        }
        return out;
    }

    /** ESC/POS picture in bands, as printers have small buffers. */
    static void raster(ByteArrayOutputStream out, Bitmap bmp, int dark, boolean photo) {
        int bytes = (bmp.getWidth() + 7) / 8;
        byte[] dots = dots(bmp, dark, photo);
        for (int top = 0; top < bmp.getHeight(); top += 128) {
            int h = Math.min(128, bmp.getHeight() - top);
            out.write(0x1D); out.write('v'); out.write('0'); out.write(0);
            out.write(bytes & 0xFF); out.write(bytes >> 8);
            out.write(h & 0xFF); out.write(h >> 8);
            out.write(dots, top * bytes, h * bytes);
        }
    }
}
