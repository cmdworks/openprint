package com.mfc.print;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;

/** The link inside a UPI QR code, which opens any UPI app with the amount filled in. */
final class Upi {
    static boolean valid(String id) { return id.matches("[A-Za-z0-9._-]+@[A-Za-z0-9.-]+"); }

    /** @return null if the shop has no usable UPI ID or there is nothing to pay. */
    static String link(Bill bill) {
        if (!valid(bill.upi) || bill.total() == 0) return null;
        return "upi://pay?pa=" + bill.upi + "&pn=" + encode(shortName(bill.shop))
            + "&am=" + Money.show(bill.total(), true).replace(",", "") + "&cu=INR&tn=" + encode("Bill " + bill.number);
    }

    /** A long name makes a QR code too fine to scan from thermal paper. */
    private static String shortName(String name) {
        return name.codePointCount(0, name.length()) <= 30 ? name : name.substring(0, name.offsetByCodePoints(0, 30));
    }

    private static String encode(String text) {
        try {
            return URLEncoder.encode(text, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            throw new AssertionError(e); // every phone has UTF-8
        }
    }
}
