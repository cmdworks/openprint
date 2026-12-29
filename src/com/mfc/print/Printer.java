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
        if (address == null) throw new Exception("no printer chosen. Start OpenPrint and choose one.");
        String kind = kind(prefs);
        if (kind.equals(OFFICE)) {
            office(c, slip, type(prefs), address, copies, prefs.getBoolean("colour", true));
            return false; // taken, but whether paper came out is not known
        }
        final int dark = prefs.getInt("dark", 1);
        final ByteArrayOutputStream pages = new ByteArrayOutputStream();
        if (!kind.equals(RECEIPT)) {
            byte[] hits = pins(slip, dark, copies, kind.equals(NINE_PINS));
            try (Link link = open(c, type(prefs), address)) {
                link.write(hits); // no questions first: ESC/P has none, and would print them
            }
            return false;
        }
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

    /** The slip as an ESC/P job: a receipt keeps its width on the paper, anything else fills the 8 inches. */
    private static byte[] pins(File slip, int dark, int copies, boolean nine) throws Exception {
        final boolean receipt = Doc.isDots(slip);
        final ByteArrayOutputStream pages = new ByteArrayOutputStream(), job = new ByteArrayOutputStream();
        Doc.render(slip, receipt ? 576 : 8 * Pins.WIDE, Doc.MAX_PAGES, (drawn, photo) -> {
            Bitmap bmp = nine ? Bitmap.createScaledBitmap(drawn, drawn.getWidth() * Pins.NINE_WIDE / Pins.WIDE,
                Math.max(1, drawn.getHeight() * Pins.NINE_TALL / Pins.WIDE), true) : drawn;
            Pins.page(pages, Slip.dots(bmp, dark, photo), bmp.getWidth(), bmp.getHeight(), nine);
            if (receipt) Pins.feed(pages, 180); // about an inch, to tear off
            else pages.write('\f');
        });
        if (pages.size() == 0) throw new Job.Problem("There is nothing to print on this slip.");
        job.write(new byte[] {0x1B, '@', 0x1B, 'U', 1}); // one direction only, so the lines meet
        for (int i = 0; i < copies; i++) pages.writeTo(job);
        return job.toByteArray();
    }

    private static final int PATIENT = 120_000; // a photo page can hold an inkjet up for long

    /** An office inkjet or laser: whole A4 sheets, over IPP where the printer has it. */
    private static void office(Context c, File slip, String type, String address, int copies, boolean colour) throws Exception {
        final boolean usb = type.equals("usb");
        final boolean ipp = usb ? UsbLink.speaksIpp(c, address) : !address.endsWith(":9100");
        Ipp.Door door = () -> usb ? UsbLink.open(c, address, ipp, PATIENT) : NetLink.open(address, PATIENT);
        String host = usb ? "localhost" : address;
        Can can;
        if (ipp) {
            can = Ipp.ask(door, host);
        } else if (usb) {
            try (UsbLink link = UsbLink.open(c, address)) {
                can = Can.cable(link.id());
            }
        } else {
            can = new Can("pcl"); // port 9100 cannot be asked
        }
        can.colour &= colour && !Doc.isDots(slip);
        File pages = File.createTempFile("pages", ".ras", c.getCacheDir());
        try {
            int count = sheets(slip, pages, can);
            if (ipp) {
                Ipp.print(door, host, can, "OpenPrint", pages, count, copies);
            } else {
                try (Link link = door.open()) {
                    link.write(can.start(count * copies));
                    Ipp.send(link, pages, copies);
                    if (can.format.equals("pcl")) link.write(Pcl.END.getBytes("US-ASCII"));
                }
            }
        } finally {
            pages.delete();
        }
    }

    /**
     * Writes the slip as A4 sheets: a receipt stays 80 mm wide and runs on, anything else fits one sheet a page.
     * @return how many sheets.
     */
    private static int sheets(File slip, File into, Can can) throws Exception {
        final boolean receipt = Doc.isDots(slip);
        final int dpi = can.base(), zoom = can.dpi / dpi, each = can.colour ? 3 : 1;
        final int a4Wide = 2480 * dpi / 300, a4Tall = 3508 * dpi / 300, edge = dpi * 3 / 10, body = a4Tall - 2 * edge;
        final int[] count = {0};
        try (OutputStream out = new BufferedOutputStream(new FileOutputStream(into))) {
            Doc.render(slip, (receipt ? 945 : 2300) * dpi / 300, Doc.MAX_PAGES, (drawn, photo) -> {
                Bitmap bmp = receipt || drawn.getHeight() <= body ? drawn
                    : Bitmap.createScaledBitmap(drawn, Math.max(1, drawn.getWidth() * body / drawn.getHeight()), body, true);
                int wide = bmp.getWidth(), left = (a4Wide - wide) / 2;
                int[] px = new int[wide];
                byte[] dots = can.format.equals("pcl") ? Slip.dots(bmp, 1, photo) : null;
                for (int from = 0; from < bmp.getHeight(); from += body) {
                    final int top = from, tall = Math.min(body, bmp.getHeight() - from);
                    count[0]++;
                    try {
                        if (dots != null) Pcl.page(out, dots, (wide + 7) / 8, top, tall, left, edge);
                        else Raster.page(out, can, a4Wide * zoom, a4Tall * zoom, (y, line) -> {
                            java.util.Arrays.fill(line, (byte) 255);
                            int row = y / zoom - edge;
                            if (row < 0 || row >= tall) return;
                            bmp.getPixels(px, 0, wide, 0, top + row, wide, 1);
                            int at = left * zoom * each;
                            for (int x = 0; x < wide * zoom; x++) {
                                int colour = px[x / zoom];
                                if (each == 1) {
                                    line[at++] = (byte) Dots.grey(colour);
                                } else {
                                    line[at++] = (byte) (colour >> 16);
                                    line[at++] = (byte) (colour >> 8);
                                    line[at++] = (byte) colour;
                                }
                            }
                        });
                    } catch (IOException e) {
                        throw new UncheckedIOException(e); // the phone is full
                    }
                }
            });
        }
        if (count[0] == 0) throw new Job.Problem("There is nothing to print on this slip.");
        return count[0];
    }

    static final String RECEIPT = "receipt", OFFICE = "office", PINS = "dots24", NINE_PINS = "dots9";

    /** What sort of printer it is. Office printers chosen in version 1.0 saved only their type. */
    static String kind(SharedPreferences prefs) { return prefs.getString("kind", type(prefs).equals("ipp") ? OFFICE : RECEIPT); }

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
