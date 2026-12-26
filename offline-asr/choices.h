// SPDX-License-Identifier: LicenseRef-MITNC-1.0
#pragma once
#include <algorithm>
#include <cmath>

namespace qy {
// The optional side channel is aligned to emitted tokens, not to PCM
// or Unicode offsets. Each slot carries a token id and a centi-logit gap.
inline constexpr int fanout=6;
inline void alternatives(const float* row,int vocab,int top,int* out) {
    std::fill_n(out,fanout,0);
    const float peak=row[top];
    if(!std::isfinite(peak))return;
    float scores[fanout];
    std::fill_n(scores,fanout,-INFINITY);
    for(int k=0;k<vocab;k++) {
        const float score=row[k];
        if(!(score>=peak-5.5f && score<=peak && score>scores[fanout-1]) || k==top)continue;
        int j=fanout-1;
        while(j>0 && score>scores[j-1]) {
            scores[j]=scores[j-1];
            out[j]=out[j-1];
            --j;
        }
        scores[j]=score;
        out[j]=(int(std::lround((peak-score)*100))<<16)|k;
    }
}
}
