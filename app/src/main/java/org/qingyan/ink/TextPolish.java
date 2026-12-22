// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

/**
 * Pure local text typography polish:
 * 1) Pangu spacing between CJK ideographs and ASCII letters/digits.
 * 2) Auto-closing paired brackets/quotes with cursor centering and pair-backspace.
 */
final class TextPolish {
    private static final String OPEN = "（([「『“《【{\"";
    private static final String CLOSE = "）)]」』”》】}\"";

    static boolean isCjk(char c) {
        return (c >= 0x4E00 && c <= 0x9FFF) || (c >= 0x3400 && c <= 0x4DBF);
    }

    static boolean isLatinOrDigit(char c) {
        return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9');
    }

    private static boolean needsSpace(char a, char b) {
        return (isCjk(a) && isLatinOrDigit(b)) || (isLatinOrDigit(a) && isCjk(b));
    }

    /**
     * Inserts a single space between CJK and Latin/Digit boundaries, both inside {@code text}
     * and between the last character of {@code before} and the first character of {@code text}.
     * Skips URLs/emails/paths so technical strings are never broken.
     */
    static String pangu(CharSequence before, String text) {
        if (text == null || text.isEmpty()) return text;
        if (text.contains("://") || text.contains("@")) return text;
        StringBuilder out = null;
        boolean leadSpace = false;
        if (before != null && before.length() > 0 && needsSpace(before.charAt(before.length() - 1), text.charAt(0))) {
            leadSpace = true;
            out = new StringBuilder(text.length() + 4);
            out.append(' ');
        }
        for (int i = 0; i < text.length(); i++) {
            char cur = text.charAt(i);
            if (i > 0 && needsSpace(text.charAt(i - 1), cur)) {
                if (out == null) {
                    out = new StringBuilder(text.length() + 4);
                    if (leadSpace) out.append(' ');
                    out.append(text, 0, i);
                }
                out.append(' ');
            }
            if (out != null) out.append(cur);
        }
        return out == null ? text : out.toString();
    }

    /** Returns the matching closing symbol for an opening bracket/quote, or 0 if not paired. */
    static char closingFor(String text) {
        if (text == null || text.length() != 1) return 0;
        int idx = OPEN.indexOf(text.charAt(0));
        return idx >= 0 ? CLOSE.charAt(idx) : 0;
    }

    static boolean isPair(char open, char close) {
        int idx = OPEN.indexOf(open);
        return idx >= 0 && CLOSE.charAt(idx) == close;
    }
}
