// SPDX-License-Identifier: LicenseRef-MITNC-1.0
#pragma once
#include <algorithm>
#include <array>
#include <cmath>
#include <complex>
#include <cstdint>
#include <stdexcept>
#include <vector>
namespace qy {
// SenseVoice 16 kHz PCM, 25 ms windows every 10 ms. Model-specific CMVN
// is applied after stacking seven frames. No dither and no GPU provider.
class Frontend {
    using Complex=std::complex<float>;
    std::array<Complex,256> twiddle{};
    std::array<int,512> rev{};
    std::array<float,400> hamming{};
    struct Filter {int index; float weight;};
    std::vector<Filter> mel[80];
    static float scale(float hz) {return 1127.f*logf(1.f+hz/700.f);}
public:
    Frontend() {
        constexpr double tau=6.283185307179586;
        for(int i=0;i<256;i++)twiddle[i]=std::polar(1.f,float(-tau*i/512));
        for(int i=0;i<512;i++)rev[i]=(rev[i>>1]>>1)|((i&1)<<8);
        for(int i=0;i<400;i++)hamming[i]=float(.54-.46*std::cos(tau*i/399));
        float low=scale(20),step=(scale(8000)-low)/81;
        for(int j=0;j<80;j++) {
            float left=low+j*step,mid=low+(j+1)*step,right=low+(j+2)*step;
            for(int k=0;k<256;k++){
                float z=scale(k*31.25f);
                if(z>left && z<right)mel[j].push_back({k,z<=mid?(z-left)/(mid-left):(right-z)/(right-mid)});
            }
        }
    }
    std::vector<float> compute(const int16_t* audio,int n,const float* mean,const float* inv) const {
        if(!audio || n<400 || n>16000*16 || !mean || !inv)throw std::invalid_argument("PCM window");
        const int frames=(n-400)/160+1;
        std::vector<float> base(frames*80);
        for(int i=0;i<frames;i++) {
            const int16_t* samples=audio+160*i;
            float dc=0;
            for(int k=0;k<400;k++)dc+=samples[k];
            dc/=400;
            std::array<Complex,512> x{};
            for(int k=0;k<400;k++)
                x[rev[k]]=((samples[k]-dc)-.97f*(samples[k?k-1:0]-dc))*hamming[k];
            for(int half=1;half<=256;half*=2){
                for(int start=0;start<512;start+=2*half)for(int k=0;k<half;k++){
                    Complex v=x[start+k+half]*twiddle[k*(256/half)];
                    x[start+k+half]=x[start+k]-v;
                    x[start+k]+=v;
                }
            }
            for(int k=0;k<80;k++){
                float energy=0;
                for(auto f:mel[k])energy+=std::norm(x[f.index])*f.weight;
                base[i*80+k]=logf(std::max(1.1920929e-7f,energy));
            }
        }
        std::vector<float> features((frames+5)/6*560);
        for(int t=0;t<frames;t+=6)for(int j=0;j<7;j++){
            int src=std::clamp(t+j-3,0,frames-1)*80;
            for(int k=0;k<80;k++){
                int d=j*80+k;
                features[t/6*560+d]=(base[src+k]+mean[d])*inv[d];
            }
        }
        return features;
    }
};
}
