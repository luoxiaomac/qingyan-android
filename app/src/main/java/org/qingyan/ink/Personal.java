// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

// Main-thread owner. Buckets and slots are replaced, never mutated: a rollback or
// a background serialization snapshot can safely retain their old references.
final class Personal {
    private static final int CODES=1024, PAIRS=512, ALTERNATIVES=4, TRIALS=96;
    private static final Pattern KEY=Pattern.compile("[a-z]{2,32}|[2-9]{2,32}");
    private static final Pattern HAN=Pattern.compile("[一-鿿]{1,12}");
    private static final class Slot {
        final String word;
        final int count;
        Slot(String word,int count) { this.word=word; this.count=count; }
    }
    private static final class Table extends LinkedHashMap<String,Slot[]> {
        int count(String key,String word) {
            Slot[] group=get(key);
            if(group!=null) for(Slot s:group) if(s.word.equals(word)) return s.count;
            return 0;
        }

        // Newest first within one code. Only an actual selection refreshes age.
        void record(String key,String word,int count) {
            Slot[] old=remove(key);
            int size=old==null ? 0 : old.length;
            int same=-1;
            for(int i=0;i<size;i++) if(old[i].word.equals(word)) same=i;
            Slot[] next=new Slot[Math.min(ALTERNATIVES,size+(same<0?1:0))];
            next[0]=new Slot(word,count);
            for(int i=0,j=1;i<size && j<next.length;i++) if(i!=same) next[j++]=old[i];
            put(key,next);
        }

        // Return the best confirmed preference. A tie is not evidence.
        String best(String key) {
            Slot[] group=get(key);
            if(group==null) return "";
            int first=1,second=0;
            String word="";
            for(Slot s:group) {
                if(s.count>first) {
                    second=first; first=s.count; word=s.word;
                } else second=Math.max(second,s.count);
            }
            return first>second ? word : "";
        }
        boolean removeWords(Set<String> words) {
            boolean changed=false;
            java.util.Iterator<Map.Entry<String,Slot[]>> it=entrySet().iterator();
            while(it.hasNext()) {
                Map.Entry<String,Slot[]> e=it.next();
                if(e.getKey().startsWith(">") && words.contains(e.getKey().substring(1))) {
                    it.remove();
                    changed=true;
                    continue;
                }
                Slot[] slots=e.getValue();
                int keep=0;
                for(Slot slot:slots) if(!words.contains(slot.word)) keep++;
                if(keep==slots.length) continue;
                changed=true;
                if(keep==0) it.remove();
                else {
                    Slot[] next=new Slot[keep];
                    int j=0;
                    for(Slot slot:slots) if(!words.contains(slot.word)) next[j++]=slot;
                    e.setValue(next);
                }
            }
            return changed;
        }
    }
    // A one-off tap cannot displace any persistent preference or reach disk.
    private final Table trials=new Table();
    private final Table codes=new Table(), pairs=new Table();
    private final LinkedHashMap<String,String> pins=new LinkedHashMap<>();
    private final ArrayList<Runnable> rollback=new ArrayList<>(4);
    private boolean persistentEdit;
    boolean persistentEdit() { return persistentEdit; }
    boolean hasPairs() { return !pairs.isEmpty(); }

    Personal snapshot() {
        Personal copy=new Personal();
        copy.codes.putAll(codes);
        copy.pairs.putAll(pairs);
        copy.pins.putAll(pins);
        return copy;
    }

    synchronized void load(String data) {
        forgetUndo();
        codes.clear(); pairs.clear(); pins.clear(); trials.clear();
        if(data==null || data.isEmpty()) return;
        for(String line:data.split("\n")) {
            int space=line.indexOf(' ');
            if(space<=0 || space+2>=line.length()) continue;
            String key=line.substring(0,space), val=line.substring(space+1);
            boolean pair=key.startsWith(">");
            if(pair ? !HAN.matcher(key.substring(1)).matches() : !KEY.matcher(key).matches()) continue;
            if(val.startsWith("*:")) {
                if(!pair && HAN.matcher(val.substring(2)).matches()) pins.put(key,val.substring(2));
                continue;
            }
            int colon=val.indexOf(':');
            if(colon<0 && val.charAt(0)!='1' && val.charAt(0)!='2') continue;
            int count;
            try { count=Integer.parseInt(val.substring(0,colon<0?1:colon)); }
            catch(NumberFormatException invalid) { continue; }
            String word=val.substring(colon<0?1:colon+1);
            if(count<1 || count>99 || !HAN.matcher(word).matches()) continue;
            Table table=pair?pairs:codes;
            if(table.size()<(pair?PAIRS:CODES) || table.containsKey(key))
                table.record(key,word,Math.min(12,count));
        }
    }
    String save() {
        StringBuilder out=new StringBuilder();
        write(out,codes);
        write(out,pairs);
        pins.forEach((key,word)->out.append(key).append(" *:").append(word).append('\n'));
        return out.toString();
    }
    private static void write(StringBuilder out,Table table) {
        table.forEach((key,group)->{
            for(int i=group.length-1;i>=0;i--)
                out.append(key).append(' ').append(group[i].count).append(':').append(group[i].word).append('\n');
        });
    }

