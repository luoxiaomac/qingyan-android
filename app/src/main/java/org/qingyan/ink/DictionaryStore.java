// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.content.Context;
import org.qingyan.offline.VoiceModel;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.system.Os;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

// One worker owns dictionary files, validation, mappings and index construction.
// A transfer writes only to incoming/pack.part. The UI thread owns listener,
// prepared, active and job state. Workers never hold an activity.
final class DictionaryStore {
    interface Listener { void switchTo(Session next); }
    interface Status { void display(String message, boolean busy, boolean external, boolean grammar); }
    private static final Executor worker = Executors.newSingleThreadExecutor();
    private static final Handler main = new Handler(Looper.getMainLooper());
    static final int LEXICON=0, GRAMMAR=1;
    private static final int[] LIMIT={128<<20,512<<20};
    private static final String[] suffix={".qyd",".gram"};
    private static int active;
    private static Listener listener;
    private static Status observer;
    private static Session prepared;
    private static boolean started, busy, initializing;
    private static PackDownload download;
    private static String progress;
    private static int percent;
    private static Runnable afterLoad;
    // Accessed only on the dictionary worker.
    private static boolean installed, cleaned;
    private static String current = "内置词典";
    private static String message = current;

    static void observe(Context context, Status status) {
        observer = status;
        start(context);
        notifyStatus();
    }
    static void forget(Status status) { if (observer == status) observer = null; }
    static void attach(Context context, Listener target) {
        listener = target;
        start(context);
        deliver();
    }
    static void detach(Listener target) {
        if (listener != target) return;
        listener = null;
        // The current service owns its session and will close it on destroy.
        if (prepared == null) started = false;
    }
    private static void deliver() {
        if (listener == null || prepared == null) return;
        Session next = prepared;
        prepared = null;
        listener.switchTo(next);
    }
    static boolean loaded() { return started && !busy && !downloading(); }
    static boolean selected(int kind) { return slot(active,kind)!=0; }
    static String current() { return current; }
    static boolean downloading() { return download!=null; }
    static boolean voiceTransfer() { return downloading() && download.voice; }
    static boolean importing() { return downloading() && download.importing(); }
    static boolean cancellable() { return downloading() && download.cancellable(); }
    static String progress() { return progress == null ? "" : progress; }
    static int percent() { return percent; }
    private static void notifyStatus() {
        if (observer!=null) observer.display(downloading() ? progress : message,
                busy || downloading(),slot(active,LEXICON)!=0,slot(active,GRAMMAR)!=0);
    }
    private static void start(Context context) {
        if (started || busy) return;
        started = true;
        run(context,null,-1,true,null);
    }
    static boolean change(Context context, Uri[] files, int remove) {
        Context app=context.getApplicationContext();
        if (downloading() || afterLoad!=null) return false;
        if (!started) start(app);
        if (initializing) {
            afterLoad=() -> change(app,files,remove);
            return true;
        }
        if (busy) return false;
        run(app,files,remove,false,null);
        return true;
    }
    private static void finish() {
        busy=initializing=false;
        Runnable pending=afterLoad;
        afterLoad=null;
        if (pending!=null) pending.run();
        else notifyStatus();
    }

