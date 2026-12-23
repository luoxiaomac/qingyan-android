// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.PersistableBundle;

/** Owns clipboard observation, 60s OTP detection, smart clip extraction, and session history. */
final class ClipboardController {
    private final Handler ui;
    private final Clips clips;
    private final Runnable onChange;
    private ClipboardManager manager;
    private SharedPreferences prefs;
    private boolean tracking;
    private String otp;
    private Clips.Hint smart;
    private String replySource;
    private String[] replyActions;

    String[] replyLabels() {
        return replySource() == null ? null : replyActions;
    }
    private long codeStamp, smartStamp, replyStamp, lastClip = -1, usedCode = -1, usedSmart = -1, usedReply = -1, checkedClip = -1;
    private boolean allowRead;

    private final Runnable expire = this::onExpire;
    private final Runnable delayedRead = this::read;
    private final ClipboardManager.OnPrimaryClipChangedListener copied = this::read;

    ClipboardController(Handler ui, Clips clips, Runnable onChange) {
        this.ui = ui;
        this.clips = clips;
        this.onChange = onChange;
    }

    private void onExpire() {
        smart = null;
        otp = null;
        replySource = null;
        onChange.run();
    }

    void attach(ClipboardManager manager, SharedPreferences prefs) {
        this.manager = manager;
        this.prefs = prefs;
    }

    boolean historyEnabled() {
        return prefs != null && prefs.getBoolean("clips", false);
    }

    String otp() { return otp; }

    String[] smartLabels() {
        return otp == null && smart != null ? smart.labels : null;
    }

    String replySource() {
        return otp == null && smart == null ? replySource : null;
    }

    String consumeReply() {
        if (replySource == null) return null;
        String src = replySource;
        usedReply = replyStamp;
        checkedClip = replyStamp;
        ui.removeCallbacks(expire);
        replySource = null;
        return src;
    }

    void dismissReply() {
        if (replySource == null) return;
        usedReply = replyStamp;
        checkedClip = replyStamp;
        ui.removeCallbacks(expire);
        replySource = null;
    }

    String consumeOtp() {
        if (otp == null) return null;
        String code = otp;
        usedCode = codeStamp;
        checkedClip = codeStamp;
        ui.removeCallbacks(expire);
        smart = null;
        otp = null;
        replySource = null;
        onChange.run();
        return code;
    }

    String consumeSmart(int index) {
        if (smart == null || index < 0 || index >= smart.values.length) return null;
        String value = smart.values[index];
        usedSmart = smartStamp;
        checkedClip = smartStamp;
        ui.removeCallbacks(expire);
        smart = null;
        return value;
    }

    void dismissSmart() {
        if (smart == null) return;
        usedSmart = smartStamp;
        checkedClip = smartStamp;
        ui.removeCallbacks(expire);
        smart = null;
    }

    void onSettingsChanged() {
        checkedClip = -1;
        if (!historyEnabled()) clips.clear();
    }

    void track(boolean showing, boolean privateField) {
        if (manager == null || prefs == null) return;
        boolean wantReply = prefs.getBoolean("aiReply", true) && prefs.contains("secret");
        boolean allow = showing && !privateField && (historyEnabled()
                || prefs.getBoolean("codes", true)
                || prefs.getBoolean("smartClip", false)
                || wantReply);
        allowRead = allow;
        if (tracking && !allow) manager.removePrimaryClipChangedListener(copied);
        if (!tracking && allow) manager.addPrimaryClipChangedListener(copied);
        tracking = allow;
        if (allow) {
            read();
            // Android 10+ may grant IME clipboard focus a frame after onStartInputView.
            ui.removeCallbacks(delayedRead);
            if (otp == null && smart == null && replySource == null) ui.postDelayed(delayedRead, 180);
        } else {
            ui.removeCallbacks(delayedRead);
            ui.removeCallbacks(expire);
            expire.run();
        }
    }

