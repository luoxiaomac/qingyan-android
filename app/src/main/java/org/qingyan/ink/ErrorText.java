// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

final class ErrorText {
    static final String DEBT="API 账户欠费或余额不足，请充值后重试";
    static final String QUOTA="API 额度已用完，请检查配额或稍后重试";

    // Never attach provider responses, credentials or transcripts to speech exceptions.
    static String account(int status,String detail) {
        String s=detail.toLowerCase(java.util.Locale.ROOT).replaceAll("[ _-]+","");
        if(s.contains("欠费") || s.contains("余额不足") || s.contains("insufficientbalance")
                || s.contains("balanceinsufficient") || s.contains("insufficientcredits")
                || s.contains("accountarrears") || s.contains("paymentrequired")
                || s.contains("failedoperation.serviceisolate")) return DEBT;
        if(s.contains("insufficientquota") || s.contains("额度已用完") || s.contains("资源包已耗尽")
                || s.contains("billinghardlimitreached")) return QUOTA;
        return status==402 ? DEBT : null;
    }
    static final class AccountError extends java.io.IOException {
        AccountError(String message) { super(message); }
    }
    static java.io.IOException speechError(String provider,String detail) {
        String hint=account(0,detail);
        return hint==null ? new java.io.IOException() : new AccountError(provider+" · "+hint);
    }
    static java.io.IOException tencent(int code,String message) {
        return speechError("腾讯云",code==4005?"欠费":message);
    }
    static String hint(Throwable error) {
        for(int depth=0;error!=null && depth<6;depth++,error=error.getCause())
            if(error instanceof AccountError) return error.getMessage();
        return null;
    }

    static String clean(String message) {
        String text=message.replaceAll("[\\p{Cntrl}\\p{Cf}\\s]+"," ").trim()
            .replaceAll("(?i)https?://\\S+","[链接]")
            .replaceAll("(?i)(bearer +|(?:api[_ -]?key|token) *[=:] *|sk-|AIza)[^\\s,;]+","***")
            .replaceAll("[A-Za-z0-9_+/=-]{28,}","***");
        return text.codePointCount(0,text.length())<=96 ? text :
            text.substring(0,text.offsetByCodePoints(0,95))+"…";
    }
}
