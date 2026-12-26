// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.content.SharedPreferences;
import java.io.*;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.util.zip.GZIPInputStream;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.json.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Capture never waits on DNS, TLS, Keystore, or a slow recognizer. */
final class LiveSpeech {
    static final String[] TYPES={"Whisper 兼容 · 停止后识别","腾讯混元 · 实时","豆包 Seed-ASR · 实时","豆包极速版 · 非实时","腾讯标准版 16k_zh · 实时"};
    static final String[] MODELS={"whisper-1","Hy-ASR","volc.seedasr.sauc.duration","volc.bigasr.auc_turbo","16k_zh"};
    static final String[] HOSTS={"","asr.cloud.tencent.com","openspeech.bytedance.com","openspeech.bytedance.com","asr.cloud.tencent.com"};
    static final String DEFAULT_WORDS="轻言输入法";
    private final SpeechSocket socket=new SpeechSocket();
    private final BlockingQueue<byte[]> queue=new ArrayBlockingQueue<>(300);
    private final CompletableFuture<String> result=new CompletableFuture<>();
    private final Consumer<String> preview;

    private final boolean seed,secondPass;
    private static final byte[] END=new byte[0];
    private final java.util.concurrent.atomic.AtomicBoolean closed=new java.util.concurrent.atomic.AtomicBoolean();
    private volatile boolean ending, stopRequested, emptyFinal;
    boolean emptyFinal() { return emptyFinal; }
    private final TencentSentence sentence=new TencentSentence();
    private final CompletableFuture<String> second=new CompletableFuture<>();
    private final String base,sealed,id,model,words;
    private final TreeMap<Integer,String> parts=new TreeMap<>();
    private String last="";

