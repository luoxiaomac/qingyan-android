// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.nio.ByteBuffer;

// Platform-independent scoring shared by the IME and the offline replay.
class SentenceRanker {
    private final ByteBuffer weights;
    private final short[] ids;
    // Owned solely by the serial scorer, scoped to this model and input field.
    private static final int WINDOW_BYTES=64*800; // NextChar::cacheBytes, checked in JNI
    private static final byte[] ZERO_PAGE=new byte[1024];
    private ByteBuffer windows;
    void clearWindows() {
        if(windows==null) return;
        windows.clear();
        while(windows.hasRemaining()) windows.put(ZERO_PAGE,0,Math.min(windows.remaining(),ZERO_PAGE.length));
        windows.clear();
    }
    static { System.loadLibrary("ink"); }
    private static native float difference(ByteBuffer data,int[] tokens,boolean follow);
    private static native int best(ByteBuffer data,int[] prefix,int[] tokens,int[] decScores,int count,int seqLen,float lambda,ByteBuffer windows);

    SentenceRanker(byte[] bytes,short[] vocabulary) {
        ids=vocabulary;
        weights=ByteBuffer.allocateDirect(bytes.length);
        weights.put(bytes).rewind();
    }

    // Same category as tools/lexicon.py (terminal flag 4). A left-to-right
    // model cannot check a final substitution against any following text.
    private static final String PARTICLES="了嘛吗呢吧呀啦啊哇哦呗喽咯";
    static boolean dropsParticle(String first,String alternative) {
        int end=first.length()-1;
        return end>=4 && alternative.length()==end+1 &&
                PARTICLES.indexOf(first.charAt(end))>=0 &&
                PARTICLES.indexOf(alternative.charAt(end))<0 &&
                first.regionMatches(0,alternative,0,end);
    }

    // Full-sentence N-best rerank fused with QYD decoder scores. Never synthesize
    // candidates or promote an incomplete spelling, even when a short prefix scores well.
    String[] rerank(String[] pairs,int[] decScores,String previous,String raw,boolean nine,boolean hasGram) {
        return rerank(pairs,decScores,previous,raw,nine,hasGram,false);
    }

    String[] rerank(String[] pairs,int[] decScores,String previous,String raw,boolean nine,boolean hasGram,
                    boolean reuse) {
        if(pairs.length<4 || !Revision.editable(nine,raw,pairs)) return pairs;
        if(decScores!=null && decScores.length>=pairs.length/2) {
            String first=pairs[0];
            int length=first.length();
            if(length>=1 && length<=48) {
                int margin=hasGram ? (nine ? 75 : 45) : 60;
                int baseScore=decScores[0];
                int capacity=nine?16:6;
                int[] origIdx=new int[capacity];
                int[] candScores=new int[capacity];
                int maxLen=length;
                int limit=Math.min(capacity*2,pairs.length);
                if(nine) {
                    for(int i=2;i+1<limit;i+=2) {
                        int idx=i/2;
                        if(baseScore-decScores[idx]>margin) continue;
                        int cl=pairs[i].length();
                        if(Math.abs(cl-length)<=1 && cl>maxLen && cl<=48 &&
                                Revision.editable(nine,raw,new String[]{pairs[i],pairs[i+1]})) maxLen=cl;
                    }
                }
                int[] flat=new int[capacity*maxLen];
                int count=0;
                for(int i=0;i+1<limit && count<capacity;i+=2) {
                    int idx=i/2;
                    if(idx>0 && baseScore-decScores[idx]>margin) continue;
                    String cand=pairs[i];
                    int cl=cand.length();
                    if(cl!=length && (!nine || Math.abs(cl-length)>1 || cl>maxLen)) continue;
                    if(idx>0 && !pairs[i+1].equals(pairs[1]) &&
                            !Revision.editable(nine,raw,new String[]{cand,pairs[i+1]})) continue;
                    boolean ok=true;
                    for(int j=0;j<cl;j++) {
                        int tok=ids[cand.charAt(j)];
                        if(tok==0) { ok=false; break; }
                        flat[count*maxLen+j]=tok;
                    }
                    if(!ok) continue;
                    origIdx[count]=i;
                    candScores[count]=decScores[idx];
                    if(nine && hasGram && idx>0 && dropsParticle(first,cand))
                        candScores[count]-=24;
                    count++;
                }
                if(count>=2 && origIdx[0]==0) {
                    int preLen=Math.min(4,previous.length());
                    int[] pre=new int[preLen];
                    boolean preOk=true;
                    for(int j=0;j<preLen;j++) {
                        int tok=ids[previous.charAt(previous.length()-preLen+j)];
                        if(tok==0) { preOk=false; break; }
                        pre[j]=tok;
                    }
                    float decoderWeight=.70f;
                    // High-confidence whole-word hits keep the decoder winner unless
                    // the neural margin is clearly larger. Tuned only as a general guard.
                    if(!nine && confidentInitials(raw, pairs[1])) {
                        decoderWeight=1.25f;
                        candScores[0]+=48;
                    }
                    if(nine && hasGram) {
                        // Short fragments have many near ties. Require clear
                        // neural evidence before changing the original winner.
                        // Longer sentences accumulate more grammar joins.
                        decoderWeight=length<=4 ? .30f : length<8 ? .80f : .40f;
                        candScores[0]+=length<=4 ? 18 : length<8 ? 3 : 6;
                    }
                    if(reuse && windows==null) windows=ByteBuffer.allocateDirect(WINDOW_BYTES);
                    int winner=best(weights,preOk?pre:null,flat,candScores,count,maxLen,decoderWeight,
                            reuse?windows:null);
                    if(winner>0 && winner<count) {
                        int winPos=origIdx[winner];
                        String[] improved=pairs.clone();
                        System.arraycopy(pairs,0,improved,2,winPos);
                        improved[0]=pairs[winPos];
                        improved[1]=pairs[winPos+1];
                        return improved;
                    }
                }
                return pairs;
            }
        }
        return rerankPair(pairs,previous,raw,nine);
    }

