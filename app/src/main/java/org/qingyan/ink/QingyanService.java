// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.inputmethodservice.InputMethodService;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;

public final class QingyanService extends InputMethodService {
    private Session session, staged;
    private boolean loaded;
    // A single worker owns every model decoder, including its destruction.
    // Superseded jobs exit before touching the mapped model.
    private final java.util.concurrent.ExecutorService ranker =
            java.util.concurrent.Executors.newSingleThreadExecutor();
    private final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
    private volatile Session.Request waiting;
    private long lastSearch;
    private final java.util.concurrent.ExecutorService scorer=java.util.concurrent.Executors.newSingleThreadExecutor();
    private volatile Neural neural;
    private volatile int generation;
    private boolean scoring;
    private void reloadNeural() {
        freezeRanking();
        neural=null;
        if(prefs.getBoolean("neural",false)) scorer.execute(()->{
            Neural next=Neural.load(this);
            if(prefs.getBoolean("neural",false)) neural=next;
        });
    }
    void freezeRanking() { waiting=null; generation++; }
    private void consider(String[] pairs) {
        Neural network=neural;
        if(network==null || pairs.length<4 || !plainField() || !pending.canSegment() ||
                readings.locked() || !pending.fixed().isEmpty() || pending.moving() ||
                pending.tail().indexOf(39)>=0) return;
        int ticket=generation;
        // Leave the main .gram result immediately usable. No queued inference
        // during a burst, and never apply a late change to a touched list.
        long start=android.os.SystemClock.uptimeMillis();
        ui.postDelayed(()->{
            if(ticket!=generation || network!=neural || !plainField() || scoring) return;
            boolean digits=nine;
            String raw=pending.tail(),previous=previousTail;
            scoring=true;
            scorer.execute(()->{
                String[] result=generation==ticket ? network.rerank(pairs,previous,raw,digits) : pairs;
                ui.post(()->{
                    scoring=false;
                    if(result==pairs || ticket!=generation || network!=neural || !plainField() ||
                            board==null || android.os.SystemClock.uptimeMillis()-start>92) return;
                    choices=mixed(pending.refine(result));
                    if(nine) syncInline();
                    render();
                });
            });
        },42);
    }
    void spaceDown() {
        generation++;
        // Deliberate selection locks the visible candidate on DOWN. When the
        // last key just arrived, allow ranking through UP without a timer.
        if(android.os.SystemClock.uptimeMillis()-lastSearch>80) freezeRanking();
    }
    private void acceptReady() {
        Session.Request request=waiting;
        if(request==null) return;
        String[] result=request.completed;
        freezeRanking();
        if(result!=null) choices=mixed(pending.refine(result));
    }
    private void retire(Session old) {
        ranker.execute(old::close);
    }
    private void improve() {
        Session source=session;
        Session.Request request=source.request();
        if(request==null || restricted || board==null) return;
        lastSearch=android.os.SystemClock.uptimeMillis();
        waiting=request;
        ranker.execute(() -> {
            if(waiting!=request) return;
            String[] result=source.rank(request);
            if(waiting!=request || result==null || result.length==0) return;
            request.completed=result;
            ui.post(() -> {
                if(waiting!=request || source!=session || board==null) return;
                waiting=null;
                String[] improved=mixed(pending.refine(result));
                consider(result);
                if(!java.util.Arrays.equals(choices,improved)) {
                    choices=improved;
                    if(nine) syncInline();
                    render();
                }
            });
        });
    }
    private final DictionaryStore.Listener packs = next -> {
        if (staged != null) retire(staged);
        staged = next;
        if (!loaded || !hasPending()) update();
    };
    final Composition pending = new Composition();
    final Readings readings = pending.readings;
    private Keyboard board;
    private String[] choices = new String[0];
    boolean capsLocked;
    private long shiftAt;
    private boolean nine, english, restricted, numeric, shifted, symbols, digitsOnly;
    private int action;
    private long deleteSentAt = -1;
    // Avoid clearing a new preedit when the editor acknowledges our previous commit.
    private int cursor, selectionEnd, previousField, previousType;
    private String previousPackage;
    private final java.util.ArrayDeque<Integer> acknowledgements = new java.util.ArrayDeque<>();
    private String enter;

    private final Starter starter=new Starter();
    private boolean privateField=true, showing;
    private String otp;
    private boolean tracking;
    final Clips clips=new Clips();
    boolean historyEnabled() { return prefs.getBoolean("clips",false); }
    private KeyPulse pulse;
    void tap(View key,boolean tick) { pulse.play(key,prefs.getInt("pulse",2),tick,false); }
    void keyDown(View key,boolean rapid) { pulse.play(key,prefs.getInt("pulse",2),false,rapid); }
    boolean motion() { return prefs.getBoolean("motion",true); }
    boolean previewKeys() { return !privateField && prefs.getBoolean("bubble",true); }
    boolean canSpeak() {
        return showing && !privateField && !restricted && draft==null && job==null &&
                clip==null && !hasPending() && prefs.contains("voiceSecret");
    }
    boolean toolsAllowed() { return !privateField && layoutAllowed(); }
    boolean layoutAllowed() {
        return showing && !restricted && draft==null && job==null && clip==null && !hasPending();
    }
    void edit(int action) {
        if(!toolsAllowed()) return;
        InputConnection c=getCurrentInputConnection();
        boundary();
        refreshTools();
        if(c!=null) c.performContextMenuAction(action);
    }
    void insert(String text) { if(toolsAllowed()) commit(text); }
    void rail(String sound) {
        if(!nine || !hasPending() || !pending.canSegment()) return;
        String pin=readings.pin();
        if(sound==null) {
            int cut=pin==null?-1:pin.lastIndexOf(39);
            readings.restore(cut<0?null:pin.substring(0,cut));
        } else {
            readings.restore(pin==null?sound:pin+"'"+sound);
        }
        update();
    }

