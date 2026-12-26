// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;
import android.view.MotionEvent;
import android.view.animation.DecelerateInterpolator;

/** The original hold stays on KeyGrid. The next tap ends hands-free dictation. */
final class VoiceOverlay extends View {
    private static final int CANCEL_RED = 0xffe5484d;
    private static final int CANCEL_RED_DEEP = 0xffb82c32;

    private final QingyanService ime;
    private final Appearance theme;
    private final float unit;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.text.TextPaint textPaint = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Path waveBack = new Path();
    private final Path waveFront = new Path();
    private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final DecelerateInterpolator easeOut = new DecelerateInterpolator(2.0f);

    private boolean active, cancelling, waiting, starting;
    private float targetAmp = 0.18f, amp = 0.18f;
    private float cancelMix = 0f;
    private float phase = 0f;
    private long startedAt;
    private String transcript = "";
    private boolean animating, polishing, hybrid;
    private long polishStarted;
    private int transcriptWidth;
    private String shown = "";
    private int shaderW, shaderH, shaderMixKey = -1;
    private Shader backWaveShader, frontWaveShader, orbShader;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!animating || !isShown()) { animating = false; return; }
            phase += 0.052f;
            amp += (targetAmp - amp) * 0.18f;
            float wantCancel = cancelling ? 1f : 0f;
            cancelMix += (wantCancel - cancelMix) * 0.22f;
            if (Math.abs(wantCancel - cancelMix) < 0.01f) cancelMix = wantCancel;
            invalidate();
            postOnAnimation(this);
        }
    };

    VoiceOverlay(QingyanService ime, Appearance theme) {
        super(ime);
        this.ime = ime;
        this.theme = theme;
        this.unit = getResources().getDisplayMetrics().density;
        setVisibility(GONE);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        // The original hold belongs to KeyGrid. Consume all unrelated contacts.
        return true;
    }

    void show(boolean cancel, boolean wait, boolean start) {
        boolean newlyShown = !active;
        active = true;
        cancelling = cancel;
        waiting = wait;
        starting = start;
        if (!polishing && ime.polishingVoice()) polishStarted = SystemClock.uptimeMillis();
        polishing = ime.polishingVoice();
        hybrid = ime.hybridRecording();
        if (wait) targetAmp = 0.08f;
        setContentDescription(polishing ? "AI 整理中，可点用原稿" : wait ? "正在识别"
                : cancel ? "松开取消" : hybrid ? "松手整理，上滑取消" : "松手上屏，上滑取消");
        if (newlyShown) {
            transcript = "";
            targetAmp = 0.22f;
            amp = 0.22f;
            cancelMix = cancel ? 1f : 0f;
            startedAt = SystemClock.uptimeMillis();
            setVisibility(VISIBLE);
            animate().cancel();
            if (ValueAnimator.areAnimatorsEnabled()) {
                setAlpha(0f);
                animate().alpha(1f)
                        .setDuration(210).setInterpolator(easeOut).start();
            } else {
                setAlpha(1f);
                setScaleX(1f);
                setScaleY(1f);
                setTranslationY(0f);
            }
            startLoop();
        } else {
            if (!animating) startLoop();
            invalidate();
        }
    }

    void hide() {
        if (!active) return;
        active = false;
        animating = false;
        removeCallbacks(tick);
        animate().cancel();
        transcript = shown = "";
        transcriptWidth = 0;
        polishing = false;
        if (ValueAnimator.areAnimatorsEnabled() && getVisibility() == VISIBLE) {
            animate().alpha(0f).setDuration(110)
                    .withEndAction(() -> { if (!active) setVisibility(GONE); }).start();
        } else {
            setVisibility(GONE);
        }
    }

    void updateLevel(int level) {
        if (!active) return;
        targetAmp = Math.max(0.16f, Math.min(1f, level / 9500f));
        invalidate();
    }

    void setTranscript(String text) {
        if (!active) return;
        String next = text == null ? "" : text;
        if (!next.equals(transcript)) {
            transcript = next;
            transcriptWidth = 0;
            invalidate();
        }
    }

    private void startLoop() {
        if (animating || !ValueAnimator.areAnimatorsEnabled()) return;
        animating = true;
        postOnAnimation(tick);
    }

    @Override protected void onDetachedFromWindow() {
        animating = false;
        removeCallbacks(tick);
        animate().cancel();
        super.onDetachedFromWindow();
    }

    private static int blend(int a, int b, float t) {
        int aA = Color.alpha(a), aR = Color.red(a), aG = Color.green(a), aB = Color.blue(a);
        int bA = Color.alpha(b), bR = Color.red(b), bG = Color.green(b), bB = Color.blue(b);
        return Color.argb(
                Math.round(aA + (bA - aA) * t),
                Math.round(aR + (bR - aR) * t),
                Math.round(aG + (bG - aG) * t),
                Math.round(aB + (bB - aB) * t));
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00ffffff) | (Math.max(0, Math.min(255, alpha)) << 24);
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;

        int accent = blend(theme.accent, CANCEL_RED, cancelMix);
        int orbTop = blend(theme.orbTop, CANCEL_RED, cancelMix);
        int orbBot = blend(theme.orbBottom, CANCEL_RED_DEEP, cancelMix);

        // 1. Frosted surface backdrop + crisp top accent hairline
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(theme.surface);
        c.drawRect(0, 0, w, h, paint);
        paint.setColor(withAlpha(accent, 95));
        c.drawRect(0, 0, w, Math.max(1f, unit * 1.2f), paint);

        // 2. Bottom fluid multi-harmonic sine waves
        float waveBaseY = h * 0.78f;
        float maxLift = h * (0.07f + 0.14f * amp);
        float cx = w * 0.5f;
        float cy = h * 0.45f;
        float orbR = Math.min(unit * 31f, h * 0.19f);
        int mixKey = Math.round(cancelMix * 32f);
        if (w != shaderW || h != shaderH || mixKey != shaderMixKey) {
            shaderW = w; shaderH = h; shaderMixKey = mixKey;
            float waveTop = waveBaseY - h * 0.21f;
            backWaveShader = new LinearGradient(0, waveTop, 0, h,
                    withAlpha(accent, theme.dark ? 52 : 40), withAlpha(accent, 10), Shader.TileMode.CLAMP);
            frontWaveShader = new LinearGradient(0, waveTop, 0, h,
                    withAlpha(accent, theme.dark ? 96 : 74), withAlpha(accent, 22), Shader.TileMode.CLAMP);
            orbShader = new LinearGradient(cx, cy - orbR, cx, cy + orbR, orbTop, orbBot, Shader.TileMode.CLAMP);
        }

        buildWave(waveBack, w, h, waveBaseY - unit * 4f, maxLift * 0.85f, phase * 0.78f + 1.4f, 1.35f);
        paint.setShader(backWaveShader);
        c.drawPath(waveBack, paint);

        buildWave(waveFront, w, h, waveBaseY + unit * 2f, maxLift, phase, 1.75f);
        paint.setShader(frontWaveShader);
        c.drawPath(waveFront, paint);
        paint.setShader(null);

        // 3. Center orb + 3 expanding (or collapsing on cancel) sound ripples
        float elapsed = (SystemClock.uptimeMillis() - startedAt) / 1000f;
        float speed = 0.85f + amp * 0.55f;
        float maxExtra = unit * (18f + amp * 16f);

        paint.setStyle(Paint.Style.STROKE);
        for (int i = 0; !polishing && i < 3; i++) {
            float t = (elapsed * speed + i / 3f) % 1f;
            float progress = cancelMix > 0.45f ? (1f - t) : t;
            float rr = orbR + progress * maxExtra;
            int alpha = Math.round((1f - progress) * (theme.dark ? 115 : 95));
            paint.setColor(withAlpha(accent, alpha));
            paint.setStrokeWidth(unit * (2.2f - 1.4f * progress));
            c.drawCircle(cx, cy, rr, paint);
        }

        // Soft ambient glow behind orb
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(withAlpha(accent, Math.round(34 + 38 * amp)));
        c.drawCircle(cx, cy, orbR + unit * (3f + 4f * amp), paint);

        // Main gradient orb
        paint.setShader(orbShader);
        c.drawCircle(cx, cy, orbR, paint);
        paint.setShader(null);

        // Top specular rim
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, unit * 1.1f));
        paint.setColor(0x40ffffff);
        c.drawCircle(cx, cy, orbR - unit * 0.6f, paint);

        // Animated 5-bar voice equalizer inside orb
        paint.setColor(Color.WHITE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(orbR * 0.11f);
        if (polishing) {
            drawThinking(c, paint, cx, cy, orbR, elapsed);
        } else for (int i = -2; i <= 2; i++) {
            float weight = 1f - Math.abs(i) * 0.22f;
            float osc = 0.65f + 0.35f * (float) Math.sin(phase * 2.4f + i * 1.1f);
            float barH = orbR * (waiting ? 0.12f : Math.max(0.11f, amp * 0.42f * weight * osc));
            float bx = cx + i * orbR * 0.24f;
            c.drawLine(bx, cy - barH, bx, cy + barH, paint);
        }

        // 4. Optional live transcript above orb
        if (!transcript.isEmpty() && !cancelling) {
            textPaint.setTypeface(medium);
            textPaint.setTextSize(unit * 14f);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setColor(theme.ink);
            if (w != transcriptWidth) {
                transcriptWidth = w;
                shown = android.text.TextUtils.ellipsize(transcript, textPaint,
                        Math.max(0f, w - unit * 36f), android.text.TextUtils.TruncateAt.START).toString();
            }
            float ty = Math.max(unit * 22f, cy - orbR - unit * 16f);
            c.drawText(shown, cx, ty, textPaint);
        }

        // 5. Status pill below orb
        String pillText = polishing ? (SystemClock.uptimeMillis() - polishStarted < 2500
                ? "AI 正在整理" : "仍在整理 · 可用原稿")
                : waiting ? "正在识别…"
                : cancelling ? "松开取消录音"
                : starting ? "正在启动麦克风…"
                : hybrid ? "松手整理 · 上滑取消" : "松手上屏 · 上滑取消";
        textPaint.setTypeface(medium);
        textPaint.setTextSize(unit * 12.5f);
        textPaint.setTextAlign(Paint.Align.CENTER);
        float textW = textPaint.measureText(pillText);
        float pillW = textW + unit * 26f;
        float pillH = unit * 28f;
        float pillY = Math.min(h - pillH - unit * 12f, cy + orbR + unit * 20f);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(withAlpha(accent, cancelling ? 48 : 34));
        c.drawRoundRect(cx - pillW * 0.5f, pillY, cx + pillW * 0.5f, pillY + pillH, pillH * 0.5f, pillH * 0.5f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, unit * 0.8f));
        paint.setColor(withAlpha(accent, cancelling ? 130 : 72));
        c.drawRoundRect(cx - pillW * 0.5f, pillY, cx + pillW * 0.5f, pillY + pillH, pillH * 0.5f, pillH * 0.5f, paint);

        textPaint.setColor(cancelling ? CANCEL_RED : accent);
        float baseline = pillY + pillH * 0.5f - (textPaint.ascent() + textPaint.descent()) * 0.5f;
        c.drawText(pillText, cx, baseline, textPaint);
    }

    // Same time-based motion for the space overlay and the dedicated voice panel.
    static void drawThinking(Canvas c, Paint p, float cx, float cy, float r, float seconds) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(r * .06f);
        float arc = r * .77f;
        c.drawArc(cx-arc, cy-arc, cx+arc, cy+arc, seconds*225f, 108f, false, p);
        p.setStyle(Paint.Style.FILL);
        for (int i = -1; i <= 1; i++) {
            float wave = (float) Math.sin(seconds * 6.3f - i * .95f);
            c.drawCircle(cx + i*r*.32f, cy - wave*r*.09f, r*(.094f + .018f*wave), p);
        }
    }

    private void buildWave(Path path, int w, int h, float baseY, float lift, float p, float freq) {
        path.reset();
        path.moveTo(0, h);
        int steps = 28;
        for (int i = 0; i <= steps; i++) {
            float frac = i / (float) steps;
            float x = frac * w;
            float env = (float) Math.sin(frac * Math.PI);
            float y = baseY - env * lift * (
                    0.55f * (float) Math.sin(frac * Math.PI * 2f * freq + p)
                    + 0.30f * (float) Math.sin(frac * Math.PI * 3.4f - p * 1.3f)
                    + 0.15f * (float) Math.cos(frac * Math.PI * 5f + p * 0.7f));
            path.lineTo(x, y);
        }
        path.lineTo(w, h);
        path.close();
    }
}