    static boolean confidentFull(String raw, String spelling) {
        return raw!=null && spelling!=null && spelling.replace("'", "").equals(raw);
    }

    static boolean confidentInitials(String raw, String spelling) {
        if(raw==null || spelling==null || raw.isEmpty() || confidentFull(raw, spelling)) return false;
        String[] parts=spelling.split("'");
        if(parts.length<2 || parts.length!=raw.length()) return false;
        for(int i=0;i<parts.length;i++) {
            if(parts[i].isEmpty() || parts[i].charAt(0)!=raw.charAt(i)) return false;
        }
        return true;
    }

    private String[] rerankPair(String[] pairs,String previous,String raw,boolean nine) {
        String first=pairs[0];
        int length=first.length();
        for(int i=2;i+1<Math.min(10,pairs.length);i+=2) {
            String alt=pairs[i];
            if(alt.length()!=length || first.equals(alt)) continue;
            if(!pairs[i+1].equals(pairs[1]) &&
                    !Revision.editable(nine,raw,new String[]{alt,pairs[i+1]})) continue;
            int at=0;
            while(first.charAt(at)==alt.charAt(at)) at++;
            boolean follow=at+1<length;
            if(follow && !first.regionMatches(at+2,alt,at+2,length-at-2)) continue;

            String context=previous+first.substring(0,at);
            int len=Math.min(4,context.length());
            int[] tokens=new int[len+(follow?5:3)];
            tokens[0]=2;
            for(int j=0;j<len;j++) tokens[j+1]=ids[context.charAt(context.length()-len+j)];
            tokens[len+1]=ids[first.charAt(at)];
            tokens[len+2]=ids[alt.charAt(at)];
            if(follow) {
                tokens[len+3]=ids[first.charAt(at+1)];
                tokens[len+4]=ids[alt.charAt(at+1)];
            }
            for(int token:tokens) if(token==0) return pairs;
            float threshold=(nine?3f:3.5f)+0.4f*(i/2-1);
            if(!nine && confidentInitials(raw, pairs[1])) threshold+=2.5f;
            if(!(difference(weights,tokens,follow)>threshold)) return pairs;
            String[] improved=pairs.clone();
            System.arraycopy(pairs,0,improved,2,i);
            improved[0]=alt;
            improved[1]=pairs[i+1];
            return improved;
        }
        return pairs;
    }
}
