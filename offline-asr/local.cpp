// SPDX-License-Identifier: LicenseRef-MITNC-1.0
// Local CTC scoring for the offline dictation process.
#include "../engine/neural.h"
#include <algorithm>
#include <cmath>
#include <limits>

namespace {
constexpr float neg = -std::numeric_limits<float>::infinity();
float add(float x,float y) {
    if (x==neg) return y;
    if (y==neg) return x;
    return std::max(x,y)+std::log1p(std::exp(-std::abs(x-y)));
}
}

// Exact log-sum over alignments in a shared local window. Both hypotheses
// consume the same frames, so log-softmax normalizers cancel in the delta.
extern "C" float qy_ctc(const float* scores,int frames,int vocab,const int* ids,int count) {
    if (!scores || !ids || count<1 || count>16 || frames<count || frames>512 ||
        vocab<2 || vocab>65536) return neg;
    for (int i=0;i<count;i++) if(ids[i]<=0 || ids[i]>=vocab) return neg;
    float state[33];
    std::fill_n(state,2*count+1,neg);
    state[0]=0;
    for (int t=0;t<frames;t++) {
        for (int j=std::min(t*2+1,2*count);j>=0;j--) {
            int id=(j&1)?ids[j/2]:0;
            float val=state[j];
            if(j) val=add(val,state[j-1]);
            if(j>=3 && id && id!=ids[j/2-1]) val=add(val,state[j-2]);
            state[j]=val+scores[t*vocab+id];
        }
    }
    return add(state[2*count-1],state[2*count]);
}

extern "C" float qy_lm(const void* weights,int size,const int* ids,int count,int pair) {
    if(!weights || !ids || size!=ink::NextChar::bytes) return 0;
    ink::NextChar net(weights);
    return pair ? net.pairDelta(ids,count) : net.delta(ids,count);
}

// Local prefix search. Keep at most four nonblank labels per frame, always
// include blank. Each node is a unique emitted prefix, so alternative
// alignments merge without rescanning or hashing the full transcript.
#include <array>
#include <vector>
namespace {
struct Node {
    int parent, id, child=-1, sibling=-1;
};
struct Path {
    int node;
    float blank=neg, label=neg;
    float score() const {return add(blank,label);}
};
}
extern "C" int qy_search(const float* x,int frames,int vocab,int* out,int width) {
    if(!x || !out || frames<1 || frames>512 || vocab<2 || vocab>65536 ||
       width<1 || width>8) return -1;
    std::vector<Node> trie;
    trie.reserve(1+frames*width*4);
    trie.push_back({-1,0});
    std::array<Path,40> active{},next{};
    active[0]={0,0,neg};
    int count=1;
    for(int t=0;t<frames;t++,x+=vocab) {
        int ids[4]={};
        float top[4]={neg,neg,neg,neg};
        for(int k=1;k<vocab;k++) {
            if(x[k]<=top[3])continue;
            int i=3;
            while(i && x[k]>top[i-1]){
                ids[i]=ids[i-1];top[i]=top[i-1];--i;
            }
            ids[i]=k;top[i]=x[k];
        }
        const float peak=std::max(top[0],x[0]);
        if(!std::isfinite(peak))return -1;
        int n=count;
        for(int p=0;p<count;p++)next[p]={active[p].node,neg,neg};
        for(int p=0;p<count;p++) {
            const Path& old=active[p];
            float both=old.score();
            next[p].blank=both+(x[0]-peak);
            const int prev=trie[old.node].id;
            if(prev) next[p].label=add(next[p].label,old.label+(x[prev]-peak));
            for(int k=0;k<4 && ids[k] && top[k]>=peak-8;k++) {
                const int id=ids[k];
                const float prob=(id==prev?old.blank:both)+(top[k]-peak);
                if(prob==neg)continue;
                int child=trie[old.node].child;
                while(child>=0 && trie[child].id!=id)child=trie[child].sibling;
                if(child<0){
                    child=int(trie.size());
                    trie.push_back({old.node,id,-1,trie[old.node].child});
                    trie[old.node].child=child;
                }
                int j=0;
                while(j<count && active[j].node!=child)++j;
                if(j==count){
                    j=n++;
                    next[j]={child,neg,neg};
                }
                next[j].label=add(next[j].label,prob);
            }
        }
        count=std::min(n,width);
        std::partial_sort_copy(next.begin(),next.begin()+n,active.begin(),active.begin()+count,
            [](const Path& a,const Path& b){return a.score()>b.score();});
    }
    int n=0;
    for(int j=active[0].node;j>0;j=trie[j].parent)out[n++]=trie[j].id;
    std::reverse(out,out+n);
    return n;
}
