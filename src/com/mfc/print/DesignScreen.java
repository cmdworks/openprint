package com.mfc.print;

import static com.mfc.print.Piece.*;

import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** A poster or label built from pieces one under another. They are kept while the app is open. */
final class DesignScreen {
    private static final int[] ADD = {NOTE, PICTURE, LINK, WIFI, PHONE,
        UPI, PRODUCT, OWN, LINE};
    private final MainActivity owner;
    private final List<Piece> pieces = new ArrayList<>();
    private final List<Bitmap> drawn = new ArrayList<>();
    private Piece removed;
    private int removedAt;
    private String title = ""; // of the saved design on screen
    private Dialog screen;
    private LinearLayout slip;
    private TextView undo;

    DesignScreen(MainActivity owner) { this.owner = owner; }

    void open() {
        redraw(); // the paper width may have changed
        screen = new Dialog(owner, android.R.style.Theme_DeviceDefault_Light_NoActionBar);
        LinearLayout page = owner.column();
        page.setBackgroundColor(MainActivity.PAGE);
        page.setFitsSystemWindows(true);

        LinearLayout top = new LinearLayout(owner);
        top.setBackgroundColor(Color.WHITE);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(owner.dp(12), 0, owner.dp(12), 0);
        top.addView(owner.shop.link("\u2039 Back", screen::dismiss), new LinearLayout.LayoutParams(owner.dp(80), owner.dp(56)));
        TextView title = owner.text(top, "Poster  \u00b7  " + (owner.paper() == 384 ? "58 mm" : "80 mm"), 18, MainActivity.INK);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(owner.shop.link("Save", this::save), new LinearLayout.LayoutParams(owner.dp(56), owner.dp(56)));
        top.addView(owner.shop.link("Open", this::saved), new LinearLayout.LayoutParams(owner.dp(56), owner.dp(56)));
        page.addView(top);

        slip = owner.column();
        slip.setPadding(owner.dp(16), owner.dp(8), owner.dp(16), owner.dp(8));
        ScrollView scroll = new ScrollView(owner);
        scroll.addView(slip);
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        undo = owner.shop.link("Removed.  Undo", this::restore);
        undo.setGravity(Gravity.CENTER);
        page.addView(undo, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout bottom = new LinearLayout(owner);
        bottom.setPadding(owner.dp(12), owner.dp(8), owner.dp(12), owner.dp(12));
        Button add = owner.button("+ Add", Color.WHITE, MainActivity.BLUE, v -> add());
        LinearLayout.LayoutParams left = new LinearLayout.LayoutParams(0, owner.dp(54), 1);
        left.rightMargin = owner.dp(8);
        bottom.addView(add, left);
        bottom.addView(owner.button("Preview", MainActivity.BLUE, Color.WHITE, v -> preview()), new LinearLayout.LayoutParams(0, owner.dp(54), 1));
        page.addView(bottom);

        screen.setContentView(page);
        // the dialog's theme would draw its own dark status bar
        screen.getWindow().setStatusBarColor(Color.WHITE);
        screen.getWindow().getDecorView().setSystemUiVisibility(owner.getWindow().getDecorView().getSystemUiVisibility());
        undo.setVisibility(View.GONE);
        show();
        screen.show();
    }

    private void redraw() {
        drawn.clear();
        for (int i = 0; i < pieces.size(); i++) {
            try {
                drawn.add(owner.make.draw(pieces.get(i), owner.paper()));
            } catch (IllegalArgumentException | OutOfMemoryError e) { // such as a barcode too long for narrower paper
                pieces.remove(i--);
                say("A piece was left out: " + e.getMessage());
            }
        }
    }

    private void show() {
        slip.removeAllViews();
        if (pieces.isEmpty()) starts();
        for (int i = 0; i < pieces.size(); i++) {
            final int at = i;
            LinearLayout card = owner.card(slip);
            card.setPadding(owner.dp(4), owner.dp(4), owner.dp(4), 0);
            ImageView image = new ImageView(owner);
            image.setImageBitmap(drawn.get(i));
            image.setAdjustViewBounds(true);
            image.setMinimumHeight(owner.dp(32));
            image.setContentDescription(MakeScreen.NAMES[pieces.get(i).type] + ", piece " + (i + 1) + " of " + pieces.size() + ". Tap to change.");
            image.setOnClickListener(v -> change(at));
            card.addView(image, new LinearLayout.LayoutParams(-1, -2));
            owner.divider(card);
            LinearLayout tools = new LinearLayout(owner);
            tool(tools, "\u2191 Up", i > 0, () -> move(at, -1));
            tool(tools, "\u2193 Down", i < pieces.size() - 1, () -> move(at, 1));
            tool(tools, "\u2715 Remove", true, () -> delete(at));
            card.addView(tools);
        }
        if (!pieces.isEmpty()) {
            TextView clear = owner.shop.link("Clear all", this::clear);
            clear.setGravity(Gravity.CENTER);
            slip.addView(clear);
        }
    }

    private void tool(LinearLayout tools, String name, boolean usable, Runnable on) {
        TextView t = owner.shop.link(name, on);
        t.setGravity(Gravity.CENTER);
        t.setEnabled(usable);
        t.setAlpha(usable ? 1f : 0.35f);
        tools.addView(t, new LinearLayout.LayoutParams(0, owner.dp(48), 1));
    }

    /** An empty screen offers layouts to start from; every word in them can be changed. */
    private void starts() {
        TextView help = owner.text(slip, "Start with a layout, or tap + Add.", 15, MainActivity.GREY);
        help.setGravity(Gravity.CENTER);
        help.setPadding(0, owner.dp(24), 0, owner.dp(8));
        start("Offer poster", text("SPECIAL OFFER", 2), line(), text("20% off", 2), text("Today only", 1));
        start("Price tag", text("Item name", 1), text("\u20b9 100", 2));
        start("Token number", text("Token", 1), text("25", 2), line(), text("Please wait for your turn", 0));
        start("Visiting card", text("Your name", 2), text("What you do", 1), line(), text("Phone and address", 0));
    }

    private void start(String name, Piece... layout) {
        Button b = owner.button(name, Color.WHITE, MainActivity.BLUE, v -> {
            for (Piece piece : layout) pieces.add(piece);
            redraw();
            show();
        });
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(-1, owner.dp(54));
        at.topMargin = owner.dp(8);
        slip.addView(b, at);
    }

    private static Piece text(String words, int size) {
        Piece piece = new Piece(NOTE);
        piece.first = words;
        piece.size = size;
        piece.side = 1;
        return piece;
    }

    private static Piece line() { return new Piece(LINE); }

    private void add() {
        String[] names = new String[ADD.length];
        for (int i = 0; i < ADD.length; i++) {
            int type = ADD[i];
            names[i] = (type >= LINK && type <= UPI ? "QR: " : type == PRODUCT || type == OWN ? "Barcode: " : "")
                + (type == NOTE ? "Text" : MakeScreen.NAMES[type]);
        }
        new AlertDialog.Builder(owner).setTitle("Add to the slip")
            .setItems(names, (d, i) -> owner.make.add(ADD[i], "Add", (piece, bitmap) -> {
                pieces.add(piece);
                drawn.add(bitmap);
                undo.setVisibility(View.GONE);
                show();
            })).show();
    }

    private void change(int at) {
        if (pieces.get(at).type == LINE) return;
        owner.make.edit(pieces.get(at), "Done", (piece, bitmap) -> {
            pieces.set(at, piece);
            drawn.set(at, bitmap);
            show();
        });
    }

    private void move(int at, int by) {
        pieces.add(at + by, pieces.remove(at));
        drawn.add(at + by, drawn.remove(at));
        show();
    }

    private void delete(int at) {
        removedAt = at;
        removed = pieces.remove(at);
        drawn.remove(at);
        undo.setVisibility(View.VISIBLE);
        show();
    }

    private void restore() {
        int at = Math.min(removedAt, pieces.size());
        pieces.add(at, removed);
        drawn.add(at, owner.make.draw(removed, owner.paper()));
        undo.setVisibility(View.GONE);
        show();
    }

    private void clear() {
        if (pieces.isEmpty()) return;
        new AlertDialog.Builder(owner).setMessage("Remove everything from this design?")
            .setPositiveButton("Remove", (d, w) -> {
                pieces.clear();
                title = "";
                drawn.clear();
                undo.setVisibility(View.GONE);
                show();
            })
            .setNegativeButton("Keep", null).show();
    }

    private void preview() {
        if (pieces.isEmpty()) {
            say("Add something first.");
            return;
        }
        try {
            owner.made(Doc.save(owner, MakeScreen.stack(drawn, owner.paper()), owner.darkness()));
            screen.dismiss();
        } catch (IllegalArgumentException | IOException | OutOfMemoryError e) {
            say("Could not make the slip: " + e.getMessage());
        }
    }

    /** The saved designs, to open or remove. */
    void saved() {
        File[] folders = folders();
        LinearLayout form = owner.shop.form();
        AlertDialog list = new AlertDialog.Builder(owner).setTitle("My designs").setView(owner.scroller(form))
            .setNegativeButton("Close", null).create();
        for (File folder : folders) {
            String name = Piece.name(folder);
            if (name == null) continue;
            LinearLayout row = new LinearLayout(owner);
            row.addView(owner.shop.link(name, () -> {
                list.dismiss();
                replace(() -> load(folder));
            }), new LinearLayout.LayoutParams(0, -2, 1));
            row.addView(owner.shop.link("Remove", () -> new AlertDialog.Builder(owner).setMessage("Remove the saved design " + name + "?")
                .setPositiveButton("Remove", (w, i) -> {
                    Piece.delete(folder);
                    form.removeView(row);
                })
                .setNegativeButton("Keep", null).show()));
            form.addView(row);
        }
        if (form.getChildCount() == 0) owner.text(form, "Nothing saved yet. Make a poster or label, then tap Save.", 15, MainActivity.GREY);
        list.show();
    }

    private File[] folders() {
        File[] all = new File(owner.getFilesDir(), "designs").listFiles();
        if (all == null) return new File[0];
        Arrays.sort(all, (a, b) -> b.getName().compareTo(a.getName())); // newest first
        return all;
    }

    private void replace(Runnable then) {
        if (pieces.isEmpty()) then.run();
        else new AlertDialog.Builder(owner).setMessage("Replace what is on the screen? Changes you have not saved are lost.")
            .setPositiveButton("Replace", (d, w) -> then.run())
            .setNegativeButton("Keep", null).show();
    }

    private void load(File folder) {
        try {
            List<Piece> loaded = Piece.load(folder, owner.getCacheDir());
            pieces.clear();
            pieces.addAll(loaded);
            title = Piece.name(folder);
            removed = null;
            if (screen != null && screen.isShowing()) {
                redraw();
                undo.setVisibility(View.GONE);
                show();
            } else {
                open();
            }
        } catch (IOException e) {
            say("Could not open the design: " + e.getMessage());
        }
    }

    private void save() {
        if (pieces.isEmpty()) {
            say("Add something first.");
            return;
        }
        LinearLayout form = owner.shop.form();
        EditText name = owner.shop.field(form, "Name, such as Diwali offer", title, 40);
        AlertDialog dialog = owner.shop.dialog("Save design", form).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String typed = ShopScreen.text(name);
            if (typed.isEmpty()) {
                ShopScreen.wrong(name, "Type a name.");
                return;
            }
            dialog.dismiss();
            File same = null;
            for (File folder : folders()) if (typed.equalsIgnoreCase(Piece.name(folder))) same = folder;
            final File old = same;
            if (old == null || typed.equalsIgnoreCase(title)) keep(typed, old);
            else new AlertDialog.Builder(owner).setMessage("Replace the saved design " + typed + "?")
                .setPositiveButton("Replace", (d, w) -> keep(typed, old))
                .setNegativeButton("Keep", null).show();
        });
    }

    /** The new copy is written whole before the old one goes. */
    private void keep(String name, File old) {
        File folder = new File(new File(owner.getFilesDir(), "designs"), String.valueOf(System.currentTimeMillis()));
        try {
            Piece.save(folder, name, pieces);
            if (old != null) Piece.delete(old);
            title = name;
            say("Saved.");
        } catch (IOException e) {
            Piece.delete(folder);
            say("Could not save: " + e.getMessage());
        }
    }

    private void say(String what) { Toast.makeText(owner, what, Toast.LENGTH_LONG).show(); }
}
