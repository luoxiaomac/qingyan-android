// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

// Same full-spelling and score checks as the IME. No touch repairs or learning.
// Report aggregate counts only. No input text is printed.
final class SemanticReplay {
    public static void main(String[] args) throws Exception {
        assert SentenceRanker.dropsParticle("今天去玩吧","今天去玩把");
        assert !SentenceRanker.dropsParticle("今天去玩把","今天去玩吧");
        assert !SentenceRanker.dropsParticle("今天去玩吧","今天去玩呀");
        assert !SentenceRanker.dropsParticle("今天去玩吧","明天去玩把");
        assert !SentenceRanker.dropsParticle("去玩吧","去玩把");
        short[] ids=new short[65536];
        ByteBuffer.wrap(Files.readAllBytes(Path.of(args[0]))).order(ByteOrder.LITTLE_ENDIAN)
                .asShortBuffer().get(ids);
        SentenceRanker net=new SentenceRanker(Files.readAllBytes(Path.of(args[1])),ids);
        try(Session s=new Session("build/ink.qyd",args.length>2?args[2]:null)) {
            if(!s.ready()) throw new IllegalStateException("Check dictionary and grammar");
            for(String group:new String[]{"chat100","daily80"}) {
                replay(s,net,group,false);
                replay(s,net,group,true);
            }
        }
    }

    private static void replay(Session s,SentenceRanker net,String group,boolean nine) throws Exception {
        int seen=0,hit=0,ranked=0,wins=0,losses=0,covered=0;
        long[] timing=new long[100];
        String[] suites=group.equals("daily80")?new String[]{group}:new String[]{"chat60","chat40"};
        for(String suite:suites)
        for(String line:Files.readAllLines(Path.of("tests/device/"+suite+".txt"))) {
            String[] row=line.split(" ");
            String code=Revision.code(nine,row[1]);
            String[] items=s.suggest(nine,code,null);
            int[] scores=s.scores();
            if(s.request()!=null) {
                items=s.rank(s.request());
                scores=s.request().scores;
            }
            String[] before=items.clone();
            int[] saved=scores.clone();
            long start=System.nanoTime();
            String[] result=net.rerank(items,scores,"",code,nine,s.hasModel());
            if(seen==timing.length) timing=Arrays.copyOf(timing,seen*2);
            timing[seen++]=(System.nanoTime()-start)/1000;
            assert Arrays.equals(result,net.rerank(items,scores,"",code,nine,s.hasModel(),true));
            assert Arrays.equals(saved,scores) && Arrays.equals(before,items);
            assert result==items || Revision.editable(nine,code,result);
            boolean a=items.length>0 && items[0].equals(row[2]);
            boolean b=result.length>0 && result[0].equals(row[2]);
            if(a) hit++;
            if(b) ranked++;
            if(a && !b) losses++;
            if(!a && b) wins++;
            for(int i=0;i<items.length;i+=2)
                if(items[i].equals(row[2])) { covered++; break; }
        }
        net.clearWindows();
        assert seen==(group.equals("daily80")?80:100);
        Arrays.sort(timing,0,seen);
        System.out.printf("%s %d gram=%b count=%d direct=%d neural=%d wins=%d losses=%d covered=%d p95=%dus%n",
            group,nine?9:26,s.hasModel(),seen,hit,ranked,wins,losses,covered,timing[(seen*95-1)/100]);
    }
}
