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
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.io.File;
import java.io.FileInputStream;
import java.io.DataInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** The shop's own details and logo, and the dialog pieces its screens share. */
final class ShopScreen {
    private static final int LOGO = 10; // the file picker's request
    private static final int SAVE = 11, RESTORE = 12;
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

    /** A made-up bill in the shop's own name, to see a template or try the printer. */
    Bill sample(Style style) {
        SharedPreferences shop = BillStore.shop(owner);
        Bill bill = new Bill(); // number 0: printed as TEST, with no QR code
        bill.shop = shop.getString("name", "");
        if (bill.shop.isEmpty()) bill.shop = "Your shop";
        bill.address = shop.getString("address", "");
        bill.phone = shop.getString("phone", "");
        bill.closing = shop.getString("closing", "");
        bill.style = style;
        bill.time = System.currentTimeMillis();
        bill.customer = "Customer name";
        bill.add(new Bill.Line("Rohu", 5300, "kg", 10000));
        bill.add(new Bill.Line("Katla", 6100, "kg", 11500));
        return bill;
    }

    /** Choose a layout and its words and switches, watching it change. Nothing is kept until Save. */
    void templates(Runnable then) {
        final String[] names = {"Simple", "Item table", "Small (saves paper)"};
        final Style[] edits = new Style[Style.IDS.length];
        for (int i = 0; i < edits.length; i++) edits[i] = BillStore.style(owner, Style.IDS[i]);
        final int[] chosen = {java.util.Arrays.asList(Style.IDS).indexOf(BillStore.style(owner).id)};
        final boolean[] filling = {false};

        LinearLayout form = form();
        RadioGroup kinds = new RadioGroup(owner);
        for (int i = 0; i < names.length; i++) {
            RadioButton button = new RadioButton(owner);
            button.setId(i + 1);
            button.setText(names[i]);
            button.setMinHeight(owner.dp(48));
            kinds.addView(button);
        }
        form.addView(kinds);
        EditText heading = field(form, "Heading (empty: shop name)", "", 60);
        EditText closing = field(form, "Closing line (empty: the shop's)", "", 80);
        CheckBox logo = check(form, "Logo"), contact = check(form, "Address and phone"),
            customer = check(form, "Customer name"), qr = check(form, "UPI QR code (on real bills)");
        ImageView preview = new ImageView(owner);
        preview.setAdjustViewBounds(true);
        preview.setContentDescription("Preview of the bill");
        preview.setPadding(owner.dp(8), owner.dp(8), owner.dp(8), owner.dp(8));
        preview.setBackgroundColor(Color.LTGRAY);
        form.addView(preview);

        Bitmap picture = logo(owner);
        Runnable draw = () -> {
            SharedPreferences printer = Printer.prefs(owner);
            Bitmap bill = BillSlip.draw(sample(edits[chosen[0]]), printer.getInt("width", 576), picture);
            preview.setImageBitmap(Slip.shown(bill, printer.getInt("dark", 1), false));
        };
        Runnable read = () -> {
            if (filling[0]) return;
            Style s = edits[chosen[0]];
            s.heading = text(heading);
            s.closing = text(closing);
            s.logo = logo.isChecked();
            s.contact = contact.isChecked();
            s.customer = customer.isChecked();
            s.qr = qr.isChecked();
            draw.run();
        };
        Runnable fill = () -> {
            filling[0] = true;
            Style s = edits[chosen[0]];
            heading.setText(s.heading);
            closing.setText(s.closing);
            logo.setChecked(s.logo);
            contact.setChecked(s.contact);
            customer.setChecked(s.customer);
            qr.setChecked(s.qr);
            filling[0] = false;
            draw.run();
        };
        kinds.check(chosen[0] + 1);
        fill.run();
        kinds.setOnCheckedChangeListener((group, id) -> {
            chosen[0] = id - 1;
            fill.run();
        });
        TextWatcher typed = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) { read.run(); }
        };
        heading.addTextChangedListener(typed);
        closing.addTextChangedListener(typed);
        for (CheckBox box : new CheckBox[] {logo, contact, customer, qr}) box.setOnCheckedChangeListener((b, on) -> read.run());

        dialog("Bill template", form).setPositiveButton("Save", (d, w) -> {
            for (Style s : edits) BillStore.choose(owner, s);
            BillStore.choose(owner, edits[chosen[0]]); // last, so it is the one in use
            then.run();
        }).show();
    }

    private CheckBox check(LinearLayout form, String label) {
        CheckBox box = new CheckBox(owner);
        box.setText(label);
        box.setMinHeight(owner.dp(48));
        form.addView(box);
        return box;
    }

    private void pickLogo() {
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        try {
            owner.startActivityForResult(pick, LOGO);
        } catch (ActivityNotFoundException e) {
            say("This phone has no file picker.");
        }
    }

    void saveBackup() {
        pick(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/octet-stream")
            .putExtra(Intent.EXTRA_TITLE, "mfc-print-" + new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date()) + ".mfcbackup"), SAVE);
    }

    void restoreBackup() {
        new AlertDialog.Builder(owner)
            .setMessage("Restoring replaces your shop details, logo and saved items with those in the backup. It works only while this phone has no saved bills.")
            .setPositiveButton("Choose the file", (d, w) -> pick(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*"), RESTORE))
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void pick(Intent intent, int request) {
        try {
            owner.startActivityForResult(intent.addCategory(Intent.CATEGORY_OPENABLE), request);
        } catch (ActivityNotFoundException e) {
            say("This phone has no file picker.");
        }
    }

    private static byte[] bytes(File file) throws IOException {
        byte[] all = new byte[(int) file.length()];
        try (DataInputStream in = new DataInputStream(new FileInputStream(file))) {
            in.readFully(all);
        }
        return all;
    }

    private void backup(Uri to) throws IOException {
        Backup.Data data = owner.store.export();
        File logo = new File(owner.getFilesDir(), "logo.png");
        if (logo.isFile()) data.logo = bytes(logo);
        try (OutputStream out = owner.getContentResolver().openOutputStream(to, "wt")) {
            Backup.write(out, data);
        }
    }

    /** @return what to tell the shopkeeper. */
    private String restore(Uri from) throws IOException {
        Backup.Data data;
        try (InputStream in = owner.getContentResolver().openInputStream(from)) {
            data = Backup.read(in);
        }
        owner.store.restore(data);
        // The bills are in by now, so a logo that fails must not read as "nothing was restored".
        File logo = new File(owner.getFilesDir(), "logo.png");
        if (data.logo.length == 0) {
            logo.delete();
            return "Restored.";
        }
        BitmapFactory.Options size = new BitmapFactory.Options();
        size.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data.logo, 0, data.logo.length, size);
        if (size.outWidth > 0 && size.outWidth <= 576 && size.outHeight <= 400) {
            try (OutputStream out = new FileOutputStream(logo)) {
                out.write(data.logo);
                return "Restored.";
            } catch (IOException e) {
                logo.delete();
            }
        }
        return "Restored, but the logo could not be saved. Choose it again in Shop details.";
    }

    boolean result(int request, int result, Intent data) {
        if (request != LOGO && request != SAVE && request != RESTORE) return false;
        if (result != Activity.RESULT_OK || data == null || data.getData() == null) return true;
        Uri from = data.getData();
        if (request != LOGO) {
            new Thread(() -> {
                String done;
                try {
                    if (request == SAVE) {
                        backup(from);
                        done = "Backup saved.";
                    } else {
                        done = restore(from);
                    }
                } catch (Exception | OutOfMemoryError e) {
                    done = (request == SAVE ? "Could not save the backup. " : "Nothing was restored. ") + (e.getMessage() == null ? "The file is damaged, or the phone is out of space." : e.getMessage());
                }
                final String text = done;
                owner.runOnUiThread(() -> {
                    if (owner.isFinishing() || owner.isDestroyed()) return;
                    owner.refresh();
                    new AlertDialog.Builder(owner).setMessage(text).setPositiveButton("OK", null).show();
                });
            }).start();
            return true;
        }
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
        int turn;
        try (InputStream in = owner.getContentResolver().openInputStream(from)) {
            turn = Doc.turn(new ExifInterface(in)); // a camera photo may be stored on its side
        }
        if (turn != 0) {
            Matrix m = new Matrix();
            m.setRotate(turn);
            picture = Bitmap.createBitmap(picture, 0, 0, picture.getWidth(), picture.getHeight(), m, true);
        }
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
        owner.press(t);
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