    LiveSpeech(SharedPreferences prefs,Consumer<String> preview) {
        base=prefs.getString("voiceBase","");
        sealed=prefs.getString("voiceSecret","");
        id=prefs.getString("speechId","");
        model=prefs.getString("voiceModel","");
        words=Hotwords.normalize(prefs.getString("hotwords",DEFAULT_WORDS),false);
        this.preview=preview;
        seed=prefs.getInt("speech",0)==2;
        secondPass=!seed && prefs.getBoolean("secondPass",true);
    }
    void start(){new Thread(this::write,"ink-speech-send").start();}
    void feed(byte[] samples) {
        if(!result.isDone() && !queue.offer(samples)) {
            // Backpressure must not discard the full local recording or disable recovery.
            result.completeExceptionally(new IOException());
            queue.clear(); queue.offer(END);
            new Thread(socket::close,"ink-backpressure").start();
        }
    }
    void abort() {
        if(!closed.compareAndSet(false,true)) return;
        sentence.cancel();
        second.cancel(false);
        result.cancel(false);
        queue.clear(); queue.offer(END);
        new Thread(socket::close,"ink-close").start();
    }
    private void endStream() {
        stopRequested=true;
        queue.offer(END);
    }
    String finish(byte[] pcm) throws Exception {
        if(!secondPass || !TencentSentence.eligible(pcm.length) || closed.get()) return finish();
        SpeechRace race=new SpeechRace(result,second);
        endStream();
        new Thread(()->{
            try {
                if(closed.get()) return;
                String secret=Cloud.unseal(sealed,base);
                second.complete(sentence.recognize(id.split(":")[1],secret,model,words,pcm));
            } catch(Exception e) { second.completeExceptionally(e); }
        },"ink-sentence").start();
        try { return race.await(); }
        finally { abort(); }
    }
    private String finish() throws Exception {
        endStream();
        try { return result.get(9,TimeUnit.SECONDS); }
        finally { abort(); }
    }
    String replay(byte[] pcm) throws Exception {
        start();
        try {
            for(int offset=0;offset<pcm.length && !result.isDone() && !closed.get();offset+=1280) {
                byte[] frame=Arrays.copyOfRange(pcm,offset,Math.min(offset+1280,pcm.length));
                while(!result.isDone() && !closed.get()) {
                    if(queue.offer(frame,100,TimeUnit.MILLISECONDS)) break;
                }
            }
            return finish(pcm);
        } finally { abort(); }
    }
    private void fail(Exception e) {
        result.completeExceptionally(e);
        queue.clear(); queue.offer(END);
        socket.close();
    }
    private void write() {
        try {
            String secret=Cloud.unseal(sealed,base);
            if(result.isDone()) return;
            if(seed) {
                String headers="X-Api-Resource-Id: "+model+"\r\nX-Api-Connect-Id: "+UUID.randomUUID()+
                    "\r\n"+(id.isEmpty()?"X-Api-Key: ":"X-Api-App-Key: "+id+"\r\nX-Api-Access-Key: ")+secret+"\r\n";
                if(!secret.matches("[!-~]+") || !id.matches("[A-Za-z0-9._-]*") ||
                        !model.matches("[A-Za-z0-9._-]+")) throw new IOException();
                socket.open(HOSTS[2],"/api/v3/sauc/bigmodel_async",headers);
                socket.send(2,packet(0x10,seedConfig(words)));
            } else {
                socket.open(HOSTS[1],signed(id,secret,model,words),"");
                checkTencent(new JSONObject(new String(socket.receive(1),UTF_8)));
            }
            new Thread(this::read,"ink-speech-results").start();
            while(!result.isDone()) {
                byte[] data=stopRequested ? queue.poll() : queue.take();
                if(result.isDone()) break;
                if(data==null || data==END) {
                    ending=true;
                    if(seed) socket.send(2,packet(0x22,END));
                    else socket.send(1,"{\"type\":\"end\"}".getBytes(UTF_8));
                    break;
                }
                socket.send(2,seed?packet(0x20,data):data);
                if(queue.size()>1) Thread.sleep(seed?20:("Hy-ASR".equals(model)?5:40));
            }
        } catch(Exception e){ fail(e); }
    }
    private void read() {
        try {
            while(!result.isDone()) {
                boolean done=seed?readSeed(socket.receive(2)):readTencent(socket.receive(1));
                if(done) {
                    if(last.trim().isEmpty()) {
                        emptyFinal=true;
                        throw new IOException();
                    }
                    if(!ending) throw new IOException();
                    result.complete(last);
                    return;
                }
                if(!last.isEmpty() && !result.isDone()) preview.accept(last);
            }
        } catch(Exception e) { fail(e); }
    }
    private static void checkTencent(JSONObject json) throws Exception {
        int code=json.getInt("code");
        if(code!=0) throw ErrorText.tencent(code,json.optString("message",""));
    }
    private boolean readTencent(byte[] data) throws Exception {
        JSONObject json=new JSONObject(new String(data,UTF_8));
        checkTencent(json);
        JSONObject value=json.optJSONObject("result");
        if(value!=null && value.opt("voice_text_str") instanceof String) {
            String text=value.getString("voice_text_str");
            if(!text.isEmpty()) {
                parts.put(value.optInt("index",0),text);
                last=String.join("",parts.values());
            }
        }
        return json.optInt("final")==1;
    }
    private boolean readSeed(byte[] data) throws Exception {
        ByteBuffer buf=ByteBuffer.wrap(data);
        int header=buf.get()&255, flags=buf.get()&255, codec=buf.get()&255;
        boolean error=(flags>>4)==15;
        if(header>>4!=1 || (header&15)==0 || (error ? (codec&~17)!=0 : (flags>>4)!=9 || (codec!=16 && codec!=17))) throw new IOException();
        buf.position((header&15)*4);
        if(error || (flags&1)!=0) buf.getInt();
        if((flags&4)!=0) buf.getInt();
        int n=buf.getInt();
        if(n!=buf.remaining()) throw new IOException();
        InputStream input=new ByteArrayInputStream(data,buf.position(),n);
        if((codec&1)!=0) input=new GZIPInputStream(input);
        ByteArrayOutputStream json=new ByteArrayOutputStream();
        try(InputStream stream=input) {
            byte[] block=new byte[4096];
            for(int count;(count=stream.read(block))!=-1;) {
                if(json.size()+count>1048576) throw new IOException();
                json.write(block,0,count);
            }
        }
        String payload=json.toString("UTF-8");
        if(error) throw ErrorText.speechError("豆包",payload);
        JSONObject value=new JSONObject(payload).optJSONObject("result");
        if(value!=null && value.opt("text") instanceof String) last=value.getString("text");
        return (flags&2)!=0;
    }
    static byte[] packet(int type,byte[] data) {
        return ByteBuffer.allocate(8+data.length).put((byte)17).put((byte)type)
            .put((byte)(type==16?16:0)).put((byte)0).putInt(data.length).put(data).array();
    }
    private static byte[] seedConfig(String words) throws Exception {
        JSONObject audio=new JSONObject().put("format","pcm").put("rate",16000).put("bits",16).put("channel",1);
        JSONObject request=new JSONObject().put("model_name","bigmodel").put("enable_itn",true)
            .put("enable_punc",true).put("result_type","full");
        if(!words.isEmpty()) {
            JSONArray hints=new JSONArray();
            for(String word:words.split(",")) hints.put(new JSONObject().put("word",word));
            request.put("corpus",new JSONObject().put("context",new JSONObject().put("hotwords",hints).toString()));
        }
        return new JSONObject().put("user",new JSONObject().put("uid","qingyan")).put("audio",audio)
            .put("request",request).toString().getBytes(UTF_8);
    }
    private static String encode(String s) throws Exception {
        return URLEncoder.encode(s,"UTF-8").replace("+","%20");
    }
    private static String signed(String id,String key,String model,String words) throws Exception {
        String[] ids=id.split(":");
        if(ids.length!=2 || !ids[0].matches("[0-9]+")) throw new IOException();
        TreeMap<String,String> params=new TreeMap<>();
        long now=System.currentTimeMillis()/1000;
        params.put("timestamp",""+now); params.put("expired",""+(now+600));
        params.put("nonce",""+ThreadLocalRandom.current().nextInt(1,Integer.MAX_VALUE));
        params.put("secretid",ids[1]); params.put("voice_id",UUID.randomUUID().toString());
        params.put("voice_format","1"); params.put("engine_model_type",model);
        params.put("needvad","Hy-ASR".equals(model)?"0":"1"); params.put("filter_modal","0"); params.put("convert_num_mode","1");params.put("filter_punc","0");
        if(!words.isEmpty()) params.put("hotword_list",Hotwords.tencent(words));
        String path="/asr/v2/"+ids[0]+"?";
        StringJoiner plain=new StringJoiner("&"), escaped=new StringJoiner("&");
        for(Map.Entry<String,String> item:params.entrySet()) {
            plain.add(item.getKey()+"="+item.getValue());
            escaped.add(item.getKey()+"="+encode(item.getValue()));
        }
        Mac mac=Mac.getInstance("HmacSHA1");
        mac.init(new SecretKeySpec(key.getBytes(UTF_8),"HmacSHA1"));
        byte[] signature=mac.doFinal((HOSTS[1]+path+plain).getBytes(UTF_8));
        return path+escaped+"&signature="+encode(Base64.getEncoder().encodeToString(signature));
    }
}
