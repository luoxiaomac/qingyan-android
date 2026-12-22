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
    }
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener neuralWatch=this::onNeuralPrefChanged;
    private void onNeuralPrefChanged(android.content.SharedPreferences p,String k) {
        if("neural".equals(k) && !isDestroyed() && !isFinishing()) {
            if(section==HOME) refreshPackSummary();
            else if(section==PACKS) packUi.refreshNeuralState();
        }
    }
    private Cloud.Job aiJob;
    private void openAiCustomize() {
        android.content.SharedPreferences p=Cloud.prefs(this);
        if(!p.contains("secret") || p.getString("base","").isEmpty()) {
            showDialog(new AlertDialog.Builder(this).setTitle("请先配置大模型")
                .setMessage("AI 一句话定制复用「文A 翻译」的大模型接口与密钥，配置一次即可使用。")
                .setNegativeButton("取消",null)
                .setPositiveButton("去配置",(d,w)->startActivity(new Intent(this,getClass()).putExtra("section",TRANSLATE))).create());
            return;
        }
        LinearLayout box=new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20),dp(12),dp(20),dp(4));
        EditText input=field("例如：黑金赛博朋克配色 / 发 X 吐槽人设",InputType.TYPE_CLASS_TEXT);
        input.setSingleLine(false);
        input.setMaxLines(3);
        box.addView(input,-1,-2);
        String[] presets={"黑金赛博朋克配色","护眼暖羊皮纸浅色皮肤","发 X 吐槽专用英文人设"};
        LinearLayout chips=new LinearLayout(this);
        chips.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp=new LinearLayout.LayoutParams(-1,-2);
        clp.topMargin=dp(8);
        box.addView(chips,clp);
        for(String ex:presets) {
            TextView tip=label("试试："+ex,13,accentColor,false);
            tip.setPadding(0,dp(5),0,dp(5));
            tip.setOnClickListener(v->input.setText(ex));
            chips.addView(tip);
        }
        showDialog(new AlertDialog.Builder(this).setTitle("AI 一句话定制")
            .setMessage("描述想要的键盘皮肤配色、翻译人设或快捷短语，生成后会先预览再由你确认应用。")
            .setView(box)
            .setNegativeButton("取消",null)
            .setPositiveButton("生成",(d,w)->{
                String req=input.getText().toString().trim();
                if(req.isEmpty()) return;
                runAiCustomize(p,req);
            }).create());
    }
    private void runAiCustomize(android.content.SharedPreferences p,String request) {
        if(aiJob!=null) aiJob.cancel();
        Cloud.Job job=new Cloud.Job();
        aiJob=job;
        AlertDialog loading=new AlertDialog.Builder(this).setTitle("正在生成配置…")
            .setMessage("请求大模型生成皮肤或人设，请稍候。")
            .setNegativeButton("取消",(d,w)->job.cancel())
            .setOnCancelListener(d->job.cancel()).create();
        showDialog(loading);
        new Thread(()->{
            try {
                String json=job.generateProfile(p,request);
                Profile profile=Profile.read(new java.io.ByteArrayInputStream(json.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
                String preview=profile.preview();
                runOnUiThread(()->{
                    if(isFinishing() || isDestroyed()) return;
                    showDialog(new AlertDialog.Builder(this).setTitle("应用 AI 生成的配置？")
                        .setMessage("已通过安全校验，确认后立即生效：\n\n"+preview)
                        .setNegativeButton("取消",null)
                        .setPositiveButton("应用",(d,w)->{
                            try { profile.apply(p); recreate(); }
                            catch(Exception ignored) { Toast.makeText(this,"配置未应用",Toast.LENGTH_SHORT).show(); }
                        }).create());
                });
            } catch(Exception e) {
                runOnUiThread(()->{
                    if(isFinishing() || isDestroyed()) return;
                    if(confirmDialog==loading) { loading.dismiss(); confirmDialog=null; }
                    Toast.makeText(this,e instanceof Cloud.Status ? e.getMessage() : "生成失败，请重试或换一种描述",Toast.LENGTH_SHORT).show();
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
    static final int HOME=0, LOOK=1, TRANSLATE=2, SPEAK=3, PACKS=4, PRIVACY=5;
    private static final String[] TITLES={"轻言","键盘与手感","文A 翻译","语音输入","词典与模型","输入与隐私"};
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
        summaries[LOOK].setText(Appearance.THEMES[Appearance.theme(p)]);
        summaries[TRANSLATE].setText(p.contains("secret")?Cloud.LANG[p.getInt("language",1)].split("（")[0]:"未设置");
        summaries[SPEAK].setText(p.contains("voiceSecret")?new String[]{"Whisper","腾讯","豆包"}[p.getInt("speech",0)]:"未设置");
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
    private void addThemeStrip(LinearLayout appearance, android.content.SharedPreferences p) {
        boolean systemDark=(getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        int[] selected={Appearance.theme(p)};
        TextView system=action("跟随系统",false,v->{});
        View[] cards=new View[Appearance.THEMES.length];
        cards[0]=system;
        Runnable refresh=()->{
            for(int i=0;i<cards.length;i++) {
                boolean active=i==selected[0];
                cards[i].setSelected(active);
                cards[i].setBackground(bordered(active?tintColor:fieldColor,15,
                        active?accentColor:lineColor,active?2:1));
            }
            system.setText(selected[0]==0?"跟随系统   ✓":"跟随系统");
        };
        LinearLayout row=null;
        for(int i=1;i<cards.length;i++) {
            final int id=i;
            if((i-1)%3==0) {
                row=new LinearLayout(this);
                LinearLayout.LayoutParams rlp=new LinearLayout.LayoutParams(-1,-2);
                if(i>1) rlp.topMargin=dp(8);
                appearance.addView(row,rlp);
            }
            Appearance colors=Appearance.preview(i,systemDark);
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
                    key.setBackground(colors.neumorphic
                            ? bordered(fill,4,colors.rim,1)
                            : shape(fill,3));
                    LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,y==1 && x==1?2.2f:1);
                    lp.setMargins(dp(1),dp(1),dp(1),dp(1));
                    keys.addView(key,lp);
                }
                swatch.addView(keys,-1,dp(14));
            }
            item.addView(swatch,-1,-2);
            TextView caption=label(Appearance.THEMES[i],12,textColor,true);
            caption.setGravity(Gravity.CENTER);
            caption.setPadding(0,dp(6),0,0);
            item.addView(caption,-1,-2);
            cards[i]=item;
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);
            if((i-1)%3>0) lp.leftMargin=dp(7);
            row.addView(item,lp);
            item.setOnClickListener(v->{
                selected[0]=id;
                p.edit().putInt("theme",id).remove("palette").apply();
                refresh.run();
            });
        }
        system.setOnClickListener(v->{
            selected[0]=0;
            p.edit().putInt("theme",0).remove("palette").apply();
            refresh.run();
        });
        appearance.addView(new View(this),1,dp(10));
        appearance.addView(system,-1,dp(44));
        refresh.run();
    }

    private void addSettings(LinearLayout body) {
        android.content.SharedPreferences p=Cloud.prefs(this);
        if(section==TRANSLATE || section==SPEAK) { saveBar=ServiceSettings.build(this,body,section==SPEAK); return; }
        LinearLayout appearance=card(body,section==LOOK?"键盘主题":"剪贴板");
        if(section==LOOK) {
            addThemeStrip(appearance,p);
            LinearLayout.LayoutParams btnLp=new LinearLayout.LayoutParams(-1,dp(46));
            btnLp.topMargin=dp(8);
            appearance.addView(action("自定义工具栏",false,v->showDialog(Appearance.customize(this))),btnLp);
            appearance=card(body,"键盘布局与触感");
            boolean isNine=p.contains("nine")?p.getBoolean("nine",false)
                    :getSharedPreferences("layout",MODE_PRIVATE).getBoolean("nine",false);
            Spinner layoutPick=preference(appearance,"拼音键盘",new String[]{"全拼 · 26 键","九键 · T9"},isNine?1:0);
            select(layoutPick,i->{
                boolean want=i==1;
                p.edit().putBoolean("nine",want).apply();
                getSharedPreferences("layout",MODE_PRIVATE).edit().putBoolean("nine",want).apply();
            });
            Spinner vibration=options(appearance,KeyPulse.LABELS,KeyPulse.level(p));
            select(vibration,i -> p.edit().putInt("pulse",i).putBoolean("pulseV2",true).apply());
            if(android.os.Build.VERSION.SDK_INT>=35)
                appearance.addView(label("震动需同时在系统中开启。",13,subtleColor,false));
            toggle(appearance,"九键回弹动画","motion",true);
            toggle(appearance,"按键预览气泡","bubble",true);
            Spinner swipe=options(appearance,new String[]{"上滑输入上标","下滑输入上标","关闭滑动上标"},
                    p.getInt("symbolSwipe",0));
            select(swipe,i->p.edit().putInt("symbolSwipe",i).apply());
            TextView size=label("",14,subtleColor,false);
            size.setPadding(0,dp(10),0,0);
            appearance.addView(size);
            android.widget.SeekBar height=new android.widget.SeekBar(this);
            height.setMax(40);
            height.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener(){
                public void onProgressChanged(android.widget.SeekBar b,int value,boolean user) {
                    size.setText("键盘高度  "+(value+85)+"%"+(value==15?" · 默认":""));
                    if(user && !b.isPressed()) p.edit().putInt("height",value+85).apply();
                }
                public void onStartTrackingTouch(android.widget.SeekBar b) {}
                public void onStopTrackingTouch(android.widget.SeekBar b) {
                    p.edit().putInt("height",b.getProgress()+85).apply();
                }
            });
            int percent=p.getInt("height",100);
            height.setProgress(percent-85);
            size.setText("键盘高度  "+percent+"%"+(percent==100?" · 默认":""));
            height.setContentDescription("键盘高度");
            appearance.addView(height,-1,dp(44));
            EditText trial=field("点这里试打，感受高度和震动",InputType.TYPE_CLASS_TEXT);
            appearance.addView(trial,-1,dp(54));
            toggle(appearance,"输入框内预览拼音","inline",false);
            Switch hold=option(appearance,"长按空格听写",p.getBoolean("spaceSpeech",true));
            Spinner speed=options(appearance,new String[]{"快速 · 120 毫秒","标准 · 220 毫秒","稳妥 · 400 毫秒"},
                    p.getInt("holdMode",1));
            select(speed,i->p.edit().putInt("holdMode",i).apply());
            View speedWrap=(View)speed.getParent();
            LinearLayout warm=new LinearLayout(this);
            warm.setOrientation(LinearLayout.VERTICAL);
            appearance.addView(warm,-1,-2);
            toggle(warm,"空格按下即预录","spacePreRoll",false);
            note(warm,"开启后短按也会亮麦克风指示灯。长按确认前只在本机缓存，松开或横滑即丢弃。");
            warm.setVisibility(hold.isChecked()?View.VISIBLE:View.GONE);
            speedWrap.setVisibility(hold.isChecked()?View.VISIBLE:View.GONE);
            hold.setOnCheckedChangeListener((v,on)->{
                p.edit().putBoolean("spaceSpeech",on).apply();
                warm.setVisibility(on?View.VISIBLE:View.GONE);
                speedWrap.setVisibility(on?View.VISIBLE:View.GONE);
            });
            note(appearance,"连打时会延后触发，震动表示录音已就绪。");
            LinearLayout profiles=card(body,"分享与 AI 定制");
            note(profiles,"用自然语言或 JSON 调整配色、键高、九键标点和翻译人设。密钥、热词、剪贴板和学习记录不导出。");
            LinearLayout.LayoutParams aiLp=new LinearLayout.LayoutParams(-1,dp(48));
            aiLp.topMargin=dp(10);
            profiles.addView(action("AI 一句话定制皮肤 / 人设",true,v->openAiCustomize()),aiLp);
            if(p.contains("palette")) {
                LinearLayout.LayoutParams resetLp=new LinearLayout.LayoutParams(-1,dp(44));
                resetLp.topMargin=dp(8);
                profiles.addView(action("恢复默认配色",false,v->{
                    p.edit().remove("palette").apply();
                    Toast.makeText(this,"已恢复预设配色",Toast.LENGTH_SHORT).show();
                    recreate();
                }),resetLp);
            }
            LinearLayout pair=new LinearLayout(this);
            LinearLayout.LayoutParams pairLp=new LinearLayout.LayoutParams(-1,dp(48));
            pairLp.topMargin=dp(8);
            profiles.addView(pair,pairLp);
            pair.addView(action("导入配置",false,v->profileFile(IMPORT_PROFILE)),new LinearLayout.LayoutParams(0,-1,1));
            pair.addView(new View(this),dp(10),1);
            pair.addView(action("导出配置",false,v->showDialog(new AlertDialog.Builder(this)
                    .setTitle("包含自己写的文字吗？")
                    .setMessage("分享给他人时建议仅导出外观和预设风格。自定义短语与提示词可能含有个人信息。")
                    .setPositiveButton("仅预设", (d,w)->profileFile(EXPORT_PROFILE))
                    .setNeutralButton("包含短语与提示词",(d,w)->profileFile(EXPORT_PROFILE_TEXT))
                    .setNegativeButton("取消",null).create())),new LinearLayout.LayoutParams(0,-1,1));
            return;
        }
        toggle(appearance,"验证码提示","codes",true);
        toggle(appearance,"提取链接、手机号和快递单号","smartClip",false);
        note(appearance,"仅在本机识别一分钟内复制的内容，可单独粘贴或粘贴全文。");
        toggle(appearance,"剪贴板历史","clips",false);
        note(appearance,"键盘打开时保留最近 12 条，关闭即清空。跳过已识别的验证码和敏感内容。");
        appearance=card(body,"拼音与联想");
        toggle(appearance,"输出繁体中文（离线简繁转换）","traditional",false);
        toggle(appearance,"概率动态热区（全拼隐形纠偏）","dynamicHitbox",true);
        toggle(appearance,"本地算式与日期时间候选（rq / sj / 12*3=）","smartCalc",true);
        toggle(appearance,"Emoji 联想","emojiSuggest",true);
        toggle(appearance,"颜文字表情联想","emoticonSuggest",true);
        note(appearance,"输入常用词或在选词后自动联想 Emoji 和颜文字，可分别关闭。");
        toggle(appearance,"英文选词后自动加空格","englishSpace",true);
        toggle(appearance,"全拼模糊音","fuzzy",false);
        toggle(appearance,"本机选词学习与联想","learn",true);
        toggle(appearance,"用光标前四个汉字辅助选词（本机）","cursorContext",true);
        note(appearance,"重复点选的短词只记在本机。密码和无痕输入不学习。");
        appearance.addView(new View(this),1,dp(16));
        TextView wipe=action("清空选词记录",false,v->{
            showDialog(new AlertDialog.Builder(this).setTitle("清空选词记录？").setMessage("清空后无法恢复。")
                .setNegativeButton("取消",null).setPositiveButton("清空",(dialog,n)->p.edit().remove("personal").remove("touchBias").apply()).create());
        });
        wipe.setTextColor((night?0xffffa69d:0xffaa5049));
        wipe.setBackground(shape((night?0xff422e2c:0xfffcf1ef),14));
        appearance.addView(wipe,-1,dp(48));
    }

    void note(LinearLayout panel,String text) {
        TextView v=label(text,13,subtleColor,false);
        v.setLineSpacing(dp(3),1);
        v.setPadding(0,dp(5),0,dp(2));
        panel.addView(v);
    }
    private Switch option(LinearLayout panel,String text,boolean checked) {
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
        bg.addState(new int[]{android.R.attr.state_pressed}, shape(solid ? 0xff0b5344 : tintColor, 14));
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
        value.setMaxWidth(dp(95));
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
