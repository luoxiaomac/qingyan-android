// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.graphics.Rect;
import android.os.Build;

import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import java.util.ArrayList;

/** One touch stream across all four rows. Each key is still an accessible button. */
final class KeyGrid extends android.widget.FrameLayout {
    private final QingyanService ime;
    private final int slop, stride;
    private final ArrayList<Press> down = new ArrayList<>(2);
    private Press heldDelete, heldSpace, preview;
    private final Runnable speak=this::startSpeech;
    private void disarmSpace() {
        removeCallbacks(speak);
        ime.discardWarm();
    }
    private void startSpeech() {
        Press p=heldSpace;
        if(p!=null && isShown() && down.size()==1 && !p.sliding && ime.spaceSpeech()) {
            if(ime.beginSpaceSpeech()) p.recording=true;
        }
    }

    private static final class Press {
        final int id;
        final View key;
        final Rect bounds;
        boolean repeated, sliding, recording, clear, symbol, trackingSwipe;
        float origin, startY;
        boolean quick, selecting, undo, chord;
        int repeats;
        char adjacent;
        int deltaMs;
        float normDx, normDy;
        final Rect tile;
        final long start=android.os.SystemClock.uptimeMillis();

        Press(int id, View key, Rect bounds) {
            this.id = id;
            this.key = key;
            this.bounds = bounds;
            tile=new Rect(bounds);
        }

        boolean inside(MotionEvent e) {
            int i = e.findPointerIndex(id);
            if (i < 0) return false;
            for (int j = 0; j < e.getHistorySize(); ++j) {
                if (!bounds.contains((int)e.getHistoricalX(i,j), (int)e.getHistoricalY(i,j))) return false;
            }
            return bounds.contains((int)e.getX(i), (int)e.getY(i));
        }
    }

    KeyGrid(QingyanService ime) {
        super(ime);
        this.ime = ime;
        slop = ViewConfiguration.get(ime).getScaledTouchSlop();
        stride=Math.max(slop+1,Math.round(14*getResources().getDisplayMetrics().density));

    }

    boolean t9,alpha;
    View passthrough;
    private boolean passThroughActive;
    private final Rect passRect=new Rect();
    private long lastTap,lastLetter;
    private final android.view.animation.DecelerateInterpolator rebound=new android.view.animation.DecelerateInterpolator(1.5f);
    static void feedback(View key) {
        if(key.getContext() instanceof QingyanService)
            ((QingyanService)key.getContext()).tap(key,false);
    }

    private Keyboard board() {
        android.view.ViewParent p=getParent();
        if(p instanceof Keyboard) return (Keyboard)p;
        if(p!=null && p.getParent() instanceof Keyboard) return (Keyboard)p.getParent();
        return null;
    }

    private void highlight(Press p,boolean on,boolean release) {
        View key=p.key;
        key.setPressed(on);
        if(!(letter(key) || (t9 && digit(key)))) return;
        key.animate().cancel();
        if(!ime.motion() || !android.animation.ValueAnimator.areAnimatorsEnabled() || (!on && !release)) {
            key.setScaleX(1); key.setScaleY(1);
        } else if(on) {
            key.animate().scaleX(1.05f).scaleY(1.05f).setDuration(45)
                .setInterpolator(rebound).start();
        } else {
            key.animate().scaleX(1).scaleY(1).setDuration(105)
                .setInterpolator(rebound).start();
        }
    }

    private final Runnable repeat = new Runnable() {
        @Override public void run() {
            Press p = heldDelete;
            if (p == null || !isShown()) return;
            p.repeats++;
            p.repeated = true; // A throttled repeat must never become a tap on release.
            boolean composing = ime.hasPending();
            if (ime.repeatDelete() && p == heldDelete) {
                ime.tap(p.key,true);
            }
            // A single hold should not erase committed text after clearing the preedit.
            if (p == heldDelete && !(composing && !ime.hasPending()))
                postDelayed(this, p.repeats<8 ? 105 : p.repeats<20 ? 78 : 52);
        }
    };

