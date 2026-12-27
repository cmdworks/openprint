package com.mfc.print;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.text.InputFilter;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;

/** The Bill tab and its dialogs. */
final class BillScreen {
    private final MainActivity owner;
    private final BillStore store;

    BillScreen(MainActivity owner) {
        this.owner = owner;
        store = new BillStore(owner);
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
