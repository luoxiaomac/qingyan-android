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

    // Local phrase continuations, using only the word just typed here.
    private static final Map<String,String[]> PAIRS=new HashMap<>();
    static {
        for(String row:new String[]{
                "i am have will","you are can have","we can are will","they are have will",
                "he is was has","she is was has","it is was looks","my name friend first",
                "thank you","thanks for again so","so much good sorry","good morning night luck",
                "nice to work meeting","see you the if","how are do much","what is do are",
                "where is are do","when can will do","why not do is","who is are can",
                "can you I we","could you I we","would you like be","should be I we",
                "will be you do","do you not we","are you we going","did you not it",
                "have a to you","has been a to","am going not sorry","is a the it",
                "was a the just","be there able back","going to home out","want to a more",
                "need to a help","like to the a","love you it this","let me us know",
                "me know too a","know if what how","please send check let","send me it the",
                "looking forward for at","forward to","talk to about soon","get back to the",
                "for the your a","in the a my","on the my a","at the least home",
                "of the my a","to the be see","with you the me","from the my a",
                "a lot few good","this is week morning","that is was the","no problem worries thanks",
                "all the good right","right now away here","take care a the","happy birthday new to",
                "new year version one","next week time month","sounds good great like",
                "sorry for about I","not sure a yet","just wanted a got","feel free like better",
                "your help time message","very much good nice","well done I said","pull request",
                "source code","machine learning","artificial intelligence","open source the a"}) {
            String[] parts=row.split(" ");
            PAIRS.put(parts[0],Arrays.copyOfRange(parts,1,parts.length));
        }
    }

    String[] suggest(String typed,String previous) {
        if(previous.isEmpty()) return suggest(typed);
        String[] pair=PAIRS.get(previous.toLowerCase(Locale.ROOT));
        if(pair==null) return suggest(typed);
        String[] result=new String[3];
        int n=0;
        for(String word:pair) {
            if(word.length()<=typed.length() || !word.regionMatches(true,0,typed,0,typed.length())) continue;
            if(!typed.isEmpty() && Character.isUpperCase(typed.charAt(0)))
                word=typed.length()>1 && typed.equals(typed.toUpperCase(Locale.ROOT)) ?
                        word.toUpperCase(Locale.ROOT) : Character.toUpperCase(word.charAt(0))+word.substring(1);
            result[n++]=word;
        }
        if(n<3 && typed.length()>=2) {
            outer: for(String word:suggest(typed)) {
                for(int i=0;i<n;i++) if(result[i].equalsIgnoreCase(word)) continue outer;
                result[n++]=word;
                if(n==3) break;
            }
        }
        return Arrays.copyOf(result,n);
    }

    // Only on a prefix miss. Bound both the candidate scan and edit distance.
    private int nearby(String key) {
        String stem=key.substring(0,2);
        int pos=Arrays.binarySearch(keys,stem);
        int first=pos<0?~pos:pos, winner=-1;
        for(int i=first;i<keys.length && i<first+512 && keys[i].startsWith(stem);i++) {
            String w=keys[i];
            int delta=w.length()-key.length();
            if(Math.abs(delta)>1 || (winner>=0 && weights[i]<=weights[winner])) continue;
            int k=2;
            while(k<Math.min(w.length(),key.length()) && w.charAt(k)==key.charAt(k)) k++;
            if(delta==0 && !neighbors(key.charAt(k),w.charAt(k))) continue;
            int a=k+(delta>=0?1:0), b=k+(delta<=0?1:0);
            if(w.regionMatches(a,key,b,w.length()-a)) winner=i;
        }
        return winner;
    }

    private static boolean neighbors(char a,char b) {
        String layout="qwertyuiopasdfghjkl;zxcvbnm";
        int x=layout.indexOf(a),y=layout.indexOf(b);
        return x>=0 && y>=0 && Math.abs(x/10-y/10)<=1 && Math.abs(x%10-y%10)<=1;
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
            if(winner<0 && key.length()>=4 && (~pos==keys.length || !keys[~pos].startsWith(key)))
                winner=nearby(key);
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

    String exactWord(String raw) {
        if(raw==null || raw.length()<2) return null;
        int pos=Arrays.binarySearch(keys,raw.toLowerCase(Locale.ROOT));
        return pos>=0 ? words[pos] : null;
    }

    int exactWeight(String raw) {
        if(raw==null || raw.length()<2) return -1;
        int pos=Arrays.binarySearch(keys,raw.toLowerCase(Locale.ROOT));
        return pos>=0 ? weights[pos] : -1;
    }

    String prefixWord(String raw) {
        if(raw==null || raw.length()<4) return null;
        String key=raw.toLowerCase(Locale.ROOT);
        int pos=Arrays.binarySearch(keys,key);
        int start=pos<0 ? ~pos : pos;
        int best=-1, bestWeight=119;
        for(int i=start;i<keys.length && keys[i].startsWith(key);i++) {
            int len=keys[i].length();
            if(len>key.length() && len<=key.length()+6 && weights[i]>bestWeight) {
                bestWeight=weights[i];
                best=i;
            }
        }
        return best>=0 ? words[best] : null;
    }
}
