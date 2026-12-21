// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.io.IOException;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** One utterance, one terminal value. A failed branch cannot suppress the other. */
final class SpeechRace {
    private final CompletableFuture<String> chosen=new CompletableFuture<>();
    private final AtomicInteger left=new AtomicInteger(2);
    SpeechRace(CompletableFuture<String> live,CompletableFuture<String> sentence) {
        live.whenComplete(this::accept);
        sentence.whenComplete(this::accept);
    }
    private void accept(String value,Throwable error) {
        if(error==null && value!=null && !value.trim().isEmpty()) chosen.complete(value);
        else if(left.decrementAndGet()==0) chosen.completeExceptionally(new IOException());
    }
    String await() throws Exception { return chosen.get(9,TimeUnit.SECONDS); }
}
