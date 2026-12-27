package com.mfc.print;

import java.util.Locale;

/** Something the shop sells often: its name, unit and price. */
final class Item {
    final long id; // 0 until kept
    final String name, unit;
    final long price; // paise

    Item(long id, String name, String unit, long price) {
        this.id = id;
        this.name = name.trim();
        this.unit = unit;
        this.price = price;
        if (!unit.matches("pcs|kg|litre")) throw new IllegalArgumentException("The unit is pcs, kg or litre");
        if (this.name.isEmpty()) throw new IllegalArgumentException("Type the item's name");
        if (price < 0 || price > Money.MAX) throw new IllegalArgumentException("The price is from 0 to " + Money.show(Money.MAX, true));
    }

    static boolean matches(String name, String search) {
        return name.toLowerCase(Locale.ROOT).contains(search.trim().toLowerCase(Locale.ROOT));
    }
}
