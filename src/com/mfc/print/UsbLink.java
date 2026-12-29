package com.mfc.print;

import android.content.Context;
import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbEndpoint;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** A printer on a USB cable. */
final class UsbLink implements Link {
    private final UsbDeviceConnection connection;
    private final UsbInterface face;
    private final ArrayDeque<Integer> unread = new ArrayDeque<>();
    private final int limitMs;
    private UsbEndpoint in, out;

    private UsbLink(UsbDeviceConnection connection, UsbInterface face, int limitMs) {
        this.limitMs = limitMs;
        this.connection = connection;
        this.face = face;
        for (int i = 0; i < face.getEndpointCount(); i++) {
            UsbEndpoint e = face.getEndpoint(i);
            if (e.getType() != UsbConstants.USB_ENDPOINT_XFER_BULK) continue;
            if (e.getDirection() == UsbConstants.USB_DIR_OUT) out = e;
            else in = e;
        }
    }

    static List<UsbDevice> printers(Context c) {
        List<UsbDevice> found = new ArrayList<>();
        UsbManager usb = (UsbManager) c.getSystemService(Context.USB_SERVICE);
        if (usb == null) return found; // this phone cannot take USB devices
        for (UsbDevice d : usb.getDeviceList().values()) if (face(d, false) != null) found.add(d);
        return found;
    }

    /** The same after unplugging, unlike the name Android gives. */
    static String address(UsbDevice d) { return d.getVendorId() + ":" + d.getProductId(); }

    /** @param ipp the way in that speaks IPP over USB, or null; otherwise the one that takes plain bytes. */
    private static UsbInterface face(UsbDevice d, boolean ipp) {
        UsbInterface only = null;
        for (int i = 0; i < d.getInterfaceCount(); i++) {
            UsbInterface f = d.getInterface(i);
            if (f.getInterfaceClass() != UsbConstants.USB_CLASS_PRINTER) continue;
            if (f.getInterfaceProtocol() == 4 == ipp) return f;
            only = f;
        }
        return ipp ? null : only;
    }

    private static UsbDevice device(Context c, String address) throws IOException {
        for (UsbDevice d : printers(c)) if (address(d).equals(address)) return d;
        throw new IOException("the USB printer is not plugged in");
    }

    static boolean speaksIpp(Context c, String address) throws IOException { return face(device(c, address), true) != null; }

    static UsbLink open(Context c, String address) throws IOException { return open(c, address, false, 15_000); }

    /** @param limitMs how long the printer may stop taking data before it counts as stuck. */
    static UsbLink open(Context c, String address, boolean ipp, int limitMs) throws IOException {
        UsbManager usb = (UsbManager) c.getSystemService(Context.USB_SERVICE);
        UsbDevice d = device(c, address);
        if (!usb.hasPermission(d)) throw new Job.Problem("Start OpenPrint and allow the USB printer.");
        UsbDeviceConnection connection = usb.openDevice(d);
        if (connection == null) throw new IOException("the USB printer did not open");
        UsbLink link = new UsbLink(connection, face(d, ipp), limitMs);
        if (link.out == null || !connection.claimInterface(link.face, true)
            || (link.face.getAlternateSetting() != 0 && !connection.setInterface(link.face))) {
            connection.close();
            throw new IOException("the USB printer is in use");
        }
        return link;
    }

    /** What the printer says it is and takes, such as "MFG:HP;CMD:PCL,PJL;", or "". */
    String id() {
        byte[] buf = new byte[1024];
        int n = connection.controlTransfer(0xA1, 0, 0, face.getId() << 8 | face.getAlternateSetting(), buf, buf.length, 5_000);
        return n <= 2 ? "" : new String(buf, 2, n - 2, java.nio.charset.StandardCharsets.ISO_8859_1); // the length comes first
    }

    @Override public void write(byte[] data) throws IOException {
        for (int at = 0; at < data.length; ) {
            int n = connection.bulkTransfer(out, data, at, Math.min(4096, data.length - at), limitMs);
            if (n <= 0) throw new IOException("the printer stopped accepting data");
            at += n;
        }
    }

    @Override public int read(int timeoutMs) {
        long end = System.nanoTime() + timeoutMs * 1_000_000L;
        byte[] buf = unread.isEmpty() && in != null ? new byte[in.getMaxPacketSize()] : null;
        while (buf != null && unread.isEmpty()) {
            int left = (int) ((end - System.nanoTime()) / 1_000_000L);
            int n = connection.bulkTransfer(in, buf, buf.length, Math.max(1, left)); // 0 would wait for ever
            for (int i = 0; i < n; i++) unread.add(buf[i] & 0xFF);
            if (n < 0 || left <= 0) break; // an empty packet, n == 0, is not the end
        }
        return unread.isEmpty() ? -1 : unread.poll();
    }

    @Override public void close() {
        connection.releaseInterface(face);
        connection.close();
    }
}
