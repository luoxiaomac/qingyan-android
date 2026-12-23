// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.content.*;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.*;
import java.io.File;
import java.io.IOException;
import java.util.function.Consumer;

/** UI-thread owner of a signed, optional, local recognizer. Never retries through a cloud route. */
final class OfflineVoice {
    static final String KEY="offlineVoice";
    static final String PACKAGE="org.qingyan.offline";
    static final long MODEL_LIMIT=300L<<20;
    private static final long MIN_MODEL_BYTES=100_000_000L;
    private static final ComponentName SERVICE=new ComponentName("org.qingyan.ink",PACKAGE+".DecoderService");
    private final Context app;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private ServiceConnection binding;
    private Messenger remote;
    private Request pending;
    private static final long IDLE_MS=60000;
    private final Runnable idle=this::close;
    private final Runnable timeout=()->finish(null);
    private static final class Request {
        final byte[] pcm;
        final boolean boost, itn;
        final String terms;
        final Consumer<String> done;
        boolean sent;
        volatile boolean cancelled;
        Request(byte[] pcm,boolean boost,String terms,boolean itn,Consumer<String> done) {
            this.itn=itn;this.terms=terms;this.pcm=pcm;this.boost=boost;this.done=done;
        }
    }
    OfflineVoice(Context context){app=context.getApplicationContext();}
    static File modelFile(Context c){return new File(c.getFilesDir(),"voice/model.int8.onnx");}
    static boolean hasLocalModel(Context c){
        File f=modelFile(c);
        return f.isFile() && f.length()>=MIN_MODEL_BYTES;
    }
    static boolean removeLocalModel(Context c){
        File f=modelFile(c);
        return !f.exists() || f.delete();
    }
    static boolean enabled(SharedPreferences p){return p.getBoolean(KEY,false);}
    static boolean configured(SharedPreferences p){return enabled(p)||p.contains("voiceSecret");}
    static boolean supportsTerms(Context c){
        if(hasLocalModel(c))return true;
        try {return c.getPackageManager().getPackageInfo(PACKAGE,0).versionCode>=2;}
        catch(PackageManager.NameNotFoundException missing){return false;}
    }
    static boolean hasExtension(Context c){
        PackageManager pm=c.getPackageManager();
        try {
            ServiceInfo s=pm.getServiceInfo(SERVICE,0);
            return s.enabled && !s.exported && s.applicationInfo.enabled &&
                    pm.checkSignatures(c.getPackageName(),PACKAGE)==PackageManager.SIGNATURE_MATCH;
        } catch(PackageManager.NameNotFoundException | SecurityException absent){return false;}
    }
    static boolean installed(Context c){
        if(hasLocalModel(c))return true;
        return hasExtension(c);
    }
    static void probe(Context context,Consumer<String> status){
        OfflineVoice client=new OfflineVoice(context);
        // Exercise the full inference pipeline without a microphone or recorded audio.
        byte[] signal = new byte[32000];
        for (int i=0;i<16000;i++) {
            int sample=(int)(1024*Math.sin(i*0.17));
            signal[2*i]=(byte)sample;
            signal[2*i+1]=(byte)(sample>>8);
        }
        long start=SystemClock.elapsedRealtime();
        client.recognize(signal,false,text->{
            client.close();
            status.accept(text==null?"离线自检失败":"模型运行正常 · "+(SystemClock.elapsedRealtime()-start)+" ms");
        });
    }
    void prewarm(){
        if(pending==null && warm()) ui.postDelayed(idle,IDLE_MS);
    }
    boolean warm(){
        ui.removeCallbacks(idle);
        if(binding!=null)return true;
        if(!installed(app))return false;
        ServiceConnection conn=new ServiceConnection(){
            public void onServiceConnected(ComponentName name,IBinder binder){
                if(binding!=this)return;
                if(!SERVICE.equals(name)||!installed(app)){finish(null);return;}
                remote=new Messenger(binder);
                send();
            }
            public void onServiceDisconnected(ComponentName name){if(binding==this)finish(null);}
            public void onBindingDied(ComponentName name){onServiceDisconnected(name);}
            public void onNullBinding(ComponentName name){onServiceDisconnected(name);}
        };
        try {
            if(app.bindService(new Intent().setComponent(SERVICE),conn,Context.BIND_AUTO_CREATE)){
                binding=conn;
                return true;
            }
        } catch(SecurityException ignored){}
        try {app.unbindService(conn);}catch(IllegalArgumentException ignored){}
        return false;
    }
    void recognize(byte[] pcm,boolean boost,Consumer<String> done){
        recognize(pcm,boost,"",false,done);
    }
    void recognize(byte[] pcm,boolean boost,String terms,boolean itn,Consumer<String> done){
        if(pending!=null || pcm.length<3840 || pcm.length>480000 || (pcm.length&1)!=0 || !warm()){
            done.accept(null);return;
        }
        pending=new Request(pcm,boost,terms,itn,done);
        ui.postDelayed(timeout,12000);
        send();
    }
    private void send(){
        Request r=pending;
        if(remote==null || r==null || r.sent)return;
        r.sent=true;
        Messenger target=remote;
        Messenger reply=new Messenger(new Handler(ui.getLooper(),msg->{
            if(pending==r && msg.what==1)finish(msg.getData().getString("text"));
            return true;
        }));
        new Thread(()->{
            try {
                ParcelFileDescriptor[] pipe=ParcelFileDescriptor.createPipe();
                try(ParcelFileDescriptor reader=pipe[0];
                    ParcelFileDescriptor writer=pipe[1]){
                    if(r.cancelled)return;
                    java.io.FileDescriptor fd=writer.getFileDescriptor();
                    android.system.Os.fcntlInt(fd,android.system.OsConstants.F_SETFL,
                            android.system.Os.fcntlInt(fd,android.system.OsConstants.F_GETFL,0)
                                    | android.system.OsConstants.O_NONBLOCK);
                    Message m=Message.obtain(null,1,r.pcm.length,r.boost?1:0);
                    m.getData().putParcelable("pcm",reader);
                    if(r.itn)m.getData().putBoolean("itn",true);
                    if(!r.terms.isEmpty())m.getData().putString("terms",r.terms);
                    m.replyTo=reply;
                    target.send(m);
                    reader.close();
                    // Avoid a stuck writer when a cancelled decoder stops draining its pipe.
                    android.system.StructPollfd writable=new android.system.StructPollfd();
                    writable.fd=fd;
                    writable.events=(short)android.system.OsConstants.POLLOUT;
                    android.system.StructPollfd[] waitFor={writable};
                    int pos=0;
                    while(pos<r.pcm.length && !r.cancelled){
                        try {
                            pos+=android.system.Os.write(fd,r.pcm,pos,r.pcm.length-pos);
                        } catch(android.system.ErrnoException blocked) {
                            if(blocked.errno!=android.system.OsConstants.EAGAIN) throw blocked;
                            android.system.Os.poll(waitFor,40);
                        }
                    }
                }
            } catch(IOException | RemoteException | RuntimeException | android.system.ErrnoException failed){
                ui.post(()->{if(pending==r)finish(null);});
            }
        },"offline-pcm").start();
    }
    private void finish(String text){
        Request r=pending;
        if(r!=null) r.cancelled=true;
        pending=null;
        ui.removeCallbacks(timeout);
        if(text==null)close();
        else ui.postDelayed(idle,IDLE_MS);
        if(r!=null)r.done.accept(text);
    }
    void close(){
        if(pending!=null) pending.cancelled=true;
        pending=null;
        ui.removeCallbacks(timeout);
        ui.removeCallbacks(idle);
        if(binding!=null)app.unbindService(binding);
        binding=null;
        remote=null;
    }
}
