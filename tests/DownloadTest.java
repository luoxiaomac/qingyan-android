// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import org.qingyan.offline.VoiceModel;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.concurrent.atomic.AtomicInteger;
import javax.net.ssl.*;

public final class DownloadTest {
    private interface Attempt { void run() throws IOException; }
    private static void reject(Attempt action) throws IOException {
        try { action.run(); }
        catch (PackDownload.Failure expected) { return; }
        throw new AssertionError("Unexpected download success");
    }

    public static void main(String[] args) throws Exception {
        char[] password="localtest".toCharArray();
        KeyStore key=KeyStore.getInstance(new File(args[0]),password);
        KeyManagerFactory keys=KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keys.init(key,password);
        TrustManagerFactory trust=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        trust.init(key);
        SSLContext tls=SSLContext.getInstance("TLS");
        tls.init(keys.getKeyManagers(),trust.getTrustManagers(),null);
        HttpsURLConnection.setDefaultSSLSocketFactory(tls.getSocketFactory());
        HttpsServer server=HttpsServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.setHttpsConfigurator(new HttpsConfigurator(tls));
        AtomicInteger requests=new AtomicInteger();
        String qwenFile=System.getenv("QY_QWEN_SOURCE");
        byte[] data=new byte[250000];
        data[0]='Q';
        String digest=HexFormat.of().withUpperCase().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        server.createContext("/", exchange -> {
            requests.incrementAndGet();
            String path=exchange.getRequestURI().getPath();
            try (exchange) {
                if (path.equals("/redirect.qyd") || path.equals("/downgrade.qyd") || path.equals("/loop.qyd")) {
                    String target=path.equals("/redirect.qyd") ? "/asset?signature=test" :
                            path.equals("/loop.qyd") ? path : "http://127.0.0.1/test.qyd";
                    exchange.getResponseHeaders().add("Location",target);
                    exchange.sendResponseHeaders(302,-1);
                } else if (path.equals("/error.qyd") || path.equals("/error.gguf")) exchange.sendResponseHeaders(404,-1);
                else if(path.equals("/bad.gguf")){
                    exchange.sendResponseHeaders(200,0);
                    exchange.getResponseBody().write(new byte[5354496]);
                }else if(path.equals("/original.gguf") && qwenFile!=null){
                    Path source=Path.of(qwenFile);
                    exchange.sendResponseHeaders(200,Files.size(source));
                    Files.copy(source,exchange.getResponseBody());
                }
                else {
                    boolean gram=path.equals("/model.gram");
                    byte[] bytes=gram ? new byte[]{'R',1,2,3} : data;
                    exchange.sendResponseHeaders(200,path.equals("/chunk.qyd") || gram ? 0 : bytes.length);
                    exchange.getResponseBody().write(bytes);
                }
            }
        });
        server.start();
        String base="https://127.0.0.1:"+server.getAddress().getPort();
        File target=new File(args[1]);
        PackDownload.Progress ignore=(bytes,total) -> {};
        try {
            for (String link:new String[]{"file:///a.qyd","http://localhost/a.qyd",base+"/a.txt",
                    "https://name@localhost/a.gram","https:///bad.qyd"})
                reject(() -> new PackDownload(link,""));
            reject(() -> new PackDownload(base+"/a.qyd","ff"));
            PackDownload pack=new PackDownload(base+"/redirect.qyd?token=x",digest);
            assert requests.get()==0;
            long[] last={0};
            pack.fetch(target,data.length,(n,total) -> {
                assert n>=last[0] && total==data.length;
                last[0]=n;
            });
            assert requests.get()==2 && last[0]==data.length;
            assert Arrays.equals(Files.readAllBytes(target.toPath()),data);
            pack.beginCommit();
            pack.cancel();
            assert !pack.cancelled();
            PackDownload model=new PackDownload(base+"/model.gram","");
            assert model.grammar;
            model.fetch(target,4,ignore);
            assert Files.size(target.toPath())==4;
            model.cancel();
            reject(model::beginCommit);
            for(String name:new String[]{"error.qyd","loop.qyd","downgrade.qyd","wrong.gram"})
                reject(() -> new PackDownload(base+"/"+name,"").fetch(target,data.length,ignore));
            reject(() -> new PackDownload(base+"/a.qyd","f".repeat(64)).fetch(target,data.length,ignore));
            for(String name:new String[]{"a.qyd","chunk.qyd"})
                reject(() -> new PackDownload(base+"/"+name,"").fetch(target,1024,ignore));
            PackDownload fallback=new PackDownload(new String[]{base+"/error.qyd", base+"/a.qyd"}, digest);
            fallback.fetch(target,data.length,ignore);
            assert Arrays.equals(Files.readAllBytes(target.toPath()),data);
            PackDownload voice=new PackDownload(base+"/model.int8.onnx","");
            assert voice.voice && !voice.grammar && !voice.neural && voice.voiceModel()==null;
            assert new PackDownload(base+"/model.onnx",VoiceModel.PARA.sha).voiceModel()==VoiceModel.PARA;
            assert new PackDownload(base+"/model.onnx",VoiceModel.QWEN.sha).voiceModel()==null;
            reject(() -> new PackDownload(base+"/model.gguf",QwenPack.SOURCE));
            if(Files.isRegularFile(Path.of("offline-asr/qwen/rows.txt"))){
                QwenPack converter=QwenPackTest.converter();
                int before=requests.get();
                PackDownload invalid=new PackDownload(converter,()->new ByteArrayInputStream(data));
                reject(()->invalid.fetch(target,QwenPack.DOWNLOAD,ignore));
                assert !target.exists() && requests.get()==before;
                PackDownload cancelledLocal=new PackDownload(converter,()->{throw new AssertionError("opened after cancel");});
                cancelledLocal.cancel();
                reject(()->cancelledLocal.fetch(target,QwenPack.DOWNLOAD,ignore));
                assert requests.get()==before;
                int[] attempts={0};
                PackDownload.Progress routes=new PackDownload.Progress(){
                    public void connecting(String host,int attempt,int count){
                        assert host.equals("127.0.0.1") && count==3;
                        attempts[0]++;
                        assert attempt==attempts[0] && !target.exists();
                    }
                    public void update(long bytes,long total){assert total==QwenPack.DOWNLOAD;}
                };
                String[] urls={base+"/error.gguf",base+"/bad.gguf",base+"/original.gguf"};
                PackDownload qwen=new PackDownload(urls,QwenPack.SOURCE,converter);
                if(qwenFile==null){
                    reject(()->qwen.fetch(target,QwenPack.DOWNLOAD,routes));
                    assert !target.exists();
                }else{
                    qwen.fetch(target,QwenPack.DOWNLOAD,routes);
                    assert Files.size(target.toPath())==QwenPack.INSTALLED;
                    PackDownload local=new PackDownload(converter,()->Files.newInputStream(Path.of(qwenFile)));
                    assert local.importing() && local.voiceModel()==VoiceModel.QWEN;
                    local.fetch(target,QwenPack.DOWNLOAD,ignore);
                    assert Files.size(target.toPath())==QwenPack.INSTALLED;
                    System.out.println("Qwen HTTPS fallback and local file both verified the full Q8 and trimmed SHA-256");
                }
                assert attempts[0]==3 && requests.get()==before+3;
            }
            int start=requests.get();
            PackDownload slow=new PackDownload(new String[]{base+"/chunk.qyd",base+"/a.qyd"},"");
            try {
                slow.fetch(target,data.length,(n,total) -> slow.cancel());
                throw new AssertionError("cancel ignored");
            } catch(IOException cancelled) { assert slow.cancelled(); }
            assert requests.get()==start+1;
            reject(slow::beginCommit);
            System.out.println("Loopback HTTPS, redirects, integrity, streaming limits and cancellation OK");
        } finally {
            server.stop(0);
        }
    }
}
