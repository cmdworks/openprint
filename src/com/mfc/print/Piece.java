package com.mfc.print;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * One thing on a slip: what was typed, kept so it can be changed, or redrawn for another paper width.
 * A saved design is a folder holding its pieces in "design" and a copy of each picture.
 */
final class Piece {
    static final int NOTE = 0, LINK = 1, WIFI = 2, PHONE = 3, UPI = 4, PRODUCT = 5, OWN = 6, PICTURE = 7, LINE = 8;

    final int type;
    String first = "", second = "", caption = "";
    int size = 1, side = 0;
    File picture;

    Piece(int type) {
        this.type = type;
        if (type == PICTURE) size = 2;
    }

    /** Writes into an empty folder. "design" comes last, so a half-written folder is never listed. */
    static void save(File folder, String name, List<Piece> pieces) throws IOException {
        if (!folder.mkdirs()) throw new IOException("no room to save");
        File part = new File(folder, "part");
        try (DataOutputStream out = new DataOutputStream(new FileOutputStream(part))) {
            out.writeUTF(name);
            out.writeInt(pieces.size());
            for (int i = 0; i < pieces.size(); i++) {
                Piece p = pieces.get(i);
                out.writeByte(p.type);
                out.writeByte(p.size);
                out.writeByte(p.side);
                out.writeUTF(p.first);
                out.writeUTF(p.second);
                out.writeUTF(p.caption);
                if (p.type == PICTURE) copy(p.picture, new File(folder, "picture" + i));
            }
        }
        if (!part.renameTo(new File(folder, "design"))) throw new IOException("could not save");
    }

    /** @return the design's name, or null if the folder holds none. */
    static String name(File folder) {
        try (DataInputStream in = new DataInputStream(new FileInputStream(new File(folder, "design")))) {
            return in.readUTF();
        } catch (IOException e) {
            return null;
        }
    }

    /** @param to where pictures are copied, so the design on screen outlives the saved one. */
    static List<Piece> load(File folder, File to) throws IOException {
        try (DataInputStream in = new DataInputStream(new FileInputStream(new File(folder, "design")))) {
            in.readUTF();
            int count = in.readInt();
            List<Piece> pieces = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                Piece p = new Piece(in.readByte());
                p.size = in.readByte();
                p.side = in.readByte();
                p.first = in.readUTF();
                p.second = in.readUTF();
                p.caption = in.readUTF();
                if (p.type == PICTURE) {
                    p.picture = new File(to, "picture-" + System.nanoTime() + "-" + i);
                    copy(new File(folder, "picture" + i), p.picture);
                }
                pieces.add(p);
            }
            return pieces;
        }
    }

    static void delete(File folder) {
        File[] files = folder.listFiles();
        if (files != null) for (File file : files) file.delete();
        folder.delete();
    }

    private static void copy(File from, File to) throws IOException {
        try (InputStream in = new FileInputStream(from); OutputStream out = new FileOutputStream(to)) {
            byte[] buf = new byte[16384];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        }
    }
}
