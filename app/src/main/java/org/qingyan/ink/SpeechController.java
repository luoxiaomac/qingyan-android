// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import org.qingyan.offline.VoiceModel;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.EditorInfo;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

/** Owns voice capture, live transcript composing, recovery prompts, and 3s post-speech actions. */
final class SpeechController {
    private static final String[] SPEECH_ACTIONS = {"撤回", "标点", "精简"};
    private static final String[] TRANSLATE_ACTIONS = {"撤回", "标点", "润色", "译成英文"};

    private final QingyanService ime;
    private final Handler ui;
    // One microphone owner even when two presses overlap during hardware startup.
    private final ExecutorService microphone =
            Executors.newSingleThreadExecutor(r -> new Thread(r, "ink-mic"));

    private Microphone.Clip clip, warm;
    // The source belongs to this IME instance. Same-signature instrumentation can
    // substitute PCM at the capture boundary without exposing a replay endpoint.
    private java.util.function.Supplier<Microphone.Clip> source = Microphone.Clip::new;
    private OfflineVoice offline;
    private interface LocalInput {void accept(byte[] frame);void finish();void cancel();}
    private LocalInput streamSession;
    private final Runnable expireWarm = this::discardWarm;

    private final Runnable startModel = this::warmIfHeld;
    private void warmIfHeld() {
        if (warm != null && ime.toolsAllowed()) prepareOfflinePanel();
    }
    void prepareSpace(boolean preRoll, boolean local) {
        discardWarm();
        if (ime.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != 0) return;
        Microphone.Clip pending = source.get();
        warm = pending;
        microphone.execute(() -> pending.prepare(ime, preRoll));
        // Most taps are over before this point. Never open the model on every keystroke.
        if (local) ui.postDelayed(startModel, 150);
        ui.postDelayed(expireWarm, 900);
    }

    void discardWarm() {
        ui.removeCallbacks(startModel);
        ui.removeCallbacks(expireWarm);
        Microphone.Clip pending = warm;
        warm = null;
        if (pending != null) {
            pending.cancel();
            microphone.execute(pending::discard);
        }
    }
    private InputConnection voiceEditor;
    private String provisional = "";
    private int voiceAnchor = -1;
    private int voiceClears;
    private AlertDialog recovery;

    private volatile short[] readings;
    private VoiceHints hint;
    private String[] hintActions;
    private void selectOfflineModel() {
        VoiceModel model=OfflineVoice.selected(Cloud.prefs(ime));
        if(offline!=null && offline.model==model)return;
        if(offline!=null)offline.close();
        offline=new OfflineVoice(ime,model);
    }
    void prepareOfflinePanel() {
        if (clip != null) return;
        selectOfflineModel();
        offline.prewarm();
    }
    // Only the hybrid mode delays insertion. No audio or editor objects in recovery.
    private static final String[] POLISHED = {"原稿", "撤回", "标点", "精简"};
    private static final String[] RECOVER = {"取回听写"};
    private Cloud.Target cleanup;
    private PendingPolish polish;
    private String savedText, savedPackage;
    private int savedField;
    private final Runnable expireSaved = this::expireOriginal;
    private void expireOriginal() { clearSaved(); ime.refreshTools(); }
    private final class PendingPolish {
        final Cloud.Job job = new Cloud.Job();
        final SharedPreferences prefs;
        final InputConnection editor = voiceEditor;
        final int cursor = voiceAnchor;
        final String raw, context, owner;
        final int field;
        final Runnable timeout = () -> finishPolish(this, null, "整理超时");
        PendingPolish(SharedPreferences prefs, String raw, String context) {
            this.prefs = prefs;
            this.raw = raw;
            this.context = context;
            EditorInfo info = ime.getCurrentInputEditorInfo();
            owner = info == null ? null : info.packageName;
            field = info == null ? 0 : info.fieldId;
        }
    }
    private String receipt;
    private String rawBeforePolish;
    private InputConnection receiptEditor;
    private int receiptEnd;
    private final Runnable doneSpeech = this::onReceiptExpired;

    SpeechController(QingyanService ime, Handler ui) {
        this.ime = ime;
        this.ui = ui;
    }

    private void onReceiptExpired() {
        dropReceipt();
        ime.refreshTools();
    }

