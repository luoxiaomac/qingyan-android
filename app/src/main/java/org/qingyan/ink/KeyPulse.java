// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.HapticFeedbackConstants;
import android.view.View;

// Cache the effect, never the global feedback preference. On Android 15 the
// platform keyboard action owns the separate keyboard vibration setting.
final class KeyPulse {
    private final Vibrator motor;
    private VibrationEffect heavy, crisp;
    KeyPulse(QingyanService ime) {
        motor=ime.getSystemService(Vibrator.class);
        if(motor==null || !motor.hasVibrator()) return;
        try {
            if(Build.VERSION.SDK_INT>=31 && motor.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_THUD))
                heavy=VibrationEffect.startComposition().addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD,1,0).compose();
            else if(Build.VERSION.SDK_INT>=29)
                heavy=VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK);
            else heavy=VibrationEffect.createOneShot(14,VibrationEffect.DEFAULT_AMPLITUDE);
        } catch(RuntimeException ignored) { heavy=null; }
        // A short full-strength click stays distinct during a burst of letters.
        if(Build.VERSION.SDK_INT>=29) try {
            crisp=VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK);
        } catch(RuntimeException ignored) { crisp=null; }
    }
    // Android 15's keyboard setting may be unavailable on vendor builds.
    // A missing value must leave the decision to KEYBOARD_PRESS.
    private boolean customAllowed(View v) {
        if(Build.VERSION.SDK_INT<35) return true;
        try {
            return android.provider.Settings.System.getInt(v.getContext().getContentResolver(),
                    "keyboard_vibration_enabled",-1)==1;
        } catch(RuntimeException ignored) { return false; }
    }
    void play(View v,int mode,boolean tick,boolean rapid) {
        if(mode==0 || !v.isHapticFeedbackEnabled() || !v.isShown()) return;
        if(mode==2 && !tick && heavy!=null && customAllowed(v)) {
            try {
                if(android.provider.Settings.System.getInt(v.getContext().getContentResolver(),
                        android.provider.Settings.System.HAPTIC_FEEDBACK_ENABLED,1)==0) return;
                VibrationEffect effect=rapid && crisp!=null ? crisp:heavy;
                if(Build.VERSION.SDK_INT>=33)
                    motor.vibrate(effect,android.os.VibrationAttributes.createForUsage(android.os.VibrationAttributes.USAGE_TOUCH));
                else motor.vibrate(effect,new android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
                return;
            } catch(RuntimeException ignored) { heavy=null; }
        }
        v.performHapticFeedback(Build.VERSION.SDK_INT>=35 || tick ?
                HapticFeedbackConstants.KEYBOARD_PRESS : HapticFeedbackConstants.VIRTUAL_KEY);
    }
}
