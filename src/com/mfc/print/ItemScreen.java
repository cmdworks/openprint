package com.mfc.print;

import android.app.AlertDialog;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.TextView;

/** The list of saved items: add, change and delete. */
final class ItemScreen {
    private final MainActivity owner;

    ItemScreen(MainActivity owner) { this.owner = owner; }

    /** @param changed run after every change, so the Bill tab keeps up. */
    void list(Runnable changed) {
        LinearLayout form = owner.shop.form();
        AlertDialog list = new AlertDialog.Builder(owner).setTitle("Saved items").setView(owner.scroller(form))
            .setPositiveButton("Add item", null).setNegativeButton("Close", null).show();
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            form.removeAllViews();
            for (Item item : owner.store.items())
                form.addView(owner.shop.link(item.name + "  \u00b7  \u20b9" + Money.show(item.price, false) + " / " + item.unit + (item.stock == null ? "" : "  \u00b7  " + item.left()),
                    () -> edit(item, item.code, () -> { fill[0].run(); changed.run(); })));
            if (form.getChildCount() == 0) {
                TextView empty = new TextView(owner);
                empty.setText("No saved items yet. Add what you sell often, to bill it with one tap.");
                empty.setTextSize(16);
                form.addView(empty);
            }
        };
        fill[0].run();
        list.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> edit(null, "", () -> { fill[0].run(); changed.run(); }));
    }

    /** @param code the barcode to start with, such as one just scanned that no item has. */
    void edit(Item old, String code, Runnable done) {
        LinearLayout form = owner.shop.form();
        EditText name = owner.shop.field(form, "Item name", old == null ? "" : old.name, 60);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        RadioGroup units = owner.bills.units(form, old == null ? "pcs" : old.unit);
        EditText price = owner.bills.number(form, "Price in rupees", old == null ? "" : Money.show(old.price, false).replace(",", ""));
        String count = old == null || old.stock == null ? "" : Money.quantity(old.stock);
        EditText stock = owner.bills.number(form, "In stock (leave empty if you do not count it)", count);
        EditText bars = owner.shop.field(form, "Barcode (optional)", code, 40);
        bars.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        form.addView(owner.shop.link("Scan the barcode", () -> owner.scan(bars::setText)));
        AlertDialog.Builder builder = owner.shop.dialog(old == null ? "New item" : "Change item", form);
        if (old != null) builder.setNeutralButton("Delete", (d, w) -> new AlertDialog.Builder(owner)
            .setMessage("Delete " + old.name + " from saved items? Saved bills are not changed.")
            .setPositiveButton("Delete", (d2, w2) -> {
                owner.store.remove(old.id);
                done.run();
            })
            .setNegativeButton("Keep", null)
            .show());
        AlertDialog dialog = builder.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> { // stays open on a mistake
            EditText asked = price;
            try {
                long each = Money.parse(ShopScreen.text(price), 2);
                asked = stock;
                String left = ShopScreen.text(stock); // one below zero, from selling more than was counted, may stay
                Long much = left.isEmpty() ? null : left.equals(count) ? old.stock : (Long) Money.parse(left, 3);
                asked = name;
                Item same = owner.store.find(ShopScreen.text(bars));
                if (same != null && (old == null || same.id != old.id)) asked = bars;
                owner.store.keep(new Item(old == null ? 0 : old.id, ShopScreen.text(name), BillScreen.chosen(units), each, ShopScreen.text(bars), much));
                dialog.dismiss();
                done.run();
            } catch (IllegalArgumentException e) {
                ShopScreen.wrong(asked, e.getMessage());
            }
        });
    }
}