    boolean active() { return clip != null || polishing(); }
    boolean polishing() { return polish != null; }
    boolean hybridRecording() { return cleanup != null && clip != null; }
    void useOriginal() { if (polish != null) finishPolish(polish, null, null); }
    boolean hasProvisional() { return !provisional.isEmpty(); }
    boolean hasReceipt() { return receipt != null || canRecover(); }
    boolean editable() { return clip != null && clip.live != null && !clip.released; }
    boolean waiting() { return polishing() || (clip != null && clip.released); }
    boolean cancelling() { return clip != null && clip.cancelHint; }
    boolean activeSpace() { return clip != null && clip.fromSpace && !clip.released && !clip.cancelled; }
    void releaseSpace(boolean cancel) {
        if (!activeSpace()) return;
        if (cancel || clip.cancelHint) { ime.cancelVoice(); return; }
        clip.released = true;
        ime.refreshTools();
    }

    boolean startingSpace() { return clip != null && clip.fromSpace && !clip.ready; }

    String[] receiptLabels(SharedPreferences prefs) {
        if (receipt == null) return canRecover() ? RECOVER : null;
        if (rawBeforePolish != null) return POLISHED;
        if (hintActions != null) return hintActions;
        return cloudActions(prefs) ? TRANSLATE_ACTIONS : SPEECH_ACTIONS;
    }

    private static boolean cloudActions(SharedPreferences prefs) {
        // Local-only dictation exposes only edits that can run on this device.
        return prefs.contains("secret") && (!OfflineVoice.enabled(prefs) || Cloud.Target.dictation(prefs)!=null);
    }

    int[] languages(SharedPreferences prefs) {
        if (OfflineVoice.enabled(prefs) || !prefs.contains("secret")) return new int[]{-1};
        int mask = prefs.getInt("speechLangs", 3);
        return IntStream.range(-1, Cloud.LANG.length - 1)
                .filter(i -> i < 0 || (mask & (1 << i)) != 0).toArray();
    }

    int language(SharedPreferences prefs) {
        int saved = prefs.getInt("speechLang", -1);
        for (int id : languages(prefs)) if (id == saved) return id;
        return -1;
    }

    void setLanguage(SharedPreferences prefs, int id) {
        prefs.edit().putInt("speechLang", id).apply();
    }

    void dropReceipt() {
        ui.removeCallbacks(doneSpeech);
        hint = null;
        hintActions = null;
        rawBeforePolish = null;
        receipt = null;
        receiptEditor = null;
    }

    void detachEditor() {
        voiceEditor = null;
    }

    void releaseIdleModel() {
        if (offline != null && streamSession == null) offline.close();
    }

    void cancelAll() {
        if (polish != null) saveInterrupted(polish);
        boolean streamWasActive = streamSession != null;
        if (streamSession != null) streamSession.cancel();
        streamSession = null;
        // Qwen cancels the per-utterance feed and clears its KV history in the
        // serial decoder lane. Keep only the model warm for an immediate retry.
        if (streamWasActive && offline != null && offline.qwen == null) offline.close();
        discardWarm();
        if (recovery != null) { recovery.dismiss(); recovery = null; }
        if (clip != null) clip.cancel();
        clearSpeech();
        clip = null;
    }

    void shutdown() {
        cancelAll();
        releaseIdleModel();
        clearSaved();
        dropReceipt();
        microphone.shutdown(); // Let the queued hardware release finish.
    }

    void cancelHint(boolean cancel) {
        if (clip == null || clip.released) return;
        clip.cancelHint = cancel;
        if (ime.board != null) {
            ime.board.voiceState();
            ime.board.audio(0, cancel ? "松开取消" : "上滑取消");
        }
    }

