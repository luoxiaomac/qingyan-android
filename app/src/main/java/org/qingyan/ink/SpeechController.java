// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.view.inputmethod.InputConnection;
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
    private OfflineVoice offline;
    private OfflineStream streamSession;
    private final Runnable expireWarm = this::discardWarm;

    private final Runnable startModel = this::warmIfHeld;
    private void warmIfHeld() {
        if (warm != null && ime.toolsAllowed()) prepareOfflinePanel();
    }
    void prepareSpace(boolean preRoll, boolean local) {
        discardWarm();
        if (ime.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != 0) return;
        Microphone.Clip pending = new Microphone.Clip();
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
    void prepareOfflinePanel() {
        if (clip != null) return;
        if (offline == null) offline = new OfflineVoice(ime);
        offline.prewarm();
    }
    private String receipt;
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

    boolean active() { return clip != null; }
    boolean hasProvisional() { return !provisional.isEmpty(); }
    boolean hasReceipt() { return receipt != null; }
    boolean editable() { return clip != null && clip.live != null && !clip.released; }
    boolean waiting() { return clip != null && clip.released; }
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
        if (receipt == null) return null;
        if (hintActions != null) return hintActions;
        return prefs.contains("secret") ? TRANSLATE_ACTIONS : SPEECH_ACTIONS;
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
        boolean streamWasActive = streamSession != null;
        if (streamSession != null) streamSession.cancel();
        streamSession = null;
        if (streamWasActive && offline != null) offline.close();
        discardWarm();
        if (recovery != null) { recovery.dismiss(); recovery = null; }
        if (clip != null) clip.cancel();
        clearSpeech();
        clip = null;
    }

    void shutdown() {
        cancelAll();
        releaseIdleModel();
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
        Microphone.Clip recording = fromSpace && warm != null ? warm : new Microphone.Clip();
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
        if (local) {
            if (offline == null) offline = new OfflineVoice(ime);
            offline.warm();
            if (readings == null && !prefs.getString("offlineChoices", "").isEmpty()) {
                new Thread(() -> {
                    try (java.io.InputStream in = ime.getAssets().open("voice.bin")) {
                        readings = VoiceHints.load(in);
                    } catch (java.io.IOException ignored) { /* exact aliases still work */ }
                }, "ink-voice-readings").start();
            }
            boolean boost = prefs.getBoolean("offlineName", true);
            String hints = prefs.getString("offlineTerms", "");
            OfflineStream session = new OfflineStream(
                    (audio, itn, reply) -> offline.recognize(audio, boost, hints, itn, reply),
                    prefs.getBoolean("offlineItn", true),
                    text -> previewOffline(recording, text),
                    text -> finishOffline(prefs, recording, text));
            streamSession = session;
            recording.localFrames = frame -> ui.post(() -> {
                if (clip == recording && !recording.cancelled) session.accept(frame);
            });
        } else if (prefs.getInt("speech", 0) != 0) {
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
        String source = receipt;
        int end = receiptEnd;
        InputConnection c = receiptEditor;
        VoiceHints choice = index == 0 ? hint : null;
        if (hintActions != null) index--;
        dropReceipt();
        ime.refreshTools();
        if (choice != null) {
            replaceSpeech(c, source, end, choice.result);
            return;
        }
        if (index == 2 && prefs.contains("secret")) {
            if (speechMatches(c, source, end))
                ime.sendCloud(task -> task.rewrite(prefs, source, 0), null, t -> replaceSpeech(c, source, end, t));
            return;
        }
        if (index == 3) {
            if (speechMatches(c, source, end))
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

    private void commitSpeech(SharedPreferences prefs, String text) {
        if (prefs.getBoolean("speechClean", false)) text = SpeechText.clean(text);
        if (prefs.getBoolean("trimSpeechEnd", true)) text = SpeechText.trimEnding(text);
        else if (prefs.getBoolean("speechPunctuation", false)) text = SpeechText.punctuate(text);
        int start = provisional.isEmpty() ? ime.cursorPos() : voiceAnchor;
        InputConnection c = ime.getCurrentInputConnection();
        ime.resetBoundary();
        String written = ime.writeText(text);
        if (written != null && start >= 0 && c != null && written.length() <= 2048 && !ime.isPrivate()) {
            // The live transcript is composing text, not an additional prefix.
            if (!provisional.isEmpty()) ime.trackCursor(start + written.length());
            rememberSpeech(c, written);
        }
        ime.refreshTools();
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
                    if (prefs.getInt("speech", 0) != 0) retry.live = new LiveSpeech(prefs, t -> {});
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
                    ime.sendCloud(task -> task.transcribe(prefs, pcm), hint -> retrySpeech(prefs, pcm, "", lang, hint),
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
                || voiceEditor != ime.getCurrentInputConnection()
                || (provisional.isEmpty() && !ime.cursorCollapsed())) return;
        text = SpeechText.restore(text);
        if (text.equals(provisional)) return;
        if (voiceEditor.setComposingText(text, 1)) {
            if (provisional.isEmpty() && ime.cursorPos() >= 0) voiceAnchor = ime.cursorPos();
            provisional = text;
        }
        if (ime.board != null) ime.board.voiceTranscript(text);
    }

    private void finishOffline(SharedPreferences prefs, Microphone.Clip recording, String text) {
        if (clip != recording || recording.cancelled) return;
        clip = null;
        streamSession = null;
        if (text == null) recording.cancel();
        if (text != null) text = SpeechText.restore(text);
        if (text == null || text.isEmpty()) offline.close();
        boolean valid = OfflineVoice.enabled(prefs) && !ime.isPrivate() && ime.isShowing()
                && voiceEditor != null && voiceEditor == ime.getCurrentInputConnection();
        if (!valid || text == null || text.isEmpty()) {
            clearSpeech();
            if (valid) ime.notice(text == null ? "离线听写未完成，请检查离线包" : "没听清，请再说一次");
        } else {
            // Keep composing active until commitText replaces it, including the last syllable.
            dropReceipt();
            commitSpeech(prefs, text);
            if (receipt != null) {
                hint = VoiceHints.find(receipt, prefs.getString("offlineChoices", ""), readings);
                if (hint != null) {
                    String[] base = receiptLabels(prefs);
                    hintActions = new String[base.length + 1];
                    hintActions[0] = "→" + hint.target;
                    System.arraycopy(base, 0, hintActions, 1, base.length);
                }
            }
            resetVoiceState();
        }
        ime.render();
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
