// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.offline;

import android.app.Service;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.AssetManager;
import android.os.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** One bound session. Only the signed keyboard can pass anonymous PCM pipes. */
public final class DecoderService extends Service {
    private static native long open(AssetManager assets);
    private static native long openFile(AssetManager assets, String modelPath, boolean para);
    private static native int[] decode(long handle, byte[] pcm, boolean boost, int[] hints, boolean itn, int[] choices);
    private static native void interruptPreview(long handle);
    private static native void close(long handle);
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private String[] tokens;
    private VoiceModel loaded;
    private final int[] idsByChar=new int[65536];
    private AcousticHints spellings;
    private long handle;
    private int host=-1;
    private Messenger endpoint;
    private volatile boolean stopped;
    // The worker owns handle. A second thread may signal only this exact
    // preview, and only while the worker cannot close or replace the handle.
    private final Object running=new Object();
    private Messenger livePreview;
    private boolean interrupted;

    @Override public void onCreate() {
        super.onCreate();
        host=android.os.Process.myUid();
        endpoint=new Messenger(new Handler(Looper.getMainLooper(),m->{
            if(m.sendingUid!=host || stopped)return true;
            if(m.what==3) {
                synchronized(running) {
                    if(livePreview!=null && livePreview.equals(m.replyTo)) {
                        interrupted=true;
                        interruptPreview(handle);
                    }
                }
                return true;
            }
            VoiceModel model=m.getData().getBoolean("para") ? VoiceModel.PARA : VoiceModel.SENSE;
            if(m.what==2) { worker.execute(()->load(model)); return true; }
            if(m.what!=1 || m.replyTo==null)return true;
            ParcelFileDescriptor pipe=m.getData().getParcelable("pcm");
            int bytes=m.arg1;
            boolean boost=m.arg2==1;
            boolean itn=m.getData().getBoolean("itn",false);
            boolean preview=m.getData().getBoolean("preview");
            boolean suggest=m.getData().getBoolean("alternatives");
            String terms=m.getData().getString("terms","");
            Messenger dest=m.replyTo;
            if(pipe!=null)worker.execute(()->recognize(model,pipe,bytes,boost,terms,itn,suggest,preview,dest));
            return true;
        }));
    }
    // Worker only. Each request carries its model, including when another client runs a self-test.
    private void load(VoiceModel model) {
        if(stopped || (handle!=0 && loaded==model))return;
        if(handle!=0)close(handle);
        handle=0;
        loaded=null;
        spellings=null;
        java.util.Arrays.fill(idsByChar,0);
        try {
            boolean para=model==VoiceModel.PARA;
            File localModel=new File(getFilesDir(),"voice/"+model.file);
            boolean useLocal=localModel.isFile() && localModel.length()>=100_000_000L;
            AssetManager data=getAssets();
            if(!useLocal) {
                PackageManager pm=getPackageManager();
                if(para || pm.checkSignatures("org.qingyan.offline",getPackageName())
                        !=PackageManager.SIGNATURE_MATCH)return;
                data=pm.getResourcesForApplication("org.qingyan.offline").getAssets();
            }
            tokens=new String[model.size];
            try(BufferedReader in=new BufferedReader(new InputStreamReader(
                    data.open(model.vocabulary),StandardCharsets.UTF_8))) {
                for(String line;(line=in.readLine())!=null;){
                    int sep=line.lastIndexOf(' ');
                    String word=line.substring(0,sep);
                    int index=Integer.parseInt(line.substring(sep+1));
                    if(!para && word.length()==1)idsByChar[word.charAt(0)]=index;
                    tokens[index]=word.startsWith("<|") || index<=2 ? "" : word.replace('▁',' ');
                }
            }
            System.loadLibrary("qyvoice");
            handle=useLocal ? openFile(data,localModel.getAbsolutePath(),para) : open(data);
            if(handle!=0)loaded=model;
        } catch(Exception | LinkageError failed){handle=0;}
    }
    private int[] encode(String terms) {
        if(terms==null || terms.isEmpty() || terms.length()>219)return new int[0];
        int[] ids=new int[220];
        int pos=0;
        for(String word:terms.split(",")){
            if(!word.matches("[一-鿿]{3,10}") || pos+1+word.length()>ids.length)continue;
            ids[pos++]=word.length();
            for(int i=0;i<word.length();i++)ids[pos++]=idsByChar[word.charAt(i)];
        }
        return java.util.Arrays.copyOf(ids,pos);
    }
    private String alternatives(int[] ids,int[] choices) {
        try {
            if(spellings==null) {
                try(BufferedReader in=new BufferedReader(new InputStreamReader(
                        getAssets().open("en_mixed.tsv"),StandardCharsets.UTF_8))) {
                    AcousticHints table=new AcousticHints(tokens,in,loaded==VoiceModel.PARA);
                    if(loaded==VoiceModel.PARA) {
                        try(BufferedReader known=new BufferedReader(new InputStreamReader(
                                getAssets().open("en_words.tsv"),StandardCharsets.UTF_8))) {
                            table.protect(known);
                        }
                    }
                    spellings=table;
                }
            }
            return spellings.collect(ids,choices);
        } catch(IOException | RuntimeException unavailable){return "";}
    }
    private void recognize(VoiceModel model,ParcelFileDescriptor pipe,int n,boolean boost,String terms,boolean itn,boolean suggest,boolean preview,Messenger dest) {
        String text=null, extra="";
        try(DataInputStream in=new DataInputStream(new ParcelFileDescriptor.AutoCloseInputStream(pipe))) {
            load(model);
            if(!stopped && handle!=0 && n>=3840 && n<=480000 && n%2==0) {
                byte[] data=new byte[n];
                in.readFully(data);
                boolean para=model==VoiceModel.PARA;
                int[] choices=suggest?new int[512*AcousticHints.FANOUT]:null;
                int[] ids;
                if(para && preview) {
                    synchronized(running) { livePreview=dest; interrupted=false; }
                    try { ids=decode(handle,data,false,null,false,choices); }
                    finally {
                        synchronized(running) {
                            livePreview=null;
                            // An intentional stop is not a service failure.
                            if(interrupted)text="";
                        }
                    }
                    if(interrupted)ids=null;
                } else ids=decode(handle,data,boost,para?null:encode(terms),itn,choices);
                if(ids!=null){
                    text=VoiceModel.text(tokens,ids,para);
                    if(choices!=null && !text.isEmpty())extra=alternatives(ids,choices);
                }
            }
        } catch(Exception failure){text=null;}
        if(stopped)return;
        Message reply=Message.obtain(null,1);
        reply.getData().putString("text",text);
        if(!extra.isEmpty())reply.getData().putString("alternatives",extra);
        try {dest.send(reply);}catch(RemoteException gone){}
    }
    @Override public IBinder onBind(Intent intent){return endpoint==null?null:endpoint.getBinder();}
    @Override public void onDestroy(){
        stopped=true;
        worker.execute(()->{if(handle!=0)close(handle);handle=0;});
        worker.shutdown();
        super.onDestroy();
    }
}
