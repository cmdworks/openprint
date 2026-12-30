package com.mfc.print;

/** What goes inside a QR code or barcode made by hand. */
final class Make {
    // Code 128: the widths of bar, space, bar... for each value; 103-105 start, 106 stops
    static final String[] CODE128 = ("212222 222122 222221 121223 121322 131222 122213 122312 132212 221213 "
        + "221312 231212 112232 122132 122231 113222 123122 123221 223211 221132 "
        + "221231 213212 223112 312131 311222 321122 321221 312212 322112 322211 "
        + "212123 212321 232121 111323 131123 131321 112313 132113 132311 211313 "
        + "231113 231311 112133 112331 132131 113123 113321 133121 313121 211331 "
        + "231131 213113 213311 213131 311123 311321 331121 312113 312311 332111 "
        + "314111 221411 431111 111224 111422 121124 121421 141122 141221 112214 "
        + "112412 122114 122411 142112 142211 241211 221114 413111 241112 134111 "
        + "111242 121142 121241 114212 124112 124211 411212 421112 421211 212141 "
        + "214121 412121 111143 111341 131141 114113 114311 411113 411311 113141 "
        + "114131 311141 411131 211412 211214 211232 2331112").split(" ");
    private static final String[] LEFT = {"0001101", "0011001", "0010011", "0111101", "0100011", "0110001", "0101111", "0111011", "0110111", "0001011"};
    private static final String[] PARITY = {"LLLLLL", "LLGLGG", "LLGGLG", "LLGGGL", "LGLLGG", "LGGLLG", "LGGGLL", "LGLGLG", "LGLGGL", "LGGLGL"};

    /**
     * @return EAN-13, EAN-8 or UPC-A as bars, "1" for black, without the white around them.
     * @throws IllegalArgumentException with words for the user.
     */
    static String ean(String code) {
        if (!code.matches("\\d{8}|\\d{12}|\\d{13}")) throw new IllegalArgumentException("Type all 8, 12 or 13 digits.");
        int sum = 0;
        for (int i = 0; i < code.length(); i++) sum += (code.charAt(i) - '0') * ((code.length() - i) % 2 == 0 ? 3 : 1);
        if (sum % 10 != 0) throw new IllegalArgumentException("The last digit does not match. Check the number.");
        if (code.length() == 12) code = "0" + code; // UPC-A is EAN-13 starting with 0
        int half = code.length() == 8 ? 4 : 6, from = code.length() - 2 * half;
        String parity = from == 1 ? PARITY[code.charAt(0) - '0'] : "LLLL";
        StringBuilder bars = new StringBuilder("101");
        for (int i = 0; i < 2 * half; i++) {
            if (i == half) bars.append("01010");
            String left = LEFT[code.charAt(from + i) - '0'];
            boolean mirrored = i < half && parity.charAt(i) == 'G';
            for (int k = 0; k < 7; k++) {
                boolean black = left.charAt(mirrored ? 6 - k : k) == '1';
                bars.append(black ^ (mirrored || i >= half) ? '1' : '0');
            }
        }
        return bars.append("101").toString();
    }

    /** Code 128 values: start, data, check. An even run of digits is packed two a symbol, to fit narrow paper. */
    static int[] values(String text) {
        if (!text.matches("[ -~]+")) throw new IllegalArgumentException("A barcode takes only English letters, digits and signs.");
        boolean pairs = text.matches("(\\d\\d){2,}");
        int n = pairs ? text.length() / 2 : text.length();
        int[] values = new int[n + 2];
        values[0] = pairs ? 105 : 104;
        int sum = values[0];
        for (int i = 0; i < n; i++) {
            values[i + 1] = pairs ? Integer.parseInt(text.substring(2 * i, 2 * i + 2)) : text.charAt(i) - ' ';
            sum += (i + 1) * values[i + 1];
        }
        values[n + 1] = sum % 103;
        return values;
    }

    static String code128(String text) {
        StringBuilder bars = new StringBuilder();
        for (int value : values(text)) widths(bars, CODE128[value]);
        widths(bars, CODE128[106]);
        return bars.toString();
    }

    private static void widths(StringBuilder bars, String widths) {
        for (int i = 0; i < widths.length(); i++)
            for (int k = widths.charAt(i) - '0'; k > 0; k--) bars.append(i % 2 == 0 ? '1' : '0');
    }

    /** The text phones read as "join this network". */
    static String wifi(String name, String password) {
        return "WIFI:T:" + (password.isEmpty() ? "nopass" : "WPA") + ";S:" + escape(name)
            + (password.isEmpty() ? "" : ";P:" + escape(password)) + ";;";
    }

    private static String escape(String text) { return text.replaceAll("([\\\\;,:\"])", "\\\\$1"); }
}
