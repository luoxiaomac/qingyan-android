// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

// Activity and IME share one process. All edits run on its main looper.
// Serialize only after a pause, never queue stale writes behind a deletion.
final class LearningStore {
    private static final Handler main=new Handler(Looper.getMainLooper());
    private static final Executor writer=Executors.newSingleThreadExecutor(r->new Thread(r,"ink-learning"));
    private static final Personal data=new Personal();
    private static SharedPreferences prefs;
    private static long revision;
    private static boolean dirty;
    private static final Runnable flush=LearningStore::flush;

    static Personal get(SharedPreferences source) {
        if(prefs==null) {
            prefs=source;
            data.load(prefs.getString("personal",""));
        }
        return data;
    }

    static void changed() {
        revision++;
        dirty=true;
        main.removeCallbacks(flush);
        main.postDelayed(flush,600);
    }

    static void flush() {
        if(!dirty) return;
        dirty=false;
        main.removeCallbacks(flush);
        long ticket=revision;
        Personal copy=data.snapshot();
        writer.execute(()->{
            String encoded=copy.save();
            main.post(()->{
                if(ticket==revision) prefs.edit().putString("personal",encoded).apply();
            });
        });
    }

    // User-requested deletions must supersede pending writes even on an
    // immediate activity exit. No disk I/O is performed synchronously here.
    static void deleted(boolean clearAll) {
        revision++;
        dirty=false;
        main.removeCallbacks(flush);
        SharedPreferences.Editor edit=prefs.edit();
        if(clearAll) {
            data.load("");
            edit.remove("personal").remove("touchBias").remove("recentSymbols").remove("recentEmojis");
        } else edit.putString("personal",data.save());
        String event=clearAll?"personalClear":"personalEdit";
        edit.putInt(event,prefs.getInt(event,0)+1).apply();
    }
}
