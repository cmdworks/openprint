package com.mfc.print;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Finds an EAN-13, UPC-A or EAN-8 barcode, the kinds on packaged goods, in a grey camera picture. */
final class Barcode {
    private static final int LINES = 24;
    private static final String[] WIDTHS = {"3211", "2221", "2122", "1411", "1132", "1231", "1114", "1312", "1213", "3112"};
    // which of the six left digits are mirrored spells the first digit of thirteen
    private static final List<String> FIRST = Arrays.asList("000000", "001011", "001101", "001110", "010011", "011001", "011100", "010101", "010110", "011010");

    /** @return the digits (a UPC-A code gets a 0 in front), or null. Two lines must agree, besides the check digit. */
    static String read(byte[] grey, int width, int height) {
        List<String> found = new ArrayList<>();
        for (int i = 1; i <= LINES; i++) {
            for (boolean down : new boolean[] {false, true}) { // the phone may be held either way
                int[] line = new int[down ? height : width];
                int across = (down ? width : height) * i / (LINES + 1);
                for (int at = 0; at < line.length; at++) line[at] = grey[down ? at * width + across : across * width + at] & 0xFF;
                String code = line(line);
                if (code == null) continue;
                if (found.contains(code)) return code;
                found.add(code);
            }
        }
        return null;
    }

    private static String line(int[] grey) {
        double[] runs = runs(grey);
        String code = code(runs);
        if (code != null) return code;
        for (int a = 0, b = runs.length - 1; a < b; a++, b--) { // upside down
            double spare = runs[a];
            runs[a] = runs[b];
            runs[b] = spare;
        }
        return code(runs);
    }

    /** Widths of white, black, white and so on, starting and ending with white. Black is nearer the darkest than the lightest dot around it. */
    private static double[] runs(int[] grey) {
        int reach = grey.length / 20, n = 0;
        double[] runs = new double[grey.length + 2];
        double before = 1, edge = 0; // how much lighter than grey the last dot was, and where the run began
        for (int x = 0; x < grey.length; x++) {
            int least = 255, most = 0;
            for (int i = Math.max(0, x - reach); i < Math.min(grey.length, x + reach); i++) {
                least = Math.min(least, grey[i]);
                most = Math.max(most, grey[i]);
            }
            double now = most - least < 32 ? 1 : grey[x] - (least + most) / 2.0; // nearly even is blank paper
            if (now < 0 != before < 0) {
                double at = x == 0 ? 0 : x - now / (now - before); // between two dots, as thin bars are only a few wide
                runs[n++] = at - edge;
                edge = at;
            }
            before = now;
        }
        runs[n++] = grey.length - edge;
        return Arrays.copyOf(runs, n % 2 == 0 ? n + 1 : n);
    }

    private static String code(double[] runs) {
        for (int start = 1; start + 43 < runs.length; start += 2) {
            String code = code(runs, start, 6);
            if (code == null) code = code(runs, start, 4);
            if (code != null) return code;
        }
        return null;
    }

    /** @param half digits on each side of the middle: 6 in EAN-13, 4 in EAN-8. */
    private static String code(double[] runs, int start, int half) {
        int count = 11 + 8 * half; // three guards and four runs a digit
        if (start + count >= runs.length) return null;
        double each = 0;
        for (int i = 0; i < count; i++) each += runs[start + i];
        each /= 11 + 14 * half;
        if (runs[start - 1] < 5 * each || runs[start + count] < 5 * each) return null; // white must surround it
        int middle = start + 3 + 4 * half, right = middle + 5;
        if (!guard(runs, start, 3, each) || !guard(runs, middle, 5, each) || !guard(runs, start + count - 3, 3, each)) return null;
        StringBuilder digits = new StringBuilder(), mirrored = new StringBuilder();
        for (int i = 0; i < 2 * half; i++) {
            int digit = digit(runs, i < half ? start + 3 + 4 * i : right + 4 * (i - half), each);
            if (digit < 0 || (digit > 9 && i >= half)) return null;
            digits.append(digit % 10);
            if (i < half) mirrored.append(digit / 10);
        }
        int first = FIRST.indexOf(half == 6 ? mirrored.toString() : mirrored + "00");
        if (first < 0 || (half == 4 && first > 0)) return null;
        if (half == 6) digits.insert(0, first);
        int sum = 0;
        for (int i = 0; i < digits.length(); i++) sum += (digits.charAt(i) - '0') * ((digits.length() - i) % 2 == 0 ? 3 : 1);
        return sum % 10 == 0 ? digits.toString() : null;
    }

    private static boolean guard(double[] runs, int from, int count, double each) {
        for (int i = 0; i < count; i++) if (Math.abs(runs[from + i] - each) > 0.7 * each) return false;
        return true;
    }

    /** @return the digit, 10 more if it is mirrored, or -1. */
    private static int digit(double[] runs, int from, double each) {
        double wide = 0, best = 1.8;
        for (int i = 0; i < 4; i++) wide += runs[from + i];
        if (Math.abs(wide / each - 7) > 1.2) return -1;
        int found = -1;
        for (int d = 0; d < 20; d++) {
            double off = 0;
            for (int i = 0; i < 4; i++) off += Math.abs(runs[from + i] * 7 / wide - (WIDTHS[d % 10].charAt(d < 10 ? i : 3 - i) - '0'));
            if (off < best) {
                best = off;
                found = d;
            }
        }
        return found;
    }
}
