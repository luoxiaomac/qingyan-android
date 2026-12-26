// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.util.ArrayDeque;

// Keep every original key until the whole composition is sent to the editor.
// A selection consumes an explicit key span, never an inferred character count.
final class Composition {
    static final int LIMIT = 128;
    private final StringBuilder keys = new StringBuilder(LIMIT);
    private final StringBuilder edges=new StringBuilder(LIMIT);
    private final int[] deltas=new int[LIMIT];
    String hints() { return edges.toString(); }
    int[] deltas() { return java.util.Arrays.copyOf(deltas,keys.length()); }
    private final ArrayDeque<Selection> history = new ArrayDeque<>();
    final Readings readings = new Readings();
    private final Revision revision = new Revision();
    private Session.Page current;
    private String[] latest;
    private int start, caret;
    private String context="";
    private String fixed = "";
    private static final class Selection {
        final int start;
        final String text, pin, original;
        String context;
        String expected, spelling, consumed;
        Selection(int start,String original,String text,String pin,String context) {
            this.context=context;
            this.start=start;
            this.original=original;
            this.text=text;
            this.pin=pin;
        }
    }
    int length() { return keys.length(); }
    int cursor() { return caret-start; }
    boolean moving() { return caret!=length(); }
    boolean move(int delta) {
        int next=Math.max(start,Math.min(length(),caret+delta));
        if(next==caret) return false;
        caret=next;
        current=null;
        return true;
    }
    private void edited() {
        current=null;
        latest=null;
        if(moving()) readings.restore(null);
    }
    boolean append(char key) { return append(key,(char)0,0); }
    boolean append(char key,char adjacent) { return append(key,adjacent,0); }
    boolean append(char key,char adjacent,int deltaMs) {
        if(keys.length()>=LIMIT) return false;
        if(key==39 && (caret==start || keys.charAt(caret-1)==39 ||
                (moving() && keys.charAt(caret)==39))) return false;
        edited();
        int len=keys.length();
        if(caret<len) System.arraycopy(deltas,caret,deltas,caret+1,len-caret);
        deltas[caret]=deltaMs;
        edges.insert(caret,adjacent);
        keys.insert(caret++,key);
        return true;
    }
    void clearSeed() {
        context="";
        for(Selection pick:history) pick.context="";
    }
    void seed(String previous) {
        if(length()==0) context=previous;
    }
    String all() { return keys.toString(); }
    String tail() { return keys.substring(start); }
    int prefixCount() { return history.size(); }
    String fixed() { return fixed; }

