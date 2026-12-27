package com.mfc.print;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/** The Bill tab and its dialogs. */
final class BillScreen {
    private final MainActivity owner;
    private static final String[] UNITS = {"pcs", "kg", "litre"};
    private final BillStore store;
    private Bill bill; // saved once it has a number, and then never changed
    private LinearLayout content;
    private Button share, print;
    private File slip; // the last bill drawn for printing
    private String slipMade;

    BillScreen(MainActivity owner) {
        this.owner = owner;
        store = new BillStore(owner);
        bill = store.draft();
    }

    View view() {
        LinearLayout screen = owner.column();
        screen.setPadding(owner.dp(16), 0, owner.dp(16), owner.dp(12));
        content = owner.column();
        ScrollView scroll = new ScrollView(owner);
        scroll.addView(content);
        screen.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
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
        head.addView(link("New bill", this::askNew));
        content.addView(head);

        EditText customer = field(content, "Customer (optional)", bill.customer, 60);
        customer.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        customer.setMinHeight(owner.dp(48));
        customer.setEnabled(!saved);
        customer.addTextChangedListener(changed(() -> {
            bill.customer = text(customer);
            store.keep(bill);
        }));

        LinearLayout card = owner.card(content);
        for (int i = 0; i < bill.lines.size(); i++) {
            final int at = i;
            Bill.Line line = bill.lines.get(i);
            LinearLayout row = new LinearLayout(owner);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(owner.dp(52));
            row.addView(label(line.name + "\n" + Money.quantity(line.quantity) + " " + line.unit + " × " + Money.show(line.rate, false), 16, MainActivity.INK),
                new LinearLayout.LayoutParams(0, -2, 1));
            row.addView(label(Money.show(line.total(), true), 16, MainActivity.INK));
            if (!saved) {
                row.setOnClickListener(v -> editLine(at));
                row.setContentDescription("Change " + line.name + ", " + Money.quantity(line.quantity) + " " + line.unit
                    + ", " + Money.show(line.total(), true) + " rupees");
            }
            if (i > 0) owner.divider(card);
            card.addView(row);
        }
        if (!saved) {
            if (!bill.lines.isEmpty()) owner.divider(card);
            card.addView(link("+ Add item", () -> editLine(-1)));
        }

        TextView total = label("TOTAL   ₹" + Money.show(bill.total(), true), 24, MainActivity.INK);
        total.setTypeface(Typeface.DEFAULT_BOLD);
        total.setGravity(Gravity.END);
        total.setPadding(0, owner.dp(16), owner.dp(4), owner.dp(8));
        content.addView(total);
        if (saved) content.addView(link("Copy to new bill", this::copy));

        for (Button b : new Button[] {share, print}) {
            b.setEnabled(!bill.lines.isEmpty());
            b.setAlpha(bill.lines.isEmpty() ? 0.5f : 1f);
        }
    }

    private void start(Bill next) {
        bill = next;
        store.keep(bill);
        refresh();
    }

    private void askNew() {
        if (bill.number != 0 || bill.lines.isEmpty()) {
            start(new Bill());
            return;
        }
        new AlertDialog.Builder(owner)
            .setMessage("Throw away this unfinished bill?")
            .setPositiveButton("Throw away", (d, w) -> start(new Bill()))
            .setNegativeButton("Keep", null)
            .show();
    }

    private void copy() {
        Bill next = new Bill();
        next.customer = bill.customer;
        next.lines.addAll(bill.lines);
        start(next);
    }

