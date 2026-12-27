package com.mfc.print;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.content.SharedPreferences;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;

/** Prints a saved slip (or the test slip) on the chosen printer. Call from a background thread. */
@SuppressLint("MissingPermission")
final class Printer {
    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("printer", Context.MODE_PRIVATE); }

    /**
     * One print at a time: the printer takes a single connection.
     * @return true if the printer confirmed it, false if it cannot say.
     */
    static synchronized boolean print(Context c, File slip, int width, int copies) throws Exception {
        SharedPreferences prefs = prefs(c);
        String address = prefs.getString("address", null);
        if (address == null) throw new Exception("no printer chosen. Open MFC Print and choose one.");
        final int dark = prefs.getInt("dark", 1);
        final ByteArrayOutputStream pages = new ByteArrayOutputStream();
        final Doc.Page add = (bmp, photo) -> {
            Slip.raster(pages, bmp, dark, photo);
            pages.write(0x1B); pages.write('d'); pages.write(4); // feed, to tear off
        };
        if (slip == null) add.draw(Slip.test(width), false);
        else Doc.render(slip, width, Doc.MAX_PAGES, add);
        if (pages.size() == 0) throw new Job.Problem("There is nothing to print on this slip.");
        ByteArrayOutputStream job = new ByteArrayOutputStream();
        job.write(0x1B); job.write('@');
        for (int i = 0; i < copies; i++) pages.writeTo(job);
        byte[] data = job.toByteArray();

        try (Link link = open(c, type(prefs), address)) {
            return Job.run(link, data);
        }
    }

    /** "bt", "le", "net" or "usb". Printers chosen before version 0.6 saved only whether they were LE. */
    static String type(SharedPreferences prefs) { return prefs.getString("type", prefs.getBoolean("le", false) ? "le" : "bt"); }

    static boolean bluetooth(SharedPreferences prefs) { return type(prefs).equals("bt") || type(prefs).equals("le"); }

    private static Link open(Context c, String type, String address) throws IOException {
        if (type.equals("net")) return NetLink.open(address);
        if (type.equals("usb")) return UsbLink.open(c, address);
        BluetoothAdapter adapter = ((BluetoothManager) c.getSystemService(Context.BLUETOOTH_SERVICE)).getAdapter();
        if (adapter == null || !adapter.isEnabled()) throw new IOException("Bluetooth is off.");
        try { adapter.cancelDiscovery(); } catch (SecurityException ignored) { }
        BluetoothDevice device = adapter.getRemoteDevice(address);
        if (type.equals("le")) return LowEnergyLink.open(c, device);
        try {
            return BluetoothLink.open(device);
        } catch (IOException classic) {
            // A dual-mode printer may answer only on LE. Nothing was sent yet, so this cannot print twice.
            if (device.getType() != BluetoothDevice.DEVICE_TYPE_DUAL) throw classic;
            return LowEnergyLink.open(c, device);
        }
    }
}
