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
    private UsbEndpoint in, out;

    private UsbLink(UsbDeviceConnection connection, UsbInterface face) {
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
        for (UsbDevice d : usb.getDeviceList().values()) if (face(d) != null) found.add(d);
        return found;
    }

    /** The same after unplugging, unlike the name Android gives. */
    static String address(UsbDevice d) { return d.getVendorId() + ":" + d.getProductId(); }

    private static UsbInterface face(UsbDevice d) {
        for (int i = 0; i < d.getInterfaceCount(); i++)
            if (d.getInterface(i).getInterfaceClass() == UsbConstants.USB_CLASS_PRINTER) return d.getInterface(i);
        return null;
    }

    static Link open(Context c, String address) throws IOException {
        UsbManager usb = (UsbManager) c.getSystemService(Context.USB_SERVICE);
        for (UsbDevice d : printers(c)) {
            if (!address(d).equals(address)) continue;
            if (!usb.hasPermission(d)) throw new Job.Problem("Open MFC Print and allow the USB printer.");
            UsbDeviceConnection connection = usb.openDevice(d);
            if (connection == null) throw new IOException("the USB printer did not open");
            UsbLink link = new UsbLink(connection, face(d));
            if (link.out == null || !connection.claimInterface(link.face, true)) {
                connection.close();
                throw new IOException("the USB printer is in use");
            }
            return link;
        }
        throw new IOException("the USB printer is not plugged in");
    }

    @Override public void write(byte[] data) throws IOException {
        for (int at = 0; at < data.length; ) {
            int n = connection.bulkTransfer(out, data, at, Math.min(4096, data.length - at), 15_000);
            if (n <= 0) throw new IOException("the printer stopped accepting data");
            at += n;
        }
    }

    @Override public int read(int timeoutMs) {
        if (unread.isEmpty() && in != null) {
            byte[] buf = new byte[in.getMaxPacketSize()];
            int n = connection.bulkTransfer(in, buf, buf.length, Math.max(1, timeoutMs)); // 0 would wait for ever
            for (int i = 0; i < n; i++) unread.add(buf[i] & 0xFF);
        }
        return unread.isEmpty() ? -1 : unread.poll();
    }

    @Override public void close() {
        connection.releaseInterface(face);
        connection.close();
    }
}
