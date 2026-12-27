package com.mfc.print;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import io.nayuki.qrcodegen.QrCode;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Draws a saved bill as a picture, so any script the phone shows will print. */
final class BillSlip {
    private final int width;
    private final float size;
    private final List<Part> parts = new ArrayList<>();
    private final List<Integer> tops = new ArrayList<>();
    private int height;

    private interface Part { void draw(Canvas c, int top); }

    private BillSlip(int width) {
        this.width = width;
        size = width / 19f;
    }

    /** @param width printable dots: 384 on 58 mm paper, 576 on 80 mm. */
    static Bitmap draw(Bill bill, int width) {
        BillSlip slip = new BillSlip(width);
        slip.middle(bill.shop, 1.4f);
        slip.middle(bill.address, 1);
        slip.middle(bill.phone, 1);
        slip.rule();
        slip.row("Bill " + bill.number, new SimpleDateFormat("d MMM, h:mm a", Locale.getDefault()).format(new Date(bill.time)), 1);
        if (!bill.customer.isEmpty()) slip.text(bill.customer, 1, Layout.Alignment.ALIGN_NORMAL);
        slip.rule();
        for (Bill.Line line : bill.lines) {
            slip.text(line.name, 1, Layout.Alignment.ALIGN_NORMAL);
            slip.row(Money.quantity(line.quantity) + " " + line.unit + " × " + Money.show(line.rate, false), Money.show(line.total(), false), 1);
        }
        slip.rule();
        slip.row("TOTAL", "₹" + Money.show(bill.total(), false), 1.35f);
        slip.code(Upi.link(bill));
        slip.space(slip.size / 2);
        slip.middle("Thank you", 1);
        slip.space(slip.size / 2);

        Bitmap bmp = Bitmap.createBitmap(width, slip.height, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.drawColor(Color.WHITE);
        for (int i = 0; i < slip.parts.size(); i++) slip.parts.get(i).draw(c, slip.tops.get(i));
        return bmp;
    }

    private void part(int tall, Part part) {
        tops.add(height);
        parts.add(part);
        height += tall;
    }

    private TextPaint paint(float scale) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.BLACK);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(size * scale);
        return p;
    }

    private static StaticLayout wrap(String text, TextPaint p, int wide, Layout.Alignment align) {
        return StaticLayout.Builder.obtain(text, 0, text.length(), p, wide).setAlignment(align).build();
    }

    private void text(String text, float scale, Layout.Alignment align) {
        StaticLayout layout = wrap(text, paint(scale), width, align);
        part(layout.getHeight(), (c, top) -> {
            c.save();
            c.translate(0, top);
            layout.draw(c);
            c.restore();
        });
    }

    private void middle(String text, float scale) {
        if (!text.isEmpty()) text(text, scale, Layout.Alignment.ALIGN_CENTER);
    }

    /** Words on the left, wrapping short of the amount on the right. */
    private void row(String left, String right, float scale) {
        TextPaint p = paint(scale);
        float taken = p.measureText(right);
        StaticLayout layout = wrap(left, p, Math.max(1, (int) (width - taken - size / 2)), Layout.Alignment.ALIGN_NORMAL);
        part(layout.getHeight(), (c, top) -> {
            c.save();
            c.translate(0, top);
            layout.draw(c);
            c.drawText(right, width - taken, layout.getLineBaseline(layout.getLineCount() - 1), p);
            c.restore();
        });
    }

    private void space(float tall) { part((int) tall, (c, top) -> { }); }

    private void rule() {
        part((int) size, (c, top) -> c.drawRect(0, top + size / 2, width, top + size / 2 + 2, paint(1)));
    }

    /** The QR code in whole dots, with its white border, so phones can read it. */
    private void code(String link) {
        if (link == null) return;
        QrCode qr = QrCode.encodeText(link, QrCode.Ecc.MEDIUM);
        int dot = Math.max(1, Math.min(8, width / (qr.size + 8))), side = (qr.size + 8) * dot;
        part(side, (c, top) -> {
            Paint p = new Paint(); // no smoothing: edges must stay sharp
            p.setColor(Color.BLACK);
            int left = (width - side) / 2 + 4 * dot;
            for (int y = 0; y < qr.size; y++)
                for (int x = 0; x < qr.size; x++)
                    if (qr.getModule(x, y)) c.drawRect(left + x * dot, top + (4 + y) * dot, left + (x + 1) * dot, top + (5 + y) * dot, p);
        });
    }
}