    private void finish(int index, boolean fire) {
        Press p = down.remove(index);
        if(p==preview) {
            preview=null;
            Keyboard b=board();
            if(b!=null) b.dismissBubble(fire && !p.trackingSwipe && !p.symbol);
        }
        if(p==heldSpace) {
            disarmSpace();
            heldSpace=null;
        }
        if(p.sliding) {
            Keyboard b=board();
            if(b!=null) b.setSpaceHint(null);
        }
        if (p == heldDelete) {
            removeCallbacks(repeat);
            heldDelete = null;
        }
        boolean pressed = false;
        for (int i = 0; i < down.size(); ++i) pressed |= down.get(i).key == p.key;
        highlight(p,pressed,fire);
        if(p.selecting) { ime.endDelete(fire); return; }
        if(p.undo) { if(fire && p.clear) ime.undoDrag(); return; }
        if(p.recording) {
            if(fire) ime.tap(p.key,true);
            ime.releaseSpaceSpeech(!fire || p.clear);
            return;
        }
        if(fire && !p.repeated && !p.sliding) {
            if((letter(p.key) || (t9 && digit(p.key))) && !p.symbol && !p.trackingSwipe)
                lastLetter=lastTap=android.os.SystemClock.uptimeMillis();
            else lastTap=0;
            if(p.clear) { if(ime.hasPending()) ime.key("cancel"); return; }
            if(p.symbol) {
                if(t9 && "space".equals(p.key.getTag())) { ime.key("literal:0"); return; }
                boolean haptic = p.key.isHapticFeedbackEnabled();
                p.key.setHapticFeedbackEnabled(false);
                try { p.key.performLongClick(); }
                finally { p.key.setHapticFeedbackEnabled(haptic); }
                return;
            }
            if(p.trackingSwipe) return;
            if(!p.chord && p.key.isLongClickable() && android.os.SystemClock.uptimeMillis()-p.start>=ViewConfiguration.getLongPressTimeout()
                    && p.key.performLongClick()) return;
            if(p.adjacent!=0 || p.deltaMs>0) ime.edge(p.adjacent,p.deltaMs);
            if(alpha && letter(p.key) && p.adjacent==0) {
                ime.calibrateTouch(((String)p.key.getTag()).charAt(0), p.normDx, p.normDy);
            }
            try { p.key.performClick(); }
            finally { ime.edge((char)0,0); }
        }
    }

    void cancelControls() {
        for (int i = down.size()-1; i >= 0; --i) {
            String code = (String)down.get(i).key.getTag();
            if (code.length() != 1 || !Character.isLetterOrDigit(code.charAt(0))) finish(i,false);
        }
    }

    void cancelPresses() {
        while (!down.isEmpty()) finish(down.size()-1, false);
    }

    @Override protected void onDetachedFromWindow() {
        cancelPresses();
        super.onDetachedFromWindow();
    }

