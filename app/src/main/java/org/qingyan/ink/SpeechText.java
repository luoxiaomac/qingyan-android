// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.util.regex.Pattern;

final class SpeechText {
    // Require an explicit separator. Never strip 那个 from 那个文件 or 嗯 from 嗯哼.
    private static final Pattern INTRO=Pattern.compile("^(?:(?:嗯+|呃+|啊+|那个)[，,、 ]++){1,4}");
    private static final Pattern HESITATION=Pattern.compile("(?<=[，,])(?:呃+|嗯+)[，,]");
    static String clean(String text) {
        String result=HESITATION.matcher(INTRO.matcher(text).replaceFirst("")).replaceAll("");
        if(result.length()<2 || !Character.isLetterOrDigit(result.codePointAt(0))) return text;
        return result;
    }
    // Approx. 80 ms per level update. Keep only stable, unrevised Han boundaries.
    static final class Pauses {
        private final String[] cuts=new String[12];
        private int used,active,quiet;
        private String last="";
        void meter(int peak,String partial) {
            if(used==cuts.length) return;
            if(peak>=900) { active=Math.min(2,active+1); quiet=0; return; }
            if(active<2 || peak>360 || partial.length()<4 || partial.length()>512) {
                quiet=0;
                return;
            }
            if(!partial.equals(last)) { last=partial; quiet=0; }
            if(++quiet<10) return;
            if(used==0 || partial.length()>=cuts[used-1].length()+2) cuts[used++]=partial;
            quiet=active=0;
        }
        private static boolean han(char c) { return c>=0x4e00 && c<=0x9fff; }
        String format(String result) {
            for(int i=used-1;i>=0;i--) {
                int n=cuts[i].length();
                if(result.length()>=n+2 && result.startsWith(cuts[i]) &&
                        han(result.charAt(n-1)) && han(result.charAt(n)) && han(result.charAt(n+1)))
                    result=cuts[i]+"，"+result.substring(n);
            }
            return result;
        }
    }

    // Remove only ASR sentence endings. Preserve internal punctuation, spaces
    // and line breaks, and never turn a punctuation-only result into a deletion.
    static String trimEnding(String text) {
        int end=text.length();
        while(end>0 && Character.isWhitespace(text.charAt(end-1))) end--;
        int cut=end;
        while(cut>0 && "。．.！？!?，,；;：:、…".indexOf(text.charAt(cut-1))>=0) cut--;
        if(cut==end || cut==0 || text.substring(0,cut).trim().isEmpty()) return text;
        return text.substring(0,cut)+text.substring(end);
    }
    static String punctuate(String text) {
        if(text.isEmpty()) return text;
        int last=text.codePointBefore(text.length());
        if(!Character.isLetterOrDigit(last) || text.codePoints().noneMatch(c->c>=0x4e00 && c<=0x9fff)) return text;
        return text+("吗呢么".indexOf(last)>=0 || text.endsWith("好不好")?"？":"。");
    }
    static String cycle(String text) {
        if(text.isEmpty()) return text;
        String endings="。？！，";
        int last=endings.indexOf(text.charAt(text.length()-1));
        if(last<0) last=".?!,".indexOf(text.charAt(text.length()-1));
        if(last<0) return text+"。";
        return text.substring(0,text.length()-1)+(last==3?"":endings.substring(last+1,last+2));
    }
}
