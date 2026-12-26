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
    static final String[] CANDIDATE_LABELS = {
        "候选字号 · 偏小",
        "候选字号 · 适中（默认）",
        "候选字号 · 偏大",
        "候选字号 · 特大"
    };
    private static final int[] CANDIDATE_DP = {18, 20, 22, 24};
    static int candidateTier(android.content.SharedPreferences p) {
        int v = p.getInt("candidateSize", 1);
        return v >= 0 && v < CANDIDATE_DP.length ? v : 1;
    }
    private static final float[] KEY_FONT_SCALE = {0.86f, 0.93f, 1.0f, 1.10f};
    static int keyFontTier(android.content.SharedPreferences p) {
        int v = p.getInt("keyFontSize", 1);
        return v >= 0 && v < KEY_FONT_SCALE.length ? v : 1;
    }
    private final float keyFontScale;
    private final int candidateSp;
    private int selectedTab=-1;
    private final TextView[] completions=new TextView[3];
    private HorizontalScrollView assocScroll, completionScroll;
    private final TextView[] assocViews=new TextView[7];
    private TextView assocClose, clearBtn;
    private LinearLayout previewBar;
    private boolean draftBoxVisible;
    private String[] lastAssoc;
    private LinearLayout quickBar;
    private String[] quickSet;
    private void quickTools(String[] labels) {
        if(quickSet==labels) return;
        quickSet=labels;
        quickBar.removeAllViews();
        quickBar.setVisibility(labels==null?GONE:VISIBLE);
        if(labels==null) return;
        boolean reply=ime.replyActions(labels);
        for(int i=0;i<=labels.length;i++) {
            int index=i;
            boolean close=i==labels.length;
            boolean preview=reply && i==0;
            TextView item=text(preview?ime.pastePreview():close?"×":labels[i],
                    preview?14:close?19:13,preview?ink:close?muted:accent);
            if(preview) {
                item.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                item.setEllipsize(TextUtils.TruncateAt.END);
                item.setContentDescription("粘贴剪贴板全文");
                item.setBackground(new InsetDrawable(pillState(paper,active,13,0),dp(6),dp(5),dp(3),dp(5)));
                item.setPaddingRelative(dp(18),0,dp(15),0);
            } else if(reply && !close) {
                item.setTypeface(medium);
                item.setBackground(new InsetDrawable(pillState(accentSoft,active,13,0),dp(3),dp(5),dp(1),dp(5)));
            } else if(reply) {
                item.setBackground(new InsetDrawable(pillState(0,accentSoft,14,0),dp(5),dp(6),dp(5),dp(6)));
            } else {
                if(!close && labels.length>=4)
                    item.setAutoSizeTextTypeUniformWithConfiguration(9,13,1,android.util.TypedValue.COMPLEX_UNIT_SP);
                item.setBackground(new InsetDrawable(pillState(paper,active,12,0),dp(3),dp(5),dp(3),dp(5)));
            }
            if(close) item.setContentDescription("关闭快捷操作");
            orderedTap(item,v->{
                KeyGrid.feedback(v);
                if(labels!=ime.quickLabels()) return;
                if(close) ime.dismissQuick(); else ime.quickAction(labels,index);
            });
            boolean suggestion=!close && i==0 && labels[i].startsWith("→");
            if(suggestion) item.setAutoSizeTextTypeUniformWithConfiguration(9,13,1,android.util.TypedValue.COMPLEX_UNIT_DIP);
            quickBar.addView(item,close?new LayoutParams(dp(40),-1):
                    reply && !preview?new LayoutParams(dp(84),-1):new LayoutParams(0,-1,suggestion?1.6f:1));
        }
    }

    private TextView pill,draftText,target,submit,mark;
    private final java.util.EnumMap<Shortcut,TextView> buttons=new java.util.EnumMap<>(Shortcut.class);
    private int mask;
    int shortcutMask() { return mask; }
    boolean isKeypad() { return keypad; }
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
    void settings(int section) {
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
            addView(setup,indexOfChild(idle),new LayoutParams(-1,dp(barHeight)));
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
    private final TextView cancelDictation;
    private int voiceHeight() {
        return Math.min(gridHeight,dp(168));
    }
    void openVoice() {
        if(!ime.toolsAllowed()) return;
        ime.prepareOfflinePanel();
        closePanel();
        cancelPresses();
        setRowsVisible(false);
        idle.setVisibility(GONE);
        int height=voiceHeight();
        voicePanel=new VoicePanel(ime,height,theme,()->settings(MainActivity.SPEAK),()->{
            closePanel();
            ime.render();
        });
        addView(voicePanel,-1,height);
    }
    private String voiceLabel() {
        return ime.polishingVoice() ? "AI 整理中…"
            : ime.waitingVoice() ? "识别中…"
            : ime.cancellingVoice() ? "松开取消"
            : ime.startingSpaceSpeech() ? "准备中…"
            : ime.hybridRecording() ? "松手整理 · 上滑取消" : "松手上屏 · 上滑取消";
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
        if(voicePanel!=null) voicePanel.transcript(text);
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
            int h=voiceHeight();
            if(voicePanel.getLayoutParams().height!=h) {
                voicePanel.getLayoutParams().height=h;
                voicePanel.requestLayout();
            }
            if(!allowed) closePanel();
            else {
                voicePanel.state(recording && !ime.waitingVoice(),sending || ime.waitingVoice());
                idle.setVisibility(GONE);
                setRowsVisible(false);
                return;
            }
        }
        if(spaceKey!=null && !recording) {
            String want = spaceHint != null ? spaceHint : normalSpace;
            if(want != null && !want.contentEquals(spaceKey.getText())) spaceKey.setText(want);
        }
        if(spaceKey!=null && recording) spaceKey.setText(voiceLabel());
        if(recording && voicePanel==null) {
            if(voiceOverlay==null) {
                voiceOverlay=new VoiceOverlay(ime,theme);
                rows.voiceShield=voiceOverlay;
                rows.addView(voiceOverlay,new FrameLayout.LayoutParams(-1,-1));
            }
            if(sideGutter.getVisibility()==VISIBLE) sideGutter.setVisibility(INVISIBLE);
            if(page!=null) page.setVisibility(INVISIBLE);
            voiceOverlay.bringToFront();
            voiceOverlay.show(ime.cancellingVoice(),ime.waitingVoice(),ime.startingSpaceSpeech());
        } else if(voiceOverlay!=null) {
            voiceOverlay.hide();
            if(page!=null) page.setVisibility(VISIBLE);
            if(oneHandActive!=0 && sideGutter.getVisibility()==INVISIBLE) sideGutter.setVisibility(VISIBLE);
        }
        boolean writing=draft!=null, voice=sending && !writing;
        boolean hint=otp!=null && !writing && !sending && !recording;
        setVis(tabs, symbols ? VISIBLE:GONE);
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
        setVis(idle, quickSet==null && !writing && !voice && !symbols && !ime.hasPending() &&
                (setup==null || setup.getVisibility()!=VISIBLE) ? VISIBLE:GONE);
        // The draft stays above both the controls and candidate strip.
        // Reuse the spelling gutter when idle so the keys stay anchored.
        boolean box=writing || voice;
        draftBoxVisible=box;
        boolean composing=ime.hasPending();
        setVis(draftBox, box?VISIBLE:GONE);
        if(box) {
            int size=dp(46)+(composing?0:previewHeight);
            if(draftBox.getLayoutParams().height!=size) {
                draftBox.getLayoutParams().height=size;
                draftBox.requestLayout();
            }
        }
        syncPreviewSurface();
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
        setVis(completionScroll,suggesting?VISIBLE:GONE);
        boolean tipsChanged=!suggesting;
        for(int i=0;i<completions.length;i++) {
            TextView v=completions[i];
            boolean show=suggesting && i<tips.length;
            setVis(v, show?VISIBLE:GONE);
            if(show && !tips[i].contentEquals(v.getText())) {
                tipsChanged=true;
                v.setText(tips[i]);
            }
        }
        if(tipsChanged && completionScroll.getScrollX()!=0) completionScroll.scrollTo(0,0);
        boolean allowedTools=allowed && !writing && !voice && !recording && !symbols;
        String[] assoc=allowedTools && !hint && !suggesting ? ime.associations() : null;
        boolean associating=assoc!=null && assoc.length>0;
        setVis(assocScroll, associating?VISIBLE:GONE);
        setVis(assocClose, associating?VISIBLE:GONE);
        if(associating) {
            boolean changed = lastAssoc != assoc;
            lastAssoc = assoc;
            for(int i=0;i<assocViews.length;i++) {
                TextView v=assocViews[i];
                boolean show=i<assoc.length;
                setVis(v, show?VISIBLE:GONE);
                if(show && !assoc[i].contentEquals(v.getText())) v.setText(assoc[i]);
            }
            if(changed && assocScroll.getScrollX()!=0) assocScroll.scrollTo(0,0);
        } else {
            lastAssoc = null;
        }
        boolean menu=ime.layoutAllowed() && !symbols;
        boolean showMark=!(recording || associating || suggesting || hint || (!menu && narrow && hasMic));
        int room=innerWidth(idle)-(showMark?mark.getLayoutParams().width:0);
        int count=0;
        for(java.util.Map.Entry<Shortcut,TextView> entry:buttons.entrySet()) {
            Shortcut item=entry.getKey();
            boolean visible=!suggesting && !associating && (mask&item.bit())!=0 && !hint && !recording &&
                    (allowed || item==Shortcut.HIDE);
            if(visible) {
                int width=entry.getValue().getLayoutParams().width;
                visible=room>=width;
                if(visible) room-=width;
            }
            if(visible) count++;
            setVis(entry.getValue(), visible?VISIBLE:GONE);
        }
        if(!menu || hint) closePanel();
        String toolLabel=allowedTools?"工具":"轻言";
        if(!toolLabel.contentEquals(mark.getText())) mark.setText(toolLabel);
        mark.setClickable(menu);
        if(recording && ime.waitingVoice()) {
            cancelDictation.setText(ime.polishingVoice()?"用原稿":"取消");
            cancelDictation.setContentDescription(ime.polishingVoice()?"停止整理，使用听写原稿":"取消听写");
        }
        setVis(cancelDictation,recording && ime.waitingVoice()?VISIBLE:GONE);
        setVis(mark,showMark?VISIBLE:GONE);
        setVis(pill, hint?VISIBLE:GONE);
        if(hint) pill.setText("验证码  "+otp);
        else if(pill.length()>0) pill.setText("");

        String next=allowedTools && !hint && !associating ? ime.prediction() : "";
        boolean layouts=buttons.get(Shortcut.LAYOUT).getVisibility()==VISIBLE;
        setVis(status, hint || suggesting || associating ? GONE : VISIBLE);
        status.setClickable(!next.isEmpty());
        if(!next.isEmpty()) status.setText("接 "+next);
        else {
            String label=layouts && ime.available()?"":(count>=5 || narrow)?shortLabel:modeLabel;
            if(!label.contentEquals(status.getText())) status.setText(label);
        }
        if(recording) status.setText(voiceLabel());
        else if(voice || writing) status.setText(voice?"听写":"翻译草稿");
    }

    final QingyanService ime;
    final Appearance theme;
    private final int confirm,confirmDown,rim,bar,divider,highlight,accentSoft;
    private final int ink, muted, accent, paper, control, active, surface;
    private final int subMuted;
    private final LinearLayout idle, composition, strip, panel;
    private final LinearLayout oneHandWrap, sideGutter;
    private final KeyGrid rows;
    private final boolean portrait;
    private final int barHeight;
    private int oneHandActive = -1;
    private void setRowsVisible(boolean show) {
        oneHandWrap.setVisibility(show ? VISIBLE : GONE);
    }
    private String spaceHint;
    void setSpaceHint(String label) {
        spaceHint = label;
        if(spaceKey==null) return;
        String target = label != null ? label : normalSpace;
        if(target != null && !target.contentEquals(spaceKey.getText())) spaceKey.setText(target);
    }
    private int innerWidth(View row) {
        int width=row.getWidth();
        if(width<=0) width=getWidth();
        if(width<=0) width=getResources().getDisplayMetrics().widthPixels;
        return width-row.getPaddingLeft()-row.getPaddingRight();
    }

    void applyOneHand(int mode) {
        int active = portrait ? mode : 0;
        if (active == oneHandActive) return;
        oneHandActive = active;
        oneHandWrap.removeAllViews();
        int screenW = getWidth()>0 ? getWidth() : getResources().getDisplayMetrics().widthPixels;
        int inset = active == 0 ? 0 : Math.round(screenW * 0.18f);
        int leftInset = active == 2 ? inset : 0;
        int rightInset = active == 1 ? inset : 0;
        idle.setPadding(dp(4) + leftInset, 0, dp(3) + rightInset, 0);
        composition.setPadding(leftInset, 0, rightInset, 0);
        if (active == 0) {
            sideGutter.setVisibility(GONE);
            oneHandWrap.addView(rows, new LayoutParams(-1, -1));
        } else {
            sideGutter.setVisibility(VISIBLE);
            LayoutParams gridLp = new LayoutParams(0, -1, 0.82f);
            LayoutParams gutLp = new LayoutParams(0, -1, 0.18f);
            if (active == 2) {
                oneHandWrap.addView(sideGutter, gutLp);
                oneHandWrap.addView(rows, gridLp);
            } else {
                oneHandWrap.addView(rows, gridLp);
                oneHandWrap.addView(sideGutter, gutLp);
            }
        }
        oneHandWrap.requestLayout();
        if(ime.board==this) ime.refreshTools();
    }
    private LinearLayout page;
    final int gridHeight;
    final int previewHeight;
    private final Drawable idleSurface,typingSurface,spellingChip,rawChip;
    private Drawable pinyinPill() {
        GradientDrawable g = new GradientDrawable();
        g.setColor((bar & 0x00ffffff) | 0xE6000000);
        g.setCornerRadius(dp(7));
        g.setStroke(Math.max(1, Math.round(unit * 0.5f)), divider);
        return new InsetDrawable(g, dp(6), dp(2), dp(2), dp(2));
    }
    private void syncPreviewSurface() {
        boolean composing = showingPreview();
        boolean panelMode = expanded || editing || picking;
        int top = draftBoxVisible || composing ? 0 : previewHeight;
        boolean solidTop = draftBoxVisible || (composing && panelMode);
        Drawable background = solidTop ? typingSurface : idleSurface;
        if (getBackground() != background || getPaddingTop() != top) {
            // InsetDrawable installs its own padding when set as the background.
            setBackground(background);
            fitEdges(top);
        }
        if (previewBar != null) {
            boolean hasBg = previewBar.getBackground() != null;
            if (panelMode != hasBg) previewBar.setBackground(panelMode ? barSurface() : null);
        }
        if (spelling != null) {
            Drawable want = panelMode ? null : spellingChip;
            if (spelling.getBackground() != want) {
                spelling.setBackground(want);
                spelling.setPadding(panelMode ? dp(10) : dp(13), 0, panelMode ? dp(6) : dp(10), 0);
            }
        }
        if (raw != null) {
            Drawable want = panelMode ? null : rawChip;
            if (raw.getBackground() != want) {
                raw.setBackground(want);
                raw.setPadding(panelMode ? dp(8) : dp(11), 0, panelMode ? dp(8) : dp(9), 0);
            }
        }
        setVis(clearBtn, panelMode ? VISIBLE : GONE);
        if (!panelMode) setVis(edit, GONE);
    }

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
        dismissBubble(false);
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

    final boolean narrow;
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

    int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    GradientDrawable box(int color, int radius) {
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

    StateListDrawable pillState(int normal, int pressed, int radius, int stroke) {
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

    TextView text(String label, int size, int color) {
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

    LinearLayout line() {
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
    void showMenuDialog(android.app.AlertDialog d) {
        if(wordMenu!=null) wordMenu.dismiss();
        wordMenu=d;
        d.setOnDismissListener(dialog->{ if(wordMenu==d) wordMenu=null; });
        Starter.show(d,this);
    }
    void dismissCandidate() {
        releaseCandidate();
        if(wordMenu!=null) wordMenu.dismiss();
        wordMenu=null;
    }

    private void candidateMenu(TextView key) {
        key.setOnLongClickListener(view -> {
            String word=key.getText().toString();
            if(picking || !ime.canManageCandidate(word)) return false;
            String code=ime.pending.all();
            boolean forget=ime.canForgetCandidate(word);
            String pin=ime.pinnedCandidate(word)?"取消置顶":"置顶";
            String[] options=forget ? new String[]{"忘记这个词",pin} : new String[]{pin};
            KeyGrid.feedback(key);
            showMenuDialog(DialogStyle.menu(ime,word,options,which->{
                if(!code.equals(ime.pending.all())) return;
                if(forget && which==0) ime.forgetCandidate(word);
                else ime.pinCandidate(word);
            }));
            return true;
        });
    }

    void orderedTap(View v, View.OnClickListener listener) {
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
        subMuted=theme==Appearance.JADE_LIGHT ? muted : (muted & 0x00ffffff) | ((Math.round(((muted>>>24)&255)*.78f))<<24);

        setOrientation(VERTICAL);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        setMotionEventSplittingEnabled(true);
        Configuration config = getResources().getConfiguration();
        boolean wide = config.orientation == Configuration.ORIENTATION_LANDSCAPE;
        portrait = !wide;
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
        int percent=Math.max(85,Math.min(125,Cloud.prefs(ime).getInt("height",98)));
        gridHeight=Math.max(dp(wide?120:152),Math.round(baseHeight*percent/100f));
        // Keep the grid and window fixed while the spelling strip comes and goes.
        previewHeight=dp(wide ? 21:26);
        typingSurface=new ColorDrawable(surface);
        idleSurface=new InsetDrawable(new ColorDrawable(surface),0,previewHeight,0,0);
        spellingChip=pinyinPill();
        rawChip=pinyinPill();
        setBackground(typingSurface);
        fitEdges(0);
        int tier = candidateTier(Cloud.prefs(ime));
        candidateSp = CANDIDATE_DP[tier];
        keyFontScale = KEY_FONT_SCALE[keyFontTier(Cloud.prefs(ime))];
        barHeight = candidateSp >= 22 ? 44 : 40;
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
        cancelDictation=text("取消",15,accent);
        cancelDictation.setContentDescription("取消听写");
        cancelDictation.setVisibility(GONE);
        cancelDictation.setOnClickListener(v->{
            if(ime.polishingVoice()) ime.useOriginalVoice();
            else if(ime.waitingVoice()) ime.cancelVoice();
        });
        idle.addView(cancelDictation,dp(64),-1);
        status = text("",13,muted);
        status.setOnClickListener(v->{
            String label=status.getText().toString();
            if(label.startsWith("接 ")) ime.acceptPrediction(label.substring(2));
        });
        status.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        status.setPadding(dp(8),0,0,0);
        idle.addView(status, new LayoutParams(0,-1,1.35f));
        status.setEllipsize(TextUtils.TruncateAt.END);
        completionScroll=new HorizontalScrollView(ime);
        completionScroll.setHorizontalScrollBarEnabled(false);
        completionScroll.setOverScrollMode(OVER_SCROLL_NEVER);
        completionScroll.setVisibility(GONE);
        LinearLayout completionRow=line();
        for(int i=0;i<completions.length;i++) {
            TextView v=completions[i]=text("",candidateSp,i==0?accent:ink);
            if(i==0) v.setTypeface(medium);
            v.setBackground(new InsetDrawable(pillState(0,accentSoft,10,0),dp(1),dp(4),dp(1),dp(4)));
            v.setPadding(dp(11),0,dp(11),0);
            v.setMinWidth(dp(46));
            v.setVisibility(GONE);
            orderedTap(v,key->{ KeyGrid.feedback(key); ime.completeEnglish(v.getText().toString()); });
            completionRow.addView(v,-2,-1);
        }
        completionScroll.addView(completionRow,-2,-1);
        idle.addView(completionScroll,new LayoutParams(0,-1,1));
        assocScroll = new HorizontalScrollView(ime);
        assocScroll.setHorizontalScrollBarEnabled(false);
        assocScroll.setHorizontalFadingEdgeEnabled(true);
        assocScroll.setFadingEdgeLength(dp(18));
        assocScroll.setOverScrollMode(OVER_SCROLL_NEVER);
        assocScroll.setVisibility(GONE);
        LinearLayout assocRow = line();
        assocRow.setPadding(dp(4),0,dp(4),0);
        for(int i=0;i<assocViews.length;i++) {
            TextView v = assocViews[i] = text("", candidateSp, i==0 ? accent : ink);
            if(i==0) v.setTypeface(medium);
            v.setBackground(new InsetDrawable(pillState(0,accentSoft,10,0),dp(1),dp(4),dp(1),dp(4)));
            v.setMinWidth(dp(46));
            v.setPadding(dp(11),0,dp(11),0);
            v.setVisibility(GONE);
            orderedTap(v, key -> { KeyGrid.feedback(key); ime.acceptAssociation(v.getText().toString()); });
            assocRow.addView(v, -2, -1);
        }
        assocScroll.addView(assocRow, -2, -1);
        idle.addView(assocScroll, new LayoutParams(0, -1, 1));
        assocClose = text("×", 17, muted);
        assocClose.setContentDescription("关闭联想");
        assocClose.setVisibility(GONE);
        orderedTap(assocClose, key -> { KeyGrid.feedback(key); ime.dismissAssociation(); });
        idle.addView(assocClose, dp(36), -1);
        toolbar(barHeight);
        addView(idle,-1,dp(barHeight));
        quickBar=line();
        quickBar.setBackground(barSurface());
        quickBar.setVisibility(GONE);
        addView(quickBar,-1,dp(barHeight));

        composition = new LinearLayout(ime);
        composition.setOrientation(VERTICAL);
        previewBar = line();
        scroll = new HorizontalScrollView(ime);
        spelling = text("",14,accent);
        spelling.setBackground(spellingChip);
        spelling.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        spelling.setPadding(dp(13),0,dp(10),0);
        spelling.setMaxWidth(dp(Math.max(120,config.screenWidthDp-120)));
        spelling.setEllipsize(TextUtils.TruncateAt.START);
        spelling.setOnLongClickListener(v->{
            String[] parts=ime.editableSounds();
            if(parts==null) return false;
            KeyGrid.feedback(v);
            String code=ime.pending.all();
            String[] labels=new String[parts.length];
            for(int i=0;i<parts.length;i++) labels[i]="第 "+(i+1)+" 音　"+parts[i];
            android.app.AlertDialog d=DialogStyle.menu(ime,"从哪里开始改读音？",labels,i->{
                if(code.equals(ime.pending.all())) ime.editSound(parts,i);
            });
            if(wordMenu!=null) wordMenu.dismiss();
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
            syncPreviewSurface();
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
        previewBar.addView(spelling, new LayoutParams(-2,-1));
        raw = text("",13,muted);
        raw.setBackground(rawChip);
        raw.setMaxWidth(dp(Math.min(112,config.screenWidthDp/4)));
        raw.setEllipsize(TextUtils.TruncateAt.START);
        raw.setPadding(dp(11),0,dp(9),0);
        orderedTap(raw, v -> {
            KeyGrid.feedback(v);
            ime.choose(raw.getText().toString());
        });
        previewBar.addView(raw,-2,-1);
        previewBar.addView(new View(ime), new LayoutParams(0,-1,1));
        edit = text("改字",13,accent);
        edit.setVisibility(GONE);
        orderedTap(edit, v -> {
            KeyGrid.feedback(v);
            if (picking || editing) closeEditor();
            else editCharacters();
        });
        previewBar.addView(edit,dp(46),-1);
        clearBtn = toolIcon(KeyArt.CLOSE,"清除拼音",muted);
        clearBtn.setContentDescription("清除拼音");
        clearBtn.setVisibility(GONE);
        action(clearBtn,"cancel");
        previewBar.addView(clearBtn,dp(40),-1);
        composition.addView(previewBar,-1,dp(wide ? 21 : 26));
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setHorizontalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(18));
        strip = line();
        strip.setPadding(dp(4),0,dp(4),0);
        for (int i=0; i<candidates.length; ++i) {
            TextView v = text("",candidateSp,i == 0 ? accent : ink);
            if (i==0) v.setTypeface(medium);
            v.setBackground(new InsetDrawable(pillState(0,accentSoft,10,0),dp(1),dp(4),dp(1),dp(4)));
            v.setMinWidth(dp(46));
            v.setPadding(dp(11),0,dp(11),0);
            final int position = i;
            orderedTap(v, key -> {
                KeyGrid.feedback(key);
                if (picking) ime.selectReading(position);
                else ime.choose(v.getText().toString());
            });
            candidateMenu(v);
            candidates[i] = v;
            strip.addView(v,-2,-1);
        }
        // Two stable whole-sentence slots, then direct access to a prefix.
        // The full picker remains available for all other readings and pages.
        for(int i=0;i<shortcuts.length;i++) {
            TextView v=text("",candidateSp,ink);
            v.setBackground(new InsetDrawable(pillState(0,accentSoft,10,0),dp(1),dp(4),dp(1),dp(4)));
            v.setMinWidth(dp(46));
            v.setPadding(dp(11),0,dp(11),0);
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
        words.setBackground(barSurface());
        words.addView(scroll,new LayoutParams(0,-1,1));
        segments=text("",13,accent);
        segments.setTypeface(medium);
        segments.setBackground(new InsetDrawable(pillState(0,accentSoft,10,0),dp(2),dp(5),dp(2),dp(5)));
        orderedTap(segments,v -> {
            KeyGrid.feedback(v);
            if(nextPage<0) closeEditor();
            else browse(nextPage,filter);
        });
        words.addView(segments,new LayoutParams(dp(50),-1));
        expand=new View(ime) {
            @Override protected void onDraw(Canvas c) {
                art.icon(c,expanded ? KeyArt.COLLAPSE : KeyArt.EXPAND,getWidth()*.5f,getHeight()*.5f,
                        19*unit,isPressed()?accent:muted);
            }
            @Override protected void drawableStateChanged() { super.drawableStateChanged(); invalidate(); }
        };
        expand.setBackground(new InsetDrawable(pillState(0,accentSoft,10,0),dp(4),dp(5),dp(4),dp(5)));
        expand.setContentDescription("展开候选字词");
        orderedTap(expand,v -> {
            KeyGrid.feedback(v);
            if(expanded) closeEditor();
            else openCandidateDrawer(false,null);
        });
        words.addView(expand,new LayoutParams(dp(40),-1));
        composition.addView(words,new LayoutParams(-1,0,1));
        addView(composition,-1,dp(barHeight)+dp(wide ? 21 : 26));
        rows = new KeyGrid(ime);
        oneHandWrap = new LinearLayout(ime);
        oneHandWrap.setOrientation(HORIZONTAL);
        sideGutter = new LinearLayout(ime);
        sideGutter.setOrientation(VERTICAL);
        sideGutter.setGravity(Gravity.CENTER);
        sideGutter.setPadding(dp(4), dp(8), dp(4), dp(8));
        TextView flipHand = text("⇄", 20, muted);
        flipHand.setContentDescription("切换左右单手");
        flipHand.setBackground(pillState(control, active, 12, divider));
        orderedTap(flipHand, v -> { KeyGrid.feedback(v); ime.flipOneHand(); });
        TextView fullHand = text("⤢", 20, accent);
        fullHand.setContentDescription("退出单手模式");
        fullHand.setBackground(pillState(control, active, 12, divider));
        orderedTap(fullHand, v -> { KeyGrid.feedback(v); ime.setOneHand(0); });
        LayoutParams gBtn = new LayoutParams(-1, dp(48));
        gBtn.setMargins(dp(2), dp(8), dp(2), dp(8));
        sideGutter.addView(flipHand, gBtn);
        sideGutter.addView(fullHand, new LayoutParams(gBtn));
        addView(oneHandWrap, -1, gridHeight);
        applyOneHand(ime.oneHandMode());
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
            if(editing || picking || e.getY(e.getActionIndex())<oneHandWrap.getTop()) ime.freezeRanking();
        }
        return super.dispatchTouchEvent(e);
    }

    private String[] drawerSnapshot;
    private boolean drawerSinglesOnly;
    private String drawerSound;
    private int drawerNextOffset = -1;
    private int drawerCols = 5, drawerWidth, drawerFree, drawerShown;
    private LinearLayout drawerList, drawerRow;
    private java.util.HashSet<String> drawerSeen;

    private void openCandidateDrawer(boolean singlesOnly, String soundFilter) {
        if(current==null) return;
        ime.freezeRanking();
        String[] snapshot=current;
        String revPrefix=ime.pending.drawerPrefix();
        boolean trad=ime.isTraditional();
        String revDisplay=!revPrefix.isEmpty() && trad ? Traditional.convert(revPrefix) : revPrefix;
        boolean canBrowse=ime.pending.canBrowseDrawer();
        boolean onlySingles=singlesOnly && canBrowse;
        beginEdit(!revDisplay.isEmpty() ? "已定："+revDisplay : (onlySingles ? "单字候选" : "候选字词"));
        raw.setVisibility(GONE);
        expanded=true;
        browsing=true;
        syncPreviewSurface();
        expand.invalidate();
        expand.setContentDescription("收起候选字词");
        expand.setVisibility(VISIBLE);

        // Top filter strip: 全部 / 单字 + (9-key syllable filters) + 分词
        option("全部",!onlySingles,()->{
            if(drawerSinglesOnly || drawerSound!=null) openCandidateDrawer(false,null);
        });
        if(canBrowse) {
            option("单字",onlySingles,()->{
                if(!drawerSinglesOnly) openCandidateDrawer(true,drawerSound);
            });
            if(keypad && !ime.readings.locked()) {
                for(String s:ime.sounds()) {
                    boolean chosen=s.equals(soundFilter);
                    option(chosen ? s+" ✓" : s,chosen,()->openCandidateDrawer(onlySingles,chosen ? null : s));
                }
            }
        }
        option("分词",false,()->{ closeEditor(); ime.key("break"); });

        cancelPresses();
        setRowsVisible(false);
        panel.removeAllViews();
        panel.setPadding(dp(2),0,dp(2),0);
        int height=gridHeight;
        ScrollView scroller=new ScrollView(ime);
        scroller.setVerticalScrollBarEnabled(true);
        LinearLayout list=new LinearLayout(ime);
        list.setOrientation(VERTICAL);
        list.setBackgroundColor(paper);
        scroller.addView(list,-1,-2);
        panel.addView(scroller,-1,height);

        drawerSnapshot=snapshot;
        drawerSinglesOnly=onlySingles;
        drawerSound=soundFilter;
        drawerNextOffset=canBrowse ? 0 : -1;
        drawerWidth=getWidth()>0 ? getWidth() : getResources().getDisplayMetrics().widthPixels;
        drawerCols=Math.min(10,Math.max(6,drawerWidth/dp(56)));
        drawerList=list;
        drawerRow=null;
        drawerFree=0;
        drawerShown=0;
        drawerSeen=new java.util.HashSet<>(128);

        // 1) In 全部 mode (no syllable filter): show top full/tail anchor(s) first, then immediately
        //    surface multi-char prefix segments and single characters so users can pick piece by piece.
        if(!onlySingles && soundFilter==null) {
            int cap;
            if(!revDisplay.isEmpty()) {
                String first=snapshot.length>0 ? snapshot[0] : "";
                String firstTail=first.startsWith(revDisplay) && first.length()>revDisplay.length()
                        ? first.substring(revDisplay.length()) : first;
                cap=Math.min(snapshot.length, firstTail.length()>=4 ? 2 : 12);
            } else if(canBrowse && snapshot.length>=2) {
                int firstLen=snapshot[0].length();
                int maxWhole=firstLen>=4 ? 2 : firstLen==3 ? 6 : 12;
                cap=Math.min(snapshot.length, maxWhole);
            } else {
                cap=snapshot.length;
            }
            for(int i=0;i<cap;i+=2) {
                String w=snapshot[i], py=snapshot[i+1].replace((char)39,' ');
                String display=!revDisplay.isEmpty() && w.startsWith(revDisplay) && w.length()>revDisplay.length()
                        ? w.substring(revDisplay.length()) : w;
                if(drawerSeen.add(display)) addDrawerCell(display,w,py,true,-1,-1,null);
            }
        }

        // 2) Load first batch of real dictionary segments (prefixes -> single chars in exact frequency order).
        appendDrawerBatch(onlySingles ? 60 : 48);

        // 3) If exhausted with nothing shown, show helpful hint.
        if(drawerShown==0) {
            list.addView(text("暂无匹配，试试分词或退格",14,muted),-1,dp(52));
        }

        // 4) True infinite lazy scroll to the very last character in the dictionary (no folding!).
        scroller.setOnScrollChangeListener((v,sx,sy,osx,osy)->{
            if(!expanded || drawerNextOffset<0 || drawerList==null) return;
            if(sy+v.getHeight()>=drawerList.getHeight()-dp(120)) {
                appendDrawerBatch(42);
            }
        });

        panel.setVisibility(VISIBLE);
        if(getWidth()>0) {
            panel.measure(MeasureSpec.makeMeasureSpec(getWidth(),MeasureSpec.EXACTLY),
                          MeasureSpec.makeMeasureSpec(height,MeasureSpec.EXACTLY));
            panel.layout(0,oneHandWrap.getTop(),getWidth(),oneHandWrap.getTop()+height);
        }
        placeOptions();
    }

    private void appendDrawerBatch(int target) {
        if(drawerNextOffset<0 || drawerList==null) return;
        int added=0;
        int pagesScanned=0;
        while(drawerNextOffset>=0 && added<target && pagesScanned<40) {
            final int pageOff=drawerNextOffset;
            Session.Page p=ime.segments(pageOff,drawerSound);
            pagesScanned++;
            if(p==null || p.count()==0) { drawerNextOffset=-1; break; }
            drawerNextOffset=p.next();
            for(int i=0;i<p.count();i++) {
                String w=p.word(i);
                if(drawerSinglesOnly && w.length()!=1) continue;
                String disp=ime.isTraditional() ? Traditional.convert(w) : w;
                if(!drawerSeen.add(disp)) continue;
                String py=p.spelling(i).replace((char)39,' ');
                addDrawerCell(disp,disp,py,false,pageOff,i,drawerSound);
                added++;
            }
        }
        if(drawerNextOffset<0 && drawerRow!=null && drawerFree>0) {
            gap(drawerRow,drawerFree);
            drawerFree=0;
            drawerRow=null;
        }
    }

    private void addDrawerCell(String display, String commitWord, String sound, boolean whole,
                               int pageOff, int pageIdx, String soundFilter) {
        int span;
        int len=display.length();
        if(len<=1) span=1;
        else if(len<=2) span=2;
        else {
            int desired=dp(Math.max(44,Math.min(candidateSp,19)*len+14));
            span=Math.min(drawerCols,Math.max(2,(desired*drawerCols+drawerWidth-1)/drawerWidth));
        }
        if(drawerRow==null || drawerFree<span) {
            if(drawerRow!=null && drawerFree>0) gap(drawerRow,drawerFree);
            if(drawerList.getChildCount()>0) {
                View rule=new View(ime);
                rule.setBackgroundColor(divider);
                drawerList.addView(rule,-1,1);
            }
            drawerRow=line();
            drawerList.addView(drawerRow,-1,dp(38));
            drawerFree=drawerCols;
        } else if(drawerRow.getChildCount()>0) {
            View vrule=new View(ime);
            vrule.setBackgroundColor(divider);
            LayoutParams lp=new LayoutParams(1,dp(20));
            lp.gravity=Gravity.CENTER_VERTICAL;
            drawerRow.addView(vrule,lp);
        }
        boolean first=(drawerShown==0);
        drawerShown++;
        int textSp=len<=1 ? Math.max(17,candidateSp-1) :
                   len<=3 ? Math.max(16,candidateSp-2) : Math.max(14,candidateSp-4);
        TextView cell=text(display,textSp,first ? accent : ink);
        cell.setGravity(Gravity.CENTER);
        cell.setPadding(dp(2),0,dp(2),0);
        cell.setBackground(pillState(0,accentSoft,6,0));
        cell.setEllipsize(TextUtils.TruncateAt.END);
        if(first) cell.setTypeface(medium);
        cell.setContentDescription(display+" "+sound);
        if(whole) candidateMenu(cell);
        final String[] snap=drawerSnapshot;
        orderedTap(cell,v -> {
            if(!expanded || current!=snap) return;
            KeyGrid.feedback(v);
            if(whole) ime.choose(commitWord);
            else {
                Session.Page fresh=ime.segments(pageOff,soundFilter);
                if(fresh!=null && pageIdx<fresh.count()) ime.segment(fresh,pageIdx);
            }
        });
        drawerRow.addView(cell,new LayoutParams(0,LayoutParams.MATCH_PARENT,span));
        drawerFree-=span;
    }

    private void closeEditor() {
        ime.render();
    }

    void limitReached() {
        spelling.setText("已满，请先选词");
        spelling.setContentDescription("已达输入上限，请先选词或退格");
    }

    private String filter;
    private void browse(int offset,String soundFilter) {
        openCandidateDrawer(false,soundFilter);
    }

    private void beginEdit(String label) {
        ime.freezeRanking();
        expand.setVisibility(GONE);
        expanded=false;
        segments.setVisibility(GONE);
        edit.setVisibility(VISIBLE);
        hideShortcuts();
        editing = true;
        syncPreviewSurface();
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
        TextView v = text(value, candidateSp, active ? accent : ink);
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
        CharSequence top0=candidates[0].getVisibility()==VISIBLE ? candidates[0].getText() : null;
        CharSequence top1=candidates[1].getVisibility()==VISIBLE ? candidates[1].getText() : null;
        for(int i=0;i<page.count() && n<shortcuts.length;i++) {
            if(page.length(i)>=code.length()) continue;
            String word=page.word(i);
            if(word.length()>4 || (top0!=null && word.contentEquals(top0))
                    || (top1!=null && word.contentEquals(top1))
                    || (n>0 && word.contentEquals(shortcuts[0].getText()))) continue;
            if(n>0 && word.length()==1) break;
            if(n==0) {
                int wantIdx=(top0!=null && top0.length()>=4 && word.length()>=2) ? 1 : 2;
                if(strip.indexOfChild(shortcuts[0])!=wantIdx) {
                    strip.removeView(shortcuts[0]);
                    strip.addView(shortcuts[0],wantIdx);
                }
            }
            quickPage=page;
            shortcutIndex[n]=i;
            TextView target=shortcuts[n++];
            target.setText(word);
            target.setContentDescription("确认前段 "+word);
            target.setVisibility(VISIBLE);
        }
    }

    private final StringBuilder spellingBuf = new StringBuilder(32);

    // Prefer complete trailing syllables over a second long copy of the digits.
    // Only the visible label is shortened. The raw button keeps the full code.
    private void fitSpelling(boolean showRaw) {
        int room=innerWidth(composition)-dp(40)-spelling.getPaddingLeft()-spelling.getPaddingRight()-dp(2);
        if(edit.getVisibility()==VISIBLE) room-=edit.getLayoutParams().width;
        Paint paint=spelling.getPaint();
        String full=spellingBuf.toString();
        float width=paint.measureText(full);
        if(showRaw) {
            int limit=Math.min(dp(112),Math.max(dp(48),innerWidth(composition)/4));
            int rawWidth=Math.min(limit,Math.max(dp(48),room-(int)Math.ceil(width)));
            if(raw.getMaxWidth()!=rawWidth) raw.setMaxWidth(rawWidth);
            room-=rawWidth;
        }
        if(width<=room) return;
        int first=full.length()-paint.breakText(full,false,Math.max(0,room-paint.measureText("… ")),null);
        int cut=full.indexOf(' ',Math.max(0,first-1));
        if(cut<0) return;
        while(cut<full.length() && full.charAt(cut)==' ') cut++;
        if(cut>=full.length() || full.charAt(cut)=='✓' || full.charAt(cut)=='▾') return;
        spellingBuf.replace(0,cut,"… ");
    }
    private static void setVis(View v, int vis) {
        if (v != null && v.getVisibility() != vis) v.setVisibility(vis);
    }
    private static boolean sameChars(CharSequence a, CharSequence b) {
        if (a == b) return true;
        if (a == null || b == null || a.length() != b.length()) return false;
        for (int i = 0, n = a.length(); i < n; i++) if (a.charAt(i) != b.charAt(i)) return false;
        return true;
    }

    void show(boolean nine, boolean english, boolean restricted, String code, String[] items) {
        current = items;
        showRail(!code.isEmpty());
        hideShortcuts();
        boolean wasOpen = browsing || expanded;
        if(wasOpen) {
            expanded=false;
            setVis(panel, GONE);
            panel.removeAllViews();
            setRowsVisible(true);
            browsing=false;
            filter=null;
            drawerList=drawerRow=null;
            drawerSeen=null;
            drawerNextOffset=-1;
        }
        if(!"改字".contentEquals(edit.getText())) edit.setText("改字");
        int expandVis = code.isEmpty() ? GONE : VISIBLE;
        if(wasOpen || expand.getVisibility() != expandVis) expand.invalidate();
        expand.setContentDescription("展开候选字词");
        setVis(expand, expandVis);
        setVis(segments, GONE);
        if(splitKey!=null) {
            String label="分隔拼音";
            String action=code.isEmpty()?"换行":"重输";
            if(!action.contentEquals(retry.getText())) retry.setText(action);
            retry.setContentDescription(retry.getText());
            String wantHint=code.isEmpty()?null:"1";
            String wantSplit=code.isEmpty()?"1":"分隔";
            boolean splitChanged = (wantHint == null ? splitKey.hint != null : !wantHint.equals(splitKey.hint))
                    || !wantSplit.contentEquals(splitKey.getText());
            if(splitChanged) {
                splitKey.hint=wantHint;
                splitKey.setText(wantSplit);
            }
            String description=code.isEmpty()?"数字 1":label;
            if(!description.equals(splitKey.getContentDescription())) splitKey.setContentDescription(description);
        }
        keypad = nine;
        if (editing) {
            editing = false;
            strip.removeViews(baseCount,strip.getChildCount()-baseCount);
            if(!"改字".contentEquals(edit.getText())) edit.setText("改字");
        }
        if (picking) {
            picking = false;
            strip.removeViews(baseCount,strip.getChildCount()-baseCount);
            for (TextView v : candidates) v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,candidateSp);
        }
        boolean empty = code.isEmpty();
        if (enterKey != null) {
            String title = empty ? defaultEnter : nine ? "确认" : "原文";
            String face="换行".equals(title) ? "↵" : title;
            if(!face.contentEquals(enterKey.getText())) enterKey.setText(face);
            enterKey.setContentDescription(title);
        }
        setVis(idle, empty ? VISIBLE : GONE);
        preview(!empty);
        syncPreviewSurface();
        if (empty) {
            modeLabel=!ime.available()?"词典不可用 · 原文":restricted?"直接输入":english?"English":nine?"九键拼音":"全键拼音";
            shortLabel=!ime.available()?"原文":restricted?"直接":english?"EN":nine?"九键":"全拼";
            spelling.setContentDescription(null);
            raw.setContentDescription(null);
            if(spelling.length()!=0) spelling.setText("");
            if(raw.length()!=0) raw.setText("");
            for (TextView v : candidates) if(v.length()!=0) v.setText("");
            return;
        }
        String guess = items.length > 1 && !items[1].isEmpty() ? items[1] : code;
        String plain = guess.replace("'", "");
        boolean canPick = nine && ime.readings.available();
        spellingBuf.setLength(0);
        if(!ime.pending.fixed().isEmpty()) spellingBuf.append(ime.pending.fixed()).append(" · ");
        if(ime.pending.moving()) {
            int pos=ime.pending.cursor();
            int budget=Math.max(4,(getResources().getConfiguration().screenWidthDp-180)/10);
            int radius=Math.min(8,budget/2);
            int from=Math.max(0,pos-radius),to=Math.min(code.length(),pos+radius);
            if(from>0) spellingBuf.append('…');
            spellingBuf.append(code,from,pos).append('│').append(code,pos,to);
            if(to<code.length()) spellingBuf.append('…');
        } else if (code.endsWith("'")) {
            spellingBuf.append(code);
        } else if (nine || plain.equals(code)) {
            for (int k = 0, len = guess.length(); k < len; k++) {
                char ch = guess.charAt(k);
                spellingBuf.append(ch == '\'' ? ' ' : ch);
            }
        } else {
            spellingBuf.append(code);
        }
        if (canPick) spellingBuf.append(ime.readings.locked() ? "  ✓ ▾" : "  ▾");
        boolean showRaw=nine && items.length>0 && !ime.pending.moving();
        if(!ime.pending.moving() && guess.indexOf(39)>=0 && !code.endsWith("'"))
            fitSpelling(showRaw);
        if (!sameChars(spellingBuf, spelling.getText())) spelling.setText(spellingBuf);
        if (!code.contentEquals(raw.getText())) raw.setText(code);
        setVis(raw, showRaw ? VISIBLE : GONE);
        raw.setContentDescription("输入原始数字 " + code);

        spelling.setClickable(canPick);
        spelling.setLongClickable(canPick && guess.indexOf(39)>=0);
        spelling.setContentDescription((canPick ? "点按选音，长按定位音节 " : "正在输入 ") + code);
        for (int i=0; i<candidates.length; ++i) {
            boolean fallback = i == 0 && items.length == 0;
            boolean present = i*2 < items.length || fallback;
            setVis(candidates[i], present ? VISIBLE : GONE);
            if(present) {
                String word=fallback?code:items[2*i];
                if(!word.contentEquals(candidates[i].getText())) candidates[i].setText(word);
            }
        }
        prefixes(code);
        if(ime.pending.length()==Composition.LIMIT && !ime.pending.moving()) limitReached();
        if(scroll.getScrollX()!=0) scroll.scrollTo(0,0);
    }

    void cancelPresses() { rows.cancelPresses(); dismissBubble(false); }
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
            if(spaceKey==null) {
                spaceKey=v; spaceMic=false;
                normalSpace=v.getText().toString();
            }
            v.setContentDescription("空格，左右滑动移动光标，长按说话");
        }
        row.addView(v,row.getOrientation()==VERTICAL ? new LayoutParams(-1,0,weight)
                : new LayoutParams(0,-1,weight));
    }

    private void control(LinearLayout r, String title, String code, float weight) {
        key(r,title,code,weight,code.equals("delete") || code.equals("shift") ? 22 : 16,control);
    }

    final KeyArt art=new KeyArt();
    private final Paint fill=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.Rect glyphBounds=new android.graphics.Rect();
    private final Paint print=new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    final Typeface medium=Typeface.create("sans-serif-medium",Typeface.NORMAL);
    private final float unit=getResources().getDisplayMetrics().density;

    TextView toolIcon(int icon,String title,int color) {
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

    private Paint plushPaint;
    private Paint mattePaint;
    private Paint makePlushPaint() {
        int n=32;
        android.graphics.Bitmap bmp=android.graphics.Bitmap.createBitmap(n,n,android.graphics.Bitmap.Config.ARGB_8888);
        int seed=0x5f3759df;
        for(int py=0;py<n;py++) for(int px=0;px<n;px++) {
            seed=seed*1664525+1013904223;
            int v=(seed>>>24)&255;
            // Delicate woven felt/plush micro-grain: warm cream fleece specks + soft shadow pores.
            int c=v>185 ? 0x1affffff : v<65 ? 0x0f7c5850 : 0x00000000;
            bmp.setPixel(px,py,c);
        }
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new android.graphics.BitmapShader(bmp,
                android.graphics.Shader.TileMode.REPEAT,android.graphics.Shader.TileMode.REPEAT));
        return p;
    }

    private Paint makeMattePaint(boolean dark) {
        int n=48;
        android.graphics.Bitmap bmp=android.graphics.Bitmap.createBitmap(n,n,android.graphics.Bitmap.Config.ARGB_8888);
        int seed=0x27d4eb2d;
        int lightSpeck=dark ? 0x0bffffff : 0x0effffff;
        int darkPore=dark ? 0x12000000 : 0x0918202c;
        for(int py=0;py<n;py++) for(int px=0;px<n;px++) {
            seed=seed*1664525+1013904223;
            int v=(seed>>>24)&255;
            // Fine bead-blasted frosted matte micro-grain (no glossy reflection).
            int c=v>205 ? lightSpeck : v<58 ? darkPore : 0x00000000;
            bmp.setPixel(px,py,c);
        }
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new android.graphics.BitmapShader(bmp,
                android.graphics.Shader.TileMode.REPEAT,android.graphics.Shader.TileMode.REPEAT));
        return p;
    }

    private static int shadeColor(int color,float factor) {
        int r=Math.min(255,Math.max(0,Math.round(((color>>>16)&255)*factor)));
        int g=Math.min(255,Math.max(0,Math.round(((color>>>8)&255)*factor)));
        int b=Math.min(255,Math.max(0,Math.round((color&255)*factor)));
        return 0xff000000 | (r<<16) | (g<<8) | b;
    }

    // Keep the platform click, long-click and accessibility node, but record
    // the cap, its legends and its action as one hardware display list.
    private final class KeyFace extends View {
        final int face;
        int capFace;
        String hint;
        private String faceLabel;
        private android.graphics.LinearGradient jadeFinish;

        @Override protected void onSizeChanged(int w,int h,int oldW,int oldH) {
            super.onSizeChanged(w,h,oldW,oldH);
            if(theme!=Appearance.JADE_LIGHT || h<=0) return;
            // Use the mark's emerald gradient only on the action key.
            int from=face==confirm ? 0xff078c77 : face==control ? 0xffb8efdf : 0xffffffff;
            jadeFinish=new android.graphics.LinearGradient(0,0,0,h,from,face,
                    android.graphics.Shader.TileMode.CLAMP);
        }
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
            float inset=unit*(theme.plush ? 2.6f : theme.neumorphic ? 2.4f : theme.matte ? 2.1f : 2f);
            float top=unit*(theme.plush ? 2.8f : theme.neumorphic ? 3.2f : 3f),base=h-top;
            float radius=theme.plush
                    ? Math.min(unit*12.5f,(base-top)*.44f)
                    : Math.min(unit*(theme.neumorphic ? 8.5f : theme.matte ? 6.8f : 6.5f),(base-top)*.32f);
            boolean down=isPressed(),action=face==confirm;
            String tag=(String)getTag();
            // A press changes the tint, not the position of the legend or the bevel.
            int currentFace=down ? (action?confirmDown:active) : capFace;
            if(theme==Appearance.JADE_LIGHT) {
                float depth=unit*(down ? .55f : 1.8f);
                float lift=down ? unit*1.25f : 0;
                float r=Math.min(8*unit,(base-top)*.32f);
                fill.setStyle(Paint.Style.FILL);
                if(!down) {
                    fill.setColor(0x15105848);
                    c.drawRoundRect(inset-unit*.22f,top+unit,w-inset+unit*.22f,base+unit*.8f,r,r,fill);
                }
                fill.setColor(action ? confirmDown : rim);
                c.drawRoundRect(inset,top+lift,w-inset,base,r,r,fill);
                fill.setColor(currentFace);
                if(!down && capFace==face) fill.setShader(jadeFinish);
                c.drawRoundRect(inset,top+lift,w-inset,base-depth,r,r,fill);
                fill.setShader(null);
                if(!down) {
                    float half=unit*.33f;
                    fill.setStyle(Paint.Style.STROKE);
                    fill.setStrokeWidth(half*2);
                    fill.setColor(action ? 0x609fffe5 : face==control ? 0x90ffffff : highlight);
                    c.drawRoundRect(inset+half,top+half,w-inset-half,base-depth-half,r-half,r-half,fill);
                    fill.setStyle(Paint.Style.FILL);
                }
                y+=lift-unit*.4f;
            } else if(theme.plush) {
                // Cute macaron plush skeuomorphic keycaps: pastel color variety + fluffy halo shadow + 3D pillow cushion.
                int capColor=currentFace;
                int skirtColor;
                if(action) {
                    skirtColor=0xffc75973;
                } else if("shift".equals(tag) || "delete".equals(tag)) {
                    if(!down) capColor=0xffe5ddf4; // pastel lavender-lilac
                    skirtColor=0xffc8bddc;
                } else if("space".equals(tag)) {
                    if(!down) capColor=0xfffff7e6; // fluffy butter-cream
                    skirtColor=0xffe5d5ba;
                } else if(capFace==control) {
                    skirtColor=0xffb4d2c5; // deeper pistachio-mint skirt
                } else {
                    skirtColor=0xffe3d3cc; // warm rose-cream skirt
                }
                float pressDrop=down ? unit*1.5f : 0f;
                float capTop=top+pressDrop, capBottom=base-unit*2.2f+pressDrop;
                fill.setStyle(Paint.Style.FILL);
                if(!down) {
                    // 3-layer fluffy diffused halo shadow (毛绒绒柔光影)
                    fill.setColor(0x1278544b);
                    c.drawRoundRect(inset-unit*0.6f,top+unit*2.6f,w-inset+unit*0.6f,base+unit*1.2f,radius+unit*1.0f,radius+unit*1.0f,fill);
                    fill.setColor(0x1f78544b);
                    c.drawRoundRect(inset-unit*0.2f,top+unit*1.9f,w-inset+unit*0.2f,base+unit*0.55f,radius+unit*0.5f,radius+unit*0.5f,fill);
                }
                // Tactile 3D macaron cushion skirt (拟物厚度底座)
                fill.setColor(skirtColor);
                c.drawRoundRect(inset,top+unit*1.6f,w-inset,base,radius,radius,fill);
                // Chubby pillow keycap top
                fill.setColor(capColor);
                c.drawRoundRect(inset,capTop,w-inset,capBottom,radius,radius,fill);
                // Soft felt/plush micro-grain overlay
                if(plushPaint==null) plushPaint=makePlushPaint();
                c.drawRoundRect(inset,capTop,w-inset,capBottom,radius,radius,plushPaint);
                if(!down) {
                    // Puffy cloud-like top dome sheen
                    fill.setColor(action ? 0x26ffffff : 0x72ffffff);
                    float domeInset=inset+unit*1.8f;
                    c.drawRoundRect(domeInset,capTop+unit*0.9f,w-domeInset,capTop+(capBottom-capTop)*0.40f,radius*0.8f,radius*0.8f,fill);
                    // Cozy soft inner rim
                    fill.setStyle(Paint.Style.STROKE);
                    float stroke=Math.max(1f,unit*0.85f);
                    fill.setStrokeWidth(stroke);
                    fill.setColor(action ? 0x40ffffff : 0xb0ffffff);
                    float half=stroke*.5f;
                    c.drawRoundRect(inset+half,capTop+half,w-inset-half,capBottom-half,radius,radius,fill);
                    fill.setStyle(Paint.Style.FILL);
                }
                y+=pressDrop-unit*1.0f;
            } else if(theme.neumorphic) {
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
            } else if(theme.matte) {
                // Frosted matte PBT-like keycap: zero glossy glare, fine micro-grain, subtle 3D bevel thickness.
                float skirtDepth=unit*1.35f;
                float pressDrop=down ? unit*0.9f : 0f;
                float capTop=top+pressDrop, capBottom=base-skirtDepth+pressDrop;
                fill.setStyle(Paint.Style.FILL);
                if(!down) {
                    // Soft ambient occlusion shadow beneath keycap
                    fill.setColor(theme.dark ? 0x3a000000 : 0x16141a24);
                    c.drawRoundRect(inset-unit*0.15f,top+unit*2.0f,w-inset+unit*0.15f,base+unit*0.85f,radius+unit*0.35f,radius+unit*0.35f,fill);
                }
                // Subtle color-matched 3D matte skirt lip (physical thickness without heavy cartoon extrusion)
                float skirtFactor=theme.dark ? 0.62f : (action ? 0.80f : 0.85f);
                fill.setColor(shadeColor(currentFace,skirtFactor));
                c.drawRoundRect(inset,top+unit*1.25f,w-inset,base,radius,radius,fill);
                // Matte keycap top face
                fill.setColor(currentFace);
                c.drawRoundRect(inset,capTop,w-inset,capBottom,radius,radius,fill);
                // Fine frosted sandblasted micro-grain overlay
                if(mattePaint==null) mattePaint=makeMattePaint(theme.dark);
                c.drawRoundRect(inset,capTop,w-inset,capBottom,radius,radius,mattePaint);
                if(!down) {
                    // Restrained non-glossy contour defining the matte bevel edge
                    fill.setStyle(Paint.Style.STROKE);
                    float stroke=Math.max(1f,unit*0.6f);
                    fill.setStrokeWidth(stroke);
                    if(action) fill.setColor(0x1cffffff);
                    else if(theme.dark) fill.setColor(currentFace==paper ? 0x16ffffff : 0x10ffffff);
                    else fill.setColor(currentFace==paper ? 0x1418202c : 0x16000000);
                    float half=stroke*.5f;
                    c.drawRoundRect(inset+half,capTop+half,w-inset-half,capBottom-half,radius,radius,fill);
                    fill.setStyle(Paint.Style.FILL);
                }
                y+=pressDrop-skirtDepth*0.45f;
            } else {
                fill.setStyle(Paint.Style.FILL);
                if(!down) {
                    fill.setColor(rim);
                    c.drawRoundRect(inset,top+unit*1.15f,w-inset,base,radius,radius,fill);
                }
                float capTop=top+(down?unit:0), capBottom=base-(down?0:unit);
                fill.setColor(currentFace);
                c.drawRoundRect(inset,capTop,w-inset,capBottom,radius,radius,fill);
                if(!down) {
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
            if(!theme.plush && !theme.matte) y-=unit*.5f;
            CharSequence text=getText();

            int icon="delete".equals(tag)?KeyArt.ERASE:
                    "shift".equals(tag)?("⬆".contentEquals(text)?KeyArt.CAPS:KeyArt.SHIFT):
                    action && "↵".contentEquals(text)?KeyArt.RETURN:0;
            if(icon!=0) {
                int iconColor=color;
                if(icon==KeyArt.CAPS) {
                    fill.setColor(accent);
                    float bw=Math.min(18*unit,w*.5f-inset-2*unit);
                    float bh=Math.min(16*unit,(base-top)*.5f-2*unit);
                    c.drawRoundRect(x-bw,y-bh,x+bw,y+bh,8*unit,8*unit,fill);
                    iconColor=surface;
                    if(ime.capsLocked) {
                        fill.setColor(iconColor);
                        c.drawRect(x-8*unit,y+Math.min(10*unit,bh-3*unit),x+8*unit,y+Math.min(12*unit,bh-1*unit),fill);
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
            print.setTypeface(alpha || group || action || (capFace==paper && face==control) ? medium : Typeface.DEFAULT);
            print.setColor(color);
            float size=(alpha?19*unit:space?14.5f*unit:face==control && text.length()>=2?14.5f*unit:this.size)*keyFontScale;
            print.setTextSize(Math.min(size,h*(sub ? .41f : .54f)*Math.max(1f,keyFontScale)));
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
        legend(r,hint,hint);
    }

    private void legend(LinearLayout r,String hint,String output) {
        KeyFace v=(KeyFace)r.getChildAt(r.getChildCount()-1);
        v.hint=hint;
        v.setOnLongClickListener(view -> { ime.key("literal:"+output); return true; });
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
        String[] recent = (group == 0) ? ime.recentSymbols() : new String[0];
        String[][] rowsData = GLYPHS[group];
        if (group == 0 && recent.length > 0) {
            // Merge recent symbols into the front of the "常用" tab (deduplicated)
            java.util.ArrayList<String> flat = new java.util.ArrayList<>(30);
            for (String r : recent) if (!flat.contains(r)) flat.add(r);
            for (int i = 0; i < 3; i++) for (String g : GLYPHS[0][i]) if (!flat.contains(g)) flat.add(g);
            int idx = 0;
            for (int i = 0; i < 3; i++) {
                LinearLayout line = (LinearLayout) page.getChildAt(i);
                int rowCap = GLYPHS[0][i].length;
                for (int j = 0; j < CAPACITY[i]; j++) {
                    KeyFace v = (KeyFace) line.getChildAt(j);
                    boolean show = j < rowCap && idx < flat.size();
                    v.setVisibility(show ? VISIBLE : GONE);
                    if (!show) continue;
                    String glyph = flat.get(idx++);
                    v.setTag(glyph);
                    v.setText(glyph);
                    v.setContentDescription(glyph);
                }
            }
            return;
        }
        for(int i=0;i<3;i++) {
            LinearLayout line=(LinearLayout)page.getChildAt(i);
            String[] glyphs=rowsData[i];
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

    // One reusable overlay follows the most recent finger. The painted key
    // supplies its anchor, never the larger hit slop or the user's touch point.
    private KeyPreview floating;
    private final class KeyPreview extends View {
        private final Paint label=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Runnable fade=()->animate().alpha(0f).setDuration(50)
                .withEndAction(this::hideNow).start();
        private String value;
        private float baseline;
        KeyPreview() {
            super(Keyboard.this.ime);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            setBackground(borderedBox(paper,theme.neumorphic?9:7,rim));
            setElevation(dp(6));
            label.setTextAlign(Paint.Align.CENTER);
            label.setTypeface(medium);
            label.setColor(ink);
        }
        void show(KeyFace key,android.graphics.Rect tile,boolean symbol) {
            removeCallbacks(fade);
            animate().cancel();
            setAlpha(1);
            value=symbol && key.hint!=null ? key.hint : key.getText();
            label.setColor(symbol && key.hint!=null ? accent : ink);
            int dx=Math.round(unit*(theme.neumorphic?2.4f:2f));
            int dy=Math.round(unit*(theme.neumorphic?3.2f:3f));
            int bottom=oneHandWrap.getTop()+tile.bottom-dy;
            int height=tile.height()-2*dy;
            int cap=Math.min(bottom-height,Math.max(dp(30),Math.min(dp(48),Math.round(height*.78f))));
            if(cap<=0 || height<=0) { hideNow(); return; }
            int extra=dp(4);
            int rawLeft=oneHandWrap.getLeft()+rows.getLeft()+tile.left+dx-extra;
            int width=tile.width()-2*dx+2*extra;
            int maxW=Keyboard.this.getWidth();
            int left=maxW>0 ? Math.max(dp(2),Math.min(maxW-width-dp(2),rawLeft)) : rawLeft;
            label.setTextSize(Math.min(26*unit,Math.min(width*.84f,cap*.78f)));
            float measured=label.measureText(value);
            if(measured>width*.9f) label.setTextSize(label.getTextSize()*width*.9f/measured);
            baseline=(cap-label.ascent()-label.descent())*.5f;
            layout(left,bottom-height-cap,left+width,bottom);
            if(getParent()==null) Keyboard.this.getOverlay().add(this);
            invalidate();
        }
        @Override protected void onDraw(Canvas c) {
            c.drawText(value,getWidth()*.5f,baseline,label);
        }
        void hideNow() {
            removeCallbacks(fade);
            animate().cancel();
            if(getParent()!=null) Keyboard.this.getOverlay().remove(this);
            value=null;
        }
    }
    void bubble(View key,android.graphics.Rect tile,boolean symbol) {
        if(!(key instanceof KeyFace)) return;
        if(floating==null) floating=new KeyPreview();
        floating.show((KeyFace)key,tile,symbol);
    }
    void dismissBubble(boolean linger) {
        if(floating==null || floating.value==null) return;
        if(linger && ime.previewKeys() && android.animation.ValueAnimator.areAnimatorsEnabled())
            floating.postDelayed(floating.fade,70);
        else floating.hideNow();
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
        if(voicePanel!=null) {
            removeView(voicePanel);
            voicePanel=null;
            quickTools(null);
            setRowsVisible(true);
            idle.setVisibility(VISIBLE);
        }
        if(deck==null) return;
        ime.cancelAiReplies();
        removeView(deck);
        deck=null;
        setRowsVisible(true);
    }
    void openPanel(int mode) {
        if(mode==3 ? !ime.layoutAllowed() : !ime.toolsAllowed()) return;
        closePanel();
        cancelPresses();
        setRowsVisible(false);
        deck=DeckPanels.build(this,mode);
        addView(deck,-1,gridHeight);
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

    boolean isWideFoldable() {
        return getResources().getConfiguration().screenWidthDp >= 560;
    }

    private boolean splitQwerty() {
        return !nineGrid && oneHandActive == 0 && isWideFoldable()
                && Cloud.prefs(ime).getBoolean("splitFold", true);
    }

    private boolean splitDup() {
        return Cloud.prefs(ime).getBoolean("splitDup", true);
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
        boolean split = mode < 2 && splitQwerty();
        boolean dup = split && splitDup();
        int config=(digitsOnly?1:0)|(restricted?2:0)|(split?4:0)|(dup?8:0);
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
        } else if (splitQwerty()) {
            // Ergonomic split 26-key layout for unfolded foldables / tablets (all rows sum to 12.4f).
            // Symmetric 5.0 | 2.4 | 5.0 grid with optional duplicated center G / B keys for thumb comfort.
            boolean dup = splitDup();
            String[] leftSets  = {"qwert", "asdfg", dup ? "zxcvb" : "zxcv"};
            String[] rightSets = {"yuiop", dup ? "ghjkl" : "hjkl", "bnm"};
            String[][] leftHints = {
                {"1","2","3","4","5"},
                {"-","/",":",";","("},
                dup ? new String[]{"@",".","#", english ? "'" : "、", null}
                    : new String[]{"@",".","#", english ? "'" : "、"}
            };
            String[][] leftOuts = {
                {"1","2","3","4","5"},
                {"-","/", english ? ":" : "：", english ? ";" : "；", english ? "(" : "（"},
                dup ? new String[]{"@",".","#", english ? "'" : "、", null}
                    : new String[]{"@",".","#", english ? "'" : "、"}
            };
            String[][] rightHints = {
                {"6","7","8","9","0"},
                dup ? new String[]{null, ")", "~", english ? "\"" : "“", english ? "\"" : "”"}
                    : new String[]{")", "~", english ? "\"" : "“", english ? "\"" : "”"},
                {"?","!","…"}
            };
            String[][] rightOuts = {
                {"6","7","8","9","0"},
                dup ? new String[]{null, english ? ")" : "）", english ? "~" : "～", english ? "\"" : "“", english ? "\"" : "”"}
                    : new String[]{english ? ")" : "）", english ? "~" : "～", english ? "\"" : "“", english ? "\"" : "”"},
                {english ? "?" : "？", english ? "!" : "！", english ? "..." : "……"}
            };
            for (int i = 0; i < 3; i++) {
                LinearLayout r = row();
                if (i == 2) control(r, shift ? "⬆" : "⇧", "shift", dup ? 1.0f : 1.2f);
                float leftKeyW = i == 2 ? (dup ? 0.9f : 0.95f) : 1.0f;
                for (int j = 0; j < leftSets[i].length(); j++) {
                    String letter = leftSets[i].substring(j, j + 1);
                    key(r, letter, letter, leftKeyW, 18, paper);
                    if (leftHints[i][j] != null) legend(r, leftHints[i][j], leftOuts[i][j]);
                }
                gap(r, i == 2 && dup ? 1.9f : 2.4f);
                if (i == 1 && !dup) gap(r, 0.35f);
                for (int j = 0; j < rightSets[i].length(); j++) {
                    String letter = rightSets[i].substring(j, j + 1);
                    key(r, letter, letter, 1.0f, 18, paper);
                    if (rightHints[i][j] != null) legend(r, rightHints[i][j], rightOuts[i][j]);
                }
                if (i == 1 && !dup) gap(r, 0.65f);
                if (i == 2) control(r, "⌫", "delete", 2.0f);
            }
            setCaps(shift, english);
            LinearLayout last = row();
            control(last, "123", "num", 1.4f);
            KeyFace numKey = (KeyFace) last.getChildAt(last.getChildCount() - 1);
            numKey.hint = "符";
            numKey.setOnLongClickListener(v -> { ime.key("sym"); return true; });
            key(last, english ? "," : "，", english ? "," : "，", 1.2f, 19, control);
            legend(last, english ? "." : "。");
            key(last, english ? "English" : "中文", "space", 2.4f, 15, paper);
            gap(last, 2.4f);
            key(last, "空格", "space", 2.4f, 15, paper);
            if (restricted) control(last, "符号", "sym", 1.2f);
            else {
                control(last, "中/英", "lang", 1.2f);
                ((KeyFace) last.getChildAt(last.getChildCount() - 1)).setOnLongClickListener(v -> { ime.key("picker"); return true; });
            }
            key(last, enter, "enter", 1.4f, 15, confirm);
        } else {
            String[] sets={"qwertyuiop","asdfghjkl","zxcvbnm"};
            String[][] hints={
                {"1","2","3","4","5","6","7","8","9","0"},
                {"-","/",":",";","(",")","~", english ? "\"" : "“", english ? "\"" : "”"},
                {"@",".","#", english ? "'" : "、", "?","!","…"}
            };
            String[][] outs={
                {"1","2","3","4","5","6","7","8","9","0"},
                {"-","/", english ? ":" : "：", english ? ";" : "；", english ? "(" : "（",
                 english ? ")" : "）", english ? "~" : "～", english ? "\"" : "“", english ? "\"" : "”"},
                {"@",".","#", english ? "'" : "、", english ? "?" : "？", english ? "!" : "！",
                 english ? "..." : "……"}
            };
            for(int i=0;i<3;i++) {
                LinearLayout r=row();
                if(i==1) gap(r,.5f);
                if(i==2) control(r,shift ? "⬆" : "⇧","shift",1.5f);
                for(int j=0;j<sets[i].length();j++) {
                    String letter=sets[i].substring(j,j+1);
                    key(r,letter,letter,1,18,paper);
                    legend(r,hints[i][j],outs[i][j]);
                }
                if(i==1) gap(r,.5f);
                if(i==2) control(r,"⌫","delete",1.5f);
            }
            setCaps(shift,english);
            LinearLayout last=row();
            control(last,"123","num",1.50f);
            KeyFace numKey=(KeyFace)last.getChildAt(last.getChildCount()-1);
            numKey.hint="符";
            numKey.setOnLongClickListener(v->{ ime.key("sym"); return true; });
            key(last,english?",":"，",english?",":"，",1.25f,19,control);
            legend(last,english?".":"。");
            key(last,english?"English":"中文","space",4.50f,15,paper);
            if(restricted) control(last,"符号","sym",1.25f);
            else {
                control(last,"中/英","lang",1.25f);
                ((KeyFace)last.getChildAt(last.getChildCount()-1)).setOnLongClickListener(v->{ ime.key("picker"); return true; });
            }
            key(last,enter,"enter",1.50f,15,confirm);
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
