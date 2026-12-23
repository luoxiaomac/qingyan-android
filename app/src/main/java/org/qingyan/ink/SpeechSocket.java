// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.io.*;
import java.net.*;
import java.security.*;
import java.util.*;
import javax.net.ssl.*;
import static java.nio.charset.StandardCharsets.US_ASCII;

/** One short-lived TLS connection. No proxies, redirects, compression extensions or credential logging. */
final class SpeechSocket implements Closeable {
    private final SecureRandom random=new SecureRandom();
    private final Socket transport=new Socket();
    private volatile SSLSocket secure;
    private DataInputStream in;
    private OutputStream out;
    private static final int LIMIT=1024*1024;

    void open(String host,String path,String headers) throws Exception {
        open(host,443,path,headers);
    }
    void open(String host,int port,String path,String headers) throws Exception {
        Socket raw=transport;
        raw.connect(new InetSocketAddress(host,port),5000);
        raw.setTcpNoDelay(true);
        raw.setSoTimeout(6000);
        SSLSocket tls=(SSLSocket)((SSLSocketFactory)SSLSocketFactory.getDefault()).createSocket(raw,host,port,true);
        secure=tls;
        tls.setSoTimeout(6000);
        SSLParameters options=tls.getSSLParameters();
        options.setEndpointIdentificationAlgorithm("HTTPS");
        tls.setSSLParameters(options);
        tls.startHandshake();
        out=new BufferedOutputStream(tls.getOutputStream());
        in=new DataInputStream(new BufferedInputStream(tls.getInputStream()));
        byte[] nonce=new byte[16];
        random.nextBytes(nonce);
        String key=Base64.getEncoder().encodeToString(nonce);
        String hostHeader=port==443 ? host : host+":"+port;
        String request="GET "+path+" HTTP/1.1\r\nHost: "+hostHeader+"\r\nUpgrade: websocket\r\n"+
            "Connection: Upgrade\r\nSec-WebSocket-Version: 13\r\nSec-WebSocket-Key: "+key+"\r\n"+headers+"\r\n";
        out.write(request.getBytes(US_ASCII));
        out.flush();
        StringBuilder response=new StringBuilder();
        while(response.length()<16384) {
            response.append((char)in.readUnsignedByte());
            if(response.length()>=4 && response.substring(response.length()-4).equals("\r\n\r\n")) break;
        }
        String[] lines=response.toString().split("\r\n");
        if(lines.length>0 && lines[0].matches("HTTP/1[.]1 402( .*)?"))
            throw new ErrorText.AccountError(ErrorText.DEBT);
        if(!response.toString().endsWith("\r\n\r\n") || lines.length==0 || !lines[0].matches("HTTP/1[.]1 101( .*)?"))
            throw new ProtocolException();
        String check=Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1")
                .digest((key+"258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(US_ASCII)));
        boolean accept=false, upgrade=false, connection=false;
        for(int idx=1;idx<lines.length;idx++) {
            String line=lines[idx];
            int i=line.indexOf(':');
            if(i<1) continue;
            String value=line.substring(i+1).trim();
            switch(line.substring(0,i).toLowerCase(Locale.ROOT)) {
                case "sec-websocket-accept": accept=value.equals(check); break;
                case "upgrade": upgrade|=hasToken(value,"websocket"); break;
                case "connection": connection|=hasToken(value,"upgrade"); break;
            }
        }
        if(!(accept && upgrade && connection)) throw new ProtocolException();
        raw.setSoTimeout(75000);
        tls.setSoTimeout(75000);
    }

    private static boolean hasToken(String header,String token) {
        for(String part:header.split(",")) if(part.trim().equalsIgnoreCase(token)) return true;
        return false;
    }

    synchronized void send(int opcode,byte[] payload) throws IOException {
        int n=payload.length;
        if(n>65535) throw new IOException();
        byte[] mask=new byte[4];
        random.nextBytes(mask);
        out.write(128|opcode);
        if(n<126) out.write(128|n);
        else { out.write(254); out.write(n>>8); out.write(n); }
        out.write(mask);
        byte[] masked=new byte[n];
        for(int i=0;i<n;i++) masked[i]=(byte)(payload[i]^mask[i%4]);
        out.write(masked);
        out.flush();
    }

    byte[] receive(int expected) throws IOException {
        ByteArrayOutputStream message=new ByteArrayOutputStream();
        boolean started=false;
        for(;;) {
            int a=in.readUnsignedByte(), b=in.readUnsignedByte(), op=a&15;
            if((a&112)!=0 || b>=128) throw new ProtocolException();
            long n=b==126?in.readUnsignedShort():b==127?in.readLong():b;
            boolean last=(a&128)!=0;
            if(op>=8) {
                if(!last || n<0 || n>125) throw new ProtocolException();
            } else if(n<0 || n>LIMIT-message.size()) {
                throw new ProtocolException();
            }
            byte[] payload=new byte[(int)n];
            in.readFully(payload);
            if(op==9) { send(10,payload); continue; }
            if(op==10) continue;
            if(op==8) throw new EOFException();
            if(op!=(started?0:expected)) throw new ProtocolException();
            message.write(payload);
            if(last) return message.toByteArray();
            started=true;
        }
    }

    public void close() {
        SSLSocket s=secure;
        if(s!=null) { try { s.close(); } catch(IOException ignored) {} }
        try { transport.close(); } catch(IOException ignored) {}
    }
}
