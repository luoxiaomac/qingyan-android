// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.io.*;
import java.util.*;

final class English {
    static String completion(String word,boolean enabled,CharSequence after) {
        // Only append at the end. Never split URLs, punctuation or the next word.
        return enabled && after!=null && after.length()==0 && !word.isEmpty()
                && Character.isLetter(word.charAt(word.length()-1)) ? word+" " : word;
    }
    private final String[] keys, words;
    private final int[] weights;
    private final Map<String,String> contractions=new HashMap<>();

    static void rows(InputStream stream, int columns, java.util.function.Consumer<String[]> add) throws IOException {
        try(BufferedReader reader=new BufferedReader(new InputStreamReader(stream,"UTF-8"))) {
            for(String line;(line=reader.readLine())!=null;) {
                if(line.isEmpty() || line.startsWith("#")) continue;
                String[] fields=line.split("\t");
                if(fields.length!=columns) throw new IOException("Invalid English table");
                add.accept(fields);
            }
        }
    }

    English(InputStream vocabulary, InputStream shortcuts) throws IOException {
        try(InputStream extra=shortcuts) {
            ArrayList<String[]> entries=new ArrayList<>();
            rows(vocabulary,2,entries::add);
            keys=new String[entries.size()];
            words=new String[keys.length];
            weights=new int[keys.length];
            for(int i=0;i<keys.length;i++) {
                String[] row=entries.get(i);
                words[i]=row[0];
                keys[i]=words[i].toLowerCase(Locale.ROOT);
                if(i>0 && keys[i-1].compareTo(keys[i])>=0) throw new IOException("Unsorted English table");
                weights[i]=Integer.parseInt(row[1]);
            }
            rows(extra,2,row->contractions.put(row[0],row[1]));
        }
    }

    // Binary search and a bounded top three. Never replace text on space.
    String[] suggest(String typed) {
        String key=typed.toLowerCase(Locale.ROOT);
        if(key.length()<2) return new String[0];
        boolean upper=Character.isUpperCase(typed.charAt(0));
        boolean caps=upper && typed.equals(typed.toUpperCase(Locale.ROOT));
        String[] best=new String[3];
        int[] scores=new int[3];
        int count=0;
        String shortcut=contractions.get(key);
        if(shortcut!=null) {
            best[0]=shortcut;
            scores[0]=300;
            count++;
        }
        int pos=Arrays.binarySearch(keys,key);
        // Suggest a transposed word only on a miss. Never change a valid word.
        if(pos<0 && shortcut==null && key.length()>=3 && key.length()<=24) {
            char[] letters=key.toCharArray();
            int winner=-1;
            for(int i=1;i<letters.length;i++) {
                char a=letters[i-1],b=letters[i];
                if(a==b) continue;
                letters[i-1]=b; letters[i]=a;
                int at=Arrays.binarySearch(keys,new String(letters));
                letters[i-1]=a; letters[i]=b;
                if(at>=0 && (winner<0 || weights[at]>weights[winner])) winner=at;
            }
            if(winner>=0) {
                String word=words[winner];
                if(caps) word=word.toUpperCase(Locale.ROOT);
                else if(upper) word=Character.toUpperCase(word.charAt(0))+word.substring(1);
                best[0]=word;
                scores[0]=260;
                count++;
            }
        }
        for(int i=pos<0?~pos:pos;i<keys.length && keys[i].startsWith(key);i++) {
            boolean exact=keys[i].equals(key);
            if(exact && (words[i].equals(typed) || caps)) continue;
            int score=exact?280:weights[i];
            if(score<=scores[2] || words[i].equals(shortcut)) continue;
            String word=words[i];
            if(caps) word=word.toUpperCase(Locale.ROOT);
            else if(upper) word=Character.toUpperCase(word.charAt(0))+word.substring(1);
            if(typed.equals(word)) continue;
            int j=2;
            while(j>0 && score>scores[j-1]) {
                best[j]=best[j-1]; scores[j]=scores[j-1]; j--;
            }
            best[j]=word; scores[j]=score;
            if(count<3) count++;
        }
        if(upper && shortcut!=null) best[0]=caps?shortcut.toUpperCase(Locale.ROOT):
                Character.toUpperCase(shortcut.charAt(0))+shortcut.substring(1);
        return Arrays.copyOf(best,count);
    }
}
