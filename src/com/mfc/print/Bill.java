package com.mfc.print;

import java.util.ArrayList;
import java.util.List;

/** One bill, with the shop's details as they were when it was made. */
final class Bill {
    static final int MAX_LINES = 100; // keeps the printed picture under Doc's height limit

    static final class Line {
        final String name, unit;
        final long quantity, rate; // thousandths, paise

        Line(String name, long quantity, String unit, long rate) {
            this.name = name.trim().isEmpty() ? "Item" : name.trim();
            this.quantity = quantity;
            this.unit = unit;
            this.rate = rate;
            if (quantity <= 0) throw new IllegalArgumentException("The quantity must be more than zero");
            if (rate < 0) throw new IllegalArgumentException("The rate cannot be below zero");
            try {
                if (total() > Money.MAX) throw new ArithmeticException();
            } catch (ArithmeticException e) {
                throw new IllegalArgumentException("The amount is over the limit of " + Money.show(Money.MAX, true));
            }
        }

        /** To the nearest paisa, half a paisa going up. */
        long total() { return Math.addExact(Math.multiplyExact(quantity, rate), 500) / 1000; }
    }

    int number; // 0 until saved
    long time;
    String customer = "", shop = "", address = "", phone = "", upi = "", closing = "";
    Style style = new Style("simple");
    String paid = "Cash"; // or "UPI" or "Due"; this and cancelled are all that may change once saved
    boolean cancelled;
    final List<Line> lines = new ArrayList<>();

    void add(Line line) {
        if (lines.size() >= MAX_LINES) throw new IllegalArgumentException("A bill can have at most " + MAX_LINES + " items");
        check(total() + line.total());
        lines.add(line);
    }

    /** Replaces a line, keeping the old one if the new total would be too large. */
    void put(int at, Line line) {
        check(total() - lines.get(at).total() + line.total());
        lines.set(at, line);
    }

    private static void check(long total) {
        if (total > Money.MAX) throw new IllegalArgumentException("The bill is over the limit of " + Money.show(Money.MAX, true));
    }

    long total() {
        long sum = 0;
        for (Line line : lines) sum += line.total();
        return sum;
    }
}
