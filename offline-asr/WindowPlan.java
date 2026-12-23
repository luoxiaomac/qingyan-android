// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;
import java.util.function.Consumer;

/** Keep first decode busy to extract only mandatory windows; check PCM coverage. */
public final class WindowPlan {
    public static void main(String[] args) throws Exception {
        for (String file : args) {
            byte[] data=Files.readAllBytes(Paths.get(file));
            List<Integer> bounds=new ArrayList<>();
            List<Consumer<String>> callbacks=new ArrayList<>();
            OfflineStream stream=new OfflineStream((audio,cb)->{
                if (callbacks.isEmpty()) callbacks.add(cb);
                else {
                    int pos=bounds.isEmpty()?0:bounds.get(bounds.size()-1);
                    if (!Arrays.equals(data,pos,pos+audio.length,audio,0,audio.length))
                        throw new AssertionError("PCM gap");
                    bounds.add(pos+audio.length);
                    cb.accept("示例");
                }
            },s->{},s->{if(s==null)throw new AssertionError();});
            for(int i=0;i<data.length;i+=1280)
                stream.accept(Arrays.copyOfRange(data,i,Math.min(i+1280,data.length)));
            stream.finish();
            callbacks.get(0).accept("");
            if (bounds.get(bounds.size()-1)!=data.length)throw new AssertionError();
            System.out.println(bounds);
        }
    }
}