    void onSelectionChanged(int oldStart, int oldEnd, int start, int end, int composingStart, int composingEnd) {
        if (polish != null && (start != polish.cursor || end != start)) {
            saveInterrupted(polish);
            ime.render();
        }
        if (clip != null && voiceAnchor < 0 && composingStart >= 0 && start == end && end == composingEnd) {
            voiceAnchor = composingStart;
        }
        boolean matchingClear = voiceClears > 0 && start == end && composingStart < 0
                && (voiceAnchor < 0 || start == voiceAnchor);
        boolean expectedVoiceMove = start == end && (
                (composingStart >= 0 && end == composingEnd) ||
                matchingClear ||
                (provisional.isEmpty() && voiceAnchor >= 0 && start == voiceAnchor)
        );
        if (clip != null && (oldStart != start || oldEnd != end) && !expectedVoiceMove) {
            // Do not overwrite a new selection after an external cursor move.
            if (voiceEditor != null) voiceEditor.finishComposingText();
            provisional = "";
            ime.cancelVoice();
        }
        if (matchingClear) {
            voiceClears--;
            if (voiceAnchor < 0) voiceAnchor = start;
        }
    }

    void editSpeech(String insert) {
        if (clip == null) {
            if (insert == null) ime.key("delete"); else ime.insert(insert);
            return;
        }
        if (clip.live == null || clip.released || voiceEditor == null || ime.isPrivate()
                || voiceEditor != ime.getCurrentInputConnection() || !ime.cursorCollapsed()) return;
        String changed = clip.edits.edit(insert);
        if (!changed.equals(provisional) && voiceEditor.setComposingText(changed, 1)) {
            if (provisional.isEmpty() && !changed.isEmpty() && ime.cursorPos() >= 0) voiceAnchor = ime.cursorPos();
            if (changed.isEmpty()) voiceClears++;
            provisional = changed;
        }
    }

    private void clearSpeech() {
        if (!provisional.isEmpty() && voiceEditor != null && voiceEditor == ime.getCurrentInputConnection()) {
            voiceEditor.setComposingText("", 1);
            voiceEditor.finishComposingText();
        }
        resetVoiceState();
    }

    private void resetVoiceState() {
        cleanup = null;
        voiceEditor = null;
        provisional = "";
        voiceAnchor = -1;
        voiceClears = 0;
    }

    boolean beginSpaceSpeech(SharedPreferences prefs) {
        voice(prefs, true, false, true);
        return clip != null && clip.fromSpace;
    }

