// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.net.Uri;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;

public class MainActivity extends Activity {
    // Keep the editor task intact when settings are opened from the IME.
    public static final class FromKeyboard extends MainActivity {
        @Override protected void onNewIntent(Intent intent) {
            super.onNewIntent(intent);
            setIntent(intent);
            recreate();
        }
    }

    private final Starter starter=new Starter();
    private final PackSettings packUi=new PackSettings(this,starter);
    private AlertDialog confirmDialog;
    void showDialog(AlertDialog dialog) {
        if(isFinishing() || isDestroyed()) return;
        if(confirmDialog!=null) confirmDialog.dismiss();
        confirmDialog=dialog;
        dialog.setOnDismissListener(d->{ if(confirmDialog==d) confirmDialog=null; });
        dialog.show();
        DialogStyle.polish(dialog,this);
    }
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener neuralWatch=this::onNeuralPrefChanged;
    private void onNeuralPrefChanged(android.content.SharedPreferences p,String k) {
        if("neural".equals(k) && !isDestroyed() && !isFinishing()) {
            if(section==HOME) refreshPackSummary();
            else if(section==PACKS) packUi.refreshNeuralState();
        }
    }
    private Cloud.Job aiJob;
    void openAiCustomize() {
        openAiCustomize("");
    }
    private void openAiCustomize(String prefill) {
        android.content.SharedPreferences p=Cloud.prefs(this);
        if(!p.contains("secret") || p.getString("base","").isEmpty()) {
            if(section==TRANSLATE) {
                Toast.makeText(this,"请先在下方填写并保存大模型 API Key",Toast.LENGTH_SHORT).show();
                return;
            }
            showDialog(new AlertDialog.Builder(this).setTitle("请先配置大模型")
                .setMessage("AI 一句话定制复用「AI 与翻译」的大模型接口与密钥，配置一次即可使用。")
                .setNegativeButton("取消",null)
                .setPositiveButton("去配置",(d,w)->startActivity(new Intent(this,getClass()).putExtra("section",TRANSLATE))).create());
            return;
        }
        DialogStyle.Palette pal=new DialogStyle.Palette(this);
        LinearLayout outer=new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setPadding(dp(18),dp(12),dp(18),dp(12));

        LinearLayout card=new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(DialogStyle.round(pal.card,dp(26),pal.border,Math.max(1,dp(1))));
        card.setPadding(dp(20),dp(18),dp(20),dp(18));
        card.setElevation(dp(12));

        // Top badge + close row
        LinearLayout topRow=new LinearLayout(this);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView badge=label("AI STUDIO",10,pal.accent,true);
        badge.setLetterSpacing(.14f);
        badge.setBackground(DialogStyle.round(pal.accentSoft,dp(10),0,0));
        badge.setPadding(dp(9),dp(4),dp(9),dp(4));
        topRow.addView(badge,-2,-2);
        topRow.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
        AlertDialog[] holder=new AlertDialog[1];
        TextView close=label("×",20,pal.muted,false);
        close.setGravity(Gravity.CENTER);
        close.setBackground(DialogStyle.pill(pal.field,pal.active,dp(15),0,0));
        close.setOnClickListener(v->{ if(holder[0]!=null) holder[0].dismiss(); });
        topRow.addView(close,dp(30),dp(30));
        card.addView(topRow,-1,-2);

        TextView title=label("一句话定制",20,pal.ink,true);
        title.setPadding(0,dp(10),0,dp(4));
        card.addView(title);
        TextView sub=label("描述想要的键盘配色、翻译人设或快捷短语，生成后自动应用并加入主题列表。",13,pal.muted,false);
        sub.setLineSpacing(dp(2),1f);
        sub.setPadding(0,0,0,dp(14));
        card.addView(sub);

        EditText input=field("例如：黑金赛博朋克配色、暖羊皮纸浅色、发 X 吐槽人设…",InputType.TYPE_CLASS_TEXT);
        input.setSingleLine(false);
        input.setMinLines(2);
        input.setMaxLines(4);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setBackground(DialogStyle.round(pal.field,dp(16),pal.border,Math.max(1,dp(1))));
        input.setPadding(dp(14),dp(12),dp(14),dp(12));
        if(prefill!=null && !prefill.isEmpty()) {
            input.setText(prefill);
            input.setSelection(prefill.length());
        }
        card.addView(input,-1,dp(82));

        TextView chipHead=label("灵感速选",12,pal.muted,true);
        chipHead.setPadding(dp(2),dp(14),0,dp(8));
        card.addView(chipHead);

        String[][] presets={
            {"⚡ 黑金赛博","黑金赛博朋克深色皮肤配色"},
            {"📜 暖羊皮纸","护眼暖羊皮纸浅色皮肤配色"},
            {"🌸 樱花粉白","温柔樱花粉白浅色皮肤配色"},
            {"💬 发X吐槽人设","发 X 吐槽专用英文翻译人设，幽默犀利接地气"}
        };
        for(int r=0;r<2;r++) {
            LinearLayout row=new LinearLayout(this);
            LinearLayout.LayoutParams rlp=new LinearLayout.LayoutParams(-1,-2);
            if(r>0) rlp.topMargin=dp(8);
            for(int c=0;c<2;c++) {
                String tag=presets[r*2+c][0], promptText=presets[r*2+c][1];
                TextView chip=label(tag,13,pal.accent,true);
                chip.setGravity(Gravity.CENTER);
                chip.setSingleLine(true);
                chip.setBackground(DialogStyle.pill(pal.accentSoft,pal.active,dp(13),0,0));
                chip.setPadding(dp(10),dp(9),dp(10),dp(9));
                chip.setOnClickListener(v->{ input.setText(promptText); input.setSelection(promptText.length()); });
                LinearLayout.LayoutParams clp=new LinearLayout.LayoutParams(0,-2,1);
                if(c>0) clp.leftMargin=dp(8);
                row.addView(chip,clp);
            }
            card.addView(row,rlp);
        }

        TextView go=label("✨ 生成并自动应用",15,pal.onAccent(),true);
        go.setGravity(Gravity.CENTER);
        int pressedAccent=(pal.accent & 0x00ffffff) | 0xcc000000;
        go.setBackground(DialogStyle.pill(pal.accent,pressedAccent,dp(15),0,0));
        go.setOnClickListener(v->{
            String req=input.getText().toString().trim();
            if(req.isEmpty()) { Toast.makeText(this,"请先输入一句描述或点上方灵感",Toast.LENGTH_SHORT).show(); return; }
            if(holder[0]!=null) holder[0].dismiss();
            runAiCustomize(p,req);
        });
        LinearLayout.LayoutParams goLp=new LinearLayout.LayoutParams(-1,dp(48));
        goLp.topMargin=dp(16);
        card.addView(go,goLp);

        ScrollView wrap=new ScrollView(this);
        wrap.setVerticalScrollBarEnabled(false);
        wrap.addView(card,-1,-2);
        outer.addView(wrap,-1,-2);
        AlertDialog dialog=DialogStyle.custom(this,outer);
        holder[0]=dialog;
        showDialog(dialog);
    }
    private void runAiCustomize(android.content.SharedPreferences p,String request) {
        if(aiJob!=null) aiJob.cancel();
        Cloud.Job job=new Cloud.Job();
        aiJob=job;
        DialogStyle.Palette pal=new DialogStyle.Palette(this);
        LinearLayout outer=new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setPadding(dp(28),dp(12),dp(28),dp(12));
        LinearLayout card=new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setBackground(DialogStyle.round(pal.card,dp(24),pal.border,Math.max(1,dp(1))));
        card.setPadding(dp(22),dp(24),dp(22),dp(18));
        android.widget.ProgressBar spin=new android.widget.ProgressBar(this);
        spin.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(pal.accent));
        card.addView(spin,dp(38),dp(38));
        TextView head=label("AI 正在调色与生成…",16,pal.ink,true);
        head.setPadding(0,dp(14),0,dp(4));
        card.addView(head);
        TextView hint=label("完成后自动生效并加入主题列表",13,pal.muted,false);
        card.addView(hint);
        AlertDialog[] loadHolder=new AlertDialog[1];
        TextView cancelBtn=label("取消",14,pal.muted,true);
        cancelBtn.setGravity(Gravity.CENTER);
        cancelBtn.setBackground(DialogStyle.pill(pal.field,pal.active,dp(12),0,0));
        cancelBtn.setOnClickListener(v->{
            if(aiJob==job) aiJob=null;
            job.cancel();
            if(loadHolder[0]!=null) loadHolder[0].dismiss();
        });
        LinearLayout.LayoutParams cLp=new LinearLayout.LayoutParams(dp(110),dp(40));
        cLp.topMargin=dp(16);
        card.addView(cancelBtn,cLp);
        outer.addView(card,-1,-2);
        AlertDialog loading=DialogStyle.custom(this,outer);
        loadHolder[0]=loading;
        loading.setOnCancelListener(d->{ if(aiJob==job) aiJob=null; job.cancel(); });
        showDialog(loading);
        new Thread(()->{
            try {
                String json=job.generateProfile(p,request);
                String[] aiName={""};
                Profile profile=Profile.fromAi(json,aiName);
                runOnUiThread(()->{
                    if(aiJob!=job || isFinishing() || isDestroyed()) return;
                    aiJob=null;
                    if(confirmDialog==loading) { loading.dismiss(); confirmDialog=null; }
                    try {
                        profile.apply(p, true);
                        String toast="已应用 AI 定制";
                        if(profile.hasColors()) {
                            String themeName=!aiName[0].isEmpty() ? aiName[0]
                                    : request.replaceAll("(配色|主题|皮肤|风格|一下|帮我|给我|一套|一个|的)","").trim();
                            if(themeName.isEmpty()) themeName=request;
                            Appearance.addCustomTheme(p,themeName,profile.themeBase(),profile.colors());
                            toast="已添加并应用主题「"+Appearance.themeName(p)+"」";
                        } else if(profile.hasStyle()) {
                            toast="已应用 AI 翻译人设";
                        } else if(profile.hasPhrases()) {
                            toast="已应用 AI 快捷短语";
                        }
                        Toast.makeText(this,toast,Toast.LENGTH_SHORT).show();
                        recreate();
                    } catch(Exception ignored) {
                        Toast.makeText(this,"配置未应用",Toast.LENGTH_SHORT).show();
                    }
                });
            } catch(Exception e) {
                runOnUiThread(()->{
                    if(aiJob!=job || isFinishing() || isDestroyed()) return;
                    aiJob=null;
                    if(confirmDialog==loading) { loading.dismiss(); confirmDialog=null; }
                    String msg=e instanceof Cloud.Status ? e.getMessage() : "AI 返回的配置格式无效，请重试或换一种描述。";
                    showDialog(new AlertDialog.Builder(this).setTitle("生成未完成")
                        .setMessage(msg)
                        .setNegativeButton("关闭",null)
                        .setPositiveButton("修改重试",(d,w)->openAiCustomize(request)).create());
                });
            }
        },"ink-ai-profile").start();
    }

    @Override protected void onDestroy() {
        if(aiJob!=null) { aiJob.cancel(); aiJob=null; }
        starter.dismiss();
        if(confirmDialog!=null) { confirmDialog.dismiss(); confirmDialog=null; }
        super.onDestroy();
    }
    private void profileFile(int request) {
        boolean export=request!=IMPORT_PROFILE;
        Intent intent=new Intent(export?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType(export?"application/json":"*/*");
        if(export) intent.putExtra(Intent.EXTRA_TITLE,"qingyan.json");
        try { startActivityForResult(intent,request); }
        catch(android.content.ActivityNotFoundException ignored) {
            Toast.makeText(this,"当前设备未安装文件选择器",Toast.LENGTH_SHORT).show();
        }
    }
    private void profileResult(int request,Uri uri) {
        if(uri==null || !"content".equals(uri.getScheme())) return;
        boolean export=request==EXPORT_PROFILE || request==EXPORT_PROFILE_TEXT;
        boolean include=request==EXPORT_PROFILE_TEXT;
        new Thread(()->{
            try {
                if(export) {
                    byte[] data=Profile.export(Cloud.prefs(this),include).getBytes("UTF-8");
                    try(java.io.OutputStream out=getContentResolver().openOutputStream(uri,"wt")) { out.write(data); }
                    runOnUiThread(()->Toast.makeText(this,"已导出配置",0).show());
                } else {
                    Profile profile;
                    try(java.io.InputStream in=getContentResolver().openInputStream(uri)) { profile=Profile.read(in); }
                    String preview=profile.preview();
                    runOnUiThread(()->{
                        showDialog(new AlertDialog.Builder(this).setTitle("应用以下配置？")
                            .setMessage("仅更改列出的设置。短语和配色按整组替换，请确认自定义提示词可信。\n\n"+preview)
                            .setNegativeButton("取消",null).setPositiveButton("应用",(d,w)->{
                                try { profile.apply(Cloud.prefs(this)); recreate(); }
                                catch(Exception ignored) { Toast.makeText(this,"配置未应用",0).show(); }
                            }).create());
                    });
                }
            } catch(Exception ignored) {
                runOnUiThread(()->Toast.makeText(this,export?"无法保存配置":"请检查配置格式与大小（最多 64 KB）",0).show());
            }
        },"ink-profile").start();
    }
    private static final int IMPORT_PROFILE=16,EXPORT_PROFILE=17,EXPORT_PROFILE_TEXT=18;
    static final int PICK_PACK = 4, PICK_NEURAL=15;
    private LinearLayout saveBar;
    Runnable refreshOffline;
    static final int HOME=0, LOOK=1, TRANSLATE=2, SPEAK=3, PACKS=4, PRIVACY=5;
    private static final String[] TITLES={"轻言","键盘与手感","AI 与翻译","语音输入","词典与模型","输入与隐私"};
    private final TextView[] summaries=new TextView[TITLES.length];
    private TextView activation;
    private int section;
    private void open(int index) {
        startActivity(new Intent(this,MainActivity.class).putExtra("section",index));
    }
    private boolean selected() {
        String name=Settings.Secure.getString(getContentResolver(),Settings.Secure.DEFAULT_INPUT_METHOD);
        return name!=null && name.startsWith(getPackageName()+"/");
    }
    private void refreshHome() {
        if(section!=HOME) return;
        boolean active=selected();
        boolean enabled=active || enabled();
        activation.setText(active?"✓  使用中":enabled?"切换键盘":"启用键盘");
        activation.setContentDescription(active?"已使用轻言，点击切换键盘":activation.getText());
        activation.setTextColor(active?accentColor:0xffffffff);
        activation.setBackground(shape(active?tintColor:0xff107258,20));
        android.content.SharedPreferences p=Cloud.prefs(this);
        summaries[LOOK].setText(Appearance.themeName(p));
        summaries[TRANSLATE].setText(p.contains("secret")?Cloud.LANG[p.getInt("language",1)].split("（")[0]:"未设置");
        summaries[SPEAK].setText(OfflineVoice.enabled(p)?(OfflineVoice.installed(this)?"离线中文":"离线包未安装"):p.contains("voiceSecret")?new String[]{"Whisper","腾讯","豆包"}[p.getInt("speech",0)]:"未设置");
        summaries[PRIVACY].setText(p.getBoolean("learn",true)?"学习已开":"学习已关");
        refreshPackSummary();
    }
    private void refreshPackSummary() {
        android.content.SharedPreferences p=Cloud.prefs(this);
        summaries[PACKS].setText(DictionaryStore.downloading()?"下载中":
                (DictionaryStore.selected(DictionaryStore.LEXICON)?"外部词典":"内置词典")+
                (DictionaryStore.selected(DictionaryStore.GRAMMAR)?" · 语法":"")+
                (p.getBoolean("neural",false)?" · 4M":""));
    }
    // The system picker can change the active IME without pausing this page.
    private final android.database.ContentObserver imeChange=new android.database.ContentObserver(
            new android.os.Handler(android.os.Looper.getMainLooper())) {
        @Override public void onChange(boolean selfChange) {
            if(!isDestroyed() && !isFinishing()) refreshHome();
        }
    };
    private boolean enabled() {
        InputMethodManager manager=getSystemService(InputMethodManager.class);
        for(android.view.inputmethod.InputMethodInfo info:manager.getEnabledInputMethodList()) {
            if(getPackageName().equals(info.getPackageName())) return true;
        }
        return false;
    }
    private void activate() {
        if(enabled()) { getSystemService(InputMethodManager.class).showInputMethodPicker(); return; }
        startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS));
    }
    private final DictionaryStore.Status onStatus = (text,busy,external,grammar) -> {
        if(!busy && section==HOME && Intent.ACTION_MAIN.equals(getIntent().getAction())) starter.prompt(this,null);
        if(section==HOME) { refreshPackSummary(); return; }
        if(section==PACKS) packUi.onStatus(text,busy,external,grammar);
    };

    @Override protected void onResume() {
        super.onResume();
        if(refreshOffline!=null) refreshOffline.run();
        if(section==HOME) getContentResolver().registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.DEFAULT_INPUT_METHOD),false,imeChange);
        Cloud.prefs(this).registerOnSharedPreferenceChangeListener(neuralWatch);
        refreshHome();
        packUi.refreshNeuralLabel();
        DictionaryStore.observe(this,onStatus);
    }

    @Override protected void onPause() {
        Cloud.prefs(this).unregisterOnSharedPreferenceChangeListener(neuralWatch);
        if(section==HOME) getContentResolver().unregisterContentObserver(imeChange);
        DictionaryStore.forget(onStatus);
        super.onPause();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request,result,data);
        if(request==IMPORT_PROFILE || request==EXPORT_PROFILE || request==EXPORT_PROFILE_TEXT) {
            if(result==RESULT_OK && data!=null) profileResult(request,data.getData());
            return;
        }
        if(section!=PACKS) return;
        if(request==PICK_NEURAL && result==RESULT_OK && data!=null && data.getData()!=null &&
                "content".equals(data.getData().getScheme())) { packUi.changeNeural(data.getData()); return; }
        if(request!=PICK_PACK || result!=RESULT_OK || data==null) return;
        ClipData clips=data.getClipData();
        int count=clips==null ? 1 : clips.getItemCount();
        if(count<1 || count>2) {
            Toast.makeText(this,"一次可选一份词典和一份模型",Toast.LENGTH_SHORT).show();
            return;
        }
        Uri[] files=new Uri[count];
        for(int i=0;i<count;++i) files[i]=clips==null ? data.getData() : clips.getItemAt(i).getUri();
        packUi.importFiles(files);
    }

    private void confirmFile() {
        Intent intent=getIntent();
        if (!Intent.ACTION_VIEW.equals(intent.getAction())) return;
        Uri uri=intent.getData();
        if (uri==null || !"content".equals(uri.getScheme())) {
            Toast.makeText(this,"请从文件管理器打开本地词典或模型",Toast.LENGTH_SHORT).show();
            return;
        }
        String path=uri.getLastPathSegment();
        String name=path==null ? "" : path.substring(path.lastIndexOf('/')+1);
        if (name.length()>70 || name.matches("(?s).*[\\p{Cc}\\p{Cf}].*")) name="";
        boolean neural=name.toLowerCase(java.util.Locale.ROOT).endsWith(".safetensors")
                || "application/x-safetensors".equals(intent.getType());
        showDialog(new AlertDialog.Builder(this).setTitle("导入并启用文件？")
                .setMessage((name.isEmpty() ? "" : name+"\n\n")+"只导入可信来源的词典、语法或 4M 模型。校验通过后替换当前同类文件。")
                .setNegativeButton("取消",(d,w) -> intent.setAction(null))
                .setOnCancelListener(d -> intent.setAction(null))
                .setPositiveButton("导入",(d,w) -> {
                    intent.setAction(null);
                    if(neural) packUi.changeNeural(uri); else packUi.importFiles(new Uri[]{uri});
                }).create());
    }

    EditText field(String hint, int type) {
        EditText v=new EditText(this);
        v.setHint(hint);
        v.setSingleLine();
        v.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | type);
        v.setTextSize(15);
        v.setTextColor(textColor);
        v.setHintTextColor(subtleColor);
        v.setBackground(bordered(fieldColor,12,lineColor,1));
        v.setPadding(dp(12),dp(10),dp(12),dp(10));
        v.setSaveEnabled(false);
        v.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        return v;
    }

    Spinner options(LinearLayout panel,String[] values,int selected) {
        Spinner pick=new Spinner(this);
        ArrayAdapter<String> a=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,values);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        pick.setAdapter(a);
        pick.setSelection(selected);
        LinearLayout wrap=new LinearLayout(this);
        wrap.setBackground(bordered(fieldColor,12,lineColor,1));
        wrap.setPadding(dp(8),0,dp(4),0);
        wrap.addView(pick,-1,dp(44));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin=dp(8);
        panel.addView(wrap,lp);
        return pick;
    }
    Spinner preference(LinearLayout parent,String name,String[] values,int current) {
        LinearLayout row=new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView caption=label(name,15,textColor,false);
        caption.setPadding(0,dp(8),dp(12),0);
        row.addView(caption);
        LinearLayout box=new LinearLayout(this);
        row.addView(box,new LinearLayout.LayoutParams(0,-2,1));
        Spinner select=options(box,values,current);
        select.setPrompt(name);
        parent.addView(row);
        return select;
    }
    LinearLayout card(LinearLayout body,String title) {
        LinearLayout section=new LinearLayout(this);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setBackground(bordered(cardColor,20,lineColor,1));
        section.setPadding(dp(18),dp(18),dp(18),dp(18));
        TextView head=label(title,17,textColor,true);
        head.setPadding(0,0,0,dp(6));
        section.addView(head);
        body.addView(new View(this),1,dp(14));
        body.addView(section);
        return section;
    }
    void select(Spinner picker,java.util.function.IntConsumer apply) {
        picker.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onNothingSelected(AdapterView<?> p) {}
            public void onItemSelected(AdapterView<?> p,View v,int i,long id) { apply.accept(i); }
        });
    }
    private LinearLayout pickerRow(LinearLayout parent,String title,String[] values,int initial,java.util.function.IntConsumer onPick) {
        int[] cur={Math.max(0,Math.min(values.length-1,initial))};
        LinearLayout row=new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(48));
        row.setPadding(dp(2),dp(6),dp(2),dp(6));
        TextView left=label(title,15,textColor,false);
        row.addView(left,new LinearLayout.LayoutParams(0,-2,1));
        TextView val=label(values[cur[0]]+"  ▾",13,accentColor,true);
        val.setBackground(DialogStyle.pill(tintColor,lineColor,dp(11),0,0));
        val.setPadding(dp(11),dp(7),dp(11),dp(7));
        row.addView(val,-2,-2);
        row.setOnClickListener(v->{
            String[] menuItems=new String[values.length];
            for(int i=0;i<values.length;i++) menuItems[i]=i==cur[0] ? values[i]+"  ✓" : values[i];
            showDialog(DialogStyle.menu(this,title,menuItems,i->{
                cur[0]=i;
                val.setText(values[i]+"  ▾");
                onPick.accept(i);
            }));
        });
        parent.addView(row,-1,-2);
        return row;
    }

    private void addThemeStrip(LinearLayout appearance, android.content.SharedPreferences p) {
        boolean systemDark=(getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        java.util.List<Appearance.CustomTheme> custom=Appearance.customThemes(p);
        int total=Appearance.THEMES.length+custom.size();
        int[] selected={Appearance.theme(p)};
        TextView system=action("跟随系统",false,v->{});
        View[] cards=new View[total];
        cards[0]=system;
        Runnable refresh=()->{
            for(int i=0;i<cards.length;i++) {
                boolean active=i==selected[0];
                cards[i].setSelected(active);
                cards[i].setBackground(bordered(active?tintColor:fieldColor,15,
                        active?accentColor:lineColor,active?2:1));
            }
            system.setText(selected[0]==0?"跟随系统 ✓":"跟随系统");
        };
        LinearLayout row=null;
        for(int i=1;i<total;i++) {
            final int id=i;
            final boolean isCustom=i>=Appearance.THEMES.length;
            final int customIdx=i-Appearance.THEMES.length;
            if((i-1)%3==0) {
                row=new LinearLayout(this);
                LinearLayout.LayoutParams rlp=new LinearLayout.LayoutParams(-1,-2);
                if(i>1) rlp.topMargin=dp(8);
                appearance.addView(row,rlp);
            }
            Appearance colors=isCustom ? Appearance.previewCustom(custom.get(customIdx),systemDark)
                    : Appearance.preview(i,systemDark);
            String title=isCustom ? custom.get(customIdx).name : Appearance.THEMES[i];
            LinearLayout item=new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setPadding(dp(7),dp(9),dp(7),dp(8));
            LinearLayout swatch=new LinearLayout(this);
            swatch.setOrientation(LinearLayout.VERTICAL);
            swatch.setBackground(bordered(colors.surface,9,colors.neumorphic?colors.rim:colors.divider,1));
            swatch.setPadding(dp(4),dp(5),dp(4),dp(5));
            for(int y=0;y<2;y++) {
                LinearLayout keys=new LinearLayout(this);
                for(int x=0;x<(y==0?4:3);x++) {
                    View key=new View(this);
                    int fill=y==0 || x==1?colors.paper:x==0?colors.control:colors.confirm;
                    key.setBackground(colors.plush
                            ? bordered(fill,6,colors.rim,1)
                            : colors.neumorphic
                            ? bordered(fill,4,colors.rim,1)
                            : colors.matte
                            ? bordered(fill,3,colors.dark ? 0x24ffffff : 0x1e000000,1)
                            : shape(fill,3));
                    LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,y==1 && x==1?2.2f:1);
                    lp.setMargins(dp(1),dp(1),dp(1),dp(1));
                    keys.addView(key,lp);
                }
                swatch.addView(keys,-1,dp(14));
            }
            item.addView(swatch,-1,-2);
            TextView caption=label(title,12,isCustom?accentColor:textColor,true);
            caption.setGravity(Gravity.CENTER);
            caption.setSingleLine(true);
            caption.setEllipsize(android.text.TextUtils.TruncateAt.END);
            caption.setPadding(0,dp(6),0,0);
            item.addView(caption,-1,-2);
            cards[i]=item;
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);
            if((i-1)%3>0) lp.leftMargin=dp(7);
            row.addView(item,lp);
            item.setOnClickListener(v->{
                selected[0]=id;
                if(isCustom) {
                    p.edit().putInt("theme",id).putString("palette",custom.get(customIdx).colors.toString()).apply();
                } else {
                    p.edit().putInt("theme",id).remove("palette").apply();
                }
                refresh.run();
            });
            if(isCustom) {
                item.setOnLongClickListener(v->{
                    showDialog(new AlertDialog.Builder(this).setTitle("删除主题「"+title+"」？")
                        .setNegativeButton("取消",null)
                        .setPositiveButton("删除",(d,w)->{ Appearance.removeCustomTheme(p,customIdx); recreate(); }).create());
                    return true;
                });
            }
        }
        int rem=(total-1)%3;
        if(rem!=0 && row!=null) {
            for(int k=rem;k<3;k++) {
                LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(0,1,1);
                sp.leftMargin=dp(7);
                row.addView(new View(this),sp);
            }
        }
        if(!custom.isEmpty()) note(appearance,"长按自定义主题可删除。");
        system.setOnClickListener(v->{
            selected[0]=0;
            p.edit().putInt("theme",0).remove("palette").apply();
            refresh.run();
        });
        LinearLayout actions=new LinearLayout(this);
        LinearLayout.LayoutParams actLp=new LinearLayout.LayoutParams(-1,dp(44));
        actLp.topMargin=dp(10);
        appearance.addView(actions,actLp);
        actions.addView(system,new LinearLayout.LayoutParams(0,-1,1));
        actions.addView(new View(this),dp(8),1);
        actions.addView(action("AI 生成皮肤",true,v->openAiCustomize()),new LinearLayout.LayoutParams(0,-1,1));
        refresh.run();
    }

    private void addSettings(LinearLayout body) {
        android.content.SharedPreferences p=Cloud.prefs(this);
        if(section==TRANSLATE || section==SPEAK) { saveBar=ServiceSettings.build(this,body,section==SPEAK); return; }
        LinearLayout appearance=card(body,section==LOOK?"键盘主题":"剪贴板");
        if(section==LOOK) {
            addThemeStrip(appearance,p);
            LinearLayout.LayoutParams btnLp=new LinearLayout.LayoutParams(-1,dp(44));
            btnLp.topMargin=dp(8);
            appearance.addView(action("工具栏快捷键",false,v->showDialog(Appearance.customize(this))),btnLp);
            appearance=card(body,"布局与手感");
            boolean isNine=p.contains("nine")?p.getBoolean("nine",false)
                    :getSharedPreferences("layout",MODE_PRIVATE).getBoolean("nine",false);
            pickerRow(appearance,"拼音布局",new String[]{"全拼 · 26 键","九键 · T9"},isNine?1:0,i->{
                boolean want=i==1;
                p.edit().putBoolean("nine",want).apply();
                getSharedPreferences("layout",MODE_PRIVATE).edit().putBoolean("nine",want).apply();
            });
            String[] pulseShort={"关闭","1 档 很轻","2 档 轻柔","3 档 适中","4 档 清脆","5 档 硬件清脆","6 档 原生扎实"};
            pickerRow(appearance,"按键震动",pulseShort,KeyPulse.level(p),
                    i -> p.edit().putInt("pulse",i).putBoolean("pulseV2",true).apply());
            if(android.os.Build.VERSION.SDK_INT>=35)
                note(appearance,"需同时开启系统键盘震动。");
            String[] soundShort={"关闭","茶轴","麻将音","水滴"};
            pickerRow(appearance,"按键音效",soundShort,Math.max(0,Math.min(soundShort.length-1,p.getInt("keySound",0))),
                    i -> p.edit().putInt("keySound",i).apply());
            pickerRow(appearance,"单手模式",new String[]{"关闭","贴左","贴右"},Math.max(0,Math.min(2,p.getInt("oneHand",0))),
                    i -> p.edit().putInt("oneHand",i).apply());
            toggle(appearance,"折叠屏展开自动分体（26 键）","splitFold",true);
            note(appearance,"展开大屏时左右分体便于双手打字，单手模式开启时保持单手。");
            String[] candShort={"偏小","适中（默认）","偏大","特大"};
            pickerRow(appearance,"候选字号",candShort,Keyboard.candidateTier(p),
                    i -> p.edit().putInt("candidateSize",i).apply());
            pickerRow(appearance,"按键字号",candShort,Keyboard.keyFontTier(p),
                    i -> p.edit().putInt("keyFontSize",i).apply());
            toggle(appearance,"按键微弹动画","motion",true);
            toggle(appearance,"按键气泡","bubble",true);
            toggle(appearance,"输入框内预览","inline",false);
            pickerRow(appearance,"上标手势",new String[]{"上滑","下滑","关闭"},p.getInt("symbolSwipe",0),
                    i->p.edit().putInt("symbolSwipe",i).apply());
            TextView size=label("",13,subtleColor,false);
            size.setPadding(0,dp(10),0,0);
            appearance.addView(size);
            android.widget.SeekBar height=new android.widget.SeekBar(this);
            height.setMax(40);
            height.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener(){
                public void onProgressChanged(android.widget.SeekBar b,int value,boolean user) {
                    size.setText("键盘高度 "+(value+85)+"%"+(value==13?" · 默认":""));
                    if(user && !b.isPressed()) p.edit().putInt("height",value+85).apply();
                }
                public void onStartTrackingTouch(android.widget.SeekBar b) {}
                public void onStopTrackingTouch(android.widget.SeekBar b) {
                    p.edit().putInt("height",b.getProgress()+85).apply();
                }
            });
            int percent=p.getInt("height",98);
            height.setProgress(percent-85);
            size.setText("键盘高度 "+percent+"%"+(percent==98?" · 默认":""));
            height.setContentDescription("键盘高度");
            appearance.addView(height,-1,dp(42));
            EditText trial=field("点这里试打",InputType.TYPE_CLASS_TEXT);
            appearance.addView(trial,-1,dp(48));

            LinearLayout voiceCard=card(body,"长按空格听写");
            Switch hold=option(voiceCard,"长按空格听写",p.getBoolean("spaceSpeech",true));
            LinearLayout speedWrap=pickerRow(voiceCard,"长按触发",new String[]{"快速 · 120ms","标准 · 220ms","稳妥 · 400ms"},
                    p.getInt("holdMode",1),i->p.edit().putInt("holdMode",i).apply());
            LinearLayout warm=new LinearLayout(this);
            warm.setOrientation(LinearLayout.VERTICAL);
            voiceCard.addView(warm,-1,-2);
            toggle(warm,"按下即预录","spacePreRoll",true);
            note(warm,"提前缓冲减少开头漏字，短按或横滑自动丢弃不上传。");
            warm.setVisibility(hold.isChecked()?View.VISIBLE:View.GONE);
            speedWrap.setVisibility(hold.isChecked()?View.VISIBLE:View.GONE);
            hold.setOnCheckedChangeListener((v,on)->{
                p.edit().putBoolean("spaceSpeech",on).apply();
                warm.setVisibility(on?View.VISIBLE:View.GONE);
                speedWrap.setVisibility(on?View.VISIBLE:View.GONE);
            });

            LinearLayout profiles=card(body,"配置与分享");
            note(profiles,"导入或导出 JSON 配置，自动排除密钥、学习与剪贴板。");
            LinearLayout pair=new LinearLayout(this);
            LinearLayout.LayoutParams pairLp=new LinearLayout.LayoutParams(-1,dp(46));
            pairLp.topMargin=dp(10);
            profiles.addView(pair,pairLp);
            pair.addView(action("导入配置",false,v->profileFile(IMPORT_PROFILE)),new LinearLayout.LayoutParams(0,-1,1));
            pair.addView(new View(this),dp(10),1);
            pair.addView(action("导出配置",false,v->showDialog(DialogStyle.menu(this,"导出配置",
                    new String[]{"仅导出外观与预设（推荐分享）","包含自定义短语与提示词"},
                    idx->profileFile(idx==0 ? EXPORT_PROFILE : EXPORT_PROFILE_TEXT)))),new LinearLayout.LayoutParams(0,-1,1));
            return;
        }
        toggle(appearance,"验证码提示","codes",true);
        toggle(appearance,"识别链接 / 手机号 / 单号","smartClip",false);
        toggle(appearance,"剪贴板历史（最近 12 条）","clips",false);
        note(appearance,"仅在本机内存处理，退出清空；AI 怎么回已移至「AI 与翻译」。");
        appearance=card(body,"拼音与联想");
        toggle(appearance,"输出繁体中文","traditional",false);
        toggle(appearance,"中英/数字自动空格（盘古之白）","panguSpace",true);
        toggle(appearance,"成对符号自动补全与双删","autoPair",true);
        toggle(appearance,"动态热区纠偏","dynamicHitbox",true);
        toggle(appearance,"算式与日期候选","smartCalc",true);
        note(appearance,"输入 rq / sj / xq 或 12*3= 即出结果。");
        toggle(appearance,"词语联想","wordAssoc",true);
        toggle(appearance,"Emoji 联想","emojiSuggest",true);
        toggle(appearance,"颜文字联想","emoticonSuggest",true);
        toggle(appearance,"英文选词补空格","englishSpace",true);
        toggle(appearance,"全拼模糊音","fuzzy",false);
        toggle(appearance,"本机学习与联想","learn",true);
        toggle(appearance,"光标前四字上下文","cursorContext",true);
        appearance.addView(new View(this),1,dp(14));
        appearance.addView(action("管理快捷短语（文本替换）",false,v->openPhrasesManager()),-1,dp(46));
        note(appearance,"输入自定义缩写（如 yx / dz）直接出预设文本，随时增删。");
        appearance.addView(new View(this),1,dp(8));
        appearance.addView(action("管理已学词",false,v->manageLearnedWords()),-1,dp(46));
        note(appearance,"长按候选也可删除学习记录。词典原有的词仍可正常出现。");
        TextView wipe=action("清空学习与热区记录",false,v->{
            showDialog(new AlertDialog.Builder(this).setTitle("清空记录？").setMessage("将删除已学词、热区偏移、最近使用的表情和符号，无法恢复。")
                .setNegativeButton("取消",null).setPositiveButton("清空",(dialog,n)->{
                    LearningStore.get(p);
                    LearningStore.deleted(true);
                }).create());
        });
        wipe.setTextColor((night?0xffffa69d:0xffaa5049));
        wipe.setBackground(shape((night?0xff422e2c:0xfffcf1ef),14));
        appearance.addView(wipe,-1,dp(46));
    }

    private void manageLearnedWords() {
        Personal personal=LearningStore.get(Cloud.prefs(this));
        String[] words=personal.words();
        if(words.length==0) {
            Toast.makeText(this,"还没有已学词",Toast.LENGTH_SHORT).show();
            return;
        }
        boolean[] checked=new boolean[words.length];
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("选择要忘记的词")
                .setMultiChoiceItems(words,checked,null)
                .setNegativeButton("取消",null)
                .setPositiveButton("忘记",(d,which)->{
                    java.util.HashSet<String> removed=new java.util.HashSet<>();
                    for(int i=0;i<words.length;i++) if(checked[i]) removed.add(words[i]);
                    if(personal.forgetWords(removed)) LearningStore.deleted(false);
                }).create();
        showDialog(dialog);
        Button remove=dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        remove.setEnabled(false);
        dialog.getListView().setOnItemClickListener((parent,view,index,id)->{
            ListView list=dialog.getListView();
            checked[index]=list.isItemChecked(index);
            int count=list.getCheckedItemCount();
            remove.setEnabled(count>0);
            remove.setText(count==0?"忘记":"忘记 "+count+" 个词");
        });
    }

    void note(LinearLayout panel,String text) {
        TextView v=label(text,13,subtleColor,false);
        v.setLineSpacing(dp(3),1);
        v.setPadding(0,dp(5),0,dp(2));
        panel.addView(v);
    }
    Switch option(LinearLayout panel,String text,boolean checked) {
        Switch v=new Switch(this);
        v.setText(text);
        v.setTextSize(15);
        v.setTextColor(textColor);
        v.setMinHeight(dp(50));
        v.setChecked(checked);
        panel.addView(v,-1,-2);
        return v;
    }
    void toggle(LinearLayout panel,String text,String key,boolean initial) {
        android.content.SharedPreferences p=Cloud.prefs(this);
        option(panel,text,p.getBoolean(key,initial)).setOnCheckedChangeListener(
                (v,on)->p.edit().putBoolean(key,on).apply());
    }

    int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(radius));
        return bg;
    }

    private GradientDrawable bordered(int color, int radius, int strokeColor, int strokeDp) {
        GradientDrawable bg = shape(color, radius);
        bg.setStroke(Math.max(1, dp(strokeDp)), strokeColor);
        return bg;
    }

    TextView label(String text, int size, int color, boolean bold) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextSize(size);
        v.setTextColor(color);
        if (bold) v.setTypeface(Typeface.DEFAULT_BOLD);
        return v;
    }

    TextView action(String text, boolean solid, View.OnClickListener onClick) {
        TextView v = label(text, 15, solid ? 0xffffffff : accentColor, true);
        v.setGravity(Gravity.CENTER);
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_pressed}, shape(solid ? 0xff0b5344 : lineColor, 14));
        bg.addState(new int[]{}, solid ? shape(0xff0f735d, 14) : shape(tintColor, 14));
        v.setBackground(bg);
        v.setOnClickListener(onClick);
        return v;
    }

    private final KeyArt art=new KeyArt();
    private View icon(int kind) { return icon(kind,accentColor); }
    private View icon(int kind,int tint) {
        return new View(this) {
            @Override protected void onDraw(android.graphics.Canvas c) {
                art.icon(c,kind,getWidth()*.5f,getHeight()*.5f,dp(22),tint);
            }
        };
    }
    private void entry(LinearLayout list,int index,int glyph,int tint) {
        if(list.getChildCount()>0) {
            View rule=new View(this);
            rule.setBackgroundColor(lineColor);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,1);
            lp.leftMargin=dp(62);
            list.addView(rule,lp);
        }
        LinearLayout row=new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(15),0,dp(15),0);
        row.setMinimumHeight(dp(62));
        View symbol=icon(glyph,tint);
        symbol.setBackground(shape((tint & 0xffffff)|0x16000000,11));
        row.addView(symbol,dp(35),dp(35));
        TextView text=label(TITLES[index],16,textColor,true);
        text.setPadding(dp(12),dp(10),0,dp(10));
        row.addView(text,new LinearLayout.LayoutParams(0,-2,1));
        TextView value=label("",13,subtleColor,false);
        value.setMaxWidth(dp(150));
        value.setSingleLine(true);
        value.setEllipsize(android.text.TextUtils.TruncateAt.END);
        summaries[index]=value;
        row.addView(value);
        TextView arrow=label("›",23,0xff90a59d,false);
        arrow.setPadding(dp(9),0,0,dp(3));
        row.addView(arrow);
        row.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x22137962),null,shape(cardColor,18)));
        row.setOnClickListener(v->open(index));
        list.addView(row);
    }
    private LinearLayout group(LinearLayout body) {
        LinearLayout list=new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setBackground(shape(cardColor,22));

        body.addView(list,-1,-2);
        return list;
    }
    private LinearLayout category(LinearLayout body,String title) {
        TextView caption=label(title,13,subtleColor,true);
        caption.setPadding(dp(6),dp(21),0,dp(8));
        body.addView(caption);
        return group(body);
    }
    private void home(LinearLayout body) {
        LinearLayout header=new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo=new ImageView(this);
        logo.setImageResource(R.drawable.mark);
        header.addView(logo,dp(49),dp(49));
        LinearLayout brand=new LinearLayout(this);
        brand.setPadding(dp(12),0,0,0);
        brand.setOrientation(LinearLayout.VERTICAL);
        brand.addView(label("轻言",25,textColor,true));
        TextView caption=label("QINGYAN",10,subtleColor,true);
        caption.setLetterSpacing(.18f);
        brand.addView(caption);
        header.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        activation=action("启用键盘",true,v->activate());
        activation.setTextSize(13);
        header.addView(activation,dp(98),dp(44));
        body.addView(header);
        body.addView(new View(this),1,dp(20));
        LinearLayout panel=new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18),dp(6),dp(18),dp(12));
        panel.setBackground(night ? shape(0xff1b3932,22) : new Landscape(dp(22)));
        LinearLayout top=new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(icon(KeyArt.KEYS),dp(21),dp(21));
        TextView trial=label("试打",14,accentColor,true);
        trial.setPadding(dp(7),0,0,0);
        top.addView(trial,new LinearLayout.LayoutParams(0,-2,1));
        EditText edit=new EditText(this);
        TextView clear=label("清空",14,accentColor,true);
        clear.setGravity(Gravity.CENTER_VERTICAL|Gravity.END);
        clear.setOnClickListener(v->edit.getText().clear());
        clear.setVisibility(View.INVISIBLE);
        edit.setOnFocusChangeListener((v,focused)->{
            clear.setVisibility(focused || edit.length()>0?View.VISIBLE:View.INVISIBLE);
            clear.setEnabled(edit.length()>0);
            clear.setAlpha(edit.length()>0?1f:.55f);
        });
        edit.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence t,int a,int b,int c) {}
            public void onTextChanged(CharSequence t,int a,int b,int c) {
                clear.setVisibility(edit.hasFocus() || t.length()>0?View.VISIBLE:View.INVISIBLE);
                clear.setEnabled(t.length()>0);
                clear.setAlpha(t.length()>0?1f:.55f);
            }
            public void afterTextChanged(android.text.Editable t) {}
        });
        top.addView(clear,dp(60),dp(46));
        panel.addView(top);
        edit.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        edit.setHint("点这里，试试轻言");
        edit.setHintTextColor(subtleColor);
        edit.setTextColor(textColor);
        edit.setTextSize(20);
        edit.setBackground(null);
        edit.setPadding(0,dp(4),0,0);
        edit.setGravity(Gravity.TOP|Gravity.START);
        edit.setSaveEnabled(false);
        edit.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        panel.addView(edit,-1,dp(68));
        panel.setOnClickListener(v->{
            edit.requestFocus();
            getSystemService(InputMethodManager.class).showSoftInput(edit,0);
        });
        body.addView(panel);
        LinearLayout daily=category(body,"常用设置");
        entry(daily,LOOK,KeyArt.PALETTE,accentColor);
        entry(daily,TRANSLATE,KeyArt.TRANSLATE,(night?0xff88bcfc:0xff3875b6));
        entry(daily,SPEAK,KeyArt.MIC,(night?0xffc5a2ff:0xff8664b2));
        LinearLayout local=category(body,"本机管理");
        entry(local,PACKS,KeyArt.BOOK,(night?0xffffc588:0xffa46a30));
        entry(local,PRIVACY,KeyArt.PRIVACY,accentColor);
    }
    private void openPhrasesManager() {
        android.content.SharedPreferences p=Cloud.prefs(this);
        org.json.JSONObject obj;
        try { obj=new org.json.JSONObject(p.getString("phrases","{}")); }
        catch(Exception e) { obj=new org.json.JSONObject(); }
        java.util.ArrayList<String> keys=new java.util.ArrayList<>();
        java.util.Iterator<String> it=obj.keys();
        while(it.hasNext()) keys.add(it.next());
        java.util.Collections.sort(keys);
        String[] labels=new String[keys.size()+1];
        labels[0]="＋ 新增快捷短语";
        for(int i=0;i<keys.size();i++) {
            String k=keys.get(i);
            String val=obj.optString(k,"");
            String preview=val.length()>18 ? val.substring(0,18)+"…" : val;
            labels[i+1]=k+"  →  "+preview;
        }
        final org.json.JSONObject store=obj;
        showDialog(DialogStyle.menu(this,"快捷短语（"+keys.size()+" 条）",labels,idx->{
            if(idx==0) openAddPhraseDialog(store);
            else {
                String key=keys.get(idx-1);
                String val=store.optString(key,"");
                showDialog(new AlertDialog.Builder(this)
                        .setTitle("删除快捷短语「"+key+"」？")
                        .setMessage(val)
                        .setNegativeButton("取消",null)
                        .setPositiveButton("删除",(d,w)->{
                            store.remove(key);
                            p.edit().putString("phrases",store.toString()).apply();
                            Toast.makeText(this,"已删除 "+key,Toast.LENGTH_SHORT).show();
                            openPhrasesManager();
                        }).create());
            }
        }));
    }
    private void openAddPhraseDialog(org.json.JSONObject store) {
        android.content.SharedPreferences p=Cloud.prefs(this);
        LinearLayout box=new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20),dp(12),dp(20),dp(4));
        EditText abbr=field("缩写（2–12 位小写字母，如 yx / dz）",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        EditText text=field("展开文本（如邮箱、地址、常用语）",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        text.setMinLines(2);
        box.addView(abbr,-1,dp(48));
        box.addView(new View(this),1,dp(10));
        box.addView(text,-1,-2);
        showDialog(new AlertDialog.Builder(this)
                .setTitle("新增快捷短语")
                .setView(box)
                .setNegativeButton("取消",null)
                .setPositiveButton("保存",(d,w)->{
                    String k=abbr.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
                    String v=text.getText().toString().trim();
                    if(!k.matches("[a-z]{2,12}")) { Toast.makeText(this,"缩写需为 2–12 位小写字母",Toast.LENGTH_SHORT).show(); return; }
                    if(!v.matches("[^\\p{Cc}\\p{Cf}]{1,64}")) {
                        Toast.makeText(this,"请输入 1～64 字的单行短语",Toast.LENGTH_SHORT).show(); return;
                    }
                    if(!store.has(k) && store.length()>=128) {
                        Toast.makeText(this,"最多保存 128 条短语",Toast.LENGTH_SHORT).show(); return;
                    }
                    try {
                        store.put(k,v);
                        p.edit().putString("phrases",store.toString()).apply();
                        Toast.makeText(this,"已保存快捷短语："+k,Toast.LENGTH_SHORT).show();
                        openPhrasesManager();
                    } catch(Exception ignored) {}
                }).create());
    }
    int canvasColor, cardColor, fieldColor, textColor, subtleColor, accentColor, lineColor, tintColor;
    private boolean night;
    @Override public void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        night=(getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                ==android.content.res.Configuration.UI_MODE_NIGHT_YES;
        canvasColor=night?0xff101716:0xfff3f7f6;
        cardColor=night?0xff1c2624:0xffffffff;
        fieldColor=night?0xff25312f:0xfff4f7f7;
        textColor=night?0xffe6f3ef:0xff172b26;
        subtleColor=night?0xffabc2ba:0xff52635e;
        accentColor=night?0xff77dbbd:0xff107258;
        lineColor=night?0xff354540:0xffe6eeeb;
        tintColor=night?0xff20473d:0xffeaf5f1;
        if(Intent.ACTION_VIEW.equals(getIntent().getAction())) {
            section=PACKS;
            getIntent().putExtra("section",PACKS);
        } else section=getIntent().getIntExtra("section",HOME);
        if(section<0 || section>=TITLES.length) section=HOME;
        ScrollView scroll=new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        getWindow().setStatusBarColor(canvasColor);
        getWindow().getDecorView().setSystemUiVisibility(night ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR |
                View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        scroll.setBackgroundColor(canvasColor);
        LinearLayout page=new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(canvasColor);
        page.setOnApplyWindowInsetsListener((v,insets)->{
            v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });
        LinearLayout body=new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int edge=Math.max(dp(18),(getResources().getDisplayMetrics().widthPixels-dp(556))/2);
        body.setPadding(edge,dp(16),edge,dp(22));
        body.setFocusableInTouchMode(true);
        if(section==HOME) home(body);
        else {
            LinearLayout header=new LinearLayout(this);
            header.setGravity(Gravity.CENTER_VERTICAL);
            View back=icon(KeyArt.BACK);
            back.setContentDescription("返回");
            back.setBackground(shape(cardColor,22));
            back.setOnClickListener(v->finish());
            header.addView(back,dp(46),dp(46));
            TextView title=label(TITLES[section],22,textColor,true);
            title.setPadding(dp(14),0,0,0);
            header.addView(title);
            body.addView(header);
            if(section==PACKS) packUi.build(body);
            else addSettings(body);
        }
        scroll.addView(body);
        page.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        if(saveBar!=null) page.addView(saveBar,-1,-2);
        setContentView(page);
        body.requestFocus();
        confirmFile();
    }
}
