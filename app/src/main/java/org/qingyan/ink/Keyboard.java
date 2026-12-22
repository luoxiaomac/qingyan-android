// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.Paint;
import android.graphics.Canvas;
import android.graphics.drawable.*;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.util.Locale;
import org.qingyan.ink.Appearance.Shortcut;

final class Keyboard extends LinearLayout {
    private static final String[][] SYMBOLS={
        {"，。？！、：；@“”","（）…—～#/_.·","《》【】「」%＋"},
        {"！，。？、：；…—·","“”‘’《》【】～","（）「」『』￥"},
        {"!@#$%^&*()","[]{}<>/\\|","~:;\"'?!"},
        {"＋−×÷＝≠≈≤≥±","∞√π∑∫∂∏∆°","‰²³½¼¾%"},
        {"①②③④⑤⑥⑦⑧⑨⑩","ⅠⅡⅢⅣⅤⅥⅦⅧⅨ","⑴⑵⑶⑷⑸⑹⑺"},
        {"★☆♥♡◆◇●○■□","↑↓←→↔↗↘✓✗","※©®™€£¥"}
    };
    int group;
    private int selectedTab=-1;
    private final TextView[] completions=new TextView[3];
    private LinearLayout quickBar;
    private String[] quickSet;
    private void quickTools(String[] labels) {
        if(quickSet==labels) return;
        quickSet=labels;
        quickBar.removeAllViews();
        quickBar.setVisibility(labels==null?GONE:VISIBLE);
        if(labels==null) return;
        for(int i=0;i<=labels.length;i++) {
            int index=i;
            boolean close=i==labels.length;
            TextView item=text(close?"×":labels[i],close?19:13,close?muted:accent);
            item.setBackground(new InsetDrawable(pillState(paper,active,12,0),dp(3),dp(5),dp(3),dp(5)));
            if(close) item.setContentDescription("关闭快捷操作");
            orderedTap(item,v->{
                KeyGrid.feedback(v);
                if(close) ime.dismissQuick(); else ime.quickAction(labels,index);
            });
            quickBar.addView(item,close?new LayoutParams(dp(40),-1):new LayoutParams(0,-1,1));
        }
    }