    private static final java.util.regex.Pattern HAN=java.util.regex.Pattern.compile("[一-鿿]+");
    private final Personal personal=new Personal();
    private String previousPick="",previousTail="";
    private boolean plainField() {
        return showing && !privateField && !restricted && !english && !numeric && !symbols &&
            draft==null && job==null && clip==null && cursor>=0 && cursor==selectionEnd;
    }
    private boolean learning() { return plainField() && prefs.getBoolean("learn",true); }
    private volatile English dictionary;
    private static final String[] NONE=new String[0];
    private String prefix="";
    private String[] tips=NONE;
    String[] englishTips() { return tips; }
    private void clearEnglish() { prefix=""; tips=NONE; }

    private void letter(String text) {
        String prior=prefix;
        boundary();
        if(write(text) && toolsAllowed() && cursor>0 && cursor==selectionEnd && prior.length()<40) {
            updateEnglish(prior+text);
        }
        refreshTools();
    }

    private void updateEnglish(String text) {
        prefix=text;
        English en=dictionary;
        tips=en!=null && prefix.length()>=2?en.suggest(prefix):NONE;
    }

    void completeEnglish(String word) {
        InputConnection c=getCurrentInputConnection();
        String typed=prefix;
        int end=cursor, start=end-typed.length();
        if(c==null || !english || !toolsAllowed() || start<0 || end!=selectionEnd ||
                typed.isEmpty() || !java.util.Arrays.asList(tips).contains(word)) return;
        boundary();
        // Check only the letters typed here, on explicit selection. A stale
        // suggestion must never delete characters after a cursor move.
        c.beginBatchEdit();
        try {
            CharSequence before=c.getTextBeforeCursor(typed.length(),0);
            if(before==null || !typed.contentEquals(before)) return;
            if(word.startsWith(typed)) write(word.substring(typed.length()));
            else if(c.setSelection(start,end)) {
                if(c.commitText(word,1)) expectCursor(start+word.length());
                else c.setSelection(end,end);
            }
        } finally {
            c.endBatchEdit();
            refreshTools();
        }
    }

    private void boundary() {
        clearEnglish();
        generation++;
        previousPick=previousTail="";
        personal.forgetUndo();
    }
    String prediction() {
        return !hasPending() && learning() && !previousPick.isEmpty()?personal.lookup(">"+previousPick):"";
    }
    void acceptPrediction(String text) {
        if(!text.isEmpty() && prediction().equals(text)) commit(text);
    }
    private void persist() { prefs.edit().putString("personal",personal.save()).apply(); }

    private android.content.ClipboardManager clipboard;
    private android.content.SharedPreferences prefs;
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener settings=(p,k) -> {
        if("inline".equals(k)) syncInline();
        if("spaceSpeech".equals(k)) refreshTools();
        if(("toolbar".equals(k) || "layoutShortcutSet".equals(k)) && board!=null) { board.readToolbar(); refreshTools(); }
        if("neural".equals(k)) reloadNeural();
        if("learn".equals(k) || ("personal".equals(k) && !p.contains(k))) {
            boundary();
            personal.load(p.getBoolean("learn",true)?p.getString("personal",""):"");
            if(board!=null) update();
        }
        if(("theme".equals(k) || "height".equals(k)) && board!=null) setInputView(onCreateInputView());
        if("codes".equals(k) || "clips".equals(k)) {
            if(!historyEnabled()) {
                clips.clear();
                if(board!=null) board.closePanel();
            }
            trackClipboard();
        }
        if("secret".equals(k) || "voiceSecret".equals(k)) {
            if(this.draft!=null) pending.clear();
            stopTools();
            update();
        }
    };
    private final Runnable expire=() -> { otp=null; refreshTools(); };
    private long lastClip=-1,usedCode=-1;
    private final android.content.ClipboardManager.OnPrimaryClipChangedListener copied=this::readClipboard;
    private void readClipboard() {
        if(!showing || privateField || !tracking) return;
        ui.removeCallbacks(expire);
        otp=null;
        try {
            android.content.ClipDescription description=clipboard.getPrimaryClipDescription();
            if(description!=null && !sensitive(description)) {
                long stamp=description.getTimestamp();
                boolean save=historyEnabled() && stamp!=lastClip;
                boolean detect=prefs.getBoolean("codes",true) && stamp!=usedCode;
                long age=System.currentTimeMillis()-stamp;
                if(save || (detect && age>=0 && age<60000)) {
                    android.content.ClipData data=clipboard.getPrimaryClip();
                    if(data!=null && data.getItemCount()==1 && !sensitive(data.getDescription())
                            && data.getDescription().getTimestamp()==stamp) {
                        CharSequence value=data.getItemAt(0).getText();
                        if(save) { clips.add(value); lastClip=stamp; }
                        if(detect && age>=0 && age<60000) otp=CodeHint.find(value);
                        if(otp!=null) { codeStamp=stamp; ui.postDelayed(expire,60000-age); }
                    }
                }
            }
        } catch(SecurityException ignored) {}
        refreshTools();
    }
    private long codeStamp;
    private static boolean sensitive(android.content.ClipDescription description) {
        android.os.PersistableBundle extras=description.getExtras();
        return extras!=null && extras.getBoolean("android.content.extra.IS_SENSITIVE");
    }
    private void trackClipboard() {
        boolean allow=showing && !privateField && (historyEnabled() || prefs.getBoolean("codes",true));
        if(tracking && !allow) clipboard.removePrimaryClipChangedListener(copied);
        if(!tracking && allow) clipboard.addPrimaryClipChangedListener(copied);
        tracking=allow;
        if(allow) readClipboard();
        else { ui.removeCallbacks(expire); expire.run(); }
    }
    @Override public void onStartInputView(EditorInfo info,boolean restarting) {
        super.onStartInputView(info,restarting);
        showing=true;
        trackClipboard();
        if(PackSources.hasDictionary() && board!=null && !privateField && !prefs.getBoolean("offered",false)) board.post(() -> {
            if(showing && board!=null && !privateField) starter.keyboard(this,board);
        });
    }
    private void hideTools() {
        boundary();
        showing=false;
        starter.dismiss();
        if(board!=null) board.closePanel();
        if(draft!=null) { pending.clear(); choices=new String[0]; freezeRanking(); }
        stopTools();
        if(clipboard!=null) trackClipboard();
    }

