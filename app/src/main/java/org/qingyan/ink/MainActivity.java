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
import static org.qingyan.ink.SettingsCatalog.TITLES;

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
        if("nine".equals(k) && !isDestroyed() && !isFinishing()){
            if(home!=null)home.refresh();else syncLayout();
        }
        if("neural".equals(k) && !isDestroyed() && !isFinishing()) {
            if(home!=null) home.models();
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
                Toast.makeText(this,"请先在「连接翻译服务」中填写并保存 API Key",Toast.LENGTH_SHORT).show();
                return;
            }
            showDialog(new AlertDialog.Builder(this).setTitle("请先配置大模型")
                .setMessage("AI 定制使用「文A 翻译」里的服务密钥。请先连接翻译服务。")
                .setNegativeButton("取消",null)
                .setPositiveButton("去配置",(d,w)->open(TRANSLATE)).create());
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
        if(controls!=null)controls.release();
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
    static final int PICK_PACK = 4, PICK_NEURAL=15, PICK_QWEN=19;
    private VoiceSettings voiceSettings;
    private LinearLayout saveBar;
    Runnable refreshOffline;
    private boolean voiceDownloading;
    // The IME still opens these section IDs directly.
    static final int HOME=SettingsCatalog.HOME, LOOK=SettingsCatalog.LOOK, TRANSLATE=SettingsCatalog.TRANSLATE,
            SPEAK=SettingsCatalog.SPEAK, PACKS=SettingsCatalog.PACKS, PRIVACY=SettingsCatalog.PRIVACY,
            TOUCH=SettingsCatalog.TOUCH, TYPING=SettingsCatalog.TYPING, MORE=SettingsCatalog.MORE, FIND=SettingsCatalog.FIND;
    private TextView trialButton;
    private SettingsHome home;
    private KeyboardSettings controls;
    private int section;
    void open(int index) { open(index,""); }
    void open(int index,String anchor) {
        startActivity(new Intent(this,MainActivity.class).putExtra("section",index).putExtra("anchor",anchor));
    }
    boolean selected() {
        String name=Settings.Secure.getString(getContentResolver(),Settings.Secure.DEFAULT_INPUT_METHOD);
        return name!=null && name.startsWith(getPackageName()+"/");
    }
    private void refreshHome() {
        if(trialButton!=null) trialButton.setText(selected()?"试打":enabled()?"选轻言":"去开启");
        if(home!=null)home.refresh();
        else syncLayout();
    }
    // The system picker can change the active IME without pausing this page.
    private final android.database.ContentObserver imeChange=new android.database.ContentObserver(
            new android.os.Handler(android.os.Looper.getMainLooper())) {
        @Override public void onChange(boolean selfChange) {
            if(!isDestroyed() && !isFinishing()) refreshHome();
        }
    };
    boolean enabled() {
        InputMethodManager manager=getSystemService(InputMethodManager.class);
        for(android.view.inputmethod.InputMethodInfo info:manager.getEnabledInputMethodList()) {
            if(getPackageName().equals(info.getPackageName())) return true;
        }
        return false;
    }
    void activate() {
        try {
            if(enabled()) getSystemService(InputMethodManager.class).showInputMethodPicker();
            else startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS));
        } catch(android.content.ActivityNotFoundException | SecurityException unavailable) {
            Toast.makeText(this,"请在系统设置中搜索「输入法」，开启并选择轻言",Toast.LENGTH_LONG).show();
        }
    }
    private final DictionaryStore.Status onStatus = (text,busy,external,grammar) -> {
        if(home!=null) { home.models(); return; }
        if(section==SPEAK && refreshOffline!=null) {
            refreshOffline.run();
            if(!busy && voiceDownloading) Toast.makeText(this,text,Toast.LENGTH_SHORT).show();
            voiceDownloading=DictionaryStore.downloading();
        }
        if(section==PACKS) packUi.onStatus(text,busy,external,grammar);
    };

    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if(focus && !isFinishing() && (home!=null || trialButton!=null))refreshHome();
    }

    @Override protected void onResume() {
        super.onResume();
        if(refreshOffline!=null) refreshOffline.run();
        if(section==HOME) {
            getContentResolver().registerContentObserver(Settings.Secure.getUriFor(Settings.Secure.DEFAULT_INPUT_METHOD),false,imeChange);
            getContentResolver().registerContentObserver(Settings.Secure.getUriFor(Settings.Secure.ENABLED_INPUT_METHODS),false,imeChange);
        }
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
        if(request==PICK_QWEN && voiceSettings!=null && result==RESULT_OK && data!=null){
            voiceSettings.importQwen(data.getData());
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
        ArrayAdapter<String> a=new ArrayAdapter<String>(this,android.R.layout.simple_spinner_item,values){
            private View item(int i,View reuse,boolean popup){
                TextView t=reuse instanceof TextView?(TextView)reuse:label("",15,textColor,false);
                t.setText(getItem(i));
                t.setTextColor(textColor);
                t.setGravity(Gravity.CENTER_VERTICAL);
                t.setPadding(dp(popup?16:6),dp(9),dp(6),dp(9));
                t.setMinHeight(dp(48));
                return t;
            }
            @Override public View getView(int i,View v,android.view.ViewGroup p){return item(i,v,false);}
            @Override public View getDropDownView(int i,View v,android.view.ViewGroup p){return item(i,v,true);}
        };
        pick.setPopupBackgroundDrawable(shape(cardColor,12));
        pick.setAdapter(a);
        pick.setSelection(Math.min(values.length-1,Math.max(0,selected)));
        LinearLayout wrap=new LinearLayout(this);
        wrap.setBackground(bordered(fieldColor,12,lineColor,1));
        wrap.setPadding(dp(8),0,dp(4),0);
        wrap.addView(pick,-1,-2);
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
        if(compact()){
            row.setOrientation(LinearLayout.VERTICAL);
            row.addView(box,-1,-2);
        }else row.addView(box,new LinearLayout.LayoutParams(0,-2,1));
        Spinner select=options(box,values,current);
        select.setPrompt(name);
        parent.addView(row);
        return select;
    }
    LinearLayout cardBox(){
        LinearLayout box=new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(bordered(cardColor,20,lineColor,1));
        box.setPadding(dp(16),dp(16),dp(16),dp(16));
        return box;
    }
    LinearLayout card(LinearLayout body,String title) {
        LinearLayout box=cardBox();
        TextView head=label(title,17,textColor,true);
        head.setPadding(0,0,0,dp(6));
        if(android.os.Build.VERSION.SDK_INT>=28)head.setAccessibilityHeading(true);
        box.addView(head);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin=dp(12);
        body.addView(box,lp);
        return box;
    }
    void select(Spinner picker,java.util.function.IntConsumer apply) {
        picker.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onNothingSelected(AdapterView<?> p) {}
            public void onItemSelected(AdapterView<?> p,View v,int i,long id) { apply.accept(i); }
        });
    }
    LinearLayout pickerRow(LinearLayout parent,String title,String[] values,int initial,java.util.function.IntConsumer onPick) {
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
        val.setMaxWidth(Math.max(dp(116),Math.min(dp(200),getResources().getDisplayMetrics().widthPixels/2-dp(30))));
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

    void addThemeStrip(LinearLayout appearance, android.content.SharedPreferences p) {
        boolean systemDark=(getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        java.util.List<Appearance.CustomTheme> custom=Appearance.customThemes(p);
        int total=Appearance.THEMES.length+custom.size();
        int[] selected={Appearance.theme(p)};
        int columns=compact() || getResources().getConfiguration().screenWidthDp<380?2:4;
        View[] cards=new View[total];
        Runnable refresh=()->{
            for(int i=0;i<cards.length;i++) {
                boolean active=i==selected[0];
                cards[i].setSelected(active);
                cards[i].setBackground(bordered(active?tintColor:fieldColor,15,
                        active?accentColor:lineColor,active?2:1));
            }
        };
        LinearLayout row=null;
        for(int i=0;i<total;i++) {
            final int id=i;
            final boolean isCustom=i>=Appearance.THEMES.length;
            final int customIdx=i-Appearance.THEMES.length;
            if(i%columns==0) {
                row=new LinearLayout(this);
                LinearLayout.LayoutParams rlp=new LinearLayout.LayoutParams(-1,-2);
                if(i>0) rlp.topMargin=dp(8);
                appearance.addView(row,rlp);
            }
            Appearance colors=isCustom ? Appearance.previewCustom(custom.get(customIdx),systemDark)
                    : Appearance.preview(i,systemDark);
            String title=isCustom ? custom.get(customIdx).name : Appearance.THEMES[i];
            LinearLayout item=new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setPadding(dp(4),dp(9),dp(4),dp(8));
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
            if(i%columns>0) lp.leftMargin=dp(7);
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
        int rem=total%columns;
        if(rem!=0 && row!=null) {
            for(int k=rem;k<columns;k++) {
                LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(0,1,1);
                sp.leftMargin=dp(7);
                row.addView(new View(this),sp);
            }
        }
        if(!custom.isEmpty()) note(appearance,"长按自定义主题可删除。");
        LinearLayout.LayoutParams actLp=new LinearLayout.LayoutParams(-1,-2);
        actLp.topMargin=dp(10);
        appearance.addView(action("用 AI 设计皮肤",false,v->openAiCustomize()),actLp);
        refresh.run();
    }

    private void addSettings(LinearLayout body) {
        if(section==SPEAK) {
            voiceSettings=new VoiceSettings(this,body);
            saveBar=voiceSettings.build();
            return;
        }
        if(section==TRANSLATE) { saveBar=ServiceSettings.build(this,body,false); return; }
        controls=new KeyboardSettings(this,body);
        controls.build(section);
    }

    void importProfile(){profileFile(IMPORT_PROFILE);}
    void exportProfile(){
        showDialog(DialogStyle.menu(this,"导出设置",
                new String[]{"只分享外观与预设","也包含我的短语和提示词"},
                idx->profileFile(idx==0 ? EXPORT_PROFILE : EXPORT_PROFILE_TEXT)));
    }

    void manageLearnedWords() {
        Personal personal=LearningStore.get(Cloud.prefs(this));
        String[] words=personal.words();
        if(words.length==0) {
            Toast.makeText(this,"还没有已学词。多次点选同一个词后，会在这里看到它。",Toast.LENGTH_LONG).show();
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
        v.setSwitchPadding(dp(10));
        v.setPadding(0,dp(6),0,dp(6));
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

    GradientDrawable shape(int color, int radius) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(radius));
        return bg;
    }

    GradientDrawable bordered(int color, int radius, int strokeColor, int strokeDp) {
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
        v.setMinHeight(dp(48));
        v.setPadding(dp(6),dp(6),dp(6),dp(6));
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_pressed}, shape(solid ? 0xff0b5344 : lineColor, 14));
        bg.addState(new int[]{}, solid ? shape(0xff0f735d, 14) : shape(tintColor, 14));
        v.setBackground(bg);
        v.setOnClickListener(onClick);
        return v;
    }

    private final KeyArt art=new KeyArt();
    private View icon(int kind) { return icon(kind,accentColor); }
    View icon(int kind,int tint) {
        return new View(this) {
            @Override protected void onDraw(android.graphics.Canvas c) {
                art.icon(c,kind,getWidth()*.5f,getHeight()*.5f,dp(22),tint);
            }
        };
    }
    boolean compact(){
        android.content.res.Configuration c=getResources().getConfiguration();
        return c.screenWidthDp<360 || c.fontScale>1.15f;
    }

    private TextView[] layoutOptions;
    boolean nine(){
        return Cloud.prefs(this).getBoolean("nine",getSharedPreferences("layout",MODE_PRIVATE).getBoolean("nine",false));
    }
    LinearLayout layoutChoice(){
        LinearLayout group=new LinearLayout(this);
        group.setPadding(dp(4),dp(4),dp(4),dp(4));
        group.setBackground(shape(night?0xff22372f:0xffe3efea,17));
        layoutOptions=new TextView[2];
        for(int i=0;i<2;i++){
            boolean want=i==1;
            TextView button=label(want?"九键拼音":"全拼 26 键",15,textColor,true);
            button.setGravity(Gravity.CENTER);
            button.setMinHeight(dp(48));
            button.setOnClickListener(v->{
                if(nine()==want)return;
                Cloud.prefs(this).edit().putBoolean("nine",want).apply();
                getSharedPreferences("layout",MODE_PRIVATE).edit().putBoolean("nine",want).apply();
                syncLayout();
            });
            group.addView(button,new LinearLayout.LayoutParams(0,-2,1));
            layoutOptions[i]=button;
        }
        syncLayout();
        return group;
    }
    void syncLayout(){
        if(layoutOptions==null)return;
        boolean nine=nine();
        for(int i=0;i<2;i++){
            boolean selected=(i==1)==nine;
            TextView v=layoutOptions[i];
            if(v.getBackground()!=null && v.isSelected()==selected)continue;
            v.setSelected(selected);
            v.setTextColor(selected?accentColor:subtleColor);
            v.setBackground(DialogStyle.pill(selected?cardColor:0,tintColor,dp(14),0,0));
            v.setElevation(selected?dp(1):0);
        }
    }

    void openPhrasesManager() {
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
    boolean night;
    private void testKeyboard(){
        if(!selected()){activate();return;}
        EditText trial=field("试试刚改好的键盘",0);
        LinearLayout panel=new LinearLayout(this);
        panel.setPadding(dp(20),dp(8),dp(20),0);
        panel.addView(trial,-1,-2);
        AlertDialog d=new AlertDialog.Builder(this).setTitle("试打").setView(panel)
                .setPositiveButton("完成",null).create();
        d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        showDialog(d);
        trial.requestFocus();
    }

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
        scroll.setId(0x514901); // Save the scroll position when Android recreates a settings page.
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
        body.setPadding(edge,section==HOME?dp(16):0,edge,dp(24));
        body.setFocusableInTouchMode(true);
        // In landscape the IME leaves very little height. Keep the focused field scrollable.
        boolean shortPage=getResources().getConfiguration().screenHeightDp<480;
        if(section==HOME){
            home=new SettingsHome(this);
            home.build(body);
        }else{
            LinearLayout header=new LinearLayout(this);
            int inset=shortPage?0:edge;
            header.setPadding(inset,dp(8),inset,dp(4));
            header.setGravity(Gravity.CENTER_VERTICAL);
            View back=icon(KeyArt.BACK);
            back.setContentDescription("返回");
            back.setBackground(DialogStyle.pill(cardColor,tintColor,dp(24),0,0));
            back.setOnClickListener(v->finish());
            header.addView(back,dp(48),dp(48));
            TextView title=label(section==SPEAK?VoiceSettings.title(this):TITLES[section],21,textColor,true);
            title.setPadding(dp(12),0,0,0);
            if(!shortPage || section!=FIND)header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
            if(section==LOOK || section==TOUCH || section==TYPING){
                trialButton=action("试打",false,v->testKeyboard());
                trialButton.setMinWidth(dp(64));
                header.addView(trialButton,-2,-2);
            }
            (shortPage?body:page).addView(header,-1,-2);
            if(section==FIND)new SettingsFinder(this).build(body,shortPage?header:null);
            else if(section==PACKS) packUi.build(body);
            else addSettings(body);
        }
        scroll.addView(body);
        page.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        if(saveBar!=null){
            if(shortPage)saveBar.setPadding(dp(8),dp(10),dp(8),dp(12));
            (shortPage?body:page).addView(saveBar,-1,-2);
        }
        setContentView(page);
        body.requestFocus();
        String anchor=getIntent().getStringExtra("anchor");
        if(bundle==null && anchor!=null && !anchor.isEmpty()){
            View target=body.findViewWithTag(anchor);
            if(target!=null)scroll.post(()->{
                if(target.getTop()>scroll.getHeight()/3)scroll.scrollTo(0,Math.max(0,target.getTop()-dp(10)));
            });
        }
        confirmFile();
    }
}
