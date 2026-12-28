package com.mfc.print;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.List;

/** The Bill tab and its dialogs. */
final class BillScreen {
    private final MainActivity owner;
    private static final String[] UNITS = {"pcs", "kg", "litre"};
    private final BillStore store;
    private final ShopScreen shop;
    private Bill bill; // saved once it has a number, and then never changed
    private LinearLayout content;
    private Button share, print;
    private TextView total;
    private File slip; // the last bill drawn for printing
    private String slipMade;
    private boolean scanning; // a scanner is typing, so keep its box ready

    BillScreen(MainActivity owner, ShopScreen shop) {
        this.owner = owner;
        this.shop = shop;
        store = owner.store;
        bill = store.draft();
    }

    View view() {
        LinearLayout screen = owner.column();
        screen.setPadding(owner.dp(16), 0, owner.dp(16), owner.dp(12));
        content = owner.column();
        ScrollView scroll = new ScrollView(owner);
        scroll.addView(content);
        screen.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout sum = new LinearLayout(owner);
        sum.setGravity(Gravity.CENTER_VERTICAL);
        sum.setPadding(owner.dp(16), owner.dp(8), owner.dp(16), owner.dp(8));
        sum.setBackground(owner.round(Color.WHITE, 14));
        sum.addView(label("Total", 16, MainActivity.INK), new LinearLayout.LayoutParams(0, -2, 1));
        total = label("", 28, MainActivity.INK);
        total.setTypeface(Typeface.DEFAULT_BOLD);
        sum.addView(total);
        LinearLayout.LayoutParams above = new LinearLayout.LayoutParams(-1, -2);
        above.topMargin = above.bottomMargin = owner.dp(8);
        screen.addView(sum, above);
        LinearLayout buttons = new LinearLayout(owner);
        share = owner.button("Share", Color.WHITE, MainActivity.BLUE, v -> withShop(this::share));
        print = owner.button("Print", MainActivity.BLUE, Color.WHITE, v -> withShop(this::print));
        LinearLayout.LayoutParams left = new LinearLayout.LayoutParams(0, owner.dp(54), 1);
        left.rightMargin = owner.dp(8);
        buttons.addView(share, left);
        buttons.addView(print, new LinearLayout.LayoutParams(0, owner.dp(54), 1));
        screen.addView(buttons);
        return screen;
    }

    void refresh() {
        content.removeAllViews();
        boolean saved = bill.number != 0;

        LinearLayout head = new LinearLayout(owner);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView number = label("Bill " + (saved ? bill.number : store.next()), 18, MainActivity.INK);
        head.addView(number, new LinearLayout.LayoutParams(0, -2, 1));
        TextView history = shop.link("History", () -> new HistoryScreen(owner).show(this::open));
        history.setPadding(0, 0, owner.dp(20), 0);
        head.addView(history);
        head.addView(shop.link("New bill", this::askNew));
        content.addView(head);

        EditText customer = shop.field(content, "Customer (optional)", bill.customer, 60);
        customer.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        customer.setMinHeight(owner.dp(48));
        customer.setTextSize(16);
        customer.setBackground(owner.round(Color.WHITE, 14));
        customer.setPadding(owner.dp(16), 0, owner.dp(16), 0);
        ((LinearLayout.LayoutParams) customer.getLayoutParams()).bottomMargin = owner.dp(8);
        customer.setEnabled(!saved);
        customer.addTextChangedListener(changed(() -> {
            bill.customer = ShopScreen.text(customer);
            store.keep(bill);
        }));

        if (!saved) saleGrid();

        LinearLayout card = owner.card(content);
        if (bill.lines.isEmpty()) {
            TextView empty = label("No items yet", 16, MainActivity.GREY);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, owner.dp(24), 0, owner.dp(8));
            card.addView(empty);
        }
        for (int i = 0; i < bill.lines.size(); i++) {
            final int at = i;
            Bill.Line line = bill.lines.get(i);
            LinearLayout row = new LinearLayout(owner);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(owner.dp(52));
            row.addView(label(line.name + "\n" + Money.quantity(line.quantity) + " " + line.unit + " × " + Money.show(line.rate, false), 16, MainActivity.INK),
                new LinearLayout.LayoutParams(0, -2, 1));
            TextView amount = label(Money.show(line.total(), true), 16, MainActivity.INK);
            amount.setTypeface(Typeface.DEFAULT_BOLD);
            row.addView(amount);
            if (!saved) {
                row.setOnClickListener(v -> editLine(at, null));
                owner.press(row);
                row.setContentDescription("Change " + line.name + ", " + Money.quantity(line.quantity) + " " + line.unit
                    + ", " + Money.show(line.total(), true) + " rupees");
            }
            if (i > 0) owner.divider(card);
            card.addView(row);
        }
        if (!saved) {
            if (!bill.lines.isEmpty()) owner.divider(card);
            TextView add = shop.link("+ Other item", () -> editLine(-1, null));
            add.setGravity(Gravity.CENTER);
            add.setTypeface(Typeface.DEFAULT_BOLD);
            card.addView(add, new LinearLayout.LayoutParams(-1, owner.dp(52)));
        }

