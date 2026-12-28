package com.mfc.print;

import java.io.ByteArrayOutputStream;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Talks IPP, the protocol behind AirPrint and Mopria, to an office printer. The HTTP it rides on is
 * written here, so that a USB cable (IPP over USB) works just as Wi-Fi does.
 */
final class Ipp {
    private static final String[] PATHS = {"/ipp/print", "/ipp/printer", "/"}; // where makers put it
    private static final int PRINT_JOB = 0x0002, GET_ATTRIBUTES = 0x000B;
    private static final int ANSWER_MS = 60_000, LARGEST = 4_000_000;
    private static final String FORMATS = "document-format-supported", URF = "urf-supported",
        PWG_DPI = "pwg-raster-document-resolution-supported", PWG_TYPES = "pwg-raster-document-type-supported";

    /** Opens a new connection to the printer. */
    interface Door { Link open() throws IOException; }

    /** Finds where the printer answers and what it takes. */
    static Can ask(Door door, String host) throws IOException {
        for (String path : PATHS) {
            byte[] reply = post(door, host, path, request(GET_ATTRIBUTES, host, path, null, null), new byte[0], null, 0);
            if (reply == null) continue;
            int status = status(reply);
            if (status == 0x0406) continue; // nothing prints at this path
            Can can = status < 0x100 ? choose(attributes(reply)) : new Can("pwg"); // it will not say, so try the usual
            can.path = path;
            return can;
        }
        throw new Job.Problem("There is no printing service at this address.");
    }

    private static Can choose(Map<String, List<byte[]>> says) throws IOException {
        List<String> formats = words(says, FORMATS);
        if (formats.contains("image/pwg-raster") || formats.isEmpty()) {
            Can can = new Can("pwg");
            can.colour = words(says, PWG_TYPES).contains("srgb_8");
            StringBuilder dpi = new StringBuilder("-");
            if (says.containsKey(PWG_DPI)) for (byte[] v : says.get(PWG_DPI))
                if (v.length == 9 && v[8] == 3) dpi.append(java.nio.ByteBuffer.wrap(v).getInt()).append('-'); // 3: dots an inch
            can.pick(dpi.toString());
            return can;
        }
        if (formats.contains("image/urf")) return Can.urf(String.join(",", words(says, URF)));
        throw new Job.Problem("This printer does not take the page formats MFC Print sends (PWG or Apple Raster).");
    }

    /** @param count how many pages are in the file. Returning means the printer took the job, not that paper came out. */
    static void print(Door door, String host, Can can, String name, File pages, int count, int copies) throws IOException {
        byte[] reply = post(door, host, can.path, request(PRINT_JOB, host, can.path, name, can.mime()), can.start(count * copies), pages, copies);
        int status = reply == null ? 0x0406 : status(reply);
        if (status < 0x100) return;
        if (status == 0x040A) throw new Job.Problem("The printer refused the page format.");
        if (status == 0x0507) throw new Job.Problem("The printer is busy. Try again in a moment.");
        throw new Job.Problem("The printer refused the job (IPP " + Integer.toHexString(status) + ").");
    }

    private static int status(byte[] reply) throws IOException {
        if (reply.length < 8) throw new IOException("the printer's answer was cut short");
        return (reply[2] & 0xFF) << 8 | reply[3] & 0xFF;
    }

