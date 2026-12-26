// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.app.Service;
import android.os.*;
import android.content.Intent;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import org.qingyan.offline.VoiceModel;

/** Optional engine. Loading and inference live in a separate private process. */
public final class QwenService extends Service {
    private static native long load(String file,boolean vivo);
    private static native int cpu();
    private static native void unload(long model);
    private static native long allocate();
    private static native void drop(long feed);
    private static native void push(long feed,byte[] pcm,int offset,int count,boolean last);
    private static native void cancel(long feed);
    private native boolean run(long model,long feed,int ticket);
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService lane=Executors.newSingleThreadExecutor();
    private long model,feed;
    private Messenger endpoint,receiver;
    private int serial,total;
    private boolean closed,finishing,available;

    static boolean bundled(android.content.Context c){
        return new File(c.getApplicationInfo().nativeLibraryDir,"libqyqwendot.so").isFile();
    }
    private static String backend(android.content.Context c) {
        if(Build.VERSION.SDK_INT<28 || !bundled(c))return null;
        try {
            System.loadLibrary("ink");
            int kind=cpu();
            return kind==2?"qyqwen":kind==1?"qyqwendot":null;
        }catch(LinkageError unavailable){return null;}
    }
    static boolean supported(android.content.Context c){return backend(c)!=null;}
    @Override public void onCreate(){
        super.onCreate();
        if(OfflineVoice.hasLocalModel(this,VoiceModel.QWEN)){
            try{System.loadLibrary(backend(this));available=true;}catch(LinkageError ignored){}
        }
        String path=OfflineVoice.modelFile(this,VoiceModel.QWEN).getAbsolutePath();
        boolean vivo=Build.VERSION.SDK_INT>=31 && "V2337A".equals(Build.MODEL)
                && "SM8650".equalsIgnoreCase(Build.SOC_MODEL);
        if(available)lane.execute(()->model=load(path,vivo));
        endpoint=new Messenger(new Handler(Looper.getMainLooper(),this::dispatch));
    }
    @Override public IBinder onBind(Intent in){return endpoint.getBinder();}
    private boolean dispatch(Message m){
        if(closed||m.sendingUid!=android.os.Process.myUid()||m.replyTo==null)return true;
        if(m.what==1){
            if(receiver!=null)fail();
            receiver=m.replyTo;
            long handle=available?allocate():0;
            if(handle==0){fail();return true;}
            feed=handle;int ticket=++serial;total=0;finishing=false;
            lane.execute(()->{
                boolean ok=model!=0 && run(model,handle,ticket);
                // Same main queue as push/cancel; no other owner may free this handle.
                ui.post(()->{
                    if(feed==handle){
                        feed=0;
                        if(!ok&&serial==ticket)fail();
                    }
                    drop(handle);
                });
            });
        }else if(feed!=0&&m.replyTo.equals(receiver)){
            if(m.what==4){abort();}
            if(m.what==2&&!finishing){
                byte[] block=m.getData().getByteArray("pcm");
                if(block==null||block.length<2||(block.length&1)!=0||block.length>8192
                        ||block.length>OfflineStream.LIMIT-total){fail();return true;}
                total+=block.length;
                push(feed,block,0,block.length,false);
            }
            if(m.what==3&&!finishing){
                if(total<3840){fail();return true;}
                finishing=true;push(feed,null,0,0,true);
            }
        }
        return true;
    }
    private void event(int ticket,byte[] data,boolean last){
        String text=new String(data,StandardCharsets.UTF_8);
        ui.post(()->{
            if(receiver==null||serial!=ticket||closed||(!last&&finishing))return;
            respond(last,text);
        });
    }
    private void respond(boolean last,String text){
        if(receiver==null)return;
        Message answer=Message.obtain(null,last?2:1);
        if(text!=null)answer.getData().putString("text",text);
        try{receiver.send(answer);}catch(RemoteException ignored){abort();return;}
        if(last)receiver=null;
    }
    private void fail(){respond(true,null);abort();}
    private void abort(){
        if(feed!=0)cancel(feed);
        feed=0;serial++;receiver=null;
    }
    @Override public void onDestroy(){
        closed=true;abort();
        lane.execute(()->{if(model!=0)unload(model);});
        lane.shutdown();
        super.onDestroy();
    }
}
