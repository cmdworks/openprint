package com.mfc.print;

import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

/** What a day's bills come to, by how they were paid. */
final class Totals {
    long cash, upi, due, total;
    int count;

    void add(long paise, String paid, boolean cancelled) {
        if (cancelled) return;
        if (paid.equals("UPI")) upi += paise;
        else if (paid.equals("Due")) due += paise;
        else cash += paise;
        total += paise;
        count++;
    }

    static Totals of(List<Bill> bills) {
        Totals t = new Totals();
        for (Bill b : bills) t.add(b.total(), b.paid, b.cancelled);
        return t;
    }

    /** The midnight that began this moment's day. */
    static long day(long time, TimeZone zone) {
        Calendar c = Calendar.getInstance(zone);
        c.setTimeInMillis(time);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }
}
