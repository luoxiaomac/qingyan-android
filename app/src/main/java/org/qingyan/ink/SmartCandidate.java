// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Offline, zero-dependency local calculator and dynamic date/time/weekday candidate generator.
 */
final class SmartCandidate {
    private static final String[] WEEKDAYS = {"日", "一", "二", "三", "四", "五", "六"};

    /** Injects dynamic date/time/weekday candidates after top-1 when matching rq/sj/xq or top word. */
    static String[] injectDateTime(String raw, String[] items) {
        if (items == null) items = new String[0];
        String top = items.length >= 2 ? items[0] : "";
        boolean wantDate = "rq".equals(raw) || "riqi".equals(raw) || "日期".equals(top) || "今天".equals(top);
        boolean wantTime = "sj".equals(raw) || "shijian".equals(raw) || "时间".equals(top);
        boolean wantWeek = "xq".equals(raw) || "xingqi".equals(raw) || "星期".equals(top) || "周几".equals(top);
        if (!wantDate && !wantTime && !wantWeek) return items;

        Calendar cal = Calendar.getInstance();
        int y = cal.get(Calendar.YEAR);
        int m = cal.get(Calendar.MONTH) + 1;
        int d = cal.get(Calendar.DAY_OF_MONTH);
        int hh = cal.get(Calendar.HOUR_OF_DAY);
        int mm = cal.get(Calendar.MINUTE);
        int ss = cal.get(Calendar.SECOND);
        int wd = cal.get(Calendar.DAY_OF_WEEK) - 1;
        String w = (wd >= 0 && wd < 7) ? WEEKDAYS[wd] : "";

        List<String> extras = new ArrayList<>(3);
        if (wantDate) {
            extras.add(String.format(Locale.ROOT, "%04d-%02d-%02d", y, m, d));
            extras.add(String.format(Locale.ROOT, "%d年%d月%d日", y, m, d));
        }
        if (wantTime) {
            extras.add(String.format(Locale.ROOT, "%02d:%02d", hh, mm));
            extras.add(String.format(Locale.ROOT, "%02d:%02d:%02d", hh, mm, ss));
        }
        if (wantWeek && !w.isEmpty()) {
            extras.add("星期" + w);
            extras.add("周" + w);
        }
        if (extras.isEmpty()) return items;

        // Place dynamic candidates right after the top-1 candidate so normal typing is never hijacked.
        int insertPairs = Math.min(1, items.length / 2);
        List<String> out = new ArrayList<>(items.length + extras.size() * 2);
        for (int i = 0; i < insertPairs * 2; i++) out.add(items[i]);
        for (String val : extras) {
            if (!containsWord(items, val)) {
                out.add(val);
                out.add("");
            }
        }
        for (int i = insertPairs * 2; i < items.length; i++) out.add(items[i]);
        return out.toArray(new String[0]);
    }

    private static boolean containsWord(String[] items, String word) {
        for (int i = 0; i + 1 < items.length; i += 2) {
            if (word.equals(items[i])) return true;
        }
        return false;
    }

    /**
     * Evaluates a trailing math expression ending with '=' from text before cursor.
     * Example: "总价 128*35=" -> "4480". Returns null if not a valid expression.
     */
    static String evaluateBeforeCursor(CharSequence before) {
        if (before == null || before.length() < 4) return null;
        int end = before.length();
        while (end > 0 && before.charAt(end - 1) == ' ') end--;
        if (end <= 1 || before.charAt(end - 1) != '=') return null;
        int exprEnd = end - 1;
        int start = exprEnd;
        while (start > 0 && isExprChar(before.charAt(start - 1))) start--;
        String raw = before.subSequence(start, exprEnd).toString().trim();
        if (raw.length() < 3 || raw.length() > 48) return null;
        return evaluate(raw);
    }

    private static boolean isExprChar(char c) {
        return (c >= '0' && c <= '9') || c == '.' || c == '+' || c == '-'
                || c == '*' || c == '/' || c == '×' || c == '÷'
                || c == '(' || c == ')' || c == '%' || c == '^' || c == ' ';
    }

    /** Safe recursive-descent math expression evaluator. Requires at least one operator. */
    static String evaluate(String expr) {
        if (expr == null) return null;
        String clean = expr.replace('×', '*').replace('÷', '/').replace(" ", "");
        if (clean.length() < 3 || clean.length() > 48) return null;
        boolean hasOp = false;
        for (int i = 0; i < clean.length(); i++) {
            char c = clean.charAt(i);
            if (c == '+' || c == '-' || c == '*' || c == '/' || c == '%' || c == '^') {
                if (i > 0) hasOp = true;
            }
        }
        if (!hasOp) return null;
        Parser p = new Parser(clean);
        try {
            double val = p.parseExpr();
            if (p.pos != clean.length() || Double.isNaN(val) || Double.isInfinite(val)) return null;
            if (Math.abs(val) > 1e13) return null;
            return format(val);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static String format(double v) {
        if (Math.abs(v) < 1e-12) return "0";
        BigDecimal bd = BigDecimal.valueOf(v).setScale(6, RoundingMode.HALF_UP).stripTrailingZeros();
        if (bd.compareTo(BigDecimal.ZERO) == 0) return "0";
        return bd.toPlainString();
    }

    private static final class Parser {
        final String s;
        int pos;
        int depth;

        Parser(String s) { this.s = s; }

        double parseExpr() {
            double x = parseTerm();
            while (pos < s.length()) {
                char c = s.charAt(pos);
                if (c == '+') { pos++; x += parseTerm(); }
                else if (c == '-') { pos++; x -= parseTerm(); }
                else break;
            }
            return x;
        }

        double parseTerm() {
            double x = parsePower();
            while (pos < s.length()) {
                char c = s.charAt(pos);
                if (c == '*') { pos++; x *= parsePower(); }
                else if (c == '/') {
                    pos++;
                    double d = parsePower();
                    if (d == 0.0) throw new ArithmeticException();
                    x /= d;
                } else if (c == '%') {
                    pos++;
                    double d = parsePower();
                    if (d == 0.0) throw new ArithmeticException();
                    x %= d;
                } else break;
            }
            return x;
        }

        double parsePower() {
            double base = parseUnary();
            if (pos < s.length() && s.charAt(pos) == '^') {
                pos++;
                double exp = parsePower();
                if (Math.abs(exp) > 64) throw new ArithmeticException();
                return Math.pow(base, exp);
            }
            return base;
        }

        double parseUnary() {
            if (pos < s.length() && s.charAt(pos) == '+') { pos++; return parseUnary(); }
            if (pos < s.length() && s.charAt(pos) == '-') { pos++; return -parseUnary(); }
            return parsePrimary();
        }

        double parsePrimary() {
            if (pos >= s.length()) throw new IllegalArgumentException();
            if (s.charAt(pos) == '(') {
                if (++depth > 16) throw new IllegalArgumentException();
                pos++;
                double v = parseExpr();
                if (pos >= s.length() || s.charAt(pos) != ')') throw new IllegalArgumentException();
                pos++;
                depth--;
                return v;
            }
            int start = pos;
            boolean dot = false;
            while (pos < s.length()) {
                char c = s.charAt(pos);
                if (c >= '0' && c <= '9') pos++;
                else if (c == '.' && !dot) { dot = true; pos++; }
                else break;
            }
            if (pos == start || (pos == start + 1 && dot)) throw new IllegalArgumentException();
            return Double.parseDouble(s.substring(start, pos));
        }
    }
}
