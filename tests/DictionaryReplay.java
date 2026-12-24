// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;

// Public synthetic fixtures only. Run the same complete-spelling ranking as SemanticReplay.
final class DictionaryReplay {
    public static void main(String[] args) throws Exception {
        short[] ids=new short[65536];
        ByteBuffer.wrap(Files.readAllBytes(Path.of(args[0]))).order(ByteOrder.LITTLE_ENDIAN)
                .asShortBuffer().get(ids);
        SentenceRanker net=new SentenceRanker(Files.readAllBytes(Path.of(args[1])),ids);
        try(Session s=new Session(args[3],args[2])) {
            if(!s.ready() || !s.hasModel()) throw new IllegalStateException("Missing model");
            for(boolean nine:new boolean[]{false,true})
            for(String line:Files.readAllLines(Path.of(args[4]))) {
                String[] row=line.split(" ");
                String code=Revision.code(nine,row[1]);
                s.suggest(nine,code,null);
                Session.Request q=s.request();
                String[] items=s.rank(q);
                String[] result=net.rerank(items,q.scores,"",code,nine,true);
                int rank=0;
                for(int i=0;i<result.length;i+=2)
                    if(row[2].equals(result[i])) { rank=i/2+1; break; }
                System.out.printf("%s %d %s %d %s %s%n",row[0],nine?9:26,row[2],rank,
                    items.length>0?items[0]:"-", result.length>0?result[0]:"-");
                net.clearWindows();
            }
        }
    }
}
