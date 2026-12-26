// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.content.*;
import android.os.*;
import java.util.ArrayDeque;
import java.util.function.Consumer;

/** IME main thread. Only this recording's reply binder may edit its composition. */
final class QwenClient {
    private final Context app;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ArrayDeque<byte[]> queue=new ArrayDeque<>();
    private final Runnable idle=this::close;
    private final Runnable timeout=()->end(null);
    private ServiceConnection conn;
    private Messenger worker,reply;
    private Consumer<String> interim,result;
    private int bytes,sequence;
    private boolean ended,sent;
    QwenClient(Context c){app=c.getApplicationContext();}
    boolean warm(){
        if(!OfflineVoice.hasLocalModel(app,org.qingyan.offline.VoiceModel.QWEN))return false;
        ui.removeCallbacks(idle);
        if(result==null)ui.postDelayed(idle,60000);
        if(conn!=null)return true;
        ServiceConnection binding=new ServiceConnection(){
            @Override public void onServiceConnected(ComponentName name,IBinder binder){
                if(conn!=this)return;
                worker=new Messenger(binder);
                flush();
            }
            void gone(){if(conn==this)end(null);}
            @Override public void onServiceDisconnected(ComponentName name){gone();}
            @Override public void onBindingDied(ComponentName name){gone();}
            @Override public void onNullBinding(ComponentName name){gone();}
        };
        try {
            if(app.bindService(new Intent(app,QwenService.class),binding,Context.BIND_AUTO_CREATE)){
                conn=binding;return true;
            }
        }catch(RuntimeException ignored){}
        return false;
    }
    void start(Consumer<String> preview,Consumer<String> done){
        cancel();
        interim=preview;result=done;final int ticket=++sequence;
        reply=new Messenger(new Handler(ui.getLooper()){
            @Override public void handleMessage(Message m){
                if(result==null || ticket!=sequence || m.sendingUid!=android.os.Process.myUid())return;
                String s=m.getData().getString("text");
                if(m.what==2)end(s);
                else if(m.what==1 && !ended && s!=null && !s.isEmpty())interim.accept(s);
            }
        });
        ui.postDelayed(timeout,95000);
        if(warm())flush();else ui.post(()->{if(result==done)end(null);});
    }
    void accept(byte[] pcm){
        if(result==null || ended)return;
        if(pcm.length==0)return;
        if((pcm.length&1)!=0 || pcm.length>OfflineStream.LIMIT-bytes){end(null);return;}
        bytes+=pcm.length;
        for(int i=0;i<pcm.length;i+=8192)
            queue.add(java.util.Arrays.copyOfRange(pcm,i,Math.min(pcm.length,i+8192)));
        flush();
    }
    void finish(){
        if(ended||result==null)return;
        ended=true;
        if(bytes<3840){end("");return;}
        ui.removeCallbacks(timeout);ui.postDelayed(timeout,35000);
        flush();
    }
    private void send(int what,byte[] data)throws RemoteException {
        Message m=Message.obtain(null,what);
        if(data!=null)m.getData().putByteArray("pcm",data);
        m.replyTo=reply;
        worker.send(m);
    }
    private void flush(){
        if(result==null||worker==null)return;
        try{
            if(!sent){send(1,null);sent=true;}
            while(!queue.isEmpty())send(2,queue.remove());
            if(ended)send(3,null);
        }catch(RemoteException | RuntimeException e){end(null);}
    }
    private void end(String text){
        Consumer<String> callback=result;
        if(text==null)close();else cancel();
        if(callback!=null)callback.accept(text);
    }
    void cancel(){
        ui.removeCallbacks(timeout);ui.removeCallbacks(idle);
        if(sent&&worker!=null)try{send(4,null);}catch(RemoteException|RuntimeException ignored){}
        reply=null;interim=null;result=null;bytes=0;ended=sent=false;queue.clear();
        if(conn!=null)ui.postDelayed(idle,60000);
    }
    void close(){
        cancel();ui.removeCallbacks(idle);
        if(conn!=null)try{app.unbindService(conn);}catch(IllegalArgumentException ignored){}
        worker=null;conn=null;
    }
}