    /** @param at the line to change, or -1 for a new one. */
    private void editLine(int at) {
        Bill.Line old = at < 0 ? null : bill.lines.get(at);
        LinearLayout form = form();
        EditText name = field(form, "Item name (optional)", old == null ? "" : old.name, 60);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        EditText quantity = number(form, "Quantity", old == null ? "1" : Money.quantity(old.quantity));
        RadioGroup units = new RadioGroup(owner);
        units.setOrientation(LinearLayout.HORIZONTAL);
        String chosen = old != null ? old.unit : bill.lines.isEmpty() ? UNITS[0] : bill.lines.get(bill.lines.size() - 1).unit;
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
        EditText rate = number(form, "Rate in rupees", old == null ? "" : Money.show(old.rate, false).replace(",", ""));
        TextView sum = label("", 18, MainActivity.INK);
        form.addView(sum);
        Runnable add = () -> {
            try {
                sum.setText("= ₹" + Money.show(new Bill.Line("", Money.parse(text(quantity), 3), "", Money.parse(text(rate), 2)).total(), true));
            } catch (IllegalArgumentException e) {
                sum.setText("");
            }
        };
        quantity.addTextChangedListener(changed(add));
        rate.addTextChangedListener(changed(add));
        add.run();

        AlertDialog.Builder builder = dialog(old == null ? "Add item" : "Change item", form);
        if (old != null) builder.setNeutralButton("Remove", (d, w) -> {
            bill.lines.remove(at);
            start(bill);
        });
        AlertDialog dialog = builder.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> { // stays open on a mistake
            EditText asked = quantity;
            try {
                long much = Money.parse(text(quantity), 3);
                asked = rate;
                long each = Money.parse(text(rate), 2);
                String unit = ((RadioButton) units.findViewById(units.getCheckedRadioButtonId())).getText().toString();
                Bill.Line line = new Bill.Line(text(name), much, unit, each);
                if (at < 0) bill.add(line);
                else bill.put(at, line);
                dialog.dismiss();
                start(bill);
            } catch (IllegalArgumentException e) {
                wrong(asked, e.getMessage());
            }
        });
    }

    /** A number keyboard that still lets Bengali or Hindi digits in. */
    private EditText number(LinearLayout form, String hint, String value) {
        EditText field = field(form, hint, value, 12);
        field.setRawInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        field.setSelectAllOnFocus(true);
        return field;
    }

    private void withShop(Runnable then) {
        if (BillStore.shop(owner).getString("name", "").isEmpty()) editShop(then);
        else then.run();
    }

    private void print() {
        store.save(bill);
        refresh();
        int width = owner.paper(), dark = owner.darkness();
        String made = bill.number + " " + width + " " + dark;
        try {
            if (slip == null || !slip.exists() || !made.equals(slipMade)) {
                slip = Doc.save(owner, BillSlip.draw(bill, width, null), dark);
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
            Bitmap slip = BillSlip.draw(bill, 576, null);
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

    private TextView link(String value, Runnable on) {
        TextView t = label(value, 16, MainActivity.BLUE);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMinHeight(owner.dp(48));
        t.setMinWidth(owner.dp(48));
        t.setOnClickListener(v -> on.run());
        return t;
    }

    private static TextWatcher changed(Runnable then) {
        return new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) { then.run(); }
        };
    }

    /** @param then what to do once saved, or null. */
    void editShop(Runnable then) {
        SharedPreferences shop = BillStore.shop(owner);
        LinearLayout form = form();
        EditText name = field(form, "Shop name", shop.getString("name", ""), 60);
        EditText address = field(form, "Address (optional)", shop.getString("address", ""), 100);
        EditText phone = field(form, "Phone (optional)", shop.getString("phone", ""), 30);
        EditText upi = field(form, "UPI ID for the QR code (optional)", shop.getString("upi", ""), 60);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        phone.setInputType(InputType.TYPE_CLASS_PHONE);
        upi.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        AlertDialog dialog = dialog("Shop", form).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> { // stays open on a mistake
            String id = text(upi);
            if (text(name).isEmpty()) {
                wrong(name, "Type the shop's name.");
            } else if (!id.isEmpty() && !Upi.valid(id)) {
                wrong(upi, "This does not look like a UPI ID, for example name@bank.");
            } else {
                shop.edit().putString("name", text(name)).putString("address", text(address))
                    .putString("phone", text(phone)).putString("upi", id).apply();
                dialog.dismiss();
                if (then != null) then.run();
            }
        });
    }

    private LinearLayout form() {
        LinearLayout form = owner.column();
        form.setPadding(owner.dp(24), owner.dp(8), owner.dp(24), 0);
        return form;
    }

    private AlertDialog.Builder dialog(String title, LinearLayout form) {
        ScrollView scroll = new ScrollView(owner);
        scroll.addView(form);
        return new AlertDialog.Builder(owner).setTitle(title).setView(scroll)
            .setPositiveButton("Save", null)
            .setNegativeButton("Cancel", null);
    }

    private EditText field(LinearLayout form, String hint, String value, int most) {
        EditText field = new EditText(owner);
        field.setHint(hint);
        field.setSingleLine();
        field.setFilters(new InputFilter[] {new InputFilter.LengthFilter(most)});
        field.setText(value);
        form.addView(field);
        return field;
    }

    private static String text(EditText field) { return field.getText().toString().trim(); }

    private static void wrong(EditText field, String why) {
        field.setError(why);
        field.requestFocus();
    }
}
