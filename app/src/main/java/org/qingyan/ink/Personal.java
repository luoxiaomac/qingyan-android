// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

// Local dynamic learning with recency-weighted frequency decay.
// Stores only explicit selections (no raw editor text, timestamps, or passwords).
final class Personal {
    private static final int CAPACITY = 512;
    private static final int MAX_COUNT = 99;
    private static final Pattern KEY = Pattern.compile("[a-z]{2,32}|[2-9]{2,32}|>[一-鿿]{1,8}");
    private static final Pattern HAN = Pattern.compile("[一-鿿]{1,12}");

    private static final class Slot {
        String word;
        int count;
        Slot(String word, int count) { this.word = word; this.count = count; }
    }

    private final LinkedHashMap<String, Slot> entries = new LinkedHashMap<>(128, 0.75f, true);
    private String undo;
    private boolean pairs;
    boolean hasPairs() { return pairs; }

    void load(String data) {
        undo = null;
        entries.clear();
        pairs=false;
        if (data == null || data.isEmpty()) return;
        for (String line : data.split("\n")) {
            int sp = line.indexOf(' ');
            if (sp <= 0 || sp + 2 >= line.length()) continue;
            String key = line.substring(0, sp);
            String val = line.substring(sp + 1);
            if (!KEY.matcher(key).matches()) continue;
            int count;
            String word;
            int colon = val.indexOf(':');
            if (colon > 0) {
                try { count = Integer.parseInt(val.substring(0, colon)); }
                catch (NumberFormatException e) { continue; }
                word = val.substring(colon + 1);
            } else if (val.charAt(0) == '1' || val.charAt(0) == '2') {
                // Legacy format: "key 2word"
                count = val.charAt(0) - '0';
                word = val.substring(1);
            } else continue;
            if (count < 1 || count > MAX_COUNT || !HAN.matcher(word).matches()) continue;
            if(key.startsWith(">") && count>=2) pairs=true;
            entries.put(key, new Slot(word, count));
            if (entries.size() >= CAPACITY) break;
        }
    }

    String save() {
        StringBuilder out = new StringBuilder(entries.size() * 18);
        for (Map.Entry<String, Slot> e : entries.entrySet()) {
            Slot s = e.getValue();
            out.append(e.getKey()).append(' ').append(s.count).append(':').append(s.word).append('\n');
        }
        return out.toString();
    }

    private void evictIfNeeded() {
        if (entries.size() < CAPACITY) return;
        // Decay oldest quarter gently; drop entries that fall to 0.
        int target = CAPACITY / 4;
        int seen = 0;
        Iterator<Map.Entry<String, Slot>> it = entries.entrySet().iterator();
        while (it.hasNext() && seen < target) {
            Slot s = it.next().getValue();
            seen++;
            s.count /= 2;
            if (s.count <= 0) it.remove();
        }
        while (entries.size() >= CAPACITY && !entries.isEmpty()) {
            entries.remove(entries.keySet().iterator().next());
        }
    }

    private void bump(String key, String word, int boost) {
        Slot old = entries.remove(key);
        evictIfNeeded();
        int next;
        if (old != null && old.word.equals(word)) {
            next = Math.min(MAX_COUNT, old.count + Math.max(1, boost));
        } else {
            next = Math.min(MAX_COUNT, Math.max(1, boost));
        }
        entries.put(key, new Slot(word, next));
    }

    boolean select(String keys, String word, String previous) {
        return select(keys, word, previous, false);
    }

    boolean select(String keys, String word, String previous, boolean assembled) {
        undo = null;
        if (keys.startsWith(">") || !KEY.matcher(keys).matches() || !HAN.matcher(word).matches()) return false;
        undo = save();
        bump(keys, word, assembled ? 2 : 1);
        if (previous != null && HAN.matcher(previous).matches() && previous.length() <= 8) {
            String pair=">"+previous;
            bump(pair, word, 1);
            if(entries.get(pair).count>=2) pairs=true;
        }
        return true;
    }

    boolean has(String keys, String word) {
        if (keys == null || word == null) return false;
        Slot old = entries.get(keys);
        return old != null && old.word.equals(word);
    }

    boolean pin(String keys, String word) {
        if (keys == null || keys.startsWith(">") || !KEY.matcher(keys).matches() || !HAN.matcher(word).matches())
            return false;
        bump(keys, word, 8);
        return true;
    }

    boolean forget(String keys, String word) {
        if (!has(keys, word)) return false;
        entries.remove(keys);
        return true;
    }

    void forgetUndo() { undo = null; }

    boolean undo() {
        if (undo == null) return false;
        load(undo);
        return true;
    }

    String lookup(String key) {
        Slot s = entries.get(key);
        return s != null && s.count >= 2 ? s.word : "";
    }

    String[] promote(String key, String[] items) {
        return promote(key,items,"");
    }

    // Reuse an explicitly learned pair only when its second word already
    // exists with this exact spelling. Never learn the editor snapshot.
    private String paired(String before,String key,String[] items) {
        if(!pairs || before.isEmpty() || key.isEmpty()) return "";
        boolean digits=key.charAt(0)>='2' && key.charAt(0)<='9';
        for(int start=0;start<before.length();start++) {
            String word=lookup(">"+before.substring(start));
            if(word.isEmpty()) continue;
            for(int i=0;i+1<items.length;i+=2) {
                if(!items[i].equals(word)) continue;
                String spelling=items[i+1];
                int at=0;
                for(int j=0;j<spelling.length();j++) {
                    char c=spelling.charAt(j);
                    if(c==39) continue;
                    if(c<'a' || c>'z' || at>=key.length() ||
                            key.charAt(at)!=(digits?"22233344455566677778889999".charAt(c-'a'):c)) {
                        at=-1;
                        break;
                    }
                    at++;
                }
                if(at==key.length()) return word;
            }
        }
        return "";
    }

    String[] promote(String key,String[] items,String before) {
        Slot saved=entries.get(key);
        String word=saved!=null && saved.count>=8 ? saved.word : paired(before,key,items);
        if(word.isEmpty() && saved!=null && saved.count>=2) word=saved.word;
        if (word.isEmpty()) return items;
        for (int i = 0; i < items.length; i += 2) {
            if (items[i].equals(word)) {
                if (i == 0) return items;
                String[] out = items.clone();
                System.arraycopy(items, 0, out, 2, i);
                out[0] = word;
                out[1] = items[i + 1];
                return out;
            }
        }
        // A custom name or phrase assembled from multiple selections may not be in the dictionary.
        String[] out = new String[Math.min(32, items.length + 2)];
        out[0] = word;
        out[1] = "";
        System.arraycopy(items, 0, out, 2, out.length - 2);
        return out;
    }
}
