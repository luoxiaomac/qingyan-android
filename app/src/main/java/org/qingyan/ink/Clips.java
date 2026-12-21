// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.util.ArrayList;
import java.util.regex.Pattern;

final class Clips {
    private static final Pattern SECRET=Pattern.compile(
            "验证码|校验码|动态码|安全码|密码|口令|密钥|\\b(?:otp|verification code|security code|passcode|password|api[_ -]?key|bearer)\\b",
            Pattern.CASE_INSENSITIVE);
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
