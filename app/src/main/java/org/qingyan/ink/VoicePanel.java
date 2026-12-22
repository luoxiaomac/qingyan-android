// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.*;
import android.widget.*;
import android.text.TextUtils;
import static android.view.MotionEvent.*;

final class VoicePanel extends LinearLayout {
    private final QingyanService ime;
    private final Appearance theme;
    private final Runnable setup;
    private final KeyArt art=new KeyArt();
    private final TextView language, cancel, hint, punctuation, back, delete, enter;
    private final Orb orb;
    private final Runnable repeat=this::erase;
    private android.app.AlertDialog langMenu;
    private boolean armed, dragging, active, busy, second, held;
    private float x,y;
    private final Runnable hold=()->{ held=true; refresh(); };
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView label(String s,int size,int color) {
        TextView t=new TextView(ime);
        t.setText(s); t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,size);
        t.setTextColor(color); t.setGravity(Gravity.CENTER);
        t.setSingleLine(); t.setIncludeFontPadding(false);
        t.setEllipsize(TextUtils.TruncateAt.START);
        return t;
    }
    private GradientDrawable pill(int fill,int radius,int stroke) {
        GradientDrawable d=new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radius));
        if(stroke!=0) d.setStroke(Math.max(1,dp(1)),stroke);
        return d;
    }
    private StateListDrawable card(int normal,int pressed,int radius) {
        StateListDrawable s=new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed},pill(pressed,radius,0));
        s.addState(new int[]{},pill(normal,radius,theme.divider));
        return s;
    }
    private TextView side(LinearLayout column,String name,int size,int icon,Runnable action) {
        TextView t=icon==0 ? label(name,size,theme.ink) : new TextView(ime) {
            @Override protected void onDraw(Canvas c) {
                art.icon(c,icon,getWidth()*.5f,getHeight()*.5f,dp(21),theme.ink);
            }
        };
        if(icon!=0) t.setContentDescription(name);
        t.setBackground(card(theme.paper,theme.active,12));
        LayoutParams lp=new LayoutParams(-1,0,1); lp.setMargins(dp(8),dp(6),dp(8),dp(6));
        column.addView(t,lp);
        t.setOnClickListener(v->{KeyGrid.feedback(v); action.run();});
        return t;
    }
    private LinearLayout column(int height) {
        LinearLayout c=new LinearLayout(ime);
        c.setOrientation(VERTICAL);
        addView(c,new LayoutParams(0,Math.min(height,dp(128)),1));
        return c;
    }
    VoicePanel(QingyanService service,int height,Appearance colors,Runnable setup,Runnable exit) {
        super(service);
        this.ime=service; this.theme=colors; this.setup=setup;
        setGravity(Gravity.CENTER);
        setBackgroundColor(colors.surface);
        setPadding(dp(8),dp(4),dp(8),dp(8));
        LinearLayout left=column(height);
        back=side(left,"键盘",15,0,()->{ if(active) ime.cancelVoice(); exit.run(); });
        punctuation=side(left,"，",22,0,()->ime.editSpeech(comma(false)));
        punctuation.setOnTouchListener(new OnTouchListener(){
            float origin; boolean period;
            public boolean onTouch(View v,MotionEvent e) {
                switch(e.getActionMasked()) {
                    case ACTION_DOWN: v.setPressed(true); origin=e.getRawY(); period=false; KeyGrid.feedback(v); break;
                    case ACTION_MOVE:
                        boolean next=origin-e.getRawY()>=dp(period?16:22);
                        if(next!=period) { period=next; KeyGrid.feedback(v); punctuation.setText(comma(period)); }
                        break;
                    case ACTION_UP: v.setPressed(false); ime.editSpeech(comma(period)); punctuation.setText(comma(false)); break;
                    case ACTION_CANCEL: v.setPressed(false); punctuation.setText(comma(false)); break;
                }
                return true;
            }
        });
        LinearLayout middle=new LinearLayout(ime);
        middle.setGravity(Gravity.CENTER); middle.setOrientation(VERTICAL);
        addView(middle,Math.min(dp(160),Math.max(dp(128),getResources().getDisplayMetrics().widthPixels-dp(224))),Math.min(height,dp(148)));
        language=label("",14,colors.accent);
        language.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        language.setBackground(card(colors.paper,colors.active,18));
        language.setOnTouchListener(this::languageEvent);
        cancel=new TextView(ime) {
            @Override protected void onDraw(Canvas c) {
                art.icon(c,KeyArt.CLOSE,getWidth()*.5f,getHeight()*.5f,dp(18),colors.muted);
            }
        };
        cancel.setBackground(card(colors.paper,colors.active,18));
        cancel.setContentDescription("取消听写");
        cancel.setOnClickListener(v->{ KeyGrid.feedback(v); ime.cancelVoice(); });
        int bar=Math.min(height/3,dp(42));
        LinearLayout top=new LinearLayout(ime);
        top.setGravity(Gravity.CENTER);
        middle.addView(top,-1,bar);
        top.addView(language,dp(102),dp(34));
        hint=label("",13,colors.muted); top.addView(hint,new LayoutParams(0,-1,1));
        top.addView(cancel,dp(36),dp(36));
        orb=new Orb();
        orb.setOnTouchListener(this::touch);
        LinearLayout pad=new LinearLayout(ime); pad.setGravity(Gravity.CENTER);
        middle.addView(pad,new LayoutParams(-1,0,1));
        int diameter=Math.min(height-bar-dp(6),dp(118));
        pad.addView(orb,diameter,diameter);

        LinearLayout right=column(height);
        delete=side(right,"删除",22,KeyArt.ERASE,()->ime.editSpeech(null));
        delete.setOnTouchListener((v,e)->{
            if(e.getActionMasked()==ACTION_DOWN){ v.setPressed(true); KeyGrid.feedback(v); ime.editSpeech(null); postDelayed(repeat,390); }
            else if(e.getActionMasked()!=ACTION_MOVE) { v.setPressed(false); removeCallbacks(repeat); }
            return true;
        });
        enter=side(right,"换行",22,KeyArt.RETURN,()->ime.editSpeech("\n"));
        refresh();
    }
    private void erase() {
        if(!busy && delete.isPressed() && isShown()) { if(active) ime.editSpeech(null); else ime.repeatDelete(); postDelayed(repeat,75); }
    }
    private String comma(boolean period) {
        int lang=ime.voiceLanguage();
        return lang<1 || lang==7 ? (period?"。":"，") : (period?".":",");
    }
    private boolean languageEvent(View view,MotionEvent event) {
        int a=event.getActionMasked();
        if(a==ACTION_DOWN) { view.setPressed(true); x=event.getRawX(); }
        if(a==ACTION_CANCEL) view.setPressed(false);
        if(a==ACTION_UP) {
            view.setPressed(false);
            if(!busy && !active) {
                if(!ime.canSpeak()) { KeyGrid.feedback(view); setup.run(); return true; }
                float dx=event.getRawX()-x;
                KeyGrid.feedback(view);
                int[] ids=ime.voiceLanguages();
                String[] names=new String[ids.length];
                int index=0;
                for(int i=0;i<ids.length;i++) {
                    names[i]=name(ids[i]);
                    if(ids[i]==ime.voiceLanguage()) index=i;
                }
                if(Math.abs(dx)>=dp(32)) {
                    ime.voiceLanguage(ids[(index+ids.length+(dx<0?1:-1))%ids.length]);
                    refresh();
                } else {
                    if(langMenu!=null) langMenu.dismiss();
                    android.app.AlertDialog d=new android.app.AlertDialog.Builder(ime).setTitle("语音输出")
                        .setItems(names,(dialog,i)->{ime.voiceLanguage(ids[i]); refresh();}).create();
                    langMenu=d;
                    d.setOnDismissListener(dialog->{ if(langMenu==d) langMenu=null; });
                    Starter.show(d,this);
                }
            }
        }
        return true;
    }
    private String name(int id){return id<0?"中文听写":Cloud.LANG[id].split("（")[0];}
    private boolean touch(View v,MotionEvent e) {
        int a=e.getActionMasked();
        if(a==ACTION_DOWN || a==ACTION_CANCEL || a==ACTION_UP || a==ACTION_POINTER_DOWN) {
            float target=a==ACTION_DOWN && !busy ? .94f : 1f;
            v.animate().cancel();
            if(android.animation.ValueAnimator.areAnimatorsEnabled())
                v.animate().scaleX(target).scaleY(target).setDuration(target==1f?90:48).start();
            else { v.setScaleX(1); v.setScaleY(1); }
        }
        if(busy) return true;
        // canSpeak gates only a new recording. It is false throughout capture.
        if(SpaceHold.needsSetup(active,ime.canSpeak())) {
            if(a==ACTION_UP) { KeyGrid.feedback(v); setup.run(); }
            return true;
        }
        if(a==ACTION_DOWN) {
            second=active; armed=dragging=held=false; x=e.getRawX();y=e.getRawY();
            KeyGrid.feedback(v);
            if(!second) ime.voice(true,false);
            if(active) postDelayed(hold,320);
        } else if(a==ACTION_CANCEL || a==ACTION_POINTER_DOWN
                || (a==ACTION_UP && android.os.Build.VERSION.SDK_INT>=33
                    && (e.getFlags()&MotionEvent.FLAG_CANCELED)!=0)) {
            removeCallbacks(hold);
            if(active) ime.cancelVoice();
        } else if(active && (a==ACTION_MOVE || a==ACTION_UP)) {
            float dy=y-e.getRawY(),dx=e.getRawX()-x;
            dragging|=Math.hypot(dx,dy)>dp(18);
            boolean next=dy>dp(armed?39:52);
            if(armed!=next){ armed=next; KeyGrid.feedback(v); refresh(); }
            if(a==ACTION_UP) {
                removeCallbacks(hold);
                if(SpaceHold.finishPanel(armed,second,dragging,held,e.getEventTime()-e.getDownTime())) {
                    ime.tap(v,true); ime.voice(false,armed);
                } else { held=false; refresh(); }
            }
        }
        return true;
    }
    void state(boolean listening,boolean waiting) {
        boolean changed=listening!=active || waiting!=busy;
        active=listening; busy=waiting;
        if(!listening){ armed=held=dragging=false; removeCallbacks(hold); }
        if(changed) {
            removeCallbacks(repeat);
            delete.setPressed(false);
            punctuation.setPressed(false);
        }
        refresh();
        orb.syncAnimation();
    }
    void level(int volume){orb.level=volume; orb.invalidate();}
    private void refresh(){
        boolean idle=!active && !busy;
        hint.setVisibility(idle?GONE:VISIBLE); language.setVisibility(idle?VISIBLE:GONE); cancel.setVisibility(idle?GONE:VISIBLE);
        language.setText(idle && !ime.canSpeak()?"设置语音 ›":name(ime.voiceLanguage())+" ▴");
        punctuation.setText(comma(false));
        for(TextView v:new TextView[]{back,delete,enter,punctuation}) {
            boolean enabled=idle || (active && (v==back || ime.editableSpeech()));
            v.setEnabled(enabled); v.setAlpha(enabled?1f:.38f);
        }
        hint.setText(busy?"处理中…":armed?"松开取消":active?(held || dragging?"松开结束":"再点结束"):"轻点或按住说话");
        hint.setTextColor(armed?0xffd14343:theme.muted);
        orb.setContentDescription(idle?(ime.canSpeak()?"开始录音":"设置语音"):hint.getText());
        orb.invalidate();
    }
    @Override protected void onDetachedFromWindow(){
        if(langMenu!=null) { langMenu.dismiss(); langMenu=null; }
        orb.animate().cancel();
        orb.setScaleX(1); orb.setScaleY(1);
        removeCallbacks(repeat);removeCallbacks(hold);super.onDetachedFromWindow();
    }
    private final class Orb extends View {
        int level;
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private Shader orbShader, armedShader;
        private float lastRadius, smoothEnergy;
        private boolean looping;
        private long startMs=android.os.SystemClock.uptimeMillis();
        private final Runnable frame=new Runnable() {
            @Override public void run() {
                if(!looping || !isShown()) { looping=false; return; }
                float target=active && !busy ? Math.max(0.15f,Math.min(1f,level/10000f)) : 0f;
                smoothEnergy+=(target-smoothEnergy)*0.18f;
                invalidate();
                postOnAnimation(this);
            }
        };
        Orb(){
            super(ime);
            setElevation(dp(4));
            setOutlineProvider(new ViewOutlineProvider(){
                public void getOutline(View v,Outline o){
                    int pad=dp(16);
                    o.setOval(pad,pad,v.getWidth()-pad,v.getHeight()-pad);
                }
            });
        }
        void syncAnimation() {
            if(active && !busy && android.animation.ValueAnimator.areAnimatorsEnabled()) {
                if(!looping) {
                    looping=true;
                    startMs=android.os.SystemClock.uptimeMillis();
                    postOnAnimation(frame);
                }
            } else {
                looping=false;
                removeCallbacks(frame);
                invalidate();
            }
        }
        @Override protected void onDetachedFromWindow() {
            looping=false;
            removeCallbacks(frame);
            super.onDetachedFromWindow();
        }
        @Override protected void onDraw(Canvas canvas) {
            float full=Math.min(getWidth(),getHeight())/2f;
            float r=full-dp(16);
            if(r<=0) return;
            canvas.translate(getWidth()/2f,getHeight()/2f);
            if(active && !busy) {
                float energy=Math.max(smoothEnergy,Math.min(1f,level/10000f));
                float elapsed=(android.os.SystemClock.uptimeMillis()-startMs)/1000f;
                float speed=0.85f+energy*0.55f;
                int haloBase=armed ? 0xffd14343 : theme.accent;
                paint.setShader(null);
                paint.setStyle(Paint.Style.STROKE);
                for(int i=0;i<3;i++) {
                    float t=(elapsed*speed+i/3f)%1f;
                    float progress=armed ? (1f-t) : t;
                    float rr=r+progress*dp(15);
                    int alpha=Math.round((1f-progress)*(85+40*energy));
                    paint.setColor((haloBase & 0x00ffffff) | (alpha<<24));
                    paint.setStrokeWidth(dp(2)*(1.1f-0.6f*progress));
                    canvas.drawCircle(0,0,rr,paint);
                }
                paint.setStyle(Paint.Style.FILL);
                paint.setColor((haloBase & 0x00ffffff) | (Math.round((26+42*energy))<<24));
                canvas.drawCircle(0,0,r+dp(2)+dp(4)*energy,paint);
            }
            if(r!=lastRadius) {
                lastRadius=r;
                orbShader=new LinearGradient(0,-r,0,r,theme.orbTop,theme.orbBottom,Shader.TileMode.CLAMP);
                armedShader=new LinearGradient(0,-r,0,r,0xffde5b58,0xffb33636,Shader.TileMode.CLAMP);
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(armed ? armedShader : orbShader);
            canvas.drawCircle(0,0,r,paint);
            paint.setShader(null);
            // Subtle glass specular top rim
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1f,dp(1)));
            paint.setColor(0x36ffffff);
            canvas.drawCircle(0,0,r-paint.getStrokeWidth()*.5f,paint);

            paint.setColor(Color.WHITE); paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeWidth(r*.09f);
            if(active || busy) {
                paint.setStyle(Paint.Style.STROKE);
                float e=Math.max(smoothEnergy,Math.min(1f,level/10000f));
                for(int i=-2;i<=2;i++) {
                    float h=r*(.10f+(busy?0.04f:Math.min(.38f,e)*(3-Math.abs(i))/3));
                    canvas.drawLine(i*r*.20f,-h,i*r*.20f,h,paint);
                }
            } else {
                paint.setStyle(Paint.Style.FILL);
                canvas.drawRoundRect(-r*.16f,-r*.46f,r*.16f,r*.10f,r,r,paint);
                paint.setStyle(Paint.Style.STROKE);
                canvas.drawArc(-r*.31f,-r*.32f,r*.31f,r*.28f,0,180,false,paint);
                canvas.drawLine(0,r*.28f,0,r*.45f,paint);
                canvas.drawLine(-r*.14f,r*.45f,r*.14f,r*.45f,paint);
            }
        }
    }
}
