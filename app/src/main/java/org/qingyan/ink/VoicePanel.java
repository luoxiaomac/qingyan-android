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
    private final TextView language, cancel, hint, preview, punctuation, back, delete, enter;
    private final Orb orb;
    private final Runnable repeat=this::erase;
    private android.app.AlertDialog langMenu;
    private boolean armed, active, busy, second, pressing, setupPress;
    private float x,y;
    private float wavePhase, waveEnergy, waveAlpha, cancelMix;
    private final Paint wavePaint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path waveBack=new Path(), waveFront=new Path();
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView label(String s,int size,int color) {
        TextView t=new TextView(ime);
        t.setText(s); t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,size);
        t.setTextColor(color); t.setGravity(Gravity.CENTER);
        t.setSingleLine(); t.setIncludeFontPadding(false);
        t.setEllipsize(TextUtils.TruncateAt.END);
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
        addView(c,new LayoutParams(0,Math.min(height-dp(12),dp(122)),1));
        return c;
    }
    VoicePanel(QingyanService service,int height,Appearance colors,Runnable setup,Runnable exit) {
        super(service);
        setMotionEventSplittingEnabled(false);
        this.ime=service; this.theme=colors; this.setup=setup;
        setGravity(Gravity.CENTER);
        setBackgroundColor(colors.surface);
        setWillNotDraw(false);
        setClipChildren(false);
        setClipToPadding(false);
        setPadding(dp(8),dp(4),dp(8),dp(6));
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
                        if(next!=period) { period=next; punctuation.setText(comma(period)); }
                        break;
                    case ACTION_UP: v.setPressed(false); ime.editSpeech(comma(period)); punctuation.setText(comma(false)); break;
                    case ACTION_CANCEL: v.setPressed(false); punctuation.setText(comma(false)); break;
                }
                return true;
            }
        });
        LinearLayout middle=new LinearLayout(ime);
        middle.setGravity(Gravity.CENTER); middle.setOrientation(VERTICAL);
        middle.setClipChildren(false); middle.setClipToPadding(false);
        addView(middle,Math.min(dp(160),Math.max(dp(128),getResources().getDisplayMetrics().widthPixels-dp(224))),Math.min(height-dp(10),dp(156)));
        language=label("",14,colors.accent);
        language.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        language.setBackground(card(colors.paper,colors.active,18));
        language.setOnTouchListener(this::languageEvent);
        cancel=new TextView(ime) {
            @Override protected void onDraw(Canvas c) {
                if(length()>0) { super.onDraw(c); return; }
                art.icon(c,KeyArt.CLOSE,getWidth()*.5f,getHeight()*.5f,dp(18),colors.muted);
            }
        };
        cancel.setGravity(Gravity.CENTER);
        cancel.setTextColor(theme.accent);
        cancel.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,12);
        cancel.setSingleLine();
        cancel.setBackground(card(colors.paper,colors.active,18));
        cancel.setContentDescription("取消听写");
        cancel.setOnClickListener(v->{ KeyGrid.feedback(v); if(ime.polishingVoice()) ime.useOriginalVoice(); else ime.cancelVoice(); });
        int bar=Math.min(height/4,dp(36));
        LinearLayout top=new LinearLayout(ime);
        top.setGravity(Gravity.CENTER);
        middle.addView(top,-1,bar);
        top.addView(language,dp(102),Math.min(bar,dp(32)));
        LinearLayout labels=new LinearLayout(ime);
        labels.setOrientation(VERTICAL);
        labels.setGravity(Gravity.CENTER);
        top.addView(labels,new LayoutParams(0,-1,1));
        hint=label("",13,colors.muted); labels.addView(hint,-1,-2);
        preview=label("",11,colors.ink);
        preview.setEllipsize(TextUtils.TruncateAt.START);
        preview.setVisibility(GONE);
        labels.addView(preview,-1,-2);
        int cancelSize=Math.min(bar,dp(34));
        top.addView(cancel,dp(44),cancelSize);
        orb=new Orb();
        orb.setOnTouchListener(this::touch);
        LinearLayout pad=new LinearLayout(ime); pad.setGravity(Gravity.CENTER);
        pad.setClipChildren(false); pad.setClipToPadding(false);
        middle.addView(pad,new LayoutParams(-1,0,1));
        int diameter=Math.min(height-bar-dp(10),dp(112));
        pad.addView(orb,diameter,diameter);

        LinearLayout right=column(height);
        delete=side(right,"删除",22,KeyArt.ERASE,()->ime.editSpeech(null));
        delete.setOnTouchListener((v,e)->{
            int a=e.getActionMasked();
            if(a==ACTION_DOWN){ v.setPressed(true); KeyGrid.feedback(v); ime.editSpeech(null); postDelayed(repeat,390); }
            else if(a==ACTION_MOVE) {
                if(e.getX()<0 || e.getX()>=v.getWidth() || e.getY()<0 || e.getY()>=v.getHeight()) {
                    v.setPressed(false);
                    removeCallbacks(repeat);
                }
            } else { v.setPressed(false); removeCallbacks(repeat); }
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
                    android.app.AlertDialog d=DialogStyle.menu(ime,"语音输出",names,i->{
                        ime.voiceLanguage(ids[i]);
                        refresh();
                    });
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
        if(a==ACTION_DOWN) setupPress=SpaceHold.needsSetup(active,ime.canSpeak());
        if(setupPress) {
            if(a==ACTION_UP) { KeyGrid.feedback(v); setup.run(); }
            if(a!=ACTION_MOVE && a!=ACTION_DOWN) setupPress=false;
            return true;
        }
        if(a!=ACTION_DOWN && !pressing) return true;
        if(a==ACTION_DOWN) {
            second=active; armed=false; pressing=true; y=e.getRawY();
            KeyGrid.feedback(v);
            orb.syncAnimation();
            if(!second) ime.voice(true,false);
            if(active) refresh();
        } else if(a==ACTION_CANCEL || a==ACTION_POINTER_DOWN
                || (a==ACTION_UP && android.os.Build.VERSION.SDK_INT>=33
                    && (e.getFlags()&MotionEvent.FLAG_CANCELED)!=0)) {
            pressing=false;
            if(active) ime.cancelVoice();
            orb.syncAnimation();
        } else if(active && (a==ACTION_MOVE || a==ACTION_UP)) {
            float dy=y-e.getRawY();
            boolean next=dy>dp(armed?39:52);
            if(armed!=next){ armed=next; KeyGrid.feedback(v); refresh(); }
            if(a==ACTION_UP) {
                pressing=false;
                if(SpaceHold.finishPanel(armed,second)) {
                    ime.tap(v,true); ime.voice(false,armed);
                } else refresh();
                orb.syncAnimation();
            }
        } else if(a==ACTION_UP) {
            pressing=false;
            orb.syncAnimation();
        }
        return true;
    }
    void transcript(String text) {
        if(!ime.hybridRecording() && !ime.polishingVoice()) return;
        preview.setText(text);
        preview.setVisibility(text.isEmpty()?GONE:VISIBLE);
    }
    void state(boolean listening,boolean waiting) {
        if(!listening && !waiting) {
            preview.setText("");
            preview.setVisibility(GONE);
        }
        boolean changed=listening!=active || waiting!=busy;
        active=listening; busy=waiting;
        if(!listening) armed=pressing=false;
        if(changed) {
            removeCallbacks(repeat);
            delete.setPressed(false);
            punctuation.setPressed(false);
        }
        refresh();
        orb.syncAnimation();
    }
    private static int blendColor(int a,int b,float t) {
        int ar=(a>>>16)&255,ag=(a>>>8)&255,ab=a&255;
        int br=(b>>>16)&255,bg=(b>>>8)&255,bb=b&255;
        return 0xff000000
                | (Math.round(ar+(br-ar)*t)<<16)
                | (Math.round(ag+(bg-ag)*t)<<8)
                | Math.round(ab+(bb-ab)*t);
    }
    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if(waveAlpha<=0.01f) return;
        int w=getWidth(), h=getHeight();
        if(w<=0 || h<=0) return;
        int baseColor=blendColor(theme.accent,0xffd14343,cancelMix);
        float amp=dp(12)*(0.35f+0.95f*waveEnergy);
        float baseY=h*0.72f;
        drawAmbientWave(canvas,waveBack,w,h,baseY-dp(4),amp*0.85f,wavePhase*0.82f+1.1f,2.1f,
                (baseColor & 0x00ffffff) | (Math.round(28*waveAlpha)<<24));
        drawAmbientWave(canvas,waveFront,w,h,baseY+dp(3),amp,wavePhase*1.15f,2.8f,
                (baseColor & 0x00ffffff) | (Math.round(46*waveAlpha)<<24));
    }
    private void drawAmbientWave(Canvas canvas,Path path,int w,int h,float baseY,float amp,float ph,float freq,int color) {
        path.reset();
        path.moveTo(0,h);
        int steps=28;
        for(int i=0;i<=steps;i++) {
            float frac=(float)i/steps;
            float env=(float)Math.sin(frac*Math.PI);
            float wy=baseY-(float)Math.sin(frac*Math.PI*freq+ph)*amp*(0.35f+0.65f*env);
            path.lineTo(frac*w,wy);
        }
        path.lineTo(w,h);
        path.close();
        wavePaint.setStyle(Paint.Style.FILL);
        wavePaint.setColor(color);
        canvas.drawPath(path,wavePaint);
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
        boolean polish=ime.polishingVoice();
        cancel.setText(polish?"原稿":"");
        cancel.setContentDescription(polish?"停止整理，使用听写原稿":"取消听写");
        hint.setText(polish?"AI 整理中":busy?"处理中…":armed?"松开取消":active?(pressing && !second?"松手继续":"点击停止"):"轻点或按住说话");
        hint.setTextColor(armed?0xffd14343:theme.muted);
        orb.setContentDescription(idle?(ime.canSpeak()?"开始录音":"设置语音"):hint.getText());
        orb.invalidate();
    }
    @Override protected void onDetachedFromWindow(){
        if(langMenu!=null) { langMenu.dismiss(); langMenu=null; }
        orb.animate().cancel();
        orb.setScaleX(1); orb.setScaleY(1);
        removeCallbacks(repeat);super.onDetachedFromWindow();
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
                boolean live=active || pressing || busy;
                float target=active && !busy ? Math.max(0.22f,Math.min(1f,level/9000f))
                        : (pressing || busy ? 0.28f : 0f);
                smoothEnergy+=(target-smoothEnergy)*0.22f;
                wavePhase+=busy ? 0.085f : (0.065f+smoothEnergy*0.055f);
                waveEnergy=smoothEnergy;
                float wantAlpha=live ? 1f : 0f;
                waveAlpha+=(wantAlpha-waveAlpha)*0.18f;
                float wantCancel=armed ? 1f : 0f;
                cancelMix+=(wantCancel-cancelMix)*0.22f;
                VoicePanel.this.invalidate();
                invalidate();
                if(!live && waveAlpha<0.015f) {
                    waveAlpha=0f;
                    looping=false;
                    VoicePanel.this.invalidate();
                    return;
                }
                postOnAnimation(this);
            }
        };
        Orb(){
            super(ime);
            setElevation(dp(4));
            setOutlineProvider(new ViewOutlineProvider(){
                public void getOutline(View v,Outline o){
                    int pad=dp(14);
                    o.setOval(pad,pad,v.getWidth()-pad,v.getHeight()-pad);
                }
            });
        }
        void syncAnimation() {
            boolean want=active || pressing || busy || waveAlpha>0.015f;
            if(want && android.animation.ValueAnimator.areAnimatorsEnabled()) {
                if(!looping) {
                    looping=true;
                    startMs=android.os.SystemClock.uptimeMillis();
                    postOnAnimation(frame);
                }
            } else {
                looping=false;
                waveAlpha=0f;
                removeCallbacks(frame);
                VoicePanel.this.invalidate();
                invalidate();
            }
        }
        @Override protected void onDetachedFromWindow() {
            looping=false;
            waveAlpha=0f;
            removeCallbacks(frame);
            super.onDetachedFromWindow();
        }
        @Override protected void onDraw(Canvas canvas) {
            float full=Math.min(getWidth(),getHeight())/2f;
            float r=full-dp(14);
            if(r<=0) return;
            canvas.translate(getWidth()/2f,getHeight()/2f);
            boolean live=active || pressing;
            if(live || busy) {
                float energy=Math.max(smoothEnergy,active && !busy ? Math.min(1f,level/9000f) : 0.25f);
                float elapsed=(android.os.SystemClock.uptimeMillis()-startMs)/1000f;
                float speed=busy ? 0.72f : (0.95f+energy*0.65f);
                int haloBase=blendColor(theme.accent,0xffd14343,cancelMix);
                paint.setShader(null);
                paint.setStyle(Paint.Style.STROKE);
                for(int i=0;i<3;i++) {
                    float t=(elapsed*speed+i/3f)%1f;
                    float progress=armed ? (1f-t) : t;
                    float rr=r+progress*dp(26);
                    int alpha=Math.round((1f-progress)*(120+65*energy));
                    paint.setColor((haloBase & 0x00ffffff) | (alpha<<24));
                    paint.setStrokeWidth(dp(2)*(1.35f-0.75f*progress));
                    canvas.drawCircle(0,0,rr,paint);
                }
                paint.setStyle(Paint.Style.FILL);
                float breath=(float)Math.sin(wavePhase*1.6f)*dp(2);
                paint.setColor((haloBase & 0x00ffffff) | (Math.round((36+52*energy))<<24));
                canvas.drawCircle(0,0,r+dp(3)+dp(6)*energy+breath,paint);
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

            paint.setColor(Color.WHITE); paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeWidth(r*.095f);
            if(active && !busy && !armed && (!pressing || second)) {
                paint.setStyle(Paint.Style.FILL);
                float side=r*.34f;
                canvas.drawRoundRect(-side,-side,side,side,side*.28f,side*.28f,paint);
            } else if(ime.polishingVoice()) {
                VoiceOverlay.drawThinking(canvas,paint,0,0,r,(android.os.SystemClock.uptimeMillis()-startMs)/1000f);
            } else if(live || busy) {
                paint.setStyle(Paint.Style.STROKE);
                float e=Math.max(smoothEnergy,active && !busy ? Math.min(1f,level/9000f) : 0.25f);
                for(int i=-2;i<=2;i++) {
                    float centerWeight=1f-Math.abs(i)*0.18f;
                    float wave=(float)Math.sin(wavePhase*(busy ? 2.2f : 2.6f)+i*1.15f)*0.5f+0.5f;
                    float amp=busy ? (0.12f+0.14f*wave) : (0.10f+(0.12f+0.30f*e)*(0.35f+0.65f*wave));
                    float h=r*Math.min(0.42f,amp*centerWeight);
                    canvas.drawLine(i*r*.21f,-h,i*r*.21f,h,paint);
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
