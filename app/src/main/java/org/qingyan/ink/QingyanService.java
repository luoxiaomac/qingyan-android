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
    // A continuation scan must not queue ahead of a time-sensitive neural rerank.
    private final java.util.concurrent.ExecutorService associationsWorker =
            java.util.concurrent.Executors.newSingleThreadExecutor();
    private volatile Neural neural;
    private volatile int generation;
    private boolean scoring;
    // Invalidate pending callbacks immediately. Wipe on the same FIFO as
    // inference so an in-flight write cannot repopulate a cleared window.
    private void clearNeuralContext() {
        generation++;
        Neural old=neural;
        if(old!=null && !scorer.isShutdown()) scorer.execute(old::clearWindows);
    }
    private void reloadNeural() {
        clearNeuralContext();
        freezeRanking();
        neural=null;
        if(prefs.getBoolean("neural",false)) scorer.execute(()->{
            Neural next=Neural.load(this);
            if(prefs.getBoolean("neural",false)) {
                neural=next;
                if(next!=null) ui.post(this::warmContext);
            }
        });
    }
    void freezeRanking() { waiting=null; generation++; }
    private void consider(String[] pairs,int[] scores,boolean hasGram) {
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
            boolean digits=nine, reuse=learning();
            String raw=pending.tail(),previous=localTail();
            scoring=true;
            scorer.execute(()->{
                String[] result=pairs;
                try {
                    if(generation==ticket) {
                        long began=System.nanoTime();
                        result=network.rerank(pairs,scores,previous,raw,digits,hasGram,reuse);
                        android.util.Log.i("QingyanRank", "us=" + ((System.nanoTime()-began)/1000) + " keys=" + raw.length());
                    }
                } finally {
                    String[] finalResult=result;
                    ui.post(()->{
                        scoring=false;
                        if(finalResult==pairs || ticket!=generation || network!=neural || !plainField() ||
                                board==null || android.os.SystemClock.uptimeMillis()-start>180) return;
                        choices=mixed(pending.refine(finalResult));
                        if(nine) syncInline();
                        render();
                    });
                }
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
        if(result!=null) {
            if(request.corrected!=null) { repair=request.corrected; repairMargin=request.margin; }
            choices=mixed(pending.refine(result));
        }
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
        String[] alternate=repair;
        ranker.execute(() -> {
            if(waiting!=request) return;
            String[] result=source.rank(request);
            if(waiting!=request || result==null) return;
            source.rankRepair(request,alternate);
            if(waiting!=request || (result.length==0 && request.corrected==null)) return;
            request.completed=result;
            ui.post(() -> {
                if(waiting!=request || source!=session || board==null) return;
                waiting=null;
                if(request.corrected!=null) { repair=request.corrected; repairMargin=request.margin; }
                String[] improved=mixed(pending.refine(result));
                consider(result,request.scores,true);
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
        if(!hasPending()) warmContext();
    };
    final Composition pending = new Composition();
    final Readings readings = pending.readings;
    Keyboard board;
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
    final Clips clips=new Clips();
    private final ClipboardController clipState=new ClipboardController(ui,clips,this::refreshTools);
    private final SpeechController speech=new SpeechController(this,ui);
    boolean historyEnabled() { return clipState.historyEnabled(); }
    boolean isPrivate() { return privateField; }
    boolean isShowing() { return showing; }
    int cursorPos() { return cursor; }
    boolean cursorCollapsed() { return cursor==selectionEnd; }
    boolean cursorAt(int pos) { return cursor==pos && selectionEnd==pos; }
    void trackCursor(int next) { expectCursor(next); }
    void resetBoundary() { boundary(); }
    String writeText(String text) { return write(text,0); }
    void commitDirect(String text) { commit(text); }
    void openDraft(String text,int lang) {
        if(board!=null) board.closePanel();
        draft=text;
        language=lang;
        render();
    }
    private KeyPulse pulse;
    private KeySound keySound;
    void tap(View key,boolean tick) {
        pulse.play(key,KeyPulse.level(prefs),tick,false);
        if(!tick && keySound!=null) keySound.play(prefs.getInt("keySound",0));
    }
    void keyDown(View key,boolean rapid) {
        pulse.play(key,KeyPulse.level(prefs),false,rapid);
        if(keySound!=null) keySound.play(prefs.getInt("keySound",0));
    }
    int oneHandMode() {
        int v=prefs.getInt("oneHand",0);
        return v>=0 && v<=2 ? v : 0;
    }
    void setOneHand(int mode) {
        int m=mode>=0 && mode<=2 ? mode : 0;
        prefs.edit().putInt("oneHand",m).apply();
    }
    void cycleOneHand() {
        int cur=oneHandMode();
        setOneHand(cur==0 ? 2 : (cur==2 ? 1 : 0));
    }
    void flipOneHand() {
        int cur=oneHandMode();
        setOneHand(cur==1 ? 2 : 1);
    }
    boolean motion() { return prefs.getBoolean("motion",true); }
    boolean previewKeys() { return !privateField && prefs.getBoolean("bubble",true); }
    String[] recentEmojis() { return loadRecent("recentEmojis"); }
    String[] recentSymbols() { return loadRecent("recentSymbols"); }
    void recordRecentEmoji(String emoji) { recordRecent("recentEmojis",emoji,16); }
    void recordRecentSymbol(String sym) { recordRecent("recentSymbols",sym,20); }
    private String[] loadRecent(String key) {
        if(privateField || !prefs.getBoolean("learn",true)) return NONE;
        String raw=prefs.getString(key,"");
        if(raw==null || raw.isEmpty()) return new String[0];
        String[] parts=raw.split("\u001f");
        java.util.ArrayList<String> out=new java.util.ArrayList<>(parts.length);
        for(String s:parts) if(s!=null && !s.isEmpty()) out.add(s);
        return out.toArray(new String[0]);
    }
    private void recordRecent(String key,String item,int limit) {
        if(privateField || !prefs.getBoolean("learn",true) || item==null || item.isEmpty() || item.indexOf('\u001f')>=0) return;
        java.util.ArrayList<String> list=new java.util.ArrayList<>(limit);
        list.add(item);
        for(String prev:loadRecent(key)) {
            if(!item.equals(prev) && list.size()<limit) list.add(prev);
        }
        StringBuilder sb=new StringBuilder();
        for(int i=0;i<list.size();i++) {
            if(i>0) sb.append('\u001f');
            sb.append(list.get(i));
        }
        prefs.edit().putString(key,sb.toString()).apply();
    }
    boolean canSpeak() {
        return showing && !privateField && !restricted && draft==null && job==null &&
                !speech.active() && !hasPending() && OfflineVoice.configured(prefs);
    }
    boolean toolsAllowed() { return !privateField && layoutAllowed(); }
    boolean layoutAllowed() {
        return showing && !restricted && draft==null && job==null && !speech.active() && !hasPending();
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
    private Personal personal;
    private String previousPick="",previousTail="";
    // Never block a key event on editor IPC. A snapshot can seed the next
    // composition only while both the editor and the caret are unchanged.
    private final java.util.concurrent.ExecutorService reader=
            java.util.concurrent.Executors.newSingleThreadExecutor();
    private volatile int contextTicket;
    private String cursorTail;
    private boolean canReadContext() {
        if(!plainField() || cursor<=0 || hasPending() || inlineEditor!=null ||
                !prefs.getBoolean("cursorContext",true) ||
                (!session.hasModel() && neural==null && !(learning() && personal.hasPairs()))) return false;
        EditorInfo info=getCurrentInputEditorInfo();
        if(info==null || (info.inputType & InputType.TYPE_MASK_CLASS)!=InputType.TYPE_CLASS_TEXT) return false;
        int v=info.inputType & InputType.TYPE_MASK_VARIATION;
        return v==InputType.TYPE_TEXT_VARIATION_NORMAL || v==InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE ||
                v==InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE || v==InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT;
    }
    private void warmContext() {
        if(!canReadContext()) return;
        InputConnection editor=getCurrentInputConnection();
        if(editor==null || reader.isShutdown()) return;
        int ticket=++contextTicket, end=cursor;
        reader.execute(()->{
            if(ticket!=contextTicket) return;
            String suffix;
            try { suffix=Session.tail(editor.getTextBeforeCursor(Math.min(4,end),0)); }
            catch(RuntimeException ignored) { return; }
            ui.post(()->{
                if(ticket==contextTicket && end==cursor && editor==getCurrentInputConnection() &&
                        canReadContext()) cursorTail=suffix;
            });
        });
    }
    private String localTail() { return cursorTail==null?previousTail:cursorTail; }
    // First key after a caret jump cannot wait for the background reader.
    // A four-character snapshot is bounded and stays inside the IME process.
    private void ensureCursorTail() {
        if(cursorTail!=null || !canReadContext()) return;
        InputConnection editor=getCurrentInputConnection();
        if(editor==null || cursor<=0) return;
        try { cursorTail=Session.tail(editor.getTextBeforeCursor(Math.min(4,cursor),0)); }
        catch(RuntimeException ignored) {}
    }
    private boolean plainField() {
        return showing && !privateField && !restricted && !english && !numeric && !symbols &&
            draft==null && job==null && !speech.active() && cursor>=0 && cursor==selectionEnd;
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
        if(write(text,0)!=null && toolsAllowed() && cursor>0 && cursor==selectionEnd && prior.length()<40) {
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
            EditorInfo info=getCurrentInputEditorInfo();
            int kind=info==null ? -1 : info.inputType & InputType.TYPE_MASK_VARIATION;
            if(!privateField && prefs.getBoolean("englishSpace",true) &&
                    (kind==InputType.TYPE_TEXT_VARIATION_NORMAL || kind==InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE ||
                     kind==InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE || kind==InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT))
                word=English.completion(word,true,c.getTextAfterCursor(1,0));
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

    private char pairedOpen, pairedClose;
    private void boundary() {
        speech.dropReceipt();
        clearCalc();
        clearSelectionTools();
        clearEnglish();
        pairedOpen=pairedClose=0;
        clearNeuralContext();
        contextTicket++;
        previousPick=previousTail="";
        recentCommitted="";
        clearReselect();
        lastEngSpaceAt=0;
        assocTicket++;
        assocWords=NONE;
        cursorTail=null;
        personal.forgetUndo();
    }
    private String recentCommitted="";
    private String[] assocWords=NONE;
    String[] associations() {
        if(hasPending() || restricted || privateField || !prefs.getBoolean("wordAssoc",true)) return NONE;
        return assocWords;
    }
    void acceptAssociation(String text) {
        if(text==null || text.isEmpty() || hasPending() || restricted || privateField) return;
        for(String w:associations()) {
            if(!text.equals(w)) continue;
            // Emoji / emoticon ends the association chain cleanly; Chinese words chain continuously.
            if(!HAN.matcher(text).matches()) { commit(text); return; }
            String prior=localTail(), recent=recentCommitted;
            boundary();
            if(write(text,0)!=null) {
                previousPick=text;
                previousTail=Session.tail(text);
                if(prefs.getBoolean("cursorContext",true))
                    cursorTail=text.length()>=4?previousTail:Session.tail(prior+text);
                String joined=recent+text;
                recentCommitted=joined.substring(Math.max(0,joined.length()-10));
                refreshAssociations();
                refreshTools();
            } else {
                boundary();
                refreshTools();
            }
            return;
        }
    }
    void dismissAssociation() {
        assocTicket++;
        if(assocWords.length==0) return;
        assocWords=NONE;
        refreshTools();
    }
    private volatile int assocTicket;
    private void refreshAssociations() {
        int ticket = ++assocTicket;
        if(hasPending() || restricted || privateField || !prefs.getBoolean("wordAssoc",true)) {
            assocWords=NONE;
            return;
        }
        String tail=localTail();
        if(tail==null || tail.isEmpty()) { assocWords=NONE; return; }
        final String learned=NextWord.learned(personal,learning(),previousPick);
        // Instant synchronous fast path when no .gram; run .gram trie scan off UI thread!
        if(!session.hasModel()) {
            assocWords=NextWord.suggest(null,learned,previousPick,tail,recentCommitted,
                    prefs.getBoolean("emojiSuggest",true),prefs.getBoolean("emoticonSuggest",true));
            return;
        }
        final Session curSession=session;
        final String prev=previousPick, recent=recentCommitted;
        final boolean emj=prefs.getBoolean("emojiSuggest",true), emo=prefs.getBoolean("emoticonSuggest",true);
        // Show local reactions immediately. A cold grammar scan may only extend the row.
        assocWords=NextWord.suggest(null,learned,prev,tail,recent,emj,emo);
        associationsWorker.execute(()->{
            if(ticket!=assocTicket) return;
            String[] res=NextWord.suggest(curSession,learned,prev,tail,recent,emj,emo);
            ui.post(()->{
                if(ticket!=assocTicket || hasPending() || restricted || privateField) return;
                if(java.util.Arrays.equals(assocWords,res)) return;
                assocWords=res;
                refreshTools();
            });
        });
    }
    String prediction() {
        if(hasPending() || restricted || privateField || prefs.getBoolean("wordAssoc",true)) return "";
        // Learned continuations belong only to the dismissible association strip.
        String tail=!previousPick.isEmpty()?previousPick:previousTail;
        return EmojiSuggest.afterCommit(tail,
                prefs.getBoolean("emojiSuggest",true),
                prefs.getBoolean("emoticonSuggest",true));
    }
    void acceptPrediction(String text) {
        if(!text.isEmpty() && prediction().equals(text)) commit(text);
    }
    private void persist() { LearningStore.changed(); }

    private final Runnable refreshAppearance=()->{ if(board!=null) setInputView(onCreateInputView()); };
    private org.json.JSONObject phrases;
    private void loadPhrases() {
        try { phrases=new org.json.JSONObject(prefs.getString("phrases","{}")); }
        catch(Exception ignored) { phrases=null; }
    }
    private final TouchCalibrator touchBias=new TouchCalibrator();
    private android.content.SharedPreferences prefs;
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener settings=(p,k) -> {
        if("inline".equals(k)) syncInline();
        if("cursorContext".equals(k)) {
            boundary();
            if(hasPending()) { pending.clearSeed(); update(); }
            else warmContext();
        }
        if("wordAssoc".equals(k) || "emojiSuggest".equals(k) || "emoticonSuggest".equals(k)) dismissAssociation();
        if("spaceSpeech".equals(k)) refreshTools();
        if(("toolbar".equals(k) || "toolbarV2".equals(k) || "layoutShortcutSet".equals(k)) && board!=null) { board.readToolbar(); refreshTools(); }
        if("nine".equals(k)) {
            boolean want=prefs.getBoolean("nine",false);
            if(want!=nine) {
                nine=want;
                getSharedPreferences("layout",MODE_PRIVATE).edit().putBoolean("nine",nine).apply();
                if(hasPending()) reset();
                if(board!=null) rebuild();
            }
        }
        if("neural".equals(k)) reloadNeural();
        if("personalEdit".equals(k)) {
            // Invalidate stale predictions without losing the editor's context.
            dismissAssociation();
            if(board!=null) update();
        }
        if("learn".equals(k) || "personalClear".equals(k)) {
            boundary();
            if(!p.getBoolean("learn",true)) personal.clearTrials();
            touchBias.load(p.getBoolean("learn",true)?p.getString("touchBias",""):"");
            if(board!=null) update();
        }
        if("phrases".equals(k)) loadPhrases();
        if("ninePunctuation".equals(k) && board!=null) board.reloadNineRail();
        if(("theme".equals(k) || "height".equals(k) || "palette".equals(k) || "candidateSize".equals(k) || "keyFontSize".equals(k)) && board!=null) {
            ui.removeCallbacks(refreshAppearance);
            ui.post(refreshAppearance);
        }
        if("codes".equals(k) || "clips".equals(k) || "smartClip".equals(k) || "aiReply".equals(k)) {
            clipState.onSettingsChanged();
            if(!historyEnabled() && board!=null) board.closePanel();
            clipState.track(showing,privateField);
        }
        if("oneHand".equals(k) && board!=null) board.applyOneHand(oneHandMode());
        if("splitFold".equals(k) && board!=null) rebuild();
        if("keySound".equals(k) && keySound!=null) keySound.configure(p.getInt("keySound",0));
        if("secret".equals(k) || "voiceSecret".equals(k) || OfflineVoice.KEY.equals(k)) {
            if(this.draft!=null) pending.clear();
            stopTools();
            speech.releaseIdleModel();
            clipState.onSettingsChanged();
            clipState.track(showing,privateField);
            update();
        }
    };
    private int lastScreenWidthDp = -1;
    @Override public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (board != null && newConfig != null && newConfig.screenWidthDp != lastScreenWidthDp) {
            lastScreenWidthDp = newConfig.screenWidthDp;
            rebuild();
        }
    }
    private final Runnable warmOfflineOnShow = () -> {
        if(showing && toolsAllowed() && !restricted && OfflineVoice.enabled(prefs)
                && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==0)
            speech.prepareOfflinePanel();
    };
    @Override public void onStartInputView(EditorInfo info,boolean restarting) {
        super.onStartInputView(info,restarting);
        lastScreenWidthDp = getResources().getConfiguration().screenWidthDp;
        showing=true;
        ui.removeCallbacks(warmOfflineOnShow);
        if(!privateField && !restricted && OfflineVoice.enabled(prefs))
            ui.postDelayed(warmOfflineOnShow,500);
        warmContext();
        clipState.track(showing,privateField);
        if(PackSources.hasDictionary() && board!=null && !privateField && !prefs.getBoolean("offered",false)) board.post(() -> {
            if(showing && board!=null && !privateField) starter.keyboard(this,board);
        });
    }
    private final DeleteDrag deleteDrag=new DeleteDrag(ui);

    boolean previewDelete(int steps) {
        if(!toolsAllowed() || numeric || symbols || (!english && nine)) return false;
        if(!deleteDrag.active() && cursor!=selectionEnd) return false;
        return deleteDrag.preview(getCurrentInputConnection(),cursor,steps);
    }
    void endDelete(boolean commit) {
        int at=deleteDrag.finish(getCurrentInputConnection(),commit && toolsAllowed());
        if(at>=0) {
            boundary();
            expectCursor(at);
            warmContext();
            refreshTools();
        }
    }
    boolean canUndoDrag() {
        return toolsAllowed() && cursor==selectionEnd && deleteDrag.canUndo(getCurrentInputConnection(),cursor);
    }
    void undoDrag() {
        if(!canUndoDrag()) return;
        int at=deleteDrag.undo(getCurrentInputConnection(),cursor);
        if(at>=0) { boundary(); expectCursor(at); refreshTools(); }
    }

    int symbolSwipe() { return prefs.getInt("symbolSwipe",0); }

    private void hideTools() {
        ui.removeCallbacks(warmOfflineOnShow);
        endDelete(false);
        deleteDrag.forget();
        boundary();
        showing=false;
        starter.dismiss();
        if(board!=null) { board.dismissCandidate(); board.closePanel(); }
        if(draft!=null) { pending.clear(); choices=new String[0]; freezeRanking(); }
        stopTools();
        clipState.track(showing,privateField);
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
        // An editor can replace text without changing the selection offsets.
        // Refresh once on first contact, not per letter or during composition.
        if(!hasPending() && !shifted && key.length()==1 &&
                (nine ? key.charAt(0)>='2' && key.charAt(0)<='9'
                      : key.charAt(0)>='a' && key.charAt(0)<='z')) warmContext();
        if(speech.hasReceipt()) { speech.dropReceipt(); refreshTools(); }
        if(!"delete".equals(key)) deleteDrag.forget();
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
    private int language;
    void refreshTools() {
        if(board!=null) board.tools(!privateField && !restricted,clipState.otp(),draft,language,job!=null,speech.active(),
                OfflineVoice.configured(prefs),symbols);
    }
    void stopTools() {
        ui.removeCallbacks(delayedTranslation);
        if(options!=null) { options.dismiss(); options=null; }
        speech.cancelAll();
        if(job!=null) job.cancel();
        job=null;
        cancelAiReplies();
        draft=null;
        refreshTools();
    }
    void notice(String msg) { android.widget.Toast.makeText(this,msg,0).show(); }
    void tool(String id) {
        if(!showing || privateField) return;
        if(id.equals("otp")) {
            if(clipState.otp()!=null && draft==null && !hasPending() && job==null && !speech.active()) {
                String code=clipState.consumeOtp();
                if(code!=null) commit(code);
            }
            return;
        }
        if(restricted) return;
        if(id.equals("close")) { stopTools(); reset(); return; }
        if(id.equals("target")) cancelTranslation();
        if(job!=null || speech.active()) return;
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
            String[] langs=new String[Cloud.LANG.length];
            for(int k=0;k<Cloud.LANG.length;k++) langs[k]=k==language ? Cloud.LANG[k]+"  ✓" : Cloud.LANG[k];
            options=DialogStyle.menu(this,"译成",langs,i->{
                language=i;
                prefs.edit().putInt("language",i).apply();
                draftChanged();
            });
            options.setOnDismissListener(d->{ if(options==d) options=null; });
            Starter.show(options,board);
        } else if(id.equals("translate") && draft!=null) {
            finish(false);
            if(draft.trim().isEmpty()) { notice("请先输入草稿"); return; }
            ui.removeCallbacks(delayedTranslation);
            String source=draft;
            int target=language;
            sendCloud(task -> task.translate(prefs,source,target),null,this::commit);
        }
        refreshTools();
    }

    interface Work { String run(Cloud.Job task) throws Exception; }
    void sendCloud(Work work,java.util.function.Consumer<String> onFailure,java.util.function.Consumer<String> success) {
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
                    if(onFailure!=null) { onFailure.accept(e instanceof Cloud.Status ? ((Cloud.Status)e).hint : null); return; }
                    notice(e instanceof Cloud.Status ? e.getMessage() : "请求失败，请检查网络、接口、模型和密钥");
                });
            }
        },"ink-request").start();
    }

    boolean hasReceipt() { return speech.hasReceipt(); }
    private String calcResult;
    private String[] calcLabels;
    private String selectedText;
    private InputConnection selectedEditor;
    private String[] selLabels;
    void clearCalc() { calcResult=null; calcLabels=null; }
    private void clearSelectionTools() { selectedText=null; selectedEditor=null; selLabels=null; }
    private void syncSelectionTools() {
        if(cursor>=0 && selectionEnd>cursor && toolsAllowed() && prefs.contains("secret")
                && !hasPending() && !speech.active() && draft==null && !deleteDrag.active()) {
            InputConnection c=getCurrentInputConnection();
            CharSequence sel=c==null?null:c.getSelectedText(0);
            if(sel!=null && sel.length()>=2 && sel.length()<=800 && !sel.toString().trim().isEmpty()) {
                selectedText=sel.toString();
                selectedEditor=c;
                String target=Cloud.LANG[prefs.getInt("language",1)].split("（")[0];
                String trans=target.length()>2 ? "翻译" : "译"+target.charAt(0);
                selLabels=prefs.getBoolean("aiReply",true)
                        ? new String[]{"润色","精简",trans,"怎么回"}
                        : new String[]{"润色","精简",trans};
                refreshTools();
                return;
            }
        }
        if(selLabels!=null) {
            clearSelectionTools();
            refreshTools();
        }
    }
    String pastePreview() {
        String source=clipState.replySource();
        return source==null ? "" : Clips.preview(source);
    }

    boolean replyActions(String[] labels) {
        return labels!=null && labels==clipState.replyLabels();
    }
    private String pendingReplySource;
    private Cloud.Job replyJob;
    void openAiReplyFor(String text) {
        if(text==null || text.trim().isEmpty() || !toolsAllowed() || board==null) return;
        pendingReplySource=text.trim();
        board.openPanel(5);
    }
    void cancelAiReplies() {
        if(replyJob!=null) { replyJob.cancel(); replyJob=null; }
        pendingReplySource=null;
    }
    void openAiReplyFromClipboard() {
        if(!toolsAllowed() || board==null) return;
        String text=clipState.replySource();
        if(text==null) {
            android.content.ClipboardManager cm=getSystemService(android.content.ClipboardManager.class);
            try {
                android.content.ClipData d=cm==null?null:cm.getPrimaryClip();
                if(d!=null && d.getItemCount()>=1 && !ClipboardController.sensitive(d.getDescription())) {
                    android.content.ClipData.Item first=d.getItemAt(0);
                    CharSequence cs=first.getText();
                    if(cs==null) cs=first.getHtmlText();
                    if(cs!=null) text=cs.toString().trim();
                }
            } catch(SecurityException ignored) {}
        }
        if(text==null || text.length()<2 || Clips.isSecret(text) || CodeHint.find(text)!=null) {
            notice("剪贴板里没有可回复的普通文字");
            return;
        }
        if(text.length()>1200) text=text.substring(0,1200);
        openAiReplyFor(text);
    }
    void requestAiReplies(java.util.function.BiConsumer<String[],String> cb) {
        if(replyJob!=null) replyJob.cancel();
        String src=pendingReplySource;
        if(src==null || src.isEmpty() || !prefs.contains("secret")) {
            cb.accept(null,"请先在「文A 翻译」配置大模型");
            return;
        }
        Cloud.Job task=new Cloud.Job();
        replyJob=task;
        new Thread(()->{
            try {
                String[] list=task.suggestReplies(prefs,src);
                ui.post(()->{ if(replyJob==task) { replyJob=null; cb.accept(list,null); } });
            } catch(Exception e) {
                String msg=e instanceof Cloud.Status ? e.getMessage() : "网络或接口异常，请重试";
                ui.post(()->{ if(replyJob==task) { replyJob=null; cb.accept(null,msg); } });
            }
        },"ink-ai-reply").start();
    }
    void dismissQuick() {
        String[] labels=quickLabels();
        if(labels==EMAIL_CHIPS || labels==URL_CHIPS) domainDismissed=true;
        else if(speech.hasReceipt()) speech.dropReceipt();
        else if(calcLabels!=null) clearCalc();
        else if(selLabels!=null) clearSelectionTools();
        else if(clipState.replySource()!=null) clipState.dismissReply();
        else clipState.dismissSmart();
        refreshTools();
    }
    private boolean emailField, urlField, domainDismissed;
    private static final String[] EMAIL_CHIPS = {"@gmail.com", "@qq.com", "@163.com", "@outlook.com"};
    private static final String[] URL_CHIPS = {".com", ".cn", ".org", "https://", "/"};
    private String undoCommitText="", undoCommitKeys="";
    private boolean undoCommitNine;
    private String undoCommitPin;
    private long lastEngSpaceAt, reselectUntil;
    private int reselectEnd;
    private final Runnable expireReselect=()->{
        clearReselect();
        refreshTools();
    };

    private void clearReselect() {
        if(reselectUntil!=0) ui.removeCallbacks(expireReselect);
        undoCommitText=undoCommitKeys="";
        undoCommitPin=null;
        reselectUntil=0;
    }

    boolean canReselect() {
        return reselectUntil!=0 && android.os.SystemClock.uptimeMillis()<reselectUntil
                && plainField() && !hasPending() && nine==undoCommitNine && cursorAt(reselectEnd);
    }

    // Only this explicit action can take back a whole commit. Recheck the editor
    // on tap, never while drawing the toolbar or processing an ordinary delete.
    void reselect() {
        if(!canReselect()) return;
        InputConnection editor=getCurrentInputConnection();
        if(editor==null) return;
        int size=undoCommitText.length();
        CharSequence before=editor.getTextBeforeCursor(size,0);
        if(before==null || !undoCommitText.contentEquals(before)) {
            clearReselect();
            refreshTools();
            return;
        }
        String keys=undoCommitKeys, pin=undoCommitPin;
        int start=reselectEnd-size;
        editor.beginBatchEdit();
        try {
            if(!editor.deleteSurroundingText(size,0)) return;
            if(learning() && personal.undo() && personal.persistentEdit()) persist();
            boundary();
            expectCursor(start);
            for(int k=0;k<keys.length();k++) pending.append(keys.charAt(k));
            if(nine) readings.restore(pin);
            update();
        } finally { editor.endBatchEdit(); }
    }

    private void armEnglishCap() {
        if(!english || restricted || privateField || capsLocked || emailField || urlField) return;
        InputConnection c=getCurrentInputConnection();
        boolean cap = cursor == 0;
        if(!cap && c!=null && cursor>0) {
            CharSequence b=c.getTextBeforeCursor(2,0);
            if(b==null || b.length()==0) cap=true;
            else {
                char last=b.charAt(b.length()-1);
                if(last=='\n') cap=true;
                else if(last==' ' && b.length()>=2) {
                    char prev=b.charAt(b.length()-2);
                    if(prev=='.' || prev=='!' || prev=='?') cap=true;
                }
            }
        }
        if(cap && !shifted) {
            shifted=true;
            if(board!=null) board.setCaps(true,true);
        }
    }

    String[] quickLabels() {
        if(!toolsAllowed()) return null;
        String[] receiptLabels=speech.receiptLabels(prefs);
        if(receiptLabels!=null) return receiptLabels;
        if(calcLabels!=null) return calcLabels;
        if(selLabels!=null && !hasPending()) return selLabels;
        String[] smart=clipState.smartLabels();
        if(smart!=null) return smart;
        String[] reply=clipState.replyLabels();
        if(reply!=null) return reply;
        if(!domainDismissed && emailField) return EMAIL_CHIPS;
        if(!domainDismissed && urlField) return URL_CHIPS;
        return null;
    }
    void quickAction(String[] labels,int index) {
        if(labels==null || labels!=quickLabels() || index<0 || index>=labels.length) return;
        if(labels==EMAIL_CHIPS || labels==URL_CHIPS) {
            commit(labels[index]);
            return;
        }
        if(replyActions(labels)) {
            if(index==0) {
                clipState.dismissReply();
                edit(android.R.id.paste);
                return;
            }
            pendingReplySource=clipState.consumeReply();
            refreshTools();
            if(pendingReplySource!=null && board!=null) board.openPanel(5);
            return;
        }
        if(calcLabels!=null && labels==calcLabels) {
            String ans=calcResult;
            clearCalc();
            if(ans!=null) commit(ans);
            return;
        }
        if(selLabels!=null && labels==selLabels) {
            String source=selectedText;
            InputConnection ed=selectedEditor;
            int sStart=cursor, lang=prefs.getInt("language",1);
            clearSelectionTools();
            refreshTools();
            if(source==null || ed==null) return;
            if(index==3) {
                pendingReplySource=source;
                if(board!=null) board.openPanel(5);
                return;
            }
            sendCloud(task -> index==0 ? task.rewrite(prefs,source,0)
                    : index==1 ? task.rewrite(prefs,source,1)
                    : task.translate(prefs,source,lang),
                null, next -> {
                    if(!toolsAllowed() || ed!=getCurrentInputConnection()) return;
                    CharSequence cur=ed.getSelectedText(0);
                    if(cur==null || !source.contentEquals(cur)) { notice("选区已改变，保留原文"); return; }
                    if(ed.commitText(next,1) && sStart>=0) expectCursor(sStart+next.length());
                    refreshTools();
                });
            return;
        }
        if(!speech.hasReceipt()) {
            String value=clipState.consumeSmart(index);
            if(value!=null) commit(value);
            return;
        }
        speech.handleReceiptAction(prefs,index);
    }
    boolean editableSpeech(){ return speech.editable(); }
    boolean waitingVoice(){ return speech.waiting(); }
    boolean cancellingVoice(){ return speech.cancelling(); }
    void releaseSpaceSpeech(boolean cancel){ speech.releaseSpace(cancel); }
    boolean activeSpaceSpeech(){ return speech.activeSpace(); }
    int[] voiceLanguages() { return speech.languages(prefs); }
    int voiceLanguage() { return speech.language(prefs); }
    void voiceLanguage(int id) { speech.setLanguage(prefs,id); }
    void cancelHint(boolean cancel) { speech.cancelHint(cancel); }
    boolean startingSpaceSpeech() { return speech.startingSpace(); }
    boolean spaceSpeech() {
        return !numeric && !symbols && prefs.getBoolean("spaceSpeech",true) && canSpeak();
    }
    int speechDelay(long start,long lastLetter) {
        return SpaceHold.delay(prefs.getInt("holdMode",1),start,lastLetter);
    }
    void editSpeech(String insert) { speech.editSpeech(insert); }
    void cancelVoice(){ stopTools(); render(); }
    void prepareOfflinePanel() {
        if(toolsAllowed() && OfflineVoice.enabled(prefs)) speech.prepareOfflinePanel();
    }
    void prepareSpace() { speech.prepareSpace(prefs.getBoolean("spacePreRoll",true), OfflineVoice.enabled(prefs)); }
    void discardWarm() { speech.discardWarm(); }
    boolean beginSpaceSpeech() { return speech.beginSpaceSpeech(prefs); }
    void voice(boolean down,boolean cancel) { speech.voice(prefs,down,cancel,false); }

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
            try(java.io.InputStream s2t=getAssets().open("zh_s2t.tsv")) {
                Traditional.load(s2t);
            } catch(java.io.IOException failure) {
                android.util.Log.w("Qingyan","Traditional table unavailable");
            }
        },"ink-english").start();
        prefs=Cloud.prefs(this);
        clipState.attach(getSystemService(android.content.ClipboardManager.class),prefs);
        pulse=new KeyPulse(this);
        keySound=new KeySound(this);
        keySound.configure(prefs.getInt("keySound",0));
        reloadNeural();
        personal=LearningStore.get(prefs);
        if(prefs.getBoolean("learn",true)) {
            touchBias.load(prefs.getString("touchBias",""));
        }
        loadPhrases();
        prefs.registerOnSharedPreferenceChangeListener(settings);
        nine = prefs.contains("nine") ? prefs.getBoolean("nine", false)
                : getSharedPreferences("layout", MODE_PRIVATE).getBoolean("nine", false);
        session = Session.empty();
        DictionaryStore.attach(this, packs);
    }

    @Override public View onCreateInputView() {
        starter.dismiss();
        if (board != null) board.cancelPresses();
        if(speech.active()) stopTools();
        board = new Keyboard(this);
        syncNavigation();
        rebuild();
        return board;
    }

    @Override public void onWindowShown() {
        super.onWindowShown();
        syncNavigation();
    }

    // Apply to the IME window only. Keep the status bar and fitted height intact.
    @SuppressWarnings("deprecation")
    private void syncNavigation() {
        if(board==null || getWindow()==null) return;
        android.view.Window w=getWindow().getWindow();
        if(w==null) return;
        int api=android.os.Build.VERSION.SDK_INT;
        int surface=board.theme.surface;
        boolean light=android.graphics.Color.luminance(surface)>.179;
        w.addFlags(android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        w.clearFlags(android.view.WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);
        if(api>=29) w.setNavigationBarContrastEnforced(false);
        if(api>=28) w.setNavigationBarDividerColor(surface);
        w.setNavigationBarColor(surface);
        if(api>=30) {
            android.view.WindowInsetsController controller=w.getInsetsController();
            int mask=android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            if(controller!=null) controller.setSystemBarsAppearance(light?mask:0,mask);
        } else {
            View decor=w.getDecorView();
            int mask=View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            int flags=decor.getSystemUiVisibility();
            decor.setSystemUiVisibility(light?flags|mask:flags&~mask);
        }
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
        clearNeuralContext();
        speech.dropReceipt();
        deleteDrag.finish(getCurrentInputConnection(),false);
        deleteDrag.forget();
        super.onStartInput(info, restarting);
        if(board!=null) board.dismissCandidate();
        starter.dismiss();
        // A new editor may already own the connection.
        speech.detachEditor();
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
        boolean textType = type == InputType.TYPE_CLASS_TEXT;
        digitsOnly = type == InputType.TYPE_CLASS_NUMBER || type == InputType.TYPE_CLASS_PHONE
                || type == InputType.TYPE_CLASS_DATETIME;
        boolean passwordText = textType && (
                variant == InputType.TYPE_TEXT_VARIATION_PASSWORD
                || variant == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                || variant == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD);
        restricted = digitsOnly || passwordText;
        privateField = passwordText ||
                (type==InputType.TYPE_CLASS_NUMBER && variant==InputType.TYPE_NUMBER_VARIATION_PASSWORD)
                || (info.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)!=0;
        clipState.track(showing,privateField);
        if(privateField || restricted) speech.releaseIdleModel();
        if(!sameField) domainDismissed=false;
        emailField = textType && (
                variant == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                || variant == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS);
        urlField = textType && variant == InputType.TYPE_TEXT_VARIATION_URI;
        if (!sameField || restricted) english = restricted || emailField || urlField;
        capsLocked = shifted = symbols = false;
        shiftAt=0;
        numeric = digitsOnly;
        if (english) armEnglishCap();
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
        if(!keepBuffer) warmContext();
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
        speech.onSelectionChanged(oldStart, oldEnd, start, end, composingStart, composingEnd);
        boolean acknowledgedDelete = deleteSentAt >= 0 && start == end
                && start < Math.max(oldStart,oldEnd)
                && android.os.SystemClock.uptimeMillis() - deleteSentAt < 250;
        deleteSentAt = -1;
        if(deleteDrag.ignoreStalePreview(start,end)) return;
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
        if((start!=cursor || end!=selectionEnd) && !speech.active()) {
            if(!deleteDrag.active()) deleteDrag.forget();
            if(draft!=null) cancelTranslation();
            else if(job!=null && !acknowledgedDelete) { job.cancel(); job=null; }
            if(!acknowledgedDelete) boundary();
            refreshTools();
        }
        cursor = Math.min(start,end);
        selectionEnd = Math.max(start,end);
        if (!acknowledgedDelete && pending.length() > 0 && (oldStart != start || oldEnd != end)) reset();
        if(oldStart!=start || oldEnd!=end) warmContext();
        syncSelectionTools();
    }

    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        ui.removeCallbacks(warmOfflineOnShow);
        if(level>=android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
            speech.releaseIdleModel();
    }

    @Override public void onWindowHidden() {
        LearningStore.flush();
        clearNeuralContext();
        clearEnglish();
        hideTools();
        if (board != null) board.cancelPresses();
        super.onWindowHidden();
    }

    @Override public void onFinishInputView(boolean finishing) {
        clearNeuralContext();
        hideTools();
        if (board != null) board.cancelPresses();
        reset();
        super.onFinishInputView(finishing);
    }

    @Override public void onFinishInput() {
        clearNeuralContext();
        hideTools();
        if (board != null) board.cancelPresses();
        reset();
        super.onFinishInput();
    }

    @Override public void onDestroy() {
        LearningStore.flush();
        clearNeuralContext();
        hideTools();
        if (board != null) board.cancelPresses();
        board = null;
        if(replyJob!=null) { replyJob.cancel(); replyJob=null; }
        if(keySound!=null) { keySound.release(); keySound=null; }
        speech.shutdown();
        ui.removeCallbacks(refreshAppearance);
        prefs.unregisterOnSharedPreferenceChangeListener(settings);
        super.onDestroy();
        clipState.clear();
        DictionaryStore.detach(packs);
        if (staged != null) { retire(staged); staged = null; }
        freezeRanking();
        Session old = session;
        session = Session.empty();
        retire(old);
        reader.shutdownNow();
        assocTicket++;
        associationsWorker.shutdown();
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

    float touchBiasX(char c) { return learning() ? touchBias.biasX(c) : 0f; }
    float touchBiasY(char c) { return learning() ? touchBias.biasY(c) : 0f; }
    boolean dynamicHitbox() { return !english && !restricted && !nine && prefs.getBoolean("dynamicHitbox",true); }
    String pendingTail() { return pending.tail(); }
    boolean traditional() { return prefs.getBoolean("traditional",false); }
    void toggleTraditional() {
        boolean next=!traditional();
        prefs.edit().putBoolean("traditional",next).apply();
        update();
    }
    void calibrateTouch(char c,float dx,float dy) {
        if(learning() && !privateField && touchBias.record(c,dx,dy))
            prefs.edit().putString("touchBias",touchBias.save()).apply();
    }

    private char edge;
    private int keyDelta;
    void edge(char key) { edge=key; keyDelta=0; }
    void edge(char key,int deltaMs) { edge=key; keyDelta=deltaMs; }
    private String[] repair;
    private int repairMargin;
    private String[] mixed(String[] items) {
        if(restricted || english || !pending.fixed().isEmpty() || !pending.canSegment()) return items;
        String raw=pending.tail();
        if(!nine) items=Mixed.add(py->session.lookupTop(false,py),raw,items);
        if(!readings.locked()) {
            if(repair!=null) items=RepairPolicy.merge(nine,raw,pending.hints(),items,repair,repairMargin);
            if(nine && !pending.moving()) items=Mixed.addNine(raw,items);
        }
        if(!readings.locked() && learning())
            items=personal.promote(raw,items,prefs.getBoolean("cursorContext",true)?localTail():"");
        if(!privateField && !readings.locked() && !pending.moving() && phrases!=null && phrases.has(raw)) {
            String phrase=phrases.optString(raw,"");
            if(!phrase.isEmpty()) items=RepairPolicy.front(items,phrase);
        }
        if(!privateField && !readings.locked() && !pending.moving() && prefs.getBoolean("smartCalc",true)) {
            items=SmartCandidate.injectDateTime(raw,items);
        }
        if(!privateField) {
            items=EmojiSuggest.inject(items,
                    prefs.getBoolean("emojiSuggest",true),
                    prefs.getBoolean("emoticonSuggest",true));
        }
        if(traditional()) items=Traditional.convertCandidates(items);
        return items;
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
        repair=null; repairMargin=0;
        if(!readings.locked() && !english && !restricted && pending.canSegment() && pending.fixed().isEmpty()
                && !pending.moving() && pending.length()>=4) {
            String raw=pending.all(),hints=pending.hints();
            // Fixed trace labels only. Never expose the input or candidate text.
            boolean trace=android.os.Build.VERSION.SDK_INT>=29 && android.os.Trace.isEnabled();
            if(raw.length()<=16) {
                if(trace) android.os.Trace.beginSection("QY.alternative");
                try { repair=session.alternative(raw,hints,prefs.getBoolean("fuzzy",false)); }
                finally { if(trace) android.os.Trace.endSection(); }
            }
            if(repair==null && raw.length()<=24) {
                if(trace) android.os.Trace.beginSection("QY.repairSentence");
                try { repair=session.repairSentence(nine,raw,hints,pending.deltas()); }
                finally { if(trace) android.os.Trace.endSection(); }
            }
            if(repair==null && raw.length()>=7) {
                if(trace) android.os.Trace.beginSection("QY.tailRepair");
                try { repair=Revision.tailRepair(session,nine,raw,hints,direct); }
                finally { if(trace) android.os.Trace.endSection(); }
            }
        }
        improve();
        choices=mixed(direct);
        syncInline();
        if(waiting==null) consider(direct,session.scores(),false);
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

    String[] editableSounds() {
        if(!nine || choices.length<2 || pending.moving() || !pending.fixed().isEmpty()) return null;
        return Readings.positions(pending.tail(),choices[1]);
    }
    void editSound(String[] parts,int index) {
        if(!java.util.Arrays.equals(parts,editableSounds())) return;
        readings.restore(index==0?null:String.join("'",java.util.Arrays.copyOf(parts,index)));
        update();
    }

    String[] nextSounds() { return readings.rail(); }
    void vertical(boolean up) {
        if(toolsAllowed()) sendDownUpKeyEvents(up?KeyEvent.KEYCODE_DPAD_UP:KeyEvent.KEYCODE_DPAD_DOWN);
    }
    String[] sounds() { return session.nextSyllables(true); }
    void selectReading(int index) {
        readings.select(index);
        update();
    }

    private boolean normalTextVariation() {
        int cls=previousType & InputType.TYPE_MASK_CLASS;
        if(cls!=InputType.TYPE_CLASS_TEXT) return false;
        int var=previousType & InputType.TYPE_MASK_VARIATION;
        return var==InputType.TYPE_TEXT_VARIATION_NORMAL
                || var==InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE
                || var==InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE
                || var==InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT;
    }
    private void commit(String text) {
        boundary();
        clearCalc();
        if(!english && "。".equals(text) && !privateField && draft==null) {
            InputConnection c=getCurrentInputConnection();
            if(c!=null) {
                CharSequence prev=c.getTextBeforeCursor(1,0);
                if(prev!=null && prev.length()==1 && prev.charAt(0)>='0' && prev.charAt(0)<='9') text=".";
            }
        }
        if(text!=null && text.length()==1 && draft==null && !privateField && !restricted
                && prefs.getBoolean("autoPair",true)) {
            char close=TextPolish.closingFor(text);
            if(close!=0) {
                InputConnection c=getCurrentInputConnection();
                if(c!=null) {
                    c.beginBatchEdit();
                    boolean opened=c.commitText(text,1);
                    boolean closed=opened && c.commitText(String.valueOf(close),0);
                    c.endBatchEdit();
                    if(opened) {
                        if(cursor>=0 && !speech.hasProvisional()) expectCursor(cursor+1);
                        if(closed) { pairedOpen=text.charAt(0); pairedClose=close; }
                        refreshTools();
                        return;
                    }
                }
            }
        }
        write(text,0);
        if(english && !restricted && !privateField && !emailField && !urlField && text!=null
                && (text.endsWith(". ") || text.endsWith("! ") || text.endsWith("? ") || text.endsWith("\n"))) {
            armEnglishCap();
            if(board!=null && !numeric && !symbols) board.setCaps(shifted,true);
        }
        if(text!=null && text.endsWith("=") && toolsAllowed() && prefs.getBoolean("smartCalc",true)) {
            InputConnection c=getCurrentInputConnection();
            if(c!=null) {
                String ans=SmartCandidate.evaluateBeforeCursor(c.getTextBeforeCursor(56,0));
                if(ans!=null) { calcResult=ans; calcLabels=new String[]{"= "+ans}; }
            }
        }
        refreshTools();
    }
    private String write(String text) { return write(text,0); }
    private String write(String text,int composingLen) {
        if(draft!=null) {
            draft+=text;
            draftChanged();
            return null;
        }
        InputConnection c = getCurrentInputConnection();
        if (c != null && !text.isEmpty()) {
            if(!privateField && !restricted && normalTextVariation() && prefs.getBoolean("panguSpace",true)
                    && (TextPolish.isCjk(text.charAt(0)) || TextPolish.isLatinOrDigit(text.charAt(0)))) {
                CharSequence before;
                if(composingLen>0) {
                    CharSequence raw=c.getTextBeforeCursor(composingLen+1,0);
                    before=(raw!=null && raw.length()>composingLen) ? raw.subSequence(0,1) : null;
                } else {
                    before=c.getTextBeforeCursor(1,0);
                }
                text=TextPolish.pangu(before,text);
            }
            if (cursor >= 0 && !speech.hasProvisional()) expectCursor(cursor + text.length());
            if (!c.commitText(text, 1)) {
                acknowledgements.clear();
                cursor = selectionEnd = -1;
                return null;
            }
            return text;
        }
        return null;
    }

    private void sendChoice(String value,boolean explicit) {
        if(traditional() && !english && !restricted) value=Traditional.convert(value);
        String keys=pending.all(),last=previousPick,prior=localTail(),recent=recentCommitted;
        boolean eligible=plainField() && HAN.matcher(value).matches();
        int composingLen=0;
        // commitText replaces the composing span in one edit.
        if(inlineEditor!=null) {
            if(inlineEditor==getCurrentInputConnection()) {
                composingLen=inlineText.length();
                cursor=selectionEnd=inlineStart;
            }
            forgetInline();
        }
        int prefixCount=pending.prefixCount();
        String selectedPin=nine && eligible ? pending.reselectPin() : null;
        boundary();
        reset();
        // Smart decimal point: in Chinese mode, typing '。' right after an ASCII digit outputs '.'
        if("。".equals(value) && !english && !privateField && draft==null && cursor==selectionEnd) {
            InputConnection ic=getCurrentInputConnection();
            if(ic!=null) {
                CharSequence b=ic.getTextBeforeCursor(1,0);
                if(b!=null && b.length()==1 && b.charAt(0)>='0' && b.charAt(0)<='9') value=".";
            }
        }
        String committed=write(value,composingLen);
        if(committed!=null && eligible) {
            previousTail=Session.tail(value);
            if(prefs.getBoolean("cursorContext",true))
                cursorTail=value.length()>=4?previousTail:Session.tail(prior+value);
            if(explicit && learning() && personal.select(keys,value,last,prefixCount)) {
                previousPick=value;
                if(personal.persistentEdit()) persist();
            }
            if(!keys.isEmpty() && !committed.isEmpty() && cursor>=committed.length() && !privateField) {
                undoCommitText=committed;
                undoCommitKeys=keys;
                undoCommitNine=nine;
                undoCommitPin=selectedPin;
                reselectEnd=cursor;
                reselectUntil=android.os.SystemClock.uptimeMillis()+3500;
                ui.postAtTime(expireReselect,reselectUntil);
            }
            if(prefs.getBoolean("wordAssoc",true)) {
                String joined=recent+value;
                recentCommitted=joined.substring(Math.max(0,joined.length()-6));
            }
            refreshAssociations();
        } else {
            assocWords=NONE;
            if(english && (value.equals("\n") || value.equals(". ") || value.equals("! ") || value.equals("? ")))
                armEnglishCap();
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
    boolean canManageCandidate(String word) {
        if(!learning() || privateField || restricted || english || !pending.fixed().isEmpty()
                || !pending.canSegment() || readings.locked()) return false;
        int keyLen=pending.tail().length();
        return keyLen>=2 && keyLen<=32 && word!=null && word.length()<=12 && !word.isEmpty() && HAN.matcher(word).matches();
    }
    boolean canForgetCandidate(String word) {
        return canManageCandidate(word) && personal.known(word);
    }
    boolean pinnedCandidate(String word) { return personal.pinned(pending.tail(),word); }
    void pinCandidate(String word) {
        if(!canManageCandidate(word)) return;
        if(pinnedCandidate(word)) personal.unpin(pending.tail());
        else if(!personal.pin(pending.tail(),word)) return;
        persist();
        update();
    }
    void forgetCandidate(String word) {
        if(!canManageCandidate(word)) return;
        if(personal.forgetWord(word)) LearningStore.deleted(false);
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
        if(job!=null || speech.active()) {
            if(name.equals("delete")) { stopTools(); render(); }
            return;
        }
        if(!name.equals("space")) lastEngSpaceAt=0;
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
                prefs.edit().putBoolean("nine", nine).apply();
                english = numeric = symbols = capsLocked = shifted = false;
                rebuild();
                return;
            case "delete":
                deleteDrag.forget();
                if (pending.length() > 0) {
                    pending.erase();
                    update();
                } else {
                    if(draft!=null) {
                        if(!draft.isEmpty()) draft=draft.substring(0,draft.offsetByCodePoints(draft.length(),-1));
                        draftChanged();
                        return;
                    }
                    if(pairedOpen!=0 && cursor==selectionEnd && !privateField && prefs.getBoolean("autoPair",true)) {
                        CharSequence pb=c.getTextBeforeCursor(1,0), pa=c.getTextAfterCursor(1,0);
                        if(pb!=null && pb.length()==1 && pa!=null && pa.length()==1
                                && pb.charAt(0)==pairedOpen && pa.charAt(0)==pairedClose) {
                            boundary();
                            if(cursor>0) expectCursor(cursor-1);
                            c.deleteSurroundingText(1,1);
                            refreshTools();
                            warmContext();
                            return;
                        }
                    }
                    if(learning() && personal.undo() && personal.persistentEdit()) persist();
                    String typed=prefix;
                    boundary();
                    if(english && toolsAllowed() && !typed.isEmpty() && cursor==selectionEnd && cursor>0)
                        updateEnglish(typed.substring(0,typed.length()-1));
                    refreshTools();
                    if (cursor >= 0 && selectionEnd > cursor) expectCursor(cursor);
                    else if (cursor > 0) expectCursor(cursor - 1);
                    deleteSentAt = android.os.SystemClock.uptimeMillis();
                    sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
                    warmContext();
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
                else {
                    boolean normal=english && !restricted && !privateField && !emailField &&
                            !urlField && draft==null && cursor>=0 && cursor==selectionEnd;
                    long now=android.os.SystemClock.uptimeMillis();
                    if(normal && lastEngSpaceAt!=0 && now-lastEngSpaceAt<=450) {
                        CharSequence b=c.getTextBeforeCursor(2,0);
                        if(b!=null && b.length()==2 && b.charAt(1)==' ' &&
                                Character.isLetterOrDigit(b.charAt(0)) && c.deleteSurroundingText(1,0)) {
                            if(cursor>0) expectCursor(cursor-1);
                            commit(". ");
                            return;
                        }
                    }
                    commit(" ");
                    // commit() resets the previous gesture at its boundary.
                    if(normal) lastEngSpaceAt=now;
                }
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
                if(nine && !english && hasPending()) {
                    acceptReady();
                    if(choices.length==0) return;
                    finish(false);
                } else finish(true);
                english = !english;
                if(!english) warmContext();
                numeric = symbols = capsLocked = shifted = false;
                if(english) armEnglishCap();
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
                        clearReselect();
                        personal.forgetUndo();
                        contextTicket++;
                        ensureCursorTail();
                        pending.seed(plainField() && session.hasModel()?localTail():"");
                    }
                    if(pending.append(ch,edge,keyDelta)) update();
                    else board.limitReached();
                } else {
                    finish(false);
                    String value=shifted ? name.toUpperCase(java.util.Locale.ROOT) : name;
                    if(english && !numeric && !symbols && name.length()==1 && ch>='a' && ch<='z') letter(value);
                    else {
                        if(symbols && value!=null && !value.isEmpty()) recordRecentSymbol(value);
                        commit(value);
                    }
                    if (shifted && !capsLocked) { shifted = false; board.setCaps(false,english); }
                }
        }
    }
}
