// SPDX-License-Identifier: LicenseRef-MITNC-1.0
#pragma once
#include <cstdint>
#include <algorithm>
#include <array>
#include <vector>
#include <cmath>
namespace qy {
#include "vocabulary.inc"
inline bool reserved(int token) {
    return std::find(std::begin(protectedIds),std::end(protectedIds),token)!=std::end(protectedIds);
}
// Four 15-bit model token IDs plus four bits of log frequency.
inline float evidence(const std::vector<int>& ids,int i,int token,int minLength) {
    float best=0;
    for(int a=std::max(0,i-3);a<=i;++a) {
        uint64_t key=0;
        for(int b=a;b<std::min(a+4,int(ids.size()));++b) {
            key=key<<15|uint64_t(b==i?token:ids[b]);
            if(b<i || b-a+1<minLength)continue;
            auto p=std::lower_bound(std::begin(vocabulary),std::end(vocabulary),key<<4);
            if(p!=std::end(vocabulary) && (*p>>4)==key)
                best=std::max(best,float((*p&15)+b-a-1));
        }
    }
    return best;
}
// Do not touch existing words, numeric expressions or pronouns. At most
// one substitution per segment. Compare actual local CTC alignments.
inline void resolve(const float* x,int frames,const std::vector<int>& pos,
                    std::vector<int>& ids,const std::vector<int>& sounds) {
    constexpr int vocab=25055;
    int n=int(ids.size()),where=-1,winner=0;
    float best=-1000,second=-1000;
    for(int i=0;i<n;++i) {
        const int id=ids[i];
        if(!sounds[id] || reserved(id) || evidence(ids,i,id,2)>0)continue;
        const float* row=x+pos[i]*vocab;
        int options[5],num=0;
        for(int k=0;k<vocab;k++) {
            if(row[k]<row[id]-7.f || id==k || !sounds[k])continue;
            int t=num;
            while(t>0 && row[options[t-1]]<row[k]) {
                if(t<5)options[t]=options[t-1];
                --t;
            }
            if(t<5)options[t]=k;
            if(num<5)++num;
        }

        for(int z=0;z<num;++z) {
            int token=options[z];
            if(reserved(token) || sounds[id]!=sounds[token])continue;
            float gain=evidence(ids,i,token,3);
            // Two-character dictionary words such as 纪要 never form a 3-character
            // hit, so keep a conservative fallback when the original pair is unknown.
            if(gain<=0) {
                float pair=evidence(ids,i,token,2);
                if(pair>0) gain=pair;
            }
            if(gain<=0)continue;
            int l=std::max(0,i-1),r=std::min(n,i+2);
            int from=l?(pos[l-1]+pos[l])/2+1:std::max(0,pos[l]-2);
            int to=r<n?(pos[r-1]+pos[r])/2+1:std::min(frames,pos[r-1]+3);
            int rival[3];
            std::copy(ids.begin()+l,ids.begin()+r,rival);
            rival[i-l]=token;
            float cost=qy_ctc(x+from*vocab,to-from,vocab,ids.data()+l,r-l)
                      -qy_ctc(x+from*vocab,to-from,vocab,rival,r-l);
            float score=.35f*gain-cost;
            if(!std::isfinite(score) || cost>4)continue;
            if(score>best) {second=best;best=score;where=i;winner=token;}
            else second=std::max(second,score);
        }
    }
    if(where>=0 && best>.8f && best-second>.6f)ids[where]=winner;
}
}