    // Pins apply to the remaining digits. Rebuild their absolute prefix before
    // clearing a segmented composition, without pinning an unselected suffix.
    String reselectPin() {
        String tailPin=readings.pin();
        if(history.isEmpty()) return tailPin;
        StringBuilder prefix=new StringBuilder();
        int pinnedEnd=0;
        for(Selection pick:history) {
            if(prefix.length()>0) prefix.append((char)39);
            prefix.append(pick.consumed);
            if(pick.pin!=null) pinnedEnd=prefix.length();
        }
        if(tailPin!=null) return prefix.append((char)39).append(tailPin).toString();
        return pinnedEnd==0 ? null : prefix.substring(0,pinnedEnd);
    }
    boolean canSegment() { return !revision.active() && length()>start; }
    String drawerPrefix() { return revision.active() ? revision.prefixText() : ""; }
    boolean canBrowseDrawer() {
        return canSegment() || (revision.active() && !revision.tailKeys(tail()).isEmpty());
    }
    Session.Page drawerPage(Session session,int offset,String sound) {
        if(canSegment()) return page(session,offset,sound);
        if(revision.active() && !revision.tailKeys(tail()).isEmpty()) return current=session.page(offset,sound);
        return null;
    }
    boolean validRevisedTail(Session.Page page,int index) {
        if(!revision.active() || page==null || page!=current || index<0 || index>=page.count()
                || page.length(index)<=0) return false;
        String rem=revision.tailKeys(tail());
        return !rem.isEmpty() && page.length(index)<=rem.length();
    }
    boolean lockRevisedTail(Session.Page page,int index) {
        if(!validRevisedTail(page,index)) return false;
        String rem=revision.tailKeys(tail());
        if(page.length(index)>=rem.length()) return false;
        readings.consume(page.spelling(index));
        revision.extend(tail(),page.word(index),page.spelling(index),page.length(index));
        current=null;
        return true;
    }
    String[] refine(String[] pairs) {
        readings.present(pairs);
        return latest=revision.decorate(pairs);
    }
    String[] update(boolean nine, Session session) {
        current=null;
        latest=revision.update(nine,tail(),session,readings,context);
        // Keep the visible continuation of a manually selected prefix if the
        // remaining keys independently yield the exact same text and reading.
        Selection pick=history.peekLast();
        if(nine && pick!=null && pick.original.contentEquals(keys) && pick.expected!=null && !revision.active()) {
            for(int i=0;i<latest.length;i+=2) {
                if(!pick.expected.equals(latest[i]) || !pick.spelling.equals(latest[i+1])) continue;
                System.arraycopy(latest,0,latest,2,i);
                latest[0]=pick.expected;
                latest[1]=pick.spelling;
                break;
            }
        }
        return latest;
    }
    void replace(boolean nine,String[] choices,int pos,String ch,String py) {
        revision.replace(nine,tail(),choices,pos,ch,py);
        current=null;
    }
    Session.Page page(Session session,int offset) {
        return page(session,offset,null);
    }
    Session.Page page(Session session,int offset,String sound) {
        return current=canSegment() ? session.page(offset,sound) : null;
    }
    boolean valid(Session.Page page,int index) {
        return page!=null && page==current && index>=0 && index<page.count()
                && page.length(index)>0 && start+page.length(index)<=length();
    }
    boolean lock(Session.Page page,int index) {
        if(!valid(page,index) || start+page.length(index)==length()) return false;
        Selection pick=new Selection(start,all(),fixed,readings.pin(),context);
        String word=page.word(index), prefix=page.spelling(index)+"'";
        if(latest!=null) for(int i=0;i<latest.length;i+=2) {
            if(latest[i].startsWith(word) && latest[i+1].startsWith(prefix)) {
                pick.expected=latest[i].substring(word.length());
                pick.spelling=latest[i+1].substring(prefix.length());
                break;
            }
        }
        pick.consumed=page.spelling(index);
        history.addLast(pick);
        readings.consume(page.spelling(index));
        start+=page.length(index);
        fixed+=word;
        context=keys.charAt(start-1)==39 ? "" : context+word;
        caret=length();
        current=null;
        return true;
    }
    private void undoSelection() {
        Selection previous=history.removeLast();
        start=previous.start;
        fixed=previous.text;
        context=previous.context;
        readings.restore(previous.pin);
        revision.clear();
    }
    void erase() {
        current=null;
        // Undo the last explicit choice once subsequent keystrokes are gone.
        // Choosing again and backing up never duplicates or deletes host text.
        if(!history.isEmpty() && (caret==start ||
                (caret==length() && history.peekLast().original.contentEquals(keys)))) {
            undoSelection();
        } else if(caret>start) {
            edited();
            keys.deleteCharAt(--caret);
            edges.deleteCharAt(caret);
            if(caret<keys.length()) System.arraycopy(deltas,caret+1,deltas,caret,keys.length()-caret);
            // Delete a stranded delimiter with its last key, never leave an
            // empty first syllable or two apostrophes beside one another.
            if(caret<length() && keys.charAt(caret)==39 &&
                    (caret==start || keys.charAt(caret-1)==39)) {
                keys.deleteCharAt(caret); edges.deleteCharAt(caret);
                if(caret<keys.length()) System.arraycopy(deltas,caret+1,deltas,caret,keys.length()-caret);
            }
            if(caret==start && caret==length() && !history.isEmpty()) undoSelection();
        }
    }
    void clear() {
        keys.setLength(0);
        edges.setLength(0);
        history.clear();
        latest=null;
        current=null;
        start=caret=0;
        fixed=context="";
        readings.restore(null);
        revision.clear();
    }
}
