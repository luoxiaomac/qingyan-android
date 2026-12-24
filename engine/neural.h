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
    friend struct NeuralMathTest;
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
#ifdef __ARM_NEON
    // exp on nonpositive arguments only (Gaussian and shifted logits).
    static float32x4_t negExp(float32x4_t x) {
        x=vmaxq_f32(x,vdupq_n_f32(-87.f));
        float32x4_t k=vrndnq_f32(vmulq_n_f32(x,1.44269504f));
        float32x4_t r=vfmsq_n_f32(x,k,.69314718f);
        float32x4_t p=vdupq_n_f32(1.f/720.f);
        p=vfmaq_f32(vdupq_n_f32(1.f/120.f),r,p);
        p=vfmaq_f32(vdupq_n_f32(1.f/24.f),r,p);
        p=vfmaq_f32(vdupq_n_f32(1.f/6.f),r,p);
        p=vfmaq_f32(vdupq_n_f32(.5f),r,p);
        p=vfmaq_f32(vdupq_n_f32(1.f),r,p);
        p=vfmaq_f32(vdupq_n_f32(1.f),r,p);
        return vmulq_f32(p,vreinterpretq_f32_s32(vshlq_n_s32(vaddq_s32(vcvtq_s32_f32(k),vdupq_n_s32(127)),23)));
    }
    // Abramowitz & Stegun 7.1.26, vectorized for GELU.
    static float32x4_t erf4(float32x4_t x) {
        float32x4_t one=vdupq_n_f32(1.f);
        auto t=vdivq_f32(one,vfmaq_n_f32(one,vabsq_f32(x),.3275911f));
        auto p=vdupq_n_f32(1.061405429f);
        p=vfmaq_f32(vdupq_n_f32(-1.453152027f),t,p);
        p=vfmaq_f32(vdupq_n_f32(1.421413741f),t,p);
        p=vfmaq_f32(vdupq_n_f32(-.284496736f),t,p);
        p=vfmaq_f32(vdupq_n_f32(.254829592f),t,p);
        auto v=vfmsq_f32(one,vmulq_f32(t,p),negExp(vnegq_f32(vmulq_f32(x,x))));
        return vbslq_f32(vcltq_f32(x,vdupq_n_f32(0)),vnegq_f32(v),v);
    }
#endif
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
#ifdef __ARM_NEON
                for(int j=0;j<FF;j+=4) {
                    auto v=vld1q_f32(f+j);
                    auto e=erf4(vmulq_n_f32(v,.70710678f));
                    vst1q_f32(f+j,vmulq_f32(v,vmulq_n_f32(vaddq_f32(vdupq_n_f32(1.f),e),.5f)));
                }
#else
                for(float& v:f) v*=.5f*(1+erff(v*.70710678f));
#endif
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
#ifdef __ARM_NEON
        for(int j=0;j<8192;j+=4) {
            float v[4];
            vst1q_f32(v,negExp(vsubq_f32(vld1q_f32(logits+j),vdupq_n_f32(peak))));
            for(float t:v) sum+=t;
        }
#else
        for(float x:logits) sum+=expf(x-peak);
