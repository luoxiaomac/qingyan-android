// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

final class RepairPolicy {
    // Do not demote a complete reading, an English choice or intentional initials.
    private static boolean promote(String raw,String hints,String reading,String proposed) {
        if(proposed.isEmpty()) return false;
        if(reading.isEmpty() && Mixed.exactTerm(raw)) return false;
        String direct=reading.replace("'","");
        String fixed=proposed.replace("'","");
        if(raw.equals(fixed)) return false;
        boolean fragment=reading.startsWith("n'") || reading.startsWith("m'")
                || reading.contains("'n'") || reading.contains("'m'");
        if(raw.equals(direct) && !fragment) return false;
        int vowels=0,changes=0;
        for(int i=0;i<raw.length();i++) {
            char c=raw.charAt(i);
            if("aeiouv".indexOf(c)>=0) vowels++;
            if(raw.length()==fixed.length() && c!=fixed.charAt(i)) {
                if(i>=hints.length() || hints.charAt(i)!=fixed.charAt(i)) changes+=3;
                else changes++;
            }
        }
        if(changes==1 || changes==2) return true;
        if(vowels<2 || raw.length()<4 || (raw.equals(direct) && !fragment)) return false;
        if(raw.length()==4 && !fragment) return false;
        // A single skipped or extra key. Keep a partial final syllable stable.
        if(Math.abs(raw.length()-fixed.length())!=1 || (!fragment && direct.startsWith(raw))) return false;
        String a=raw.length()<fixed.length()?raw:fixed;
        String b=raw.length()<fixed.length()?fixed:raw;
        int i=0;
        while(i<a.length() && a.charAt(i)==b.charAt(i)) i++;
        return i<a.length() && a.regionMatches(i,b,i+1,a.length()-i);
    }

    static String[] front(String[] items,String phrase) {
        if(items.length>0 && items[0].equals(phrase)) return items;
        String[] out=new String[Math.min(32,items.length+2)];
        out[0]=phrase; out[1]="";
        int next=2;
        for(int i=0;i<items.length && next<out.length;i+=2) {
            if(phrase.equals(items[i])) continue;
            out[next++]=items[i]; out[next++]=items[i+1];
        }
        return next==out.length?out:java.util.Arrays.copyOf(out,next);
    }

    static String[] merge(boolean nine,String raw,String hints,String[] items,String[] repair) {
        if(repair==null) return items;
        if(items.length==0) return repair;
        if(items[0].equals(repair[0])) return items;
        boolean first=nine ? items[1].replace("'","").length()<raw.length()
                : promote(raw,hints,items[1],repair[1]);
        int target=first?0:2;
        int i=target;
        while(i<items.length && !items[i].equals(repair[0])) i+=2;
        if(i==target && i<items.length) return items;
        String[] result=java.util.Arrays.copyOf(items,Math.min(32,items.length+(i==items.length?2:0)));
        if(i>target) System.arraycopy(items,target,result,target+2,Math.min(i,result.length-2)-target);
        result[target]=repair[0]; result[target+1]=repair[1];
        return result;
    }
}
