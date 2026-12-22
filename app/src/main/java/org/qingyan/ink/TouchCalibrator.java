// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

/** Lightweight local per-key touch-center EMA bias calibrator for 26-key letters. */
final class TouchCalibrator {
    private static final float ALPHA = 0.06f;
    private static final float MAX_BIAS = 0.16f;
    private final float[] bx = new float[26];
    private final float[] by = new float[26];
    private int dirty;

    void load(String data) {
        clear();
        if (data == null || data.isEmpty()) return;
        String[] parts = data.split(";");
        for (int i = 0; i < Math.min(26, parts.length); i++) {
            String[] xy = parts[i].split(",");
            if (xy.length != 2) continue;
            try {
                bx[i] = clamp(Float.parseFloat(xy[0]));
                by[i] = clamp(Float.parseFloat(xy[1]));
            } catch (NumberFormatException ignored) {}
        }
    }

    String save() {
        dirty = 0;
        StringBuilder sb = new StringBuilder(260);
        for (int i = 0; i < 26; i++) {
            if (i > 0) sb.append(';');
            sb.append(Math.round(bx[i] * 1000f) / 1000f)
              .append(',')
              .append(Math.round(by[i] * 1000f) / 1000f);
        }
        return sb.toString();
    }

    void clear() {
        java.util.Arrays.fill(bx, 0f);
        java.util.Arrays.fill(by, 0f);
        dirty = 0;
    }

    float biasX(char c) { return c >= 'a' && c <= 'z' ? bx[c - 'a'] : 0f; }
    float biasY(char c) { return c >= 'a' && c <= 'z' ? by[c - 'a'] : 0f; }

    /** Record a clean confirmed tap offset normalized to [-0.5, 0.5] of key size. */
    boolean record(char c, float normDx, float normDy) {
        if (c < 'a' || c > 'z') return false;
        if (!Float.isFinite(normDx) || !Float.isFinite(normDy)) return false;
        if (Math.abs(normDx) > 0.42f || Math.abs(normDy) > 0.42f) return false;
        int idx = c - 'a';
        bx[idx] = clamp(bx[idx] + ALPHA * (normDx - bx[idx]));
        by[idx] = clamp(by[idx] + ALPHA * (normDy - by[idx]));
        return ++dirty >= 24;
    }

    private static float clamp(float v) {
        if(!Float.isFinite(v)) return 0f;
        return Math.max(-MAX_BIAS, Math.min(MAX_BIAS, v));
    }
}
