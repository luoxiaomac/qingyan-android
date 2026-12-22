// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.content.SharedPreferences;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.HapticFeedbackConstants;
import android.view.View;

// Cache per-tier effects, never the global feedback preference. On Android 15 the
// platform keyboard action owns the separate keyboard vibration setting.
final class KeyPulse {
    static final int DEFAULT_LEVEL = 6;
    static final String[] LABELS = {
        "震动 · 关闭",
        "震动 · 1 档 很轻 (35%)",
        "震动 · 2 档 轻柔 (55%)",
        "震动 · 3 档 适中 (75%)",
        "震动 · 4 档 清脆 (92%)",
        "震动 · 5 档 硬件清脆",
        "震动 · 6 档 扎实（系统原生）"
    };
    private static final float[] SCALES = {0f, 0.35f, 0.55f, 0.75f, 0.92f, 1.00f, 1.00f};
    private static final long[] FALLBACK_MS = {0L, 8L, 9L, 10L, 11L, 13L, 15L};

    static int level(SharedPreferences prefs) {
        if (!prefs.contains("pulseV2")) {
            int legacy = prefs.getInt("pulse", -1);
            if (legacy == 0) return 0;
            return DEFAULT_LEVEL;
        }
        int v = prefs.getInt("pulse", DEFAULT_LEVEL);
        return v >= 0 && v < LABELS.length ? v : DEFAULT_LEVEL;
    }

    private final Vibrator motor;
    private final VibrationEffect[] primary = new VibrationEffect[SCALES.length];
    private final VibrationEffect[] rapidFx = new VibrationEffect[SCALES.length];
    private final VibrationEffect[] tickFx = new VibrationEffect[SCALES.length];
    private boolean usable;

    KeyPulse(QingyanService ime) {
        motor = ime.getSystemService(Vibrator.class);
        if (motor == null || !motor.hasVibrator()) return;
        usable = true;
        boolean hasClick = false, hasLowTick = false, hasTick = false;
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                hasClick = motor.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK);
                hasLowTick = motor.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_LOW_TICK);
                hasTick = motor.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK);
            } catch (RuntimeException ignored) {}
        }
        boolean ampControl = Build.VERSION.SDK_INT >= 26 && motor.hasAmplitudeControl();
        for (int i = 1; i < SCALES.length; i++) {
            float scale = SCALES[i];
            int amp = ampControl ? Math.max(25, Math.min(255, Math.round(scale * 255f)))
                    : VibrationEffect.DEFAULT_AMPLITUDE;
            try {
                if (i == 5 && Build.VERSION.SDK_INT >= 29) {
                    primary[i] = VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK);
                    rapidFx[i] = primary[i];
                    tickFx[i] = VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK);
                } else if (Build.VERSION.SDK_INT >= 31 && hasClick) {
                    primary[i] = VibrationEffect.startComposition()
                            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, scale, 0).compose();
                    rapidFx[i] = primary[i];
                    int tickPrim = hasTick ? VibrationEffect.Composition.PRIMITIVE_TICK
                            : (hasLowTick ? VibrationEffect.Composition.PRIMITIVE_LOW_TICK
                                    : VibrationEffect.Composition.PRIMITIVE_CLICK);
                    tickFx[i] = VibrationEffect.startComposition()
                            .addPrimitive(tickPrim, Math.max(0.22f, scale * 0.78f), 0).compose();
                } else if (Build.VERSION.SDK_INT >= 29 && i >= 4) {
                    primary[i] = VibrationEffect.createPredefined(
                            i >= 5 ? VibrationEffect.EFFECT_HEAVY_CLICK : VibrationEffect.EFFECT_CLICK);
                    rapidFx[i] = VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK);
                    tickFx[i] = VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK);
                } else if (ampControl) {
                    primary[i] = VibrationEffect.createOneShot(FALLBACK_MS[i], amp);
                    rapidFx[i] = VibrationEffect.createOneShot(Math.max(6L, FALLBACK_MS[i] - 3L), amp);
                    tickFx[i] = VibrationEffect.createOneShot(7L, Math.max(20, Math.round(amp * 0.75f)));
                } else {
                    primary[i] = VibrationEffect.createOneShot(FALLBACK_MS[i], VibrationEffect.DEFAULT_AMPLITUDE);
                    rapidFx[i] = primary[i];
                    tickFx[i] = VibrationEffect.createOneShot(7L, VibrationEffect.DEFAULT_AMPLITUDE);
                }
            } catch (RuntimeException ignored) {
                primary[i] = rapidFx[i] = tickFx[i] = null;
            }
        }
    }

    // Android 15's keyboard setting may be unavailable on vendor builds.
    // A missing value must leave the decision to KEYBOARD_PRESS.
    private boolean customAllowed(View v) {
        if (Build.VERSION.SDK_INT < 35) return true;
        try {
            return android.provider.Settings.System.getInt(v.getContext().getContentResolver(),
                    "keyboard_vibration_enabled", -1) == 1;
        } catch (RuntimeException ignored) { return false; }
    }

    void play(View v, int mode, boolean tick, boolean rapid) {
        if (mode <= 0 || !v.isHapticFeedbackEnabled() || !v.isShown()) return;
        int tier = Math.min(mode, SCALES.length - 1);
        if (tier == DEFAULT_LEVEL) {
            v.performHapticFeedback(Build.VERSION.SDK_INT >= 27 ?
                    HapticFeedbackConstants.KEYBOARD_PRESS : HapticFeedbackConstants.KEYBOARD_TAP);
            return;
        }
        VibrationEffect effect = tick ? tickFx[tier] : (rapid ? rapidFx[tier] : primary[tier]);
        if (usable && effect != null && customAllowed(v)) {
            try {
                if (android.provider.Settings.System.getInt(v.getContext().getContentResolver(),
                        android.provider.Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 0) return;
                if (Build.VERSION.SDK_INT >= 33)
                    motor.vibrate(effect, android.os.VibrationAttributes.createForUsage(
                            android.os.VibrationAttributes.USAGE_TOUCH));
                else motor.vibrate(effect, new android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
                return;
            } catch (RuntimeException ignored) { usable = false; }
        }
        v.performHapticFeedback(Build.VERSION.SDK_INT >= 27 ?
                HapticFeedbackConstants.KEYBOARD_PRESS : HapticFeedbackConstants.KEYBOARD_TAP);
    }
}
