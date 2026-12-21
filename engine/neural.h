// SPDX-License-Identifier: LicenseRef-MITNC-1.0
#pragma once
#include <math.h>
#include <stdint.h>
#include <stddef.h>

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
        float sums[8]={};
        for(int i=0;i<n;i+=8)
            for(int j=0;j<8;j++) sums[j]+=x[i+j]*row[i+j];
        float result=0;
        for(float v:sums) result+=v;
        return result;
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
    // BOS and up to four preceding characters.
    void encode(const int* ids,int count,float* output) const {
        const int8_t* tok=data+2839040;
        auto scale=floats(152064);
        float qkv[5][3*D],x[D],y[D],z[D],f[FF];
        float states[5][D];
        for(int t=0;t<count;t++)
            for(int j=0;j<D;j++) states[t][j]=tok[ids[t]*D+j]*scale[ids[t]]+floats(102912)[t*D+j];
        for(int layer=0;layer<6;layer++) {
            auto b=floats(16896*layer);
            auto w=data+184832+442368*layer;
            for(int t=0;t<count;t++) {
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
    float logProbability(const int* context,int count,int target) const {
        float state[D],logits[8192],peak=-INFINITY;
        encode(context,count,state);
        for(int i=0;i<8192;i++) {
            logits[i]=score(state,i);
            if(logits[i]>peak) peak=logits[i];
        }
        float sum=0;
        for(float x:logits) sum+=expf(x-peak);
        return logits[target]-peak-logf(sum);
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
};
}
