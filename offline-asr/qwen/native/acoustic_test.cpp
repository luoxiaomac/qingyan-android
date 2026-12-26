// SPDX-License-Identifier: LicenseRef-MITNC-1.0
#include "acoustic.h"
#include "pause.h"
#include <algorithm>
#include <cassert>
#include <cstdio>
using namespace live;
int main(){
    constexpr int s=16000, hop=320;
    const float speech=.05f;
    const auto mark=[](std::vector<float>& v,int from,int to,float value) {
        std::fill(v.begin()+from,v.begin()+to,value);
    };
    std::vector<float> x(8*s);
    assert(!acousticBreak(x)); // no speech
    mark(x,0,8*s,speech);
    assert(!acousticBreak(x)); // continuous
    mark(x,2*s,2*s+16*hop,0);
    assert(!acousticBreak(x)); // short lead-in
    mark(x,5*s,5*s+10*hop,0);
    assert(!acousticBreak(x)); // 200 ms, too short
    mark(x,5*s,5*s+11*hop,0);
    const int center=5*s+11*hop/2;
    assert(acousticBreak(x)==center);
    assert(!boundary(x)); // The acoustic break must not finalize text.
    auto end=5*s+11*hop;
    for(int n=end;n<end+acousticGuard;++n){
        if(n!=end && n!=end+acousticGuard-1 && (n-end)%hop!=0)continue;
        assert(!acousticBreak(std::vector<float>(x.begin(),x.begin()+n)));
    }
    x.resize(end+acousticGuard);
    assert(acousticBreak(x)==center);
    x.resize(acousticLimit,speech);
    assert(acousticBreak(x)==center);
    x.push_back(speech);
    assert(!acousticBreak(x)); // restore the normal long-form window
    x.resize(8*s);
    mark(x,5*s,8*s,0);
    assert(!acousticBreak(x)); // trailing silence
    mark(x,end,end+3*hop,speech);
    assert(!acousticBreak(x)); // brief noise
    mark(x,7*s,8*s,speech);
    assert(!acousticBreak(x)); // no late boundaries
    mark(x,0,8*s,0);
    mark(x,5*s,8*s,speech);
    assert(!acousticBreak(x)); // leading silence
    std::puts("Acoustic window boundaries OK");
}
