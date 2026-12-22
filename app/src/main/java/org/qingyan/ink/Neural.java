// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.content.Context;
import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

// One known format only. The original metadata and attribution remain intact.
final class Neural {
    static final int SIZE=4486280;
    static final String HASH="86ac529510cb3b4968a5e6ade83ec8080f5b34a0a681e75c362accbbd387d1c1";
    private final ByteBuffer weights;
    private final short[] ids=new short[65536];
    static { System.loadLibrary("ink"); }
    private static native float difference(ByteBuffer data,int[] tokens,boolean follow);
    private static native int best(ByteBuffer data,int[] prefix,int[] tokens,int[] decScores,int count,int seqLen,float lambda);
    private Neural(byte[] bytes) throws Exception {
        JSONArray vocab=new JSONArray(new JSONObject(new String(bytes,8,74368,StandardCharsets.UTF_8))
                .getJSONObject("__metadata__").getString("vocab"));
        for(short i=3;i<8192;i++) {
            String item=vocab.getString(i);
            if(item.length()==1) ids[item.charAt(0)]=i;
        }
        weights=ByteBuffer.allocateDirect(SIZE);
        weights.put(bytes).rewind();
    }
    private static File file(Context app) { return new File(app.getNoBackupFilesDir(),"optional-4m"); }
    private static byte[] checked(InputStream input) throws Exception {
        byte[] data=new byte[SIZE];
        try(DataInputStream in=new DataInputStream(input)) {
            in.readFully(data);
            if(in.read()!=-1) throw new IOException();
        }
        byte[] digest=MessageDigest.getInstance("SHA-256").digest(data);
        for(int i=0;i<digest.length;i++)
            if((digest[i]&255)!=Integer.parseInt(HASH.substring(i*2,i*2+2),16)) throw new IOException();
        return data;
    }
    static synchronized Neural load(Context app) {
        try { return new Neural(checked(new FileInputStream(file(app)))); }
        catch(Exception e) { return null; }
    }
    static boolean change(Context app,Uri uri) {
        return install(app,uri,null);
    }
    static synchronized boolean install(Context app,Uri uri,File download) {
        try {
            File target=file(app);
            boolean enable=uri!=null || download!=null;
            if(!enable) {
                if(target.exists() && !target.delete()) return false;
            } else {
                byte[] data=checked(download!=null?new FileInputStream(download):app.getContentResolver().openInputStream(uri));
                File tmp=new File(target.getPath()+".tmp");
                try {
                    try(FileOutputStream out=new FileOutputStream(tmp)) { out.write(data); }
                    if(!tmp.renameTo(target)) return false;
                } finally { tmp.delete(); }
            }
            Cloud.prefs(app).edit().putBoolean("neural",enable).apply();
            return true;
        } catch(Exception e) { return false; }
    }

    // Full-sentence N-best rerank fused with QYD decoder scores. Never synthesize
    // candidates or promote an incomplete spelling, even when a short prefix scores well.
    String[] rerank(String[] pairs,int[] decScores,String previous,String raw,boolean nine,boolean hasGram) {
        if(pairs.length<4 || !Revision.editable(nine,raw,pairs)) return pairs;
        if(decScores!=null && decScores.length>=pairs.length/2) {
            String first=pairs[0];
            int length=first.length();
            if(length>=1 && length<=48) {
                int margin=hasGram ? (nine ? 55 : 45) : 60;
                int baseScore=decScores[0];
                int capacity=nine?8:6;
                int[] origIdx=new int[capacity];
                int[] candScores=new int[capacity];
                int[] flat=new int[capacity*length];
                int count=0;
                int limit=Math.min(capacity*2,pairs.length);
                for(int i=0;i+1<limit && count<capacity;i+=2) {
                    int idx=i/2;
                    if(idx>0 && baseScore-decScores[idx]>margin) continue;
                    String cand=pairs[i];
                    if(cand.length()!=length) continue;
                    if(idx>0 && !pairs[i+1].equals(pairs[1]) &&
                            !Revision.editable(nine,raw,new String[]{cand,pairs[i+1]})) continue;
                    boolean ok=true;
                    for(int j=0;j<length;j++) {
                        int tok=ids[cand.charAt(j)];
                        if(tok==0) { ok=false; break; }
                        flat[count*length+j]=tok;
                    }
                    if(!ok) continue;
                    origIdx[count]=i;
                    candScores[count]=decScores[idx];
                    count++;
                }
                if(count>=2 && origIdx[0]==0) {
                    int preLen=Math.min(4,previous.length());
                    int[] pre=new int[preLen];
                    boolean preOk=true;
                    for(int j=0;j<preLen;j++) {
                        int tok=ids[previous.charAt(previous.length()-preLen+j)];
                        if(tok==0) { preOk=false; break; }
                        pre[j]=tok;
                    }
                    int winner=best(weights,preOk?pre:null,flat,candScores,count,length,nine && hasGram ? 1.0f : 0.70f);
                    if(winner>0 && winner<count) {
                        int winPos=origIdx[winner];
                        String[] improved=pairs.clone();
                        System.arraycopy(pairs,0,improved,2,winPos);
                        improved[0]=pairs[winPos];
                        improved[1]=pairs[winPos+1];
                        return improved;
                    }
                }
                return pairs;
            }
        }
        return rerankPair(pairs,previous,raw,nine);
    }

    private String[] rerankPair(String[] pairs,String previous,String raw,boolean nine) {
        String first=pairs[0];
        int length=first.length();
        for(int i=2;i+1<Math.min(10,pairs.length);i+=2) {
            String alt=pairs[i];
            if(alt.length()!=length || first.equals(alt)) continue;
            if(!pairs[i+1].equals(pairs[1]) &&
                    !Revision.editable(nine,raw,new String[]{alt,pairs[i+1]})) continue;
            int at=0;
            while(first.charAt(at)==alt.charAt(at)) at++;
            boolean follow=at+1<length;
            if(follow && !first.regionMatches(at+2,alt,at+2,length-at-2)) continue;

            String context=previous+first.substring(0,at);
            int len=Math.min(4,context.length());
            int[] tokens=new int[len+(follow?5:3)];
            tokens[0]=2;
            for(int j=0;j<len;j++) tokens[j+1]=ids[context.charAt(context.length()-len+j)];
            tokens[len+1]=ids[first.charAt(at)];
            tokens[len+2]=ids[alt.charAt(at)];
            if(follow) {
                tokens[len+3]=ids[first.charAt(at+1)];
                tokens[len+4]=ids[alt.charAt(at+1)];
            }
            for(int token:tokens) if(token==0) return pairs;
            float threshold=(nine?3f:3.5f)+0.4f*(i/2-1);
            if(!(difference(weights,tokens,follow)>threshold)) return pairs;
            String[] improved=pairs.clone();
            System.arraycopy(pairs,0,improved,2,i);
            improved[0]=alt;
            improved[1]=pairs[i+1];
            return improved;
        }
        return pairs;
    }
}