    private String draft;
    private android.app.AlertDialog options;
    void customize() {
        if(toolsAllowed()) {
            if(options!=null) options.dismiss();
            options=Appearance.customize(this);
            options.setOnDismissListener(d->{ if(options==d) options=null; });
            Starter.show(options,board);
        }
    }
    boolean translating() { return draft!=null; }
    boolean automatic() { return prefs.getBoolean("autoTranslate",true); }
    private final Runnable delayedTranslation=this::translateIdle;
    private void translateIdle() {
        if(showing && !privateField && !restricted && draft!=null && !hasPending() &&
                job==null && !draft.trim().isEmpty() && automatic()) tool("translate");
    }
    void beforeKey(String key) {
        if(draft!=null && !key.equals("enter")) cancelTranslation();
    }
    private void cancelTranslation() {
        ui.removeCallbacks(delayedTranslation);
        if(draft!=null && job!=null) {
            job.cancel();
            job=null;
            refreshTools();
        }
    }
    private void draftChanged() {
        cancelTranslation();
        refreshTools();
        if(automatic() && !draft.trim().isEmpty()) ui.postDelayed(delayedTranslation,1200);
    }
    private Cloud.Job job;
    private Microphone.Clip clip;
    private int language;
    private void refreshTools() {
        if(board!=null) board.tools(!privateField && !restricted,otp,draft,language,job!=null,clip!=null,
                prefs.contains("voiceSecret"),symbols);
    }
    private android.app.AlertDialog recovery;
    private void stopTools() {
        ui.removeCallbacks(delayedTranslation);
        if(options!=null) { options.dismiss(); options=null; }
        if(recovery!=null) { recovery.dismiss(); recovery=null; }
        if(clip!=null) clip.cancel();
        clearSpeech();
        clip=null;
        if(job!=null) job.cancel();
        job=null;
        draft=null;
        refreshTools();
    }
    private void notice(String msg) { android.widget.Toast.makeText(this,msg,0).show(); }
    void tool(String id) {
        if(!showing || privateField) return;
        if(id.equals("otp")) {
            if(otp!=null && draft==null && !hasPending() && job==null) {
                String code=otp;
                usedCode=codeStamp;
                expire.run();
                commit(code);
            }
            return;
        }
        if(restricted) return;
        if(id.equals("close")) { stopTools(); reset(); return; }
        if(id.equals("target")) cancelTranslation();
        if(job!=null || clip!=null) return;
        if(id.equals("new")) {
            boundary();
            if(!prefs.contains("secret")) {
                if(board!=null && toolsAllowed()) board.offerTranslation();
                return;
            }
            draft="";
            language=prefs.getInt("language",1);
        } else if(id.equals("target") && draft!=null) {
            if(options!=null) options.dismiss();
            options=new android.app.AlertDialog.Builder(this)
                .setTitle("译成").setSingleChoiceItems(Cloud.LANG,language,(d,i) -> {
                    d.dismiss();
                    language=i;
                    prefs.edit().putInt("language",i).apply();
                    draftChanged();
                }).create();
            options.setOnDismissListener(d->{ if(options==d) options=null; });
            Starter.show(options,board);
        } else if(id.equals("translate") && draft!=null) {
            finish(false);
            if(draft.trim().isEmpty()) { notice("请先输入草稿"); return; }
            ui.removeCallbacks(delayedTranslation);
            String source=draft;
            int target=language;
            send(task -> task.translate(prefs,source,target));
        }
        refreshTools();
    }

    private interface Work { String run(Cloud.Job task) throws Exception; }
    private void send(Work work) { send(work,null); }
    private void send(Work work,Runnable onFailure) { send(work,onFailure,this::commit); }
    private void send(Work work,Runnable onFailure,java.util.function.Consumer<String> success) {
        Cloud.Job task=new Cloud.Job();
        job=task;
        refreshTools();
        new Thread(() -> {
            try {
                String result=work.run(task).trim();
                if(result.isEmpty() || result.equals("null")) throw new java.io.IOException();
                ui.post(() -> {
                    if(job!=task || !showing || privateField) return;
                    job=null;
                    draft=null;
                    render();
                    success.accept(result);
                });
            } catch(Exception e) {
                ui.post(() -> {
                    if(job!=task) return;
                    job=null;
                    render();
                    if(onFailure!=null) { onFailure.run(); return; }
                    notice(e instanceof Cloud.Status ? e.getMessage() : "请求失败，请检查网络、接口、模型和密钥");
                });
            }
        },"ink-request").start();
    }

