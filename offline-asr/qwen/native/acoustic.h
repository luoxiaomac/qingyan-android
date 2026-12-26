// SPDX-License-Identifier: LicenseRef-MITNC-1.0
#pragma once
#include <vector>
namespace live {
// Keep all audio and a single decoder prompt. A sustained pause can
// close the first acoustic window, so a later peak cannot rescale it.
// Require speech on both sides. Do not split very short commands or
// race the ordinary 8 s window for pauses near its end.
constexpr int acousticMin=4*16000, acousticLast=6600*16, acousticGuard=320*16;
// Beyond one complete attention window and the spacebar release tail
// keep the original long-form attention. Recheck at this transition even
// when the next preview would have waited for another two seconds.
constexpr int acousticLimit=8*16000+180*16;
inline int acousticBreak(const std::vector<float>& audio) {
    if(audio.size()<acousticMin+acousticGuard || audio.size()>acousticLimit)return 0;
    constexpr int hop=320, silence=220*16;
    constexpr float threshold=90.f/32768;
    auto voiced=[&](int i){
        float sum=0;
        for(int j=i;j<i+hop;++j)sum+=audio[j]*audio[j];
        return sum>hop*threshold*threshold;
    };
    int last=0;
    for(int i=0;i+acousticGuard<=int(audio.size())&&i<=acousticLast;i+=hop){
        if(!voiced(i))continue;
        int center=(i+last)/2;
        if(last>0 && center>=acousticMin && i-last>=silence){
            int count=0;
            for(int j=i;j<i+300*16;j+=hop)if(voiced(j))++count;
            if(count>=4)return center;
        }
        last=i+hop;
    }
    return 0;
}
}
