package com.mfc.print;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.graphics.Bitmap;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.text.InputType;
import android.text.SpannableString;
import android.text.TextUtils;
import android.util.TypedValue;
import android.text.style.ForegroundColorSpan;
import android.util.Base64;
import android.view.Gravity;
import android.widget.HorizontalScrollView;
import java.io.ByteArrayInputStream;
import android.widget.FrameLayout;
import android.widget.Switch;
import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.GZIPInputStream;

@SuppressLint("MissingPermission")
public class MainActivity extends Activity {
    static final int BLUE = 0xFF1557D6, INK = 0xFF111827, GREY = 0xFF5B6472, PAGE = 0xFFF1F3F6, LINE = 0xFFE5E7EB;
    private static final int PRINTING = 1, CHOOSING = 2, SCANNING = 3; // why permission was asked
    private static final int PRINT = 0, BILL = 1, CREATE = 2, RECENT = 3, SETTINGS = 4;
    private static final String[] TABS = {"Print", "Bill", "Create", "Recent", "Settings"};
    private static final String[] KIND_IDS = {Printer.RECEIPT, Printer.OFFICE, Printer.PINS, Printer.NINE_PINS};
    private static final String[] KINDS = {"Receipt printer", "Inkjet or laser", "Dot matrix, 24 pins", "Dot matrix, 9 pins"};
    private static final int[] ICONS = {R.drawable.ic_print, R.drawable.ic_bill, R.drawable.ic_create, R.drawable.ic_recent, R.drawable.ic_settings};

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService thumbnails = Executors.newSingleThreadExecutor(); // one at a time: PDFs are not thread safe
    private SharedPreferences prefs;
    BillScreen bills;
    ShopScreen shop;
    BillStore store;
    ItemScreen items;
    MakeScreen make;
    DesignScreen design;
    private ScanScreen.Found scanned; // waiting for the camera to be allowed
    private TextView heading, subtitle, status, title;
    private Button printButton, allButton;
    private LinearLayout pages, recentList, settingsList;
    private final View[] screens = new View[5];
    private final LinearLayout[] tabs = new LinearLayout[5];
    private int tab = PRINT;
    private File current; // the slip on the Print tab; null shows the test slip
    private File newest; // the latest slip seen, to notice one that came through the print list
    private final List<File> batch = new ArrayList<>(); // several files shared together, not yet printed
    private boolean printing;
    private final List<File> waiting = new ArrayList<>(); // asked for while another was printing
    private boolean goBack; // return to the web page once its slip has printed
    private float zoom = 1f;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("printer", MODE_PRIVATE);
        shop = new ShopScreen(this);
        store = new BillStore(this);
        items = new ItemScreen(this);
        make = new MakeScreen(this);
        design = new DesignScreen(this);
        bills = new BillScreen(this, shop);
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
        top.setPadding(dp(20), dp(12), dp(20), 0);
        heading = text(top, "", 20, INK);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        heading.setSingleLine();
        heading.setEllipsize(TextUtils.TruncateAt.END);
        subtitle = text(top, "", 14, BLUE);
        subtitle.setGravity(Gravity.CENTER_VERTICAL);
        subtitle.setMinimumHeight(dp(48));
        press(subtitle);
        subtitle.setOnClickListener(v -> choosePrinter());
        root.addView(top);

