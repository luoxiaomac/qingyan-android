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
        if(vowels>=2 && !Mixed.exactTerm(raw) && swapped(raw,fixed)) return true;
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

    static boolean swapped(String a,String b) {
        if(a.length()!=b.length() || a.length()<4) return false;
        int i=0;
        while(i<a.length() && a.charAt(i)==b.charAt(i)) i++;
        return i+1<a.length() && a.charAt(i)==b.charAt(i+1) && a.charAt(i+1)==b.charAt(i)
                && a.regionMatches(i+2,b,i+2,a.length()-i-2);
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
        return merge(nine,raw,hints,items,repair,0);
    }
    static boolean strongPair(boolean nine,String raw,String hints,String proposed,int margin) {
        // A changed keypad prefix can redirect every later syllable. Require
        // the gain to cover the length of the competing parses.
        int floor=nine ? Math.max(48,4*raw.length()) : 50;
        if(margin<floor || raw.length()<7 || hints.length()!=raw.length()) return false;
        String fixed=Revision.code(nine,proposed.replace("'",""));
        if(fixed.length()!=raw.length()) return false;
        // Two quick keys reversed can still form valid syllables. Keep
        // a higher bar than a pair supported by both touch coordinates.
        if(nine && margin>=Math.max(60,floor) && swapped(raw,fixed)) return true;
        int first=-1,changes=0;
        for(int i=0;i<raw.length();i++) if(raw.charAt(i)!=fixed.charAt(i)) {
            if(hints.charAt(i)!=fixed.charAt(i)) return false;
            if(first<0) first=i;
            else if(i!=first+1) return false;
            changes++;
        }
        return changes==2;
    }
    static String[] merge(boolean nine,String raw,String hints,String[] items,String[] repair,int margin) {
        if(repair==null) return items;
        if(items.length==0) return repair;
        if(items[0].equals(repair[0])) return items;
        // Extra splits can inflate a grammatical score. A longer
        // replacement needs more evidence than a same-length one.
        int adjusted=margin-16*Math.max(0,repair[0].length()-items[0].length());
        boolean first=nine ? items[1].replace("'","").length()<raw.length()
                : promote(raw,hints,items[1],repair[1]);
        if(!first && (nine || !Mixed.exactTerm(raw)))
            first=strongPair(nine,raw,hints,repair[1],adjusted);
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
