package com.mfc.print;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;

/** The one file a shop keeps somewhere safe: "MFCB", a version, counted records and a CRC32. */
final class Backup {
    private static final int MAGIC = 0x4D464342, MOST = 1_000_000;
    private static final int LARGEST = 100_000_000; // shortcut: read whole into memory; stream it if a shop outgrows this

    static final class Row {
        final int number;
        final long time, total;
        final String paid, body;
        final boolean cancelled;

        Row(int number, long time, long total, String paid, boolean cancelled, String body) {
            this.number = number;
            this.time = time;
            this.total = total;
            this.paid = paid;
            this.cancelled = cancelled;
            this.body = body;
        }
    }

    static final class Data {
        final Map<String, String> shop = new LinkedHashMap<>();
        final List<Item> items = new ArrayList<>();
        final List<Row> bills = new ArrayList<>();
        byte[] logo = new byte[0]; // a PNG, or empty
    }

    /** The preferences a backup may set; anything else in a file is ignored. */
    static boolean shopKey(String key) {
        return key.matches("name|address|phone|upi|closing|style|(simple|table|small)\\.(heading|closing|logo|contact|customer|qr)");
    }

    static void write(OutputStream to, Data data) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeInt(MAGIC);
        out.writeInt(2);
        out.writeInt(data.shop.size());
        for (Map.Entry<String, String> e : data.shop.entrySet()) {
            put(out, e.getKey());
            put(out, e.getValue());
        }
        out.writeInt(data.items.size());
        for (Item i : data.items) {
            out.writeLong(i.id);
            put(out, i.name);
            put(out, i.unit);
            out.writeLong(i.price);
            put(out, i.code);
            put(out, i.stock == null ? "" : i.stock.toString());
        }
        out.writeInt(data.bills.size());
        for (Row r : data.bills) {
            out.writeInt(r.number);
            out.writeLong(r.time);
            out.writeLong(r.total);
            put(out, r.paid);
            out.writeBoolean(r.cancelled);
            put(out, r.body);
        }
        out.writeInt(data.logo.length);
        out.write(data.logo);
        CRC32 crc = new CRC32();
        crc.update(bytes.toByteArray());
        out.writeInt((int) crc.getValue());
        if (bytes.size() > LARGEST) throw new IOException("There is too much for one backup file.");
        bytes.writeTo(to);
    }

    /** Checks the whole file before believing any of it. */
    static Data read(InputStream from) throws IOException {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        byte[] piece = new byte[8192];
        for (int n; (n = from.read(piece)) >= 0; ) {
            all.write(piece, 0, n);
            if (all.size() > LARGEST) throw new IOException("This file is too large to be a backup.");
        }
        byte[] file = all.toByteArray();
        if (file.length < 12) throw new IOException("This is not an OpenPrint backup.");
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(file));
        if (in.readInt() != MAGIC) throw new IOException("This is not an OpenPrint backup.");
        CRC32 crc = new CRC32();
        crc.update(file, 0, file.length - 4);
        if ((int) crc.getValue() != new DataInputStream(new ByteArrayInputStream(file, file.length - 4, 4)).readInt())
            throw new IOException("The backup file is damaged.");
        int version = in.readInt(); // 2 added barcodes and stock
        if (version != 1 && version != 2) throw new IOException("This backup is from a newer version of OpenPrint.");
        Data data = new Data();
        for (int i = count(in); i > 0; i--) data.shop.put(get(in), get(in));
        try {
            for (int i = count(in); i > 0; i--) {
                long id = in.readLong();
                String name = get(in), unit = get(in);
                long price = in.readLong();
                String code = version < 2 ? "" : get(in), stock = version < 2 ? "" : get(in);
                data.items.add(new Item(id, name, unit, price, code, stock.isEmpty() ? null : Long.valueOf(stock)));
            }
        } catch (IllegalArgumentException e) {
            throw new IOException("The backup file is damaged.");
        }
        for (int i = count(in); i > 0; i--)
            data.bills.add(new Row(in.readInt(), in.readLong(), in.readLong(), get(in), in.readBoolean(), get(in)));
        data.logo = new byte[count(in)];
        in.readFully(data.logo);
        return data;
    }

    private static int count(DataInputStream in) throws IOException {
        int n = in.readInt();
        if (n < 0 || n > MOST) throw new IOException("The backup file is damaged.");
        return n;
    }

    private static void put(DataOutputStream out, String text) throws IOException {
        byte[] bytes = text.getBytes("UTF-8");
        out.writeInt(bytes.length);
        out.write(bytes);
    }

    private static String get(DataInputStream in) throws IOException {
        byte[] bytes = new byte[count(in)];
        in.readFully(bytes);
        return new String(bytes, "UTF-8");
    }
}
