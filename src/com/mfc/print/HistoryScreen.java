package com.mfc.print;

import android.app.AlertDialog;
import android.graphics.Typeface;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/** Past bills by day, newest first, each day with what it came to. */
final class HistoryScreen {
    private static final int PAGE = 100;
    private final MainActivity owner;

    HistoryScreen(MainActivity owner) { this.owner = owner; }

    interface Picked { void open(Bill bill); }

    void show(Picked picked) {
        LinearLayout form = owner.shop.form();
        AlertDialog dialog = new AlertDialog.Builder(owner).setTitle("History").setView(owner.scroller(form))
            .setNegativeButton("Close", null).show();
        TimeZone zone = TimeZone.getDefault();
        more(form, dialog, picked, 0, -1, zone, owner.store.days(zone));
        if (form.getChildCount() == 0) text(form, "No saved bills yet. A bill is saved when you print or share it.", 16);
    }

    private void more(LinearLayout form, AlertDialog dialog, Picked picked, int offset, long last, TimeZone zone, Map<Long, Totals> days) {
        List<Bill> bills = owner.store.bills(offset, PAGE);
        SimpleDateFormat date = new SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault());
        for (Bill bill : bills) {
            long day = Totals.day(bill.time, zone);
            if (day != last) {
                last = day;
                Totals t = days.get(day);
                text(form, date.format(new Date(day)) + "  \u00b7  \u20b9" + Money.show(t.total, false), 17).setTypeface(Typeface.DEFAULT_BOLD);
                text(form, "Cash \u20b9" + Money.show(t.cash, false) + "   UPI \u20b9" + Money.show(t.upi, false)
                    + "   Due \u20b9" + Money.show(t.due, false), 14);
            }
            String state = bill.cancelled ? "  \u00b7  Cancelled" : bill.paid.equals("Due") ? "  \u00b7  Due" : "";
            form.addView(owner.shop.link("Bill " + bill.number + (bill.customer.isEmpty() ? "" : "  \u00b7  " + bill.customer)
                + "  \u00b7  \u20b9" + Money.show(bill.total(), false) + state, () -> {
                    dialog.dismiss();
                    picked.open(bill);
                }));
        }
        if (bills.size() < PAGE) return;
        TextView next = owner.shop.link("Show more", () -> { });
        final long end = last;
        next.setOnClickListener(v -> {
            form.removeView(next);
            more(form, dialog, picked, offset + PAGE, end, zone, days);
        });
        form.addView(next);
    }

    private TextView text(LinearLayout form, String value, int size) {
        TextView t = owner.text(form, value, size, MainActivity.INK);
        t.setPadding(0, owner.dp(size > 14 ? 12 : 0), 0, 0);
        return t;
    }
}
