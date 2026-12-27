package com.mfc.print;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.content.SharedPreferences;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.UncheckedIOException;
import java.io.OutputStream;
import java.io.FileOutputStream;
import java.io.BufferedOutputStream;
import android.graphics.Bitmap;
import java.io.IOException;

/** Prints a saved slip on the chosen printer. Call from a background thread. */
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
        if (type(prefs).equals("ipp")) { // an office inkjet or laser: whole A4 pages, not a roll
            File pages = File.createTempFile("pages", ".ras", c.getCacheDir());
            try {
                a4(slip, pages);
                Ipp.print(address, "MFC Print", pages, copies);
            } finally {
                pages.delete();
            }
            return false; // taken, but whether paper came out is not known
        }
        final int dark = prefs.getInt("dark", 1);
        final ByteArrayOutputStream pages = new ByteArrayOutputStream();
        final Doc.Page add = (bmp, photo) -> {
            Slip.raster(pages, bmp, dark, photo);
            pages.write(0x1B); pages.write('d'); pages.write(4); // feed, to tear off
        };
        Doc.render(slip, width, Doc.MAX_PAGES, add);
        if (pages.size() == 0) throw new Job.Problem("There is nothing to print on this slip.");
        byte[] data = Job.build(pages.toByteArray(), copies, prefs.getBoolean("cut", false), prefs.getBoolean("drawer", false));

        try (Link link = open(c, type(prefs), address)) {
            return Job.run(link, data);
        }
    }

    private static final int DPI = 300, A4_WIDE = 2480, A4_TALL = 3508, EDGE = 90;

    /** Writes the slip as PWG Raster pages: a receipt stays 80 mm wide and runs on, anything else fits one sheet a page. */
    private static void a4(File slip, File into) throws Exception {
        final boolean receipt = Doc.isDots(slip);
        final int body = A4_TALL - 2 * EDGE;
        try (OutputStream out = new BufferedOutputStream(new FileOutputStream(into))) {
            Doc.render(slip, receipt ? 945 : 2300, Doc.MAX_PAGES, (drawn, photo) -> {
                Bitmap bmp = receipt || drawn.getHeight() <= body ? drawn
                    : Bitmap.createScaledBitmap(drawn, Math.max(1, drawn.getWidth() * body / drawn.getHeight()), body, true);
                int wide = bmp.getWidth(), left = (A4_WIDE - wide) / 2;
                int[] px = new int[wide];
                for (int from = 0; from < bmp.getHeight(); from += body) {
                    final int top = from, tall = Math.min(body, bmp.getHeight() - from);
                    try {
                        Raster.page(out, A4_WIDE, A4_TALL, DPI, (y, line) -> {
                            java.util.Arrays.fill(line, (byte) 255);
                            if (y < EDGE || y >= EDGE + tall) return;
                            bmp.getPixels(px, 0, wide, 0, top + y - EDGE, wide, 1);
                            for (int x = 0; x < wide; x++) line[left + x] = (byte) Dots.grey(px[x]);
                        });
                    } catch (IOException e) {
                        throw new UncheckedIOException(e); // the phone is full
                    }
                }
            });
        }
        if (into.length() == 0) throw new Job.Problem("There is nothing to print on this slip.");
    }

    /** "ipp", "bt", "le", "net" or "usb". Printers chosen before version 0.6 saved only whether they were LE. */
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
