// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.content.SharedPreferences;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;

import static org.qingyan.ink.SettingsCatalog.*;

/** The system is the source of truth. Leaving setup never marks a step as done. */
final class SettingsHome {
    private final MainActivity ui;
    private final SharedPreferences prefs;
    private final TextView[] summaries=new TextView[TITLES.length];
    private LinearLayout hero;
    private TextView status;
    private EditText trial;
    private int step=-1;

    SettingsHome(MainActivity ui){
        this.ui=ui;
        prefs=Cloud.prefs(ui);
    }

    void build(LinearLayout body){
        LinearLayout header=new LinearLayout(ui);
        header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo=new ImageView(ui);
        logo.setImageResource(R.drawable.mark);
        header.addView(logo,ui.dp(44),ui.dp(44));
        LinearLayout brand=new LinearLayout(ui);
        brand.setPadding(ui.dp(11),0,0,0);
        brand.setOrientation(LinearLayout.VERTICAL);
        brand.addView(ui.label("轻言",23,ui.textColor,true));
        status=ui.label("",12,ui.subtleColor,false);
        brand.addView(status);
        header.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout search=new LinearLayout(ui);
        search.setGravity(Gravity.CENTER);
        search.setMinimumHeight(ui.dp(48));
        search.setPadding(ui.dp(12),0,ui.dp(15),0);
        search.setBackground(DialogStyle.pill(ui.cardColor,ui.tintColor,ui.dp(23),0,0));
        search.addView(ui.icon(KeyArt.SEARCH,ui.accentColor),ui.dp(22),ui.dp(24));
        TextView caption=ui.label("找设置",14,ui.accentColor,true);
        caption.setPadding(ui.dp(5),0,0,0);
        search.addView(caption);
        search.setOnClickListener(v->ui.open(FIND));
        header.addView(search);
        body.addView(header);
        hero=new LinearLayout(ui);
        hero.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,-2);
        hp.topMargin=ui.dp(16);
        body.addView(hero,hp);

