// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

/** Delay is fixed on DOWN. Moving, multitouch or releasing disarms the hold. */
final class SpaceHold {
    static boolean needsSetup(boolean recording,boolean canStart) {
        return !recording && !canStart;
    }
    static boolean finishPanel(boolean armed,boolean second,boolean dragged,boolean held,long elapsed) {
        return armed || second || dragged || held || elapsed>=320;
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