    private InputConnection voiceEditor;
    private String provisional="";
    private int voiceAnchor=-1;
    private boolean voiceCleared;
    boolean editableSpeech(){return clip!=null && clip.live!=null && !clip.released;}
    boolean waitingVoice(){ return clip!=null && clip.released; }
    boolean cancellingVoice(){ return clip!=null && clip.cancelHint; }
    boolean activeSpaceSpeech(){ return clip!=null && clip.fromSpace && !clip.released && !clip.cancelled; }
    int[] voiceLanguages() {
        if(!prefs.contains("secret")) return new int[]{-1};
        int mask=prefs.getInt("speechLangs",3);
        return java.util.stream.IntStream.range(-1,Cloud.LANG.length-1)
            .filter(i->i<0 || (mask&(1<<i))!=0).toArray();
    }
    int voiceLanguage() {
        int saved=prefs.getInt("speechLang",-1);
        for(int id:voiceLanguages()) if(id==saved) return id;
        return -1;
    }
    void voiceLanguage(int id){prefs.edit().putInt("speechLang",id).apply();}
    void cancelHint(boolean cancel) {
        if(clip==null || clip.released) return;
        clip.cancelHint=cancel;
        if(board!=null) board.audio(0,cancel?"松开取消":"上滑取消");
    }
    boolean startingSpaceSpeech() { return clip!=null && clip.fromSpace && !clip.ready; }
    boolean spaceSpeech() {
        return !numeric && !symbols && prefs.getBoolean("spaceSpeech",true) && canSpeak();
    }
    int speechDelay(long start,long lastLetter) {
        return SpaceHold.delay(prefs.getInt("holdMode",1),start,lastLetter);
    }
    void editSpeech(String insert) {
        if(clip==null) {
            if(insert==null) key("delete"); else insert(insert);
            return;
        }
        if(clip.live==null || clip.released || voiceEditor==null || privateField ||
                voiceEditor!=getCurrentInputConnection() || cursor!=selectionEnd) return;
        String changed=clip.edits.edit(insert);
        if(!changed.equals(provisional) && voiceEditor.setComposingText(changed,1)) {
            if(provisional.isEmpty() && !changed.isEmpty() && cursor>=0) voiceAnchor=cursor;
            voiceCleared=changed.isEmpty();
            provisional=changed;
        }
    }
    private void clearSpeech() {
        if(!provisional.isEmpty() && voiceEditor!=null && voiceEditor==getCurrentInputConnection()) {
            voiceEditor.setComposingText("",1);
            voiceEditor.finishComposingText();
        }
        voiceEditor=null;
        provisional="";
        voiceAnchor=-1;
        voiceCleared=false;
    }
    void cancelVoice(){ stopTools(); render(); }
    boolean beginSpaceSpeech() {
        voice(true,false,true);
        return clip!=null && clip.fromSpace;
    }
    void voice(boolean down,boolean cancel) { voice(down,cancel,false); }
    private void voice(boolean down,boolean cancel,boolean fromSpace) {
        if(!down) {
            if(clip==null) return;
            if(cancel) { cancelVoice(); return; }
            clip.released=true;
            refreshTools();
            return;
        }
        if(!canSpeak()) return;
        if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=0) {
            startActivity(new android.content.Intent(this,Microphone.class)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        }
        Microphone.Clip recording=new Microphone.Clip();
        clip=recording;
        recording.language=voiceLanguage();
        voiceEditor=getCurrentInputConnection();
        voiceAnchor=cursor==selectionEnd ? cursor : -1;
        voiceCleared=false;
        boundary();
        recording.fromSpace=fromSpace;
        if(prefs.getInt("speech",0)!=0) {
            LiveSpeech stream=new LiveSpeech(prefs,text->ui.post(()->{
                if(clip!=recording || recording.cancelled || privateField || !showing ||
                        voiceEditor==null || voiceEditor!=getCurrentInputConnection() ||
                        text.equals(provisional) || text.length()>8000) return;
                if(provisional.isEmpty() && cursor!=selectionEnd) return;
                String changed=recording.edits.revise(text);
                if(!changed.equals(provisional) && voiceEditor.setComposingText(changed,1)) {
                    if(provisional.isEmpty() && !changed.isEmpty() && cursor>=0) voiceAnchor=cursor;
                    voiceCleared=changed.isEmpty();
                    provisional=changed;
                }
            }));
            recording.live=stream;
        }
        capture(recording);
        if(recording.live!=null) recording.live.start();
        refreshTools();
    }
    private void retrySpeech(byte[] pcm,String partial,int lang) {
        if(!showing || privateField || board==null || !board.isAttachedToWindow()) return;
        android.app.AlertDialog.Builder prompt=new android.app.AlertDialog.Builder(this)
            .setTitle("听写未完成")
            .setMessage(partial.isEmpty()?"可以重试这次录音，无需重新说。":"仅收到部分文字，可能缺少后半句。\n"+partial)
            .setPositiveButton("重试录音",(d,i)->{
                if(!canSpeak()) return;
                Microphone.Clip retry=new Microphone.Clip();
                retry.released=true;
                clip=retry;
                voiceEditor=getCurrentInputConnection();
                if(prefs.getInt("speech",0)!=0) retry.live=new LiveSpeech(prefs,t->{});
                refreshTools();
                new Thread(()->recognize(retry,pcm,lang,true),"ink-retry").start();
            }).setNegativeButton("放弃",null);
        if(!partial.isEmpty()) prompt.setNeutralButton("保留文字",(d,i)->{ if(canSpeak()) commit(partial); });
        recovery=prompt.create();
        recovery.setOnDismissListener(d->{ if(recovery==d) recovery=null; });
        Starter.show(recovery,board);
    }
    private void translateSpeech(String text,int lang) {
        send(task->task.translate(prefs,text,lang),()->{
            if(!showing || privateField) return;
            if(board!=null) board.closePanel();
            draft=text;
            language=lang;
            render();
            notice("翻译失败，已保留听写草稿");
        });
    }
    private void recognize(Microphone.Clip recording,byte[] pcm,int lang,boolean retry) {
        if(recording.cancelled) return;
        try {
            String text=recording.live==null?null:retry?recording.live.replay(pcm):recording.live.finish(pcm);
            ui.post(()->{
                if(clip!=recording || privateField || !showing || recording.cancelled) return;
                clip=null;
                if(text==null) {
                    voiceEditor=null;
                    send(task->task.transcribe(prefs,pcm),()->retrySpeech(pcm,"",lang),
                        t->{if(lang<0) commit(t); else translateSpeech(t,lang);});
                } else if(lang<0) {
                    String chosen=recording.edits.revise(text);
                    if(chosen.isEmpty()) clearSpeech();
                    else if(voiceEditor==getCurrentInputConnection()) commit(chosen);
                    voiceEditor=null;
                    provisional="";
                    render();
                } else {
                    clearSpeech();
                    String chosen=recording.edits.revise(text);
                    if(!chosen.isEmpty()) translateSpeech(chosen,lang); else render();
                }
            });
        } catch(Exception e) {
            ui.post(()->{
                if(clip!=recording || recording.cancelled) return;
                clip=null;
                String partial=provisional;
                clearSpeech();
                render();
                retrySpeech(pcm,partial,lang);
            });
        }
    }
    // One microphone owner even when two presses overlap during hardware startup.
    private final java.util.concurrent.ExecutorService microphone=
        java.util.concurrent.Executors.newSingleThreadExecutor(r->new Thread(r,"ink-mic"));
    private void capture(Microphone.Clip recording) {
        microphone.execute(()->{
            try {
                byte[] pcm=recording.capture(this,volume->ui.post(()->{
                    if(clip!=recording || board==null) return;
                    // First meter update follows the first valid PCM block.
                    if(recording.fromSpace && !recording.ready && !recording.released && !recording.cancelled) {
                        recording.ready=true;
                        tap(board,false);
                        if(!recording.cancelHint) board.audio(volume,"上滑取消");
                    }
                    board.audio(volume,null);
                }));
                if(recording.cancelled) return;
                ui.post(()->{if(clip==recording) refreshTools();});
                new Thread(()->recognize(recording,pcm,recording.language,false),"ink-final").start();
            } catch(Exception failure) {
                recording.cancel();
                ui.post(()->{
                    if(clip!=recording) return;
                    clip=null;
                    clearSpeech();
                    render();
                    notice(failure instanceof Microphone.RouteError ? "蓝牙通话占用麦克风，请断开通话音频后重试" : "未能完成听写，请检查麦克风或重试");
                });
            }
        });
    }

