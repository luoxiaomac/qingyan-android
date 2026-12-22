// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.icu.text.BreakIterator;
import android.os.Handler;
import android.view.inputmethod.InputConnection;
import java.util.Locale;

/** A selection is only a preview. Commit only if the editor confirms that exact range. */
final class DeleteDrag {
    private final Handler ui;
    private final Runnable expire=this::forget;
    private InputConnection owner,undoOwner;
    private String before,removed,left;
    private int end,start,undoAt;
    private int staleStart=-1,staleEnd=-1;
    private BreakIterator chars;

    DeleteDrag(Handler ui) { this.ui=ui; }

    private static boolean latin(int c) {
        return c>='a' && c<='z' || c>='A' && c<='Z' || c>='0' && c<='9' || c=='_';
    }

    boolean preview(InputConnection c,int anchor,int steps) {
        if(owner==null) {
            forget();
            if(c==null || anchor<=0 || steps==0) return false;
            CharSequence value=c.getTextBeforeCursor(Math.min(192,anchor),0);
            if(value==null || value.length()==0 || value.length()>anchor) return false;
            before=value.toString();
            chars=BreakIterator.getCharacterInstance(Locale.ROOT);
            chars.setText(before);
            owner=c;
            start=end=anchor;
        }
        if(c!=owner) return false;
        int i=before.length();
        for(int n=0;n<steps && i>0;n++) {
            while(i>0 && before.charAt(i-1)==' ') i--;
            if(i==0) break;
            int last=chars.preceding(i);
            if(last<0) break;
            boolean word=latin(before.codePointAt(last));
            i=last;
            if(word) while(i>0 && latin(before.charAt(i-1))) i--;
        }
        // A truncated window can start in the middle of a word or emoji.
        if(i==0 && before.length()<end) i=chars.following(0);
        int next=end-before.length()+i;
        if(next==start || !owner.setSelection(next,end)) return false;
        start=next;
        return true;
    }
    boolean active() { return owner!=null; }

    int finish(InputConnection c,boolean commit) {
        if(owner==null) return -1;
        try {
            if(start==end || owner!=c) return -1;
            String selected=before.substring(before.length()-(end-start));
            CharSequence current=c.getSelectedText(0);
            if(current==null || !selected.contentEquals(current)) return -1;
            String context=before.substring(0,before.length()-selected.length());
            if(!commit || !matches(c,context)) {
                c.setSelection(end,end);
                return -1;
            }
            if(!c.commitText("",1)) {
                c.setSelection(end,end);
                return -1;
            }
            undoAt=start;
            staleStart=start;
            staleEnd=end;
            removed=selected;
            left=context;
            undoOwner=c;
            ui.postDelayed(expire,3000);
            return start;
        } finally {
            owner=null; before=null; chars=null;
        }
    }

    private static boolean matches(InputConnection c,String text) {
        if(text.isEmpty()) return true;
        CharSequence current=c.getTextBeforeCursor(text.length(),0);
        return current!=null && text.contentEquals(current);
    }
    boolean ignoreStalePreview(int s,int e) {
        if(staleStart>=0 && s==staleStart && e==staleEnd) {
            staleStart=staleEnd=-1;
            return true;
        }
        return false;
    }
    boolean canUndo(InputConnection c,int at) {
        return c!=null && undoOwner==c && at==undoAt;
    }
    int undo(InputConnection c,int at) {
        try {
            if(!canUndo(c,at) || !matches(c,left)) return -1;
            CharSequence selection=c.getSelectedText(0);
            if(selection!=null && selection.length()>0) return -1;
            return c.commitText(removed,1)?at+removed.length():-1;
        } finally { forget(); }
    }
    void forget() {
        ui.removeCallbacks(expire);
        undoOwner=null; removed=left=null;
        staleStart=staleEnd=-1;
    }
}
