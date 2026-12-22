// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.content.Context;
import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

// One known format only. The original metadata and attribution remain intact.
final class Neural extends SentenceRanker {
    static final int SIZE=4486280;
    static final String HASH="86ac529510cb3b4968a5e6ade83ec8080f5b34a0a681e75c362accbbd387d1c1";
    private Neural(byte[] bytes) throws Exception {
        super(bytes,vocabulary(bytes));
    }
    private static short[] vocabulary(byte[] bytes) throws Exception {
        short[] ids=new short[65536];
        JSONArray vocab=new JSONArray(new JSONObject(new String(bytes,8,74368,StandardCharsets.UTF_8))
                .getJSONObject("__metadata__").getString("vocab"));
        for(short i=3;i<8192;i++) {
            String item=vocab.getString(i);
            if(item.length()==1) ids[item.charAt(0)]=i;
        }
        return ids;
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
}
