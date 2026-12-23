// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

/** Delay is fixed on DOWN. Moving, multitouch or releasing disarms the hold. */
final class SpaceHold {
    // PCM16 LE. Only suppress near-digital silence, not quiet speech or short words.
    static boolean silent(byte[] pcm) {
        for (int i=1; i<pcm.length; i+=2) {
            int sample=(pcm[i]<<8) | (pcm[i-1]&255);
            if (Math.abs(sample)>=32) return false;
        }
        return true;
    }
    static boolean needsSetup(boolean recording,boolean canStart) {
        return !recording && !canStart;
    }
    // The initial press never submits, regardless of duration or incidental movement.
    static boolean finishPanel(boolean armed,boolean second) {
        return armed || second;
    }

    static boolean stopTarget(float x,float y,float width,float height,float density) {
        float radius=Math.min(31*density,height*.19f);
        float dx=Math.abs(x-width*.5f), dy=y-height*.45f;
        // The stop orb and the label beneath it share one thumb-sized target.
        return dx<=48*density && dy>=-radius-10*density && dy<=radius+54*density;
    }
    static int delay(int mode,long now,long lastLetter) {
        boolean typing=lastLetter>0 && now>=lastLetter && now-lastLetter<400;
        switch(mode) {
            case 0: return typing?320:120;
            case 2: return typing?500:400;
            default: return typing?380:220;
        }
    }
}
