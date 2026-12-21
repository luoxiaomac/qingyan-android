// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.util.ArrayList;

// The current editor owns these constraints. Nothing is learned or written to disk.
final class Readings {
    private static final String MAP = "22233344455566677778889999";
    private final ArrayList<String> alternatives = new ArrayList<>(15);
    private String pinned, digits;
    private Session active;

    private static boolean matches(String reading, String digits, boolean exact) {
        int p = 0;
        for (int i = 0; i < reading.length(); ++i) {
            char c = reading.charAt(i);
            if (c == 39) continue;
            if (p == digits.length() || MAP.charAt(c-'a') != digits.charAt(p++)) return false;
        }
        return !exact || p == digits.length();
    }

    private String previous() {
        int cut = pinned.lastIndexOf(39);
        return cut < 0 ? null : pinned.substring(0, cut);
    }

    String[] update(boolean nine, String raw, Session session) {
        alternatives.clear();
        active = session;
        if (!nine || raw.isEmpty()) {
            pinned = digits = null;
            return session.suggest(nine, raw, null);
        }
        digits = raw.replace("'", "");
        while (pinned != null && !matches(pinned, digits, false)) pinned = previous();
        String[] pairs = session.suggest(true, raw, pinned);
        present(pairs);
        return pairs;
    }
    void present(String[] pairs) {
        if(digits==null) return;
        alternatives.clear();
        // Preserve the quick full-reading shortcuts. Always leave room for a step
        // through the keypad trie, even if no sentence with that reading survived.
        for (int i = 1; i < pairs.length && alternatives.size() < 4; i += 2) {
            String reading = pairs[i];
            if (matches(reading, digits, true) && !alternatives.contains(reading))
                alternatives.add(reading);
        }
    }

    boolean available() {
        return digits != null && (pinned != null || alternatives.size() > 1 ||
                active.hasAlternatives(alternatives.isEmpty() ? 0 : 1));
    }
    String pin() { return pinned; }
    void restore(String reading) { pinned=reading; }
    void consume(String reading) {
        pinned=pinned!=null && pinned.startsWith(reading+"'")
                ? pinned.substring(reading.length()+1) : null;
    }
    boolean locked() { return pinned != null; }
    String[] menu() {
        for (String syllable : active.nextSyllables()) {
            String reading = pinned == null ? syllable : pinned + "'" + syllable;
            if (!alternatives.contains(reading)) alternatives.add(reading);
        }
        int count = alternatives.size();
        String[] labels = new String[count+1];
        labels[0] = "全部";
        for (int i=0; i<count; ++i) {
            String reading = alternatives.get(i);
            boolean full = matches(reading, digits, true);
            if (!full && pinned != null) reading = reading.substring(pinned.length() + 1);
            labels[i+1] = reading.replace((char)39,' ') + (full ? "" : " …");
        }
        return labels;
    }

    void select(int index) {
        if (index == 0) pinned = null;
        else if (index > 0 && index <= alternatives.size()) pinned = alternatives.get(index-1);
    }
}