    void voice(SharedPreferences prefs, boolean down, boolean cancel, boolean fromSpace) {
        if (!down) {
            if (clip == null) return;
            if (cancel) { ime.cancelVoice(); return; }
            clip.released = true;
            ime.refreshTools();
            return;
        }
        if (!ime.canSpeak()) return;
        boolean local = OfflineVoice.enabled(prefs);
        if (local && !OfflineVoice.installed(ime)) {
            discardWarm();
            ime.notice("离线包不可用，请在语音设置里检查");
            return;
        }
        if (ime.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != 0) {
            ime.startActivity(new Intent(ime, Microphone.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        }
        Microphone.Clip recording = fromSpace && warm != null ? warm : source.get();
        if (recording == warm) {
            ui.removeCallbacks(startModel);
            ui.removeCallbacks(expireWarm);
            warm = null;
        } else discardWarm();
        clip = recording;
        recording.language = language(prefs);
        if (recording.language < 0 && prefs.getBoolean("speechPunctuation", false))
            recording.pauses = new SpeechText.Pauses();
        voiceEditor = ime.getCurrentInputConnection();
        voiceAnchor = ime.cursorCollapsed() ? ime.cursorPos() : -1;
        voiceClears = 0;
        ime.resetBoundary();
        recording.fromSpace = fromSpace;
        recording.offline = local;
        cleanup = local && voiceAnchor >= 0 && !ime.isPrivate() ? Cloud.Target.dictation(prefs) : null;
        if (local) {
            selectOfflineModel();
            if(offline.qwen!=null){
                QwenClient q=offline.qwen;
                LocalInput current=new LocalInput(){
                    public void accept(byte[] frame){q.accept(frame);}
                    public void finish(){q.finish();}
                    public void cancel(){q.cancel();}
                };
                streamSession=current;
                q.start(text->previewOffline(recording,text),text->finishOffline(prefs,recording,text,null));
                recording.localFrames=frame->ui.post(()->{
                    if(clip==recording && !recording.cancelled && streamSession==current)current.accept(frame);
                });
            }else{
                offline.warm();
                if (readings == null && !prefs.getString("offlineChoices", "").isEmpty()) {
                    new Thread(() -> {
                        try (java.io.InputStream in = ime.getAssets().open("voice.bin")) {
                            readings = VoiceHints.load(in);
                        } catch (java.io.IOException ignored) { /* exact aliases still work */ }
                    }, "ink-voice-readings").start();
                }
                boolean sense = offline.model == VoiceModel.SENSE;
                boolean boost = sense && prefs.getBoolean("offlineName", true);
                String hints = sense ? prefs.getString("offlineTerms", "") : "";
                boolean useItn = sense && prefs.getBoolean("offlineItn", true);
                // Per recording, never shared with another editor, retry or recovery.
                StringBuilder alternatives = cleanup != null && cleanup.provider == 1 ? new StringBuilder() : null;
                OfflineStream session = new OfflineStream(
                        (audio, itn, finalPart, clues, reply) -> offline.recognize(audio, boost, hints, itn,
                                !sense && !finalPart, clues, reply),
                        useItn, alternatives, sense ? null : offline::interruptPreview,
                        text -> previewOffline(recording, text),
                        text -> finishOffline(prefs, recording, text, alternatives));
                streamSession = new LocalInput(){
                    public void accept(byte[] frame){session.accept(frame);}
                    public void finish(){session.finish();}
                    public void cancel(){session.cancel();}
                };
                recording.localFrames = frame -> ui.post(() -> {
                    if (clip == recording && !recording.cancelled) session.accept(frame);
                });
            }
        } else if (prefs.getInt("speech", 0) == 1 || prefs.getInt("speech", 0) == 2 || prefs.getInt("speech", 0) == 4) {
            LiveSpeech stream = new LiveSpeech(prefs, text -> ui.post(() -> {
                if (clip != recording || recording.cancelled || ime.isPrivate() || !ime.isShowing()
                        || voiceEditor == null || voiceEditor != ime.getCurrentInputConnection()
                        || text.equals(provisional) || text.length() > 8000) return;
                if (provisional.isEmpty() && !ime.cursorCollapsed()) return;
                String changed = recording.edits.revise(text);
                if (!changed.equals(provisional) && voiceEditor.setComposingText(changed, 1)) {
                    if (provisional.isEmpty() && !changed.isEmpty() && ime.cursorPos() >= 0) voiceAnchor = ime.cursorPos();
                    if (changed.isEmpty()) voiceClears++;
                    provisional = changed;
                    if (ime.board != null) ime.board.voiceTranscript(changed);
                }
            }));
            recording.live = stream;
        }
        capture(prefs, recording);
        if (recording.live != null) recording.live.start();
        ime.refreshTools();
    }

    void handleReceiptAction(SharedPreferences prefs, int index) {
        if (receipt == null) {
            if (index == 0 && canRecover() && ime.toolsAllowed() && ime.cursorCollapsed()) {
                String text = savedText;
                if (ime.writeText(text, 0) != null) { clearSaved(); ime.resetBoundary(); }
                ime.refreshTools();
            }
            return;
        }
        String source = receipt;
        int end = receiptEnd;
        InputConnection c = receiptEditor;
        String origRaw = rawBeforePolish;
        VoiceHints choice = index == 0 ? hint : null;
        if (hintActions != null) index--;
        dropReceipt();
        ime.refreshTools();
        if (origRaw != null) {
            if (index == 0) {
                replaceSpeech(c, source, end, origRaw);
                return;
            }
            index--;
            String next = index == 0 ? "" : index == 1 ? SpeechText.cycle(source) : SpeechText.clean(source);
            if (next.equals(source)) {
                ime.notice("没有可精简的语气词");
                rememberSpeech(c, source);
                rawBeforePolish = origRaw;
                ime.refreshTools();
            } else {
                replaceSpeech(c, source, end, next);
            }
            return;
        }
        if (choice != null) {
            replaceSpeech(c, source, end, choice.result);
            return;
        }
        if (index == 2 && cloudActions(prefs)) {
            if (speechMatches(c, source, end))
                ime.sendCloud(task -> task.rewrite(prefs, source, 0), null, t -> replaceSpeech(c, source, end, t));
            return;
        }
        if (index == 3) {
            if (cloudActions(prefs) && speechMatches(c, source, end))
                ime.sendCloud(task -> task.translate(prefs, source, 1), null, t -> replaceSpeech(c, source, end, t));
            return;
        }
        String next = index == 0 ? "" : index == 1 ? SpeechText.cycle(source) : SpeechText.clean(source);
        if (next.equals(source)) {
            ime.notice("没有可精简的语气词");
            rememberSpeech(c, source);
            ime.refreshTools();
        } else {
            replaceSpeech(c, source, end, next);
        }
    }

    private String formatSpeech(SharedPreferences prefs, String text) {
        if (prefs.getBoolean("speechClean", false)) text = SpeechText.clean(text);
        if (prefs.getBoolean("trimSpeechEnd", true)) text = SpeechText.trimEnding(text);
        else if (prefs.getBoolean("speechPunctuation", false)) text = SpeechText.punctuate(text);
        return text;
    }

    private boolean commitSpeech(SharedPreferences prefs, String text) {
        text = formatSpeech(prefs, text);
        int start = provisional.isEmpty() ? ime.cursorPos() : voiceAnchor;
        InputConnection c = ime.getCurrentInputConnection();
        ime.resetBoundary();
        String written = ime.writeText(text, provisional.length());
        if (written != null && start >= 0 && c != null && written.length() <= 2048 && !ime.isPrivate()) {
            // The live transcript is composing text, not an additional prefix.
            if (!provisional.isEmpty()) ime.trackCursor(start + written.length());
            rememberSpeech(c, written);
        }
        ime.refreshTools();
        return written != null;
    }

    private void rememberSpeech(InputConnection c, String text) {
        dropReceipt();
        receiptEditor = c;
        receipt = text;
        receiptEnd = ime.cursorPos();
        ui.postDelayed(doneSpeech, 5000);
    }

    private boolean speechMatches(InputConnection c, String source, int end) {
        if (!ime.toolsAllowed() || c == null || c != ime.getCurrentInputConnection()
                || !ime.cursorAt(end) || source.length() > end) return false;
        CharSequence before = c.getTextBeforeCursor(source.length(), 0);
        CharSequence selected = c.getSelectedText(0);
        return before != null && source.contentEquals(before) && (selected == null || selected.length() == 0);
    }

    private void replaceSpeech(InputConnection c, String source, int end, String next) {
        if (!speechMatches(c, source, end)) { ime.notice("文字位置已改变，保留原文"); return; }
        int start = end - source.length();
        c.beginBatchEdit();
        try {
            if (!c.setSelection(start, end)) return;
            CharSequence selected = c.getSelectedText(0);
            if (selected == null || !source.contentEquals(selected) || !c.commitText(next, 1)) {
                c.setSelection(end, end);
                return;
            }
            ime.trackCursor(start + next.length());
            if (!next.isEmpty()) rememberSpeech(c, next);
        } finally {
            c.endBatchEdit();
            ime.refreshTools();
        }
    }

    private void retrySpeech(SharedPreferences prefs, byte[] pcm, String partial, int lang, String hint) {
        if (!ime.isShowing() || ime.isPrivate() || ime.board == null || !ime.board.isAttachedToWindow()) return;
        AlertDialog.Builder prompt = new AlertDialog.Builder(ime)
                .setTitle("听写未完成")
                .setMessage((hint == null ? "" : hint + "。\n") + (partial.isEmpty() ? "可以重试这次录音，无需重新说。" : "仅收到部分文字，可能缺少后半句。\n" + partial))
                .setPositiveButton("重试录音", (d, i) -> {
                    if (!ime.canSpeak()) return;
                    Microphone.Clip retry = new Microphone.Clip();
                    retry.released = true;
                    clip = retry;
                    voiceEditor = ime.getCurrentInputConnection();
                    if (prefs.getInt("speech", 0) == 1 || prefs.getInt("speech", 0) == 2 || prefs.getInt("speech", 0) == 4) retry.live = new LiveSpeech(prefs, t -> {});
                    ime.refreshTools();
                    new Thread(() -> recognize(prefs, retry, pcm, lang, true), "ink-retry").start();
                }).setNegativeButton("放弃", null);
        if (!partial.isEmpty())
            prompt.setNeutralButton("保留文字", (d, i) -> { if (ime.canSpeak()) commitSpeech(prefs, partial); });
        if (recovery != null) { recovery.dismiss(); recovery = null; }
        recovery = prompt.create();
        recovery.setOnDismissListener(d -> { if (recovery == d) recovery = null; });
        Starter.show(recovery, ime.board);
        if (recovery != null && !recovery.isShowing()) recovery = null;
    }

    private void translateSpeech(SharedPreferences prefs, String text, int lang) {
        ime.sendCloud(task -> task.translate(prefs, text, lang), hint -> {
            if (!ime.isShowing() || ime.isPrivate()) return;
            ime.openDraft(text, lang);
            ime.notice(hint==null?"翻译失败，已保留听写草稿":hint+"，已保留听写草稿");
        }, ime::commitDirect);
    }

    private void recognize(SharedPreferences prefs, Microphone.Clip recording, byte[] pcm, int lang, boolean retry) {
        if (recording.cancelled) return;
        try {
            String text = recording.live == null ? null : retry ? recording.live.replay(pcm) : recording.live.finish(pcm);
            ui.post(() -> {
                if (clip != recording || ime.isPrivate() || !ime.isShowing() || recording.cancelled) return;
                clip = null;
                if (text == null) {
                    resetVoiceState();
                    boolean doubaoFlash = prefs.getInt("speech", 0) == 3;
                    ime.sendCloud(task -> doubaoFlash ? task.transcribeDoubaoFlash(prefs, pcm) : task.transcribe(prefs, pcm),
                            hint -> retrySpeech(prefs, pcm, "", lang, hint),
                            t -> { if (lang < 0) commitSpeech(prefs, t); else translateSpeech(prefs, t, lang); });
                } else if (lang < 0) {
                    String chosen = recording.edits.revise(text);
                    if (recording.pauses != null && !recording.edits.edited())
                        chosen = recording.pauses.format(chosen);
                    if (chosen.isEmpty()) clearSpeech();
                    else if (voiceEditor == ime.getCurrentInputConnection()) commitSpeech(prefs, chosen);
                    resetVoiceState();
                    ime.render();
                } else {
                    clearSpeech();
                    String chosen = recording.edits.revise(text);
                    if (!chosen.isEmpty()) translateSpeech(prefs, chosen, lang); else ime.render();
                }
            });
        } catch (Exception e) {
            ui.post(() -> {
                if (clip != recording || recording.cancelled) return;
                clip = null;
                String partial = provisional;
                clearSpeech();
                ime.render();
                // A completed stream with no words is not a transport failure.
                String hint = ErrorText.hint(e);
                if (hint == null && partial.isEmpty() && recording.live != null
                        && recording.live.emptyFinal()) return;
                retrySpeech(prefs, pcm, partial, lang, hint);
            });
        }
    }

    private void previewOffline(Microphone.Clip recording, String text) {
        if (clip != recording || recording.cancelled || recording.released || recording.cancelHint
                || !ime.isShowing() || ime.isPrivate() || voiceEditor == null
                || voiceEditor != ime.getCurrentInputConnection() || text.equals(provisional)
                || (provisional.isEmpty() && !ime.cursorCollapsed())) return;
        if (cleanup != null) {
            if (ime.board != null) ime.board.voiceTranscript(text);
            return;
        }
        if (voiceEditor.setComposingText(text, 1)) {
            if (provisional.isEmpty() && ime.cursorPos() >= 0) voiceAnchor = ime.cursorPos();
            provisional = text;
        }
        if (ime.board != null) ime.board.voiceTranscript(text);
    }

    private void finishOffline(SharedPreferences prefs, Microphone.Clip recording, String text, StringBuilder alternatives) {
        if (clip != recording || recording.cancelled) return;
        clip = null;
        streamSession = null;
        if (text == null) recording.cancel();
        if (text == null || text.isEmpty()) offline.close();
        boolean valid = OfflineVoice.enabled(prefs) && !ime.isPrivate() && ime.isShowing()
                && voiceEditor != null && voiceEditor == ime.getCurrentInputConnection();
        if (!valid || text == null || text.isEmpty()) {
            clearSpeech();
            if (valid) ime.notice(text == null ? "离线听写未完成，请检查离线包" : "没听清，请再说一次");
            ime.render();
            return;
        }
        text = SpeechText.technicalNames(text);
        boolean autoPolish = cleanup != null && cleanup.matches(Cloud.Target.dictation(prefs)) && !ime.isPrivate();
        boolean skipShort = autoPolish && prefs.getBoolean("offlinePolishSkipShort", true)
                && SpeechText.shouldSkipPolish(text);
        if (autoPolish && !skipShort) {
            String context = readPolishContext(prefs, voiceEditor);
            String hotwords = collectHotwords(prefs);
            startPolish(prefs, text, context, hotwords, alternatives == null ? "" : alternatives.toString());
            return;
        }
        // Keep composing active until commitText replaces it, including the last syllable.
        dropReceipt();
        // Short utterances still skip the network. Only format for the selected AI path.
        String shortText = skipShort && cleanup.provider == 1 ? SpeechNumbers.format(text) : text;
        commitSpeech(prefs, shortText);
        if (receipt != null) {
            if (!shortText.equals(text)) rememberOriginal(prefs, text);
            hint = VoiceHints.find(receipt, prefs.getString("offlineChoices", ""), readings);
            if (hint != null) {
                String[] base = receiptLabels(prefs);
                hintActions = new String[base.length + 1];
                hintActions[0] = "→" + hint.target;
                System.arraycopy(base, 0, hintActions, 1, base.length);
            }
        }
        resetVoiceState();
        ime.render();
    }

    private void startPolish(SharedPreferences prefs, String raw, String anchor, String hotwords, String candidates) {
        Cloud.Target target = cleanup;
        // The editor guard stays local even when the user declines sharing context.
        PendingPolish pending = new PendingPolish(prefs, raw, anchor);
        String context = prefs.getBoolean("polishContext", false) ? anchor : "";
        dropReceipt();
        polish = pending;
        resetVoiceState();
        ime.refreshTools();
        if (ime.board != null) ime.board.voiceTranscript(raw);
        ui.postDelayed(pending.timeout, 12000);
        new Thread(() -> {
            try {
                boolean deepSeek = target.provider == 1;
                String clues = deepSeek ? SpeechText.acousticClues(raw, candidates) : "";
                String draft = deepSeek ? SpeechNumbers.format(raw) : raw;
                String reply = pending.job.polishSpeech(target, draft, context, hotwords, clues);
                String out = SpeechText.technicalNames(deepSeek ? SpeechNumbers.checked(draft, reply, context, clues)
                        : SpeechText.sanitizePolished(raw, reply, context, clues));
                ui.post(() -> finishPolish(pending, out, null));
            } catch (Exception e) {
                String error = e instanceof Cloud.Status ? e.getMessage() : "AI 整理失败";
                ui.post(() -> finishPolish(pending, null, error));
            }
        }, "ink-polish").start();
    }

    private void clearSaved() {
        ui.removeCallbacks(expireSaved);
        savedText = savedPackage = null;
    }

    private boolean canRecover() {
        if (savedText == null || !ime.isShowing() || ime.isPrivate() || !ime.cursorCollapsed()) return false;
        EditorInfo info = ime.getCurrentInputEditorInfo();
        return info != null && savedPackage.equals(info.packageName) && savedField == info.fieldId;
    }

    void dismissReceipt() {
        if (receipt == null && canRecover()) clearSaved();
        dropReceipt();
    }

    private void saveInterrupted(PendingPolish pending) {
        polish = null;
        ui.removeCallbacks(pending.timeout);
        pending.job.cancel();
        if (pending.owner == null || pending.owner.isEmpty()) return;
        clearSaved();
        savedText = formatSpeech(pending.prefs, pending.raw);
        savedPackage = pending.owner;
        savedField = pending.field;
        ui.postDelayed(expireSaved, 120000);
    }

    private void finishPolish(PendingPolish pending, String out, String error) {
        if (polish != pending) return;
        ui.removeCallbacks(pending.timeout);
        if (out == null) pending.job.cancel();
        InputConnection c = pending.editor;
        if (!ime.isShowing() || ime.isPrivate() || c == null || c != ime.getCurrentInputConnection()
                || !ime.cursorAt(pending.cursor)
                || !pending.context.equals(readPolishContext(pending.prefs, c))) {
            saveInterrupted(pending);
            ime.render();
            return;
        }
        polish = null;
        if (!commitSpeech(pending.prefs, out == null ? pending.raw : out)) {
            saveInterrupted(pending);
        } else {
            if (receipt != null) rememberOriginal(pending.prefs, pending.raw);
            if (error != null) ime.notice(error + "，已使用原稿");
        }
        ime.render();
    }

    private void rememberOriginal(SharedPreferences prefs, String original) {
        String raw = formatSpeech(prefs, original);
        if (receipt.startsWith(" ") && !raw.startsWith(" ")) raw = " " + raw;
        if (!raw.equals(receipt)) rawBeforePolish = raw;
    }

    private static String collectHotwords(SharedPreferences prefs) {
        java.util.LinkedHashSet<String> set = new java.util.LinkedHashSet<>();
        if (prefs.getBoolean("offlineName", true)) set.add("轻言输入法");
        // Newly configured cleanup providers only receive their own hotwords.
        String[] keys = prefs.contains("polishProvider") ? new String[]{"offlineTerms"} : new String[]{"offlineTerms", "hotwords"};
        for (String key : keys) {
            String v = prefs.getString(key, "");
            if (v == null || v.isEmpty()) continue;
            for (String part : v.split("[,，、\\n\\r]+")) {
                String trimmed = part.trim();
                if (!trimmed.isEmpty()) set.add(trimmed);
            }
        }
        StringBuilder sb = new StringBuilder();
        for (String w : set) {
            if (sb.length() + w.length() + 1 > 240) break;
            if (sb.length() > 0) sb.append('，');
            sb.append(w);
        }
        return sb.toString();
    }

    private String readPolishContext(SharedPreferences prefs, InputConnection editor) {
        if (editor == null || (!prefs.getBoolean("cursorContext", true) && !prefs.getBoolean("polishContext", false))) return "";
        try {
            int keep = provisional.length();
            int limit = prefs.getBoolean("polishContext", false) ? 24 : 4;
            CharSequence before = editor.getTextBeforeCursor(keep + limit, 0);
            if (before == null) return "";
            String s = before.toString();
            if (keep > 0 && s.endsWith(provisional)) s = s.substring(0, s.length() - keep);
            s = s.trim();
            return s.length() > limit ? s.substring(s.length() - limit) : s;
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    private void capture(SharedPreferences prefs, Microphone.Clip recording) {
        microphone.execute(() -> {
            try {
                byte[] pcm = recording.capture(ime, volume -> ui.post(() -> {
                    if (clip != recording || ime.board == null) return;
                    if (recording.pauses != null && recording.live != null)
                        recording.pauses.meter(volume, provisional);
                    // First meter update follows the first valid PCM block.
                    if (!recording.ready && !recording.released && !recording.cancelled) {
                        recording.ready = true;
                        ime.tap(ime.board, false);
                        ime.board.voiceState();
                        if (recording.fromSpace && !recording.cancelHint) ime.board.audio(volume, "上滑取消");
                    }
                    ime.board.audio(volume, null);
                }), remain -> ui.post(() -> {
                    if (clip != recording || recording.released || recording.cancelled || ime.board == null) return;
                    if (!recording.cancelHint) ime.board.audio(0, "还剩 " + remain + " 秒");
                }));
                if (recording.cancelled) return;
                if (recording.offline) {
                    ui.post(() -> {
                        if (clip == recording && !recording.cancelled && streamSession != null)
                            streamSession.finish();
                    });
                    return;
                }
                boolean silent = SpaceHold.silent(pcm);
                ui.post(() -> {
                    if (clip != recording || recording.cancelled) return;
                    if (silent && provisional.isEmpty()) {
                        ime.cancelVoice();
                        return;
                    }
                    ime.refreshTools();
                    new Thread(() -> recognize(prefs, recording, pcm, recording.language, false), "ink-final").start();
                });
            } catch (Exception failure) {
                recording.cancel();
                ui.post(() -> {
                    if (clip != recording) return;
                    clip = null;
                    clearSpeech();
                    ime.render();
                    if (recording.offline) {
                        if (streamSession != null) streamSession.cancel();
                        streamSession = null;
                        offline.close();
                    }
                    // Stop can beat mic startup or the 120 ms minimum clip length.
                    if (recording.released && failure instanceof Microphone.ShortClip) return;
                    ime.notice(failure instanceof Microphone.RouteError
                            ? "蓝牙通话占用麦克风，请断开通话音频后重试"
                            : "未能完成听写，请检查麦克风或重试");
                });
            }
        });
    }
}
