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
    private static native long openFile(AssetManager assets, String modelPath);
    private static native int[] decode(long handle, byte[] pcm, boolean boost, int[] hints, boolean itn);
    private static native void close(long handle);
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final String[] tokens=new String[25055];
    private final int[] idsByChar=new int[65536];
    private long handle;
    private int host=-1;
    private Messenger endpoint;
    private volatile boolean stopped;

    @Override public void onCreate() {
        super.onCreate();
        try {
            PackageManager pm=getPackageManager();
            String pkg="org.qingyan.offline";
            boolean sameSig=false;
            try { sameSig=pm.checkSignatures(pkg,getPackageName())==PackageManager.SIGNATURE_MATCH; }
            catch(Exception ignored){}
            boolean localModel=new File(getFilesDir(),"voice/model.int8.onnx").isFile();
            if(!sameSig && !localModel)return;
            host=android.os.Process.myUid();
        } catch(SecurityException missing){return;}
        worker.execute(this::load);
        endpoint=new Messenger(new Handler(Looper.getMainLooper(),m->{
            if(m.sendingUid!=host || m.what!=1 || m.replyTo==null || stopped)return true;
            ParcelFileDescriptor pipe=m.getData().getParcelable("pcm");
            int bytes=m.arg1;
            boolean boost=m.arg2==1;
            boolean itn=m.getData().getBoolean("itn",false);
            String terms=m.getData().getString("terms","");
            Messenger dest=m.replyTo;
            if(pipe!=null)worker.execute(()->recognize(pipe,bytes,boost,terms,itn,dest));
            return true;
        }));
    }
    private void load() {
        try {
            File localModel=new File(getFilesDir(),"voice/model.int8.onnx");
            boolean useLocal=localModel.isFile() && localModel.length()>=100_000_000L;
            AssetManager data=useLocal ? getAssets()
                    : getPackageManager().getResourcesForApplication("org.qingyan.offline").getAssets();
            try(BufferedReader in=new BufferedReader(new InputStreamReader(
                data.open("tokens.txt"),StandardCharsets.UTF_8))) {
            for(String line;(line=in.readLine())!=null;){
                int sep=line.lastIndexOf(' ');
                String word=line.substring(0,sep);
                int index=Integer.parseInt(line.substring(sep+1));
                if(word.length()==1)idsByChar[word.charAt(0)]=index;
                tokens[index]=word.startsWith("<|") || index<=2 ? "" : word.replace('▁',' ');
            }
            }
            System.loadLibrary("qyvoice");
            handle=useLocal ? openFile(data,localModel.getAbsolutePath()) : open(data);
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
    private void recognize(ParcelFileDescriptor pipe,int n,boolean boost,String terms,boolean itn,Messenger dest) {
        String text=null;
        try(DataInputStream in=new DataInputStream(new ParcelFileDescriptor.AutoCloseInputStream(pipe))) {
            if(!stopped && handle!=0 && n>=3840 && n<=480000 && n%2==0) {
                byte[] data=new byte[n];
                in.readFully(data);
                int[] ids=decode(handle,data,boost,encode(terms),itn);
                if(ids!=null){
                    StringBuilder result=new StringBuilder();
                    for(int id:ids)result.append(tokens[id]);
                    text=result.toString().trim();
                }
            }
        } catch(Exception failure){text=null;}
        if(stopped)return;
        Message reply=Message.obtain(null,1);
        reply.getData().putString("text",text);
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
