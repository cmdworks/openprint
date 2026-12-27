package com.mfc.print;

/** Rupees as whole paise and quantities as whole thousandths, so nothing is lost to rounding. */
final class Money {
    static final long MAX = 999_999_999; // 99,99,999.99

    /**
     * Reads a typed number, in the digits of any language.
     * @param decimals 2 gives paise, 3 gives thousandths.
     * @return never below zero; a mistake throws IllegalArgumentException with a message to show.
     */
    static long parse(String text, int decimals) {
        text = text.trim();
        long value = 0;
        int digits = 0, after = -1; // digits after the point, or -1 before it
        try {
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                int digit = Character.digit(c, 10);
                if (c == '.' && after < 0) {
                    after = 0;
                } else if (digit < 0) {
                    throw new IllegalArgumentException("Type a number, such as 5.3");
                } else {
                    if (after >= 0 && ++after > decimals) throw new IllegalArgumentException("Use at most " + decimals + " digits after the point");
                    value = Math.addExact(Math.multiplyExact(value, 10), digit);
                    digits++;
                }
            }
            if (digits == 0) throw new IllegalArgumentException("Type a number, such as 5.3");
            for (int i = Math.max(0, after); i < decimals; i++) value = Math.multiplyExact(value, 10);
            return value;
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("This number is too large");
        }
    }

    /** @param always show .00 on whole rupees too. */
    static String show(long paise, boolean always) {
        String rupees = String.valueOf(paise / 100);
        for (int at = rupees.length() - 3; at > 0; at -= 2) rupees = rupees.substring(0, at) + "," + rupees.substring(at); // 99,99,999
        long rest = paise % 100;
        return rest == 0 && !always ? rupees : rupees + (rest < 10 ? ".0" : ".") + rest;
    }

    static String quantity(long thousandths) {
        return java.math.BigDecimal.valueOf(thousandths, 3).stripTrailingZeros().toPlainString();
    }
}