    private void read() {
        if (!allowRead || !tracking || manager == null || prefs == null) return;
        ui.removeCallbacks(expire);
        String prevOtp = otp;
        Clips.Hint prevSmart = smart;
        String prevReply = replySource;
        otp = null;
        smart = null;
        replySource = null;
        try {
            ClipDescription description = manager.getPrimaryClipDescription();
            if (description != null && !sensitive(description)) {
                long stamp = description.getTimestamp();
                boolean save = historyEnabled() && stamp != lastClip;
                long age = System.currentTimeMillis() - stamp;
                boolean fresh = age >= 0 && age < 60000;
                boolean replyFresh = age >= 0 && age < 120000;
                boolean wantReply = prefs.getBoolean("aiReply", true) && prefs.contains("secret");
                if (!save && (fresh || replyFresh)) {
                    if (fresh && prevOtp != null && stamp == codeStamp && prefs.getBoolean("codes", true) && stamp != usedCode) {
                        otp = prevOtp;
                        ui.postDelayed(expire, 60000 - age);
                        onChange.run();
                        return;
                    }
                    if (fresh && prevSmart != null && stamp == smartStamp && prefs.getBoolean("smartClip", false) && stamp != usedSmart) {
                        smart = prevSmart;
                        ui.postDelayed(expire, 60000 - age);
                        onChange.run();
                        return;
                    }
                    if (replyFresh && prevReply != null && stamp == replyStamp && wantReply && stamp != usedReply) {
                        replySource = prevReply;
                        ui.postDelayed(expire, 120000 - age);
                        onChange.run();
                        return;
                    }
                }
                boolean detect = fresh && prefs.getBoolean("codes", true) && stamp != usedCode && stamp != checkedClip;
                boolean extract = fresh && prefs.getBoolean("smartClip", false) && stamp != usedSmart && stamp != checkedClip;
                boolean reply = replyFresh && wantReply && stamp != usedReply && stamp != checkedClip;
                if (save || extract || detect || reply) {
                    ClipData data = manager.getPrimaryClip();
                    if (data != null && data.getItemCount() >= 1 && !sensitive(data.getDescription())
                            && data.getDescription().getTimestamp() == stamp) {
                        ClipData.Item first = data.getItemAt(0);
                        CharSequence value = first.getText();
                        if (value == null) value = first.getHtmlText();
                        if (save) { clips.add(value); lastClip = stamp; }
                        String trimmed = value == null ? "" : value.toString().trim();
                        if (detect && trimmed.length() <= 120) otp = CodeHint.find(value);
                        if (extract && otp == null) {
                            smart = Clips.hint(value);
                            smartStamp = stamp;
                        }
                        if (reply && otp == null && smart == null && !Clips.isSecret(value) && CodeHint.find(value) == null) {
                            if (trimmed.length() >= 4 && trimmed.length() <= 1200
                                    && !trimmed.matches("https?://\\S+")
                                    && !trimmed.matches("[0-9\\s+-]+")) {
                                replySource = trimmed;
                                // Keep action identity separate from the transient preview.
                                replyActions = new String[]{"粘贴", "AI 怎么回"};
                                replyStamp = stamp;
                            }
                        }
                        if (otp != null || smart != null) {
                            codeStamp = stamp;
                            ui.postDelayed(expire, 60000 - age);
                        } else if (replySource != null) {
                            codeStamp = stamp;
                            ui.postDelayed(expire, 120000 - age);
                        } else if ((detect || extract || reply) && age >= 0) {
                            checkedClip = stamp;
                        }
                    }
                }
            }
        } catch (SecurityException ignored) {}
        onChange.run();
    }

    void clear() {
        ui.removeCallbacks(delayedRead);
        ui.removeCallbacks(expire);
        if (tracking && manager != null) {
            manager.removePrimaryClipChangedListener(copied);
            tracking = false;
        }
        allowRead = false;
        otp = null;
        smart = null;
        replySource = null;
        clips.clear();
    }

    static boolean sensitive(ClipDescription description) {
        PersistableBundle extras = description.getExtras();
        return extras != null && extras.getBoolean("android.content.extra.IS_SENSITIVE");
    }
}