        total.setText("₹" + Money.show(bill.total(), true));
        LinearLayout payment = owner.card(content);
        if (bill.cancelled) {
            TextView note = label("Cancelled: left out of the day's totals", 16, MainActivity.GREY);
            note.setPadding(0, owner.dp(12), 0, owner.dp(12));
            payment.addView(note);
        } else {
            String[] ways = {"Cash", "UPI", "Due"};
            owner.choice(payment, "Payment", ways, java.util.Arrays.asList(ways).indexOf(bill.paid), i -> {
                bill.paid = ways[i];
                if (bill.number == 0) store.keep(bill);
                else store.mark(bill);
                refresh();
            });
        }
        if (saved && !bill.cancelled) content.addView(shop.link("Cancel bill", this::askCancel));
        if (saved) content.addView(shop.link("Copy to new bill", this::copy));
        if (!bill.lines.isEmpty()) content.addView(shop.link("Print on A4 paper (office printer)", () -> withShop(() -> {
            store.save(bill);
            refresh();
            PagePrint.print(owner, BillSlip.draw(bill, 576, ShopScreen.logo(owner)), "bill-" + bill.number);
        })));

        for (Button b : new Button[] {share, print}) {
            b.setEnabled(!bill.lines.isEmpty());
            b.setAlpha(bill.lines.isEmpty() ? 0.5f : 1f);
        }
    }

    /** Starts a new bill unless one is half written. */
    void fresh() {
        if (bill.number != 0) start(parked());
    }

    /** A saved bill from the history. An unfinished one stays kept, and "New bill" brings it back. */
    void open(Bill saved) {
        bill = saved;
        refresh();
    }

    /** The unfinished bill left behind when a saved one was opened, or an empty one. */
    private Bill parked() {
        Bill draft = store.draft();
        return draft.number == 0 ? draft : new Bill();
    }

    private void start(Bill next) {
        bill = next;
        store.keep(bill);
        refresh();
    }

    private void askNew() {
        if (bill.number != 0 || bill.lines.isEmpty()) {
            start(bill.number != 0 ? parked() : new Bill());
            return;
        }
        new AlertDialog.Builder(owner)
            .setMessage("Throw away this unfinished bill?")
            .setPositiveButton("Throw away", (d, w) -> start(new Bill()))
            .setNegativeButton("Keep", null)
            .show();
    }

    private void askCancel() {
        new AlertDialog.Builder(owner)
            .setMessage("Cancel bill " + bill.number + "? It keeps its number, and cannot be brought back.")
            .setPositiveButton("Cancel the bill", (d, w) -> {
                bill.cancelled = true;
                store.mark(bill);
                refresh();
            })
            .setNegativeButton("Keep", null)
            .show();
    }

    private void copy() {
        if (parked().lines.isEmpty()) replaceWithCopy();
        else new AlertDialog.Builder(owner)
            .setMessage("Replace the unfinished bill with this copy?")
            .setPositiveButton("Replace", (d, w) -> replaceWithCopy())
            .setNegativeButton("Keep", null)
            .show();
    }

    private void replaceWithCopy() {
        Bill next = new Bill();
        next.customer = bill.customer;
        next.lines.addAll(bill.lines);
        start(next);
    }

    /** Saved items as large buttons, two across, and a box to find one by name or barcode. */
    private void saleGrid() {
        List<Item> items = store.items();
        if (items.isEmpty()) {
            LinearLayout row = new LinearLayout(owner);
            row.addView(shop.link("Save the items you sell often", () -> owner.itemList()), new LinearLayout.LayoutParams(0, -2, 1));
            row.addView(shop.link("Scan", () -> owner.scan(this::scanned)));
            content.addView(row);
            return;
        }
        LinearLayout find = new LinearLayout(owner);
        EditText search = shop.field(find, "Search or scan", "", 60);
        search.setLayoutParams(new LinearLayout.LayoutParams(0, owner.dp(48), 1));
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setImeOptions(EditorInfo.IME_ACTION_DONE);
        search.setOnEditorActionListener((v, action, key) -> { // a cable or Bluetooth scanner types the number, then Enter
            String typed = ShopScreen.text(search);
            if (store.find(typed) == null && !typed.matches("[0-9]{6,}")) return false; // just a search
            if (key == null || key.getAction() == KeyEvent.ACTION_DOWN) search.post(() -> {
                scanning = true;
                scanned(typed);
            });
            return true;
        });
        // letting go of Enter reaches the box made after the scan, and would move on to the next button
        search.setOnKeyListener((v, key, event) -> key == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_UP);
        if (scanning) search.post(search::requestFocus); // ready for the next one, once it is on the screen
        scanning = false;
        TextView scan = shop.link("Scan", () -> owner.scan(this::scanned));
        scan.setContentDescription("Scan a barcode with the camera");
        scan.setPadding(owner.dp(16), 0, owner.dp(8), 0);
        find.addView(scan);
        content.addView(find);
        LinearLayout grid = owner.column();
        content.addView(grid);
        Runnable fill = () -> {
            grid.removeAllViews();
            String wanted = search.getText().toString();
            LinearLayout row = null;
            for (Item item : items) {
                if (!Item.matches(item.name, wanted)) continue;
                if (row == null || row.getChildCount() == 2) {
                    row = new LinearLayout(owner);
                    grid.addView(row);
                }
                Button b = owner.button(item.name + "\n\u20b9" + Money.show(item.price, false) + " / " + item.unit + (item.stock == null ? "" : "\n" + item.left()),
                    Color.WHITE, MainActivity.INK, v -> editLine(-1, item));
                b.setTextSize(15);
                b.setMinHeight(owner.dp(60));
                LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, -1, 1);
                half.setMargins(row.getChildCount() == 0 ? 0 : owner.dp(8), owner.dp(8), 0, 0);
                row.addView(b, half);
            }
            if (row != null && row.getChildCount() == 1) // keep a lone button half as wide
                row.addView(new View(owner), new LinearLayout.LayoutParams(0, -1, 1)); // a fixed height would shrink the row to it
        };
        search.addTextChangedListener(changed(fill));
        fill.run();
    }

    /** Puts a scanned item on the bill: one piece at once, or a weight to type. */
    private void scanned(String code) {
        if (bill.number != 0) return; // saved while the camera was open
        Item item = store.find(code);
        if (item == null) {
            refresh(); // empties the box, or the next scan would be added to this one
            new AlertDialog.Builder(owner).setMessage("No saved item has the barcode " + code + ".")
                .setPositiveButton("Save as new item", (d, w) -> owner.items.edit(null, code, () -> scanned(code)))
                .setNegativeButton("Close", null).show();
        } else if (!item.unit.equals("pcs")) {
            refresh();
            editLine(-1, item);
        } else {
            try {
                bill.sell(item);
                start(bill);
                Toast.makeText(owner, item.name + " added", Toast.LENGTH_SHORT).show();
            } catch (IllegalArgumentException e) {
                say(e.getMessage());
            }
        }
    }

    /**
     * @param at the line to change, or -1 for a new one.
     * @param preset a saved item to start a new line from, or null.
     */
    private void editLine(int at, Item preset) {
        Bill.Line old = at < 0 ? null : bill.lines.get(at);
        LinearLayout form = shop.form();
        EditText name = shop.field(form, "Item name (optional)", old != null ? old.name : preset != null ? preset.name : "", 60);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        EditText quantity = number(form, "Quantity", old == null ? "1" : Money.quantity(old.quantity));
        String chosen = old != null ? old.unit : preset != null ? preset.unit : bill.lines.isEmpty() ? UNITS[0] : bill.lines.get(bill.lines.size() - 1).unit;
        RadioGroup units = units(form, chosen);
        EditText rate = number(form, "Rate in rupees", old != null ? Money.show(old.rate, false).replace(",", "") : preset != null ? Money.show(preset.price, false).replace(",", "") : "");
        TextView sum = label("", 18, MainActivity.INK);
        form.addView(sum);
        Runnable add = () -> {
            try {
                sum.setText("= ₹" + Money.show(new Bill.Line("", Money.parse(ShopScreen.text(quantity), 3), "", Money.parse(ShopScreen.text(rate), 2)).total(), true));
            } catch (IllegalArgumentException e) {
                sum.setText("");
            }
        };
        quantity.addTextChangedListener(changed(add));
        rate.addTextChangedListener(changed(add));
        add.run();

        AlertDialog.Builder builder = shop.dialog(old == null ? "Add item" : "Change item", form);
        if (old != null) builder.setNeutralButton("Remove", (d, w) -> {
            bill.lines.remove(at);
            start(bill);
        });
        AlertDialog dialog = builder.show();
        if (preset != null) { // only the quantity is left to type
            dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
            quantity.requestFocus();
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> { // stays open on a mistake
            EditText asked = quantity;
            try {
                long much = Money.parse(ShopScreen.text(quantity), 3);
                asked = rate;
                long each = Money.parse(ShopScreen.text(rate), 2);
                Bill.Line line = new Bill.Line(ShopScreen.text(name), much, chosen(units), each, old != null ? old.item : preset != null ? preset.id : 0);
                if (at < 0) bill.add(line);
                else bill.put(at, line);
                dialog.dismiss();
                start(bill);
            } catch (IllegalArgumentException e) {
                ShopScreen.wrong(asked, e.getMessage());
            }
        });
    }

    RadioGroup units(LinearLayout form, String chosen) {
        RadioGroup units = new RadioGroup(owner);
        units.setOrientation(LinearLayout.HORIZONTAL);
        for (String unit : UNITS) {
            RadioButton button = new RadioButton(owner);
            button.setId(View.generateViewId());
            button.setText(unit);
            button.setMinHeight(owner.dp(48));
            button.setPadding(0, 0, owner.dp(16), 0);
            units.addView(button);
            if (unit.equals(chosen)) units.check(button.getId());
        }
        form.addView(units);
        return units;
    }

    static String chosen(RadioGroup units) {
        return ((RadioButton) units.findViewById(units.getCheckedRadioButtonId())).getText().toString();
    }

    /** A number keyboard that still lets Bengali or Hindi digits in. */
    EditText number(LinearLayout form, String hint, String value) {
        TextView name = label(hint, 13, MainActivity.GREY); // a filled-in number says nothing by itself
        name.setPadding(owner.dp(4), owner.dp(8), 0, 0);
        form.addView(name);
        EditText field = shop.field(form, "", value, 12);
        field.setId(View.generateViewId());
        name.setLabelFor(field.getId());
        field.setRawInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        field.setSelectAllOnFocus(true);
        return field;
    }

    private void withShop(Runnable then) {
        if (BillStore.shop(owner).getString("name", "").isEmpty()) shop.edit(then);
        else then.run();
    }

    private void print() {
        store.save(bill);
        refresh();
        int width = owner.paper(), dark = owner.darkness();
        String made = bill.number + " " + width + " " + dark + " " + bill.paid + bill.cancelled + " " + new File(owner.getFilesDir(), "logo.png").lastModified();
        try {
            if (slip == null || !slip.exists() || !made.equals(slipMade)) {
                slip = Doc.save(owner, BillSlip.draw(bill, width, ShopScreen.logo(owner)), dark);
                slipMade = made;
            }
        } catch (IOException e) {
            say("Could not make the bill's picture: " + e.getMessage());
            return;
        }
        owner.printSlip(slip);
    }

    private void share() {
        store.save(bill);
        refresh();
        for (File old : ShareProvider.folder(owner).listFiles()) old.delete();
        File picture = new File(ShareProvider.folder(owner), "bill-" + bill.number + ".png");
        try (OutputStream out = new FileOutputStream(picture)) {
            Bitmap slip = BillSlip.draw(bill, 576, ShopScreen.logo(owner));
            Bitmap page = Bitmap.createBitmap(slip.getWidth() + 48, slip.getHeight() + 48, Bitmap.Config.ARGB_8888);
            page.eraseColor(Color.WHITE); // a margin, so chat apps do not cut into the writing
            new Canvas(page).drawBitmap(slip, 24, 24, null);
            if (!page.compress(Bitmap.CompressFormat.PNG, 100, out)) throw new IOException("the picture was not written");
        } catch (IOException e) {
            say("Could not make the bill's picture: " + e.getMessage());
            return;
        }
        Uri uri = Uri.parse("content://" + ShareProvider.AUTHORITY + "/" + picture.getName());
        Intent send = new Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(ClipData.newRawUri(null, uri));
        owner.startActivity(Intent.createChooser(send, "Share bill " + bill.number));
    }

    private void say(String what) { new AlertDialog.Builder(owner).setMessage(what).setPositiveButton("OK", null).show(); }

    private TextView label(String value, int size, int colour) {
        TextView t = new TextView(owner);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(colour);
        return t;
    }

    private static TextWatcher changed(Runnable then) {
        return new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) { then.run(); }
        };
    }
}