    private static byte[] request(int what, String host, String path, String name, String mime) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeShort(0x0200); // version 2.0
        out.writeShort(what);
        out.writeInt(1);
        out.write(0x01); // about the operation
        put(out, 0x47, "attributes-charset", "utf-8");
        put(out, 0x48, "attributes-natural-language", "en");
        put(out, 0x45, "printer-uri", "ipp://" + host + path);
        put(out, 0x42, "requesting-user-name", "MFC Print");
        if (what == PRINT_JOB) {
            put(out, 0x42, "job-name", name);
            put(out, 0x49, "document-format", mime);
        } else {
            put(out, 0x44, "requested-attributes", FORMATS);
            for (String more : new String[] {URF, PWG_DPI, PWG_TYPES}) put(out, 0x44, "", more);
        }
        out.write(0x03);
        return bytes.toByteArray();
    }

    private static void put(DataOutputStream out, int tag, String name, String value) throws IOException {
        out.write(tag);
        out.writeUTF(name); // a two-byte length and the bytes, as IPP wants
        out.writeUTF(value);
    }

    private static Map<String, List<byte[]>> attributes(byte[] reply) throws IOException {
        Map<String, List<byte[]>> all = new HashMap<>();
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(reply, 8, reply.length - 8));
        String name = "";
        try {
            for (int tag; (tag = in.readUnsignedByte()) != 0x03; ) {
                if (tag < 0x10) continue; // a new group
                byte[] own = new byte[in.readUnsignedShort()];
                in.readFully(own);
                byte[] value = new byte[in.readUnsignedShort()];
                in.readFully(value);
                if (own.length > 0) name = new String(own, "US-ASCII"); // none: one more value of the same
                if (!all.containsKey(name)) all.put(name, new ArrayList<>());
                all.get(name).add(value);
            }
        } catch (EOFException e) {
            throw new IOException("the printer's answer was cut short");
        }
        return all;
    }

    private static List<String> words(Map<String, List<byte[]>> says, String name) throws IOException {
        List<String> words = new ArrayList<>();
        if (says.containsKey(name)) for (byte[] v : says.get(name)) words.add(new String(v, "US-ASCII"));
        return words;
    }

    // ---- HTTP ----

    /** @return the answer's body, or null if there is nothing at this path. */
    private static byte[] post(Door door, String host, String path, byte[] head, byte[] start, File pages, int copies) throws IOException {
        long length = head.length + start.length + (pages == null ? 0 : copies * pages.length());
        try (Link link = door.open()) {
            ByteArrayOutputStream first = new ByteArrayOutputStream();
            first.write(("POST " + path + " HTTP/1.1\r\nHost: " + host + "\r\nUser-Agent: MFC Print\r\nContent-Type: application/ipp\r\nContent-Length: "
                + length + "\r\n\r\n").getBytes("US-ASCII"));
            first.write(head);
            first.write(start);
            link.write(first.toByteArray());
            send(link, pages, copies);

            int status;
            boolean chunked;
            int size;
            do { // "100 Continue" may come before the real answer
                String[] top = line(link).split(" ");
                if (top.length < 2 || !top[1].matches("\\d{3}")) throw new IOException("the printer's answer was not understood");
                status = Integer.parseInt(top[1]);
                chunked = false;
                size = -1;
                for (String field; !(field = line(link).toLowerCase(Locale.ROOT)).isEmpty(); ) {
                    if (field.startsWith("transfer-encoding:")) chunked = field.contains("chunked");
                    if (field.startsWith("content-length:")) size = number(field.substring(15).trim(), 10);
                }
            } while (status / 100 == 1);
            if (status != 404 && status != 200) throw new Job.Problem("The printer refused the job (HTTP " + status + ").");

            ByteArrayOutputStream body = new ByteArrayOutputStream();
            if (chunked) {
                for (int n; (n = number(line(link).split(";")[0].trim(), 16)) > 0; line(link)) take(link, body, n);
                while (!line(link).isEmpty()) { } // left unread, it would spoil the next answer on a cable
            } else if (size >= 0) {
                take(link, body, size);
            } else {
                for (int b; body.size() < LARGEST && (b = link.read(5_000)) >= 0; ) body.write(b);
            }
            return status == 404 ? null : body.toByteArray();
        }
    }

    /** The file, once for each copy. */
    static void send(Link link, File pages, int copies) throws IOException {
        byte[] piece = new byte[8192];
        for (int copy = 0; copy < copies; copy++)
            try (InputStream in = new FileInputStream(pages)) {
                for (int n; (n = in.read(piece)) >= 0; ) link.write(n == piece.length ? piece : java.util.Arrays.copyOf(piece, n));
            }
    }

    private static int number(String text, int base) throws IOException {
        try {
            int n = Integer.parseInt(text, base);
            if (n >= 0) return n;
        } catch (NumberFormatException ignored) { }
        throw new IOException("the printer's answer was not understood");
    }

    private static void take(Link link, ByteArrayOutputStream into, int count) throws IOException {
        if (count > LARGEST - into.size()) throw new IOException("the printer's answer was too long");
        for (int i = 0; i < count; i++) into.write(read(link));
    }

    private static String line(Link link) throws IOException {
        StringBuilder line = new StringBuilder();
        for (int b; (b = read(link)) != '\n'; ) {
            if (line.length() > 8192) throw new IOException("the printer's answer was too long");
            if (b != '\r') line.append((char) b);
        }
        return line.toString();
    }

    private static int read(Link link) throws IOException {
        int b = link.read(ANSWER_MS);
        if (b < 0) throw new IOException("the printer did not answer");
        return b;
    }
}
