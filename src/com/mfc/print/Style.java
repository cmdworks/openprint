package com.mfc.print;

import java.util.Arrays;

/** A bill template: which layout, its own words, and what it shows. */
final class Style {
    static final String[] IDS = {"simple", "table", "small"};

    final String id;
    String heading = "", closing = ""; // empty means the shop's own
    boolean logo = true, contact = true, customer = true, qr = true;

    Style(String id) { this.id = Arrays.asList(IDS).contains(id) ? id : IDS[0]; }

    String title(String shopName) { return heading.isEmpty() ? shopName : heading; }

    String ending(String shopClosing) {
        return !closing.isEmpty() ? closing : !shopClosing.isEmpty() ? shopClosing : "Thank you";
    }

    /** Whether two pieces of text fit side by side. */
    static boolean oneLine(float name, float rest, float gap, float width) { return name + gap + rest <= width; }
}
