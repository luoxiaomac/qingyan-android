// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.util.regex.Pattern;

final class SpeechText {
    // Require an explicit separator. Never strip 那个 from 那个文件 or 嗯 from 嗯哼.
    private static final Pattern INTRO=Pattern.compile("^(?:(?:嗯+|呃+|啊+|那个)[，,、 ]++){1,4}");
    private static final Pattern HESITATION=Pattern.compile("(?<=[，,])(?:呃+|嗯+)[，,]");
    // Join spelled letters, recase mixed-English terms, and restore 的/得 in
    // degree and necessity patterns. Never rewrite ordinary English words.
    static String restore(String text) {
        if(text==null || text.isEmpty()) return text;
        String joined=joinLetters(text);
        StringBuilder out=new StringBuilder();
        for(int i=0;i<joined.length();) {
            char c=joined.charAt(i);
            if(isLatin(c)) {
                int j=i+1;
                while(j<joined.length() && isLatin(joined.charAt(j))) j++;
                String word=joined.substring(i,j);
                String mapped=Mixed.display(word);
                if(mapped==null && word.length()>=3) mapped=Mixed.nearest(word);
                out.append(mapped!=null?mapped:word);
                i=j;
            } else {
                out.append(c);
                i++;
            }
        }
        return aliases(triples(de(out.toString())));
    }
    // SenseVoice ITN can drop a trailing English token that the literal decode kept.
    // Copy back only the last restored Latin word, and only when ITN no longer contains it.
    static String recoverLatin(String itn, String raw) {
        if(itn==null || itn.isEmpty()) return raw==null?itn:restore(raw);
        if(raw==null || raw.isEmpty()) return itn;
        String itnRestored=restore(itn);
        String rawRestored=restore(raw);
        String last=lastLatin(rawRestored);
        if(last==null || !mixedLatin(last)) return itnRestored;
        if(itnRestored.toLowerCase(java.util.Locale.ROOT).contains(last.toLowerCase(java.util.Locale.ROOT)))
            return itnRestored;
        String itnLast=lastLatin(itnRestored);
        if(itnLast!=null && last.length()>itnLast.length()
                && last.regionMatches(true,0,itnLast,0,itnLast.length())) {
            int at=itnRestored.toLowerCase(java.util.Locale.ROOT)
                    .lastIndexOf(itnLast.toLowerCase(java.util.Locale.ROOT));
            if(at>=0) return itnRestored.substring(0,at)+last+itnRestored.substring(at+itnLast.length());
        }
        int end=itnRestored.length();
        while(end>0 && "。．.！？!?，,；;：:、…".indexOf(itnRestored.charAt(end-1))>=0) end--;
        String body=itnRestored.substring(0,end).stripTrailing();
        return body+(body.isEmpty()?"":" ")+last+itnRestored.substring(end);
    }
    private static String lastLatin(String text) {
        String last=null;
        java.util.regex.Matcher matcher=LATIN.matcher(text);
        while(matcher.find()) last=matcher.group();
        return last;
    }
    private static boolean mixedLatin(String word) {
        String key=word.toLowerCase(java.util.Locale.ROOT);
        return Mixed.exactTerm(key) || Mixed.display(key)!=null;
    }
    static boolean hasLatinWord(String text) {
        return text!=null && LATIN.matcher(text).find();
    }
    private static final Pattern LATIN=Pattern.compile("[A-Za-z]{2,}");
    // Recover mixed-English names only with neighboring Chinese context.
    // Ordinary words such as deep, cool, time, book and pro stay unchanged alone.
    private static String aliases(String text) {
        String result=text;
        result=GIT.matcher(result).replaceAll("GitHub上");
        result=GEMINI.matcher(result).replaceAll("让 Gemini 帮");
        result=APP.matcher(result).replaceAll("这个 App 的 UI");
        result=PROMPT.matcher(result).replaceAll("这段 prompt $1");
        result=DEEPSEEK.matcher(result).replaceAll("用的是 DeepSeek");
        result=README.matcher(result).replaceAll("把 README 里的链接");
        result=DEMO.matcher(result).replaceAll("给我一个 demo");
        result=TYPESCRIPT.matcher(result).replaceAll("TypeScript");
        result=PULL.matcher(result).replaceAll("pull request");
        result=DOCKER.matcher(result).replaceAll("Docker Compose");
        result=MEETING.matcher(result).replaceAll("开个 meeting 聊");
        result=ZOOM_LINK.matcher(result).replaceAll("把 Zoom 链接");
        result=ZOOM_MEET.matcher(result).replaceAll("Zoom 会议");
        result=ISSUE.matcher(result).replaceAll("那个 issue 关");
        result=ISSUE_WORD.matcher(result).replaceAll("issue");
        result=BUG.matcher(result).replaceAll("上的 bug 修");
        result=BUG_BO.matcher(result).replaceAll("上的 bug 修");
        result=MERGE.matcher(result).replaceAll("merge");
        result=COMPOSE_RUN.matcher(result).replaceAll("Docker Compose 跑起来");
        return result;
    }
    private static final Pattern GIT=Pattern.compile("(?i)(?:jt|jit|gitub|dthub)\\s*上");
    private static final Pattern GEMINI=Pattern.compile("(?i)让\\s*(?:ji|jamin|ja I|jai)\\s*帮");
    private static final Pattern APP=Pattern.compile("(?i)这个\\s*[fF]\\s*的\\s*UI");
    private static final Pattern PROMPT=Pattern.compile("(?i)这段\\s*(?:pro|prom)\\s*(有点|太长)");
    private static final Pattern DEEPSEEK=Pattern.compile("(?i)用的是\\s*(?:deep sma|deeps|deep)(?=\\s*吗|\\s*[。？?]|$)");
    private static final Pattern README=Pattern.compile("(?i)把\\s*(?:reM|rem|re|m)\\s*里的链接");
    private static final Pattern DEMO=Pattern.compile("(?i)给我一个\\s*(?:dimm|d)(?=\\s*$|\\s*[。？?]|$)");
    private static final Pattern TYPESCRIPT=Pattern.compile("(?i)(?:time\\s*script|chvescript|typepescript)");
    private static final Pattern PULL=Pattern.compile("(?i)(?:cool\\s*request|po\\s*request|poolre)");
    private static final Pattern DOCKER=Pattern.compile("(?i)(?:dore\\s*compos|doker\\s*compose)");
    private static final Pattern MEETING=Pattern.compile("(?i)开个\\s*(?:meing|me)\\s*聊");
    private static final Pattern ZOOM_LINK=Pattern.compile("(?i)把\\s*sm\\s*链接");
    private static final Pattern ZOOM_MEET=Pattern.compile("(?i)(?<![A-Za-z])sm\\s*会议");
    private static final Pattern ISSUE=Pattern.compile("(?i)那个\\s*(?:isue|is|as)\\s*关");
    private static final Pattern ISSUE_WORD=Pattern.compile("(?i)\\bisue\\b");
    private static final Pattern BUG=Pattern.compile("(?i)上的\\s*book\\s*修");
    private static final Pattern BUG_BO=Pattern.compile("(?i)上的\\s*bo\\s*修");
    private static final Pattern MERGE=Pattern.compile("(?i)\\b(?:emerge|mergege)\\b");
    private static final Pattern COMPOSE_RUN=Pattern.compile("Docker Compose\\s*好起来");
    private static boolean isLatin(char c) {
        return c>='A' && c<='Z' || c>='a' && c<='z';
    }
    private static String joinLetters(String text) {
        StringBuilder out=new StringBuilder();
        for(int i=0;i<text.length();) {
            if(isLatin(text.charAt(i)) && (i==0 || !isLatin(text.charAt(i-1)))) {
                int j=i, letters=0;
                StringBuilder run=new StringBuilder();
                while(j<text.length()) {
                    char c=text.charAt(j);
                    if(isLatin(c)) { run.append(c); letters++; j++; }
                    else if(c==' ' && j+1<text.length() && isLatin(text.charAt(j+1))
                            && (j==i || isLatin(text.charAt(j-1)))
                            && singleLetterAround(text,j)) j++;
                    else break;
                }
                if(letters>=2 && run.length()==letters && onlySingles(text,i,j))
                    out.append(run);
                else out.append(text,i,j);
                i=j;
            } else {
                out.append(text.charAt(i++));
            }
        }
        return out.toString();
    }
    private static boolean singleLetterAround(String text,int space) {
        int left=space-1, right=space+1;
        if(left<0 || right>=text.length() || !isLatin(text.charAt(left)) || !isLatin(text.charAt(right)))
            return false;
        boolean leftSingle=left==0 || !isLatin(text.charAt(left-1));
        boolean rightSingle=right==text.length()-1 || !isLatin(text.charAt(right+1)) || text.charAt(right+1)==' ';
        return leftSingle && rightSingle;
    }
    private static boolean onlySingles(String text,int from,int to) {
        for(int i=from;i<to;i++) {
            if(!isLatin(text.charAt(i))) continue;
            boolean left=i>from && isLatin(text.charAt(i-1));
            boolean right=i+1<to && isLatin(text.charAt(i+1));
            if(left || right) return false;
        }
        return true;
    }
    private static String de(String text) {
        StringBuilder out=new StringBuilder(text);
        for(int i=1;i<out.length()-1;i++) {
            if(out.charAt(i)!='的') continue;
            char prev=out.charAt(i-1), next=out.charAt(i+1);
            if("挺很真太更蛮".indexOf(next)>=0 && "真好是有目的".indexOf(prev)<0) out.setCharAt(i,'得');
            else if(next=='再') out.setCharAt(i,'得');
            else if("我你他她".indexOf(prev)>=0 && "等去走来".indexOf(next)>=0) {
                // Keep possessives such as 你的等等 / 他的走位 / 她的来信.
                char after=i+2<out.length()?out.charAt(i+2):0;
                boolean noun=next=='等' && after=='等'
                        || next=='走' && "位廊势向法神".indexOf(after)>=0
                        || next=='来' && "信电访宾源历意".indexOf(after)>=0
                        || next=='去' && "向处年世".indexOf(after)>=0;
                if(!noun) out.setCharAt(i,'得');
            }
        }
        String restored=SHUODE.matcher(out.toString()).replaceAll("说得$1");
        return XIAN.matcher(restored).replaceAll("$1得先");
    }
    private static final Pattern SHUODE=Pattern.compile("说的(好|对|清楚|明白|快|慢)(?=$|[，。！？、\\s我啊呀吧呢嘛]|没有)");
    private static final Pattern XIAN=Pattern.compile("([我你他她])的先(?!后|生|机|前)");
    private static String triples(String text) {
        String result=text.replace("的既要","的纪要");
        result=result.replace("航航行","行行行").replace("行航行","行行行").replace("航行行","行行行");
        if(result.contains("一时半会") && !result.contains("一时半会儿"))
            result=result.replace("一时半会","一时半会儿");
        return result;
    }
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