        for(int i=0;i<GROUPS.length;i++){
            TextView heading=ui.label(HEADINGS[i],13,ui.subtleColor,true);
            if(android.os.Build.VERSION.SDK_INT>=28)heading.setAccessibilityHeading(true);
            heading.setPadding(ui.dp(5),ui.dp(18),0,ui.dp(7));
            body.addView(heading);
            LinearLayout panel=new LinearLayout(ui);
            panel.setOrientation(LinearLayout.VERTICAL);
            panel.setBackground(ui.shape(ui.cardColor,20));
            body.addView(panel,-1,-2);
            for(int page:GROUPS[i])entry(panel,page);
        }
        refresh();
    }

    private void entry(LinearLayout panel,int page){
        int kind, tint;
        switch(page){
            case LOOK: kind=KeyArt.PALETTE; tint=ui.accentColor; break;
            case TOUCH: kind=KeyArt.SLIDERS; tint=ui.night?0xffefb78e:0xffaf5a26; break;
            case TYPING: kind=KeyArt.KEYS; tint=ui.night?0xff9cacff:0xff556bb3; break;
            case SPEAK: kind=KeyArt.MIC; tint=ui.night?0xffc5a2ff:0xff8250a8; break;
            case TRANSLATE: kind=KeyArt.TRANSLATE; tint=ui.night?0xff88bcfc:0xff3875b6; break;
            case PACKS: kind=KeyArt.BOOK; tint=ui.night?0xffffc588:0xff9d6520; break;
            case PRIVACY: kind=KeyArt.PRIVACY; tint=ui.accentColor; break;
            default: kind=KeyArt.TOOLS; tint=ui.subtleColor;
        }
        if(panel.getChildCount()>0){
            View line=new View(ui);
            line.setBackgroundColor(ui.lineColor);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,1);
            lp.leftMargin=ui.dp(61);
            panel.addView(line,lp);
        }
        LinearLayout row=new LinearLayout(ui);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(ui.dp(60));
        row.setPadding(ui.dp(14),ui.dp(8),ui.dp(15),ui.dp(8));
        View icon=ui.icon(kind,tint);
        icon.setBackground(ui.shape((tint&0xffffff)|0x19000000,11));
        row.addView(icon,ui.dp(35),ui.dp(35));
        LinearLayout labels=new LinearLayout(ui);
        labels.setGravity(Gravity.CENTER_VERTICAL);
        labels.setPadding(ui.dp(12),0,ui.dp(6),0);
        boolean stack=ui.compact();
        if(stack)labels.setOrientation(LinearLayout.VERTICAL);
        TextView title=ui.label(TITLES[page],16,ui.textColor,true);
        labels.addView(title);
        TextView value=ui.label("",13,ui.subtleColor,false);
        summaries[page]=value;
        if(stack)labels.addView(value);
        else {
            value.setPadding(ui.dp(8),0,0,0);
            value.setGravity(Gravity.END);
            value.setMaxLines(2);
            value.setEllipsize(TextUtils.TruncateAt.END);
            labels.addView(value,new LinearLayout.LayoutParams(0,-2,1));
        }
        row.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
        row.addView(ui.label("›",21,ui.subtleColor,false));
        row.setBackground(DialogStyle.pill(0,ui.tintColor,ui.dp(18),0,0));
        row.setOnClickListener(v->ui.open(page));
        panel.addView(row);
    }

    void refresh(){
        int state=ui.selected()?2:ui.enabled()?1:0;
        if(state!=step){
            step=state;
            hero.removeAllViews();
            trial=null;
            if(step==2)ready();else setup();
        }
        ui.syncLayout();
        if(trial!=null)trial.setHint(ui.nine()?"点这里，按 64426，选「你好」":"点这里，输入 nihao，选「你好」");
        summaries[LOOK].setText((ui.nine()?"九键":"26 键")+" · "+Appearance.themeName(prefs));
        summaries[TOUCH].setText("高度 · 震动 · 声音");
        summaries[TYPING].setText("短语 · 繁体 · 模糊音");
        summaries[TRANSLATE].setText(prefs.contains("secret")?
                Cloud.LANG[Math.max(0,Math.min(Cloud.LANG.length-1,prefs.getInt("language",1)))].split("（")[0]:"语气 · 怎么回");
        summaries[PRIVACY].setText("已学词 · 剪贴板");
        summaries[MORE].setText("使用技巧 · 分享设置");
        models();
    }

    void models(){
        String voice=VoiceSettings.summary(ui);
        summaries[SPEAK].setText("未设置".equals(voice)?"选择听写方式":voice);
        boolean neural=prefs.getBoolean("neural",false), gram=DictionaryStore.selected(DictionaryStore.GRAMMAR);
        String state=gram && neural?"已全部启用":gram || neural?"已部分启用":"内置词典可用";
        if(DictionaryStore.selected(DictionaryStore.LEXICON))state="使用外部词典";
        summaries[PACKS].setText(DictionaryStore.downloading()&&!DictionaryStore.voiceTransfer()?"下载中":state);
    }

    private void setup(){
        status.setText("欢迎使用");
        LinearLayout box=ui.cardBox();
        TextView count=ui.label("设置键盘   "+(step+1)+" / 2",13,ui.accentColor,true);
        box.addView(count);
        TextView title=ui.label(step==0?"先在系统里开启轻言":"再选轻言作为键盘",21,ui.textColor,true);
        title.setPadding(0,ui.dp(8),0,ui.dp(6));
        box.addView(title);
        TextView detail=ui.label(step==0?"打开「轻言输入法」右侧的开关，按系统提示确认，再返回这里。":"在弹出的键盘列表里点「轻言输入法」。选好就可以在这里试打。",15,ui.subtleColor,false);
        detail.setLineSpacing(ui.dp(3),1);
        box.addView(detail);
        TextView next=ui.action(step==0?"去系统设置开启":"选择轻言输入法",true,v->ui.activate());
        next.setMinHeight(ui.dp(50));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin=ui.dp(15);
        box.addView(next,lp);
        ui.note(box,"拼音打字无需注册或下载模型，断网也能用。");
        hero.addView(box);
        if(step==0){
            TextView tip=ui.label("为什么系统会提示输入风险？",13,ui.accentColor,true);
            tip.setGravity(Gravity.CENTER);
            tip.setMinHeight(ui.dp(48));
            tip.setOnClickListener(v->ui.showDialog(new android.app.AlertDialog.Builder(ui)
                .setTitle("开启输入法前")
                .setMessage("安卓会提醒你，键盘可以接触输入的文字。请只启用你信任的输入法。\n\n轻言的普通打字和选词在本机完成。使用翻译、云端语音或智能整理时，会向你选的服务发送相应内容。可在「学习与隐私」管理本机记录。")
                .setPositiveButton("知道了",null).create()));
            hero.addView(tip,-1,-2);
        }
    }

    private void ready(){
        status.setText("正在使用轻言");
        LinearLayout panel=new LinearLayout(ui);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(ui.dp(16),ui.dp(8),ui.dp(16),ui.dp(12));
        panel.setBackground(new Landscape(ui.dp(22),ui.night));
        LinearLayout top=new LinearLayout(ui);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(ui.label("试打",15,ui.accentColor,true),new LinearLayout.LayoutParams(0,-2,1));
        TextView clear=ui.label("清空",14,ui.accentColor,true);
        clear.setGravity(Gravity.CENTER);
        clear.setVisibility(View.GONE);
        clear.setOnClickListener(v->trial.getText().clear());
        top.addView(clear,ui.dp(54),ui.dp(48));
        TextView swap=ui.label("换输入法",14,ui.accentColor,true);
        swap.setOnClickListener(v->ui.activate());
        swap.setGravity(Gravity.CENTER);
        swap.setMinimumHeight(ui.dp(48));
        top.addView(swap);
        panel.addView(top);
        trial=new EditText(ui);
        trial.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        trial.setBackground(null);
        trial.setTextSize(ui.compact()?16:17);
        trial.setTextColor(ui.textColor);
        trial.setHintTextColor(ui.night?ui.subtleColor:0xff295649);
        trial.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        trial.setPadding(0,0,0,ui.dp(7));
        trial.setMinHeight(ui.dp(56));
        trial.setMaxLines(3);
        trial.setSaveEnabled(false);
        trial.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        trial.setOnFocusChangeListener((v,focused)->clear.setVisibility(focused || trial.length()>0?View.VISIBLE:View.GONE));
        trial.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){clear.setVisibility(trial.hasFocus() || s.length()>0?View.VISIBLE:View.GONE);}
            public void afterTextChanged(android.text.Editable t){}
        });
        panel.addView(trial,-1,-2);
        panel.setOnClickListener(v->{
            trial.requestFocus();
            ui.getSystemService(InputMethodManager.class).showSoftInput(trial,0);
        });
        hero.addView(panel);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin=ui.dp(10);
        hero.addView(ui.layoutChoice(),lp);
    }
}
