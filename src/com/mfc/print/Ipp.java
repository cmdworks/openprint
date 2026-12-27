package com.mfc.print;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Sends a PWG Raster job to an office printer by IPP, the protocol behind AirPrint and Mopria. */
final class Ipp {
    private static final String[] PATHS = {"/ipp/print", "/ipp/printer", "/"}; // where makers put it

    /** @param address "ip:port". Returning means the printer took the job, not that paper came out. */
    static void print(String address, String name, File pages, int copies) throws IOException {
        for (String path : PATHS) {
            HttpURLConnection to = (HttpURLConnection) new URL("http://" + address + path).openConnection();
            try {
                byte[] head = request("ipp://" + address + path, name);
                to.setConnectTimeout(5000);
                to.setReadTimeout(60_000);
                to.setDoOutput(true);
                to.setRequestProperty("Content-Type", "application/ipp");
                to.setFixedLengthStreamingMode(head.length + Raster.START.length + copies * pages.length());
                try (OutputStream out = to.getOutputStream()) {
                    out.write(head);
                    out.write(Raster.START);
                    byte[] piece = new byte[8192];
                    for (int copy = 0; copy < copies; copy++)
                        try (InputStream in = new FileInputStream(pages)) {
                            for (int n; (n = in.read(piece)) >= 0; ) out.write(piece, 0, n);
                        }
                }
                int http = to.getResponseCode();
                if (http == 404) continue;
                if (http != 200) throw new Job.Problem("The printer refused the job (HTTP " + http + ").");
                try (InputStream in = to.getInputStream()) {
                    if (found(in)) return;
                }
            } finally {
                to.disconnect();
            }
        }
        throw new Job.Problem("There is no printing service at this address.");
    }

    /** @return false if nothing prints at this path; throws if the printer refused. */
    private static boolean found(InputStream in) throws IOException {
        int[] reply = {in.read(), in.read(), in.read(), in.read()};
        if (reply[3] < 0) throw new IOException("the printer's answer was cut short");
        int status = reply[2] << 8 | reply[3];
        if (status < 0x100) return true;
        if (status == 0x0406) return false;
        if (status == 0x040A) throw new Job.Problem("This printer does not take the page format MFC Print sends (PWG Raster).");
        if (status == 0x0507) throw new Job.Problem("The printer is busy. Try again in a moment.");
        throw new Job.Problem("The printer refused the job (IPP " + Integer.toHexString(status) + ").");
    }

    private static byte[] request(String uri, String name) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeShort(0x0200); // version 2.0
        out.writeShort(0x0002); // Print-Job
        out.writeInt(1);
        out.write(0x01); // about the operation
        put(out, 0x47, "attributes-charset", "utf-8");
        put(out, 0x48, "attributes-natural-language", "en");
        put(out, 0x45, "printer-uri", uri);
        put(out, 0x42, "requesting-user-name", "MFC Print");
        put(out, 0x42, "job-name", name);
        put(out, 0x49, "document-format", "image/pwg-raster");
        out.write(0x03);
        return bytes.toByteArray();
    }

    private static void put(DataOutputStream out, int tag, String name, String value) throws IOException {
        out.write(tag);
        out.writeUTF(name); // a two-byte length and the bytes, as IPP wants
        out.writeUTF(value);
    }
}