    @Override public void onCreate() {
        super.onCreate();
        new Thread(()->{
            try {
                Mixed.load(getAssets().open("en_mixed.tsv"));
                try(java.io.InputStream words=getAssets().open("en_words.tsv")) {
                    dictionary=new English(words,getAssets().open("en_shortcuts.tsv"));
                }
            } catch(java.io.IOException | IllegalArgumentException failure) {
                android.util.Log.w("Qingyan","English suggestions unavailable");
            }
        },"ink-english").start();
        clipboard=getSystemService(android.content.ClipboardManager.class);
        prefs=Cloud.prefs(this);
        pulse=new KeyPulse(this);
        reloadNeural();
        if(prefs.getBoolean("learn",true)) personal.load(prefs.getString("personal",""));
        prefs.registerOnSharedPreferenceChangeListener(settings);
        nine = getSharedPreferences("layout", MODE_PRIVATE).getBoolean("nine", false);
        session = Session.empty();
        DictionaryStore.attach(this, packs);
    }

    @Override public View onCreateInputView() {
        starter.dismiss();
        if (board != null) board.cancelPresses();
        if(clip!=null) stopTools();
        board = new Keyboard(this);
        rebuild();
        return board;
    }

    @Override public void onComputeInsets(Insets out) {
        super.onComputeInsets(out);
        if(board==null || !board.isShown()) return;
        // Reserve the same editor area even while the spelling controls are open.
        int top=out.visibleTopInsets;
        out.contentTopInsets=out.visibleTopInsets=top+(board.draftVisible()?0:board.previewHeight);
        out.touchableInsets=Insets.TOUCHABLE_INSETS_REGION;
        out.touchableRegion.set(0,board.showingPreview()?top:out.visibleTopInsets,
                board.getWidth(),top+board.getHeight()-board.bottomOverlap());
    }

    @Override public boolean onEvaluateFullscreenMode() { return false; }

