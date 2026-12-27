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
import java.util.ArrayList;
import java.util.List;

@SuppressLint("MissingPermission")
public class MainActivity extends Activity {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private Button printerButton, paperButton, printButton;
    private TextView status;
    private ImageView preview;
    private boolean printing;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("printer", MODE_PRIVATE);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        page.setPadding(pad, pad, pad, pad);
        printerButton = button(page, v -> choosePrinter());
        paperButton = button(page, v -> {
            prefs.edit().putInt("width", width() == 384 ? 576 : 384).apply();
            refresh();
        });
        printButton = button(page, v -> print());
        printButton.setText("PRINT TEST SLIP");
        status = new TextView(this);
        status.setTextSize(16);
        status.setPadding(0, pad / 2, 0, pad / 2);
        page.addView(status);
        preview = new ImageView(this);
        preview.setAdjustViewBounds(true);
        preview.setBackgroundColor(Color.LTGRAY);
        preview.setPadding(2, 2, 2, 2);
        page.addView(preview, new LinearLayout.LayoutParams(-1, -2));
        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        scroll.addView(page);
        setContentView(scroll);
        refresh();
        askPermissions();
    }

    private Button button(LinearLayout page, View.OnClickListener on) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setOnClickListener(on);
        page.addView(b, new LinearLayout.LayoutParams(-1, -2));
        return b;
    }

    private int width() { return prefs.getInt("width", 576); }

    private void refresh() {
        printerButton.setText("Printer: " + prefs.getString("name", "tap to choose"));
        paperButton.setText("Paper: " + (width() == 384 ? "58 mm" : "80 mm") + " (tap to change)");
        preview.setImageBitmap(Slip.test(width()));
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
        final byte[] data = Slip.escPos(Slip.test(width()));
        printing = true;
        printButton.setEnabled(false);
        status.setText("Printing…");
        new Thread(() -> {
            String result;
            try {
                a.cancelDiscovery();
            } catch (SecurityException ignored) { }
            try {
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
                result = "Sent to the printer (" + (le ? "Bluetooth LE" : "Bluetooth") + "). Did it come out right?";
            } catch (Exception e) {
                result = "Could not print: " + e.getMessage() + "\n\nCheck the printer is on, has paper, and no other app is using it.";
            }
            final String text = result;
            ui.post(() -> {
                printing = false;
                printButton.setEnabled(true);
                status.setText(text);
            });
        }).start();
    }
}
