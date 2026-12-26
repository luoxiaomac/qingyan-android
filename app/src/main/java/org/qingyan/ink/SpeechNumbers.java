// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Numeric notation for DeepSeek dictation only. Keep the original transcript for undo. */
final class SpeechNumbers {
    static final String PROMPT = "\n明确数值优先用阿拉伯数字，如37.5度、2026年3月8日、8点05分、12.5%、3件。"
            + "照抄已规整的数值、单位、正负号、精度、编号前导零和先后顺序。星期、专名、成语、概数和口语如一点点、一会儿仍用汉字。";
    private static final String DIGITS = "零〇一二两三四五六七八九0-9";
    private static final Pattern VALUE = Pattern.compile(
            "三年五载|三天两头|三人行|(百分之)?([" + DIGITS + "十百千]++)(?:([点.])([" + DIGITS + "十]++))?");
    private static final Pattern UNIT = Pattern.compile(
            "季度|小时|分钟|毫秒|摄氏度|公里|公斤|厘米|毫米|毫升|英寸|美元|欧元|人民币"
            + "|[年月日号周天秒度元块毛角万亿倍折岁米斤克升键个份笔次件台张瓶杯箱套本人家层页单条只辆票名种款位间支行包场所部双]");
    private static final Pattern CLOCK = Pattern.compile("凌晨|早上|上午|中午|下午|傍晚|晚上|今晚|明早|明晚");
    private static final Pattern SEQUENCE = Pattern.compile("(?:编号|订单号|尾号|电话|号码|验证码|邮编|工号)[是为 ]?$");
    private static final Pattern READ_OUT = Pattern.compile("[零〇一二三四五六七八九0-9]{4,}");
    private static final Pattern NUMBER = Pattern.compile("[负+\\-]?[0-9]++(?:\\.[0-9]++)*[%万亿]?");

    // Losing a percent sign, a minus sign or a magnitude is a change of value too.
    static String checked(String draft,String reply,String context,String clues) {
        String clean=SpeechText.sanitizePolished(draft,reply,context,clues);
        Matcher a=NUMBER.matcher(draft), b=NUMBER.matcher(clean);
        while(a.find()) if(!b.find() || !a.group().equals(b.group())) return draft;
        return b.find() ? draft : clean;
    }

    static String format(String raw) {
        Matcher m=VALUE.matcher(raw);
        StringBuffer out=new StringBuffer();
        while(m.find()) {
            int start=m.start(), end=m.end();
            String whole=m.group(2), fraction=m.group(4);
            if(whole==null) continue;
            boolean percent=m.group(1)!=null;
            if(!percent && (raw.startsWith("周",start-1) || raw.startsWith("几",start-1)
                    || raw.startsWith("星期",start-2) || raw.startsWith("礼拜",start-2))) continue;
            boolean time=CLOCK.matcher(raw).region(Math.max(0,start-2),start).matches();
            boolean hour=raw.startsWith("点",end) && !raw.startsWith("点点",end);
            boolean unit=UNIT.matcher(raw).region(end,raw.length()).lookingAt();
            boolean year=raw.startsWith("年",end);
            boolean alone=start==0 && (end==raw.length() || end==raw.length()-1 && "。！？".indexOf(raw.charAt(end))>=0);
            boolean code=SEQUENCE.matcher(raw).region(Math.max(0,start-4),start).find()
                    || READ_OUT.matcher(whole).matches() && (whole.contains("零") || whole.contains("〇"));
            if(!percent && fraction==null && !unit && !alone && !hour && !code && !raw.startsWith("第",start-1)) continue;
            // 一 is often an article or part of a phrase (一个人、一点也不、一年四季).
            if(whole.equals("一") && fraction==null && !percent && !alone && !code) {
                boolean date=raw.startsWith("月",end) || raw.startsWith("号",end)
                        || raw.startsWith("日",end) && raw.startsWith("月",start-1);
                if(!date && !raw.startsWith("万",end) && !raw.startsWith("亿",end)
                        && !(hour && (raw.startsWith("点半",end) || time))) continue;
            }
            String value=integer(whole,code || (year || alone) && READ_OUT.matcher(whole).matches());
            if(value==null) continue;
            if(fraction!=null) {
                boolean quarter=raw.startsWith("刻",end) && (fraction.equals("一") || fraction.equals("三"));
                boolean clock=!percent && m.group(3).equals("点")
                        && (quarter || raw.startsWith("分",end) || fraction.contains("十") || time && !unit);
                String tail=quarter && clock ? fraction : integer(fraction,true);
                if(tail==null || !clock && fraction.contains("十")) continue;
                value+=(clock ? "点" : ".")+tail;
            }
            if(percent) value+="%";
            m.appendReplacement(out,value);
        }
        return m.appendTail(out).toString();
    }

    private static int digit(char c) {
        return c>='0' && c<='9' ? c-'0' : "零一二三四五六七八九".indexOf(c=='〇'?'零':c=='两'?'二':c);
    }

    // Explicit units must descend. Do not guess omitted places in 两千八 or ranges like 两三天.
    private static String integer(String s,boolean sequence) {
        if(s.indexOf('十')<0 && s.indexOf('百')<0 && s.indexOf('千')<0) {
            StringBuilder out=new StringBuilder();
            for(int i=0;i<s.length();i++) {
                if(!sequence && s.length()>1 && s.charAt(i)>'9') return null;
                out.append(digit(s.charAt(i)));
            }
            return out.toString();
        }
        int total=0, previous=10000, digit=-1;
        boolean zero=false;
        for(int i=0;i<s.length();i++) {
            char c=s.charAt(i);
            int unit=c=='十'?10:c=='百'?100:c=='千'?1000:0;
            if(unit==0) {
                if(digit>=0) return null;
                digit=digit(c);
                if(digit==0) { zero=true; digit=-1; }
            } else {
                if(unit>=previous || (digit<0 && !(i==0 && unit==10))) return null;
                total+=Math.max(1,digit)*unit;
                previous=unit;
                digit=-1;
                zero=false;
            }
        }
        if(previous>10 && digit>=0 && !zero || zero && digit<0) return null;
        return Integer.toString(total+Math.max(0,digit));
    }
}
