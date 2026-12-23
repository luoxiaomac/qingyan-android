// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.util.ArrayList;
import java.util.regex.Pattern;

final class Clips {
    private static final Pattern SECRET=Pattern.compile(
            "验证码|校验码|动态码|安全码|密码|口令|密钥|\\b(?:otp|verification code|security code|passcode|password|api[_ -]?key|bearer)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern LINE_BREAKS=Pattern.compile("[\\p{Cc}\\p{Zl}\\p{Zp} ]+");
    static String preview(String source) {
        return LINE_BREAKS.matcher(source).replaceAll(" ").trim();
    }
    static boolean isSecret(CharSequence value) {
        return value!=null && SECRET.matcher(value).find();
    }
    static final class Hint {
        final String[] labels,values;
        Hint(String category,String part,String full) {
            if(part.equals(full)) {
                labels=new String[]{"粘贴"+category};
                values=new String[]{part};
            } else {
                labels=new String[]{"仅粘贴"+category,"粘贴全文"};
                values=new String[]{part,full};
            }
        }
    }
    private static final Pattern LINK=Pattern.compile("https?://[^\\s<>，。！？、；（）【】]+",Pattern.CASE_INSENSITIVE);
    private static final Pattern PHONE=Pattern.compile("(?<![a-zA-Z0-9])1[3-9][0-9]{9}(?![a-zA-Z0-9])");
    private static final Pattern TRACK=Pattern.compile("(?:快递|运单|物流|单号)[号单：: ]{0,6}([A-Z0-9]{8,24})(?![A-Z0-9])|(?<![A-Z0-9])((?:SF|YT|JD|ZTO)[0-9]{10,18})(?![A-Z0-9])",Pattern.CASE_INSENSITIVE);
    static Hint hint(CharSequence value) {
        if(value==null || value.length()>1024 || SECRET.matcher(value).find() || CodeHint.find(value)!=null) return null;
        String full=value.toString().trim();
        java.util.regex.Matcher m=LINK.matcher(full);
        if(m.find()) {
            String part=m.group().replaceFirst("[.,;!]+$","");
            return m.find() || part.contains("@") ? null : new Hint("链接",part,full);
        }
        m=TRACK.matcher(full);
        if(m.find()) {
            String part=m.group(1)!=null ? m.group(1):m.group(2);
            return m.find()?null:new Hint("单号",part,full);
        }
        m=PHONE.matcher(full);
        if(!m.find()) return null;
        String part=m.group();
        return m.find()?null:new Hint("手机号",part,full);
    }
    private final ArrayList<String> items=new ArrayList<>();
    private int pins;
    boolean pinned(String item) { int i=items.indexOf(item); return i>=0 && i<pins; }
    void remove(String item) { if(pinned(item)) pins--; items.remove(item); }
    void pin(String item) {
        if(!items.contains(item)) return;
        boolean undo=pinned(item);
        remove(item);
        if(undo) items.add(pins,item);
        else { items.add(0,item); pins++; }
    }
    void add(CharSequence value) {
        if(value==null || value.length()>1024 || SECRET.matcher(value).find()) return;
        String text=value.toString();
        if(text.trim().isEmpty() || CodeHint.find(text)!=null) return;
        if(pinned(text)) return;
        items.remove(text);
        items.add(pins,text);
        if(items.size()>12) items.remove(12);
    }
    String[] list() { return items.toArray(new String[0]); }
    void clear() { items.clear(); pins=0; }
}
