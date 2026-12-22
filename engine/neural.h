// SPDX-License-Identifier: LicenseRef-MITNC-1.0
#pragma once
#include <math.h>
#include <stdint.h>
#include <stddef.h>
#include <stdlib.h>
#include <string.h>
#ifdef __ARM_NEON
#include <arm_neon.h>
#endif

namespace ink {
// Fixed, digest-pinned int8 Safetensors layout. No arbitrary shapes or offsets
// are read from the input. The prefix is bounded to BOS plus four characters.
class NextChar {
    static constexpr int D=192, H=48, FF=768;
    const int8_t* data;
    const float* floats(size_t offset) const {
        return reinterpret_cast<const float*>(data+offset);
    }
    static float dot(const float* x,const int8_t* row,int n) {
#ifdef __ARM_NEON
        float32x4_t s0=vdupq_n_f32(0), s1=vdupq_n_f32(0), s2=vdupq_n_f32(0), s3=vdupq_n_f32(0);
        for(int i=0;i<n;i+=16) {
            int8x16_t b=vld1q_s8(row+i);
            int16x8_t lo=vmovl_s8(vget_low_s8(b)), hi=vmovl_s8(vget_high_s8(b));
            s0=vfmaq_f32(s0,vld1q_f32(x+i),   vcvtq_f32_s32(vmovl_s16(vget_low_s16(lo))));
            s1=vfmaq_f32(s1,vld1q_f32(x+i+4), vcvtq_f32_s32(vmovl_s16(vget_high_s16(lo))));
            s2=vfmaq_f32(s2,vld1q_f32(x+i+8), vcvtq_f32_s32(vmovl_s16(vget_low_s16(hi))));
            s3=vfmaq_f32(s3,vld1q_f32(x+i+12),vcvtq_f32_s32(vmovl_s16(vget_high_s16(hi))));
        }
        return vaddvq_f32(vaddq_f32(vaddq_f32(s0,s1),vaddq_f32(s2,s3)));
#else
        float sums[8]={};
        for(int i=0;i<n;i+=8)
            for(int j=0;j<8;j++) sums[j]+=x[i+j]*row[i+j];
        float result=0;
        for(float v:sums) result+=v;
        return result;
#endif
    }
    static void norm(float* x,const float* b) {
        float mean=0,var=0;
        for(int j=0;j<D;j++) mean+=x[j];
        mean/=D;
        for(int j=0;j<D;j++) { x[j]-=mean; var+=x[j]*x[j]; }
        float scale=1/sqrtf(var/D+1e-5f);
        for(int j=0;j<D;j++) x[j]=b[j]+b[D+j]*x[j]*scale;
    }
    static void linear(const float* x,int in,float* out,int count,const int8_t* w,const float* b) {
        for(int i=0;i<count;i++) out[i]=b[i]+b[count+i]*dot(x,w+i*in,in);
    }
    static void attend(float qkv[][3*D],int t,float* out) {
        for(int k=0;k<D;k+=H) {
            float a[5],sum=0,peak=-INFINITY;
            for(int i=0;i<=t;i++) {
                float score=0;
                for(int j=k;j<k+H;j++) score+=qkv[t][j]*qkv[i][D+j];
                a[i]=score/sqrtf(H);
                if(a[i]>peak) peak=a[i];
            }
            for(int i=0;i<=t;i++) sum+=(a[i]=expf(a[i]-peak));
            for(int j=k;j<k+H;j++) {
                float v=0;
                for(int i=0;i<=t;i++) v+=a[i]*qkv[i][2*D+j];
                out[j]=v/sum;
            }
        }
    }
public:
    static constexpr int bytes=4486280;
    explicit NextChar(const void* base):data(static_cast<const int8_t*>(base)+74376) {}
private:
    // Only one inference owns these six layers. Causal attention lets a
    // sibling candidate reuse an identical prefix at identical positions.
    struct Prefix {
        int ids[5],count;
        float layers[6][5][3*D];
    };
    // BOS and up to four preceding characters.
    void encode(const int* ids,int count,float* output,Prefix* previous=nullptr) const {
        const int8_t* tok=data+2839040;
        auto scale=floats(152064);
        float scratch[5][3*D],x[D],y[D],z[D],f[FF];
        float states[5][D];
        int start=0;
        if(previous) {
            // The final position must produce a hidden state even when
            // the new context is a shorter prefix of the preceding one.
            while(start<count-1 && start<previous->count && previous->ids[start]==ids[start]) ++start;
            memcpy(previous->ids,ids,size_t(count)*sizeof(int));
            previous->count=count;
        }
        for(int t=start;t<count;t++)
            for(int j=0;j<D;j++) states[t][j]=tok[ids[t]*D+j]*scale[ids[t]]+floats(102912)[t*D+j];
        for(int layer=0;layer<6;layer++) {
            auto* qkv=previous ? previous->layers[layer] : scratch;
            auto b=floats(16896*layer);
            auto w=data+184832+442368*layer;
            for(int t=start;t<count;t++) {
                for(int j=0;j<D;j++) x[j]=states[t][j];
                norm(x,b+1536);
                linear(x,D,qkv[t],3*D,w+331776,b+3072);
                if(layer==5 && t<count-1) continue;
                attend(qkv,t,y);
                linear(y,D,z,D,w+294912,b+2688);
                for(int j=0;j<D;j++) x[j]=(states[t][j]+=z[j]);
                norm(x,b+1920);
                linear(x,D,f,FF,w,b);
                for(float& v:f) v*=.5f*(1+erff(v*.70710678f));
                linear(f,FF,z,D,w+147456,b+2304);
                for(int j=0;j<D;j++) states[t][j]+=z[j];
            }
        }
        float* last=states[count-1];
        norm(last,floats(101376));
        for(int j=0;j<D;j++) output[j]=last[j];
    }
    float score(const float* state,int id) const {
        return floats(152064)[id]*dot(state,data+2839040+id*D,D);
    }
    static bool valid(const int* ids,int n) {
        for(int i=0;i<n;i++) if(ids[i]<0 || ids[i]>=8192) return false;
        return true;
    }
    // Across different contexts the softmax denominators no longer cancel.
    float logSumExp(const float* state) const {
        float logits[8192],peak=-INFINITY;
        const float* scales=floats(152064);
        const int8_t* emb=data+2839040;
        for(int i=0;i<8192;i++) {
            logits[i]=scales[i]*dot(state,emb+i*D,D);
            if(logits[i]>peak) peak=logits[i];
        }
        float sum=0;
        for(float x:logits) sum+=expf(x-peak);
        return peak+logf(sum);
    }
    float logProbability(const int* context,int count,int target) const {
        float state[D];
        encode(context,count,state);
        return score(state,target)-logSumExp(state);
    }
public:
    float delta(const int* ids,int n) const {
        if(n<3 || n>7 || !valid(ids,n)) return 0;
        float state[D];
        encode(ids,n-2,state);
        return score(state,ids[n-1])-score(state,ids[n-2]);
    }
    // [BOS, prefix..., first, rival, followingFirst, followingRival].
    float pairDelta(const int* ids,int n) const {
        if(n<5 || n>9 || ids[0]!=2 || !valid(ids,n)) return 0;
        int prefix=n-4;
        float diff=delta(ids,n-2);
        int context[5]={2};
        int count=1;
        for(int i=prefix==5?2:1;i<prefix;i++) context[count++]=ids[i];
        context[count]=ids[prefix];
        float a=logProbability(context,count+1,ids[prefix+2]);
        context[count]=ids[prefix+1];
        return diff+logProbability(context,count+1,ids[prefix+3])-a;
    }
    // Full-sentence N-best rerank fused with QYD decoder scores (5.5 units/nat).
    // Deduplicates shared 4-char context windows and skips softmax when all
    // candidates share the exact same context at a position.
    int rerank(const int* prefix,int prefixLen,const int* tokens,const int* decScores,
               int count,int seqLen,float lambda,int maxEvals=28) const {
        if(count<2 || count>8 || seqLen<1 || seqLen>48 || prefixLen<0 || prefixLen>4) return 0;
        if(prefixLen && (!prefix || !valid(prefix,prefixLen))) return 0;
        if(!tokens || !decScores || !valid(tokens,count*seqLen)) return 0;
        if(maxEvals<2) maxEvals=2;
        if(maxEvals>32) maxEvals=32;
        // Do not spend the entire budget and throw away every score on a
        // long, ambiguous sentence. Reserve enough work for complete paths.
        if(count*seqLen>maxEvals) {
            while(count>=2) {
                uint64_t contexts[32];
                int used=0;
                for(int pos=0;pos<seqLen && used<=maxEvals;pos++) {
                    int start=pos>4?pos-4:0;
                    bool differs=false;
                    for(int k=1;k<count;k++)
                        if(memcmp(tokens+start,tokens+k*seqLen+start,(pos-start+1)*sizeof(int))) {
                            differs=true; break;
                        }
                    if(!differs) continue;
                    for(int k=0;k<count;k++) {
                        uint64_t key=2;
                        int end=prefixLen+pos;
                        for(int i=end>4?end-4:0;i<end;i++)
                            key=(key<<13)|(i<prefixLen?prefix[i]:tokens[k*seqLen+i-prefixLen]);
                        int i=0;
                        while(i<used && contexts[i]!=key) i++;
                        if(i==used) {
                            if(used==maxEvals) { ++used; break; }
                            contexts[used++]=key;
                        }
                    }
                }
                if(used<=maxEvals) break;
                --count;
            }
            if(count<2) return 0;
        }
        struct Entry {
            int n;
            int ids[5];
            float state[D];
            float lse;
            bool hasLse;
        };
        auto* cache=static_cast<Entry*>(malloc(sizeof(Entry)*size_t(maxEvals)));
        if(!cache) return 0;
        auto* previous=static_cast<Prefix*>(malloc(sizeof(Prefix)));
        if(previous) previous->count=0;
        int cached=0;
        float totals[8]={};
        bool ok=true;
        for(int pos=0;pos<seqLen && ok;pos++) {
            int keys[8][5];
            int kn[8];
            bool allSame=true, sharedCtx=true;
            for(int k=0;k<count;k++) {
                const int* seq=tokens+k*seqLen;
                keys[k][0]=2;
                int totalPrev=prefixLen+pos;
                int start=totalPrev>4 ? totalPrev-4 : 0;
                int n=1;
                for(int j=start;j<totalPrev;j++)
                    keys[k][n++]=j<prefixLen ? prefix[j] : seq[j-prefixLen];
                kn[k]=n;
                if(k>0) {
                    if(kn[k]!=kn[0] || memcmp(keys[k],keys[0],size_t(kn[0])*sizeof(int))) {
                        allSame=false; sharedCtx=false;
                    } else if(seq[pos]!=tokens[pos]) {
                        allSame=false;
                    }
                }
            }
            if(allSame) continue;
            for(int k=0;k<count;k++) {
                int slot=-1;
                for(int c=0;c<cached;c++) {
                    if(cache[c].n==kn[k] && !memcmp(cache[c].ids,keys[k],size_t(kn[k])*sizeof(int))) {
                        slot=c; break;
                    }
                }
                if(slot<0) {
                    if(cached>=maxEvals) { ok=false; break; }
                    slot=cached++;
                    cache[slot].n=kn[k];
                    memcpy(cache[slot].ids,keys[k],size_t(kn[k])*sizeof(int));
                    encode(cache[slot].ids,cache[slot].n,cache[slot].state,previous);
                    cache[slot].hasLse=!sharedCtx;
                    if(!sharedCtx) cache[slot].lse=logSumExp(cache[slot].state);
                } else if(!sharedCtx && !cache[slot].hasLse) {
                    cache[slot].lse=logSumExp(cache[slot].state);
                    cache[slot].hasLse=true;
                }
                float logit=score(cache[slot].state,tokens[k*seqLen+pos]);
                totals[k]+=sharedCtx ? logit : (logit-cache[slot].lse);
            }
        }
        free(previous);
        free(cache);
        if(!ok) return 0;
        int best=0;
        float bestVal=totals[0]+lambda*(float(decScores[0])/5.5f);
        for(int k=1;k<count;k++) {
            float val=totals[k]+lambda*(float(decScores[k])/5.5f);
            if(val>bestVal) { bestVal=val; best=k; }
        }
        return best;
    }
};
}
