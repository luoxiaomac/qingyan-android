// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;
import java.util.*;
import java.util.function.Consumer;

public class OfflineStreamTest {
    static class Test {
        List<String> shown=new ArrayList<>(), result=new ArrayList<>();
        Queue<Consumer<String>> callbacks=new ArrayDeque<>();
        List<byte[]> inputs=new ArrayList<>();
        List<Boolean> modes=new ArrayList<>();
        OfflineStream stream;
        Test() { this(false); }
        Test(boolean itn) {
            stream=new OfflineStream((pcm,format,callback)->{
                modes.add(format);
                assert callbacks.isEmpty();
                assert pcm.length>=3840 && pcm.length<=480000;
                inputs.add(pcm);
                callbacks.add(callback);
            },itn,shown::add,result::add);
        }
        void feed(byte[] data) {
            for(int i=0;i<data.length;i+=1280)
                stream.accept(Arrays.copyOfRange(data,i,Math.min(i+1280,data.length)));
        }
        void reply(String s) {callbacks.remove().accept(s);}
    }
    public static void main(String[] args) {
        Random random=new Random(71);
        for(int n:new int[]{480002,960000,OfflineStream.LIMIT}) {
            byte[] data=new byte[n];
            random.nextBytes(data);
            Arrays.fill(data,220000,255000,(byte)0);
            Test t=new Test();
            t.feed(data);
            assert t.inputs.size()==1;
            t.stream.finish();
            t.reply("过期");
            int pos=0;
            while(!t.callbacks.isEmpty()) {
                byte[] pcm=t.inputs.get(t.inputs.size()-1);
                assert Arrays.equals(data,pos,pos+pcm.length,pcm,0,pcm.length);
                pos+=pcm.length;
                t.reply("段");
            }
            assert pos==n && t.result.size()==1 && t.shown.isEmpty();
            t.stream.finish();
            assert t.result.size()==1;
        }
        byte[] early=new byte[16640];
        random.nextBytes(early);
        // Same PCM at release: a preview is reusable only in literal mode.
        byte[] rest=new byte[230400-early.length];
        random.nextBytes(rest);
        for(boolean enabled:new boolean[]{false,true}) for(boolean busy:new boolean[]{false,true}) {
            Test mode=new Test(enabled);
            mode.feed(early);
            mode.feed(rest);
            mode.reply("今天");
            if(!busy) mode.reply("今天二十号");
            mode.stream.finish();
            if(busy) mode.reply("今天二十号");
            if(enabled) mode.reply("今天20号。");
            assert mode.modes.equals(enabled ? Arrays.asList(false,false,true) : Arrays.asList(false,false));
            assert mode.result.equals(Collections.singletonList(enabled?"今天20号。":"今天二十号"));
        }
        Test split=new Test(true);
        byte[] continuous=new byte[480000];
        random.nextBytes(continuous);
        split.feed(continuous);
        split.stream.finish();
        split.reply("预览");
        split.reply("今天去北。");
        split.reply("京，明天回家。。");
        assert split.result.equals(Collections.singletonList("今天去北京，明天回家。"));
        assert split.modes.equals(Arrays.asList(false,true,true));
        Test probe=new Test(true);
        probe.feed(early);
        probe.reply("我");
        assert probe.shown.equals(Collections.singletonList("我")) && probe.result.isEmpty();
        probe.stream.finish();
        probe.reply("我。");
        assert probe.result.equals(Collections.singletonList("我。"));
        assert probe.modes.equals(Arrays.asList(false,true));
        Test shortFinal=new Test(true);
        shortFinal.feed(early);
        shortFinal.reply("今天二十号");
        shortFinal.stream.finish();
        shortFinal.reply("今天20号。");
        assert shortFinal.modes.equals(Arrays.asList(false,true));
        assert shortFinal.result.equals(Collections.singletonList("今天20号。"));
        byte[] data=new byte[16640];
        random.nextBytes(data);
        Test t=new Test();
        t.feed(data);
        t.stream.finish();
        t.reply("完整");
        assert t.result.equals(Collections.singletonList("完整")) && t.inputs.size()==1;
        t=new Test();
        t.feed(data);
        t.reply("完成");
        t.stream.finish();
        assert t.result.equals(Collections.singletonList("完成")) && t.inputs.size()==1;
        t=new Test();
        t.feed(data);
        t.stream.cancel();
        t.reply("迟到");
        assert t.shown.isEmpty() && t.result.isEmpty();
        t=new Test();
        t.feed(data);
        t.reply("你好😀");
        assert t.shown.get(0).equals("你好");
        t.feed(data);
        t.reply("你好吗");
        t.feed(data); t.feed(new byte[5120]);
        t.stream.finish();
        t.reply(null);
        assert t.result.isEmpty() && t.callbacks.size()==1;
        t.reply("定稿");
        assert t.result.equals(Collections.singletonList("定稿"));
        t=new Test();
        t.feed(data);
        t.stream.finish();
        t.reply(null);
        t.reply(null);
        assert t.result.size()==1 && t.result.get(0)==null;
        t=new Test();
        t.feed(data);
        t.reply("开始");
        t.feed(new byte[32000]);
        assert t.inputs.size()==1;
        t.stream.finish();
        t.reply("最终");
        assert t.result.equals(Collections.singletonList("最终"));
        t=new Test();
        t.feed(new byte[32000]);
        assert t.inputs.isEmpty();
        t.stream.finish();
        t.reply("");
        assert t.result.equals(Collections.singletonList(""));
        System.out.println("offline streaming OK");
    }
}
