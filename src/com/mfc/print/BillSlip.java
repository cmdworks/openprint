package com.mfc.print;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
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

    private BillSlip(int width, float size) {
        this.width = width;
        this.size = size;
    }

    /**
     * @param width printable dots: 384 on 58 mm paper, 576 on 80 mm.
     * @param logo the shop's, or null. A bill numbered 0 is a test print: it has no number and no QR code.
     */
    static Bitmap draw(Bill bill, int width, Bitmap logo) {
        Style style = bill.style;
        boolean small = style.id.equals("small");
        BillSlip slip = new BillSlip(width, width / (small ? 22f : 19f));
        String title = style.title(bill.shop);
        String number = bill.number == 0 ? "TEST" : (small ? "#" : "Bill ") + bill.number;
        String time = new SimpleDateFormat("d MMM, h:mm a", Locale.getDefault()).format(new Date(bill.time));

        if (style.logo && logo != null) slip.picture(logo);
        TextPaint heading = slip.paint(1.4f);
        boolean shared = small && Style.oneLine(heading.measureText(title), slip.paint(1).measureText(number), slip.size / 2, width);
        if (shared) slip.row(title, number, 1);
        else slip.middle(title, 1.4f);
        if (style.contact) {
            slip.middle(bill.address, 1);
            slip.middle(bill.phone, 1);
        }
        slip.rule();
        if (shared) slip.text(time, 1, Layout.Alignment.ALIGN_NORMAL);
        else slip.row(number, time, 1);
        if (style.customer && !bill.customer.isEmpty()) slip.text(bill.customer, 1, Layout.Alignment.ALIGN_NORMAL);
        slip.rule();

        if (style.id.equals("table")) slip.table(bill.lines);
        else for (Bill.Line line : bill.lines) slip.line(line, small);

        slip.rule();
        slip.row("TOTAL", "\u20B9" + Money.show(bill.total(), false), small ? 1.2f : 1.35f);
        slip.text(bill.paid.equals("Due") ? "Due" : "Paid: " + bill.paid, 1, Layout.Alignment.ALIGN_NORMAL);
        if (bill.cancelled) slip.middle("CANCELLED", 1.6f);
        if (style.qr && bill.number != 0 && !bill.cancelled) slip.code(Upi.link(bill), 8);
        slip.space(slip.size / 2);
        slip.middle(style.ending(bill.closing), 1);
        slip.space(slip.size / 2);
        return slip.bitmap();
    }

    private Bitmap bitmap() {
        if (height > 20000) throw new IllegalArgumentException("Too long for one slip."); // Doc cannot show a taller one
        Bitmap bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.drawColor(Color.WHITE);
        for (int i = 0; i < parts.size(); i++) parts.get(i).draw(c, tops.get(i));
        return bmp;
    }

    static Bitmap note(String text, int width, float scale, boolean centre) {
        BillSlip slip = new BillSlip(width, width / 19f);
        slip.text(text, scale, centre ? Layout.Alignment.ALIGN_CENTER : Layout.Alignment.ALIGN_NORMAL);
        return slip.bitmap();
    }

    static Bitmap qr(String inside, String caption, int width) {
        BillSlip slip = new BillSlip(width, width / 19f);
        slip.code(inside, width); // as big as the paper allows
        slip.middle(caption, 1);
        return slip.bitmap();
    }

    /** @param bars "1" for black. Each is a whole number of dots wide, or scanners may not read it. */
    static Bitmap barcode(String bars, String number, String name, int width) {
        int dot = width / (bars.length() + 20); // 10 bars of white on each side
        if (dot < 2) throw new IllegalArgumentException("Too long for this paper. Use a shorter code.");
        BillSlip slip = new BillSlip(width, width / 19f);
        slip.middle(name, 1);
        int tall = width / 4, left = (width - bars.length() * dot) / 2;
        slip.part(tall, (c, top) -> {
            Paint p = new Paint();
            p.setColor(Color.BLACK);
            for (int i = 0; i < bars.length(); i++)
                if (bars.charAt(i) == '1') c.drawRect(left + i * dot, top, left + (i + 1) * dot, top + tall, p);
        });
        slip.middle(number, 1);
        return slip.bitmap();
    }

    /** One item: on a single line in the small style when it fits, else the name and then the sum. */
    private void line(Bill.Line line, boolean small) {
        String sum = Money.quantity(line.quantity) + (small ? "" : " " + line.unit + " ") + "\u00D7" + (small ? "" : " ") + Money.show(line.rate, false);
        String amount = Money.show(line.total(), false);
        TextPaint p = paint(1);
        if (small && Style.oneLine(p.measureText(line.name + " " + sum), p.measureText(amount), size / 2, width)) {
            row(line.name + " " + sum, amount, 1);
        } else {
            text(line.name, 1, Layout.Alignment.ALIGN_NORMAL);
            row(sum, amount, 1);
        }
    }

    /** Item, quantity, rate and amount in columns, each as wide as its widest value. */
    private void table(List<Bill.Line> lines) {
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[] {"Item", "Qty", "Rate", "Amt"});
        for (Bill.Line l : lines)
            rows.add(new String[] {l.name, Money.quantity(l.quantity) + (l.unit.equals("pcs") ? "" : l.unit),
                Money.show(l.rate, false), Money.show(l.total(), false)});
        TextPaint p = paint(1);
        float[] wide = new float[4];
        for (String[] row : rows)
            for (int i = 1; i < 4; i++) wide[i] = Math.max(wide[i], p.measureText(row[i]));
        float gap = size / 2, numbers = wide[1] + wide[2] + wide[3] + 2 * gap;
        if (numbers > width) { // huge sums: smaller digits rather than overlapping ones
            float fit = width / numbers;
            p.setTextSize(p.getTextSize() * fit);
            for (int i = 1; i < 4; i++) wide[i] *= fit;
            gap *= fit;
            numbers = width;
        }
        float room = width - numbers - gap;
        final float amountAt = width, rateAt = width - wide[3] - gap, quantityAt = rateAt - wide[2] - gap;
        for (String[] row : rows) {
            boolean own = room < width / 4f; // too little left for a name, so it takes its own line
            StaticLayout name = wrap(row[0], p, own ? width : (int) room, Layout.Alignment.ALIGN_NORMAL);
            int below = own ? name.getHeight() : 0;
            int tall = own ? name.getHeight() + (int) (p.getTextSize() * 1.35f) : name.getHeight();
            part(tall, (c, top) -> {
                c.save();
                c.translate(0, top);
                name.draw(c);
                float base = own ? below + p.getTextSize() : name.getLineBaseline(0);
                c.drawText(row[1], quantityAt - p.measureText(row[1]), base, p);
                c.drawText(row[2], rateAt - p.measureText(row[2]), base, p);
                c.drawText(row[3], amountAt - p.measureText(row[3]), base, p);
                c.restore();
            });
        }
    }

    private void picture(Bitmap logo) {
        float scale = Math.min(1, Math.min(width / 2f / logo.getWidth(), 200f / logo.getHeight()));
        int w = Math.max(1, Math.round(logo.getWidth() * scale)), h = Math.max(1, Math.round(logo.getHeight() * scale));
        part(h + (int) size / 2, (c, top) -> {
            Rect to = new Rect((width - w) / 2, top, (width - w) / 2 + w, top + h);
            c.drawBitmap(logo, null, to, new Paint(Paint.FILTER_BITMAP_FLAG));
        });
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
    private void code(String link, int biggest) {
        if (link == null) return;
        QrCode qr = QrCode.encodeText(link, QrCode.Ecc.MEDIUM);
        int dot = Math.max(1, Math.min(biggest, width / (qr.size + 8))), side = (qr.size + 8) * dot;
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