#endif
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
    // Opaque storage supplied by a single model and scorer. No native
    // handles, thread-local history or global references to editor text.
    static constexpr int slots=64, stride=800, cacheBytes=slots*stride;
    static_assert(stride>=24+D*sizeof(float),"window state exceeds cache slot");
    // Full-sentence N-best rerank fused with QYD decoder scores (5.5 units/nat).
    // Deduplicates shared 4-char context windows and skips softmax when all
    // candidates share the exact same context at a position.
    int rerank(const int* prefix,int prefixLen,const int* tokens,const int* decScores,
               int count,int seqLen,float lambda,int maxEvals=28,unsigned char* recent=nullptr) const {
        if(count<2 || count>24 || seqLen<1 || seqLen>48 || prefixLen<0 || prefixLen>4) return 0;
        if(prefixLen && (!prefix || !valid(prefix,prefixLen))) return 0;
        if(!tokens || !decScores || !valid(tokens,count*seqLen)) return 0;
        for(int k=0;k<count;k++) {
            const int* seq=tokens+k*seqLen;
            if(seq[0]==0) return 0;
            bool ended=false;
            for(int pos=0;pos<seqLen;pos++) {
                if(seq[pos]==0) ended=true;
                else if(ended) return 0;
            }
        }
        if(maxEvals<2) maxEvals=2;
        if(maxEvals>96) maxEvals=96;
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
                        if(tokens[k*seqLen+pos]==0) continue;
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
        struct Use { unsigned char slot,branch; int target; bool normalize; };
        Use uses[48*24];
        int order[32],used=0;
        float totals[24]={};
        bool ok=true;
        for(int pos=0;pos<seqLen && ok;pos++) {
            int keys[24][5];
            int kn[24];
            bool allSame=true, sharedCtx=true, anyPad=false;
            for(int k=0;k<count;k++) if(tokens[k*seqLen+pos]==0) { anyPad=true; allSame=false; sharedCtx=false; }
            for(int k=0;k<count;k++) {
                const int* seq=tokens+k*seqLen;
                if(seq[pos]==0) { kn[k]=0; continue; }
                keys[k][0]=2;
                int totalPrev=prefixLen+pos;
                int start=totalPrev>4 ? totalPrev-4 : 0;
                int n=1;
                for(int j=start;j<totalPrev;j++)
                    keys[k][n++]=j<prefixLen ? prefix[j] : seq[j-prefixLen];
                kn[k]=n;
                if(k>0 && !anyPad) {
                    if(kn[k]!=kn[0] || memcmp(keys[k],keys[0],size_t(kn[0])*sizeof(int))) {
                        allSame=false; sharedCtx=false;
                    } else if(seq[pos]!=tokens[pos]) {
                        allSame=false;
                    }
                }
            }
            if(allSame) continue;
            for(int k=0;k<count;k++) {
                if(tokens[k*seqLen+pos]==0) continue;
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
                    cache[slot].hasLse=false;
                }
                cache[slot].hasLse|=!sharedCtx;
                uses[used++]={static_cast<unsigned char>(slot),static_cast<unsigned char>(k),
                              tokens[k*seqLen+pos],!sharedCtx};
            }
        }
        if(!ok) { free(previous); free(cache); return 0; }

        // Sort only distinct contexts, never the score accumulation order.
        auto before=[](const Entry& a,const Entry& b) {
            for(int j=1;j<a.n && j<b.n;j++)
                if(a.ids[j]!=b.ids[j]) return a.ids[j]<b.ids[j];
            return a.n<b.n;
        };
        for(int i=0;i<cached;i++) {
            int j=i;
            while(j && before(cache[i],cache[order[j-1]])) {
                order[j]=order[j-1]; --j;
            }
            order[j]=i;
        }
        for(int i=0;i<cached;i++) {
            Entry& e=cache[order[i]];
            // A BOS marker plus four 13-bit ids uniquely identifies a window.
            uint64_t key=2;
            for(int k=1;k<e.n;k++) key=(key<<13)|unsigned(e.ids[k]);
            unsigned char* slot=nullptr;
            bool hit=false,normalized=false;
            uint64_t newest=0,oldest=UINT64_MAX;
            if(recent) {
                for(int j=0;j<slots;++j) {
                    auto* p=recent+j*stride;
                    uint64_t tag,stamp;
                    memcpy(&tag,p,8);
                    memcpy(&stamp,p+8,8);
                    if(tag==key) { slot=p; hit=true; }
                    if(!hit && stamp<oldest) { oldest=stamp; slot=p; }
                    if(stamp>newest) newest=stamp;
                }
            }
            if(hit) {
                memcpy(e.state,slot+24,sizeof e.state);
                normalized=slot[16]!=0;
                if(normalized) memcpy(&e.lse,slot+20,sizeof e.lse);
            } else encode(e.ids,e.n,e.state,previous);
            if(e.hasLse && !normalized) {
                e.lse=logSumExp(e.state);
                normalized=true;
            }
            if(slot) {
                ++newest;
                memcpy(slot,&key,8);
                memcpy(slot+8,&newest,8);
                slot[16]=normalized;
                if(normalized) memcpy(slot+20,&e.lse,sizeof e.lse);
                if(!hit) memcpy(slot+24,e.state,sizeof e.state);
            }
        }
        for(int i=0;i<used;i++) {
            const Use& u=uses[i];
            const Entry& e=cache[u.slot];
            float logit=score(e.state,u.target);
            totals[u.branch]+=u.normalize ? logit-e.lse : logit;
        }
        free(previous);
        free(cache);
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
