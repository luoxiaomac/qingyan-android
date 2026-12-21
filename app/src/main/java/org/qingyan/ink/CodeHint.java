// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.util.regex.*;

final class CodeHint {
    private static final Pattern MARK=Pattern.compile("验证码|校验码|动态码|动态密码|安全码|确认码|\\b(?:otp|verification code|security code|login code|passcode)\\b",Pattern.CASE_INSENSITIVE);
    private static final Pattern CODE=Pattern.compile("(?<![a-zA-Z0-9])([0-9]{4,6})(?![a-zA-Z0-9])");
    static String find(CharSequence text) {
        if(text==null || text.length()>400) return null;
        String s=text.toString().trim();
        if(s.matches("[0-9]{4,6}")) return s;
        Matcher mark=MARK.matcher(s);
        if(!mark.find()) return null;
        Matcher m=CODE.matcher(s.substring(0,mark.start())+" "+s.substring(mark.end()));
        String found=null;
        while(m.find()) {
            if(found!=null) return null;
            found=m.group(1);
        }
        return found;
    }
}
