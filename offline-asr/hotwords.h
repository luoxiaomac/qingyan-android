// SPDX-License-Identifier: LicenseRef-MITNC-1.0
#pragma once
#include <algorithm>
#include <cmath>
#include <istream>
#include <stdexcept>
#include <vector>
extern "C" float qy_ctc(const float*,int,int,const int*,int);
#include "phrase.h"
#include "choices.h"
#ifdef __aarch64__
#include <arm_neon.h>
#endif
namespace qy {
inline int argmax(const float* data,int n) {
#ifdef __aarch64__
    if(n>=4) {
        float32x4_t peak=vld1q_f32(data);
        int i=4;
        for(;i+4<=n;i+=4)peak=vmaxq_f32(peak,vld1q_f32(data+i));
        float value=vmaxvq_f32(peak);
        for(;i<n;i++)value=std::max(value,data[i]);
        // Ascending order preserves the greedy decoder's first-index tie break.
        float32x4_t target=vdupq_n_f32(value);
        for(int k=0;k+4<=n;k+=4) {
            if(vmaxvq_u32(vceqq_f32(vld1q_f32(data+k),target))) {
                for(int j=0;j<4;j++)if(data[k+j]==value)return k+j;
            }
        }
        for(int k=n-n%4;k<n;k++)if(data[k]==value)return k;
    }
#endif
    return int(std::max_element(data,data+n)-data);
}
// Immutable per-session data. No automatic learning. Only equal-length
// Chinese personal terms with a unique, known reading are eligible.
class Hotwords {
    static constexpr int vocab=25055;
    std::vector<int> sounds;
    std::vector<std::vector<int>> terms;
    int de;
    bool same(int a,int b) const {return sounds[a] && sounds[a]==sounds[b];}
public:
    explicit Hotwords(std::istream& in): sounds(vocab) {
        int n;
        if(!(in>>de>>n) || de<=0 || de>=vocab || n<0 || n>512)
            throw std::invalid_argument("lexicon");
        for(int& p:sounds)if(!(in>>p) || p<0 || p>65535)throw std::invalid_argument("reading");
        for(int j=0;j<n;j++){
            int size;
            if(!(in>>size) || size<3 || size>10)throw std::invalid_argument("term");
            std::vector<int> word(size);
            for(int& id:word)if(!(in>>id) || id<=0 || id>=vocab || !sounds[id])
                throw std::invalid_argument("token");
            terms.push_back(word);
        }
    }
    struct Transcript {std::vector<int> raw,corrected;};
    Transcript decode(const float* x,int frames,bool defaults=true,const int* hints=nullptr,int size=0,bool context=true,
                      std::vector<int>* choices=nullptr) const {
        // Transient token IDs are scoped to this request. Skip unsupported terms whole.
        std::vector<std::vector<int>> active;
        if(defaults)active=terms;
        for(int p=0;hints && p<size && p<220;) {
            int n=hints[p++];
            if(n<3 || n>10 || p+n>size)break;
            bool valid=true;
            for(int i=p;i<p+n;i++)
                if(hints[i]<=0 || hints[i]>=vocab || !sounds[hints[i]])valid=false;
            if(valid)active.emplace_back(hints+p,hints+p+n);
            p+=n;
        }
        if(!x || frames<1 || frames>512)throw std::invalid_argument("frames");
        std::vector<int> pos,raw;
        int last=-1;
        for(int i=0;i<frames;i++){
            const float* row=x+i*vocab;
            int id=argmax(row,vocab);
            if(id && last!=id){pos.push_back(i);raw.push_back(id);}
            last=id;
        }
        const int count=int(raw.size());
        if(choices) {
            choices->assign(count*fanout,0);
            for(int i=0;i<count;i++)
                alternatives(x+pos[i]*vocab,vocab,raw[i],choices->data()+i*fanout);
        }
        auto corrected=raw;
        float best=0;
        int at=0,checks=0;
        const std::vector<int>* winner=nullptr;
        for(int i=0;i<count;i++) {
            if(!sounds[raw[i]])continue;
            for(const auto& term:active) {
                int n=int(term.size()),end=i+n;
                if(end>count)continue;
                int edits=0;
                bool match=true;
                for(int j=i;j<end && match;j++){
                    if(raw[j]==term[j-i])continue;
                    if(!same(raw[j],term[j-i])){match=false;break;}
                    ++edits;
                    // Reject a user spelling out "…的X" in the following words.
                    for(int k=j+2;k<std::min(j+12,count);k++)
                        if(raw[k-1]==de && raw[k]==raw[j])match=false;
                }
                if(!match || !edits)continue;
                // Multiple explicitly listed homophones cannot resolve one another.
                for(const auto& alt:active)if(alt.size()==term.size() && alt!=term &&
                    std::equal(alt.begin(),alt.end(),term.begin(),[this](int a,int b){return same(a,b);}))
                    match=false;
                if(!match)continue;
                if(++checks>16)return {raw,raw};
                int l=std::max(i-1,0),r=std::min(end+1,count);
                int from=l?(pos[l-1]+pos[l])/2+1:std::max(0,pos[l]-2);
                int to=r<count?(pos[r-1]+pos[r])/2+1:std::min(frames,pos[r-1]+3);
                std::vector<int> rival(raw.begin()+l,raw.begin()+r);
                std::copy(term.begin(),term.end(),rival.begin()+i-l);
                float diff=qy_ctc(x+from*vocab,to-from,vocab,rival.data(),r-l)
                          -qy_ctc(x+from*vocab,to-from,vocab,raw.data()+l,r-l);
                // Longer explicit terms have more evidence than an isolated name.
                // Keep the original product-name and short-term limits unchanged.
                const bool custom=std::find(terms.begin(),terms.end(),term)==terms.end();
                const bool anchored=custom && n>=4 && edits<=2 && edits*2<=n;
                float gain=diff+(anchored?10.f:std::min(7.f,3.5f+edits*1.5f));
                if(std::isfinite(gain) && gain>best){best=gain;at=i;winner=&term;}
            }
        }
        if(winner)std::copy(winner->begin(),winner->end(),corrected.begin()+at);
        else if(context && size==0) resolve(x,frames,pos,corrected,sounds);
        return {raw,corrected};
    }
};
}
