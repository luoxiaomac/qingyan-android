// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

// Only explicit, short selections. No raw editor text, timestamps or full sentences.
final class Personal {
    private static final Pattern KEY=Pattern.compile("[a-z]{2,24}|[2-9]{2,24}|>[一-鿿]{1,6}");
    private static final Pattern HAN=Pattern.compile("[一-鿿]{1,6}");
    private final LinkedHashMap<String,String> entries=new LinkedHashMap<>();
    private String undo;
    void load(String data) {
        undo=null;
        entries.clear();
        for(String line:data.split("\n")) {
            String[] fields=line.split(" ");
            if(fields.length==2 && KEY.matcher(fields[0]).matches() && fields[1].matches("[12][一-鿿]{1,6}"))
                entries.put(fields[0],fields[1]);
            if(entries.size()==96) break;
        }
    }
    String save() {
        StringBuilder out=new StringBuilder();
        for(Map.Entry<String,String> e:entries.entrySet())
            out.append(e.getKey()).append(' ').append(e.getValue()).append('\n');
        return out.toString();
    }
    private void bump(String key,String word) {
        String old=entries.remove(key);
        if(entries.size()==96) entries.remove(entries.keySet().iterator().next());
        entries.put(key,(old!=null && old.substring(1).equals(word)?"2":"1")+word);
    }
    boolean select(String keys,String word,String previous) {
        undo=null;
        if(keys.startsWith(">") || !KEY.matcher(keys).matches() || !HAN.matcher(word).matches()) return false;
        undo=save();
        bump(keys,word);
        if(HAN.matcher(previous).matches()) bump(">"+previous,word);
        return true;
    }
    void forgetUndo() { undo=null; }
    boolean undo() {
        if(undo==null) return false;
        load(undo);
        return true;
    }
    String lookup(String key) {
        String value=entries.get(key);
        return value!=null && value.startsWith("2") ? value.substring(1) : "";
    }
    String[] promote(String key,String[] items) {
        String word=lookup(key);
        if(word.isEmpty()) return items;
        for(int i=0;i<items.length;i+=2) if(items[i].equals(word)) {
            if(i==0) return items;
            String[] out=items.clone();
            System.arraycopy(items,0,out,2,i);
            out[0]=word; out[1]=items[i+1];
            return out;
        }
        // A name assembled from multiple selections may not be in the dictionary.
        String[] out=new String[Math.min(32,items.length+2)];
        out[0]=word; out[1]="";
        System.arraycopy(items,0,out,2,out.length-2);
        return out;
    }
}
