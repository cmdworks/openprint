package com.mfc.print;

import static com.mfc.print.Piece.*;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/** The Create tab: tiles for each thing to make, and the short form behind each. */
final class MakeScreen {
    static final String[] NAMES = {"Note", "Link or text", "Wi-Fi login", "Phone number", "UPI payment", "Product number", "Your own code", "Photo or logo", "Line"};
    private static final int[] ICONS = {R.drawable.ic_note, R.drawable.ic_link, R.drawable.ic_wifi, R.drawable.ic_phone, R.drawable.ic_upi,
        R.drawable.ic_barcode, R.drawable.ic_barcode, R.drawable.ic_picture};
    private static final int PICK = 40;
    private final MainActivity owner;
    private Picked waiting; // for the file picker to answer

    MakeScreen(MainActivity owner) { this.owner = owner; }

    interface Done { void with(Piece piece, Bitmap drawn); }

    private interface Picked { void file(File copy); }

    View view() {
        LinearLayout page = owner.column();
        page.setPadding(owner.dp(16), 0, owner.dp(16), owner.dp(16));
        heading(page, "Shop");
        LinearLayout shop = row(page);
        tile(shop, "Price labels", R.drawable.ic_barcode, this::labels);
        tile(shop, "My designs", R.drawable.ic_design, () -> owner.design.saved());
        heading(page, "Write");
        LinearLayout row = row(page);
        tile(row, "Note", R.drawable.ic_note, () -> single(NOTE));
        tile(row, "Poster or label", R.drawable.ic_design, () -> owner.design.open());
        heading(page, "QR code");
        row = row(page);
        tile(row, LINK);
        tile(row, WIFI);
        row = row(page);
        tile(row, PHONE);
        tile(row, UPI);
        heading(page, "Barcode");
        row = row(page);
        tile(row, PRODUCT);
        tile(row, OWN);
        heading(page, "Picture");
        row = row(page);
        tile(row, PICTURE);
        row.addView(new View(owner), new LinearLayout.LayoutParams(0, -1, 1)); // any fixed height here would squash the tile
        ScrollView scroll = new ScrollView(owner);
        scroll.addView(page);
        return scroll;
    }

