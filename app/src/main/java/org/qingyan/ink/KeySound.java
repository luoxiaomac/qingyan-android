// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Zero-asset, procedurally synthesized low-latency mechanical key sound engine.
 * Prepares static AudioTrack pools on a background thread so keypresses never stall the UI.
 */
final class KeySound {
    static final String[] LABELS = {
        "按键音 · 关闭",
        "按键音 · 茶轴",
        "按键音 · 麻将音",
        "按键音 · 水滴"
    };

    private static final int RATE = 44100;
    private static final int POOL = 3;
    private final AudioManager audio;
    private final ExecutorService loader = Executors.newSingleThreadExecutor(r -> new Thread(r, "ink-sound"));
    private final AudioTrack[] tracks = new AudioTrack[POOL];
    private volatile int desiredStyle;
    private int loadedStyle = -1;
    private int cursor;
    private boolean released;

    KeySound(Context context) {
        audio = context.getSystemService(AudioManager.class);
    }

    void configure(int style) {
        int clamped = (style >= 0 && style < LABELS.length) ? style : 0;
        desiredStyle = clamped;
        loader.execute(() -> sync(clamped));
    }

    // Settings preview waits off the UI thread for this exact style to finish loading.
    void preview(int style) {
        configure(style);
        if (style > 0) loader.execute(() -> {
            if (desiredStyle == style && audio != null && audio.getRingerMode() == AudioManager.RINGER_MODE_NORMAL)
                playLoaded(style);
        });
    }

    void play(int style) {
        if (style <= 0 || style >= LABELS.length || audio == null) return;
        if (audio.getRingerMode() != AudioManager.RINGER_MODE_NORMAL) return;
        if (desiredStyle != style) configure(style);
        playLoaded(style);
    }

    private void playLoaded(int style) {
        synchronized (this) {
            if (released || desiredStyle != style || loadedStyle != style) return;
            AudioTrack t = tracks[cursor];
            cursor = (cursor + 1) % POOL;
            if (t == null || t.getState() != AudioTrack.STATE_INITIALIZED) return;
            try {
                if (t.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) t.stop();
                t.reloadStaticData();
                t.play();
            } catch (RuntimeException ignored) {}
        }
    }

    void release() {
        desiredStyle = 0;
        synchronized (this) {
            released = true;
            releaseTracksLocked();
        }
        loader.shutdownNow();
    }

    private void sync(int style) {
        if (style <= 0) {
            synchronized (this) { releaseTracksLocked(); }
            return;
        }
        synchronized (this) {
            if (released || style != desiredStyle || loadedStyle == style) return;
        }
        short[] pcm = synthesize(style);
        int bytes = pcm.length * 2;
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
        AudioFormat fmt = new AudioFormat.Builder()
                .setSampleRate(RATE)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build();
        AudioTrack[] built = new AudioTrack[POOL];
        int ready = 0;
        for (int i = 0; i < POOL; i++) {
            try {
                AudioTrack t = new AudioTrack.Builder()
                        .setAudioAttributes(attrs)
                        .setAudioFormat(fmt)
                        .setBufferSizeInBytes(bytes)
                        .setTransferMode(AudioTrack.MODE_STATIC)
                        .build();
                if (t.getState() == AudioTrack.STATE_INITIALIZED) {
                    t.write(pcm, 0, pcm.length);
                    t.setVolume(0.55f);
                    built[i] = t;
                    ready++;
                } else {
                    t.release();
                }
            } catch (RuntimeException ignored) {}
        }
        synchronized (this) {
            if (released || style != desiredStyle || ready == 0) {
                for (AudioTrack t : built) if (t != null) try { t.release(); } catch (RuntimeException ignored) {}
                return;
            }
            releaseTracksLocked();
            System.arraycopy(built, 0, tracks, 0, POOL);
            loadedStyle = style;
            cursor = 0;
        }
    }

    private void releaseTracksLocked() {
        loadedStyle = -1;
        for (int i = 0; i < POOL; i++) {
            if (tracks[i] != null) {
                try { tracks[i].release(); } catch (RuntimeException ignored) {}
                tracks[i] = null;
            }
        }
    }

    private static short[] synthesize(int style) {
        int ms = style == 2 ? 18 : style == 3 ? 16 : 14;
        int n = RATE * ms / 1000;
        short[] out = new short[n];
        Random rng = new Random(style * 1337L + 7L);
        double lp = 0.0;
        for (int i = 0; i < n; i++) {
            double t = (double) i / RATE;
            double attack = Math.min(1.0, i / (RATE * 0.0008));
            double s;
            if (style == 1) {
                double noise = rng.nextDouble() * 2.0 - 1.0;
                lp = lp * 0.72 + noise * 0.28;
                double body = Math.sin(2.0 * Math.PI * 195.0 * t) * Math.exp(-t * 210.0);
                double click = Math.sin(2.0 * Math.PI * 640.0 * t) * Math.exp(-t * 420.0);
                double transientNoise = lp * Math.exp(-t * 580.0);
                s = (body * 0.55 + click * 0.30 + transientNoise * 0.45) * attack;
            } else if (style == 2) {
                double noise = rng.nextDouble() * 2.0 - 1.0;
                lp = lp * 0.80 + noise * 0.20;
                double f1 = 290.0 + 70.0 * Math.exp(-t * 320.0);
                double thock = Math.sin(2.0 * Math.PI * f1 * t) * Math.exp(-t * 170.0);
                double over = Math.sin(2.0 * Math.PI * 820.0 * t) * Math.exp(-t * 380.0);
                s = (thock * 0.68 + over * 0.24 + lp * Math.exp(-t * 620.0) * 0.22) * attack;
            } else {
                double freq = 860.0 + 540.0 * (1.0 - Math.exp(-t * 140.0));
                s = Math.sin(2.0 * Math.PI * freq * t) * Math.exp(-t * 190.0) * attack * 0.72;
            }
            int v = (int) Math.round(Math.max(-1.0, Math.min(1.0, s)) * 22000.0);
            out[i] = (short) v;
        }
        return out;
    }
}
