// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.util.LinkedHashSet;
import java.util.regex.Pattern;

/** No inferred terms. Both Tencent transports must send the same validated hints. */
final class Hotwords {
    private static final Pattern VALID=Pattern.compile("[\\p{L}0-9 ._-]{1,10}");

    // Offline hints never share storage or fallback with the cloud provider.
    static String offline(String input) {
        LinkedHashSet<String> words=new LinkedHashSet<>();
        for(String item:input.split("[,，、\r\n]+")) {
            String w=item.trim();
            if(w.isEmpty() || w.equals("轻言输入法"))continue;
            if(!w.matches("[一-鿿]{3,10}") || (words.size()>=20 && !words.contains(w)))
                throw new IllegalArgumentException("最多 20 个词，每个 3–10 个汉字");
            words.add(w);
        }
        return String.join(",",words);
    }

    static String normalize(String input,boolean strict) {
        LinkedHashSet<String> words=new LinkedHashSet<>();
        for(String part:input.split("[,，\\r\\n]+")) {
            String word=part.replaceAll("[\\p{Z}\\s]+"," ").trim()
                    .replaceFirst("[|｜] *[0-9]+$","").replace("|","").replace("｜","").trim();
            if(word.isEmpty() || words.contains(word)) continue;
            if(words.size()>=20 || !VALID.matcher(word).matches()) {
                if(strict) throw new IllegalArgumentException("最多 20 个热词，每个不超过 10 字，请使用文字、数字或 . _ -");
                continue;
            }
            words.add(word);
        }
        return String.join(",",words);
    }

    static String tencent(String normalized) {
        return normalized.isEmpty()?"":normalized.replace(",","|5,")+"|5";
    }
}
