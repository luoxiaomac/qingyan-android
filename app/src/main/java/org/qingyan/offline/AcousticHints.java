// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.offline;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;

/** Worker-only. Reassemble a few whole English alternatives from the same CTC emissions or Paraformer slots.
 * The dictionary only validates spellings. Never search it for a nearest neighbour. */
final class AcousticHints {
    static final int FANOUT=6; // qy::fanout. Top 16 bits are the gap in hundredths.
    private final HashMap<String,String> words=new HashMap<>();
    private final HashSet<String> prefixes=new HashSet<>();
    private final String[] tokens;
    private final boolean bpe;
    private final HashSet<String> protectedWords=new HashSet<>();

    AcousticHints(String[] tokens,BufferedReader in) throws IOException {
        this(tokens,in,false);
    }
    AcousticHints(String[] tokens,BufferedReader in,boolean bpe) throws IOException {
        this.tokens=tokens;
        this.bpe=bpe;
        for(String line;(line=in.readLine())!=null;) {
            String[] columns=line.split("\t");
            if(columns.length>=2 && columns[0].equalsIgnoreCase(columns[1])) add(columns[1]);
        }
        add("Typeless"); // Also in the speech prompt.
    }
    // Recognized common words are never targets for speculative respelling.
    // They are not added to the search trie.
    void protect(BufferedReader in) throws IOException {
        for(String line;(line=in.readLine())!=null;) {
            int tab=line.indexOf('\t');
            if(tab>0)protectedWords.add(line.substring(0,tab).toLowerCase(Locale.ROOT));
        }
    }
    private void add(String name) {
        if(!letters(name) || name.length()>24)return;
        String key=name.toLowerCase(Locale.ROOT);
        words.put(key,name);
        for(int i=1;i<key.length();i++)prefixes.add(key.substring(0,i));
    }
    private static boolean letters(String s) {
        if(s.isEmpty())return false;
        for(int i=0;i<s.length();i++) {
            char c=s.charAt(i);
            if(!(c>='a' && c<='z' || c>='A' && c<='Z'))return false;
        }
        return true;
    }
    private String piece(int id) {
        if(id<=2 || id>=tokens.length || tokens[id]==null)return "";
        String s=tokens[id].trim();
        if(bpe && s.endsWith("@@"))s=s.substring(0,s.length()-2);
        return letters(s)?s.toLowerCase(Locale.ROOT):"";
    }
    private static boolean aligned(String a,String b) {
        if(a.length()==1)return b.startsWith(a);
        return b.startsWith(a.substring(0,2)) || b.endsWith(a.substring(a.length()-2))
                || b.charAt(0)==a.charAt(0) && b.charAt(b.length()-1)==a.charAt(a.length()-1);
    }
    private final class Search {
        final String original;
        final boolean acronym;
        // On longer BPE names, two runner-up fragments may jointly
        // support a word. Never widen the gap limit of an individual slot.
        int best=bpe?1101:601;
        String match;
        Search(String source) {
            original=source.toLowerCase(Locale.ROOT);
            acronym=source.length()==3 && source.equals(source.toUpperCase(Locale.ROOT));
        }
        void visit(int[] ids,int[] choices,int i,int end,String prefix,int edits,int cost,boolean runners) {
            if(cost>best)return;
            if(i==end) {
                if(cost>700 && (!runners || prefix.length()<5))return;
                boolean shortMatch=acronym || bpe && original.length()==3 && cost<=300
                        && edits==1 && prefix.startsWith(original.substring(0,2));
                if(edits==0 || prefix.length()<(shortMatch?3:4) || !words.containsKey(prefix)
                        || !aligned(original,prefix) || original.length()==1 && cost>140)return;
                if(cost<best)match=words.get(prefix);
                else if(!words.get(prefix).equals(match))match=null; // Ambiguous tie.
                best=cost;
                return;
            }
            if(!prefix.isEmpty() && !prefixes.contains(prefix))return;
            String main=piece(ids[i]);
            visit(ids,choices,i+1,end,prefix+main,edits,cost,runners);
            if(edits==2)return;
            for(int j=i*FANOUT;j<(i+1)*FANOUT;j++) {
                int alt=choices[j], gap=alt>>>16;
                if(cost+gap>best)break;
                String s=piece(alt&65535);
                if(bpe && !s.isEmpty() && tokens[alt&65535].endsWith("@@")!=(i+1<end))continue;
                if(!s.isEmpty() && !s.equals(main))visit(ids,choices,i+1,end,prefix+s,edits+1,cost+gap,
                        runners && j==i*FANOUT);
            }
        }
    }
    // A Chinese-looking pair needs two independent Latin emissions, not just a
    // phonetic resemblance. Admission of a resulting edit is checked again by the IME.
    private String pair(int[] choices,int i) {
        int start=i*FANOUT;
        String candidate=null;
        for(int a=start;a<start+FANOUT;a++) {
            int cost=choices[a]>>>16;
            if(cost>160)break;
            String left=piece(choices[a]&65535);
            if(left.isEmpty())continue;
            for(int b=start+FANOUT;b<start+2*FANOUT;b++) {
                if(cost+(choices[b]>>>16)>=500)break;
                String right=piece(choices[b]&65535);
                if(right.length()<2 || left.length()+right.length()<5)continue;
                String word=words.get(left+right);
                if(word==null)continue;
                if(candidate!=null && !word.equals(candidate))return null;
                candidate=word;
            }
        }
        return candidate;
    }
    private static boolean han(String s) {
        return s!=null && s.length()==1 && s.charAt(0)>='一' && s.charAt(0)<='鿿';
    }
    String collect(int[] ids,int[] choices) {
        if(choices==null || ids.length>512 || choices.length<ids.length*FANOUT)return "";
        StringBuilder out=new StringBuilder();
        boolean latin=false, unresolved=false;
        for(int i=0;i<ids.length;) {
            if(piece(ids[i]).isEmpty()){i++;continue;}
            latin=true;
            int start=i;
            StringBuilder source=new StringBuilder(bpe?piece(ids[i]):tokens[ids[i]].trim());
            i++;
            while(i<ids.length && !piece(ids[i]).isEmpty() &&
                    (bpe?tokens[ids[i-1]].endsWith("@@"):!tokens[ids[i]].startsWith(" "))) {
                source.append(bpe?piece(ids[i]):tokens[ids[i]]);
                i++;
            }
            if(bpe && tokens[ids[i-1]].endsWith("@@"))continue;
            if(i-start>12 || source.length()>24)continue;
            Search search=new Search(source.toString());
            if(words.containsKey(search.original) || protectedWords.contains(search.original))continue;
            if(bpe && i-start<2)continue;
            search.visit(ids,choices,start,i,"",0,0,true);
            // A partial list can anchor the editor on one name and prevent it
            // correcting the other. Leave competing unknown BPE words to context.
            if(bpe && search.match==null && source.length()>=3)unresolved=true;
            if(search.match!=null) {
                if(out.length()+source.length()+search.match.length()+2>120)break;
                if(out.length()>0)out.append('；');
                out.append(source).append('≈').append(search.match);
            }
        }
        if(unresolved)return "";
        if(!bpe && !latin) {
            for(int i=0;i+1<ids.length;i++) {
                String a=tokens[ids[i]], b=tokens[ids[i+1]];
                if(!han(a) || !han(b))continue;
                String word=pair(choices,i);
                if(word==null)continue;
                if(out.length()>0)return "";
                out.append(a).append(b).append('≈').append(word);
            }
        }
        return out.toString();
    }
}
