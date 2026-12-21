// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

final class ErrorText {
    static String clean(String message) {
        String text=message.replaceAll("[\\p{Cntrl}\\p{Cf}\\s]+"," ").trim()
            .replaceAll("(?i)https?://\\S+","[链接]")
            .replaceAll("(?i)(bearer +|(?:api[_ -]?key|token) *[=:] *|sk-|AIza)[^\\s,;]+","***")
            .replaceAll("[A-Za-z0-9_+/=-]{28,}","***");
        return text.codePointCount(0,text.length())<=96 ? text :
            text.substring(0,text.offsetByCodePoints(0,95))+"…";
    }
}
