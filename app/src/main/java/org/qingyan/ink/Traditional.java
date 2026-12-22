// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;

/** Offline Simplified-to-Traditional Chinese converter with phrase disambiguation. */
final class Traditional {
    private static volatile HashMap<Character, Character> chars;
    private static volatile HashMap<String, String> phrases;
    private static volatile int maxPhrase = 1;

    static void load(InputStream in) throws IOException {
        HashMap<Character, Character> cMap = new HashMap<>(4096);
        HashMap<String, String> pMap = new HashMap<>(256);
        int longest = 1;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            for (String line; (line = r.readLine()) != null; ) {
                int tab = line.indexOf('\t');
                if (tab <= 0 || tab + 1 >= line.length()) continue;
                String src = line.substring(0, tab);
                String dst = line.substring(tab + 1);
                if (src.length() == 1 && dst.length() == 1) {
                    cMap.put(src.charAt(0), dst.charAt(0));
                } else if (src.length() >= 2) {
                    pMap.put(src, dst);
                    if (src.length() > longest) longest = src.length();
                }
            }
        }
        chars = cMap;
        phrases = pMap;
        maxPhrase = longest;
    }

    static boolean ready() { return chars != null; }

    static String convert(String text) {
        if (text == null || text.isEmpty()) return text;
        HashMap<Character, Character> cMap = chars;
        HashMap<String, String> pMap = phrases;
        if (cMap == null) return text;
        int n = text.length();
        StringBuilder out = null;
        int i = 0;
        while (i < n) {
            if (pMap != null && maxPhrase >= 2) {
                int maxLen = Math.min(maxPhrase, n - i);
                String matched = null;
                int matchedLen = 0;
                for (int len = maxLen; len >= 2; len--) {
                    String rep = pMap.get(text.substring(i, i + len));
                    if (rep != null) {
                        matched = rep;
                        matchedLen = len;
                        break;
                    }
                }
                if (matched != null) {
                    if (out == null) {
                        out = new StringBuilder(n);
                        out.append(text, 0, i);
                    }
                    out.append(matched);
                    i += matchedLen;
                    continue;
                }
            }
            char ch = text.charAt(i);
            Character rep = cMap.get(ch);
            if (rep != null) {
                if (out == null) {
                    out = new StringBuilder(n);
                    out.append(text, 0, i);
                }
                out.append(rep.charValue());
            } else if (out != null) {
                out.append(ch);
            }
            i++;
        }
        return out == null ? text : out.toString();
    }

    /** Converts candidate words (even indices) in place into a new array when enabled. */
    static String[] convertCandidates(String[] items) {
        if (items == null || items.length == 0 || chars == null) return items;
        String[] out = items.clone();
        for (int i = 0; i + 1 < out.length; i += 2) {
            out[i] = convert(out[i]);
        }
        return out;
    }
}
