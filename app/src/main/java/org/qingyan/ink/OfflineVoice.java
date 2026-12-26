// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.content.*;
import org.qingyan.offline.VoiceModel;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.*;
import java.io.File;
import java.io.IOException;
import java.util.function.Consumer;

/** UI-thread owner of a signed, optional, local recognizer. Never retries through a cloud route. */
final class OfflineVoice {
    static final String MODEL="offlineModel";
    final VoiceModel model;
    final QwenClient qwen;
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
        final boolean boost, itn, preview;
        final String terms;
        final Consumer<String> done;
        final StringBuilder alternatives;
        volatile Messenger previewReply;
        boolean sent;
        volatile boolean cancelled;
        Request(byte[] pcm,boolean boost,String terms,boolean itn,boolean preview,StringBuilder alternatives,Consumer<String> done) {
            this.alternatives=alternatives;
            this.preview=preview;
            this.itn=itn;this.terms=terms;this.pcm=pcm;this.boost=boost;this.done=done;
        }
    }
    OfflineVoice(Context context){this(context,selected(Cloud.prefs(context)));}
    OfflineVoice(Context context, VoiceModel model){app=context.getApplicationContext();this.model=model;qwen=model==VoiceModel.QWEN?new QwenClient(app):null;}
    static VoiceModel selected(SharedPreferences p){
        if(VoiceModel.QWEN.name().equals(p.getString(MODEL,"")))return VoiceModel.QWEN;
        return VoiceModel.PARA.name().equals(p.getString(MODEL,""))?VoiceModel.PARA:VoiceModel.SENSE;
    }
    static SharedPreferences.Editor select(SharedPreferences.Editor edit, VoiceModel model, boolean polish){
        return edit.putString(MODEL,model.name()).putBoolean(KEY,true)
                .putBoolean("offlinePolish",polish && model!=VoiceModel.QWEN);
    }
    static File modelFile(Context c, VoiceModel model){return new File(c.getFilesDir(),"voice/"+model.file);}
    static boolean hasLocalModel(Context c, VoiceModel model){
        if(model==VoiceModel.QWEN && !QwenService.supported(c))return false;
        return hasFile(c,model);
    }
    static boolean hasFile(Context c,VoiceModel model){
        File f=modelFile(c,model);
        return f.isFile() && (model==VoiceModel.QWEN?f.length()==QwenPack.INSTALLED:f.length()>=MIN_MODEL_BYTES);
    }
    static boolean removeLocalModel(Context c, VoiceModel model){
        File f=modelFile(c,model);
        return !f.exists() || f.delete();
    }
    static boolean enabled(SharedPreferences p){return p.getBoolean(KEY,false);}
    static boolean configured(SharedPreferences p){return enabled(p)||p.contains("voiceSecret");}
    static boolean hasExtension(Context c){
        PackageManager pm=c.getPackageManager();
        try {
            ServiceInfo s=pm.getServiceInfo(SERVICE,0);
            return s.enabled && !s.exported && s.applicationInfo.enabled &&
                    pm.checkSignatures(c.getPackageName(),PACKAGE)==PackageManager.SIGNATURE_MATCH;
        } catch(PackageManager.NameNotFoundException | SecurityException absent){return false;}
    }
    static boolean installed(Context c){
        return installed(c,selected(Cloud.prefs(c)));
    }
    static boolean installed(Context c, VoiceModel model){
        return hasLocalModel(c,model) || (model==VoiceModel.SENSE && hasExtension(c));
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
        if(client.qwen!=null){
            client.qwen.start(s->{},text->{
                client.close();
                status.accept(text==null?"离线自检失败":"模型运行正常 · "+(SystemClock.elapsedRealtime()-start)+" ms");
            });
            client.qwen.accept(signal);
            client.qwen.finish();
            return;
        }
        client.recognize(signal,false,text->{
            client.close();
            status.accept(text==null?"离线自检失败":"模型运行正常 · "+(SystemClock.elapsedRealtime()-start)+" ms");
        });
    }
    void prewarm(){
        if(qwen!=null){qwen.warm();return;}
        if(pending==null && warm()) ui.postDelayed(idle,IDLE_MS);
    }
    boolean warm(){
        if(qwen!=null)return qwen.warm();
        ui.removeCallbacks(idle);
        if(binding!=null)return true;
        if(!installed(app,model))return false;
        ServiceConnection conn=new ServiceConnection(){
            public void onServiceConnected(ComponentName name,IBinder binder){
                if(binding!=this)return;
                if(!SERVICE.equals(name)||!installed(app,model)){finish(null);return;}
                remote=new Messenger(binder);
                if(pending!=null)send();
                else {
                    Message warm=Message.obtain(null,2);
                    warm.getData().putBoolean("para",model==VoiceModel.PARA);
                    try {remote.send(warm);} catch(RemoteException gone){finish(null);}
                }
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
        recognize(pcm,boost,"",false,null,done);
    }
    void interruptPreview(){
        Request r=pending;
        if(r==null || r.previewReply==null || remote==null)return;
        Message stop=Message.obtain(null,3);
        stop.replyTo=r.previewReply;
        try {remote.send(stop);} catch(RemoteException ignored){} // normal reply/timeout still applies
    }
    void recognize(byte[] pcm,boolean boost,String terms,boolean itn,StringBuilder alternatives,Consumer<String> done){
        recognize(pcm,boost,terms,itn,false,alternatives,done);
    }
    void recognize(byte[] pcm,boolean boost,String terms,boolean itn,boolean preview,StringBuilder alternatives,Consumer<String> done){
        if(qwen!=null || pending!=null || pcm.length<3840 || pcm.length>480000 || (pcm.length&1)!=0 || !warm()){
            done.accept(null);return;
        }
        pending=new Request(pcm,boost,terms,itn,preview,alternatives,done);
        ui.postDelayed(timeout,12000);
        send();
    }
    private void send(){
        Request r=pending;
        if(remote==null || r==null || r.sent)return;
        r.sent=true;
        Messenger target=remote;
        Messenger reply=new Messenger(new Handler(ui.getLooper(),msg->{
            if(pending==r && msg.what==1) {
                String text=msg.getData().getString("text");
                String extra=msg.getData().getString("alternatives","");
                if(text!=null && r.alternatives!=null && !extra.isEmpty()
                        && r.alternatives.length()+extra.length()<=240) {
                    if(r.alternatives.length()>0)r.alternatives.append('；');
                    r.alternatives.append(extra);
                }
                finish(text);
            }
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
                    m.getData().putBoolean("para",model==VoiceModel.PARA);
                    if(r.itn)m.getData().putBoolean("itn",true);
                    if(r.alternatives!=null)m.getData().putBoolean("alternatives",true);
                    if(!r.terms.isEmpty())m.getData().putString("terms",r.terms);
                    m.replyTo=reply;
                    if(r.preview)m.getData().putBoolean("preview",true);
                    target.send(m);
                    if(r.preview)r.previewReply=reply;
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
        if(qwen!=null)qwen.close();
        if(pending!=null) pending.cancelled=true;
        pending=null;
        ui.removeCallbacks(timeout);
        ui.removeCallbacks(idle);
        if(binding!=null)app.unbindService(binding);
        binding=null;
        remote=null;
    }
}
