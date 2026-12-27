package com.mfc.print;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import android.util.Base64;
import android.view.Gravity;
import android.widget.HorizontalScrollView;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import android.widget.FrameLayout;
import android.widget.Switch;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;

@SuppressLint("MissingPermission")
public class MainActivity extends Activity {
    private static final int BLUE = 0xFF1557D6, INK = 0xFF111827, GREY = 0xFF6B7280, PAGE = 0xFFF1F3F6, LINE = 0xFFE5E7EB;
    private static final int PRINT = 0, RECENT = 1, SETTINGS = 2;
    private static final String[] TABS = {"Print", "Recent", "Settings"};
    private static final int[] ICONS = {R.drawable.ic_print, R.drawable.ic_recent, R.drawable.ic_settings};
    private static final int[] THRESHOLD = {130, 165, 205};

    private final Handler ui = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private TextView subtitle, status, title;
    private Button printButton;
    private LinearLayout pages, recentList, settingsList;
    private final View[] screens = new View[3];
    private final LinearLayout[] tabs = new LinearLayout[3];
    private int tab = PRINT;
    private File current; // the slip on the Print tab; null shows the test slip
    private boolean printing;
    private boolean waiting; // a slip arrived while another was printing
    private boolean goBack; // return to the web page once its slip has printed
    private float zoom = 1f;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("printer", MODE_PRIVATE);
        getWindow().setStatusBarColor(Color.WHITE);
        int dark = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (Build.VERSION.SDK_INT >= 26) { // older phones cannot draw dark buttons on a white bar
            getWindow().setNavigationBarColor(Color.WHITE);
            dark |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        getWindow().getDecorView().setSystemUiVisibility(dark);

        LinearLayout root = column();
        root.setBackgroundColor(PAGE);
        root.setFitsSystemWindows(true);

        LinearLayout top = column();
        top.setBackgroundColor(Color.WHITE);
        top.setPadding(dp(20), dp(12), dp(20), dp(12));
        text(top, "MFC Print", 20, INK).setTypeface(Typeface.DEFAULT_BOLD);
        subtitle = text(top, "", 14, GREY);
        subtitle.setOnClickListener(v -> choosePrinter());
        root.addView(top);

        FrameLayout body = new FrameLayout(this);
        screens[PRINT] = printScreen();
        recentList = column();
        screens[RECENT] = scrolling(recentList);
        settingsList = column();
        screens[SETTINGS] = scrolling(settingsList);
        for (View screen : screens) body.addView(screen);
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));

        divider(root);
        LinearLayout nav = new LinearLayout(this);
        nav.setBackgroundColor(Color.WHITE);
        for (int i = 0; i < TABS.length; i++) {
            final int which = i;
            LinearLayout item = column();
            item.setGravity(Gravity.CENTER);
            ImageView icon = new ImageView(this);
            icon.setImageResource(ICONS[i]);
            item.addView(icon, new LinearLayout.LayoutParams(dp(24), dp(24)));
            TextView label = text(item, TABS[i], 12, GREY);
            label.setGravity(Gravity.CENTER);
            item.setOnClickListener(v -> show(which));
            tabs[i] = item;
            nav.addView(item, new LinearLayout.LayoutParams(0, dp(62), 1));
        }
        root.addView(nav);
        setContentView(root);

        File[] slips = Doc.recent(this);
        current = slips.length > 0 ? slips[0] : null;
        show(state == null ? PRINT : state.getInt("tab", PRINT));
        askPermissions();
        if (state == null) receive(getIntent());
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("tab", tab);
    }

    @Override public void onBackPressed() {
        if (tab != PRINT) show(PRINT);
        else super.onBackPressed();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        receive(intent);
    }

    /** A slip from the web app's button, or a file shared to this app. */
    private void receive(Intent intent) {
        String action = intent == null ? null : intent.getAction();
        try {
            if (Intent.ACTION_VIEW.equals(action)) {
                String data = intent.getStringExtra("gz");
                if (data == null) return;
                current = Doc.save(this, new GZIPInputStream(new ByteArrayInputStream(Base64.decode(data, Base64.DEFAULT))));
            } else if (Intent.ACTION_SEND.equals(action)) {
                Uri uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
                if (uri == null) return;
                current = Doc.save(this, getContentResolver().openInputStream(uri));
            } else {
                return;
            }
        } catch (Exception e) {
            status.setText("Could not open the slip: " + e.getMessage());
            return;
        }
        status.setText("");
        show(PRINT);
        if (prefs.getBoolean("auto", false) && prefs.getString("address", null) != null) {
            goBack = Intent.ACTION_VIEW.equals(action);
            if (printing) waiting = true;
            else print();
        }
    }

    private int width() { return prefs.getInt("width", 576); }
    private int dark() { return prefs.getInt("dark", 1); }
    private int copies() { return prefs.getInt("copies", 1); }

    private interface Change { void apply(SharedPreferences.Editor e); }

    private void set(Change change) {
        SharedPreferences.Editor e = prefs.edit();
        change.apply(e);
        e.apply();
        refresh();
    }

    private void show(int which) {
        tab = which;
        for (int i = 0; i < screens.length; i++) {
            screens[i].setVisibility(i == which ? View.VISIBLE : View.GONE);
            int colour = i == which ? BLUE : GREY;
            ((ImageView) tabs[i].getChildAt(0)).setColorFilter(colour);
            TextView label = (TextView) tabs[i].getChildAt(1);
            label.setTextColor(colour);
            label.setTypeface(i == which ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            tabs[i].setSelected(i == which);
        }
        refresh();
    }

    private void refresh() {
        String name = prefs.getString("name", null);
        subtitle.setText(name == null ? "No printer chosen. Tap to choose." : name + "  \u00b7  " + (width() == 384 ? "58 mm" : "80 mm"));
        if (tab == PRINT) preview();
        else if (tab == RECENT) recent();
        else settings();
    }

    // ---- Print tab ----

    private View printScreen() {
        LinearLayout screen = column();
        screen.setPadding(dp(16), 0, dp(16), dp(12));
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        title = new TextView(this);
        title.setTextColor(GREY);
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        zoomButton(bar, "\u2212", -0.25f);
        zoomButton(bar, "+", 0.25f);
        screen.addView(bar);

        pages = column();
        HorizontalScrollView across = new HorizontalScrollView(this);
        across.addView(pages);
        ScrollView down = new ScrollView(this);
        down.addView(across);
        screen.addView(down, new LinearLayout.LayoutParams(-1, 0, 1));

        status = text(screen, "", 14, INK);
        status.setPadding(0, dp(6), 0, dp(6));
        printButton = new Button(this);
        printButton.setText("Print");
        printButton.setAllCaps(false);
        printButton.setTextSize(18);
        printButton.setTextColor(Color.WHITE);
        printButton.setStateListAnimator(null);
        printButton.setBackground(round(BLUE, 14));
        printButton.setOnClickListener(v -> print());
        screen.addView(printButton, new LinearLayout.LayoutParams(-1, dp(54)));
        return screen;
    }

    private void preview() {
        pages.removeAllViews();
        final int shown = (int) ((getResources().getDisplayMetrics().widthPixels - dp(32)) * zoom);
        final Doc.Page add = bmp -> {
            ImageView image = new ImageView(this);
            image.setImageBitmap(bmp);
            image.setScaleType(ImageView.ScaleType.FIT_XY);
            image.setBackgroundColor(Color.WHITE);
            image.setPadding(dp(10), dp(12), dp(10), dp(12));
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(shown, (shown - dp(20)) * bmp.getHeight() / bmp.getWidth() + dp(24));
            at.bottomMargin = dp(10);
            pages.addView(image, at);
        };
        if (current == null) {
            title.setText("Test slip");
            add.draw(Slip.test(width()));
            return;
        }
        try {
            boolean large = Doc.render(current, width(), 10, add);
            title.setText(large ? "Large page: text will be small" : "Slip from " + when(current));
        } catch (Exception e) {
            title.setText("Could not show the slip: " + e.getMessage());
        }
    }

    // ---- Recent tab ----

    private static String when(File slip) {
        try {
            return new SimpleDateFormat("d MMM, h:mm a", Locale.getDefault()).format(new Date(Long.parseLong(slip.getName())));
        } catch (NumberFormatException e) {
            return "earlier";
        }
    }

    private void recent() {
        recentList.removeAllViews();
        File[] slips = Doc.recent(this);
        if (slips.length == 0) {
            TextView empty = text(recentList, "Nothing printed yet.\n\nSlips you send from the web app appear here, so you can print them again.", 15, GREY);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(24), dp(64), dp(24), 0);
            return;
        }
        LinearLayout list = card(recentList);
        for (int i = 0; i < slips.length; i++) {
            final File slip = slips[i];
            if (i > 0) divider(list);
            item(list, when(slip), "Open \u203a", v -> {
                current = slip;
                status.setText("");
                show(PRINT);
            });
        }
        TextView clear = text(recentList, "Clear list", 15, BLUE);
        clear.setGravity(Gravity.CENTER);
        clear.setPadding(0, dp(16), 0, dp(16));
        clear.setOnClickListener(v -> new AlertDialog.Builder(this)
            .setMessage("Remove all saved slips from this phone?")
            .setPositiveButton("Remove", (d, w) -> {
                for (File slip : Doc.recent(this)) slip.delete();
                current = null;
                recent();
            })
            .setNegativeButton("Cancel", null)
            .show());
    }

    // ---- Settings tab ----

    private void settings() {
        settingsList.removeAllViews();
        LinearLayout printer = section("Printer");
        item(printer, "Printer", prefs.getString("name", "Choose") + " \u203a", v -> choosePrinter());
        divider(printer);
        item(printer, "Test slip", "Show \u203a", v -> {
            current = null;
            status.setText("");
            show(PRINT);
        });

        LinearLayout paper = section("Slip");
        choice(paper, "Paper width", new String[] {"58 mm", "80 mm"}, width() == 384 ? 0 : 1, i -> set(e -> e.putInt("width", i == 0 ? 384 : 576)));
        divider(paper);
        choice(paper, "Darkness", new String[] {"Light", "Normal", "Dark"}, dark(), i -> set(e -> e.putInt("dark", i)));
        divider(paper);
        choice(paper, "Copies", new String[] {"1", "2", "3"}, copies() - 1, i -> set(e -> e.putInt("copies", i + 1)));

        LinearLayout web = section("From the web app");
        Switch auto = new Switch(this);
        auto.setText("Print as soon as a slip arrives");
        auto.setTextSize(16);
        auto.setTextColor(INK);
        auto.setPadding(0, dp(14), 0, dp(14));
        auto.setChecked(prefs.getBoolean("auto", false));
        auto.setOnCheckedChangeListener((b, on) -> prefs.edit().putBoolean("auto", on).apply());
        web.addView(auto, new LinearLayout.LayoutParams(-1, -2));

        TextView version = text(settingsList, "Version 0.3", 12, GREY);
        version.setGravity(Gravity.CENTER);
        version.setPadding(0, dp(20), 0, dp(20));
    }

    private LinearLayout section(String name) {
        TextView label = text(settingsList, name, 13, GREY);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setPadding(dp(4), dp(16), 0, 0);
        return card(settingsList);
    }

    private void item(LinearLayout into, String label, String value, View.OnClickListener on) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(52));
        TextView left = new TextView(this);
        left.setText(label);
        left.setTextSize(16);
        left.setTextColor(INK);
        row.addView(left, new LinearLayout.LayoutParams(0, -2, 1));
        TextView right = new TextView(this);
        right.setText(value);
        right.setTextSize(15);
        right.setTextColor(BLUE);
        row.addView(right);
        row.setOnClickListener(on);
        into.addView(row);
    }

    private interface Pick { void at(int index); }

    /** A row of buttons with one filled in, so every choice is visible. */
    private void choice(LinearLayout into, String label, String[] options, int chosen, Pick pick) {
        TextView name = text(into, label, 16, INK);
        name.setPadding(0, dp(12), 0, dp(8));
        LinearLayout row = new LinearLayout(this);
        row.setBackground(round(PAGE, 10));
        row.setPadding(dp(3), dp(3), dp(3), dp(3));
        for (int i = 0; i < options.length; i++) {
            final int index = i;
            TextView option = new TextView(this);
            option.setText(options[i]);
            option.setTextSize(15);
            option.setGravity(Gravity.CENTER);
            option.setTextColor(i == chosen ? Color.WHITE : INK);
            if (i == chosen) option.setBackground(round(BLUE, 8));
            option.setSelected(i == chosen);
            option.setOnClickListener(v -> pick.at(index));
            row.addView(option, new LinearLayout.LayoutParams(0, dp(40), 1));
        }
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(-1, -2);
        at.bottomMargin = dp(12);
        into.addView(row, at);
    }

    // ---- Shared pieces ----

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private GradientDrawable round(int colour, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(colour);
        d.setCornerRadius(dp(radius));
        return d;
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private ScrollView scrolling(LinearLayout content) {
        content.setPadding(dp(16), 0, dp(16), dp(16));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        return scroll;
    }

    private LinearLayout card(LinearLayout into) {
        LinearLayout card = column();
        card.setBackground(round(Color.WHITE, 14));
        card.setPadding(dp(16), dp(2), dp(16), dp(2));
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(-1, -2);
        at.topMargin = dp(8);
        into.addView(card, at);
        return card;
    }

    private void divider(LinearLayout into) {
        View line = new View(this);
        line.setBackgroundColor(LINE);
        into.addView(line, new LinearLayout.LayoutParams(-1, Math.max(1, dp(1) / 2)));
    }

    private TextView text(LinearLayout into, String value, int size, int colour) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(colour);
        into.addView(t);
        return t;
    }

    private void zoomButton(LinearLayout bar, String label, float step) {
        TextView b = new TextView(this);
        b.setText(label);
        b.setTextSize(24);
        b.setTextColor(BLUE);
        b.setGravity(Gravity.CENTER);
        b.setContentDescription(step > 0 ? "Zoom in" : "Zoom out");
        b.setOnClickListener(v -> {
            zoom = Math.max(0.5f, Math.min(2.5f, zoom + step));
            preview();
        });
        bar.addView(b, new LinearLayout.LayoutParams(dp(48), dp(44)));
    }

    private String[] needed() {
        return Build.VERSION.SDK_INT >= 31
            ? new String[] {Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN}
            : new String[] {Manifest.permission.ACCESS_FINE_LOCATION};
    }

    private boolean askPermissions() {
        for (String p : needed()) {
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(needed(), 1);
                return false;
            }
        }
        return true;
    }

    private BluetoothAdapter adapter() {
        BluetoothAdapter a = ((BluetoothManager) getSystemService(BLUETOOTH_SERVICE)).getAdapter();
        if (a == null || !a.isEnabled()) {
            status.setText("Turn Bluetooth on, then try again.");
            return null;
        }
        return a;
    }

    /** Paired printers first; nearby LE printers, which often are not paired, appear as they are found. */
    private void choosePrinter() {
        if (!askPermissions()) return;
        BluetoothAdapter a = adapter();
        if (a == null) return;
        final List<BluetoothDevice> devices = new ArrayList<>();
        final List<Boolean> le = new ArrayList<>();
        final ArrayAdapter<String> list = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1);
        for (BluetoothDevice d : a.getBondedDevices()) {
            boolean onlyLe = d.getType() == BluetoothDevice.DEVICE_TYPE_LE;
            devices.add(d);
            le.add(onlyLe);
            list.add(d.getName() + (onlyLe ? "  (paired, LE)" : "  (paired)"));
        }
        final BluetoothLeScanner scanner = a.getBluetoothLeScanner();
        final ScanCallback found = new ScanCallback() {
            @Override public void onScanResult(int type, ScanResult r) {
                BluetoothDevice d = r.getDevice();
                if (d.getName() == null || devices.contains(d)) return;
                devices.add(d);
                le.add(true);
                list.add(d.getName() + "  (nearby, LE)");
            }
        };
        if (scanner != null) scanner.startScan(found);
        new AlertDialog.Builder(this)
            .setTitle("Choose your printer")
            .setAdapter(list, (dialog, i) -> {
                prefs.edit().putString("address", devices.get(i).getAddress())
                    .putString("name", devices.get(i).getName()).putBoolean("le", le.get(i)).apply();
                status.setText("");
                refresh();
            })
            .setOnDismissListener(dialog -> { if (scanner != null && a.isEnabled()) scanner.stopScan(found); })
            .show();
    }

    private void print() {
        if (printing || !askPermissions()) return;
        BluetoothAdapter a = adapter();
        if (a == null) return;
        String address = prefs.getString("address", null);
        if (address == null) {
            choosePrinter();
            return;
        }
        final BluetoothDevice device = a.getRemoteDevice(address);
        final boolean le = prefs.getBoolean("le", false);
        final File slipFile = current;
        final int width = width(), threshold = THRESHOLD[dark()], copies = copies();
        printing = true;
        printButton.setEnabled(false);
        printButton.setAlpha(0.5f);
        status.setText("Printing\u2026");
        new Thread(() -> {
            String result;
            try {
                a.cancelDiscovery();
            } catch (SecurityException ignored) { }
            try {
                final ByteArrayOutputStream slip = new ByteArrayOutputStream();
                final Doc.Page add = bmp -> {
                    Slip.raster(slip, bmp, threshold);
                    slip.write(0x1B); slip.write('d'); slip.write(4); // feed, to tear off
                };
                if (slipFile == null) add.draw(Slip.test(width));
                else Doc.render(slipFile, width, Doc.MAX_PAGES, add);
                ByteArrayOutputStream job = new ByteArrayOutputStream();
                job.write(0x1B); job.write('@');
                for (int i = 0; i < copies; i++) slip.writeTo(job);
                byte[] data = job.toByteArray();
                if (le) {
                    Link.lowEnergy(this, device, data);
                } else {
                    try {
                        Link.classic(device, data);
                    } catch (Exception classic) {
                        // A dual-mode printer may answer only on LE.
                        if (device.getType() != BluetoothDevice.DEVICE_TYPE_DUAL) throw classic;
                        Link.lowEnergy(this, device, data);
                    }
                }
                result = "Printed.";
            } catch (Exception e) {
                result = "Could not print: " + e.getMessage() + "\n\nCheck the printer is on, has paper, and no other app is using it. Then tap Print again.";
            }
            final String text = result;
            final boolean ok = result.equals("Printed.");
            ui.post(() -> {
                printing = false;
                printButton.setEnabled(true);
                printButton.setAlpha(1f);
                status.setText(text);
                if (ok && waiting) {
                    waiting = false;
                    print();
                } else if (ok && goBack) {
                    goBack = false;
                    moveTaskToBack(true);
                }
            });
        }).start();
    }
}
