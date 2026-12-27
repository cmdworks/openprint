package com.mfc.print;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.pdf.PdfRenderer;
import android.media.ExifInterface;
import android.os.ParcelFileDescriptor;
import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;

/** Slips received (PDF, picture or the web app's dots), the newest kept so they can be printed again. */
final class Doc {
    private static final int MAX_BYTES = 40_000_000; // a large phone photo
    static final int KEEP = 20;
    static final int MAX_PAGES = 100;

    private static File folder(Context c) {
        File dir = new File(c.getFilesDir(), "slips");
        dir.mkdirs();
        return dir;
    }

    /** Newest first; each name is the time it arrived. */
    static File[] recent(Context c) {
        File[] files = folder(c).listFiles();
        if (files == null) return new File[0];
        Arrays.sort(files, (a, b) -> b.getName().compareTo(a.getName()));
        return files;
    }

    static synchronized File save(Context c, InputStream in) throws IOException {
        File part = new File(c.getFilesDir(), "incoming");
        try (InputStream source = in; OutputStream out = new FileOutputStream(part)) {
            byte[] buf = new byte[16384];
            int total = 0, n;
            while ((n = source.read(buf)) > 0) {
                if ((total += n) > MAX_BYTES) throw new IOException("the file is too large");
                out.write(buf, 0, n);
            }
        }
        File slip = new File(folder(c), String.valueOf(Dots.free(System.currentTimeMillis(), t -> new File(folder(c), String.valueOf(t)).exists())));
        if (!part.renameTo(slip)) throw new IOException("could not keep the slip");
        File[] all = recent(c);
        for (int i = KEEP; i < all.length; i++) all[i].delete();
        return slip;
    }

    /** Keeps a picture drawn here in the web app's dot form, so preview, Recent and printing work unchanged. */
    static File save(Context c, Bitmap bmp, int dark) throws IOException {
        int w = bmp.getWidth(), h = bmp.getHeight();
        int[] grey = new int[w * h];
        bmp.getPixels(grey, 0, w, 0, 0, w, h);
        for (int i = 0; i < grey.length; i++) grey[i] = Color.red(grey[i]);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeBytes("MFC1");
        out.writeShort(w);
        out.writeShort(h);
        out.write(Dots.pack(grey, w, h, Math.min(dark, 1), false)); // "Dark" thickens when printing, so not twice
        return save(c, new ByteArrayInputStream(bytes.toByteArray()));
    }

    private static boolean isPdf(File f) throws IOException {
        try (InputStream in = new java.io.FileInputStream(f)) {
            return in.read() == '%' && in.read() == 'P' && in.read() == 'D' && in.read() == 'F';
        }
    }

    static boolean isDots(File f) throws IOException {
        try (InputStream in = new java.io.FileInputStream(f)) {
            return in.read() == 'M' && in.read() == 'F' && in.read() == 'C' && in.read() == '1';
        }
    }