    private void heading(LinearLayout page, String name) {
        TextView t = owner.text(page, name, 13, MainActivity.GREY);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setPadding(owner.dp(4), owner.dp(16), 0, 0);
        if (android.os.Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
    }

    private LinearLayout row(LinearLayout page) {
        LinearLayout row = new LinearLayout(owner);
        page.addView(row);
        return row;
    }

    private void tile(LinearLayout row, int type) { tile(row, NAMES[type], ICONS[type], () -> single(type)); }

    private void tile(LinearLayout row, String name, int icon, Runnable on) {
        LinearLayout tile = owner.column();
        tile.setGravity(Gravity.CENTER);
        tile.setPadding(owner.dp(8), owner.dp(14), owner.dp(8), owner.dp(14));
        tile.setBackground(owner.round(Color.WHITE, 14));
        ImageView image = new ImageView(owner);
        image.setImageResource(icon);
        image.setColorFilter(MainActivity.BLUE);
        tile.addView(image, new LinearLayout.LayoutParams(owner.dp(28), owner.dp(28)));
        TextView label = owner.text(tile, name, 15, MainActivity.INK);
        label.setGravity(Gravity.CENTER);
        label.setPadding(0, owner.dp(6), 0, 0);
        tile.setOnClickListener(v -> on.run());
        owner.press(tile);
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(0, -1, 1);
        at.setMargins(owner.dp(4), owner.dp(8), owner.dp(4), 0);
        row.addView(tile, at);
    }

    /** Name, price and barcode of saved items, one label under another. */
    private void labels() {
        List<Item> items = owner.store.items();
        if (items.isEmpty()) {
            say("Add your items first.");
            owner.itemList();
            return;
        }
        LinearLayout form = owner.shop.form();
        int[] copies = {0};
        final int[] counts = {1, 2, 5, 10};
        choice(form, "Copies of each", new String[] {"1", "2", "5", "10"}, 0, i -> copies[0] = i);
        List<CheckBox> boxes = new ArrayList<>();
        for (Item item : items) {
            CheckBox box = new CheckBox(owner);
            box.setText(item.name + "  \u00b7  \u20b9" + Money.show(item.price, false));
            box.setMinHeight(owner.dp(48));
            form.addView(box);
            boxes.add(box);
        }
        AlertDialog dialog = owner.shop.dialog("Price labels", form).setPositiveButton("Preview", null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> { // stays open on a mistake
            List<Bitmap> all = new ArrayList<>();
            try {
                for (int i = 0; i < items.size(); i++) {
                    if (!boxes.get(i).isChecked()) continue;
                    Bitmap label = label(items.get(i), owner.paper());
                    for (int n = 0; n < counts[copies[0]]; n++) all.add(label);
                }
                if (all.isEmpty()) throw new IllegalArgumentException("Tick at least one item.");
                owner.made(Doc.save(owner, stack(all, owner.paper()), owner.darkness()));
                dialog.dismiss();
            } catch (IllegalArgumentException | IOException | OutOfMemoryError e) {
                say(e.getMessage());
            }
        });
    }

    private Bitmap label(Item item, int width) {
        List<Bitmap> parts = new ArrayList<>();
        parts.add(BillSlip.note(item.name, width, 1.1f, true));
        parts.add(BillSlip.note("\u20b9" + Money.show(item.price, false) + (item.unit.equals("pcs") ? "" : " / " + item.unit), width, 1.8f, true));
        if (!item.code.isEmpty()) {
            try {
                String bars;
                try {
                    bars = Make.ean(item.code);
                } catch (IllegalArgumentException notAProductNumber) {
                    bars = Make.code128(item.code);
                }
                parts.add(BillSlip.barcode(bars, item.code, "", width));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException(item.name + ": " + e.getMessage());
            }
        }
        parts.add(draw(new Piece(LINE), width)); // where to cut
        return stack(parts, width);
    }

    /** One picture under another, on one slip. */
    static Bitmap stack(List<Bitmap> parts, int width) {
        long height = 0;
        for (Bitmap b : parts) height += b.getHeight();
        if (height > 20000) throw new IllegalArgumentException("Too long for one slip. Choose fewer."); // Doc cannot show a taller one
        Bitmap all = blank(width, (int) height);
        Canvas c = new Canvas(all);
        int top = 0;
        for (Bitmap b : parts) {
            c.drawBitmap(b, 0, top, null);
            top += b.getHeight();
        }
        return all;
    }

    /** One thing on its own slip, shown on the Print tab. */
    private void single(int type) {
        add(type, "Preview", (piece, drawn) -> {
            try {
                owner.made(Doc.save(owner, drawn, owner.darkness()));
            } catch (IOException e) {
                say("Could not make it: " + e.getMessage());
            }
        });
    }

    /** A new piece: a picture is chosen first, a line needs no asking. */
    void add(int type, String go, Done done) {
        Piece piece = new Piece(type);
        if (type == LINE) done.with(piece, draw(piece, owner.paper()));
        else if (type != PICTURE) edit(piece, go, done);
        else pick(copy -> {
            piece.picture = copy;
            edit(piece, go, done);
        });
    }

    /** The form, with a preview that follows what is typed. */
    void edit(Piece old, String go, Done done) {
        final int type = old.type;
        LinearLayout form = owner.shop.form();
        final Piece piece = new Piece(type);
        piece.picture = old.picture;
        piece.size = old.size;
        piece.side = old.side;
        ImageView preview = new ImageView(owner);
        preview.setAdjustViewBounds(true);
        preview.setMaxHeight(owner.dp(200));
        preview.setContentDescription("Preview");
        preview.setBackgroundColor(Color.WHITE);
        EditText[] fields = new EditText[3];
        Runnable read = () -> {
            if (fields[0] != null) piece.first = fields[0].getText().toString();
            if (fields[1] != null) piece.second = fields[1].getText().toString();
            if (fields[2] != null) piece.caption = ShopScreen.text(fields[2]);
        };
        Runnable show = () -> {
            read.run();
            try {
                preview.setImageBitmap(draw(piece, owner.paper()));
                preview.setVisibility(View.VISIBLE);
            } catch (IllegalArgumentException | OutOfMemoryError e) {
                preview.setVisibility(View.GONE); // not finished yet; the button says what is wrong
            }
        };

        if (type == NOTE) {
            fields[0] = field(form, "Your note", old.first, 2000);
            fields[0].setSingleLine(false);
            fields[0].setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            fields[0].setMinLines(3);
            choice(form, "Text size", new String[] {"Small", "Medium", "Large"}, piece.size, i -> { piece.size = i; show.run(); });
            choice(form, "Align", new String[] {"Left", "Centre"}, piece.side, i -> { piece.side = i; show.run(); });
        } else if (type == PICTURE) {
            choice(form, "Width", new String[] {"Small", "Half", "Full"}, piece.size, i -> { piece.size = i; show.run(); });
        } else {
            String label = new String[] {"", "Link or text", "Network name", "Phone number", "UPI ID, such as name@bank",
                "Number under the bars (8, 12 or 13 digits)", "Letters or digits"}[type];
            fields[0] = field(form, label, old.first, type == OWN || type == PRODUCT ? 40 : 500);
            if (type == PHONE) fields[0].setInputType(InputType.TYPE_CLASS_PHONE);
            if (type == PRODUCT) fields[0].setInputType(InputType.TYPE_CLASS_NUMBER);
            if (type == UPI) fields[0].setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
            if (type == WIFI) fields[1] = field(form, "Password (empty if none)", old.second, 63);
            fields[2] = field(form, type >= PRODUCT ? "Name above the bars (optional)" : "Words under the code (optional)", old.caption, 100);
        }
        form.addView(preview, new LinearLayout.LayoutParams(-1, -2));
        for (EditText field : fields) if (field != null) field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) { show.run(); }
        });
        show.run();

        AlertDialog dialog = owner.shop.dialog(NAMES[type], form).setPositiveButton(go, null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> { // stays open on a mistake
            read.run();
            try {
                done.with(piece, draw(piece, owner.paper()));
                dialog.dismiss();
            } catch (IllegalArgumentException e) { // also a QR code's "too long"
                if (fields[0] != null) ShopScreen.wrong(fields[0], e.getMessage());
                else say(e.getMessage());
            }
        });
    }

    /** @throws IllegalArgumentException with words for the user. */
    Bitmap draw(Piece p, int width) {
        String value = p.first.trim();
        if (p.type == LINE) {
            Bitmap line = blank(width, 24);
            Paint ink = new Paint();
            ink.setColor(Color.BLACK);
            new Canvas(line).drawRect(0, 11, width, 14, ink);
            return line;
        }
        if (p.type == PICTURE) return picture(p, width);
        if (value.isEmpty()) throw new IllegalArgumentException("Type something first.");
        if (p.type == NOTE) return BillSlip.note(p.first, width, new float[] {0.8f, 1.1f, 1.8f}[p.size], p.side == 1);
        if (p.type == PRODUCT) return BillSlip.barcode(Make.ean(value), value, p.caption, width);
        if (p.type == OWN) return BillSlip.barcode(Make.code128(value), value, p.caption, width);
        if (p.type == UPI && !Upi.valid(value)) throw new IllegalArgumentException("This does not look like a UPI ID, for example name@bank.");
        String inside = p.type == WIFI ? Make.wifi(value, p.second) : p.type == PHONE ? "tel:" + value.replace(" ", "")
            : p.type == UPI ? "upi://pay?pa=" + value : value;
        return BillSlip.qr(inside, p.caption, width);
    }

    /** Turned into printer dots here, so a photo keeps its shades while words and codes beside it stay sharp. */
    private Bitmap picture(Piece p, int width) {
        try {
            int wide = p.size == 0 ? width / 3 : p.size == 1 ? width / 2 : width;
            Bitmap dots = Slip.shown(Doc.picture(p.picture, wide), Math.min(owner.darkness(), 1), true);
            Bitmap page = blank(width, dots.getHeight());
            new Canvas(page).drawBitmap(dots, (width - wide) / 2, 0, null);
            return page;
        } catch (IOException e) {
            throw new IllegalArgumentException("Could not use the picture: " + e.getMessage());
        }
    }

    private static Bitmap blank(int width, int height) {
        Bitmap bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        bmp.eraseColor(Color.WHITE);
        return bmp;
    }

    private EditText field(LinearLayout form, String label, String value, int most) {
        TextView name = owner.text(form, label, 14, MainActivity.GREY);
        name.setPadding(0, owner.dp(10), 0, 0);
        EditText field = new EditText(owner);
        field.setId(View.generateViewId());
        name.setLabelFor(field.getId());
        field.setSingleLine();
        field.setFilters(new InputFilter[] {new InputFilter.LengthFilter(most)});
        field.setText(value);
        form.addView(field);
        return field;
    }

    /** The same filled-in buttons as in Settings. */
    private void choice(LinearLayout form, String label, String[] options, int chosen, MainActivity.Pick pick) {
        LinearLayout holder = owner.column();
        form.addView(holder);
        fill(holder, label, options, chosen, pick);
    }

    private void fill(LinearLayout holder, String label, String[] options, int chosen, MainActivity.Pick pick) {
        holder.removeAllViews();
        owner.choice(holder, label, options, chosen, i -> {
            fill(holder, label, options, i, pick);
            pick.at(i);
        });
    }

    private void pick(Picked then) {
        waiting = then;
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        try {
            owner.startActivityForResult(pick, PICK);
        } catch (ActivityNotFoundException e) {
            say("This phone has no file picker.");
        }
    }

    boolean result(int request, int result, Intent data) {
        if (request != PICK) return false;
        final Picked then = waiting;
        waiting = null;
        final Uri from = data == null ? null : data.getData();
        if (result != MainActivity.RESULT_OK || from == null || then == null) return true;
        new Thread(() -> {
            File copy = new File(owner.getCacheDir(), "picture-" + System.nanoTime());
            String problem = null;
            try (InputStream in = owner.getContentResolver().openInputStream(from); OutputStream out = new FileOutputStream(copy)) {
                byte[] buf = new byte[16384];
                int total = 0, n;
                while ((n = in.read(buf)) > 0) {
                    if ((total += n) > 40_000_000) throw new IOException("the file is too large");
                    out.write(buf, 0, n);
                }
            } catch (Exception e) {
                problem = "Could not open the picture: " + e.getMessage();
            }
            final String why = problem;
            owner.runOnUiThread(() -> {
                if (owner.isDestroyed()) return;
                if (why == null) then.file(copy);
                else say(why);
            });
        }).start();
        return true;
    }

    private void say(String what) { Toast.makeText(owner, what, Toast.LENGTH_LONG).show(); }
}