    private TextView pill,draftText,target,submit,mark;
    private final java.util.EnumMap<Shortcut,TextView> buttons=new java.util.EnumMap<>(Shortcut.class);
    private int mask;
    private String modeLabel="",shortLabel="";
    private void addShortcut(Shortcut item,int icon,Runnable perform) {
        boolean emphasized=item==Shortcut.VOICE;
        TextView button=icon==0?text("文A",13,muted):toolIcon(icon,item.label,emphasized?accent:muted);
        button.setContentDescription(item.label);
        if(icon==0) {
            button.setTypeface(medium);
            button.setBackground(new InsetDrawable(pillState(0,accentSoft,11,0),dp(2),dp(5),dp(2),dp(5)));
        } else if(emphasized) {
            button.setBackground(new InsetDrawable(pillState(accentSoft,active,13,0),dp(3),dp(6),dp(3),dp(6)));
        }
        orderedTap(button,v->{
            KeyGrid.feedback(v);
            closePanel();
            perform.run();
        });
        buttons.put(item,button);
        idle.addView(button,new LayoutParams(dp(emphasized?46:narrow?35:40),-1));
    }
    void readToolbar() {
        mask=Appearance.toolbar(Cloud.prefs(ime));
    }
    private LinearLayout draftBar,draftBox,tabs,setup;
    private TextView draftMode;
    boolean draftVisible() { return draftBox.getVisibility()==VISIBLE; }
    private void settings(int section) {
        closePanel();
        ime.startActivity(new android.content.Intent(ime,MainActivity.FromKeyboard.class)
                .putExtra("section",section).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK |
                        android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP));
    }
    void offerTranslation() {
        if(setup==null) {
            setup=line();
            setup.setBackground(barSurface());
            TextView dismiss=toolIcon(KeyArt.CLOSE,"返回键盘",muted);
            orderedTap(dismiss,v->dismissSetup());
            setup.addView(dismiss,dp(42),-1);
            TextView message=text("",13,ink);
            message.setGravity(Gravity.CENTER_VERTICAL);
            setup.addView(message,new LayoutParams(0,-1,1));
            TextView go=text("去设置",14,accent);
            go.setBackground(new InsetDrawable(pillState(accentSoft,active,12,0),dp(6),dp(5),dp(6),dp(5)));
            orderedTap(go,v->{dismissSetup();settings(MainActivity.TRANSLATE);});
            setup.addView(go,dp(82),-1);
            addView(setup,indexOfChild(idle),new LayoutParams(-1,dp(40)));
        }
        android.content.SharedPreferences prefs=Cloud.prefs(ime);
        boolean first=!prefs.getBoolean("translationTip",false);
        ((TextView)setup.getChildAt(1)).setText(first?"文A · 选模型，填密钥":"文A · 尚未启用");
        if(first) prefs.edit().putBoolean("translationTip",true).apply();
        idle.setVisibility(GONE);
        setup.setVisibility(VISIBLE);
    }
    private void dismissSetup() {
        if(setup!=null && setup.getVisibility()==VISIBLE) {
            setup.setVisibility(GONE);
            idle.setVisibility(VISIBLE);
        }
    }
    private VoicePanel voicePanel;
    private VoiceOverlay voiceOverlay;
    private void openVoice() {
        if(!ime.toolsAllowed()) return;
        closePanel();
        rows.cancelPresses();
        rows.setVisibility(GONE);
        idle.setVisibility(GONE);
        int height=gridHeight+dp(40);
        voicePanel=new VoicePanel(ime,height,theme,()->settings(MainActivity.SPEAK),()->{
            closePanel();
            ime.render();
        });
        addView(voicePanel,-1,height);
    }
    private String voiceLabel() {
        return ime.waitingVoice() ? "识别中…"
            : ime.cancellingVoice() ? "松开取消"
            : ime.startingSpaceSpeech() ? "准备中…"
            : "上滑取消";
    }
    void audio(int level,String text) {
        if(voicePanel!=null) voicePanel.level(level);
        else {
            if(voiceOverlay!=null && voiceOverlay.isShown()) voiceOverlay.updateLevel(level);
            if(text!=null) {
                status.setText(text);
                if(spaceKey!=null) spaceKey.setText(text);
            } else if(spaceKey!=null && ime.waitingVoice()) spaceKey.setText("识别中…");
        }
    }
    void voiceState() {
        if(voiceOverlay!=null && voiceOverlay.isShown())
            voiceOverlay.show(ime.cancellingVoice(),ime.waitingVoice(),ime.startingSpaceSpeech());
    }
    void voiceTranscript(String text) {
        if(voiceOverlay!=null && voiceOverlay.isShown()) voiceOverlay.setTranscript(text);
    }
    void reloadNineRail() {
        for(PageViews pv:pages) if(pv!=null && pv.leftRail!=null) pv.leftRail.reloadMarks();
    }
    private void toolbar(int bar) {
        readToolbar();
        addShortcut(Shortcut.LAYOUT,KeyArt.KEYS,()->openPanel(4));
        addShortcut(Shortcut.EMOJI,KeyArt.SMILE,()->openPanel(2));
        addShortcut(Shortcut.CLIPS,KeyArt.CLIP,()->openPanel(1));
        addShortcut(Shortcut.EDIT,KeyArt.EDIT,()->openPanel(0));
        addShortcut(Shortcut.TRANSLATE,0,()->ime.tool("new"));
        addShortcut(Shortcut.VOICE,KeyArt.MIC,this::openVoice);
        addShortcut(Shortcut.HIDE,KeyArt.HIDE,()->ime.requestHideSelf(0));
        pill=text("",15,accent);
        pill.setTypeface(medium);
        pill.setBackground(new InsetDrawable(pillState(paper,active,16,accent),dp(2),dp(4),dp(2),dp(4)));
        orderedTap(pill,v -> ime.tool("otp"));
        idle.addView(pill,new LayoutParams(0,dp(40),1));
        draftBar=line();
        draftBar.setBackground(barSurface());
        draftBar.setPadding(dp(6),0,dp(6),0);
        TextView exit=toolIcon(KeyArt.CLOSE,"放弃草稿或取消请求",muted);
        exit.setContentDescription("放弃草稿或取消请求");
        orderedTap(exit,v -> ime.tool("close"));
        draftBox=line();
        draftBox.setBackground(barSurface());
        draftBox.setPadding(dp(9),dp(6),dp(4),0);
        draftBox.setVisibility(GONE);
        target=text("",14,accent);
        target.setTypeface(medium);
        orderedTap(target,v -> ime.tool("target"));
        target.setBackground(new InsetDrawable(pillState(accentSoft,active,11,0),dp(2),dp(5),dp(2),dp(5)));
        draftBar.addView(target,dp(90),-1);
        draftMode=text("",12,muted);
        draftMode.setEllipsize(TextUtils.TruncateAt.END);
        draftBar.addView(draftMode,new LayoutParams(0,-1,1));
        draftText=text("",15,ink);
        draftText.setGravity(Gravity.CENTER_VERTICAL);
        draftText.setHint("输入中文");
        draftText.setHintTextColor(muted);
        draftText.setEllipsize(TextUtils.TruncateAt.START);
        draftText.setBackground(borderedBox(paper,11,divider));
        draftText.setPadding(dp(10),0,dp(10),0);
        draftBox.addView(draftText,new LayoutParams(0,-1,1));
        draftBox.addView(exit,dp(39),-1);
        addView(draftBox,0,new LayoutParams(-1,dp(46)));
        submit=text("翻译",14,accent);
        submit.setTypeface(medium);
        submit.setBackground(new InsetDrawable(pillState(accentSoft,active,12,0),dp(4),dp(5),dp(2),dp(5)));
        orderedTap(submit,v -> ime.tool("translate"));
        draftBar.addView(submit,dp(72),-1);
        addView(draftBar,-1,dp(bar));
        tabs=line();
        tabs.setBackground(barSurface());
        tabs.setPadding(dp(4),0,dp(4),0);
        String[] names={"常用","中文","英文","数学","序号","特殊"};
        for(int i=0;i<names.length;i++) {
            int at=i;
            TextView tab=text(names[i],14,ink);
            orderedTap(tab,v -> { group=at; ime.rebuild(); });
            tabs.addView(tab,new LayoutParams(0,dp(40),1));
        }
        addView(tabs,-1,dp(bar));
    }
    void tools(boolean allowed,String otp,String draft,int language,boolean sending,boolean recording,
               boolean hasMic,boolean symbols) {
        boolean offer=allowed && hasMic && ime.spaceSpeech() && !sending && !recording && draft==null && !ime.hasPending();
        if(spaceMic!=offer && spaceKey!=null) {
            spaceMic=offer;
            spaceKey.invalidate();
        }
        quickTools(allowed && !symbols && deck==null && (voicePanel==null || ime.hasReceipt())?ime.quickLabels():null);
        if(voicePanel!=null) {
            int h=gridHeight+(quickSet==null?dp(40):0);
            if(voicePanel.getLayoutParams().height!=h) {
                voicePanel.getLayoutParams().height=h;
                voicePanel.requestLayout();
            }
            if(!allowed) closePanel();
            else {
                voicePanel.state(recording && !ime.waitingVoice(),sending || ime.waitingVoice());
                idle.setVisibility(GONE);
                rows.setVisibility(GONE);
                return;
            }
        }
        if(spaceKey!=null && !recording && !normalSpace.contentEquals(spaceKey.getText())) spaceKey.setText(normalSpace);
        if(spaceKey!=null && recording) spaceKey.setText(voiceLabel());
        if(recording && voicePanel==null) {
            if(voiceOverlay==null) {
                voiceOverlay=new VoiceOverlay(ime,theme);
                rows.addView(voiceOverlay,new FrameLayout.LayoutParams(-1,-1));
            }
            voiceOverlay.bringToFront();
            voiceOverlay.show(ime.cancellingVoice(),ime.waitingVoice(),ime.startingSpaceSpeech());
        } else if(voiceOverlay!=null) {
            voiceOverlay.hide();
        }
        boolean writing=draft!=null, voice=sending && !writing;
        boolean hint=otp!=null && !writing && !sending && !recording;
        tabs.setVisibility(symbols ? VISIBLE:GONE);
        if(symbols && selectedTab!=group) {
            selectedTab=group;
            for(int i=0;i<tabs.getChildCount();i++) {
                TextView tab=(TextView)tabs.getChildAt(i);
                tab.setTextColor(i==group?accent:muted);
                tab.setTypeface(i==group?medium:Typeface.DEFAULT);
                tab.setSelected(i==group);
                tab.setBackground(i==group?new InsetDrawable(box(accentSoft,11),dp(3),dp(5),dp(3),dp(5)):null);
            }
        }
        if(setup!=null && setup.getVisibility()==VISIBLE &&
                (!allowed || hint || writing || voice || recording || symbols || ime.hasPending() ||
                Cloud.prefs(ime).contains("secret"))) dismissSetup();
        idle.setVisibility(quickSet==null && !writing && !voice && !symbols && !ime.hasPending() &&
                (setup==null || setup.getVisibility()!=VISIBLE) ? VISIBLE:GONE);
        // The draft stays above both the controls and candidate strip.
        // Reuse the spelling gutter when idle so the keys stay anchored.
        boolean box=writing || voice;
        boolean composing=ime.hasPending();
        draftBox.setVisibility(box?VISIBLE:GONE);
        if(box) {
            int size=dp(46)+(composing?0:previewHeight);
            if(draftBox.getLayoutParams().height!=size) {
                draftBox.getLayoutParams().height=size;
                draftBox.requestLayout();
            }
        }
        int top=box || showingPreview()?0:previewHeight;
        Drawable background=top==0?typingSurface:idleSurface;
        if(getBackground()!=background || getPaddingTop()!=top) {
            // InsetDrawable installs its own padding when set as the background.
            setBackground(background);
            fitEdges(top);
        }
        draftBar.setVisibility(box && !symbols && !composing?VISIBLE:GONE);
        if(writing || voice) {
            target.setVisibility(voice?GONE:VISIBLE);
            target.setText(Cloud.LANG[language].split("（")[0]+" ▾");
            target.setContentDescription("译成"+Cloud.LANG[language]);
            String hintText=ime.automatic()?"输入要翻译的中文":"输入中文，点翻译上屏";
            if(!hintText.contentEquals(draftText.getHint())) draftText.setHint(hintText);
            draftMode.setText(voice?"听写":ime.automatic()?"停顿后自动翻译上屏":"手动上屏");
            String value=voice?"正在识别…":draft;
            if(!value.contentEquals(draftText.getText())) draftText.setText(value);
            submit.setText(voice?"":sending?"翻译中":"翻译");
            if(enterKey!=null && writing) { enterKey.setText("翻译"); enterKey.setContentDescription("立即翻译上屏"); }
        } else if(draftText.length()>0) draftText.setText("");
        String[] tips=ime.englishTips();
        boolean suggesting=allowed && !hint && !writing && !voice && !recording && !symbols && tips.length>0;
        for(int i=0;i<completions.length;i++) {
            TextView v=completions[i];
            boolean show=suggesting && i<tips.length;
            v.setVisibility(show?VISIBLE:GONE);
            if(show && !tips[i].contentEquals(v.getText())) v.setText(tips[i]);
        }
        int count=0;
        for(java.util.Map.Entry<Shortcut,TextView> entry:buttons.entrySet()) {
            Shortcut item=entry.getKey();
            boolean visible=(!suggesting || item==Shortcut.HIDE) && (mask&item.bit())!=0 && !hint && !recording &&
                    (allowed || item==Shortcut.HIDE);
            if(visible) count++;
            entry.getValue().setVisibility(visible?VISIBLE:GONE);
        }
        boolean allowedTools=allowed && !writing && !voice && !recording && !symbols;
        boolean menu=ime.layoutAllowed() && !symbols;
        if(!menu || hint) closePanel();
        String toolLabel=allowedTools?"工具":"轻言";
        if(!toolLabel.contentEquals(mark.getText())) mark.setText(toolLabel);
        mark.setClickable(menu);
        mark.setVisibility(hint || (!menu && narrow && hasMic)?GONE:VISIBLE);
        pill.setVisibility(hint?VISIBLE:GONE);
        if(hint) pill.setText("验证码  "+otp);
        else if(pill.length()>0) pill.setText("");
        
        String next=allowedTools && !hint ? ime.prediction() : "";
        boolean layouts=buttons.get(Shortcut.LAYOUT).getVisibility()==VISIBLE;
        status.setVisibility(hint || suggesting?GONE:VISIBLE);
        status.setClickable(!next.isEmpty());
        if(!next.isEmpty()) status.setText("接 "+next);
        else {
            String label=layouts && ime.available()?"":(count>=5 || narrow)?shortLabel:modeLabel;
            if(!label.contentEquals(status.getText())) status.setText(label);
        }
        if(recording) status.setText(voiceLabel());
        else if(voice || writing) status.setText(voice?"听写":"翻译草稿");
    }

    private final QingyanService ime;
    private final Appearance theme;
    private final int confirm,confirmDown,rim,bar,divider,highlight,accentSoft;
    private final int ink, muted, accent, paper, control, active, surface;
    private final int subMuted;
    private final LinearLayout idle, composition, strip, panel;
    private final KeyGrid rows;
    private LinearLayout page;
    private final int gridHeight;
    final int previewHeight;
    private final Drawable idleSurface,typingSurface;
    boolean showingPreview() { return composition.getVisibility()==VISIBLE; }
    private void preview(boolean visible) {
        if(visible==showingPreview()) return;
        composition.setVisibility(visible?VISIBLE:GONE);
        // tools() applies the shared spelling and translation insets after show().
    }

    // Some gesture navigation implementations attach an IME button strip
    // over our window while reporting zero navigation insets. Measure only
    // the part overlapping this board, leaving already fitted windows alone.
    private final int[] location=new int[2];
    private int bottomOverlap;
    int bottomOverlap() { return bottomOverlap; }
    private final ViewTreeObserver.OnGlobalLayoutListener fitNavigation=this::fitNavigation;
    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnGlobalLayoutListener(fitNavigation);
    }
    @Override protected void onDetachedFromWindow() {
        dismissCandidate();
        getViewTreeObserver().removeOnGlobalLayoutListener(fitNavigation);
        super.onDetachedFromWindow();
    }
    private void fitEdges(int top) {
        int side=Math.round(.8f*unit);
        setPadding(side,top,side,dp(9)+bottomOverlap);
    }
    private void fitNavigation() {
        View root=getRootView();
        if(!(root instanceof ViewGroup) || getHeight()==0) return;
        ViewGroup decor=(ViewGroup)root;
        int boundary=root.getHeight();
        for(int i=0;i<decor.getChildCount();i++) {
            View child=decor.getChildAt(i);
            if(child.getVisibility()!=VISIBLE || child.getBottom()!=root.getHeight() ||
                    child.getWidth()<getWidth()/2 || child.getHeight()>dp(100)) continue;
            if(child.getId()==android.R.id.navigationBarBackground ||
                    "NavigationBarFrame".equals(child.getClass().getSimpleName()))
                boundary=Math.min(boundary,child.getTop());
        }
        getLocationInWindow(location);
        int overlap=Math.max(0,location[1]+getHeight()-boundary);
        if(overlap==bottomOverlap) return;
        bottomOverlap=overlap;
        fitEdges(getPaddingTop());
    }

    private final boolean narrow;
    private boolean nineGrid;
    private final HorizontalScrollView scroll;
    private final TextView status, spelling, raw;
    private boolean editing;
    private String[] current;
    private boolean keypad;
    private final TextView[] candidates = new TextView[16];
    private final TextView[] shortcuts = new TextView[2];
    private final int[] shortcutIndex = new int[2];
    private Session.Page quickPage;
    private final int baseCount=candidates.length+shortcuts.length;
    private final java.util.List<KeyFace> letters = new java.util.ArrayList<>();
    private KeyFace shiftKey, splitKey, retry;
    private TextView segments, edit;
    private View expand;
    private boolean expanded;
    private boolean browsing;
    private int nextPage;
    private boolean picking;
    private boolean spaceMic;
    private KeyFace enterKey,spaceKey;
    private String normalSpace;
    private String defaultEnter;

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    private GradientDrawable box(int color, int radius) {
        GradientDrawable b = new GradientDrawable();
        b.setColor(color);
        b.setCornerRadius(dp(radius));
        return b;
    }

    private GradientDrawable borderedBox(int color, int radius, int stroke) {
        GradientDrawable b = box(color, radius);
        if (stroke != 0) b.setStroke(Math.max(1, Math.round(unit * .75f)), stroke);
        return b;
    }

    private StateListDrawable pillState(int normal, int pressed, int radius, int stroke) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, box(pressed, radius));
        s.addState(new int[]{}, borderedBox(normal, radius, stroke));
        return s;
    }

    private Drawable barSurface() {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bar);
        GradientDrawable line = new GradientDrawable();
        line.setColor(divider);
        LayerDrawable layer = new LayerDrawable(new Drawable[]{bg, line, line});
        int px = Math.max(1, Math.round(unit * .5f));
        layer.setLayerGravity(1, Gravity.TOP);
        layer.setLayerHeight(1, px);
        layer.setLayerGravity(2, Gravity.BOTTOM);
        layer.setLayerHeight(2, px);
        return layer;
    }

    private TextView text(String label, int size, int color) {
        return label(new TextView(ime),label,size,color);
    }

    private TextView label(TextView v,String label,int size,int color) {
        v.setGravity(Gravity.CENTER);
        v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, size);
        v.setTextColor(color);
        v.setSingleLine(true);
        v.setText(label);
        v.setIncludeFontPadding(false);
        return v;
    }

    private LinearLayout line() {
        LinearLayout l = new LinearLayout(ime);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setMotionEventSplittingEnabled(true);
        return l;
    }

    // View can post a click behind the next MotionEvent. If a new key lands
    // before a queued layout change, rebuilding the grid cancels that key.
    // Complete the tap on UP like KeyGrid; accessibility still uses performClick.
    private TextView heldWord;
    private String heldCode,heldLabel;
    private android.app.AlertDialog wordMenu;

    private boolean sameCandidate(TextView key) {
        return key==heldWord && heldLabel.contentEquals(key.getText()) && heldCode.equals(ime.pending.all());
    }
    private void holdCandidate() {
        TextView key=heldWord;
        if(key!=null && key.isPressed() && key.isShown() && sameCandidate(key)
                && key.performLongClick()) key.setPressed(false);
    }
    private final Runnable candidateTimer=this::holdCandidate;
    private void releaseCandidate() {
        removeCallbacks(candidateTimer);
        if(heldWord!=null) heldWord.setPressed(false);
        heldWord=null;
        heldCode=heldLabel=null;
    }
    void dismissCandidate() {
        releaseCandidate();
        if(wordMenu!=null) wordMenu.dismiss();
        wordMenu=null;
    }

    private void orderedTap(View v, View.OnClickListener listener) {
        v.setOnClickListener(listener);
        v.setOnTouchListener((key, event) -> {
            if (!key.isClickable() || !key.isEnabled()) return false;
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                if(key.isLongClickable() && key instanceof TextView && !picking) {
                    releaseCandidate();
                    ime.freezeRanking();
                    heldWord=(TextView)key;
                    heldCode=ime.pending.all();
                    heldLabel=heldWord.getText().toString();
                    postDelayed(candidateTimer,android.view.ViewConfiguration.getLongPressTimeout());
                }
                key.setPressed(true);
                return true;
            }
            if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_POINTER_DOWN
                    || event.getX() < 0 || event.getX() >= key.getWidth()
                    || event.getY() < 0 || event.getY() >= key.getHeight()) {
                if(key==heldWord) releaseCandidate();
                key.setPressed(false);
            } else if (action == MotionEvent.ACTION_UP) {
                boolean click=key.isPressed() && (key!=heldWord || sameCandidate(heldWord));
                if(key==heldWord) releaseCandidate();
                key.setPressed(false);
                if (click && (android.os.Build.VERSION.SDK_INT < 33 ||
                        (event.getFlags() & MotionEvent.FLAG_CANCELED) == 0)) key.performClick();
            }
            return true;
        });
    }

    private void action(View v, String code) {
        orderedTap(v, key -> {
            KeyGrid.feedback(key);
            ime.key(code);
        });
    }

    Keyboard(QingyanService context) {
        super(context);
        ime = context;
        boolean dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        Appearance colors=Appearance.resolve(Cloud.prefs(ime),dark);
        theme=colors;
        ink=colors.ink; muted=colors.muted; accent=colors.accent; paper=colors.paper;
        control=colors.control; active=colors.active; surface=colors.surface; rim=colors.rim;
        confirmDown=colors.confirmDown; confirm=colors.confirm;
        bar=colors.bar; divider=colors.divider; highlight=colors.highlight; accentSoft=colors.accentSoft;
        subMuted=(muted & 0x00ffffff) | ((Math.round(((muted>>>24)&255)*.78f))<<24);

        setOrientation(VERTICAL);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        setMotionEventSplittingEnabled(true);
        Configuration config = getResources().getConfiguration();
        boolean wide = config.orientation == Configuration.ORIENTATION_LANDSCAPE;
        narrow = config.screenWidthDp < 360;
        int height = config.screenHeightDp;
        // Reference portrait measurements at 420 dpi: 543 px of keys at
        // 2184 px and 600 at 2400. Split once, so row rounding never drifts.
        WindowManager wm=ime.getSystemService(WindowManager.class);
        int screen;
        if(android.os.Build.VERSION.SDK_INT>=30) screen=wm.getMaximumWindowMetrics().getBounds().height();
        else {
            android.graphics.Point size=new android.graphics.Point();
            wm.getDefaultDisplay().getRealSize(size);
            screen=size.y;
        }
        int baseHeight=wide ? dp(4*Math.max(34,Math.min(42,height/9))) :
                Math.max(dp(4*42),Math.min(dp(4*62),Math.round((screen-dp(48))*.264f)));
        int percent=Math.max(85,Math.min(125,Cloud.prefs(ime).getInt("height",100)));
        gridHeight=Math.max(dp(wide?120:152),Math.round(baseHeight*percent/100f));
        // Keep the grid and window fixed while the spelling strip comes and goes.
        previewHeight=dp(wide ? 21:26);
        typingSurface=new ColorDrawable(surface);
        idleSurface=new InsetDrawable(new ColorDrawable(surface),0,previewHeight,0,0);
        setBackground(typingSurface);
        fitEdges(0);
        int barHeight = 40;
        idle = line();
        idle.setBackground(barSurface());
        idle.setPadding(dp(4),0,dp(3),0);
        mark = toolIcon(KeyArt.TOOLS,"轻言",accent);
        mark.setOnClickListener(v -> {
            if(deck!=null) closePanel();
            else openPanel(3);
        });
        mark.setContentDescription("工具菜单");
        mark.setTypeface(Typeface.DEFAULT_BOLD);
        idle.addView(mark,dp(42),-1);
        status = text("",13,muted);
        status.setOnClickListener(v->{
            String label=status.getText().toString();
            if(label.startsWith("接 ")) ime.acceptPrediction(label.substring(2));
        });
        status.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        status.setPadding(dp(8),0,0,0);
        idle.addView(status, new LayoutParams(0,-1,1.35f));
        status.setEllipsize(TextUtils.TruncateAt.END);
        for(int i=0;i<completions.length;i++) {
            TextView v=completions[i]=text("",15,i==0?accent:ink);
            v.setEllipsize(TextUtils.TruncateAt.END);
            v.setVisibility(GONE);
            orderedTap(v,key->ime.completeEnglish(v.getText().toString()));
            idle.addView(v,new LayoutParams(0,-1,1));
        }
        toolbar(barHeight);
        addView(idle,-1,dp(barHeight));
        quickBar=line();
        quickBar.setBackground(barSurface());
        quickBar.setVisibility(GONE);
        addView(quickBar,-1,dp(barHeight));

        composition = new LinearLayout(ime);
        composition.setOrientation(VERTICAL);
        composition.setBackground(barSurface());
        LinearLayout preview = line();
        scroll = new HorizontalScrollView(ime);
        spelling = text("",14,accent);
        spelling.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        spelling.setPadding(dp(10),0,dp(6),0);
        spelling.setEllipsize(TextUtils.TruncateAt.START);
        spelling.setOnLongClickListener(v->{
            String[] parts=ime.editableSounds();
            if(parts==null) return false;
            KeyGrid.feedback(v);
            String code=ime.pending.all();
            String[] labels=new String[parts.length];
            for(int i=0;i<parts.length;i++) labels[i]="第 "+(i+1)+" 音　"+parts[i];
            android.app.AlertDialog d=new android.app.AlertDialog.Builder(ime)
                    .setTitle("从哪里开始改读音？")
                    .setItems(labels,(dialog,i)->{
                        if(code.equals(ime.pending.all())) ime.editSound(parts,i);
                    }).create();
            wordMenu=d;
            d.setOnDismissListener(dialog->{ if(wordMenu==d) wordMenu=null; });
            Starter.show(d,this);
            return true;
        });
        orderedTap(spelling, v -> {
            if (!ime.readings.available()) return;
            KeyGrid.feedback(v);
            if (picking) {
                closeEditor();
                return;
            }
            hideShortcuts();
            picking = true;
            expand.setVisibility(GONE);
            segments.setVisibility(GONE);
            edit.setVisibility(VISIBLE);
            edit.setText("返回");
            spelling.setText("选音  ▴");
            String[] labels = ime.readings.menu();
            for (int i = 0; i < candidates.length; ++i) {
                candidates[i].setVisibility(i < labels.length ? VISIBLE : GONE);
                if (i < labels.length) {
                    candidates[i].setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,16);
                    candidates[i].setText(labels[i]);
                }
            }
            for (int i = candidates.length; i < labels.length; ++i) {
                final int index = i;
                option(labels[i], false, () -> ime.selectReading(index));
            }
            placeOptions();
        });
        preview.addView(spelling, new LayoutParams(0,-1,1));
        raw = text("",13,muted);
        raw.setMaxWidth(dp(Math.min(112,config.screenWidthDp/4)));
        raw.setEllipsize(TextUtils.TruncateAt.START);
        raw.setPadding(dp(8),0,dp(8),0);
        orderedTap(raw, v -> {
            KeyGrid.feedback(v);
            ime.choose(raw.getText().toString());
        });
        preview.addView(raw,-2,-1);
        edit = text("改字",13,accent);
        orderedTap(edit, v -> {
            KeyGrid.feedback(v);
            if (picking || editing) closeEditor();
            else editCharacters();
        });
        preview.addView(edit,dp(46),-1);
        TextView clear = toolIcon(KeyArt.ERASE,"清除拼音",muted);
        clear.setContentDescription("清除拼音");
        action(clear,"cancel");
        preview.addView(clear,dp(40),-1);
        composition.addView(preview,-1,dp(wide ? 21 : 26));
        scroll.setHorizontalScrollBarEnabled(false);
        strip = line();
        strip.setPadding(dp(4),0,dp(4),0);
        for (int i=0; i<candidates.length; ++i) {
            TextView v = text("",19,i == 0 ? accent : ink);
            if (i==0) {
                v.setTypeface(medium);
                v.setBackground(new InsetDrawable(pillState(accentSoft,active,10,0),dp(2),dp(4),dp(2),dp(4)));
            } else {
                v.setBackground(new InsetDrawable(pillState(0,accentSoft,10,0),dp(1),dp(4),dp(1),dp(4)));
            }
            v.setMinWidth(dp(46));
            v.setPadding(dp(11),0,dp(11),0);
            final int position = i;
            orderedTap(v, key -> {
                KeyGrid.feedback(key);
                if (picking) ime.selectReading(position);
                else ime.choose(v.getText().toString());
            });
            v.setOnLongClickListener(key -> {
                if (picking) return false;
                String word = v.getText().toString();
                if (!ime.canManageCandidate(word)) return false;
                KeyGrid.feedback(key);
                String code=ime.pending.all();
                boolean canForget=ime.canForgetCandidate(word);
                String[] options=canForget
                        ? new String[]{"置顶该词（设为首选）", "忘记该词（清除学习记录）"}
                        : new String[]{"置顶该词（设为首选）"};
                android.app.AlertDialog d = new android.app.AlertDialog.Builder(ime)
                        .setTitle(word)
                        .setItems(options, (dialog, which) -> {
                            if(!code.equals(ime.pending.all())) return;
                            if (which == 0) ime.pinCandidate(word);
                            else ime.forgetCandidate(word);
                        }).create();
                wordMenu=d;
                d.setOnDismissListener(dialog->{ if(wordMenu==d) wordMenu=null; });
                Starter.show(d, this);
                return true;
            });
            candidates[i] = v;
            strip.addView(v,-2,-1);
        }
        // Two stable whole-sentence slots, then direct access to a prefix.
        // The full picker remains available for all other readings and pages.
        for(int i=0;i<shortcuts.length;i++) {
            TextView v=text("",16,accent);
            v.setTypeface(medium);
            v.setBackground(new InsetDrawable(pillState(paper,active,10,divider),dp(2),dp(4),dp(2),dp(4)));
            v.setMinWidth(dp(46));
            v.setPadding(dp(10),0,dp(10),0);
            v.setVisibility(GONE);
            final int index=i;
            orderedTap(v,key -> {
                KeyGrid.feedback(v);
                ime.segment(quickPage,shortcutIndex[index]);
            });
            shortcuts[i]=v;
            strip.addView(v,2+i,new LayoutParams(-2,-1));
        }
        scroll.addView(strip,-2,-1);
        LinearLayout words=line();
        words.addView(scroll,new LayoutParams(0,-1,1));
        segments=text("",13,accent);
        segments.setTypeface(medium);
        segments.setBackground(new InsetDrawable(pillState(paper,active,10,divider),dp(2),dp(5),dp(2),dp(5)));
        orderedTap(segments,v -> {
            KeyGrid.feedback(v);
            if(nextPage<0) closeEditor();
            else browse(nextPage,filter);
        });
        words.addView(segments,new LayoutParams(dp(50),-1));
        expand=new View(ime) {
            @Override protected void onDraw(Canvas c) {
                art.icon(c,expanded ? KeyArt.COLLAPSE : KeyArt.EXPAND,getWidth()*.5f,getHeight()*.5f,
                        19*unit,isPressed()?ink:accent);
            }
            @Override protected void drawableStateChanged() { super.drawableStateChanged(); invalidate(); }
        };
        expand.setBackground(new InsetDrawable(pillState(accentSoft,active,10,0),dp(4),dp(5),dp(4),dp(5)));
        expand.setContentDescription("展开候选字词");
        orderedTap(expand,v -> {
            KeyGrid.feedback(v);
            if(expanded) closeEditor();
            else if(current.length==0 && ime.pending.canSegment()) browse(0,null);
            else showSentences();
        });
        words.addView(expand,new LayoutParams(dp(40),-1));
        composition.addView(words,new LayoutParams(-1,0,1));
        addView(composition,-1,dp(barHeight)+dp(wide ? 21 : 26));
        rows = new KeyGrid(ime);
        addView(rows,-1,gridHeight);
        panel=new LinearLayout(ime);
        panel.setOrientation(VERTICAL);
        panel.setVisibility(GONE);
        addView(panel,-1,-2);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        // Freeze before hit testing: a late model response must never replace
        // the word, reading or action already beneath the user's finger.
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN || action==MotionEvent.ACTION_POINTER_DOWN) {
            if(editing || picking || e.getY(e.getActionIndex())<rows.getTop()) ime.freezeRanking();
        }
        return super.dispatchTouchEvent(e);
    }

    private void showSentences() {
        if(current==null || expanded) return;
        ime.freezeRanking();
        String[] snapshot=current;
        beginEdit("候选字词");
        raw.setVisibility(GONE);
        expanded=true;
        expand.invalidate();
        expand.setContentDescription("收起候选字词");
        expand.setVisibility(VISIBLE);
        if(ime.pending.canSegment()) option("单字与前段",true,()->browse(0,null));
        option("分词",false,()->{ closeEditor(); ime.key("break"); });
        option("←",false,()->ime.moveCursor(-1));
        option("→",false,()->ime.moveCursor(1));
        option("删除",false,()->ime.key("delete"));
        rows.cancelPresses();
        rows.setVisibility(GONE);
        panel.removeAllViews();
        panel.setPadding(dp(4),dp(3),dp(4),0);
        ScrollView scroller=new ScrollView(ime);
        LinearLayout list=new LinearLayout(ime);
        list.setOrientation(VERTICAL);
        scroller.addView(list,-1,-2);
        int height=gridHeight;
        panel.addView(scroller,-1,height);
        int width=getWidth()>0 ? getWidth() : getResources().getDisplayMetrics().widthPixels;
        int columns=Math.min(5,Math.max(1,width/dp(78)));
        int free=0;
        LinearLayout line=null;
        for(int i=0;i<snapshot.length;i+=2) {
            String word=snapshot[i], sound=snapshot[i+1].replace((char)39,' ');
            int desired=Math.max(dp(64),Math.max(dp(20*word.length()+22),dp(7*sound.length()+18)));
            int span=Math.min(columns,(desired*columns+width-1)/width);
            if(line==null || free<span) {
                if(free>0) gap(line,free);
                line=line();
                list.addView(line,-1,-2);
                free=columns;
            }
            LinearLayout cell=new LinearLayout(ime);
            cell.setOrientation(VERTICAL);
            cell.setGravity(Gravity.CENTER);
            cell.setMinimumHeight(dp(54));
            cell.setPadding(dp(6),dp(6),dp(6),dp(6));
            cell.setBackground(new InsetDrawable(pillState(paper,active,8,i==0?accent:divider),dp(2)));
            TextView title=text(word,18,i==0 ? accent : ink);
            title.setSingleLine(false);
            title.setHorizontallyScrolling(false);
            if(i==0) title.setTypeface(medium);
            cell.addView(title,-1,-2);
            if(!sound.isEmpty()) {
                TextView pronunciation=text(sound,11,muted);
                pronunciation.setEllipsize(TextUtils.TruncateAt.END);
                cell.addView(pronunciation,-1,-2);
            }
            cell.setContentDescription(word+" "+sound);
            orderedTap(cell,v -> {
                if(!expanded || current!=snapshot) return;
                KeyGrid.feedback(v);
                ime.choose(word);
            });
            line.addView(cell,new LayoutParams(0,LayoutParams.WRAP_CONTENT,span));
            free-=span;
        }
        if(snapshot.length==0) list.addView(text("暂无匹配，试试分词或删除一键",14,muted),-1,dp(60));
        if(free>0) gap(line,free);
        panel.setVisibility(VISIBLE);
        placeOptions();
    }

    private void closeEditor() {
        ime.render();
    }

    void limitReached() {
        spelling.setText("已满，请先选词");
        spelling.setContentDescription("已达输入上限，请先选词或退格");
    }

    // A picker filter is temporary. Returning leaves the original reading intact.
    private String filter;
    private void browse(int offset,String soundFilter) {
        Session.Page page=ime.segments(offset,soundFilter);
        filter=soundFilter;
        if(page==null || page.count()==0) {
            closeEditor();
            spelling.setText("请继续输入");
            return;
        }
        beginEdit("单字与前段 · "+(offset/16+1));
        raw.setVisibility(GONE);
        browsing=true;
        segments.setVisibility(VISIBLE);
        nextPage=page.next();
        segments.setText(nextPage<0 ? "收起" : "下页");
        if(offset>0) option("上页",true,()->browse(Math.max(0,offset-16),filter));
        if(keypad && !ime.readings.locked()) {
            option("全部",filter==null,()->browse(0,null));
            for(String sound:ime.sounds()) {
                boolean chosen=sound.equals(filter);
                option(chosen ? sound+" ✓" : sound,chosen,()->browse(0,chosen ? null : sound));
            }
        } else if(keypad) {
            option(ime.readings.pin().replace((char)39,' ')+" ✓",true,()->{
                ime.selectReading(0);
                browse(0,null);
            });
        } else {
            TextView tip=text("点选前段或单字",15,muted);
            tip.setPadding(dp(10),0,0,0);
            strip.addView(tip,-2,-1);
        }
        rows.cancelPresses();
        rows.setVisibility(GONE);
        panel.removeAllViews();
        panel.setPadding(dp(4),dp(3),dp(4),0);
        int height=gridHeight;
        for(int r=0;r<4;r++) {
            LinearLayout line=line();
            panel.addView(line,-1,height*(r+1)/4-height*r/4);
            for(int c=0;c<4;c++) {
                final int index=4*r+c;
                if(index>=page.count()) { gap(line,1); continue; }
                String word=page.word(index), py=page.spelling(index).replace((char)39,' ');
                LinearLayout cell=new LinearLayout(ime);
                cell.setOrientation(VERTICAL);
                cell.setGravity(Gravity.CENTER);
                cell.setContentDescription(word+" "+py);
                cell.setBackground(new InsetDrawable(pillState(paper,active,8,divider),dp(2)));
                TextView value=text(word, word.length()>3 ? 15 : 18,ink);
                value.setTypeface(medium);
                value.setEllipsize(TextUtils.TruncateAt.END);
                cell.addView(value,-1,-2);
                if(height>=dp(176)) {
                    TextView sound=text(py,11,muted);
                    sound.setEllipsize(TextUtils.TruncateAt.END);
                    cell.addView(sound,-1,-2);
                }
                orderedTap(cell,v->{ KeyGrid.feedback(v); ime.segment(page,index); });
                line.addView(cell,new LayoutParams(0,-1,1));
            }
        }
        panel.setVisibility(VISIBLE);
        if(getWidth()>0) {
            panel.measure(MeasureSpec.makeMeasureSpec(getWidth(),MeasureSpec.EXACTLY),
                          MeasureSpec.makeMeasureSpec(height,MeasureSpec.EXACTLY));
            panel.layout(0,rows.getTop(),getWidth(),rows.getTop()+height);
        }
        placeOptions();
    }

    private void beginEdit(String label) {
        ime.freezeRanking();
        expand.setVisibility(GONE);
        expanded=false;
        segments.setVisibility(GONE);
        edit.setVisibility(VISIBLE);
        hideShortcuts();
        editing = true;
        edit.setText("返回");
        spelling.setText(label);
        spelling.setClickable(false);
        spelling.setLongClickable(false);
        spelling.setContentDescription(label);
        if (strip.getChildCount() > baseCount)
            strip.removeViews(baseCount,strip.getChildCount()-baseCount);
        for (TextView v : candidates) v.setVisibility(GONE);
        scroll.scrollTo(0,0);
    }

    private void option(String value, boolean active, Runnable apply) {
        TextView v = text(value, 19, active ? accent : ink);
        v.setMinWidth(dp(46));
        v.setPadding(dp(10),0,dp(10),0);
        orderedTap(v, view -> { KeyGrid.feedback(view); apply.run(); });
        strip.addView(v,-2,-1);
    }

    // An explicit menu change replaces views in the scroll container. A tap
    // can arrive before the next traversal. Prepare the new hit boxes now.
    // Leave normal typing on the default coalesced layout path.
    private void placeOptions() {
        if (scroll.getHeight() > 0) {
            strip.measure(MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED),
                    MeasureSpec.makeMeasureSpec(scroll.getHeight(),MeasureSpec.EXACTLY));
            strip.layout(0,0,strip.getMeasuredWidth(),strip.getMeasuredHeight());
        }
        scroll.scrollTo(0,0);
    }

    private void editCharacters() {
        beginEdit("点要改的字");
        String[] py = current[1].split("'");
        for (int i=0; i<py.length; ++i) {
            final int at = i;
            option(current[0].substring(i,i+1),false,() -> editSyllable(at,py[at]));
        }
        placeOptions();
    }

    private void editSyllable(int at, String py) {
        String before = current[0].substring(at,at+1);
        String[] variants = ime.variants(keypad,py);
        if (variants == null) { closeEditor(); return; }
        beginEdit("替换「" + before + "」");
        for (String value : Revision.options(keypad,current,at,variants)) {
            String ch = value.substring(0,1), reading = value.substring(1);
            option(ch, ch.equals(before), () -> ime.revise(at,ch,reading));
        }
        placeOptions();
    }

    private void hideShortcuts() {
        quickPage=null;
        for(TextView chip:shortcuts) chip.setVisibility(GONE);
    }

    private void prefixes(String code) {
        if(code.length()<4 || !ime.pending.canSegment() || ime.pending.moving()) return;
        Session.Page page=ime.segments(0,null);
        if(page==null) return;
        int n=0;
        for(int i=0;i<page.count() && n<shortcuts.length;i++) {
            if(page.length(i)>=code.length()) continue;
            String word=page.word(i);
            if(word.length()>4 || (n>0 && word.contentEquals(shortcuts[0].getText()))) continue;
            if(n>0 && word.length()==1) break;
            quickPage=page;
            shortcutIndex[n]=i;
            TextView target=shortcuts[n++];
            target.setText(word);
            target.setContentDescription("确认前段 "+word);
            target.setVisibility(VISIBLE);
        }
    }

    void show(boolean nine, boolean english, boolean restricted, String code, String[] items) {
        current = items;
        showRail(!code.isEmpty());
        hideShortcuts();
        if(browsing || expanded) {
            expanded=false;
            panel.setVisibility(GONE);
            panel.removeAllViews();
            rows.setVisibility(VISIBLE);
            browsing=false;
            filter=null;
        }
        edit.setText("改字");
        expand.invalidate();
        expand.setContentDescription("展开候选字词");
        expand.setVisibility(code.isEmpty()?GONE:VISIBLE);
        segments.setVisibility(GONE);
        if(splitKey!=null) {
            String label="分隔拼音";
            String action=code.isEmpty()?"换行":"重输";
            if(!action.contentEquals(retry.getText())) retry.setText(action);
            retry.setContentDescription(retry.getText());
            splitKey.hint=code.isEmpty()?null:"1";
            splitKey.setText(code.isEmpty()?"1":"分隔");
            splitKey.setContentDescription(code.isEmpty()?"数字 1":label);
        }
        keypad = nine;
        if (editing) {
            editing = false;
            strip.removeViews(baseCount,strip.getChildCount()-baseCount);
            edit.setText("改字");
        }
        edit.setVisibility(Revision.editable(nine,code,items) ? VISIBLE : GONE);
        if (picking) {
            picking = false;
            strip.removeViews(baseCount,strip.getChildCount()-baseCount);
            for (TextView v : candidates) v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,20);
        }
        boolean empty = code.isEmpty();
        if (enterKey != null) {
            String title = empty ? defaultEnter : nine ? "确认" : "原文";
            String face="换行".equals(title) ? "↵" : title;
            if(!face.contentEquals(enterKey.getText())) enterKey.setText(face);
            enterKey.setContentDescription(title);
        }
        idle.setVisibility(empty ? VISIBLE : GONE);
        preview(!empty);
        if (empty) {
            modeLabel=!ime.available()?"词典不可用 · 原文":restricted?"直接输入":english?"English":nine?"九键拼音":"全键拼音";
            shortLabel=!ime.available()?"原文":restricted?"直接":english?"EN":nine?"九键":"全拼";
            spelling.setContentDescription(null);
            raw.setContentDescription(null);
            spelling.setText("");
            raw.setText("");
            for (TextView v : candidates) if(v.length()!=0) v.setText("");
            return;
        }
        String guess = items.length > 1 && !items[1].isEmpty() ? items[1] : code;
        String plain = guess.replace("'", "");
        spelling.setText(nine || plain.equals(code) ? guess.replace('\'', ' ') : code);
        if (code.endsWith("'")) spelling.setText(code);
        if(ime.pending.moving()) {
            int pos=ime.pending.cursor();
            int budget=Math.max(4,(getResources().getConfiguration().screenWidthDp-180)/10);
            int radius=Math.min(8,budget/2);
            int from=Math.max(0,pos-radius),to=Math.min(code.length(),pos+radius);
            spelling.setText((from>0 ? "…" : "")+code.substring(from,pos)+"│"+
                    code.substring(pos,to)+(to<code.length() ? "…" : ""));
        }
        if(!ime.pending.fixed().isEmpty())
            spelling.setText(ime.pending.fixed()+" · "+spelling.getText());
        raw.setText(code);
        raw.setVisibility(nine && items.length > 0 && !ime.pending.moving() ? VISIBLE : GONE);
        raw.setContentDescription("输入原始数字 " + code);

        boolean canPick = nine && ime.readings.available();
        spelling.setClickable(canPick);
        spelling.setLongClickable(canPick && guess.indexOf(39)>=0);
        if (canPick) spelling.append(ime.readings.locked() ? "  ✓ ▾" : "  ▾");
        spelling.setContentDescription((canPick ? "点按选音，长按定位音节 " : "正在输入 ") + code);
        for (int i=0; i<candidates.length; ++i) {
            boolean fallback = i == 0 && items.length == 0;
            boolean present = i*2 < items.length || fallback;
            candidates[i].setVisibility(present ? VISIBLE : GONE);
            if(present) {
                String word=fallback?code:items[2*i];
                if(!word.contentEquals(candidates[i].getText())) candidates[i].setText(word);
            }
        }
        if(nine) prefixes(code);
        if(ime.pending.length()==Composition.LIMIT && !ime.pending.moving()) limitReached();
        scroll.scrollTo(0,0);
    }

    void cancelPresses() { rows.cancelPresses(); }
    void cancelControls() { rows.cancelControls(); }

    private LinearLayout row() {
        LinearLayout l=line();
        l.setPadding(dp(5),0,dp(5),0);
        int i=page.getChildCount();
        page.addView(l,-1,gridHeight*(i+1)/4-gridHeight*i/4);
        return l;
    }

    void setCaps(boolean on,boolean english) {
        for (KeyFace v : letters) {
            String base = (String)v.getTag();
            String label = on || !english ? base.toUpperCase(Locale.ROOT) : base;
            if(!label.contentEquals(v.getText())) { v.setText(label); v.setContentDescription(label); }
        }
        if (shiftKey != null) {
            shiftKey.setText(on ? "⬆" : "⇧");
            shiftKey.setContentDescription(ime.capsLocked?"解除大写锁定":on?"取消大写":"切到大写");
            shiftKey.invalidate();
        }
    }

    private void key(LinearLayout row, String label, String code, float weight, int size, int bg) {
        if (narrow && label.length() >= 3) size = Math.min(14, size);
        KeyFace v = new KeyFace(bg,label,size,code.equals("enter") ? 0xffffffff : ink);
        v.setContentDescription(label);
        if ("enter".equals(code)) { enterKey = v; defaultEnter = label; }
        v.setPadding(0,0,0,0);
        v.setTag(code);
        v.setOnClickListener(key -> ime.key((String)key.getTag()));
        if (code.length() == 1 && code.charAt(0) >= 'a' && code.charAt(0) <= 'z') letters.add(v);
        if (code.equals("shift")) shiftKey = v;
        if (code.equals("delete")) v.setContentDescription("删除");
        if(code.equals("space")) {
            spaceKey=v; spaceMic=false;
            normalSpace=v.getText().toString();
            v.setContentDescription("空格，左右滑动移动光标，长按说话");
        }
        row.addView(v,row.getOrientation()==VERTICAL ? new LayoutParams(-1,0,weight)
                : new LayoutParams(0,-1,weight));
    }

    private void control(LinearLayout r, String title, String code, float weight) {
        key(r,title,code,weight,code.equals("delete") || code.equals("shift") ? 22 : 16,control);
    }

    private final KeyArt art=new KeyArt();
    private final Paint fill=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.Rect glyphBounds=new android.graphics.Rect();
    private final Paint print=new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Typeface medium=Typeface.create("sans-serif-medium",Typeface.NORMAL);
    private final float unit=getResources().getDisplayMetrics().density;

    private TextView toolIcon(int icon,String title,int color) {
        TextView view=new TextView(ime) {
            @Override protected void onDraw(Canvas c) {
                if(icon==KeyArt.TOOLS && !isClickable()) { super.onDraw(c); return; }
                int saved=c.save();
                c.translate(getScrollX(),getScrollY());
                art.icon(c,icon,getWidth()*.5f,getHeight()*.5f,(getParent()==idle?19:22)*unit,isPressed()?accent:color);
                c.restoreToCount(saved);
            }
            @Override protected void drawableStateChanged() {
                super.drawableStateChanged();
                invalidate();
            }
        };
        label(view,title,15,color);
        view.setHorizontallyScrolling(false);
        return view;
    }

    // Keep the platform click, long-click and accessibility node, but record
    // the cap, its legends and its action as one hardware display list.
    private final class KeyFace extends View {
        final int face;
        int capFace;
        String hint;
        private String faceLabel;
        private float size;
        private int color;
        KeyFace(int face,String label,int size,int color) {
            super(Keyboard.this.ime);
            this.face=face;
            this.capFace=face;
            this.faceLabel=label;
            this.size=size*unit;
            this.color=color;
        }
        @Override public CharSequence getAccessibilityClassName() { return Button.class.getName(); }
        String getText() { return faceLabel; }
        void setText(String label) {
            if(!faceLabel.equals(label)) {
                faceLabel=label;
                invalidate();
            }
        }
        @Override protected void drawableStateChanged() {
            super.drawableStateChanged();
            invalidate();
        }
        @Override protected void onDraw(Canvas c) {
            int saved=c.save();
            c.translate(getScrollX(),getScrollY());
            drawFace(c);
            c.restoreToCount(saved);
        }
        private void drawFace(Canvas c) {
            float w=getWidth(),h=getHeight(),x=w*.5f,y=h*.5f;
            float inset=unit*(theme.neumorphic ? 2.4f : 2f);
            float top=unit*(theme.neumorphic ? 3.2f : 3f),base=h-top;
            float radius=Math.min(unit*(theme.neumorphic ? 8.5f : 6.5f),(base-top)*.32f);
            boolean down=isPressed(),action=face==confirm;
            int currentFace=capFace;
            if(theme.neumorphic) {
                if(!down) {
                    // Dual-light soft neumorphic extrusion: diffused bottom-right shadow + top-left ambient lift.
                    fill.setStyle(Paint.Style.FILL);
                    fill.setColor((rim & 0x00ffffff) | (theme.dark ? 0x55000000 : 0x66000000));
                    c.drawRoundRect(inset+unit*1.2f,top+unit*2.0f,w-inset+unit*0.8f,base+unit*1.0f,radius,radius,fill);
                    fill.setColor(rim);
                    c.drawRoundRect(inset+unit*0.6f,top+unit*1.2f,w-inset+unit*0.3f,base+unit*0.3f,radius,radius,fill);
                    if(!action) {
                        fill.setColor(highlight);
                        c.drawRoundRect(inset-unit*0.6f,top-unit*0.9f,w-inset-unit*0.4f,base-unit*0.8f,radius,radius,fill);
                    }
                    fill.setColor(currentFace);
                    c.drawRoundRect(inset,top,w-inset,base-unit*0.4f,radius,radius,fill);
                    // Subtle beveled glass hairline
                    fill.setStyle(Paint.Style.STROKE);
                    float stroke=Math.max(1f,unit*0.7f);
                    fill.setStrokeWidth(stroke);
                    fill.setColor(action ? 0x30ffffff : (theme.dark ? 0x18ffffff : 0x88ffffff));
                    float half=stroke*.5f;
                    c.drawRoundRect(inset+half,top+half,w-inset-half,base-unit*0.4f-half,radius,radius,fill);
                    fill.setStyle(Paint.Style.FILL);
                } else {
                    // Concave inset press state
                    fill.setStyle(Paint.Style.FILL);
                    fill.setColor(action ? confirmDown : active);
                    c.drawRoundRect(inset,top+unit*0.6f,w-inset,base,radius,radius,fill);
                    fill.setStyle(Paint.Style.STROKE);
                    float stroke=Math.max(1.2f,unit*1.0f);
                    fill.setStrokeWidth(stroke);
                    fill.setColor(theme.dark ? 0x66000000 : 0x447c8ea3);
                    float half=stroke*.5f;
                    c.drawRoundRect(inset+half,top+unit*0.6f+half,w-inset-half,base-half,radius,radius,fill);
                    fill.setStyle(Paint.Style.FILL);
                }
            } else {
                if(!down) {
                    fill.setStyle(Paint.Style.FILL);
                    fill.setColor(rim);
                    c.drawRoundRect(inset,top+unit*1.15f,w-inset,base,radius,radius,fill);
                }
                float capTop=top+(down?unit:0), capBottom=base-(down?0:unit);
                fill.setStyle(Paint.Style.FILL);
                fill.setColor(down ? (action?confirmDown:active) : currentFace);
                c.drawRoundRect(inset,capTop,w-inset,capBottom,radius,radius,fill);
                if(!down) {
                    // Sculpted keycap contour: crisp top specular rim in dark themes, subtle hairline on light caps.
                    fill.setStyle(Paint.Style.STROKE);
                    float stroke=Math.max(1f,unit*(theme.dark ? .75f : .55f));
                    fill.setStrokeWidth(stroke);
                    if(action) fill.setColor(0x28ffffff);
                    else if(theme.dark) fill.setColor(currentFace==paper ? highlight : (highlight & 0x00ffffff) | 0x0e000000);
                    else fill.setColor(currentFace==paper ? divider : 0x12000000);
                    float half=stroke*.5f;
                    c.drawRoundRect(inset+half,capTop+half,w-inset-half,capBottom-half,radius,radius,fill);
                    fill.setStyle(Paint.Style.FILL);
                }
            }
            y+=down?unit*.5f:-unit*.5f;
            String tag=(String)getTag();
            CharSequence text=getText();

            int icon="delete".equals(tag)?KeyArt.ERASE:
                    "shift".equals(tag)?("⬆".contentEquals(text)?KeyArt.CAPS:KeyArt.SHIFT):
                    action && "↵".contentEquals(text)?KeyArt.RETURN:0;
            if(icon!=0) {
                int iconColor=color;
                if(icon==KeyArt.CAPS) {
                    fill.setColor(accent);
                    c.drawRoundRect(x-18*unit,y-16*unit,x+18*unit,y+16*unit,8*unit,8*unit,fill);
                    iconColor=surface;
                    if(ime.capsLocked) {
                        fill.setColor(iconColor);
                        c.drawRect(x-8*unit,y+10*unit,x+8*unit,y+12*unit,fill);
                        y-=2*unit;
                    }
                }
                art.icon(c,icon,x,y,Math.min(h*.56f,(action?25:22)*unit),iconColor);
                return;
            }
            boolean space="space".equals(tag);
            boolean mic=space && spaceMic;
            boolean sub=h>=40*unit && (mic || hint!=null);
            boolean alpha=rows.alpha && tag!=null && tag.length()==1 && tag.charAt(0)>='a' && tag.charAt(0)<='z';
            boolean group=rows.t9 && face==paper && !space && hint!=null;
            if(sub) {
                if(mic) art.icon(c,KeyArt.MIC,x,y-h*.257f,12*unit,subMuted);
                else {
                    print.setTypeface(Typeface.DEFAULT);
                    print.setColor(subMuted);
                    print.setTextAlign(Paint.Align.CENTER);
                    print.setTextSize((group?10:9)*unit);
                    if("。".equals(hint) || ".".equals(hint)) {
                        print.getTextBounds(hint,0,1,glyphBounds);
                        c.drawText(hint,x+print.measureText(hint)*.5f-glyphBounds.exactCenterX(),
                                y-h*.245f-glyphBounds.exactCenterY(),print);
                    } else c.drawText(hint,x,y-h*.245f-(print.ascent()+print.descent())*.5f,print);
                }
                y+=h*.103f;
            }
            if(text.length()==0) return;
            print.setTextAlign(Paint.Align.CENTER);
            print.setTypeface(alpha || group || action || (currentFace==paper && face==control) ? medium : Typeface.DEFAULT);
            print.setColor(color);
            float size=alpha?19*unit:space?14.5f*unit:face==control && text.length()>=2?14.5f*unit:this.size;
            print.setTextSize(Math.min(size,h*(sub ? .41f : .54f)));
            float available=w-10*unit,actual=print.measureText(text,0,text.length());
            if(actual>available && available>0) print.setTextSize(print.getTextSize()*available/actual);
            float baseline=y-(print.ascent()+print.descent())*.5f;
            // CJK punctuation can occupy only a corner of its full-width cell.
            if(text.length()==1 && "，。、：；".indexOf(text.charAt(0))>=0) {
                String mark=text.toString();
                print.getTextBounds(mark,0,1,glyphBounds);
                x+=print.measureText(mark)*.5f-glyphBounds.exactCenterX();
                baseline=y-glyphBounds.exactCenterY();
            }
            c.drawText(text,0,text.length(),x,baseline,print);
        }
    }

    private void legend(LinearLayout r,String hint) {
        KeyFace v=(KeyFace)r.getChildAt(r.getChildCount()-1);
        v.hint=hint;
        v.setOnLongClickListener(view -> { ime.key("literal:"+hint); return true; });
    }

    // Pre-split once. A shorter row hides unused cells so weights still
    // distribute the full width among the visible keys and the delete key.
    private static final String[][][] GLYPHS=new String[SYMBOLS.length][3][];
    private static final int[] CAPACITY=new int[3];
    static {
        for(int g=0;g<SYMBOLS.length;g++) for(int i=0;i<3;i++) {
            String[] glyphs=SYMBOLS[g][i].codePoints().mapToObj(cp->new String(Character.toChars(cp))).toArray(String[]::new);
            GLYPHS[g][i]=glyphs;
            CAPACITY[i]=Math.max(CAPACITY[i],glyphs.length);
        }
    }
    private void bindSymbols() {
        for(int i=0;i<3;i++) {
            LinearLayout line=(LinearLayout)page.getChildAt(i);
            String[] glyphs=GLYPHS[group][i];
            for(int j=0;j<CAPACITY[i];j++) {
                KeyFace v=(KeyFace)line.getChildAt(j);
                v.setVisibility(j<glyphs.length?VISIBLE:GONE);
                if(j>=glyphs.length) continue;
                String glyph=glyphs[j];
                v.setTag(glyph);
                v.setText(glyph);
                v.setContentDescription(glyph);
            }
        }
    }

    private void gap(LinearLayout row, float size) {
        row.addView(new View(ime),new LayoutParams(0,1,size));
    }

    private LinearLayout column(LinearLayout parent,float weight) {
        LinearLayout col=new LinearLayout(ime);
        col.setOrientation(VERTICAL);
        parent.addView(col,new LayoutParams(0,-1,weight));
        return col;
    }

    // Independent columns allow a double-height return key and four
    // punctuation targets beside three letter rows, without overlapping hits.
    private TextView floating;
    void bubble(View key,android.graphics.Rect bounds) {
        if(floating!=null) getOverlay().remove(floating);
        if(key==null || !(key instanceof KeyFace)) return;
        if(floating==null) {
            floating=text("",26,accent);
            floating.setTypeface(medium);
            floating.setBackground(borderedBox(paper,12,rim));
            floating.setElevation(dp(5));
            floating.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        floating.setText(((KeyFace)key).getText());
        int w=Math.max(dp(52),Math.min(dp(96),key.getWidth()+dp(12)));
        int h=dp(48),x=Math.min(getWidth()-w,Math.max(0,bounds.centerX()-w/2));
        int y=Math.max(0,rows.getTop()+bounds.top-h-dp(3));
        floating.measure(MeasureSpec.makeMeasureSpec(w,MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(h,MeasureSpec.EXACTLY));
        floating.layout(x,y,x+w,y+h);
        getOverlay().add(floating);
    }

    private NineRail nineRail;
    private void showRail(boolean typing) {
        if(!nineGrid || nineRail==null) return;
        String[] next=typing && ime.pending.canSegment()?ime.nextSounds():null;
        nineRail.showSounds(next, ime.readings.locked());
    }

    private LinearLayout deck;

    void closePanel() {
        dismissSetup();
        if(nineRail!=null) nineRail.dismissEditor();
        if(voiceOverlay!=null) voiceOverlay.hide();
        if(voicePanel!=null) {
            removeView(voicePanel);
            voicePanel=null;
            quickTools(null);
            rows.setVisibility(VISIBLE);
            idle.setVisibility(VISIBLE);
        }
        if(deck==null) return;
        removeView(deck);
        deck=null;
        rows.setVisibility(VISIBLE);
    }
    private TextView tile(LinearLayout row,String title,boolean selected,Runnable action) {
        TextView button=text(title,15,selected?accent:ink);
        if(selected) button.setTypeface(medium);
        button.setBackground(new InsetDrawable(pillState(selected?accentSoft:paper,active,9,selected?accent:divider),dp(2)));
        button.setPadding(dp(6),0,dp(6),0);
        button.setEllipsize(TextUtils.TruncateAt.END);
        button.setOnClickListener(v -> {
            if(!ime.toolsAllowed()) { closePanel(); return; }
            KeyGrid.feedback(v);
            action.run();
        });
        row.addView(button,new LayoutParams(0,-1,1));
        return button;
    }
    private LinearLayout deckRow(LinearLayout list,int height) {
        LinearLayout row=line();
        list.addView(row,-1,height);
        return row;
    }
    private void shortcut(LinearLayout row,int glyph,String label,Runnable run) {
        LinearLayout tile=new LinearLayout(ime);
        tile.setOrientation(VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setBackground(new InsetDrawable(pillState(paper,active,15,theme.dark?highlight:divider),dp(3)));
        tile.setContentDescription(label);
        int badgeSize=dp(gridHeight<dp(165)?28:34);
        View image=new View(ime) {
            @Override protected void onDraw(Canvas c) {
                art.icon(c,glyph,getWidth()/2f,getHeight()/2f,Math.min(getHeight(),dp(20)),accent);
            }
        };
        image.setBackground(box(accentSoft,badgeSize/2));
        LayoutParams imgLp=new LayoutParams(badgeSize,badgeSize);
        imgLp.bottomMargin=dp(4);
        tile.addView(image,imgLp);
        TextView caption=text(label,narrow?11:12,ink);
        caption.setTypeface(medium);
        caption.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        tile.addView(caption,-1,dp(18));
        orderedTap(tile,v->{
            if(!ime.toolsAllowed()) { closePanel();return; }
            KeyGrid.feedback(v);
            closePanel();
            run.run();
        });
        row.addView(tile,new LayoutParams(0,-1,1));
    }
    private void quickMenu(LinearLayout header) {
        TextView title=text("快捷设置",15,ink);
        title.setTypeface(medium);
        title.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        title.setPadding(dp(11),0,0,0);
        header.addView(title,new LayoutParams(0,-1,1));
        if((mask&Shortcut.TRANSLATE.bit())==0) {
            TextView translation=text("文A",13,accent);
            translation.setContentDescription("翻译");
            orderedTap(translation,v->{closePanel();ime.tool("new");});
            header.addView(translation,dp(44),-1);
        }
        if((mask&Shortcut.VOICE.bit())==0) {
            TextView voice=toolIcon(KeyArt.MIC,"语音输入",accent);
            orderedTap(voice,v->openVoice());
            header.addView(voice,dp(42),-1);
        }
        if((mask&Shortcut.HIDE.bit())==0) {
            TextView hide=toolIcon(KeyArt.HIDE,"收起键盘",muted);
            orderedTap(hide,v->ime.requestHideSelf(0));
            header.addView(hide,dp(38),-1);
        }
        TextView done=text("返回键盘",14,accent);
        orderedTap(done,v->closePanel());
        header.addView(done,dp(82),-1);
        int room=gridHeight-dp(4)-header.getLayoutParams().height;
        LinearLayout first=deckRow(deck,room/2);
        shortcut(first,KeyArt.KEYS,keypad?"切到全拼":"切到九键",()->ime.key("mode"));
        shortcut(first,KeyArt.CLIP,"剪贴板",()->openPanel(1));
        shortcut(first,KeyArt.SMILE,"表情",()->openPanel(2));
        shortcut(first,KeyArt.EDIT,"编辑",()->openPanel(0));
        LinearLayout last=deckRow(deck,room-room/2);
        shortcut(last,KeyArt.PALETTE,"外观手感",()->settings(MainActivity.LOOK));
        shortcut(last,KeyArt.TOOLS,"工具栏",ime::customize);
        shortcut(last,KeyArt.SWAP,"切输入法",()->ime.key("picker"));
        shortcut(last,KeyArt.SLIDERS,"全部设置",()->settings(MainActivity.HOME));
    }
    private void openPanel(int mode) {
        if(mode==3 ? !ime.layoutAllowed() : !ime.toolsAllowed()) return;
        closePanel();

        rows.cancelPresses();
        rows.setVisibility(GONE);
        deck=new LinearLayout(ime);
        deck.setOrientation(VERTICAL);
        deck.setPadding(dp(5),dp(4),dp(5),0);
        addView(deck,-1,gridHeight);
        int headHeight=dp(gridHeight<dp(165)?30:40);
        int bodyHeight=Math.max(0,gridHeight-headHeight-dp(7));
        int height=bodyHeight/3;
        LinearLayout header=deckRow(deck,headHeight);
        if(!ime.toolsAllowed()) {
            // No-personalization editors still need local layout switching.
            TextView back=text("返回键盘",15,muted);
            orderedTap(back,v->closePanel());
            header.addView(back,-1,-1);
            TextView change=text(keypad?"切到全拼":"切到九键",15,accent);
            change.setTypeface(medium);
            change.setBackground(pillState(paper,active,10,divider));
            orderedTap(change,v->{
                closePanel();
                if(ime.layoutAllowed()) ime.key("mode");
            });
            deckRow(deck,height).addView(change,-1,-1);
            return;
        }
        if(mode==4) {
            TextView title=text("切换键盘",15,ink);
            title.setTypeface(medium);
            title.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            title.setPadding(dp(10),0,0,0);
            header.addView(title,new LayoutParams(0,-1,1));
            TextView done=text("返回",14,accent);
            done.setTypeface(medium);
            orderedTap(done,v->closePanel());
            header.addView(done,dp(68),-1);
            int cardsH=Math.round(bodyHeight*0.66f);
            LinearLayout cards=deckRow(deck,cardsH);
            String[] names={"全拼","九键","语音键盘"};
            String[] subs={"字母键盘","单手输入","点按或长按"};
            String[] badges={"26","9"};
            for(int i=0;i<names.length;i++) {
                int choice=i;
                boolean current=i==(keypad?1:0);
                LinearLayout card=new LinearLayout(ime);
                card.setOrientation(VERTICAL);
                card.setGravity(Gravity.CENTER);
                card.setBackground(new InsetDrawable(
                        pillState(current?accentSoft:paper,active,16,current?accent:(theme.dark?highlight:divider)),dp(4)));
                TextView badge=i==2 ? toolIcon(KeyArt.MIC,"语音键盘",accent)
                        : text(badges[i],20,current?0xffffffff:accent);
                badge.setTypeface(medium);
                badge.setBackground(box(current?accent:accentSoft,dp(14)));
                LayoutParams blp=new LayoutParams(dp(44),dp(28));
                blp.bottomMargin=dp(6);
                card.addView(badge,blp);
                TextView name=text(names[i]+(current?" ✓":""),15,current?accent:ink);
                name.setTypeface(medium);
                card.addView(name,-1,dp(22));
                TextView sub=text(subs[i],11,muted);
                card.addView(sub,-1,dp(16));
                orderedTap(card,v->{
                    KeyGrid.feedback(v);
                    closePanel();
                    if(choice==2) openVoice();
                    else ime.key(choice==0?"qwerty":"nine");
                });
                cards.addView(card,new LayoutParams(0,-1,1));
            }
            LinearLayout bottom=deckRow(deck,Math.max(dp(40),bodyHeight-cardsH));
            tile(bottom,"数字键盘",false,()->{ closePanel(); ime.key("num"); });
            tile(bottom,"符号键盘",false,()->{ closePanel(); ime.key("sym"); });
            tile(bottom,"外观与皮肤",false,()->settings(MainActivity.LOOK));
            return;
        }
        if(mode==3) { quickMenu(header);return; }
        String[] labels={"编辑","剪贴板","表情"};
        for(int i=0;i<labels.length;i++) {
            int page=i;
            tile(header,labels[i],mode==i,()->openPanel(page));
        }
        if(mode==2) tile(header,"⌫",false,()->ime.key("delete")).setContentDescription("删除");
        tile(header,"返回",false,this::closePanel);
        deck.addView(new View(ime),1,dp(3));
        if(mode==0) {
            LinearLayout row=deckRow(deck,height);
            tile(row,"全选",false,()->ime.edit(android.R.id.selectAll));
            tile(row,"复制",false,()->ime.edit(android.R.id.copy));
            tile(row,"粘贴",false,()->ime.edit(android.R.id.paste));
            row=deckRow(deck,height);
            tile(row,"←",false,()->ime.moveCursor(-1));
            tile(row,"↑",false,()->ime.vertical(true));
            tile(row,"→",false,()->ime.moveCursor(1));
            row=deckRow(deck,height);
            tile(row,"空格",false,()->ime.insert(" "));
            tile(row,"↓",false,()->ime.vertical(false));
            tile(row,"删除",false,()->ime.key("delete"));
            return;
        }
        ScrollView scroll=new ScrollView(ime);
        LinearLayout list=new LinearLayout(ime);
        list.setOrientation(VERTICAL);
        scroll.addView(list,-1,-2);
        deck.addView(scroll,-1,-1);
        if(mode==1) {
            int rowH=dp(46);
            if(!ime.historyEnabled()) {
                tile(deckRow(list,rowH),"开启本机历史 · 仅保留最近 12 条",true,()->{
                    Cloud.prefs(ime).edit().putBoolean("clips",true).apply();
                    openPanel(1);
                });
            } else {
                String[] items=ime.clips.list();
                if(items.length==0) list.addView(text("还没有复制记录",14,muted),-1,rowH);
                for(String item:items) {
                    LinearLayout row=deckRow(list,rowH);
                    TextView entry=tile(row,item,false,()->{ ime.insert(item); closePanel(); });
                    entry.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
                    entry.setPadding(dp(12),0,dp(12),0);
                    boolean pinned=ime.clips.pinned(item);
                    tile(row,pinned?"取消":"置顶",pinned,()->{
                        ime.clips.pin(item); openPanel(1);
                    }).setLayoutParams(new LayoutParams(dp(60),-1));
                    tile(row,"删除",false,()->{
                        ime.clips.remove(item); openPanel(1);
                    }).setLayoutParams(new LayoutParams(dp(60),-1));
                }
                if(items.length>0) tile(deckRow(list,rowH),"清空历史",false,()->{ime.clips.clear();openPanel(1);});
            }
            tile(deckRow(list,rowH),"粘贴当前剪贴板",false,()->{ime.edit(android.R.id.paste);closePanel();});
        } else {
            int emojiH=dp(44);
            for(String line:new String[]{
                    "😀 😂 🤣 🥹 😍 🥰 😘 😎","🙂 🙃 🥲 🤔 🫡 🫠 😭 😅",
                    "🥺 😳 😤 🤯 😴 🤫 🤗 😏","👍 👏 🙏 🤝 💪 👌 ✌️ 🫶",
                    "❤️ 💔 💕 🔥 🌟 ✨ 💯 🌹","🎉 🎊 🎁 🎂 🎈 🎀 🧧 🏆",
                    "🐶 🐱 🐼 🐧 🦊 🐰 🐻 🐸","☕ 🧋 🍵 🍻 🍔 🍜 🍰 🍉",
                    "☀️ 🌙 ⭐ 🌈 ⚡ ❄️ 🌸 🍀"}) {
                LinearLayout row=deckRow(list,emojiH);
                for(String emoji:line.split(" ")) {
                    TextView cell=text(emoji,22,ink);
                    cell.setBackground(new InsetDrawable(pillState(0,accentSoft,10,0),dp(2)));
                    cell.setOnClickListener(v->{
                        if(!ime.toolsAllowed()) { closePanel(); return; }
                        KeyGrid.feedback(v);
                        ime.insert(emoji);
                    });
                    row.addView(cell,new LayoutParams(0,-1,1));
                }
            }
        }
    }

    private void pad(boolean numbers,boolean digitsOnly,String enter) {
        LinearLayout pad=line();
        pad.setPadding(dp(5),0,dp(5),0);
        page.addView(pad,-1,gridHeight);
        LinearLayout left=column(pad,15f);
        if(numbers) {
            String[] marks={"+","-","×","÷"};
            for(int i=0;i<marks.length;i++) {
                control(left,marks[i],marks[i],.75f);
                legend(left,new String[]{"%","_","*","/"}[i]);
            }
        } else {
            nineRail=new NineRail(ime,theme);
            left.addView(nineRail,new LayoutParams(-1,0,3));
        }
        control(left,numbers ? (digitsOnly?"＋":"返回"):"符号",numbers ? (digitsOnly?"+":"back"):"sym",1);
        LinearLayout center=column(pad,68.5f);
        String[] groups={"1","ABC","DEF","GHI","JKL","MNO","PQRS","TUV","WXYZ"};
        for(int i=0;i<4;i++) {
            LinearLayout r=line();
            center.addView(r,-1,gridHeight*(i+1)/4-gridHeight*i/4);
            if(i<3) {
                for(int j=0;j<3;j++) {
                    int k=i*3+j;
                    String digit=Integer.toString(k+1);
                    key(r,numbers?digit:groups[k],digit,1,numbers?21:18,paper);
                    if(!numbers) legend(r,digit);
                    if(!numbers && k==0) splitKey=(KeyFace)r.getChildAt(0);
                }
            } else if(numbers) {
                control(r,"符号","sym",1);
                key(r,"0","0",1,21,paper);
                key(r,".",".",1,21,paper);
            } else {
                control(r,"123","num",14f);
                key(r,"空格","space",40.5f,15,paper);
                if(spaceKey!=null) spaceKey.hint="0";
                control(r,"中/英","lang",14f);
                ((KeyFace)r.getChildAt(r.getChildCount()-1)).setOnLongClickListener(v->{ ime.key("picker"); return true; });
            }
        }
        LinearLayout right=column(pad,16.5f);
        control(right,"⌫","delete",1);
        if(numbers) { control(right,"=","=",1); legend(right,"≠"); }
        else {
            control(right,"换行","newline",1);
            retry=(KeyFace)right.getChildAt(1);
        }
        key(right,enter,"enter",2,15,confirm);
    }

    // One attached view tree per visited mode, scoped to this keyboard/theme only.
    // Only structural flags change the tree. Labels and symbols bind in place.
    private final PageViews[] pages=new PageViews[5];
    private final class PageViews {
        final int config;
        final LinearLayout root=page;
        final NineRail leftRail=nineRail;
        final KeyFace[] alphabet=letters.toArray(new KeyFace[0]);
        final KeyFace shift=shiftKey,split=splitKey,again=retry,action=enterKey,space=spaceKey;
        final String spaceTitle=normalSpace;
        PageViews(int config) {
            this.config=config;
        }
        void restore() {
            page=root;
            nineRail=leftRail;
            java.util.Collections.addAll(letters,alphabet);
            shiftKey=shift; splitKey=split; retry=again; enterKey=action;
            spaceKey=space; normalSpace=spaceTitle;
            if(space!=null) space.invalidate();
        }
    }

    void layout(boolean nine, boolean english, boolean numeric, boolean symbols, boolean shift,
                boolean digitsOnly, boolean restricted, String enter) {
        cancelPresses();
        closePanel();
        nineRail=null;
        nineGrid = nine && !english && !numeric && !symbols;
        rows.t9=nineGrid;
        rows.alpha=!nineGrid && !numeric && !symbols;
        letters.clear();
        shiftKey = splitKey = retry = spaceKey = null;
        spaceMic=false;
        defaultEnter=enter;
        LinearLayout previous=page;
        int mode=symbols?4:numeric?3:nineGrid?2:english?1:0;
        int config=(digitsOnly?1:0)|(restricted?2:0);
        PageViews cached=pages[mode];
        if(cached!=null && cached.config==config) {
            cached.restore();
            if(mode<2) setCaps(shift,english);
        } else {
            if(cached!=null) rows.removeView(cached.root);
            page=new LinearLayout(ime);
            page.setOrientation(VERTICAL);
            buildRows(english,numeric,symbols,shift,digitsOnly,restricted,enter);
            rows.addView(page,-1,-1);
            pages[mode]=new PageViews(config);
        }
        rows.passthrough = nineGrid ? nineRail : null;
        if(symbols) bindSymbols();
        // Keep stable pages attached. INVISIBLE excludes them from drawing,
        // hit testing and accessibility without detaching every individual key.
        if(previous!=null && previous!=page) previous.setVisibility(INVISIBLE);
        page.setVisibility(VISIBLE);
        fitRows();
    }

    private void buildRows(boolean english,boolean numeric,boolean symbols,boolean shift,
                           boolean digitsOnly,boolean restricted,String enter) {
        if(symbols) {
            for(int count:CAPACITY) {
                LinearLayout r=row();
                for(int i=0;i<count;i++) key(r,"","",1,21,paper);
                if(page.getChildCount()==3) control(r,"⌫","delete",1.5f);
            }
            LinearLayout last=row();
            control(last,digitsOnly?"数字":"返回",digitsOnly?"num":"back",1.7f);
            control(last,"123","num",1.3f);
            key(last,"空格","space",5,15,paper);
            key(last,enter,"enter",1.7f,15,confirm);
        } else if (numeric || nineGrid) {
            pad(numeric,digitsOnly,enter);
        } else {
            String[] sets={"qwertyuiop","asdfghjkl","zxcvbnm"};
            for(int i=0;i<3;i++) {
                LinearLayout r=row();
                if(i==1) gap(r,.5f);
                if(i==2) control(r,shift ? "⬆" : "⇧","shift",1.5f);
                String hints=new String[]{"1234567890","@#+=/%_()","':?!~”、"}[i];
                for(int j=0;j<sets[i].length();j++) {
                    String letter=sets[i].substring(j,j+1);
                    key(r,letter,letter,1,18,paper);
                    legend(r,hints.substring(j,j+1));
                }
                if(i==1) gap(r,.5f);
                if(i==2) control(r,"⌫","delete",1.5f);
            }
            setCaps(shift,english);
            LinearLayout last=row();
            control(last,"123","num",1.60f);
            KeyFace numKey=(KeyFace)last.getChildAt(last.getChildCount()-1);
            numKey.hint="符";
            numKey.setOnLongClickListener(v->{ ime.key("sym"); return true; });
            key(last,english?",":"，",english?",":"，",1.20f,19,control);
            legend(last,english?".":"。");
            key(last,english?"English":"中文","space",4.20f,15,paper);
            if(restricted) control(last,"符号","sym",1.25f);
            else {
                control(last,"中/英","lang",1.25f);
                ((KeyFace)last.getChildAt(last.getChildCount()-1)).setOnLongClickListener(v->{ ime.key("picker"); return true; });
            }
            key(last,enter,"enter",1.75f,15,confirm);
        }
    }

    private void fitRows() {
        // A following press can arrive before Android's next traversal. Give new
        // keys their hit rectangles immediately, using the unchanged page bounds.
        if (rows.getWidth()>0 && rows.getHeight()>0 && (page.getWidth()!=rows.getWidth() || page.getHeight()!=gridHeight || page.isLayoutRequested())) {
            int height = gridHeight;
            rows.measure(MeasureSpec.makeMeasureSpec(rows.getWidth(), MeasureSpec.EXACTLY),
                         MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
            rows.layout(rows.getLeft(), rows.getTop(), rows.getRight(), rows.getTop()+height);
        }
    }
}
