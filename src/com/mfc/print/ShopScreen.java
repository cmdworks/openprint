package com.mfc.print;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.net.Uri;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** The shop's own details and logo, and the dialog pieces its screens share. */
final class ShopScreen {
    private static final int LOGO = 10; // the file picker's request
    private final MainActivity owner;

    ShopScreen(MainActivity owner) { this.owner = owner; }

    static Bitmap logo(Context c) {
        File file = new File(c.getFilesDir(), "logo.png");
        return file.isFile() ? BitmapFactory.decodeFile(file.getPath()) : null;
    }

    /** @param then what to do once saved, or null. */
    void edit(Runnable then) {
        SharedPreferences shop = BillStore.shop(owner);
        LinearLayout form = form();
        EditText name = field(form, "Shop name", shop.getString("name", ""), 60);
        EditText address = field(form, "Address (optional)", shop.getString("address", ""), 100);
        EditText phone = field(form, "Phone (optional)", shop.getString("phone", ""), 30);
        EditText upi = field(form, "UPI ID for the QR code (optional)", shop.getString("upi", ""), 60);
        EditText closing = field(form, "Closing line, such as Thank you (optional)", shop.getString("closing", ""), 80);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        phone.setInputType(InputType.TYPE_CLASS_PHONE);
        upi.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        closing.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        form.addView(link("Choose a logo (optional)", this::pickLogo));
        if (logo(owner) != null) form.addView(link("Remove the logo", () -> {
            new File(owner.getFilesDir(), "logo.png").delete();
            say("Logo removed.");
        }));
        boolean first = shop.getString("name", "").isEmpty();
        AlertDialog dialog = dialog("Your shop", form).setNegativeButton(first ? "Later" : "Cancel", null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> { // stays open on a mistake
            String id = text(upi);
            if (text(name).isEmpty()) {
                wrong(name, "Type the shop's name.");
            } else if (!id.isEmpty() && !Upi.valid(id)) {
                wrong(upi, "This does not look like a UPI ID, for example name@bank.");
            } else {
                shop.edit().putString("name", text(name)).putString("address", text(address))
                    .putString("phone", text(phone)).putString("upi", id).putString("closing", text(closing)).apply();
                dialog.dismiss();
                if (then != null) then.run();
            }
        });
    }

    private void pickLogo() {
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        try {
            owner.startActivityForResult(pick, LOGO);
        } catch (ActivityNotFoundException e) {
            say("This phone has no file picker.");
        }
    }

    boolean result(int request, int result, Intent data) {
        if (request != LOGO) return false;
        if (result != Activity.RESULT_OK || data == null || data.getData() == null) return true;
        Uri from = data.getData();
        new Thread(() -> { // the picture may have to be fetched from cloud storage
            String done;
            try {
                keepLogo(from);
                done = "Logo added.";
            } catch (Exception | OutOfMemoryError e) {
                done = "Could not use that picture.";
            }
            final String text = done;
            owner.runOnUiThread(() -> say(text));
        }).start();
        return true;
    }

    /** Copies the picture in, no larger than a bill needs, so the original may be deleted. */
    private void keepLogo(Uri from) throws IOException {
        BitmapFactory.Options how = new BitmapFactory.Options();
        how.inJustDecodeBounds = true;
        try (InputStream in = owner.getContentResolver().openInputStream(from)) {
            BitmapFactory.decodeStream(in, null, how);
        }
        how.inJustDecodeBounds = false;
        how.inSampleSize = 1;
        while (how.outWidth / how.inSampleSize > 1152 || how.outHeight / how.inSampleSize > 800) how.inSampleSize *= 2;
        Bitmap picture;
        try (InputStream in = owner.getContentResolver().openInputStream(from)) {
            picture = BitmapFactory.decodeStream(in, null, how);
        }
        if (picture == null) throw new IOException("not a picture");
        float scale = Math.min(1, Math.min(576f / picture.getWidth(), 400f / picture.getHeight()));
        int w = Math.max(1, Math.round(picture.getWidth() * scale)), h = Math.max(1, Math.round(picture.getHeight() * scale));
        Bitmap small = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        small.eraseColor(Color.WHITE); // a see-through background would otherwise print black
        new Canvas(small).drawBitmap(picture, null, new Rect(0, 0, w, h), new Paint(Paint.FILTER_BITMAP_FLAG));
        File part = new File(owner.getFilesDir(), "logo.part");
        try (OutputStream out = new FileOutputStream(part)) {
            if (!small.compress(Bitmap.CompressFormat.PNG, 100, out)) throw new IOException("not written");
        }
        if (!part.renameTo(new File(owner.getFilesDir(), "logo.png"))) throw new IOException("not kept");
    }

    private void say(String what) { Toast.makeText(owner, what, Toast.LENGTH_SHORT).show(); }

    TextView link(String value, Runnable on) {
        TextView t = new TextView(owner);
        t.setText(value);
        t.setTextSize(16);
        t.setTextColor(MainActivity.BLUE);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMinHeight(owner.dp(48));
        t.setMinWidth(owner.dp(48));
        t.setOnClickListener(v -> on.run());
        return t;
    }

    LinearLayout form() {
        LinearLayout form = owner.column();
        form.setPadding(owner.dp(24), owner.dp(8), owner.dp(24), 0);
        return form;
    }

    AlertDialog.Builder dialog(String title, LinearLayout form) {
        ScrollView scroll = new ScrollView(owner);
        scroll.addView(form);
        return new AlertDialog.Builder(owner).setTitle(title).setView(scroll)
            .setPositiveButton("Save", null)
            .setNegativeButton("Cancel", null);
    }

    EditText field(LinearLayout form, String hint, String value, int most) {
        EditText field = new EditText(owner);
        field.setHint(hint);
        field.setSingleLine();
        field.setFilters(new InputFilter[] {new InputFilter.LengthFilter(most)});
        field.setText(value);
        form.addView(field);
        return field;
    }

    static String text(EditText field) { return field.getText().toString().trim(); }

    static void wrong(EditText field, String why) {
        field.setError(why);
        field.requestFocus();
    }
}