    @Override public void onStartInput(EditorInfo info, boolean restarting) {
        super.onStartInput(info, restarting);
        starter.dismiss();
        // A new editor may already own the connection.
        voiceEditor=null;
        if(board!=null) board.closePanel();
        if(draft!=null) { pending.clear(); choices=new String[0]; freezeRanking(); }
        stopTools();
        boolean sameField = restarting && info.packageName != null && info.packageName.equals(previousPackage)
                && info.fieldId == previousField && info.inputType == previousType;
        final boolean wasPrivate=privateField;
        final int previousAction = action;
        boolean reuseKeys = sameField && previousField > 0 && !restricted &&
                !numeric && !symbols && !shifted;
        boolean keepBuffer = sameField && previousField > 0 && !restricted && cursor >= 0
                && cursor == info.initialSelStart && cursor == info.initialSelEnd
                && (inlineEditor == null || inlineEditor == getCurrentInputConnection());
        if(!keepBuffer) forgetInline();
        deleteSentAt = -1;
        previousField = info.fieldId;
        previousType = info.inputType;
        previousPackage = info.packageName;
        cursor = Math.min(info.initialSelStart, info.initialSelEnd);
        selectionEnd = Math.max(info.initialSelStart, info.initialSelEnd);
        acknowledgements.clear();
        int type = info.inputType & InputType.TYPE_MASK_CLASS;
        int variant = info.inputType & InputType.TYPE_MASK_VARIATION;
        digitsOnly = type == InputType.TYPE_CLASS_NUMBER || type == InputType.TYPE_CLASS_PHONE
                || type == InputType.TYPE_CLASS_DATETIME;
        restricted = type == InputType.TYPE_NULL || digitsOnly
                || variant == InputType.TYPE_TEXT_VARIATION_PASSWORD
                || variant == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                || variant == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD;
        privateField = (restricted && !digitsOnly) ||
                (type==InputType.TYPE_CLASS_NUMBER && variant==InputType.TYPE_NUMBER_VARIATION_PASSWORD)
                || (info.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)!=0;
        trackClipboard();
        if (!sameField || restricted) english = restricted || variant == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                || variant == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
                || variant == InputType.TYPE_TEXT_VARIATION_URI;
        capsLocked = shifted = symbols = false;
        shiftAt=0;
        numeric = digitsOnly;
        action = (info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
                ? EditorInfo.IME_ACTION_NONE : info.imeOptions & EditorInfo.IME_MASK_ACTION;
        switch (action) {
            case EditorInfo.IME_ACTION_SEARCH: enter = "搜索"; break;
            case EditorInfo.IME_ACTION_SEND: enter = "发送"; break;
            case EditorInfo.IME_ACTION_GO: enter = "前往"; break;
            case EditorInfo.IME_ACTION_NEXT: enter = "下一项"; break;
            case EditorInfo.IME_ACTION_PREVIOUS: enter = "上一项"; break;
            case EditorInfo.IME_ACTION_DONE: enter = "完成"; break;
            default: enter = "换行";
        }
        if(!keepBuffer || privateField) boundary();
        if(!keepBuffer || privateField!=wasPrivate) reset();
        // An input restart can arrive between DOWN and UP. Keep the same
        // printable keys in a known, unchanged editor. Never carry a delete
        // hold, a destructive control or any touch across a field switch.
        if (reuseKeys && previousAction == action && board != null) {
            board.cancelControls();
            render();
        } else rebuild();
    }

    private void expectCursor(int next) {
        if (next < 0) return;
        if (acknowledgements.size() == 32) acknowledgements.removeFirst();
        acknowledgements.addLast(next);
        cursor = selectionEnd = next;
    }

    @Override public void onUpdateSelection(int oldStart, int oldEnd, int start, int end,
                                             int composingStart, int composingEnd) {
        super.onUpdateSelection(oldStart, oldEnd, start, end, composingStart, composingEnd);
        boolean expectedVoiceMove = start==end && (
                (composingStart>=0 && end==composingEnd) ||
                (provisional.isEmpty() && (voiceCleared || (voiceAnchor>=0 && start==voiceAnchor)))
        );
        if(clip!=null && (oldStart!=start || oldEnd!=end) && !expectedVoiceMove) {
            // Do not overwrite a new selection after an external cursor move.
            if(voiceEditor!=null) voiceEditor.finishComposingText();
            provisional="";
            cancelVoice();
        }
        if(voiceCleared && start==end && composingStart<0) {
            voiceCleared=false;
            if(voiceAnchor<0) voiceAnchor=start;
        }
        boolean acknowledgedDelete = deleteSentAt >= 0 && start == end
                && start < Math.max(oldStart,oldEnd)
                && android.os.SystemClock.uptimeMillis() - deleteSentAt < 250;
        deleteSentAt = -1;
        if (start == end && acknowledgements.contains(start)) {
            while (acknowledgements.removeFirst() != start) { /* coalesced callbacks */ }
            return;
        }
        acknowledgements.clear();
        if(inlineEditor!=null && (start!=cursor || end!=selectionEnd || composingStart<0)) {
            if(acknowledgedDelete && composingStart<0 && hasPending()) {
                // Multi-unit delete (e.g. emoji) landed before our queued inline setComposingText.
                inlineStart=start;
                cursor=selectionEnd=start;
                expectCursor(start+inlineText.length());
                return;
            }
            // The editor took over the selection. Never delete or replace it.
            if(composingStart>=0 && inlineEditor==getCurrentInputConnection()) inlineEditor.finishComposingText();
            forgetInline();
            if(hasPending()) reset();
        }
        if(start!=cursor || end!=selectionEnd) {
            if(draft!=null) cancelTranslation();
            else if(job!=null && !acknowledgedDelete) { job.cancel(); job=null; }
            if(!acknowledgedDelete) boundary();
            refreshTools();
        }
        cursor = Math.min(start,end);
        selectionEnd = Math.max(start,end);
        if (!acknowledgedDelete && pending.length() > 0 && (oldStart != start || oldEnd != end)) reset();
    }

    @Override public void onWindowHidden() {
        clearEnglish();
        hideTools();
        if (board != null) board.cancelPresses();
        super.onWindowHidden();
    }

    @Override public void onFinishInputView(boolean finishing) {
        hideTools();
        if (board != null) board.cancelPresses();
        reset();
        super.onFinishInputView(finishing);
    }

    @Override public void onFinishInput() {
        hideTools();
        if (board != null) board.cancelPresses();
        reset();
        super.onFinishInput();
    }

    @Override public void onDestroy() {
        hideTools();
        if (board != null) board.cancelPresses();
        board = null;
        microphone.shutdownNow();
        prefs.unregisterOnSharedPreferenceChangeListener(settings);
        super.onDestroy();
        clips.clear();
        DictionaryStore.detach(packs);
        if (staged != null) { retire(staged); staged = null; }
        freezeRanking();
        Session old = session;
        session = Session.empty();
        retire(old);
        scorer.shutdown();
        ranker.shutdown();
    }

    private InputConnection inlineEditor;
    private String inlineText="";
    private int inlineStart;
    private void forgetInline() {
        inlineEditor=null;
        inlineText="";
    }
    private void syncInline() {
        boolean enabled=hasPending() && plainField() && prefs.getBoolean("inline",false);
        if(!enabled && inlineEditor==null) return;
        InputConnection editor=getCurrentInputConnection();
        if(editor==null || (inlineEditor!=null && editor!=inlineEditor)) { forgetInline(); return; }
        String text="";
        if(enabled) {
            String tail=pending.tail();
            // Only show the typed part of a T9 reading, never predict untyped keys.
            if(nine && !tail.isEmpty() && choices.length>=2 && !choices[1].isEmpty()
                    && tail.indexOf(39)<0) {
                String spelling=choices[1].replace("'","");
                if(spelling.length()>=tail.length()) tail=spelling.substring(0,tail.length());
            }
            text=pending.fixed()+tail;
        }
        if(text.equals(inlineText)) return;
        if(inlineEditor==null) inlineStart=cursor;
        if(!editor.setComposingText(text,1)) { forgetInline(); return; }
        expectCursor(inlineStart+text.length());
        if(text.isEmpty()) {
            editor.finishComposingText();
            forgetInline();
        } else {
            inlineEditor=editor;
            inlineText=text;
        }
    }

    private void reset() {
        pending.clear();
        update();
    }

    void rebuild() {
        if (board == null) return;
        board.layout(nine, english, numeric, symbols, shifted, digitsOnly, restricted, enter);
        render();
    }

    void render() {
        if (board != null) board.show(nine, english, restricted, pending.tail(), choices);
        refreshTools();
    }

    String[] variants(boolean digits, String py) { return Revision.variants(session,digits,py); }

    private char edge;
    void edge(char key) { edge=key; }
    private String[] repair;
    private String[] mixed(String[] items) {
        if(restricted || english || !pending.fixed().isEmpty() || !pending.canSegment()) return items;
        String raw=pending.tail();
        if(!nine) items=Mixed.add(raw,items);
        if(!readings.locked()) {
            if(repair!=null && items.length>=2 && !items[0].equals(repair[0])) {
                int i=2;
                while(i<items.length && !items[i].equals(repair[0])) i+=2;
                if(i!=2 || items.length==2) {
                    String[] merged=java.util.Arrays.copyOf(items,Math.min(32,items.length+(i==items.length?2:0)));
                    System.arraycopy(items,2,merged,4,Math.min(i,merged.length-2)-2);
                    merged[2]=repair[0]; merged[3]=repair[1];
                    items=merged;
                }
            } else if(items.length==0 && repair!=null) items=repair;
        }
        return !readings.locked() && learning()?personal.promote(raw,items):items;
    }

    private void update() {
        freezeRanking();
        // Never invalidate the user's partial spelling, pinned reading or page.
        if (staged != null && (!loaded || !hasPending())) {
            retire(session);
            session = staged;
            staged = null;
            loaded = session.size() > 0;
        }
        String[] direct=pending.update(nine,session);
        improve();
        repair=null;
        if(!readings.locked() && !english && !restricted && pending.canSegment() && pending.fixed().isEmpty()
                && !pending.moving() && pending.length()>=4) {
            String raw=pending.all(),hints=pending.hints();
            if(raw.length()<=16)
                repair=session.alternative(raw,hints,prefs.getBoolean("fuzzy",false));
            if(repair==null && raw.length()>=7)
                repair=Revision.tailRepair(session,nine,raw,hints,direct);
        }
        choices=mixed(direct);
        syncInline();
        if(waiting==null) consider(direct);
        render();
    }

    void revise(int position, String letter, String reading) {
        pending.replace(nine, choices, position, letter, reading);
        update();
    }

    Session.Page segments(int offset,String sound) { return pending.page(session,offset,sound); }
    boolean available() { return loaded; }
    void segment(Session.Page page,int index) {
        if(!pending.valid(page,index)) return;
        if(pending.lock(page,index)) update();
        else choose(page.word(index));
    }

    String[] nextSounds() { return session.nextSyllables(); }
    void vertical(boolean up) {
        if(toolsAllowed()) sendDownUpKeyEvents(up?KeyEvent.KEYCODE_DPAD_UP:KeyEvent.KEYCODE_DPAD_DOWN);
    }
    String[] sounds() { return session.nextSyllables(true); }
    void selectReading(int index) {
        readings.select(index);
        update();
    }

    private void commit(String text) {
        boundary();
        write(text);
        refreshTools();
    }
    private boolean write(String text) {
        if(draft!=null) {
            draft+=text;
            draftChanged();
            return false;
        }
        InputConnection c = getCurrentInputConnection();
        if (c != null && !text.isEmpty()) {
            if (cursor >= 0 && provisional.isEmpty()) expectCursor(cursor + text.length());
            if (!c.commitText(text, 1)) {
                acknowledgements.clear();
                cursor = selectionEnd = -1;
                return false;
            }
            return true;
        }
        return false;
    }

    private void sendChoice(String value,boolean explicit) {
        String keys=pending.all(),last=previousPick;
        boolean eligible=plainField() && HAN.matcher(value).matches();
        // commitText replaces the composing span in one edit.
        if(inlineEditor!=null) {
            if(inlineEditor==getCurrentInputConnection()) cursor=selectionEnd=inlineStart;
            forgetInline();
        }
        boundary();
        reset();
        if(write(value) && eligible) {
            previousTail=value.substring(Math.max(0,value.length()-4));
            if(explicit && learning() && personal.select(keys,value,last)) {
                previousPick=value;
                persist();
            }
        }
        refreshTools();
    }

    private void finish(boolean raw) {
        if (pending.length() == 0) return;
        String value = raw ? pending.all() : pending.fixed() + (choices.length==0 ? pending.tail() : choices[0]);
        sendChoice(value,false);
    }

    void choose(String text) {
        if (pending.length() == 0) return;
        String full=pending.fixed()+text;
        sendChoice(full,true);
    }

    void moveCursor(int step) {
        if(step==0 || restricted) return;
        boundary(); refreshTools();
        if(hasPending()) {
            if(pending.move(step)) {
                freezeRanking();
                render();
            }
            return;
        }
        if(draft!=null || job!=null) return;
        int direction=step<0 ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT;
        for(int i=0;i<Math.min(Math.abs(step),12);i++) sendDownUpKeyEvents(direction);
    }
    boolean hasPending() { return pending.length() > 0; }

    boolean repeatDelete() {
        // When a slow editor hasn't acknowledged the previous deletion, do not
        // queue another. An explicit tap is never throttled.
        if (pending.length() == 0 && deleteSentAt >= 0
                && android.os.SystemClock.uptimeMillis() - deleteSentAt < 190) return false;
        if (getCurrentInputConnection() == null) return false;
        key("delete");
        return true;
    }

    void key(String name) {
        InputConnection c = getCurrentInputConnection();
        if (c == null) return;
        if(draft!=null) {
            if(job!=null && name.equals("enter")) return;
            cancelTranslation();
        }
        if(job!=null || clip!=null) {
            if(name.equals("delete")) { stopTools(); render(); }
            return;
        }
        if(!prefix.isEmpty() && !name.equals("shift") && !name.equals("delete") &&
                (name.length()!=1 || name.charAt(0)<'a' || name.charAt(0)>'z')) {
            clearEnglish(); refreshTools();
        }
        switch (name) {
            case "picker":
                getSystemService(InputMethodManager.class).showInputMethodPicker();
                return;
            case "qwerty":
            case "nine":
            case "mode":
                if (restricted || pending.length() > 0) return;
                nine = name.equals("mode") ? !nine : name.equals("nine");
                getSharedPreferences("layout", MODE_PRIVATE).edit().putBoolean("nine", nine).apply();
                english = numeric = symbols = capsLocked = shifted = false;
                rebuild();
                return;
            case "delete":
                if (pending.length() > 0) {
                    pending.erase();
                    update();
                } else {
                    if(draft!=null) {
                        if(!draft.isEmpty()) draft=draft.substring(0,draft.offsetByCodePoints(draft.length(),-1));
                        draftChanged();
                        return;
                    }
                    if(learning() && personal.undo()) persist();
                    String typed=prefix;
                    boundary();
                    if(english && toolsAllowed() && !typed.isEmpty() && cursor==selectionEnd && cursor>0)
                        updateEnglish(typed.substring(0,typed.length()-1));
                    refreshTools();
                    if (cursor >= 0 && selectionEnd > cursor) expectCursor(cursor);
                    else if (cursor > 0) expectCursor(cursor - 1);
                    deleteSentAt = android.os.SystemClock.uptimeMillis();
                    sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
                }
                return;
            case "newline":
                if(pending.length()>0) reset();
                else commit("\n");
                return;
            case "cancel": reset(); return;
            case "break":
                if (pending.append((char)39)) update();
                return;
            case "space":
                if (pending.length() > 0) { acceptReady(); finish(false); }
                else commit(" ");
                return;
            case "enter":
                if(draft!=null) { tool("translate"); return; }
                if (pending.length() > 0) {
                    if(nine) acceptReady();
                    finish(!nine);
                } else if (action == EditorInfo.IME_ACTION_NONE || action == EditorInfo.IME_ACTION_UNSPECIFIED
                        || !c.performEditorAction(action)) {
                    if (cursor >= 0) expectCursor(cursor + 1);
                    sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER);
                }
                return;
            case "lang":
                if (restricted) return;
                finish(true);
                english = !english;
                numeric = symbols = capsLocked = shifted = false;
                rebuild();
                return;
            case "shift":
                long now=android.os.SystemClock.uptimeMillis();
                if(english && shifted && !capsLocked && now-shiftAt<=android.view.ViewConfiguration.getDoubleTapTimeout())
                    capsLocked=true;
                else { shifted=!shifted; capsLocked=false; }
                shiftAt=now;
                board.setCaps(shifted,english);
                return;
            case "num":
            case "sym":
            case "back":
                finish(false);
                numeric = name.equals("num");
                symbols = name.equals("sym");
                if(symbols) board.group=english?2:0;
                capsLocked = shifted = false;
                rebuild();
                return;
            default:
                if(name.startsWith("literal:")) {
                    finish(false);
                    commit(name.substring(8));
                    return;
                }
                if (nine && pending.length()>0 && name.equals("1")) {
                    key("break");
                    return;
                }
                char ch = name.charAt(0);
                if (!numeric && !symbols && !english && !shifted && name.length() == 1 &&
                    (nine ? ch >= '2' && ch <= '9' : ch >= 'a' && ch <= 'z')) {
                    if(!hasPending()) {
                        personal.forgetUndo();
                        pending.seed(plainField() && session.hasModel()?previousTail:"");
                    }
                    if(pending.append(ch,edge)) update();
                    else board.limitReached();
                } else {
                    finish(false);
                    String value=shifted ? name.toUpperCase(java.util.Locale.ROOT) : name;
                    if(english && !numeric && !symbols && name.length()==1 && ch>='a' && ch<='z') letter(value);
                    else commit(value);
                    if (shifted && !capsLocked) { shifted = false; board.setCaps(false,english); }
                }
        }
    }
}