    static void download(Context context,PackDownload job) {
        download(context,job,null);
    }
    static boolean download(Context context,PackDownload job, android.content.SharedPreferences.Editor activation) {
        if (busy || downloading()) return false;
        Context app=context.getApplicationContext();
        download=job;
        percent=-1;
        progress=job.importing()?"正在读取本地模型…":"正在连接下载源…";
        notifyStatus();
        // Allow the IME to reload the current pack even during a long transfer.
        new Thread(() -> {
            File stageDir=staging(app,false,false).getParentFile();
            try {
                if (!stageDir.isDirectory() && !stageDir.mkdirs())
                    throw new IOException();
                int totalSteps=0;
                for(PackDownload item=job;item!=null;item=item.next) totalSteps++;
                int step=0;
                PackDownload neuralItem=null, voiceItem=null;
                PackDownload packHead=null, packTail=null;
                for(PackDownload item=job;item!=null;item=item.next) {
                    job.checkCancelled();
                    step++;
                    if(item.voice && (activation==null || item!=job || item.next!=null || item.voiceModel()==null))
                        throw new PackDownload.Failure("请使用语音输入中的已验证模型");
                    String base=item.voice?item.voiceModel().label:(item.neural?"4M 模型":(item.grammar?"语法模型":"大词典"));
                    String label=totalSteps>1 ? base+" "+step+"/"+totalSteps : base;
                    File dest=item.voice ? voiceStage(app) : staging(app,item.grammar,item.neural);
                    long limit=item.voice ? (item.voiceModel()==VoiceModel.QWEN?QwenPack.DOWNLOAD:OfflineVoice.MODEL_LIMIT) : (item.neural?Neural.SIZE:LIMIT[item.grammar ? GRAMMAR : LEXICON]);
                    item.fetch(dest,limit,new PackDownload.Progress(){
                        String route=job.importing()?" · 本地导入":"";
                        public void connecting(String host,int attempt,int count){
                            route=" · 线路 "+attempt+"/"+count;
                            display(-1,(attempt==1?"正在连接 ":"正在切换至 ")+host+route);
                        }
                        public void update(long bytes,long total){
                            int pct=total>0 ? (int)(100*bytes/total) : -1;
                            String size=android.text.format.Formatter.formatShortFileSize(app,bytes);
                            display(pct,label+route+" · "+size+(pct<0 ? "" : "  ·  "+pct+"%"));
                        }
                        private void display(int pct,String text){
                            main.post(() -> {
                                if(download!=job || job.cancelled()) return;
                                percent=pct;
                                progress=text;
                                notifyStatus();
                            });
                        }
                    });
                    if(item.voice) voiceItem=item;
                    else if(item.neural) neuralItem=item;
                    else {
                        if(packHead==null) packHead=packTail=item;
                        else { packTail.next=item; packTail=item; }
                    }
                }
                if(packTail!=null) packTail.next=null;
                if(voiceItem!=null) {
                    voiceItem.beginCommit();
                    File vf=voiceStage(app);
                    VoiceModel model=voiceItem.voiceModel();
                    File target=OfflineVoice.modelFile(app,model);
                    File dir=target.getParentFile();
                    if(dir!=null && !dir.isDirectory() && !dir.mkdirs())
                        throw new PackDownload.Failure("无法创建离线语音目录");
                    // Both private directories are on the same volume. Keep the old file on failure.
                    if(!vf.renameTo(target))throw new PackDownload.Failure("语音模型保存失败");
                    main.post(()->{
                        // The editor contains only the chosen route and already sealed credentials.
                        activation.apply();
                        download=null;
                        message=model.label+" 已启用";
                        notifyStatus();
                    });
                    return;
                }
                if(neuralItem!=null) {
                    neuralItem.beginCommit();
                    File nf=staging(app,false,true);
                    if(!Neural.install(app,null,nf)) throw new PackDownload.Failure("4M 模型版本不匹配或保存失败");
                    nf.delete();
                }
                if(packHead==null) {
                    final String doneMsg="4M 模型已启用";
                    main.post(()->{
                        download=null;
                        message=doneMsg;
                        notifyStatus();
                    });
                    return;
                }
                final PackDownload commitJob=packHead;
                main.post(() -> {
                    if (!job.cancelled()) progress="正在校验并启用文件…";
                    // A recreated IME may still be loading its current dictionary.
                    if (initializing) afterLoad=() -> run(app,null,-1,false,commitJob);
                    else run(app,null,-1,false,commitJob);
                });
            } catch (Exception error) {
                clearStage(app);
                String reason=error instanceof PackDownload.Failure ? error.getMessage() :
                        job.importing()?"导入失败，请重新选择本地文件":"下载失败，请检查网络、地址和可用空间";
                main.post(() -> {
                    download=null;
                    message=(job.cancelled() ? (job.importing()?"导入已取消":"下载已取消") : reason)
                            +(job.voice?"，语音模型未更改":"，仍用"+current);
                    notifyStatus();
                });
            }
        },"pack-download").start();
        return true;
    }
    static void cancel() {
        if (!cancellable()) return;
        download.cancel();
        if (download.cancelled()) progress="正在取消…";
        notifyStatus();
    }
    private static File staging(Context app,boolean grammar,boolean neural) {
        return new File(app.getNoBackupFilesDir(),neural?"incoming/neural.part":grammar?"incoming/model.part":"incoming/pack.part");
    }
    private static File voiceStage(Context app) {
        return new File(app.getNoBackupFilesDir(),"incoming/voice.part");
    }
    private static void clearStage(Context app) {
        staging(app,false,false).delete();
        staging(app,true,false).delete();
        staging(app,false,true).delete();
        voiceStage(app).delete();
    }
    // Only called on the dictionary worker. Publish the bundled session before
    // validating large external files, even if the activity starts before the IME.
    private static void prepare(Context app) {
        if (!cleaned) {
            clearStage(app);
            cleaned=true;
        }
        if (installed) return;
        try (android.content.res.AssetFileDescriptor data=app.getAssets().openFd("ink.qyd")) {
            installed=Session.install(data.getParcelFileDescriptor().getFd(),
                    data.getStartOffset(),data.getLength(),
                    new File(app.getNoBackupFilesDir(),"builtin-qyd").getAbsolutePath());
        } catch (IOException unavailable) {
            // An external dictionary can still be used.
        }
    }
    private static void offer(Session next) {
        if (prepared!=null) worker.execute(prepared::close);
        prepared=next;
        deliver();
    }