    VoiceOverlay voiceShield;
    private boolean shieldGesture;

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        int a=e.getActionMasked();
        // The DOWN that started the space hold still belongs to the grid.
        // Every later DOWN belongs exclusively to the full-size overlay, even
        // if its fade ends before UP. Never offer a miss to the key views.
        if(a==MotionEvent.ACTION_DOWN)
            shieldGesture=voiceShield!=null && voiceShield.getVisibility()==VISIBLE;
        if(!shieldGesture) return super.dispatchTouchEvent(e);
        if(a==MotionEvent.ACTION_UP || a==MotionEvent.ACTION_CANCEL) shieldGesture=false;
        voiceShield.dispatchTouchEvent(e);
        return true;
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        int a=e.getActionMasked();
        if(a==MotionEvent.ACTION_DOWN) {
            passThroughActive=false;
            if(t9 && passthrough!=null && passthrough.isShown()
                    && !ime.activeSpaceSpeech() && !ime.startingSpaceSpeech() && !ime.waitingVoice()) {
                passRect.set(0,0,passthrough.getWidth(),passthrough.getHeight());
                offsetDescendantRectToMyCoords(passthrough,passRect);
                if(passRect.contains((int)e.getX(),(int)e.getY())) {
                    passThroughActive=true;
                    return false;
                }
            }
        } else if(a==MotionEvent.ACTION_UP || a==MotionEvent.ACTION_CANCEL) {
            boolean was=passThroughActive;
            passThroughActive=false;
            if(was) return false;
        }
        return !passThroughActive;
    }

    private static boolean digit(View key) {
        Object tag=key.getTag();
        return tag instanceof String && ((String)tag).length()==1 &&
                ((String)tag).charAt(0)>='2' && ((String)tag).charAt(0)<='9';
    }

    // Probe only the boundary strip. Never redirect a tap onto a control.
    private Press hit(int id,float x,float y) {
        Press p=hitChild(this,0,0,id,x,y);
        if(p==null) return null;
        if(alpha) {
            Rect tile=p.tile;
            String code=(String)p.key.getTag();
            float guard=Math.min(stride*.36f,tile.height()*.11f);
            float probeX=x,probeY=y;
            if(letter(p.key) && y-tile.top<guard*.68f) probeY=tile.top-1;
            else if(!letter(p.key) && ime.hasPending()) {
                if("delete".equals(code) && x-tile.left<guard) probeX=tile.left-1;
                else if("shift".equals(code) && tile.right-x<guard) probeX=tile.right+1;
                else if(tile.bottom==getHeight() && y-tile.top<guard) probeY=tile.top-1;
            }
            if(probeX!=x || probeY!=y) {
                Press above=hitChild(this,0,0,id,probeX,probeY);
                if(above!=null && letter(above.key)) {
                    p=above; p.origin=x; p.startY=y;
                }
            }
        }
        if(!(alpha && letter(p.key)) && !(t9 && digit(p.key))) return p;
        Rect r=p.tile;
        float bx=0f, by=0f;
        if(alpha && letter(p.key)) {
            char ch=((String)p.key.getTag()).charAt(0);
            bx=ime.touchBiasX(ch);
            by=ime.touchBiasY(ch);
        }
        float rawDx=(x-r.exactCenterX())/Math.max(1,r.width());
        float rawDy=(y-r.exactCenterY())/Math.max(1,r.height());
        p.normDx=rawDx;
        p.normDy=rawDy;
        float dx=rawDx-bx;
        float dy=rawDy-by;
        float absDx=Math.abs(dx), absDy=Math.abs(dy);
        float edge=Math.max(absDx,absDy);
        boolean dyn=alpha && letter(p.key) && ime.dynamicHitbox();
        if(edge<(dyn ? .30f : .36f)) return p;
        float probeX=x, probeY=y;
        if(absDx>absDy) probeX=dx<0?r.left-1:r.right+1;
        else probeY=dy<0?r.top-1:r.bottom+1;
        Press other=hitChild(this,0,0,id,probeX,probeY);
        if(other!=null && (t9?digit(other.key):letter(other.key))) {
            char adjChar=((String)other.key.getTag()).charAt(0);
            if(dyn) {
                char hitChar=((String)p.key.getTag()).charAt(0);
                if(Hitbox.shouldSnap(ime.pendingTail(),hitChar,adjChar,absDx,absDy)) {
                    other.origin=x;
                    other.startY=y;
                    other.adjacent=hitChar;
                    return other;
                }
            }
            if(edge>=.36f) p.adjacent=adjChar;
        }
        return p;
    }
    private static boolean letter(View v) {
        Object tag=v.getTag();
        if(!(tag instanceof String) || ((String)tag).length()!=1) return false;
        char c=((String)tag).charAt(0);
        return c>='a' && c<='z';
    }

    private Press hitChild(ViewGroup parent,int dx,int dy,int id,float x,float y) {
        for(int i=0;i<parent.getChildCount();i++) {
            View child=parent.getChildAt(i);
            if(child.getVisibility()!=VISIBLE || child==passthrough) continue;
            int top=dy+child.getTop(),bottom=dy+child.getBottom();
            if(y<top || y>=bottom) continue;
            int left=dx+child.getLeft(),right=dx+child.getRight();
            // Include the half-key gaps at both ends of the home row.
            if(parent instanceof LinearLayout && ((LinearLayout)parent).getOrientation()==LinearLayout.HORIZONTAL) {
                if(i==0 || (i==1 && parent.getChildAt(0).getClass()==View.class)) left=dx;
                if(i+1==parent.getChildCount() || (i+2==parent.getChildCount() &&
                        parent.getChildAt(i+1).getClass()==View.class))
                    right=dx+parent.getWidth();
            }
            if(x<left || x>=right) continue;
            if(child instanceof ViewGroup)
                return hitChild((ViewGroup)child,dx+child.getLeft(),top,id,x,y);
            if(!child.isClickable() || !(child.getTag() instanceof String)) continue;
            Rect bounds=new Rect(left,top,right,bottom);
            int margin=Math.min(slop,Math.min(child.getWidth(),child.getHeight())/5);
            if("delete".equals(child.getTag()) || "enter".equals(child.getTag())) margin/=2;
            Press result=new Press(id,child,bounds);
            if(letter(child) || (t9 && digit(child))) margin=Math.max(margin,Math.round(stride*.82f));
            bounds.inset(-margin,-margin);
            result.origin=x;
            result.startY=y;
            return result;
        }
        return null;
    }

    private void press(Press next) {
        if (next == null) return;
        ime.beforeKey((String)next.key.getTag());
        next.deltaMs=lastTap>0 ? (int)Math.min(1000L,Math.max(0L,next.start-lastTap)) : 0;
        next.quick=lastTap>0 && next.start-lastTap<115;
        boolean nextPlain = (alpha && letter(next.key)) || (t9 && digit(next.key));
        for (int i = down.size()-1; i >= 0; --i) {
            Press p = down.get(i);
            String code = (String)p.key.getTag();
            boolean prevPlain = (alpha && letter(p.key)) || (t9 && digit(p.key));
            // Keep both contacts cancellable until UP. The first release
            // flushes earlier keys in DOWN order, even if thumbs lift in reverse.
            if(prevPlain && nextPlain) p.chord=next.chord=true;
            if (p == heldDelete) {
                if (next.key == p.key) return; // Never arm two timers for the same hold.
                finish(i, !p.selecting && !p.undo && !p.trackingSwipe);
            } else if (code.length() > 1 && !code.equals("space") && !code.equals("shift")) {
                // Sending, switching pages and clearing need an unambiguous release.
                finish(i, false);
            }
        }
        if("space".equals(next.key.getTag())) ime.spaceDown();
        else if("enter".equals(next.key.getTag())) ime.freezeRanking();
        if ("delete".equals(next.key.getTag())) {
            while (!down.isEmpty()) finish(0, true);
            heldDelete = next;
            postDelayed(repeat,390);
        }
        if(down.isEmpty() && "space".equals(next.key.getTag()) && ime.spaceSpeech()) {
            heldSpace=next;
            // Optional pre-roll stays local. Only the confirmed hold can start ASR.
            ime.prepareSpace();
            postDelayed(speak,ime.speechDelay(next.start,lastLetter));
        }
        Keyboard board=board();
        if(board!=null) {
            if(!t9 && ime.previewKeys() && next.key.getTag() instanceof String &&
                    ((String)next.key.getTag()).length()==1) {
                preview=next;
                board.bubble(next.key,next.tile,false);
            } else {
                preview=null;
                board.dismissBubble(false);
            }
        }
        down.add(next);
        highlight(next,true,false);
        if(heldSpace==next) ime.tap(next.key,true);
        else ime.keyDown(next.key,next.quick && (letter(next.key) || (t9 && digit(next.key))));
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (passThroughActive) return true; // Swallow misses at animated overlay edges.
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_CANCEL) cancelPresses();
        if (action == MotionEvent.ACTION_CANCEL) return true;
        // A rejected contact must not move the cursor or arm a swipe on its last sample.
        if(Build.VERSION.SDK_INT>=33 && (e.getFlags() & MotionEvent.FLAG_CANCELED)!=0 &&
                (action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_POINTER_UP)) {
            int rejected=e.getPointerId(e.getActionIndex());
            for(int i=down.size()-1;i>=0;i--) if(down.get(i).id==rejected) finish(i,false);
            if(action==MotionEvent.ACTION_UP) cancelPresses();
            return true;
        }
        // A second contact can land in the margin and never resolve to a key.
        if(action==MotionEvent.ACTION_POINTER_DOWN && heldSpace!=null) {
            disarmSpace();
            if(heldSpace.recording) {
                cancelPresses();
                return true;
            }
        }
        if(action==MotionEvent.ACTION_POINTER_DOWN && heldDelete!=null &&
                (heldDelete.selecting || heldDelete.undo || heldDelete.trackingSwipe)) {
            cancelPresses();
            return true;
        }
        // Check UP too, since a batched or very short swipe may have no separate MOVE.
        for (int i=down.size()-1;i>=0;--i) {
            Press p=down.get(i);
            int pos=e.findPointerIndex(p.id);
            if(pos>=0 && down.size()==1 && e.getPointerCount()==1 && !p.repeated) {
                float dx=e.getX(pos)-p.origin,up=p.startY-e.getY(pos);
                if(p==heldSpace && !p.recording && (Math.abs(dx)>slop || Math.abs(up)>slop)) disarmSpace();
                if(p.recording) {
                    if(ime.activeSpaceSpeech()) {
                        boolean cancel=up>stride*(p.clear?2.8f:3.7f);
                        if(cancel!=p.clear) { p.clear=cancel; feedback(p.key); ime.cancelHint(cancel); }
                    }
                    continue;
                }
                // Only arm a destructive editor gesture on MOVE. A stray UP
                // outside the key must never erase a word without a preview.
                if(p==heldDelete && alpha && !ime.hasPending() && !p.trackingSwipe) {
                    float dp=getResources().getDisplayMetrics().density;
                    boolean move=action==MotionEvent.ACTION_MOVE;
                    if(p.undo || (!p.selecting && move && up>16*dp && up>Math.abs(dx)*1.5f && ime.canUndoDrag())) {
                        removeCallbacks(repeat);
                        p.undo=true;
                        boolean armed=up>=28*dp && up>Math.abs(dx);
                        if(armed!=p.clear) ime.tap(p.key,true);
                        p.clear=armed;
                        continue;
                    }
                    if(p.selecting || (move && -dx>=16*dp && -dx>Math.abs(up)*1.4f)) {
                        removeCallbacks(repeat);
                        p.selecting=true;
                        int steps=Math.max(0,(int)((-dx+16*dp)/(32*dp)));
                        if((move || steps==0) && ime.previewDelete(steps)) ime.tap(p.key,true);
                        continue;
                    }
                }
                if(p==heldDelete && ime.hasPending() && (p.trackingSwipe || dx < -stride*1.1f || (dx < -slop && e.getX(pos)<p.bounds.left))) {
                    removeCallbacks(repeat);
                    p.trackingSwipe=true;
                    boolean clear=-dx>=(t9?24:16)*getResources().getDisplayMetrics().density && -dx>Math.abs(up)*1.4f;
                    if(clear!=p.clear) ime.tap(p.key,true);
                    p.clear=clear;
                    continue;
                }
                if(t9 && "space".equals(p.key.getTag()) && !ime.hasPending() && !p.recording && !p.sliding &&
                        (p.trackingSwipe || (up>stride*1.2f && up>Math.abs(dx)*1.35f))) {
                    disarmSpace();
                    p.trackingSwipe=true;
                    boolean armed=up>=stride*1.5f && up>Math.abs(dx)*1.25f;
                    p.symbol=armed;
                    continue;
                }
                int direction=p.key.isLongClickable()?ime.symbolSwipe():2;
                float travel=direction==1?-up:up;
                boolean crossed=direction==1?e.getY(pos)>p.bounds.bottom-slop:e.getY(pos)<p.bounds.top+slop;
                if(direction!=2 && (p.trackingSwipe ||
                        (travel>slop && travel>Math.abs(dx)*1.4f && crossed))) {
                    p.trackingSwipe=true;
                    boolean armed=travel>=Math.max(stride,p.key.getHeight()*(p.symbol ? .32f : p.quick ? .59f : .46f)) && travel>Math.abs(dx)*1.25f;
                    if(armed!=p.symbol) {
                        Keyboard b=board();
                        if(p==preview && b!=null) b.bubble(p.key,p.tile,armed);
                    }
                    p.symbol=armed;
                    if(!armed && (letter(p.key) || (t9 && digit(p.key))) &&
                            Math.abs(dx)<stride && up>=0 && up<p.key.getHeight()*(p.quick ? .59f : .46f)) p.trackingSwipe=false;
                    continue;
                }
            }
            if(pos>=0 && down.size()==1 && e.getPointerCount()==1 &&
                    "space".equals(p.key.getTag()) && (p.sliding || (e.getY(pos)>=p.bounds.top &&
                    e.getY(pos)<p.bounds.bottom)) && (Build.VERSION.SDK_INT<33 ||
                    (e.getFlags()&MotionEvent.FLAG_CANCELED)==0)) {
                if(p.sliding && Math.abs(e.getY(pos)-p.startY)>48*getResources().getDisplayMetrics().density) {
                    finish(i,false);
                    continue;
                }
                int steps=(int)((e.getX(pos)-p.origin)/stride);
                if(steps!=0) {
                    if(!p.sliding) {
                        ime.tap(p.key,true);
                        Keyboard b=board();
                        if(b!=null) b.setSpaceHint("‹ 移动光标 ›");
                    }
                    disarmSpace();
                    p.sliding=true;
                    p.origin+=steps*stride;
                    ime.moveCursor(steps);
                }
                if(p.sliding) continue;
            }
            if(!p.inside(e)) {
                // A short sideways drift on a letter may end over its neighbour.
                // Keep its original down order. Never synthesize a function key.
                if(pos>=0 && alpha && letter(p.key) && !p.trackingSwipe &&
                        Math.abs(e.getY(pos)-p.startY)<stride*(p.quick?1.35f:1) &&
                        Math.abs(e.getX(pos)-p.origin)<p.tile.width()*(p.quick ? .66f : .55f) &&
                        e.getX(pos)>=0 && e.getX(pos)<getWidth()) continue;
                finish(i,false);
            }
        }

        int index = e.getActionIndex();
        int id = e.getPointerId(index);
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            press(hit(id,e.getX(index),e.getY(index)));
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
            for (int i = 0; i < down.size(); ++i) {
                if (down.get(i).id != id) continue;
                // Two thumbs can lift in reverse order, even on the same key.
                int count = i+1;
                while (count-- > 0 && !down.isEmpty()) finish(0,true);
                break;
            }
            if (action == MotionEvent.ACTION_UP) cancelPresses();
        }
        return true;
    }
}
