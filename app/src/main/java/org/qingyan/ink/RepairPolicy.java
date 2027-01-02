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
        if(vowels>=2 && !Mixed.exactTerm(raw) && Revision.swapped(raw,fixed)) return true;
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

    private static boolean interiorEdit(String raw,String fixed) {
        if(Math.abs(raw.length()-fixed.length())!=1) return false;
        String a=raw.length()<fixed.length()?raw:fixed;
        String b=raw.length()<fixed.length()?fixed:raw;
        int i=0;
        while(i<a.length() && a.charAt(i)==b.charAt(i)) i++;
        return i>0 && i<a.length() && a.regionMatches(i,b,i+1,a.length()-i);
    }

    private static boolean oneSubstitution(String raw,String reading) {
        int pos=0,changes=0;
        for(int i=0;i<reading.length();i++) {
            char ch=reading.charAt(i);
            if(ch==39) continue;
            if(pos>=raw.length()) return false;
            if(raw.charAt(pos++)!=ch && ++changes>1) return false;
        }
        return changes==1 && pos==raw.length();
    }

    private static boolean supported(String raw,String hints,String proposed) {
        if(hints.length()!=raw.length()) return false;
        int i=0;
        boolean changed=false;
        for(int p=0;p<proposed.length();p++) {
            char c=proposed.charAt(p);
            if(c==39) continue;
            if(i>=raw.length()) return false;
            if(raw.charAt(i)!=c) {
                if(hints.charAt(i)!=c) return false;
                changed=true;
            }
            i++;
        }
        return changed && i==raw.length();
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
    static boolean strongEdit(boolean nine,String raw,String hints,String proposed,int margin,
                              boolean allowSingle) {
        // A changed keypad prefix can redirect every later syllable. Require
        // the gain to cover the length of the competing parses.
        int floor=nine ? Math.max(48,4*raw.length()) : 50;
        if(margin<floor || raw.length()<7 || hints.length()!=raw.length()) return false;
        String fixed=Revision.code(nine,proposed.replace("'",""));
        if(fixed.length()!=raw.length()) return false;
        // Two quick keys reversed can still form valid syllables. Keep
        // a higher bar than a pair supported by both touch coordinates.
        if(nine && margin>=Math.max(60,floor) && Revision.swapped(raw,fixed)) return true;
        int first=-1,changes=0;
        for(int i=0;i<raw.length();i++) if(raw.charAt(i)!=fixed.charAt(i)) {
            if(hints.charAt(i)!=fixed.charAt(i)) return false;
            if(first<0) first=i;
            else if(i!=first+1) return false;
            changes++;
        }
        // One edge tap is weaker evidence than two. On a longer keypad
        // sequence require both physical agreement and a clear grammar win.
        if(changes==1 && nine && allowSingle && raw.length()>=12 && margin>=80)
            return true;
        return changes==2;
    }
    static String[] merge(boolean nine,String raw,String hints,String[] items,String[] repair,int margin) {
        return merge(nine,raw,hints,items,repair,margin,false);
    }

    static String[] merge(boolean nine,String raw,String hints,String[] items,String[] repair,int margin,
                          boolean common) {
        return merge(nine,raw,hints,items,repair,margin,common,false);
    }
    static String[] merge(boolean nine,String raw,String hints,String[] items,String[] repair,int margin,
                          boolean common,boolean joint) {
        return merge(nine,raw,hints,items,repair,margin,common,joint,false);
    }
    static String[] merge(boolean nine,String raw,String hints,String[] items,String[] repair,int margin,
                          boolean common,boolean joint,boolean collapsed) {
        if(repair==null) return items;
        if(items.length==0) return repair;
        if(items[0].equals(repair[0])) return items;
        if(!nine) raw=Revision.pinyinKeys(raw);
        // Extra splits can inflate a grammatical score. A longer
        // replacement needs more evidence than a same-length one.
        int adjusted=margin-16*Math.max(0,repair[0].length()-items[0].length());
        boolean first=nine ? items[1].replace("'","").length()<raw.length()
                : promote(raw,hints,items[1],repair[1]);
        if(!first && (nine || !Mixed.exactTerm(raw)))
            first=strongEdit(nine,raw,hints,repair[1],adjusted,
                    nine && !common && repair[0].length()>=4 && repair[0].length()<=items[0].length());
        if(!nine && !Mixed.exactTerm(raw)) {
            if(joint) {
                // A literal abbreviation can also look like a missing key.
                // Protect unfinished readings and compact shorthand unless
                // the grammar advantage covers another substitution.
                boolean compact=items[0].length()<=repair[0].length()+1 &&
                        Revision.shorthand(raw,items[1]);
                String fixed=repair[1].replace("'","");
                boolean physical=supported(raw,hints,repair[1]) || Revision.swapped(raw,fixed) ||
                        Revision.repeatedTap(raw,fixed);
                String literal=items[1].replace("'","");
                first=physical || (!literal.startsWith(raw) && (!compact || margin>=28)) ||
                        (!common && literal.equals(raw) && (margin>=56 || collapsed));
            }
            // For a fully legal literal, require the grammar gain alone to
            // cover the native missing-letter cost. Protect whole homophones.
            if(!joint && !first && !common && raw.length()>=6 && items[0].length()==repair[0].length() &&
                    raw.equals(items[1].replace("'",""))) {
                String fixed=repair[1].replace("'","");
                if(margin>=90 && interiorEdit(raw,fixed)) first=true;
                else if(margin>=40 && oneSubstitution(raw,repair[1]) &&
                        supported(raw,hints,repair[1])) first=true;
            }
        }
        int target=first?0:2;
        if(!nine && !supported(raw,hints,repair[1])) {
            // Avoid replacing a better native neighbor correction with a
            // speculative insertion/deletion rejected by the grammar model.
            // A skipped vowel can fan out into several stray initials.
            // Don't protect that oversegmentation as intentional shorthand.
            if(first && !joint && margin<=0 && ((items[0].length()<=repair[0].length()+1 && Revision.shorthand(raw,items[1])) ||
                    (margin<0 && oneSubstitution(raw,items[1])))) target=2;
            // Weak edits must not evict homophones or exact extensions when the user
            // typed a complete reading. Keep the proposal nearby for deliberate taps.
            if(target==2 && common && items.length>=2 && raw.equals(items[1].replace("'","")))
                target=Math.min(6,items.length);
        }
        int i=0;
        while(i<items.length && !items[i].equals(repair[0])) i+=2;
        if(i<=target && i<items.length) return items;
        String[] result=java.util.Arrays.copyOf(items,Math.min(32,items.length+(i==items.length?2:0)));
        if(i>target) System.arraycopy(items,target,result,target+2,Math.min(i,result.length-2)-target);
        result[target]=repair[0]; result[target+1]=repair[1];
        return result;
    }

    private static final String[] QWERTY_ROWS={"qwertyuiop","asdfghjkl","zxcvbnm"};

    private static String horizontalNeighbors(char c) {
        for(String row:QWERTY_ROWS) {
            int i=row.indexOf(c);
            if(i<0) continue;
            if(i==0) return String.valueOf(row.charAt(1));
            if(i==row.length()-1) return String.valueOf(row.charAt(i-1));
            return ""+row.charAt(i-1)+row.charAt(i+1);
        }
        return "";
    }

    // Offer at most one high-frequency single-character candidate from an adjacent
    // 26-key syllable on short inputs (2..4 letters, e.g. ke -> 了).
    // Never displaces slot #1 (spacebar) or #2 (top homophone) on valid syllables,
    // and keeps the true reading so Personal.compatible() blocks mislearning.
    static String[] shortNeighbor(String raw,String hints,String[] items,
                                  java.util.function.ToIntFunction<String> singleTop) {
        if(raw==null || items==null || singleTop==null) return items;
        if(raw.length()<2 || raw.length()>4 || raw.indexOf('\'')>=0) return items;
        if(Mixed.exactTerm(raw)) return items;
        String normalized=Revision.pinyinKeys(raw);
        boolean hasVowel=false;
        for(int i=0;i<normalized.length();i++) {
            char c=normalized.charAt(i);
            if(c<'a' || c>'z') return items;
            if("aeiouv".indexOf(c)>=0) hasVowel=true;
        }
        int rawPacked=singleTop.applyAsInt(normalized);
        int rawWeight=rawPacked>>>16;
        boolean validSyllable=rawPacked!=0;

        String bestPy=null;
        char bestHan=0;
        int bestWeight=0;

        // Tier 1: explicit single-position physical edge touch hint.
        if(hints!=null && hints.length()==raw.length()) {
            int edgePos=-1, edgeCount=0;
            for(int i=0;i<hints.length();i++) {
                char h=hints.charAt(i);
                if(h>='a' && h<='z' && h!=raw.charAt(i)) {
                    edgePos=i;
                    edgeCount++;
                }
            }
            if(edgeCount==1) {
                char[] alt=normalized.toCharArray();
                alt[edgePos]=hints.charAt(edgePos);
                String altPy=Revision.pinyinKeys(new String(alt));
                if(!altPy.equals(normalized)) {
                    int packed=singleTop.applyAsInt(altPy);
                    int weight=packed>>>16;
                    if(packed!=0 && weight>=80) {
                        bestPy=altPy;
                        bestHan=(char)(packed&0xffff);
                        bestWeight=weight;
                    }
                }
            }
        }

        // Tier 2 & 3: horizontal QWERTY neighbor without edge touch.
        // Require a vowel so consonant-only shorthands (e.g. yw=因为, dr=当然) stay clean.
        if(bestHan==0 && hasVowel && (validSyllable || normalized.length()<=3)) {
            char[] alt=normalized.toCharArray();
            int floor=validSyllable ? Math.max(92,rawWeight+6) : 92;
            for(int i=0;i<alt.length;i++) {
                char orig=alt[i];
                String nbs=horizontalNeighbors(orig);
                for(int k=0;k<nbs.length();k++) {
                    alt[i]=nbs.charAt(k);
                    String altPy=Revision.pinyinKeys(new String(alt));
                    if(altPy.equals(normalized)) continue;
                    int packed=singleTop.applyAsInt(altPy);
                    int weight=packed>>>16;
                    if(packed!=0 && weight>=floor && weight>bestWeight) {
                        bestPy=altPy;
                        bestHan=(char)(packed&0xffff);
                        bestWeight=weight;
                    }
                }
                alt[i]=orig;
            }
        }

        if(bestHan==0) return items;
        String word=String.valueOf(bestHan);
        for(int i=0;i<items.length;i+=2) if(word.equals(items[i])) return items;
        int at=Math.min(4,Math.min(items.length,30));
        at-=at&1;
        String[] out=new String[Math.min(32,items.length+2)];
        System.arraycopy(items,0,out,0,at);
        out[at]=word;
        out[at+1]=bestPy;
        System.arraycopy(items,at,out,at+2,out.length-at-2);
        return out;
    }
}
