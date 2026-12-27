package com.mfc.print;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.content.SharedPreferences;
import java.io.ByteArrayOutputStream;
import java.io.File;

/** Prints a saved slip (or the test slip) on the chosen printer. Call from a background thread. */
@SuppressLint("MissingPermission")
final class Printer {
    private static final int[] THRESHOLD = {130, 165, 205}; // Light, Normal, Dark

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("printer", Context.MODE_PRIVATE); }

    /** One print at a time: the printer takes a single connection. */
    static synchronized void print(Context c, File slip, int width, int copies) throws Exception {
        SharedPreferences prefs = prefs(c);
        String address = prefs.getString("address", null);
        if (address == null) throw new Exception("no printer chosen. Open MFC Print and choose one.");
        BluetoothAdapter adapter = ((BluetoothManager) c.getSystemService(Context.BLUETOOTH_SERVICE)).getAdapter();
        if (adapter == null || !adapter.isEnabled()) throw new Exception("Bluetooth is off.");
        try { adapter.cancelDiscovery(); } catch (SecurityException ignored) { }

        final int threshold = THRESHOLD[prefs.getInt("dark", 1)];
        final ByteArrayOutputStream pages = new ByteArrayOutputStream();
        final Doc.Page add = bmp -> {
            Slip.raster(pages, bmp, threshold);
            pages.write(0x1B); pages.write('d'); pages.write(4); // feed, to tear off
        };
        if (slip == null) add.draw(Slip.test(width));
        else Doc.render(slip, width, Doc.MAX_PAGES, add);
        ByteArrayOutputStream job = new ByteArrayOutputStream();
        job.write(0x1B); job.write('@');
        for (int i = 0; i < copies; i++) pages.writeTo(job);
        byte[] data = job.toByteArray();

        BluetoothDevice device = adapter.getRemoteDevice(address);
        if (prefs.getBoolean("le", false)) {
            Link.lowEnergy(c, device, data);
            return;
        }
        try {
            Link.classic(device, data);
        } catch (Exception classic) {
            // A dual-mode printer may answer only on LE.
            if (device.getType() != BluetoothDevice.DEVICE_TYPE_DUAL) throw classic;
            Link.lowEnergy(c, device, data);
        }
    }
}