    // Each asset has two slots. One atomic switch commits a pair together.
    // A composer that still owns the unlinked old files can finish normally.
    private static int slot(int state,int kind) { return (state>>(2*kind))&3; }
    private static int set(int state,int kind,int value) {
        int shift=2*kind;
        return (state&~(3<<shift))|(value<<shift);
    }
    private static File file(File root,int kind,int which) {
        return new File(root,(which==1 ? "selected" : "alternate")+suffix[kind]);
    }
    private static String path(File root,int state,int kind) {
        int which=slot(state,kind);
        return which==0 ? null : file(root,kind,which).getPath();
    }
    private static int readChoice(File root) throws IOException {
        File choice=new File(root,"choice");
        if(!choice.exists()) return file(root,LEXICON,1).isFile() ? 1 : 0; // 04
        try(FileInputStream in=new FileInputStream(choice)) {
            int state=in.read();
            if(state<0 || state>10 || slot(state,0)==3) throw new IOException();
            return state;
        }
    }
    private static void saveChoice(File root,File temp,int state,PackDownload job)
            throws IOException,android.system.ErrnoException {
        try(FileOutputStream out=new FileOutputStream(temp)) {
            out.write(state);
            out.getFD().sync();
        }
        if (job!=null) job.beginCommit();
        Os.rename(temp.getPath(),new File(root,"choice").getPath());
    }
    // Every new import must pass full validation, even after a previous
    // interrupted switch. Never reuse the outgoing slot's receipt.
    private static void invalidate(File target) throws IOException {
        File stamp=new File(target.getPath()+".stamp");
        if(stamp.exists() && !stamp.delete()) throw new IOException();
    }
    private static void clean(File root,int state) {
        for(int kind=0;kind<2;kind++) for(int i=1;i<=2;i++)
            if(slot(state,kind)!=i) {
                File old=file(root,kind,i);
                old.delete();
                if(kind==LEXICON) {
                    new File(old.getPath()+".idx").delete();
                    new File(old.getPath()+".stamp").delete();
                }
            }
    }
    private static int copy(Context app,File root,Uri uri,int old,int next) throws IOException {
        if(uri==null || !"content".equals(uri.getScheme())) throw new IOException();
        try(InputStream in=app.getContentResolver().openInputStream(uri)) {
            if(in==null) throw new IOException();
            int first=in.read(), kind=first=='Q' ? LEXICON : first=='R' ? GRAMMAR : -1;
            if(kind<0 || slot(next,kind)!=slot(old,kind)) throw new IOException();
            int dest=slot(old,kind)==1 ? 2 : 1;
            File target=file(root,kind,dest);
            if(kind==LEXICON) invalidate(target);
            // No truncation, even if cleanup of an earlier import failed.
            if(target.exists() && !target.delete()) throw new IOException();
            try(FileOutputStream out=new FileOutputStream(target)) {
                out.write(first);
                byte[] data=new byte[65536];
                int total=1;
                for(int n;(n=in.read(data))!=-1;) {
                    if(n==0 || n>LIMIT[kind]-total) throw new IOException();
                    out.write(data,0,n);
                    total+=n;
                }
                out.getFD().sync();
            }
            return set(next,kind,dest);
        }
    }
    private static Session open(File root,int state) {
        return new Session(path(root,state,LEXICON),path(root,state,GRAMMAR));
    }
    private static void run(Context context,Uri[] files,int remove,boolean initial,PackDownload job) {
        Context app=context.getApplicationContext();
        int old=active;
        started=busy=true;
        initializing=initial;
        message=initial ? "正在加载输入数据…" : files==null ? "正在移除…" : "正在导入词典或模型…";
        notifyStatus();
        worker.execute(() -> {
            File root=app.getNoBackupFilesDir();
            File temp=new File(root,"choice.tmp");
            Session candidate=null;
            try {
                if (initial) prepare(app);
                int state=old;
                boolean fallback=false;
                if(initial) {
                    try { state=readChoice(root); }
                    catch(IOException invalidChoice) { state=0; fallback=true; }
                } else if(!new File(root,"choice").exists()) {
                    // Record the previous slot before writing the first selected.qyd.
                    // A crash must not make it look like a committed legacy (04) pack.
                    saveChoice(root,temp,old,null);
                }
                if (initial && state!=0 && installed) {
                    Session quick=new Session();
                    main.post(() -> offer(quick));
                }
                for(PackDownload item=job;item!=null;item=item.next) {
                    job.checkCancelled();
                    int kind=item.grammar ? GRAMMAR : LEXICON;
                    int dest=slot(old,kind)==1 ? 2 : 1;
                    if(kind==LEXICON) invalidate(file(root,kind,dest));
                    Os.rename(staging(app,item.grammar,false).getPath(),file(root,kind,dest).getPath());
                    state=set(state,kind,dest);
                }
                if(files!=null) for(Uri uri:files) state=copy(app,root,uri,old,state);
                if(remove>=0) state=set(state,remove,0);
                candidate=open(root,state);
                if(initial && !candidate.ready()) {
                    fallback=true;
                    int original=state;
                    state=set(original,GRAMMAR,0);
                    candidate.close();
                    candidate=open(root,state);
                    if(!candidate.ready()) {
                        candidate.close();
                        state=set(original,LEXICON,0);
                        candidate=open(root,state);
                    }
                    if(!candidate.ready()) {
                        candidate.close();
                        state=0;
                        candidate=open(root,state);
                    }
                }
                if(!candidate.ready()) throw new IOException();
                if(!initial) saveChoice(root,temp,state,job);
                if(!fallback) clean(root,state);
                Session result=candidate;
                int selected=state;
                boolean degraded=fallback;
                main.post(() -> ready(result,selected,degraded,job));
            } catch(Exception invalid) {
                if(candidate!=null) candidate.close();
                if(job!=null) clearStage(app);
                if(!initial) clean(root,old);
                main.post(() -> {
                    if (job!=null) {
                        download=null;
                        message=(job.cancelled() ? "下载已取消" : "文件校验或加载失败")+"，仍用"+current;
                    } else message=initial ? "加载失败，使用内置词典" :
                            (files==null ? "移除失败，仍用" : "导入失败，仍用")+current;
                    finish();
                    // The old IME may have been destroyed mid-import. Its replacement
                    // still needs a session if this transaction failed.
                    if (!started && listener!=null && !initial) start(app);
                });
            } finally {
                temp.delete();
            }
        });
    }
    private static void ready(Session next,int selected,boolean fallback,PackDownload job) {
        if (job!=null) download=null;
        started=true;
        active=selected;
        current=(slot(active,LEXICON)==0 ? "内置大词典（"+next.size()+" 条）" : "外部词典（"+next.size()+" 条）")
                +(next.hasModel() ? " · 万象语法已启用" : "");
        message=fallback ? "部分文件不可用，已切换到"+current : current;
        offer(next);
        finish();
    }
}
