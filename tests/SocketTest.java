// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.io.*;
import java.net.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.*;
import static java.nio.charset.StandardCharsets.US_ASCII;

public final class SocketTest {
    private static void serve(ServerSocket listener,int test) throws Exception {
        try(Socket client=listener.accept()) {
            client.setSoTimeout(5000);
            DataInputStream in=new DataInputStream(client.getInputStream());
            StringBuilder request=new StringBuilder();
            while(!request.toString().endsWith("\r\n\r\n")) request.append((char)in.readUnsignedByte());
            String key=request.toString().split("Sec-WebSocket-Key: ")[1].split("\r\n")[0];
            String accept=Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1")
                .digest((key+"258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(US_ASCII)));
            DataOutputStream out=new DataOutputStream(client.getOutputStream());
            out.writeBytes("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\n"+
                "Connection: Upgrade\r\nSec-WebSocket-Accept: "+(test==1?"wrong":accept)+"\r\n\r\n");
            if(test==1) return;
            if(test==2) { out.writeByte(129); out.writeByte(127); out.writeLong(1048577);return; }
            if(test==3) { out.writeByte(128); out.writeByte(0);return; }
            assert in.readUnsignedByte()==130 && in.readUnsignedByte()==254;
            assert in.readUnsignedShort()==1280;
            byte[] mask=in.readNBytes(4);
            for(int i=0;i<1280;i++) assert (byte)(in.readByte()^mask[i%4])==(byte)i;
            out.write(new byte[]{1,1,'a',(byte)137,1,'!',(byte)128,1,'b'});
            assert in.readUnsignedByte()==138 && in.readUnsignedByte()==129;
            byte[] pong=in.readNBytes(5);
            assert (pong[0]^pong[4])=='!';
        }
    }
    public static void main(String[] args) throws Exception {
        char[] pass="localtest".toCharArray();
        KeyStore store=KeyStore.getInstance(new File(args[0]),pass);
        KeyManagerFactory keys=KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keys.init(store,pass);
        TrustManagerFactory trust=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        trust.init(store);
        SSLContext tls=SSLContext.getInstance("TLS");
        tls.init(keys.getKeyManagers(),trust.getTrustManagers(),null);
        SSLContext.setDefault(tls);
        try(ServerSocket listener=tls.getServerSocketFactory().createServerSocket(0,1,InetAddress.getByName("127.0.0.1"))) {
            for(int i=0;i<4;i++) {
                int test=i;
                FutureTask<Void> task=new FutureTask<>(()->{serve(listener,test);return null;});
                new Thread(task).start();
                try(SpeechSocket socket=new SpeechSocket()) {
                    socket.open("127.0.0.1",listener.getLocalPort(),"/asr","");
                    if(test==1) throw new AssertionError("invalid accept");
                    if(test==0) {
                        byte[] pcm=new byte[1280];
                        for(int j=0;j<pcm.length;j++) pcm[j]=(byte)j;
                        socket.send(2,pcm);
                    }
                    byte[] data=socket.receive(1);
                    assert test==0 && Arrays.equals(data,new byte[]{'a','b'});
                } catch(ProtocolException rejected){assert test!=0;}
                task.get(6,TimeUnit.SECONDS);
            }
        }
        System.out.println("Speech TLS, masked PCM, fragments, ping, invalid upgrade, size and continuation OK");
    }
}
