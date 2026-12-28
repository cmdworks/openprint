package com.mfc.print;

import java.util.Locale;

/** Something the shop sells often: its name, unit and price, and if wanted its barcode and how much is left. */
final class Item {
    final long id; // 0 until kept
    final String name, unit;
    final long price; // paise
    final String code; // the barcode, or ""
    final Long stock; // thousandths, below zero if more was sold than counted; null if not counted

    Item(long id, String name, String unit, long price, String code, Long stock) {
        this.code = code(code);
        this.stock = stock;
        this.id = id;
        this.name = name.trim();
        this.unit = unit;
        this.price = price;
        if (!unit.matches("pcs|kg|litre")) throw new IllegalArgumentException("The unit is pcs, kg or litre");
        if (this.name.isEmpty()) throw new IllegalArgumentException("Type the item's name");
        if (price < 0 || price > Money.MAX) throw new IllegalArgumentException("The price is from 0 to " + Money.show(Money.MAX, true));
    }

    /** A UPC-A code is an EAN-13 code without its first 0; some scanners send that 0 and some do not. */
    static String code(String typed) {
        typed = typed.trim();
        return typed.matches("[0-9]{12}") ? "0" + typed : typed;
    }

    String left() { return stock == null ? "" : stock <= 0 ? "none left" : Money.quantity(stock) + " left"; }

    static boolean matches(String name, String search) {
        return name.toLowerCase(Locale.ROOT).contains(search.trim().toLowerCase(Locale.ROOT));
    }
}