    /** The web app's own form: "MFC1", then for each page its width, height and one bit a dot. */
    private static void renderDots(File f, int width, int limit, Page to) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new java.io.FileInputStream(f)))) {
            in.readInt();
            for (int page = 0; page < limit && in.available() > 0; page++) {
                int w = in.readUnsignedShort(), h = in.readUnsignedShort();
                if (w < 8 || w > 1024 || h < 1 || h > 20000) throw new IOException("the slip is damaged");
                int stride = (w + 7) / 8;
                byte[] row = new byte[stride];
                int[] px = new int[w];
                Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                for (int y = 0; y < h; y++) {
                    in.readFully(row);
                    for (int x = 0; x < w; x++) px[x] = (row[x >> 3] & (0x80 >> (x & 7))) != 0 ? Color.BLACK : Color.WHITE;
                    bmp.setPixels(px, 0, w, 0, y, w, 1);
                }
                if (w != width) bmp = Bitmap.createScaledBitmap(bmp, width, Math.max(1, h * width / w), true);
                draw(to, bmp);
            }
        }
    }

    /** @param photo a picture, whose greys matter, not writing. */
    interface Page { void draw(Bitmap page, boolean photo); }

    private static final int PAD = 6; // dots left white round the writing

    private static Bitmap blank(int width, int height) {
        Bitmap bmp = Bitmap.createBitmap(width, Math.max(1, height), Bitmap.Config.ARGB_8888);
        bmp.eraseColor(Color.WHITE);
        return bmp;
    }

    private static void draw(Page to, Bitmap page) {
        Bitmap written = Slip.trim(page);
        if (written != null) to.draw(written, false);
    }

    /** Opens a picture no larger than needed and turns it the way the camera was held. */
    private static Bitmap picture(File f, int width) throws IOException {
        BitmapFactory.Options how = new BitmapFactory.Options();
        how.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), how);
        if (how.outWidth <= 0) throw new IOException("this file is not a PDF or a picture");
        int turn = turn(f);
        boolean side = turn % 180 != 0;
        how.inJustDecodeBounds = false;
        how.inSampleSize = Dots.sample(side ? how.outHeight : how.outWidth, width);
        Bitmap src = BitmapFactory.decodeFile(f.getPath(), how);
        if (src == null) throw new IOException("this file is not a PDF or a picture");
        int w = src.getWidth(), h = src.getHeight();
        float scale = width / (float) (side ? h : w);
        int tall = Math.round((side ? w : h) * scale);
        if (tall > 20000) throw new IOException("this picture is too long to print");
        Bitmap page = blank(width, tall);
        Matrix m = new Matrix();
        m.setTranslate(-w / 2f, -h / 2f);
        m.postRotate(turn);
        m.postScale(scale, scale);
        m.postTranslate(page.getWidth() / 2f, page.getHeight() / 2f);
        new Canvas(page).drawBitmap(src, m, new Paint(Paint.FILTER_BITMAP_FLAG));
        return page;
    }

    private static int turn(File f) {
        try {
            return turn(new ExifInterface(f.getPath()));
        } catch (IOException e) {
            return 0; // no camera details, as in most PNGs
        }
    }

    /** How far clockwise the picture must be turned to stand upright. */
    static int turn(ExifInterface camera) {
        switch (camera.getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
            case ExifInterface.ORIENTATION_ROTATE_90: return 90;
            case ExifInterface.ORIENTATION_ROTATE_180: return 180;
            case ExifInterface.ORIENTATION_ROTATE_270: return 270;
            default: return 0;
        }
    }

    /**
     * Draws each page at the printer's own width.
     * @return true if a page is much wider than a slip (an A4 page), so its text will be tiny.
     */
    static boolean render(File f, int width, int limit, Page to) throws IOException {
        if (isDots(f)) {
            renderDots(f, width, limit, to);
            return false;
        }
        if (!isPdf(f)) {
            to.draw(picture(f, width), true); // the whole picture: cutting "blank" rows would lose pale ones
            return false;
        }
        boolean large = false;
        try (ParcelFileDescriptor fd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
             PdfRenderer pdf = new PdfRenderer(fd)) {
            for (int i = 0; i < Math.min(limit, pdf.getPageCount()); i++) {
                try (PdfRenderer.Page p = pdf.openPage(i)) {
                    large |= p.getWidth() >= 300;
                    // Print screens often set the slip small in the middle of the paper,
                    // too fine to print. So find the writing first, then draw just that, full width.
                    float base = width / (float) p.getWidth();
                    Bitmap look = blank(width, Math.round(p.getHeight() * base));
                    Matrix m = new Matrix();
                    m.setScale(base, base);
                    p.render(look, null, m, PdfRenderer.Page.RENDER_MODE_FOR_PRINT);
                    Rect ink = Slip.ink(look);
                    if (ink == null) continue; // a blank page would only waste paper
                    float zoom = Math.min((width - 2 * PAD) / (float) ink.width(), 12);
                    Bitmap page = blank(width, Math.min(20000, Math.round(ink.height() * zoom) + 2 * PAD));
                    m.setScale(base * zoom, base * zoom);
                    m.postTranslate((width - ink.width() * zoom) / 2 - ink.left * zoom, PAD - ink.top * zoom);
                    p.render(page, null, m, PdfRenderer.Page.RENDER_MODE_FOR_PRINT);
                    to.draw(page, false);
                }
            }
        }
        return large;
    }
}
