package com.mfc.print;

import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.text.InputFilter;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import java.io.IOException;

/** A note, QR code or barcode typed by hand, shown on the Print tab before it is printed. */
final class MakeScreen {
    private final MainActivity owner;

    MakeScreen(MainActivity owner) { this.owner = owner; }

    void choose() {
        new AlertDialog.Builder(owner).setTitle("Make")
            .setItems(new String[] {"Note", "QR code", "Barcode"}, (d, i) -> {
                if (i == 0) note();
                else if (i == 1) qr();
                else barcode();
            }).show();
    }

    private interface Draw { Bitmap now(); }

    private void note() {
        LinearLayout form = owner.shop.form();
        EditText text = owner.shop.field(form, "Your note", "", 2000);
        text.setSingleLine(false);
        text.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        text.setMinLines(4);
        RadioGroup size = options(form, "Small text", "Medium text", "Large text");
        size.check(2);
        RadioGroup side = options(form, "Left", "Centre");
        show("Note", form, text, () -> {
            if (ShopScreen.text(text).isEmpty()) throw new IllegalArgumentException("Type the note.");
            float scale = new float[] {0.8f, 1.1f, 1.8f}[size.getCheckedRadioButtonId() - 1];
            return BillSlip.note(text.getText().toString(), owner.paper(), scale, side.getCheckedRadioButtonId() == 2);
        });
    }

    private void qr() {
        LinearLayout form = owner.shop.form();
        RadioGroup kind = options(form, "Text or link", "Wi-Fi login", "Phone number", "UPI ID");
        EditText first = owner.shop.field(form, "", "", 500);
        EditText second = owner.shop.field(form, "", "", 63);
        EditText caption = owner.shop.field(form, "Words under the code (optional)", "", 100);
        Runnable label = () -> {
            int k = kind.getCheckedRadioButtonId() - 1;
            first.setHint(new String[] {"Text or link", "Network name", "Phone number", "UPI ID, such as name@bank"}[k]);
            first.setInputType(k == 2 ? InputType.TYPE_CLASS_PHONE : InputType.TYPE_CLASS_TEXT);
            second.setHint("Password (empty if none)");
            second.setVisibility(k == 1 ? android.view.View.VISIBLE : android.view.View.GONE);
        };
        kind.setOnCheckedChangeListener((g, id) -> label.run());
        label.run();
        show("QR code", form, first, () -> {
            int k = kind.getCheckedRadioButtonId() - 1;
            String value = ShopScreen.text(first);
            if (value.isEmpty()) throw new IllegalArgumentException("Type something to put in the code.");
            if (k == 3 && !Upi.valid(value)) throw new IllegalArgumentException("This does not look like a UPI ID, for example name@bank.");
            String inside = k == 1 ? Make.wifi(value, second.getText().toString()) : k == 2 ? "tel:" + value.replace(" ", "")
                : k == 3 ? "upi://pay?pa=" + value : value;
            return BillSlip.qr(inside, ShopScreen.text(caption), owner.paper());
        });
    }

    private void barcode() {
        LinearLayout form = owner.shop.form();
        RadioGroup kind = options(form, "Product number (EAN or UPC)", "My own code (letters or digits)");
        EditText code = owner.shop.field(form, "Number or code", "", 40);
        EditText caption = owner.shop.field(form, "Name above the bars (optional)", "", 60);
        show("Barcode", form, code, () -> {
            String value = ShopScreen.text(code);
            String bars = kind.getCheckedRadioButtonId() == 1 ? Make.ean(value) : Make.code128(value);
            return BillSlip.barcode(bars, value, ShopScreen.text(caption), owner.paper());
        });
    }

    private RadioGroup options(LinearLayout form, String... names) {
        RadioGroup group = new RadioGroup(owner);
        for (int i = 0; i < names.length; i++) {
            RadioButton button = new RadioButton(owner);
            button.setId(i + 1);
            button.setText(names[i]);
            button.setMinHeight(owner.dp(48));
            group.addView(button);
        }
        group.check(1);
        form.addView(group);
        return group;
    }

    private void show(String title, LinearLayout form, EditText main, Draw draw) {
        AlertDialog dialog = owner.shop.dialog(title, form).setPositiveButton("Preview", null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> { // stays open on a mistake
            try {
                owner.made(Doc.save(owner, draw.now(), owner.darkness()));
                dialog.dismiss();
            } catch (IllegalArgumentException e) { // also a QR code's "too long"
                ShopScreen.wrong(main, e.getMessage());
            } catch (IOException e) {
                ShopScreen.wrong(main, "Could not make it: " + e.getMessage());
            }
        });
    }
}