    private void remember(Table table,String key,String word,int limit,boolean immediate) {
        int count=table.count(key,word);
        if(immediate && count==0 && trials.count(key,word)==0) count=1;
        if(count==0) {
            if(trials.count(key,word)==0) {
                replace(trials,key,word,1,TRIALS);
                return;
            }
            Slot[] trial=trials.get(key);
            if(trial.length==1) trials.remove(key);
            else {
                Slot[] rest=new Slot[trial.length-1];
                int i=0;
                for(Slot slot:trial) if(!slot.word.equals(word)) rest[i++]=slot;
                trials.put(key,rest);
            }
            rollback.add(()->trials.put(key,trial));
            count=1;
        }
        persistentEdit=true;
        replace(table,key,word,Math.min(12,count+1),limit);
    }

    private void replace(Table table,String key,String word,int count,int limit) {
        Slot[] prior=table.get(key);
        String victim=prior==null && table.size()>=limit ? table.keySet().iterator().next() : null;
        Slot[] removed=victim==null?null:table.remove(victim);
        table.record(key,word,count);
        rollback.add(()->{
            if(prior==null) table.remove(key);
            else table.put(key,prior);
            if(victim!=null) table.put(victim,removed);
        });
    }
    boolean select(String keys,String word,String previous) {
        return select(keys,word,previous,0);
    }
    synchronized boolean select(String keys,String word,String previous,int prefixCount) {
        forgetUndo();
        persistentEdit=false;
        if(!KEY.matcher(keys).matches() || !HAN.matcher(word).matches() ||
                word.length()>(prefixCount>0?8:6)) return false;
        // Each locked prefix and the final tap must contribute one Han character.
        boolean spelled=prefixCount>0 && word.length()==prefixCount+1 && word.length()<=4;
        // Never let rare manual single-char taps hijack core single-char #1 choices (e.g. 得 over 的),
        // since space-confirmed #1 choices are not counted. Manual pin and contextual pairs still work.
        if(word.length()>=2) remember(codes,keys,word,CODES,spelled);
        if(previous!=null && previous.length()<=6 && HAN.matcher(previous).matches())
            remember(pairs,">"+previous,word,PAIRS,false);
        return true;
    }
    boolean pinned(String key,String word) { return word!=null && word.equals(pins.get(key)); }
    synchronized boolean pin(String key,String word) {
        if(key==null || word==null || !KEY.matcher(key).matches() || !HAN.matcher(word).matches()) return false;
        pins.put(key,word);
        return true;
    }
    synchronized void unpin(String key) { pins.remove(key); }
    // Explicit deletion is global for this exact text, including both ends of
    // a learned pair. A stale backspace must never reinstate deleted data.
    boolean forgetWord(String word) {
        return forgetWords(java.util.Collections.singleton(word));
    }
    synchronized boolean forgetWords(Set<String> words) {
        if(words.isEmpty()) return false;
        boolean changed=pins.values().removeIf(words::contains);
        changed|=trials.removeWords(words);
        changed|=codes.removeWords(words);
        changed|=pairs.removeWords(words);
        if(changed) forgetUndo();
        return changed;
    }
    String[] words() {
        LinkedHashSet<String> unique=new LinkedHashSet<>();
        pairs.forEach((key,group)->{
            unique.add(key.substring(1));
            for(Slot s:group) unique.add(s.word);
        });
        codes.forEach((key,group)->{
            for(int i=group.length-1;i>=0;i--) {
                unique.remove(group[i].word);
                unique.add(group[i].word);
            }
        });
        ArrayList<String> recent=new ArrayList<>(unique);
        java.util.Collections.reverse(recent);
        unique.clear();
        unique.addAll(pins.values());
        unique.addAll(recent);
        return unique.toArray(new String[0]);
    }
    boolean known(String word) {
        for(Slot[] group:trials.values()) for(Slot s:group) if(s.word.equals(word)) return true;
        if(trials.containsKey(">"+word) || pins.containsValue(word) || pairs.containsKey(">"+word)) return true;
        for(Slot[] group:codes.values()) for(Slot s:group) if(s.word.equals(word)) return true;
        for(Slot[] group:pairs.values()) for(Slot s:group) if(s.word.equals(word)) return true;
        return false;
    }
    void clearTrials() { trials.clear(); forgetUndo(); }
    void forgetUndo() { rollback.clear(); }
    synchronized boolean undo() {
        if(rollback.isEmpty()) return false;
        for(Runnable action:rollback) action.run();
        forgetUndo();
        return true;
    }
    synchronized String lookup(String key) {
        if(key.startsWith(">")) return pairs.best(key);
        String pin=pins.get(key);
        return pin!=null ? pin : codes.best(key);
    }
    String[] promote(String key,String[] items) { return promote(key,items,""); }

