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
    private long codeStamp, smartStamp, replyStamp, lastClip = -1, usedCode = -1, usedSmart = -1, usedReply = -1, checkedClip = -1;
    private boolean allowRead;

    private final Runnable expire = this::onExpire;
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
        boolean wantReply = prefs.getBoolean("aiReply", false) && prefs.contains("secret");
        boolean allow = showing && !privateField && (historyEnabled()
                || prefs.getBoolean("codes", true)
                || prefs.getBoolean("smartClip", false)
                || wantReply);
        allowRead = allow;
        if (tracking && !allow) manager.removePrimaryClipChangedListener(copied);
        if (!tracking && allow) manager.addPrimaryClipChangedListener(copied);
        tracking = allow;
        if (allow) read();
        else {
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
                boolean wantReply = prefs.getBoolean("aiReply", false) && prefs.contains("secret");
                if (!save && fresh) {
                    if (prevOtp != null && stamp == codeStamp && prefs.getBoolean("codes", true) && stamp != usedCode) {
                        otp = prevOtp;
                        ui.postDelayed(expire, 60000 - age);
                        onChange.run();
                        return;
                    }
                    if (prevSmart != null && stamp == smartStamp && prefs.getBoolean("smartClip", false) && stamp != usedSmart) {
                        smart = prevSmart;
                        ui.postDelayed(expire, 60000 - age);
                        onChange.run();
                        return;
                    }
                    if (prevReply != null && stamp == replyStamp && wantReply && stamp != usedReply) {
                        replySource = prevReply;
                        ui.postDelayed(expire, 60000 - age);
                        onChange.run();
                        return;
                    }
                }
                boolean detect = prefs.getBoolean("codes", true) && stamp != usedCode && stamp != checkedClip;
                boolean extract = prefs.getBoolean("smartClip", false) && stamp != usedSmart && stamp != checkedClip;
                boolean reply = wantReply && stamp != usedReply && stamp != checkedClip;
                if (save || ((extract || detect || reply) && fresh)) {
                    ClipData data = manager.getPrimaryClip();
                    if (data != null && data.getItemCount() == 1 && !sensitive(data.getDescription())
                            && data.getDescription().getTimestamp() == stamp) {
                        CharSequence value = data.getItemAt(0).getText();
                        if (save) { clips.add(value); lastClip = stamp; }
                        if (detect && fresh) otp = CodeHint.find(value);
                        if (extract && fresh && otp == null) {
                            smart = Clips.hint(value);
                            smartStamp = stamp;
                        }
                        if (reply && fresh && otp == null && smart == null && value != null) {
                            String s = value.toString().trim();
                            if (s.length() >= 4 && s.length() <= 300
                                    && !s.startsWith("http://") && !s.startsWith("https://")
                                    && !s.matches("[0-9\\s+-]+")) {
                                replySource = s;
                                replyStamp = stamp;
                            }
                        }
                        if (otp != null || smart != null || replySource != null) {
                            codeStamp = stamp;
                            ui.postDelayed(expire, 60000 - age);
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

    private static boolean sensitive(ClipDescription description) {
        PersistableBundle extras = description.getExtras();
        return extras != null && extras.getBoolean("android.content.extra.IS_SENSITIVE");
    }
}
