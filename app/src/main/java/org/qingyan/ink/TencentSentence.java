// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.io.*;
import java.net.*;
import java.nio.*;
import java.security.MessageDigest;
import java.time.*;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONObject;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Tencent Cloud API 3.0 SentenceRecognition. A single request per completed recording. */
final class TencentSentence {
    private static final String HOST="asr.tencentcloudapi.com";
    private static final String TYPE="application/json; charset=utf-8";
    private volatile HttpURLConnection connection;
    private final java.util.concurrent.atomic.AtomicBoolean cancelled=new java.util.concurrent.atomic.AtomicBoolean();

    static boolean eligible(int bytes) {
        return bytes>=16000 && bytes<=1856000 && (bytes&1)==0;
    }
    private static byte[] sign(byte[] key,String text) throws Exception {
        Mac mac=Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key,"HmacSHA256"));
        return mac.doFinal(text.getBytes(UTF_8));
    }
    private static String hex(byte[] bytes) {
        StringBuilder out=new StringBuilder();
        for(byte b:bytes) out.append(Character.forDigit((b&255)>>4,16)).append(Character.forDigit(b&15,16));
        return out.toString();
    }
    static String authorization(String id,String key,byte[] body,long seconds) throws Exception {
        String day=Instant.ofEpochSecond(seconds).atZone(ZoneOffset.UTC).toLocalDate().toString();
        MessageDigest sha=MessageDigest.getInstance("SHA-256");
        String request="POST\n/\n\ncontent-type:"+TYPE+"\nhost:"+HOST+"\n\ncontent-type;host\n"+hex(sha.digest(body));
        String scope=day+"/asr/tc3_request";
        String text="TC3-HMAC-SHA256\n"+seconds+"\n"+scope+"\n"+hex(sha.digest(request.getBytes(UTF_8)));
        byte[] dateKey=sign(("TC3"+key).getBytes(UTF_8),day);
        byte[] signingKey=sign(sign(dateKey,"asr"),"tc3_request");
        return "TC3-HMAC-SHA256 Credential="+id+"/"+scope+", SignedHeaders=content-type;host, Signature="+hex(sign(signingKey,text));
    }
    static byte[] wav(byte[] pcm) {
        return ByteBuffer.allocate(pcm.length+44).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(0x46464952).putInt(pcm.length+36).putInt(0x45564157).putInt(0x20746d66)
            .putInt(16).putShort((short)1).putShort((short)1).putInt(16000).putInt(32000)
            .putShort((short)2).putShort((short)16).putInt(0x61746164).putInt(pcm.length).put(pcm).array();
    }
    void cancel() {
        if(!cancelled.compareAndSet(false,true)) return;
        HttpURLConnection h=connection;
        if(h!=null) new Thread(h::disconnect,"ink-cancel-sentence").start();
    }
    String recognize(String id,String key,String model,String words,byte[] pcm) throws Exception {
        if(cancelled.get() || !eligible(pcm.length) || !id.matches("[A-Za-z0-9_-]+")) throw new IOException();
        byte[] wav=wav(pcm);
        JSONObject payload=new JSONObject().put("EngSerViceType",model).put("SourceType",1)
            .put("VoiceFormat","wav").put("Data",Base64.getEncoder().encodeToString(wav))
            .put("DataLen",wav.length).put("FilterModal",0).put("ConvertNumMode",1);
        if(!words.isEmpty()) payload.put("HotwordList",Hotwords.tencent(words));
        byte[] body=payload.toString().getBytes(UTF_8);
        long time=System.currentTimeMillis()/1000;
        HttpURLConnection h=(HttpURLConnection)new URL("https://"+HOST+"/").openConnection();
        connection=h;
        try {
            h.setConnectTimeout(1600); h.setReadTimeout(6000);
            h.setInstanceFollowRedirects(false); h.setUseCaches(false);
            h.setRequestMethod("POST"); h.setDoOutput(true);
            h.setRequestProperty("Content-Type",TYPE);
            h.setRequestProperty("X-TC-Action","SentenceRecognition");
            h.setRequestProperty("X-TC-Version","2019-06-14");
            h.setRequestProperty("X-TC-Timestamp",Long.toString(time));
            h.setRequestProperty("Authorization",authorization(id,key,body,time));
            h.setFixedLengthStreamingMode(body.length);
            if(cancelled.get()) throw new IOException();
            try(OutputStream out=h.getOutputStream()) {
                if(cancelled.get()) throw new IOException();
                out.write(body);
            }
            int status=h.getResponseCode();
            if(status==402) throw ErrorText.speechError("腾讯云","PaymentRequired");
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            try(InputStream in=status==200?h.getInputStream():h.getErrorStream()) {
                if(in==null) throw new IOException();
                byte[] buf=new byte[4096];
                for(int n;(n=in.read(buf))!=-1;) {
                    if(cancelled.get() || bytes.size()+n>131072) throw new IOException();
                    bytes.write(buf,0,n);
                }
            }
            JSONObject response=new JSONObject(bytes.toString("UTF-8")).getJSONObject("Response");
            if(response.has("Error")) throw ErrorText.speechError("腾讯云",response.optString("Error"));
            if(status!=200 || response.isNull("Result")) throw new IOException();
            String text=response.getString("Result").trim();
            if(text.isEmpty()) throw new IOException();
            return text;
        } finally {connection=null;h.disconnect();}
    }
}