    private static boolean matchesExact(boolean digits,String key,String spelling) {
        if(spelling==null || spelling.isEmpty()) return false;
        int at=0;
        for(int j=0;j<spelling.length();j++) {
            char c=spelling.charAt(j);
            if(c==39) continue;
            if(c<'a' || c>'z' || at>=key.length() ||
                    key.charAt(at)!=(digits?"22233344455566677778889999".charAt(c-'a'):c)) return false;
            at++;
        }
        return at==key.length();
    }

    private static boolean matchesMixed(String key,String spelling) {
        if(spelling==null || spelling.isEmpty() || key.length()<2 || key.length()>32) return false;
        String[] parts=spelling.split("'");
        if(parts.length<2) return false;
        long positions=1L;
        for(String py:parts) {
            if(py.isEmpty() || positions==0) return false;
            long next=0L;
            char first=py.charAt(0);
            boolean digraph=py.length()>2 && py.charAt(1)=='h' &&
                    (first=='z' || first=='c' || first=='s');
            for(long bits=positions;bits!=0;bits&=bits-1) {
                int at=Long.numberOfTrailingZeros(bits);
                if(at>=key.length() || key.charAt(at)!=first) continue;
                next|=1L<<(at+1);
                if(digraph && at+1<key.length() && key.charAt(at+1)=='h') next|=1L<<(at+2);
                if(py.length()>1 && at+py.length()<=key.length() &&
                        key.regionMatches(at,py,0,py.length())) next|=1L<<(at+py.length());
            }
            positions=next;
        }
        return (positions&(1L<<key.length()))!=0;
    }

    private String paired(String before,String key,String[] items) {
        if(!hasPairs() || before.isEmpty() || key.isEmpty()) return "";
        boolean digits=key.charAt(0)>='2' && key.charAt(0)<='9';
        // Only allow mixed/initial pair promotion when the top candidate is not
        // already a complete full-pinyin match (prevents e.g. "pa" -> 怕 being hijacked by 平安).
        boolean allowMixed=!digits && key.length()>=2 && key.length()<=32 &&
                (items.length<2 || !matchesExact(false,key,items[1]));
        for(int start=0;start<before.length();start++) {
            String word=lookup(">"+before.substring(start));
            if(word.isEmpty()) continue;
            for(int i=0;i+1<items.length;i+=2) {
                if(!items[i].equals(word)) continue;
                if(matchesExact(digits,key,items[i+1]) ||
                        (allowMixed && matchesMixed(key,items[i+1]))) return word;
            }
        }
        return "";
    }

    String[] promote(String key,String[] items,String before) {
        String word=pins.get(key);
        if(word==null) word=paired(before,key,items);
        boolean fromCode=word.isEmpty();
        if(fromCode) word=codes.best(key);
        if(fromCode && word.length()==1) return items;
        if (word.isEmpty()) return items;
        // A weak preference can surface an obscure choice, but does not
        // displace a model winner from far down the list until confirmed again.
        int pos=0;
        while(pos<items.length && !items[pos].equals(word)) pos+=2;
        if(pos==0 && items.length!=0) return items;
        int target=0;
        if(fromCode && (pos>2 || (pos==2 && items.length==2))) {
            for(Slot slot:codes.get(key)) if(slot.word.equals(word) && slot.count==2) target=2;
        }
        boolean insert=pos==items.length;
        int size=insert ? Math.min(32,items.length+2) : items.length;
        String[] out=java.util.Arrays.copyOf(items,size);
        int shift=Math.min(pos,size-2)-target;
        if(shift>0) System.arraycopy(items,target,out,target+2,shift);
        out[target]=word;
        out[target+1]=insert ? "" : items[pos+1];
        return out;
    }
}
