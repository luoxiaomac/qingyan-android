// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import org.qingyan.offline.VoiceModel;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.*;

/**
 * Streaming projection of one pinned speech.cpp Q8_0 file. Never interpret an
 * unknown GGUF. Only the fixed-size, fingerprinted header controls parsing.
 * No untrimmed weights are written to storage.
 */
final class QwenPack {
    static final long DOWNLOAD=841502336L, INSTALLED=753588672L;
    static final String SOURCE="416e10c15b4a3d9002bd337d18fc450233fdf68502b6e10d1379d2789838afd0";
    private static final String HEADER="0a415c945c507bab00f82aa05712ab1a7c6a3aa959fecf8309f7ed17ac510214";
    private static final int ORIGINAL=151936, KEPT=73728, STRIDE=1088;
    private static final int TABLE=5354496, COMPACT=2531136, BEFORE_EMBEDDING=202652288;
    private final byte[] mask;

    QwenPack(InputStream selection) throws IOException {
        mask=new byte[ORIGINAL/8];
        new DataInputStream(selection).readFully(mask);
        if(selection.read()!=-1)throw invalid();
    }
    private boolean keep(int i){return (mask[i/8] & (1<<(i%8)))!=0;}
    private static PackDownload.Failure invalid(){return new PackDownload.Failure("Qwen 模型版本或校验不匹配");}
    private static MessageDigest digest(){
        try{return MessageDigest.getInstance("SHA-256");}
        catch(NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }
    private static void verify(byte[] hash,String expected) throws IOException {
        for(int i=0;i<hash.length;i++)
            if((hash[i]&255)!=Integer.parseInt(expected.substring(2*i,2*i+2),16))throw invalid();
    }

    void convert(InputStream source, OutputStream target) throws IOException {
        MessageDigest original=digest(), trimmed=digest();
        DataInputStream in=new DataInputStream(new DigestInputStream(source,original));
        DigestOutputStream out=new DigestOutputStream(target,trimmed);
        byte[] header=new byte[TABLE];
        in.readFully(header);
        verify(digest().digest(header),HEADER);
        out.write(rewrite(header));
        byte[] block=new byte[STRIDE*128];
        copy(in,out,block,BEFORE_EMBEDDING);
        // Q8_0 uses 34 bytes per 32 values, with 1024 values per row.
        for(int i=0;i<ORIGINAL;i+=128) {
            int count=Math.min(128,ORIGINAL-i);
            in.readFully(block,0,count*STRIDE);
            int n=0;
            for(int row=0;row<count;row++)if(keep(i+row)){
                System.arraycopy(block,row*STRIDE,block,n,STRIDE);
                n+=STRIDE;
            }
            out.write(block,0,n);
        }
        copy(in,out,block,DOWNLOAD-TABLE-BEFORE_EMBEDDING-ORIGINAL*STRIDE);
        if(in.read()!=-1)throw invalid();
        verify(original.digest(),SOURCE);
        verify(trimmed.digest(),VoiceModel.QWEN.sha);
    }
    private static void copy(DataInputStream in,OutputStream out,byte[] block,long size)throws IOException{
        while(size>0){
            int n=(int)Math.min(size,block.length);
            in.readFully(block,0,n);
            out.write(block,0,n);
            size-=n;
        }
    }

    private static void through(ByteBuffer src,ByteBuffer dst,int end){
        dst.put(src.array(),src.position(),end-src.position());
        src.position(end);
    }
    private static void ids(ByteBuffer src,ByteBuffer dst,int count){
        // Added and control IDs are the final 62 tokens. All are retained.
        for(int i=0;i<count;i++)dst.putInt(src.getInt()-(151705-KEPT));
    }
    private void strings(ByteBuffer src,ByteBuffer dst,int first,int count,int kept)throws IOException{
        if(src.getLong()!=count)throw invalid();
        dst.putLong(kept);
        int n=0;
        for(int i=0;i<count;i++){
            int pos=src.position();
            int bytes=(int)src.getLong();
            src.position(src.position()+bytes);
            if(keep(i+first)){dst.put(src.array(),pos,bytes+8);n++;}
        }
        if(n!=kept)throw invalid();
    }
    private byte[] rewrite(byte[] header)throws IOException{
        ByteBuffer src=ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
        ByteBuffer dst=ByteBuffer.allocate(COMPACT).order(ByteOrder.LITTLE_ENDIAN);
        through(src,dst,97);
        byte[] suffix=" experimental ZH-EN 73728".getBytes(StandardCharsets.US_ASCII);
        dst.putLong(src.getLong()+suffix.length);
        through(src,dst,119);
        dst.put(suffix);
        through(src,dst,2799);
        src.getInt();
        dst.putInt(KEPT);
        through(src,dst,3542);
        ids(src,dst,2); // EOS
        through(src,dst,3643);
        strings(src,dst,0,151705,KEPT);
        through(src,dst,2587511);
        // In this export, merge i produces token i+256.
        strings(src,dst,256,151387,KEPT-256-62);
        through(src,dst,5319120);
        ids(src,dst,62);
        through(src,dst,5319423);
        ids(src,dst,48);
        for(int i=0;i<613;i++){
            int n=(int)src.getLong();
            int start=src.position()-8;
            src.position(src.position()+n);
            int dims=src.getInt();
            src.position(src.position()+dims*8+4);
            dst.put(header,start,src.position()-start);
            long offset=src.getLong();
            if(offset==BEFORE_EMBEDDING)dst.putLong(dst.position()-12,KEPT);
            dst.putLong(offset>BEFORE_EMBEDDING?offset-(ORIGINAL-KEPT)*STRIDE:offset);
        }
        if(dst.remaining()>=32)throw invalid();
        return dst.array();
    }
}
