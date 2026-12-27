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
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;

@SuppressLint("MissingPermission")
public class MainActivity extends Activity {
    private static final int BLUE = 0xFF1557D6, INK = 0xFF111827, GREY = 0xFF6B7280, PAGE = 0xFFF1F3F6;
    private static final String[] DARKNESS = {"Light", "Normal", "Dark"};
    private static final int[] THRESHOLD = {130, 165, 205};

    private final Handler ui = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private TextView printerRow, paperRow, darkRow, copiesRow, autoRow, testRow, status, title;
    private Button printButton;
    private LinearLayout pages;
    private boolean printing;
    private boolean showTest;
    private boolean waiting; // a slip arrived while another was printing
    private boolean goBack; // return to the web page once its slip has printed
    private float zoom = 1f;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("printer", MODE_PRIVATE);
        getWindow().setStatusBarColor(PAGE);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);

        LinearLayout page = column();
        page.setPadding(dp(16), dp(12), dp(16), dp(16));

        TextView heading = text(page, "MFC Print", 22, INK);
        heading.setTypeface(Typeface.DEFAULT_BOLD);

        LinearLayout preview = card(page);
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        title = new TextView(this);
        title.setTextColor(GREY);
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        zoomButton(bar, "\u2212", -0.25f);
        zoomButton(bar, "+", 0.25f);
        preview.addView(bar);
        pages = column();
        HorizontalScrollView across = new HorizontalScrollView(this);
        across.addView(pages);
        preview.addView(across);

        printButton = new Button(this);
        printButton.setText("Print");
        printButton.setAllCaps(false);
        printButton.setTextSize(18);
        printButton.setTextColor(Color.WHITE);
        printButton.setBackground(round(BLUE, 12));
        printButton.setOnClickListener(v -> print());
        LinearLayout.LayoutParams big = new LinearLayout.LayoutParams(-1, dp(56));
        big.topMargin = dp(12);
        page.addView(printButton, big);
        status = text(page, "", 15, INK);
        status.setPadding(0, dp(8), 0, 0);

        LinearLayout options = card(page);
        printerRow = row(options, v -> choosePrinter());
        paperRow = row(options, v -> set(e -> e.putInt("width", width() == 384 ? 576 : 384)));
        darkRow = row(options, v -> set(e -> e.putInt("dark", (dark() + 1) % 3)));
        copiesRow = row(options, v -> set(e -> e.putInt("copies", copies() % 3 + 1)));
        autoRow = row(options, v -> set(e -> e.putBoolean("auto", !prefs.getBoolean("auto", false))));
        testRow = row(options, v -> {
            showTest = !showTest || !Doc.file(this).exists();
            settings();
        });

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(PAGE);
        scroll.setFitsSystemWindows(true);
        scroll.addView(page);
        setContentView(scroll);
        settings();
        askPermissions();
        if (state == null) receive(getIntent());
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
                String pdf = intent.getStringExtra("gz");
                if (pdf == null) return;
                Doc.save(this, new GZIPInputStream(new ByteArrayInputStream(Base64.decode(pdf, Base64.DEFAULT))));
            } else if (Intent.ACTION_SEND.equals(action)) {
                Uri uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
                if (uri == null) return;
                Doc.save(this, getContentResolver().openInputStream(uri));
            } else {
                return;
            }
        } catch (Exception e) {
            status.setText("Could not open the slip: " + e.getMessage());
            return;
        }
        showTest = false;
        status.setText("");
        settings();
        if (prefs.getBoolean("auto", false) && prefs.getString("address", null) != null) {
            goBack = Intent.ACTION_VIEW.equals(action);
            if (printing) waiting = true;
            else print();
        }
    }

    private int width() { return prefs.getInt("width", 576); }
    private int dark() { return prefs.getInt("dark", 1); }
    private int copies() { return prefs.getInt("copies", 1); }
    private boolean test() { return showTest || !Doc.file(this).exists(); }

    private interface Change { void apply(SharedPreferences.Editor e); }

    private void set(Change change) {
        SharedPreferences.Editor e = prefs.edit();
        change.apply(e);
        e.apply();
        settings();
    }

    private void settings() {
        line(printerRow, "Printer", prefs.getString("name", "Choose"));
        line(paperRow, "Paper", width() == 384 ? "58 mm" : "80 mm");
        line(darkRow, "Darkness", DARKNESS[dark()]);
        line(copiesRow, "Copies", String.valueOf(copies()));
        line(autoRow, "Print as soon as a slip arrives", prefs.getBoolean("auto", false) ? "On" : "Off");
        line(testRow, test() && Doc.file(this).exists() ? "Back to the last slip" : "Test slip", "Show");
        preview();
    }

    private void preview() {
        pages.removeAllViews();
        final int screen = getResources().getDisplayMetrics().widthPixels - dp(64);
        final int shown = (int) (screen * zoom);
        final Doc.Page add = bmp -> {
            ImageView image = new ImageView(this);
            image.setImageBitmap(bmp);
            image.setScaleType(ImageView.ScaleType.FIT_XY);
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(shown, shown * bmp.getHeight() / bmp.getWidth());
            at.topMargin = dp(8);
            pages.addView(image, at);
        };
        if (test()) {
            title.setText("Test slip");
            add.draw(Slip.test(width()));
            return;
        }
        try {
            boolean large = Doc.render(this, width(), 10, add);
            title.setText(large ? "Large page: text will be small. Choose Thermal in the web app." : "Last slip");
        } catch (Exception e) {
            title.setText("Could not show the slip: " + e.getMessage());
        }
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private static GradientDrawable round(int colour, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(colour);
        d.setCornerRadius(radius * 3);
        return d;
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout card(LinearLayout into) {
        LinearLayout card = column();
        card.setBackground(round(Color.WHITE, 12));
        card.setPadding(dp(16), dp(8), dp(16), dp(8));
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(-1, -2);
        at.topMargin = dp(12);
        into.addView(card, at);
        return card;
    }

    private TextView text(LinearLayout into, String value, int size, int colour) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(colour);
        into.addView(t);
        return t;
    }

    private TextView row(LinearLayout into, View.OnClickListener on) {
        TextView t = text(into, "", 16, INK);
        t.setPadding(0, dp(14), 0, dp(14));
        t.setOnClickListener(on);
        return t;
    }

    private static void line(TextView row, String label, String value) {
        SpannableString s = new SpannableString(label + ":  " + value + "  \u203a");
        s.setSpan(new ForegroundColorSpan(BLUE), label.length() + 1, s.length(), 0);
        row.setText(s);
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
        bar.addView(b, new LinearLayout.LayoutParams(dp(48), dp(48)));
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
                settings();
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
        final boolean test = test();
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
                if (test) add.draw(Slip.test(width));
                else Doc.render(this, width, Doc.MAX_PAGES, add);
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
