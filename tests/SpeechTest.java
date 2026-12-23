// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;

public class SpeechTest {
    private static void framing(int length,int confirmAt) {
        byte[] source=new byte[length];
        new Random(27).nextBytes(source);
        SpeechFrames audio=new SpeechFrames();
        ByteArrayOutputStream sent=new ByteArrayOutputStream();
        for(int pos=0;pos<length;) {
            int n=Math.min(pos<640?320:640,length-pos);
            audio.write(source,pos,n);
            pos+=n;
            if(audio.size()>=confirmAt) audio.drain(frame->{
                assert frame.length==1280;
                sent.write(frame,0,frame.length);
            },false);
            else assert sent.size()==0;
        }
        if(length>=confirmAt) {
            audio.drain(frame->sent.write(frame,0,frame.length),true);
            audio.drain(frame->{throw new AssertionError("duplicate tail");},true);
            assert Arrays.equals(sent.toByteArray(),source);
        } else assert sent.size()==0;
        assert Arrays.equals(audio.toByteArray(),source);
    }
    public static void main(String[] args) throws Exception {
        assert ErrorText.account(402,"").equals(ErrorText.DEBT);
        assert ErrorText.account(403,"FailedOperation.ServiceIsolate").equals(ErrorText.DEBT);
        assert ErrorText.account(429,"insufficient_quota").equals(ErrorText.QUOTA);
        assert ErrorText.account(403,"Insufficient Balance").equals(ErrorText.DEBT);
        assert ErrorText.account(401,"invalid api key")==null;
        assert ErrorText.account(429,"rate_limit_exceeded")==null;
        for(boolean debtFirst:new boolean[]{true,false}) {
            CompletableFuture<String> live=new CompletableFuture<>(), second=new CompletableFuture<>();
            SpeechRace r=new SpeechRace(live,second);
            if(!debtFirst) second.completeExceptionally(new IOException());
            live.completeExceptionally(ErrorText.tencent(4005,"private"));
            if(debtFirst) second.completeExceptionally(new IOException());
            try { r.await();throw new AssertionError(); }
            catch(ExecutionException e) { assert ErrorText.hint(e).equals("腾讯云 · "+ErrorText.DEBT); }
        }
        CompletableFuture<String> ok=new CompletableFuture<>(), debt=new CompletableFuture<>();
        SpeechRace fallback=new SpeechRace(debt,ok);
        debt.completeExceptionally(ErrorText.tencent(4005,""));
        ok.complete("成功");
        assert fallback.await().equals("成功");
        for(int delay:new int[]{0,120,200,320,500})
            for(int bytes:new int[]{640,3840,3850,15998,16000,1920000}) framing(bytes,delay*32);
        for(boolean flip:new boolean[]{true,false}) {
            for(int failure=0;failure<4;failure++) {
                CompletableFuture<String> a=new CompletableFuture<>(), b=new CompletableFuture<>();
                SpeechRace race=flip?new SpeechRace(b,a):new SpeechRace(a,b);
                if((failure&1)!=0) a.completeExceptionally(new IOException()); else a.complete("早");
                if(failure==0) assert race.await().equals("早");
                if((failure&2)!=0) b.complete(" "); else b.complete("晚");
                if(failure==3) {
                    try {race.await();throw new AssertionError("empty speech");}
                    catch(ExecutionException expected) {}
                } else assert race.await().equals(failure==1?"晚":"早");
            }
        }
        System.out.println("30 PCM onset, cancellation and tail cases; 8 final races OK");
    }
}
