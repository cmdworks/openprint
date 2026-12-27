package com.mfc.print;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.pdf.PdfDocument;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.print.PageRange;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintDocumentInfo;
import android.print.PrintManager;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/** Hands a bill to Android's printing as A4 pages, so an office printer's own plug-in can print it. */
final class PagePrint extends PrintDocumentAdapter {
    private static final int WIDE = 595, TALL = 842, EDGE = 36, BILL = 320; // points
    private final Bitmap bill;
    private final String name;

    private PagePrint(Bitmap bill, String name) {
        this.bill = bill;
        this.name = name;
    }

    static void print(Context c, Bitmap bill, String name) {
        ((PrintManager) c.getSystemService(Context.PRINT_SERVICE)).print(name, new PagePrint(bill, name),
            new PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build());
    }

    private int pages() {
        // shortcut: a long bill is sliced by height, which may cut through a line; break between items if it matters
        return (int) Math.ceil(bill.getHeight() * (double) BILL / bill.getWidth() / (TALL - 2 * EDGE));
    }

    @Override public void onLayout(PrintAttributes old, PrintAttributes now, CancellationSignal cancel, LayoutResultCallback done, Bundle extras) {
        if (cancel.isCanceled()) done.onLayoutCancelled();
        else done.onLayoutFinished(new PrintDocumentInfo.Builder(name + ".pdf")
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).setPageCount(pages()).build(), true);
    }

    @Override public void onWrite(PageRange[] ranges, ParcelFileDescriptor to, CancellationSignal cancel, WriteResultCallback done) {
        PdfDocument pdf = new PdfDocument();
        try (OutputStream out = new FileOutputStream(to.getFileDescriptor())) {
            float tall = bill.getHeight() * (float) BILL / bill.getWidth(), body = TALL - 2 * EDGE, left = (WIDE - BILL) / 2f;
            for (int i = 0; i < pages(); i++) {
                PdfDocument.Page page = pdf.startPage(new PdfDocument.PageInfo.Builder(WIDE, TALL, i + 1).create());
                page.getCanvas().clipRect(0, EDGE, WIDE, TALL - EDGE);
                float top = EDGE - i * body;
                page.getCanvas().drawBitmap(bill, null, new RectF(left, top, left + BILL, top + tall), new Paint(Paint.FILTER_BITMAP_FLAG));
                pdf.finishPage(page);
            }
            pdf.writeTo(out);
            done.onWriteFinished(new PageRange[] {PageRange.ALL_PAGES});
        } catch (IOException e) {
            done.onWriteFailed(e.getMessage());
        } finally {
            pdf.close();
        }
    }
}
