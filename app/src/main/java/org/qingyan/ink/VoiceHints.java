// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.io.*;
import java.util.LinkedHashSet;

/** Explicit offline suggestions only. Never feed aliases into the recognizer. */
final class VoiceHints {
    static final int BASE=0x4e00, SIZE=0xa000-BASE;

    static short[] load(InputStream input) throws IOException {
        DataInputStream in=new DataInputStream(new BufferedInputStream(input));
        short[] table=new short[SIZE];
        for(int i=0;i<SIZE;i++) table[i]=in.readShort();
        return table;
    }

    static String normalize(String text) {
        LinkedHashSet<String> items=new LinkedHashSet<>();
        for(String raw:text.split("[,，、\r\n]+")) {
            String item=raw.trim().replace('＝','=').replaceAll(" *= *","=");
            if(item.isEmpty()) continue;
            if(!item.matches("[一-鿿]{2}|[一-鿿a-zA-Z0-9][一-鿿a-zA-Z0-9 ]{1,15}=[一-鿿a-zA-Z0-9]{1,8}"))
                throw new IllegalArgumentException("填写两字专名，或用 原词=目标词，目标最多 8 字");
            items.add(item);
            if(items.size()>20) throw new IllegalArgumentException("最多 20 条提示");
        }
        return String.join(",",items);
    }

    private static boolean same(short[] table,char a,char b) {
        if(a==b) return true;
        int i=a-BASE,j=b-BASE;
        return table!=null && i>=0 && i<SIZE && j>=0 && j<SIZE && table[i]!=0 && table[i]==table[j];
    }
    private static boolean latin(char c) {
        return c<128 && (Character.isLetterOrDigit(c) || c=='_');
    }
    final String target, result;
    private VoiceHints(String target,String result) {this.target=target;this.result=result;}

    // A single visible choice must identify one occurrence and one replacement.
    static VoiceHints find(String text,String rules,short[] table) {
        if(rules.isEmpty() || text.length()>2048) return null;
        VoiceHints found=null;
        for(String rule:rules.split(",")) {
            int split=rule.indexOf('=');
            String target=rule.substring(split+1);
            String from=split<0?target:rule.substring(0,split);
            if(from.length()<2 || target.isEmpty() || (split<0 && from.length()!=2)) continue;
            for(int i=0,end=from.length();end<=text.length();i++,end++) {
                if(split<0) {
                    if(!same(table,text.charAt(i),target.charAt(0)) ||
                       !same(table,text.charAt(i+1),target.charAt(1))) continue;
                } else if(!text.regionMatches(true,i,from,0,from.length()) ||
                        (i>0 && latin(from.charAt(0)) && latin(text.charAt(i-1))) ||
                        (end<text.length() && latin(from.charAt(from.length()-1)) && latin(text.charAt(end)))) continue;
                if(target.length()==from.length() && text.startsWith(target,i)) continue;
                String next=text.substring(0,i)+target+text.substring(end);
                if(found!=null && !found.result.equals(next)) return null;
                found=new VoiceHints(target,next);
            }
        }
        return found;
    }
}
