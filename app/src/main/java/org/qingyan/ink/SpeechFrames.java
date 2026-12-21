// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.function.Consumer;

/** Owned by the capture thread. Send the pre-roll once, in the same frames as live PCM. */
final class SpeechFrames extends ByteArrayOutputStream {
    private static final int FRAME=1280;
    private int sent;
    void drain(Consumer<byte[]> sink,boolean last) {
        while(count-sent>=FRAME || (last && sent<count)) {
            int end=Math.min(count,sent+FRAME);
            sink.accept(Arrays.copyOfRange(buf,sent,end));
            sent=end;
        }
    }
}
