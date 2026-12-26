// SPDX-License-Identifier: LicenseRef-MITNC-1.0
#pragma once
#include <vector>
#include <string>
namespace live {
// 16 kHz mono. Use only already received samples. Wait for speech after the
// quiet span, so trailing silence does not start a second utterance.
// A short lookahead may start computation but may never finalize a cut.
// A full 32000-sample lookahead remains the commit criterion.
inline int boundary(const std::vector<float>& x,bool provisional=false){
    const int guard=provisional?5120:32000;
    // Keep about two seconds after the break. A tiny isolated tail loses
    // phonetic context (especially short names and sentence endings).
    if(x.size()<118400u+guard)return 0;
    int last=0;
    constexpr float gate=90.f/32768;
    for(int i=0;i+guard<=int(x.size());i+=320){
        float e=0;
        for(int j=i;j<i+320;++j)e+=x[j]*x[j];
        if(e<=320*gate*gate)continue;
        if(last>0 && i>=118400 && i-last>=(i>=240000?1920:3200)){
            int voiced=0;
            for(int j=i;j<i+4800;j+=320){
                float level=0;
                for(int k=j;k<j+320;k++)level+=x[k]*x[k];
                if(level>320*gate*gate)++voiced;
            }
            if(voiced>=4)return (i+last)/2;
        }
        last=i+320;
    }
    return 0;
}
inline std::string joinSpeech(const std::string& a,const std::string& b){
    if(a.empty()||b.empty())return a+b;
    auto word=[](unsigned char c){return (c>='a'&&c<='z')||(c>='A'&&c<='Z')||(c>='0'&&c<='9');};
    return word(a.back())&&word(b.front()) ? a+" "+b : a+b;
}
}
