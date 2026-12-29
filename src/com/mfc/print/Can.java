package com.mfc.print;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What an office printer takes: the page format, how fine its dots are, and whether it has colour. */
final class Can {
    private static final int[] DPI = {300, 360, 600, 720}; // the first one the printer has is used

    final String format; // "pwg" (PWG Raster), "urf" (Apple Raster) or "pcl" (PCL 5, in black dots)
    String path = "/"; // where IPP answers
    int dpi = 300;
    boolean colour;

    Can(String format) { this.format = format; }

    /** Reads the AirPrint line "W8,SRGB24,RS300-600". */
    static Can urf(String says) {
        Can can = new Can("urf");
        can.colour = says.contains("SRGB24");
        Matcher rs = Pattern.compile("RS([\\d-]+)").matcher(says);
        if (rs.find()) can.pick("-" + rs.group(1) + "-");
        return can;
    }

    /** Reads the ID a printer gives over a USB cable: "MFG:HP;CMD:PJL,PCL,URF;URF:W8,RS600;". */
    static Can cable(String id) throws Job.Problem {
        String takes = "";
        for (String part : id.split(";")) {
            int colon = part.indexOf(':');
            String key = part.substring(0, Math.max(0, colon)).trim().toUpperCase(Locale.ROOT), value = part.substring(colon + 1).trim();
            if (key.equals("URF")) return urf(value);
            if (key.equals("CMD") || key.equals("COMMAND SET")) takes = value;
        }
        boolean pcl = false;
        for (String each : takes.split(",")) {
            String one = each.trim().toUpperCase(Locale.ROOT);
            if (one.equals("PWGRASTER")) return new Can("pwg");
            pcl |= one.matches("PCL|PCL5.*|PCL6"); // not PCL3GUI or PCLM, the inkjets' own kinds
        }
        if (pcl) return new Can("pcl");
        throw new Job.Problem("OpenPrint cannot drive this printer by cable" + (takes.isEmpty() ? "" : " (it takes " + takes + ")") + ". If it has Wi-Fi, add it that way.");
    }

    /** @param has every resolution as "-300-600-". */
    void pick(String has) {
        for (int each : DPI) {
            if (!has.contains("-" + each + "-")) continue;
            dpi = each;
            return;
        }
    }

    /** Pages are drawn no finer than this, to save memory, and each dot is repeated up to dpi. */
    int base() { return dpi > 360 ? dpi / 2 : dpi; }

    String mime() { return format.equals("urf") ? "image/urf" : "image/pwg-raster"; }

    /** What goes before the pages. */
    byte[] start(int pages) throws IOException {
        if (format.equals("pcl")) return Pcl.START.getBytes("US-ASCII");
        if (format.equals("pwg")) return "RaS2".getBytes("US-ASCII");
        return ByteBuffer.allocate(12).put("UNIRAST\0".getBytes("US-ASCII")).putInt(pages).array();
    }
}
