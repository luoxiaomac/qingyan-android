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
    private AlertDialog confirmDialog;
    private boolean neuralBusy, storeBusy;
    @Override protected void onDestroy() {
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
                        if(isFinishing() || isDestroyed()) return;
                        if(confirmDialog!=null) confirmDialog.dismiss();
                        confirmDialog=new AlertDialog.Builder(this).setTitle("应用以下配置？")
                            .setMessage("仅更改列出的设置。短语和配色按整组替换，请确认自定义提示词可信。\n\n"+preview)
                            .setNegativeButton("取消",null).setPositiveButton("应用",(d,w)->{
                                try { profile.apply(Cloud.prefs(this)); recreate(); }
                                catch(Exception ignored) { Toast.makeText(this,"配置未应用",0).show(); }
                            }).create();
                        confirmDialog.setOnDismissListener(d->{ if(confirmDialog==d) confirmDialog=null; });
                        confirmDialog.show();
                    });
                }
            } catch(Exception ignored) {
                runOnUiThread(()->Toast.makeText(this,export?"无法保存配置":"请检查配置格式与大小（最多 64 KB）",0).show());
            }
        },"ink-profile").start();
    }
    private static final int IMPORT_PROFILE=16,EXPORT_PROFILE=17,EXPORT_PROFILE_TEXT=18;
    private static final int PICK_PACK = 4, PICK_NEURAL=15;
    private TextView neuralAction;
    private void changeNeural(Uri uri) {
        if(neuralBusy || storeBusy) return;
        neuralBusy=true;
        if(neuralAction!=null) neuralAction.setEnabled(false);
        new Thread(()->{
            boolean ok=Neural.change(getApplicationContext(),uri);
            runOnUiThread(()->{
                neuralBusy=false;
                if(isDestroyed()) return;
                if(neuralAction!=null) {
                    neuralAction.setEnabled(!storeBusy && !DictionaryStore.downloading());
                    neuralAction.setText(neuralLabel());
                }
                if(ok && !storeBusy && !DictionaryStore.downloading() && status!=null)
                    status.setText(packTitle(DictionaryStore.current()));
                Toast.makeText(this,ok?(uri==null?"已移除":"4M 模型已启用"):"请确认文件可读且版本匹配，或从「神经重排」手动导入",Toast.LENGTH_LONG).show();
            });
        },"optional-model").start();
    }
    private String packTitle(String summary) {
        return Cloud.prefs(this).getBoolean("neural",false) ? summary+"  /  4M" : summary;
    }
    private String neuralLabel() {
        return Cloud.prefs(this).getBoolean("neural",false)?"移除 4M 模型":"导入 4M 模型";
    }
    private TextView status, openPack, resetPack, resetModel;
    private TextView download, cancel, transfer;
    private EditText address, hash;
    private ProgressBar progress;
    private LinearLayout presets, removals, saveBar;
    private TextView customLink;
    private boolean showResult;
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
        storeBusy=busy;
        boolean fetching=DictionaryStore.downloading();
        if (fetching) showResult=true;
        else if (busy) showResult=false;
        if(!busy && section==HOME && Intent.ACTION_MAIN.equals(getIntent().getAction())) starter.prompt(this,null);
        if(section==HOME) { refreshPackSummary(); return; }
        if(section!=PACKS) return;
        if(neuralAction!=null) {
            neuralAction.setText(neuralLabel());
            neuralAction.setEnabled(!busy && !neuralBusy);
        }
        String summary=fetching || showResult ? DictionaryStore.current() : text;
        status.setText(packTitle(summary));
        transfer.setVisibility(showResult ? View.VISIBLE : View.GONE);
        transfer.setText(text);
        download.setVisibility(!fetching && customLink.isSelected()?View.VISIBLE:View.GONE);
        download.setEnabled(!busy);
        download.setAlpha(busy ? .45f : 1f);
        address.setEnabled(!busy);
        hash.setEnabled(!busy);

        customLink.setVisibility(fetching?View.GONE:View.VISIBLE);
        address.setVisibility(!fetching && customLink.isSelected()?View.VISIBLE:View.GONE);
        hash.setVisibility(address.getVisibility());
        for(int i=0;i<presets.getChildCount();i++) presets.getChildAt(i).setEnabled(!busy);
        cancel.setVisibility(fetching ? View.VISIBLE : View.GONE);
        cancel.setEnabled(DictionaryStore.cancellable());
        progress.setVisibility(fetching ? View.VISIBLE : View.GONE);
        progress.setIndeterminate(DictionaryStore.percent()<0);
        progress.setProgress(DictionaryStore.percent());
        openPack.setEnabled(!busy);
        openPack.setAlpha(busy ? .5f : 1f);
        removals.setVisibility(grammar || external?View.VISIBLE:View.GONE);
        removals.getChildAt(1).setVisibility(grammar && external?View.VISIBLE:View.GONE);
        resetModel.setVisibility(grammar?View.VISIBLE:View.GONE);
        resetPack.setVisibility(external?View.VISIBLE:View.GONE);
        resetModel.setEnabled(!busy && grammar);
        resetModel.setAlpha(resetModel.isEnabled() ? 1f : .45f);
        resetPack.setEnabled(!busy && external);
        resetPack.setAlpha(resetPack.isEnabled() ? 1f : .45f);
    };

    @Override protected void onResume() {
        super.onResume();
        if(section==HOME) getContentResolver().registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.DEFAULT_INPUT_METHOD),false,imeChange);
        refreshHome();
        if(neuralAction!=null) neuralAction.setText(neuralLabel());
        DictionaryStore.observe(this,onStatus);
    }

    @Override protected void onPause() {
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
                "content".equals(data.getData().getScheme())) { changeNeural(data.getData()); return; }
        if(request!=PICK_PACK || result!=RESULT_OK || data==null) return;
        ClipData clips=data.getClipData();
        int count=clips==null ? 1 : clips.getItemCount();
        if(count<1 || count>2) {
            Toast.makeText(this,"一次可选一份词典和一份模型",Toast.LENGTH_SHORT).show();
            return;
        }
        Uri[] files=new Uri[count];
        for(int i=0;i<count;++i) files[i]=clips==null ? data.getData() : clips.getItemAt(i).getUri();
        importFiles(files);
    }

    private void importFiles(Uri[] files) {
        showResult=false;
        if (!DictionaryStore.change(this,files,-1))
            Toast.makeText(this,"请等待当前操作完成再导入",Toast.LENGTH_SHORT).show();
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
        if(confirmDialog!=null) confirmDialog.dismiss();
        confirmDialog=new AlertDialog.Builder(this).setTitle("导入并启用文件？")
                .setMessage((name.isEmpty() ? "" : name+"\n\n")+"只导入可信来源的词典、语法或 4M 模型。校验通过后替换当前同类文件。")
                .setNegativeButton("取消",(d,w) -> intent.setAction(null))
                .setOnCancelListener(d -> intent.setAction(null))
                .setPositiveButton("导入",(d,w) -> {
                    intent.setAction(null);
                    if(neural) changeNeural(uri); else importFiles(new Uri[]{uri});
                }).create();
        confirmDialog.setOnDismissListener(d -> { if(confirmDialog==d) confirmDialog=null; });
        confirmDialog.show();
    }

    private EditText field(String hint, int type) {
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

    private Spinner options(LinearLayout panel,String[] values,int selected) {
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
    private Spinner preference(LinearLayout parent,String name,String[] values,int current) {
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
    private LinearLayout card(LinearLayout body,String title) {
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
    private void select(Spinner picker,java.util.function.IntConsumer apply) {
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
        if(section==TRANSLATE || section==SPEAK) { configure(body,section==SPEAK); return; }
        LinearLayout appearance=card(body,section==LOOK?"键盘主题":"剪贴板");
        if(section==LOOK) {
            addThemeStrip(appearance,p);
            LinearLayout.LayoutParams btnLp=new LinearLayout.LayoutParams(-1,dp(46));
            btnLp.topMargin=dp(8);
            appearance.addView(action("自定义工具栏",false,v->Appearance.customize(this).show()),btnLp);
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
            Spinner speed=options(appearance,new String[]{"快速 · 220 毫秒","标准 · 300 毫秒","稳妥 · 400 毫秒"},
                    p.getInt("holdMode",1));
            select(speed,i->p.edit().putInt("holdMode",i).apply());
            View speedWrap=(View)speed.getParent();
            speedWrap.setVisibility(hold.isChecked()?View.VISIBLE:View.GONE);
            hold.setOnCheckedChangeListener((v,on)->{
                p.edit().putBoolean("spaceSpeech",on).apply();
                speedWrap.setVisibility(on?View.VISIBLE:View.GONE);
            });
            note(appearance,"连打时会稍等一下，震动后再说话。");
            LinearLayout profiles=card(body,"分享与定制");
            note(profiles,"用 JSON 调整配色、键高、九键标点和翻译风格。密钥、热词、剪贴板和学习记录不导出。");
            LinearLayout pair=new LinearLayout(this);
            LinearLayout.LayoutParams pairLp=new LinearLayout.LayoutParams(-1,dp(48));
            pairLp.topMargin=dp(10);
            profiles.addView(pair,pairLp);
            pair.addView(action("导入配置",false,v->profileFile(IMPORT_PROFILE)),new LinearLayout.LayoutParams(0,-1,1));
            pair.addView(new View(this),dp(10),1);
            pair.addView(action("导出配置",false,v->new AlertDialog.Builder(this)
                    .setTitle("包含自己写的文字吗？")
                    .setMessage("分享给他人时建议仅导出外观和预设风格。自定义短语与提示词可能含有个人信息。")
                    .setPositiveButton("仅预设", (d,w)->profileFile(EXPORT_PROFILE))
                    .setNeutralButton("包含短语与提示词",(d,w)->profileFile(EXPORT_PROFILE_TEXT))
                    .setNegativeButton("取消",null).show()),new LinearLayout.LayoutParams(0,-1,1));
            return;
        }
        toggle(appearance,"验证码提示","codes",true);
        toggle(appearance,"提取链接、手机号和快递单号","smartClip",false);
        note(appearance,"仅在本机识别一分钟内复制的内容，可单独粘贴或粘贴全文。");
        toggle(appearance,"剪贴板历史","clips",false);
        note(appearance,"键盘打开时保留最近 12 条，关闭即清空。跳过已识别的验证码和敏感内容。");
        appearance=card(body,"拼音与联想");
        toggle(appearance,"Emoji 联想","emojiSuggest",true);
        toggle(appearance,"颜文字表情联想","emoticonSuggest",true);
        note(appearance,"输入常用词或在选词后自动联想 Emoji 和颜文字，可分别关闭。");
        toggle(appearance,"全拼模糊音","fuzzy",false);
        toggle(appearance,"本机选词学习与联想","learn",true);
        note(appearance,"重复点选的短词只记在本机。密码和无痕输入不学习。");
        appearance.addView(new View(this),1,dp(16));
        TextView wipe=action("清空选词记录",false,v->{
            new AlertDialog.Builder(this).setTitle("清空选词记录？").setMessage("清空后无法恢复。")
                .setNegativeButton("取消",null).setPositiveButton("清空",(dialog,n)->p.edit().remove("personal").remove("touchBias").apply()).show();
        });
        wipe.setTextColor((night?0xffffa69d:0xffaa5049));
        wipe.setBackground(shape((night?0xff422e2c:0xfffcf1ef),14));
        appearance.addView(wipe,-1,dp(48));
    }

    private void note(LinearLayout panel,String text) {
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
    private void toggle(LinearLayout panel,String text,String key,boolean initial) {
        android.content.SharedPreferences p=Cloud.prefs(this);
        option(panel,text,p.getBoolean(key,initial)).setOnCheckedChangeListener(
                (v,on)->p.edit().putBoolean(key,on).apply());
    }
    private void configure(LinearLayout body,boolean speech) {
        android.content.SharedPreferences p=Cloud.prefs(this);
        String urlKey=speech?"voiceBase":"base", modelKey=speech?"voiceModel":"model", tokenKey=speech?"voiceSecret":"secret";
        LinearLayout card=card(body,speech?"识别服务":"翻译服务");
        Switch auto=speech?null:new Switch(this), second=speech?new Switch(this):null;
        int[] languages={p.getInt("speechLangs",3)};
        int original=p.getInt("provider",0);
        String[] modelNames={"Gemini 3 Flash","DeepSeek Flash","OpenAI · GPT-4o mini"};
        boolean customModel=!speech && (!Cloud.BASES[original].equals(p.getString("base",Cloud.BASES[original]))
                || !Cloud.MODELS[original].equals(p.getString("model",Cloud.MODELS[original])));
        if(customModel) modelNames[original]=Cloud.PROVIDERS[original]+" · 自定义";
        Spinner provider=speech?null:options(card,modelNames,original);
        int initial=p.getInt("speech",0);
        Spinner channel=speech?options(card,LiveSpeech.TYPES,initial):null;
        EditText appId=field("AppID",0);
        appId.setInputType(InputType.TYPE_CLASS_NUMBER);
        EditText identity=field("SecretId",0);
        // Preserve the existing AppID:SecretId binding used for encrypted keys.
        String savedId=p.getString("speechId","");
        int colon=initial==1?savedId.indexOf(':'):-1;
        String savedApp=colon<0?"":savedId.substring(0,colon);
        String savedIdentity=savedId.substring(colon+1);
        EditText words=field("个人热词，用逗号隔开，可留空",0);
        if(speech) {
            appId.setText(savedApp);
            identity.setText(savedIdentity);
            LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(-1,dp(48));
            fp.topMargin=dp(8);
            card.addView(appId,new LinearLayout.LayoutParams(fp));
            card.addView(identity,fp);
        }
        EditText base=field("HTTPS 基础地址",InputType.TYPE_TEXT_VARIATION_URI);
        base.setText(p.getString(urlKey,Cloud.BASES[speech?2:original]));
        EditText model=field("模型名称",0);
        model.setText(p.getString(modelKey,speech?"whisper-1":Cloud.MODELS[original]));
        EditText token=field(p.contains(tokenKey)?"已加密保存 · 留空保留":"API Key",InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout more=new LinearLayout(this);
        more.setOrientation(LinearLayout.VERTICAL);
        for(EditText e:new EditText[]{token,base,model}) {
            LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(-1,dp(48));
            fp.topMargin=dp(8);
            (e==token ? card:more).addView(e,fp);
        }
        LinearLayout settings=card(body,speech?"语音偏好":"翻译偏好");
        if(speech) {
            toggle(settings,"精简独立的语气词","speechClean",false);
            toggle(settings,"中文停顿与句末补标点","speechPunctuation",false);
            note(settings,"默认保留原话。上屏后 3 秒内可撤回、切换标点或精简。");
        }
        TextView details=action("接口与模型",false,v->{});
        card.addView(new View(this),1,dp(8));
        card.addView(details,-1,dp(46));
        card.addView(more);
        java.util.function.Consumer<Boolean> expand=open->{
            more.setVisibility(open?View.VISIBLE:View.GONE);
            details.setText(open?"收起接口设置  ︿":"接口与模型  ﹀");
        };
        details.setOnClickListener(v->expand.accept(more.getVisibility()!=View.VISIBLE));
        if(speech) {
            TextView address=label("接口地址",13,subtleColor,true);
            TextView modelTitle=label("模型名称",13,subtleColor,true);
            address.setPadding(0,dp(12),0,0);
            modelTitle.setPadding(0,dp(12),0,0);
            more.addView(address,0);
            more.addView(modelTitle,2);
            TextView sendInfo=label("",13,subtleColor,false);
            sendInfo.setPadding(0,dp(10),0,dp(12));
            card.addView(sendInfo);
            words.setSingleLine(false);
            words.setMaxLines(3);
            words.setHint("用逗号或换行分隔，可清空");
            words.setText(p.getString("hotwords",LiveSpeech.DEFAULT_WORDS));
            TextView caption=label("个人热词 · 最多 20 个",13,subtleColor,false);
            settings.addView(caption);
            LinearLayout.LayoutParams wordParams=new LinearLayout.LayoutParams(-1,dp(68));
            wordParams.setMargins(0,dp(6),0,dp(12));
            settings.addView(words,wordParams);
            settings.addView(action("语音翻译语言",false,v->{
                String[] names=java.util.Arrays.copyOf(Cloud.LANG,Cloud.LANG.length-1);
                int[] mask={languages[0]};
                boolean[] checked=new boolean[names.length];
                for(int i=0;i<checked.length;i++) checked[i]=(mask[0]&(1<<i))!=0;
                new AlertDialog.Builder(this).setTitle("语音翻译 · 需配置文A")
                    .setMultiChoiceItems(names,checked,(d,i,on)->mask[0]=on?mask[0]|(1<<i):mask[0]&~(1<<i))
                    .setPositiveButton("完成",(d,i)->languages[0]=mask[0])
                    .setNegativeButton("取消",null).show();
            }),-1,dp(48));

            second.setText("整句复识");
            second.setTextColor(textColor);
            second.setChecked(p.getBoolean("secondPass",true));
            settings.addView(second,-1,dp(48));
            TextView warning=label("额外上传一次录音，可能产生费用。",13,subtleColor,false);
            settings.addView(warning);
            int[] shown={initial};
            java.util.function.IntConsumer choose=i->{
                sendInfo.setText(i==0?"松手后上传录音。":"录音时实时发送音频。");
                second.setVisibility(i==1?View.VISIBLE:View.GONE);
                warning.setVisibility(second.getVisibility());
                appId.setVisibility(i==1?View.VISIBLE:View.GONE);
                identity.setVisibility(i==0?View.GONE:View.VISIBLE);
                identity.setHint(i==1?"SecretId":"旧版 App Key · 新版留空");
                model.setHint(i==2?"资源 ID":"模型名称");
                base.setVisibility(i==0?View.VISIBLE:View.GONE);
                address.setVisibility(base.getVisibility());
                modelTitle.setText(i==2?"资源 ID":"模型名称");
                caption.setVisibility(i==0?View.GONE:View.VISIBLE);
                words.setVisibility(i==0?View.GONE:View.VISIBLE);
                if(i!=shown[0]) {
                    token.setText("");
                    appId.setText(i==initial?savedApp:"");
                    identity.setText(i==initial?savedIdentity:"");
                    model.setText(i==initial?p.getString("voiceModel",LiveSpeech.MODELS[i]):LiveSpeech.MODELS[i]);
                    base.setText(i==0 && i==initial?p.getString("voiceBase",Cloud.BASES[2]):Cloud.BASES[2]);
                    shown[0]=i;
                }
                expand.accept((i==0 && !Cloud.BASES[2].contentEquals(base.getText()))
                        || !LiveSpeech.MODELS[i].contentEquals(model.getText()));
                token.setHint(i==initial && p.contains(tokenKey)?"已加密保存 · 留空保留":i==1?"SecretKey":"API Key");
            };
            choose.accept(initial);select(channel,i->{ if(i!=shown[0]) choose.accept(i); });
        }
        Spinner lang=speech?null:preference(settings,"目标语言",Cloud.LANG,p.getInt("language",1));
        Spinner style=speech?null:preference(settings,"翻译风格",Cloud.STYLE,p.getInt("style",0));
        EditText custom=field("自定义风格说明",0);
        if(!speech) {
            for(int i=0;i<2;i++) {
                TextView title=label(i==0?"接口地址":"模型名称",13,subtleColor,true);
                title.setPadding(0,dp(12),0,0);
                more.addView(title,i*2);
            }
            expand.accept(customModel);
            auto.setText("停顿后自动翻译上屏");
            auto.setTextSize(15);
            auto.setChecked(p.getBoolean("autoTranslate",true));
            settings.addView(auto,-1,dp(48));
            TextView privacy=label("文A 中停顿 1.2 秒后，草稿会发给翻译服务。",13,subtleColor,false);
            settings.addView(privacy);
            Runnable describe=()->privacy.setText(auto.isChecked()?"文A 中停顿 1.2 秒后，草稿会发给翻译服务。":"仅点翻译时发送草稿给所选服务。");
            describe.run();
            auto.setOnCheckedChangeListener((v,on)->{describe.run();});
            custom.setSingleLine(false);
            custom.setMaxLines(4);
            custom.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(2048)});
            custom.setText(p.getString("custom",""));
            custom.setVisibility(style.getSelectedItemPosition()==5?View.VISIBLE:View.GONE);
            settings.addView(custom,settings.indexOfChild(auto),new LinearLayout.LayoutParams(-1,dp(92)));
            select(style,i -> custom.setVisibility(i==5?View.VISIBLE:View.GONE));
            int[] previous={original};
            select(provider,i -> {
                if(i==previous[0]) return;
                previous[0]=i;
                expand.accept(i==original && customModel);
                base.setText(i==original?p.getString("base",Cloud.BASES[i]):Cloud.BASES[i]);
                model.setText(i==original?p.getString("model",Cloud.MODELS[i]):Cloud.MODELS[i]);
                token.setText("");
                token.setHint(i==original && p.contains(tokenKey)?"已加密保存 · 留空保留":"API Key");
            });
        }
        saveBar=new LinearLayout(this);
        LinearLayout buttons=saveBar;
        buttons.setPadding(body.getPaddingLeft(),dp(10),body.getPaddingRight(),dp(12));
        TextView save=action("保存并启用",true,v -> {});
        TextView clear=action("清除密钥",false,v -> {
            new AlertDialog.Builder(this).setTitle("移除密钥并停用？").setNegativeButton("取消",null)
                    .setPositiveButton("移除",(dialog,n)->{
            p.edit().remove(tokenKey).apply();
            v.setVisibility(View.GONE);
            buttons.getChildAt(1).setVisibility(View.GONE);
            token.setText("");
            token.setHint(speech && channel.getSelectedItemPosition()==1?"SecretKey":"API Key");
            Toast.makeText(this,"已关闭并清除密钥",0).show();
            }).show();
        });
        buttons.addView(save,new LinearLayout.LayoutParams(0,dp(48),1));
        buttons.addView(new View(this),dp(10),1);
        buttons.addView(clear,new LinearLayout.LayoutParams(0,dp(48),1));
        clear.setVisibility(p.contains(tokenKey)?View.VISIBLE:View.GONE);
        buttons.getChildAt(1).setVisibility(clear.getVisibility());
        save.setOnClickListener(v -> {
            int mode=speech?channel.getSelectedItemPosition():0;
            String id=mode==0?"":identity.getText().toString().trim();
            if(mode==1) {
                String number=appId.getText().toString().trim();
                if(!number.matches("[0-9]+")) {
                    appId.requestFocus(); appId.setError("请输入数字 AppID"); return;
                }
                if(!id.matches("[A-Za-z0-9_-]+")) {
                    identity.requestFocus(); identity.setError("请检查 SecretId"); return;
                }
                id=number+":"+id;
            } else if(mode==2 && !id.matches("[A-Za-z0-9._-]*")) {
                identity.requestFocus(); identity.setError("请检查 App Key"); return;
            }
            String url;
            try { url=mode==0?Cloud.endpoint(base.getText().toString()):"wss://"+LiveSpeech.HOSTS[mode]+"/"+id; }
            catch(Exception invalid) { expand.accept(true); base.requestFocus(); base.setError("请输入 HTTPS 基础地址"); return; }
            String key=token.getText().toString().trim(), name=model.getText().toString().trim();
            if(name.isEmpty() || name.contains("\n") || name.contains("\r")) { expand.accept(true); model.requestFocus(); model.setError("请输入模型名称"); return; }
            if(!speech && provider.getSelectedItemPosition()==0 && !name.matches("[A-Za-z0-9_.-]+")) {
                expand.accept(true);
                model.requestFocus();
                model.setError("请填写 Gemini 模型 ID，无需 models/ 前缀");
                return;
            }
            if(key.isEmpty() && (!p.contains(tokenKey) || !url.equals(p.getString(urlKey,"")))) {
                token.requestFocus(); token.setError(mode==1?"请填写 SecretKey":"请填写该接口的 API Key"); return;
            }
            android.content.SharedPreferences.Editor editor=p.edit().putString(urlKey,url).putString(modelKey,name);
            if(speech) {
                if(mode>0 && !name.matches("[A-Za-z0-9._-]+")) {expand.accept(true); model.requestFocus(); model.setError("请检查模型或资源 ID");return;}
                if(mode!=0) {
                    try { editor.putString("hotwords",Hotwords.normalize(words.getText().toString(),true)); }
                    catch(IllegalArgumentException invalid) { words.requestFocus(); words.setError(invalid.getMessage()); return; }
                }
                editor.putInt("speech",mode).putString("speechId",id).putInt("speechLangs",languages[0]);
                if(mode==1) editor.putBoolean("secondPass",second.isChecked());
            }
            if(!speech) editor.putInt("provider",provider.getSelectedItemPosition())
                .putInt("language",lang.getSelectedItemPosition()).putInt("style",style.getSelectedItemPosition())
                .putString("custom",custom.getText().toString()).putBoolean("autoTranslate",auto.isChecked());
            save.setEnabled(false);
            clear.setEnabled(false);
            new Thread(() -> {
                boolean success=false;
                try {
                    if(!key.isEmpty()) editor.putString(tokenKey,Cloud.seal(key,url));
                    success=editor.commit();
                } catch(Exception ignored) {}
                boolean ok=success;
                runOnUiThread(() -> {
                    if(isDestroyed() || isFinishing()) return;
                    save.setEnabled(true);
                    clear.setEnabled(true);
                    if(ok) { token.setText(""); finish(); }
                    Toast.makeText(this,ok?"配置已保存":"无法保存，请检查设备密钥库",0).show();
                });
            }).start();
        });
    }

    private void addDownloads(LinearLayout body) {
        LinearLayout box=card(body,"在线下载");
        address=field(".qyd / .gram / .safetensors 的 HTTPS 直链", InputType.TYPE_TEXT_VARIATION_URI);
        hash=field("SHA-256 校验值（可选）",InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        presets=new LinearLayout(this);
        presets.setOrientation(LinearLayout.VERTICAL);
        int sources=0;
        for(PackSources source:PackSources.PRESETS) if(!source.url.isEmpty()) {
            sources++;
            TextView preset=action(source.label,false,v->{
                new AlertDialog.Builder(this).setTitle("下载并启用？")
                    .setMessage(source.label+"\n"+Uri.parse(source.url).getHost()+"\n将替换当前同类文件。")
                    .setNegativeButton("取消",null).setPositiveButton("下载",(d,i)->{
                        try { DictionaryStore.download(this,new PackDownload(source.url,source.sha256)); }
                        catch(PackDownload.Failure error) { Toast.makeText(this,error.getMessage(),Toast.LENGTH_LONG).show(); }
                    }).show();
            });
            preset.setTextSize(14);
            presets.addView(preset,-1,dp(48));
            presets.addView(new View(this),1,dp(6));
        }
        if(sources>1 && PackSources.hasDictionary()) presets.addView(action("补齐缺少的包",false,v->starter.choose(this)),-1,dp(48));
        box.addView(presets);
        customLink=action("自定义下载链接  ﹀",false,v->{
            boolean show=!v.isSelected();
            v.setSelected(show);
            customLink.setText(show?"收起链接  ︿":"自定义下载链接  ﹀");
            address.setVisibility(show?View.VISIBLE:View.GONE);
            hash.setVisibility(address.getVisibility());
            download.setVisibility(address.getVisibility());
        });
        box.addView(customLink,-1,dp(46));
        LinearLayout.LayoutParams dlp=new LinearLayout.LayoutParams(-1,dp(48));
        dlp.topMargin=dp(8);
        box.addView(address,dlp);
        LinearLayout.LayoutParams hlp=new LinearLayout.LayoutParams(-1,dp(48));
        hlp.topMargin=dp(8);
        box.addView(hash,hlp);
        transfer=label("",14,accentColor,true);
        transfer.setPadding(0,dp(6),0,0);
        box.addView(transfer);
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        box.addView(progress,-1,dp(24));
        box.addView(new View(this),1,dp(10));
        download=action("下载并启用",true,v -> {
            try {
                PackDownload job=new PackDownload(address.getText().toString(),hash.getText().toString());
                getSystemService(InputMethodManager.class).hideSoftInputFromWindow(v.getWindowToken(),0);
                body.requestFocus();
                DictionaryStore.download(this,job);
            } catch (PackDownload.Failure problem) {
                EditText input=problem.getMessage().startsWith("SHA") ? hash : address;
                input.requestFocus();
                input.setError(problem.getMessage());
            }
        });
        cancel=action("取消下载",false,v -> DictionaryStore.cancel());
        box.addView(download,-1,dp(48));
        box.addView(cancel,-1,dp(48));

    }

    private int dp(int value) {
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

    private TextView label(String text, int size, int color, boolean bold) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextSize(size);
        v.setTextColor(color);
        if (bold) v.setTypeface(Typeface.DEFAULT_BOLD);
        return v;
    }

    private TextView action(String text, boolean solid, View.OnClickListener onClick) {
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
    private void confirmRemoval(String title,Runnable remove) {
        new AlertDialog.Builder(this).setTitle(title).setMessage("只移除轻言保存的副本，原文件不受影响。")
                .setNegativeButton("取消",null).setPositiveButton("移除",(d,i)->remove.run()).show();
    }
    private void packs(LinearLayout root) {
        LinearLayout body=card(root,"当前使用");
        status = label("", 15, textColor, true);
        status.setPadding(dp(2),dp(6),0,dp(8));
        body.addView(status);
        body.addView(label("可同时选择 .qyd 词典和 .gram 模型。",13,subtleColor,false));
        LinearLayout packs = new LinearLayout(this);
        removals=packs;
        packs.setPadding(0,dp(14),0,0);
        openPack = action("导入词典或模型",true,v -> {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true).putExtra(Intent.EXTRA_LOCAL_ONLY,true);
            try {
                startActivityForResult(pick,PICK_PACK);
            } catch (android.content.ActivityNotFoundException e) {
                status.setText("找不到系统文件选择器");
            }
        });
        body.addView(new View(this),1,dp(12));
        body.addView(openPack,-1,dp(48));
        resetPack = action("恢复内置词典",false,v -> confirmRemoval("恢复内置词典？",()->DictionaryStore.change(this,null,DictionaryStore.LEXICON)));
        resetModel = action("移除语法模型",false,v -> confirmRemoval("移除语法模型？",()->DictionaryStore.change(this,null,DictionaryStore.GRAMMAR)));
        packs.addView(resetPack,new LinearLayout.LayoutParams(0,dp(48),1));
        packs.addView(new View(this),dp(10),1);
        packs.addView(resetModel,new LinearLayout.LayoutParams(0,dp(48),1));
        body.addView(packs);
        addDownloads(root);
        LinearLayout extra=card(root,"神经重排");
        extra.addView(label("用 4M 模型辅助选字，全程离线。",13,subtleColor,false));
        neuralAction=action(neuralLabel(),false,v->{
            if(Cloud.prefs(this).getBoolean("neural",false)) {
                confirmRemoval("移除 4M 模型？",()->changeNeural(null));
                return;
            }
            try {
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*").putExtra(Intent.EXTRA_LOCAL_ONLY,true),PICK_NEURAL);
            } catch(android.content.ActivityNotFoundException ex) { status.setText("找不到系统文件选择器"); }
        });
        extra.addView(new View(this),1,dp(12));
        extra.addView(neuralAction,-1,dp(48));
    }
    private int canvasColor, cardColor, fieldColor, textColor, subtleColor, accentColor, lineColor, tintColor;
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
        section=Intent.ACTION_VIEW.equals(getIntent().getAction())?PACKS:getIntent().getIntExtra("section",HOME);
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
            if(section==PACKS) packs(body);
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