        FrameLayout body = new FrameLayout(this);
        screens[PRINT] = printScreen();
        screens[BILL] = bills.view();
        screens[CREATE] = make.view();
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
            press(item);
            tabs[i] = item;
            nav.addView(item, new LinearLayout.LayoutParams(0, dp(62), 1));
        }
        root.addView(nav);
        setContentView(root);

        File[] slips = Doc.recent(this);
        current = newest = slips.length > 0 ? slips[0] : null;
        String action = getIntent().getAction();
        boolean slipArrived = Intent.ACTION_VIEW.equals(action) || Intent.ACTION_SEND.equals(action) || Intent.ACTION_SEND_MULTIPLE.equals(action);
        // by name, so a number saved by an older version cannot open the wrong tab
        int saved = state == null ? -1 : Arrays.asList(TABS).indexOf(state.getString("tab"));
        show(saved >= 0 ? saved : slipArrived ? PRINT : BILL);
        SharedPreferences own = BillStore.shop(this);
        if (state == null && !slipArrived && own.getString("name", "").isEmpty() && !own.getBoolean("asked", false)) {
            own.edit().putBoolean("asked", true).apply();
            shop.edit(this::refresh);
        }
        if (prefs.getString("address", null) == null || Printer.bluetooth(prefs)) askPermissions(PRINTING);
        if (state == null) receive(getIntent());
    }

    @Override protected void onResume() {
        super.onResume();
        File[] slips = Doc.recent(this);
        if (slips.length > 0 && !slips[0].equals(newest)) {
            current = newest = slips[0];
            batch.clear();
            status.setText("");
            refresh();
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        if (!shop.result(request, result, data) && !make.result(request, result, data)) super.onActivityResult(request, result, data);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("tab", TABS[tab]);
    }

    /** Turning the phone must not restart the screen: a print or a half-typed item would be lost. */
    @Override public void onConfigurationChanged(Configuration now) {
        super.onConfigurationChanged(now);
        refresh();
    }

    @Override public void onBackPressed() {
        if (tab != BILL) show(BILL);
        else super.onBackPressed();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        receive(intent);
    }

    /** A slip from the web app's button, or files shared to this app. */
    private void receive(Intent intent) {
        String action = intent == null ? null : intent.getAction();
        final List<Uri> files = new ArrayList<>();
        final String data = Intent.ACTION_VIEW.equals(action) ? intent.getStringExtra("gz") : null;
        if (Intent.ACTION_SEND.equals(action)) {
            files.add(intent.getParcelableExtra(Intent.EXTRA_STREAM));
        } else if (Intent.ACTION_SEND_MULTIPLE.equals(action)) {
            List<Uri> shared = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (shared != null) files.addAll(shared);
        }
        files.removeAll(Collections.singleton(null));
        if (data == null && files.isEmpty()) return;
        status.setText("Opening\u2026");
        new Thread(() -> {
            final List<File> slips = new ArrayList<>();
            String problem = files.size() > Doc.KEEP ? "Only the first " + Doc.KEEP + " files were opened." : "";
            int count = data != null ? 1 : Math.min(files.size(), Doc.KEEP);
            for (int i = 0; i < count; i++) {
                try {
                    slips.add(Doc.save(this, data != null
                        ? new GZIPInputStream(new ByteArrayInputStream(Base64.decode(data, Base64.DEFAULT)))
                        : getContentResolver().openInputStream(files.get(i))));
                } catch (Exception e) {
                    problem += (problem.isEmpty() ? "" : "\n") + (count == 1 ? "" : "File " + (i + 1) + " of " + count + ": ")
                        + "Could not open the slip: " + e.getMessage();
                }
            }
            final String text = problem;
            ui.post(() -> opened(slips, text, data != null));
        }).start();
    }

    private void opened(List<File> slips, String problem, boolean fromWeb) {
        if (isDestroyed()) return;
        if (!printing) status.setText(problem);
        if (slips.isEmpty()) return;
        current = slips.get(0);
        batch.clear();
        if (slips.size() > 1) batch.addAll(slips);
        newest = Doc.recent(this)[0];
        show(PRINT);
        if (prefs.getBoolean("auto", false) && prefs.getString("address", null) != null) {
            goBack = fromWeb;
            if (printing) waiting.addAll(batch.isEmpty() ? Collections.singletonList(current) : batch);
            else printNew();
        }
    }

    private void printNew() { print(batch.isEmpty() ? Collections.singletonList(current) : new ArrayList<>(batch)); }

    /** Shows a slip on the Print tab and prints it. */
    void printSlip(File slip) {
        goBack = false;
        current = slip;
        newest = Doc.recent(this)[0]; // not the reprinted one, or onResume would swap it away
        batch.clear();
        if (!printing) status.setText("");
        show(PRINT);
        if (printing) {
            waiting.add(slip);
            status.setText("Printing\u2026 this one is next.");
        } else {
            print(Collections.singletonList(slip));
        }
    }

    int paper() { return width(); }

    int darkness() { return dark(); }

    private void printTest() {
        try {
            Bitmap bill = BillSlip.draw(shop.sample(BillStore.style(this)), width(), ShopScreen.logo(this));
            printSlip(Doc.save(this, bill, dark()));
        } catch (IOException e) {
            new AlertDialog.Builder(this).setMessage("Could not make the test slip: " + e.getMessage()).setPositiveButton("OK", null).show();
        }
    }

    /** Shows one slip on the Print tab. */
    private void open(File slip) {
        current = slip;
        batch.clear();
        status.setText("");
        show(PRINT);
    }

    /** Shows a slip just drawn here, not yet printed. */
    void made(File slip) {
        newest = slip; // or onResume would take it for one from the print list
        open(slip);
    }

    private String kind() { return Printer.kind(prefs); }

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

    void refresh() {
        String name = prefs.getString("name", null);
        heading.setText(BillStore.shop(this).getString("name", "OpenPrint"));
        subtitle.setText(name == null ? "Choose a printer \u203a" : name + "  \u00b7  " + (!kind().equals(Printer.RECEIPT) ? KINDS[Arrays.asList(KIND_IDS).indexOf(kind())] : width() == 384 ? "58 mm" : "80 mm") + " \u203a");
        if (tab == PRINT) preview();
        else if (tab == BILL) bills.refresh();
        else if (tab == RECENT) recent();
        else if (tab == SETTINGS) settings();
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
        allButton = button("", Color.WHITE, BLUE, v -> print(new ArrayList<>(batch)));
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(-1, dp(54));
        at.bottomMargin = dp(8);
        screen.addView(allButton, at);
        printButton = button("Print", BLUE, Color.WHITE, v -> print(Collections.singletonList(current)));
        screen.addView(printButton, new LinearLayout.LayoutParams(-1, dp(54)));
        return screen;
    }

    Button button(String label, int back, int ink, View.OnClickListener on) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(18);
        b.setTextColor(ink);
        b.setStateListAnimator(null);
        GradientDrawable shape = round(back, 14);
        if (back == Color.WHITE) shape.setStroke(dp(1), ink); // or a white button vanishes into the page
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33808080), shape, null));
        b.setOnClickListener(on);
        return b;
    }

    private void showAll() {
        allButton.setVisibility(batch.isEmpty() ? View.GONE : View.VISIBLE);
        allButton.setText("Print all (" + batch.size() + ")");
    }

    private void preview() {
        showAll();
        pages.removeAllViews();
        final int shown = (int) ((getResources().getDisplayMetrics().widthPixels - dp(32)) * zoom);
        final ColorMatrix grey = new ColorMatrix();
        grey.setSaturation(0);
        final Doc.Page add = (bmp, photo) -> {
            ImageView image = new ImageView(this);
            if (kind().equals(Printer.OFFICE)) {
                image.setImageBitmap(bmp);
                if (!prefs.getBoolean("colour", true)) image.setColorFilter(new ColorMatrixColorFilter(grey));
            } else {
                image.setImageBitmap(Slip.shown(bmp, dark(), photo));
            }
            image.setScaleType(ImageView.ScaleType.FIT_XY);
            image.setBackgroundColor(Color.WHITE);
            image.setPadding(dp(10), dp(12), dp(10), dp(12));
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(shown, (shown - dp(20)) * bmp.getHeight() / bmp.getWidth() + dp(24));
            at.bottomMargin = dp(10);
            pages.addView(image, at);
        };
        printButton.setVisibility(current == null ? View.GONE : View.VISIBLE);
        if (current == null) {
            title.setText("");
            TextView empty = text(pages, "Share a PDF or picture to OpenPrint, and it appears here.", 15, GREY);
            empty.setPadding(dp(8), dp(48), dp(8), dp(16));
            // the sideways scroller gives no width to wrap within
            int across = getResources().getDisplayMetrics().widthPixels - dp(32);
            empty.setLayoutParams(new LinearLayout.LayoutParams(across, -2));
            pages.addView(button("New bill", BLUE, Color.WHITE, v -> {
                bills.fresh();
                show(BILL);
            }), new LinearLayout.LayoutParams(across, dp(54)));
            return;
        }
        try {
            boolean large = Doc.render(current, width(), 10, add);
            title.setText(large && kind().equals(Printer.RECEIPT) ? "Large page: text will be small" : "Slip from " + when(current));
        } catch (Exception | OutOfMemoryError e) {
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
            TextView empty = text(recentList, "Nothing yet.\n\nWhat you print or make appears here, so you can print it again.", 15, GREY);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(24), dp(64), dp(24), 0);
            return;
        }
        LinearLayout list = card(recentList);
        for (int i = 0; i < slips.length; i++) {
            final File slip = slips[i];
            if (i > 0) divider(list);
            item(list, when(slip), "Open \u203a", v -> open(slip));
            thumbnail((LinearLayout) list.getChildAt(list.getChildCount() - 1), slip);
        }
        TextView clear = text(recentList, "Clear list", 15, BLUE);
        clear.setGravity(Gravity.CENTER);
        clear.setPadding(0, dp(16), 0, dp(16));
        clear.setOnClickListener(v -> new AlertDialog.Builder(this)
            .setMessage("Remove all saved slips from this phone?")
            .setPositiveButton("Remove", (d, w) -> {
                for (File slip : Doc.recent(this)) slip.delete();
                current = null;
                batch.clear();
                recent();
            })
            .setNegativeButton("Cancel", null)
            .show());
    }

    /** The top of the slip, drawn off the screen's thread, as a PDF can take a moment. */
    private void thumbnail(LinearLayout row, File slip) {
        ImageView image = new ImageView(this);
        image.setBackgroundColor(PAGE);
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(dp(56), dp(56));
        at.setMargins(0, dp(6), dp(12), dp(6));
        row.addView(image, 0, at);
        thumbnails.execute(() -> {
            try {
                Doc.render(slip, 192, 1, (page, photo) -> {
                    Bitmap top = Bitmap.createBitmap(page, 0, 0, page.getWidth(), Math.min(page.getHeight(), page.getWidth()));
                    ui.post(() -> image.setImageBitmap(top));
                });
            } catch (Exception | OutOfMemoryError e) {
                // the row still opens it, and says there what is wrong
            }
        });
    }

    // ---- Settings tab ----

    private void settings() {
        settingsList.removeAllViews();
        LinearLayout printer = section("Printer");
        item(printer, "Printer", prefs.getString("name", "Choose") + " \u203a", v -> choosePrinter());
        divider(printer);
        item(printer, "Print a test", "Print \u203a", v -> printTest());
        if (kind().equals(Printer.OFFICE)) {
            divider(printer);
            flag(printer, "Print in colour (if the printer has it)", "colour", true);
        } else if (kind().equals(Printer.RECEIPT)) {
            divider(printer);
            flag(printer, "Cut paper (printers with a cutter)", "cut", false);
            divider(printer);
            flag(printer, "Open cash drawer when printing", "drawer", false);
        }

        LinearLayout paper = section("Slip");
        choice(paper, "Paper width", new String[] {"58 mm", "80 mm"}, width() == 384 ? 0 : 1, i -> set(e -> e.putInt("width", i == 0 ? 384 : 576)));
        divider(paper);
        choice(paper, "Darkness", new String[] {"Light", "Normal", "Dark"}, dark(), i -> set(e -> e.putInt("dark", i)));
        divider(paper);
        choice(paper, "Copies", new String[] {"1", "2", "3"}, copies() - 1, i -> set(e -> e.putInt("copies", i + 1)));

        LinearLayout own = section("Shop");
        item(own, "Templates", "Change \u203a", v -> shop.templates(this::settings));
        divider(own);
        item(own, "Saved items", "Edit \u203a", v -> itemList());
        divider(own);
        item(own, "Save backup", "Save \u203a", v -> shop.saveBackup());
        divider(own);
        item(own, "Restore backup", "Restore \u203a", v -> shop.restoreBackup());
        divider(own);
        item(own, "Shop details", BillStore.shop(this).getString("name", "Add") + " \u203a", v -> shop.edit(this::settings));

        LinearLayout system = section("Print from any app");
        item(system, "Show OpenPrint in the printer list", "Turn on \u203a", v -> startActivity(new Intent(Settings.ACTION_PRINT_SETTINGS)));

        LinearLayout web = section("From the web app");
        flag(web, "Print as soon as a slip arrives", "auto", false);

        TextView version = text(settingsList, "Version " + version(), 12, GREY);
        version.setGravity(Gravity.CENTER);
        version.setPadding(0, dp(20), 0, dp(20));
    }

    private String version() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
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
        right.setTextColor(GREY);
        row.addView(right);
        row.setOnClickListener(on);
        press(row);
        into.addView(row);
    }

    /** A printer setting that is on or off. */
    private void flag(LinearLayout into, String label, String key, boolean usual) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextSize(16);
        s.setTextColor(INK);
        s.setPadding(0, dp(14), 0, dp(14));
        s.setChecked(prefs.getBoolean(key, usual));
        s.setOnCheckedChangeListener((b, on) -> prefs.edit().putBoolean(key, on).apply());
        into.addView(s, new LinearLayout.LayoutParams(-1, -2));
    }

    interface Pick { void at(int index); }

    /** A row of buttons with one filled in, so every choice is visible. */
    void choice(LinearLayout into, String label, String[] options, int chosen, Pick pick) {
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
            press(option);
            row.addView(option, new LinearLayout.LayoutParams(0, dp(48), 1));
        }
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(-1, -2);
        at.bottomMargin = dp(12);
        into.addView(row, at);
    }

    // ---- Shared pieces ----

    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    void press(View view) {
        TypedValue ripple = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
        view.setForeground(getDrawable(ripple.resourceId));
    }

    GradientDrawable round(int colour, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(colour);
        d.setCornerRadius(dp(radius));
        return d;
    }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    void itemList() { items.list(this::refresh); }

    ScrollView scroller(View content) {
        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        return scroll;
    }

    private ScrollView scrolling(LinearLayout content) {
        content.setPadding(dp(16), 0, dp(16), dp(16));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        return scroll;
    }

    LinearLayout card(LinearLayout into) {
        LinearLayout card = column();
        card.setBackground(round(Color.WHITE, 14));
        card.setPadding(dp(16), dp(2), dp(16), dp(2));
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(-1, -2);
        at.topMargin = dp(8);
        into.addView(card, at);
        return card;
    }

    void divider(LinearLayout into) {
        View line = new View(this);
        line.setBackgroundColor(LINE);
        into.addView(line, new LinearLayout.LayoutParams(-1, Math.max(1, dp(1) / 2)));
    }

    TextView text(LinearLayout into, String value, int size, int colour) {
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
        press(b);
        bar.addView(b, new LinearLayout.LayoutParams(dp(48), dp(48)));
    }

    private String[] needed() {
        return Build.VERSION.SDK_INT >= 31
            ? new String[] {Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN}
            : new String[] {Manifest.permission.ACCESS_FINE_LOCATION};
    }

    private boolean allowed() {
        for (String p : needed()) if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) return false;
        return true;
    }

    private boolean askPermissions(int why) {
        if (allowed()) return true;
        requestPermissions(needed(), why);
        return false;
    }

    @Override public void onRequestPermissionsResult(int why, String[] permissions, int[] results) {
        if (why == SCANNING && scanned != null) {
            if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) new ScanScreen(this, scanned);
            else new AlertDialog.Builder(this).setMessage("To scan, allow the camera for OpenPrint in Android's settings. You can also type the barcode's number.")
                .setPositiveButton("OK", null).show();
            scanned = null;
        }
        if (why != CHOOSING) return;
        if (allowed()) choosePrinter();
        else status.setText("Allow Nearby devices for OpenPrint in Android's settings, to use a Bluetooth printer.");
    }

    /** Opens the camera to read one barcode. */
    void scan(ScanScreen.Found then) {
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            new ScanScreen(this, then);
            return;
        }
        scanned = then;
        requestPermissions(new String[] {Manifest.permission.CAMERA}, SCANNING);
    }

    private void choose(String type, String address, String name) { choose(type, address, name, Printer.RECEIPT); }

    private void choose(String type, String address, String name, String kind) {
        prefs.edit().putString("type", type).putString("kind", kind).putBoolean("le", type.equals("le"))
            .putString("address", address).putString("name", name).apply();
        status.setText("");
        refresh();
    }

    /** Paired printers first; nearby LE printers, which often are not paired, appear as they are found. */
    private void choosePrinter() {
        final ArrayAdapter<String> list = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1);
        final List<Runnable> picks = new ArrayList<>();
        BluetoothManager manager = (BluetoothManager) getSystemService(BLUETOOTH_SERVICE);
        final BluetoothAdapter a = manager == null ? null : manager.getAdapter();
        BluetoothLeScanner scanner = null;
        ScanCallback found = null;

        for (UsbDevice d : UsbLink.printers(this)) {
            String name = d.getProductName() == null ? "USB printer" : d.getProductName();
            list.add(name + "  (USB, Beta)");
            picks.add(() -> askKind(name, kind -> {
                choose("usb", UsbLink.address(d), name, kind);
                allowUsb(d);
            }));
        }
        list.add("Add Wi-Fi printer\u2026  (Beta)");
        picks.add(() -> askKind("Wi-Fi printer", this::addWifi));
        if (a != null && !allowed()) {
            list.add("Find Bluetooth printers\u2026");
            picks.add(() -> askPermissions(CHOOSING));
        } else if (a != null && !a.isEnabled()) {
            list.add("Turn Bluetooth on\u2026");
            picks.add(() -> startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)));
        } else if (a != null) {
            final List<BluetoothDevice> devices = new ArrayList<>(a.getBondedDevices());
            int top = 0;
            for (BluetoothDevice d : devices) {
                boolean le = d.getType() == BluetoothDevice.DEVICE_TYPE_LE;
                list.insert(d.getName() + (le ? "  (paired, LE)" : "  (paired)"), top);
                picks.add(top++, () -> choose(le ? "le" : "bt", d.getAddress(), d.getName()));
            }
            scanner = a.getBluetoothLeScanner();
            found = new ScanCallback() {
                @Override public void onScanResult(int type, ScanResult r) {
                    BluetoothDevice d = r.getDevice();
                    if (d.getName() == null || devices.contains(d)) return;
                    devices.add(d);
                    picks.add(() -> choose("le", d.getAddress(), d.getName()));
                    list.add(d.getName() + "  (nearby, LE)");
                }
            };
            if (scanner != null) scanner.startScan(found);
        }
        final BluetoothLeScanner scanning = scanner;
        final ScanCallback stop = found;
        new AlertDialog.Builder(this)
            .setTitle("Choose your printer")
            .setAdapter(list, (dialog, i) -> picks.get(i).run())
            .setOnDismissListener(dialog -> { if (scanning != null && a.isEnabled()) scanning.stopScan(stop); })
            .show();
    }

    private interface Kind { void picked(String kind); }

    /** Neither a cable nor a network address says what sort of printer is there. */
    private void askKind(String title, Kind then) {
        String[] labels = KINDS.clone();
        labels[2] += " (such as Epson LQ)";
        labels[3] += " (such as Epson LX, TVS MSP)";
        new AlertDialog.Builder(this).setTitle(title).setItems(labels, (d, i) -> then.picked(KIND_IDS[i])).show();
    }

    private void addWifi(String kind) {
        final boolean office = kind.equals(Printer.OFFICE);
        LinearLayout form = column();
        form.setPadding(dp(24), dp(8), dp(24), 0);
        final EditText host = new EditText(this), port = new EditText(this);
        host.setHint("IP address, such as 192.168.1.50");
        port.setHint(office ? "Port (usually 631; 9100 for an older laser)" : "Port (usually 9100)");
        host.setInputType(InputType.TYPE_CLASS_PHONE); // digits and dots
        port.setInputType(InputType.TYPE_CLASS_NUMBER);
        form.addView(host);
        form.addView(port);
        final AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle(KINDS[Arrays.asList(KIND_IDS).indexOf(kind)])
            .setMessage("The printer's own test page usually shows its IP address.")
            .setView(form)
            .setPositiveButton("Save", null)
            .setNegativeButton("Cancel", null)
            .show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> { // stays open on a mistake
            try {
                String typed = port.getText().toString().trim();
                String address = NetLink.address(host.getText().toString(), office && typed.isEmpty() ? "631" : typed);
                choose(office ? "ipp" : "net", address, "Wi-Fi " + address, kind);
                dialog.dismiss();
            } catch (IllegalArgumentException e) {
                host.setError(e.getMessage());
                host.requestFocus();
            }
        });
    }

    /** Android remembers the answer until the cable is unplugged. */
    private void allowUsb(UsbDevice d) {
        UsbManager usb = (UsbManager) getSystemService(USB_SERVICE);
        if (usb.hasPermission(d)) return;
        Intent answer = new Intent("com.mfc.print.USB").setPackage(getPackageName());
        usb.requestPermission(d, PendingIntent.getBroadcast(this, 0, answer, PendingIntent.FLAG_IMMUTABLE));
        status.setText("Allow the USB printer when Android asks, then tap Print.");
    }

    /** Whether the chosen printer can be tried; if not, the user is told or asked what is missing. */
    private boolean ready() {
        String address = prefs.getString("address", null);
        if (address == null) {
            choosePrinter();
            return false;
        }
        if (Printer.type(prefs).equals("usb")) {
            for (UsbDevice d : UsbLink.printers(this)) {
                if (!UsbLink.address(d).equals(address) || ((UsbManager) getSystemService(USB_SERVICE)).hasPermission(d)) continue;
                allowUsb(d);
                return false;
            }
        }
        if (!Printer.bluetooth(prefs)) return true;
        if (!askPermissions(PRINTING)) return false;
        BluetoothManager manager = (BluetoothManager) getSystemService(BLUETOOTH_SERVICE);
        if (manager != null && manager.getAdapter() != null && manager.getAdapter().isEnabled()) return true;
        status.setText("Turn Bluetooth on, then try again.");
        return false;
    }

    private void print(final List<File> slips) {
        if (printing || !ready()) return;
        final int width = width(), copies = copies(), count = slips.size();
        printing = true;
        for (Button b : new Button[] {printButton, allButton}) {
            b.setEnabled(false);
            b.setAlpha(0.5f);
        }
        status.setText("Printing\u2026");
        new Thread(() -> {
            String result = "";
            boolean confirmed = true, sent = false;
            int at = 0;
            try {
                for (; at < count; at++) {
                    final File slip = slips.get(at);
                    final String progress = "Printing " + (at + 1) + " of " + count + "\u2026";
                    if (count > 1) ui.post(() -> status.setText(progress));
                    confirmed &= Printer.print(this, slip, width, copies);
                    ui.post(() -> batch.remove(slip)); // so trying again does not repeat it
                }
                result = confirmed ? "Printed." : "Sent. This printer cannot confirm printing.";
                sent = true;
            } catch (Job.Problem e) {
                result = e.getMessage();
            } catch (OutOfMemoryError e) {
                result = "Could not print: the slip is too large for this phone.";
            } catch (Exception e) {
                result = "Could not print: " + e.getMessage() + "\n\nCheck the printer is on, has paper, and no other app is using it. Then tap Print again.";
            }
            final String text = sent || count == 1 ? result : "File " + (at + 1) + " of " + count + ": " + result;
            final boolean ok = sent;
            ui.post(() -> {
                printing = false;
                for (Button b : new Button[] {printButton, allButton}) {
                    b.setEnabled(true);
                    b.setAlpha(1f);
                }
                final List<File> next = new ArrayList<>(waiting);
                final boolean back = goBack;
                waiting.clear(); // after a failure too, or a later print would come out twice
                goBack = false;
                status.setText(ok || next.isEmpty() ? text : text + "\n\nThe next slip was not printed. It is in Recent.");
                showAll();
                if (ok && !next.isEmpty()) {
                    goBack = back;
                    print(next);
                } else if (ok && back) {
                    moveTaskToBack(true);
                }
            });
        }).start();
    }
}
