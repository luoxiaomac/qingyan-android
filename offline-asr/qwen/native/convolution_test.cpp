// SPDX-License-Identifier: LicenseRef-MITNC-1.0
// Optional lab comparison. The pinned SDK and private Q8 model are required.
#include "cached.h"
#include <random>
#include <cstdio>
using namespace live;
int main(int argc,char** argv){
    if(argc!=2)return 2;
    unique_ptr<ggml_backend,decltype(&ggml_backend_free)> cpu(start_device(find_device("cpu"),3),ggml_backend_free);
    Recognizer model(argv[1],cpu.get());
    auto& encoder=model.encoder();
    std::mt19937 rng(2732);
    auto* allocator=ggml_gallocr_new(ggml_backend_get_default_buffer_type(cpu.get()));
    int bad=0; size_t total=0;
    double a=0,b=0;
    for(int n=1;n<=100;++n){
        vector<float> f(n*model.frontend().mels());
        for(auto& v:f)v=std::uniform_real_distribution<float>(-2.f,2.f)(rng);

        double start=clockMs();
        Graph graph(8192);
        EncoderStages stage;
        encoder.build(graph,f,encoder.windows(n),&stage);
        graph.output(stage.input);
        graph.compute(cpu.get(),allocator);
        auto orig=Graph::read(stage.input);
        double mid=clockMs();
        auto trial=encoder.live_convolve(f);
        double end=clockMs();
        a+=mid-start;b+=end-mid;
        if(trial.size()!=size_t(encoder.tokens(n)*encoder.d_model())||trial.size()!=orig.size())return 3;
        if(memcmp(trial.data(),orig.data(),trial.size()*sizeof(float)))++bad;
        total+=trial.size();
    }
    ggml_gallocr_free(allocator);
    printf("lengths=100 floats=%zu unequal blocks=%d elapsed %.2f -> %.2f\n",total,bad,a,b);
    const auto& fe=model.frontend();
    Frontend::FrameCache cache;
    std::vector<float> pcm;
    double all=0,incremental=0;
    size_t signals=0,values=0;
    auto compare=[&](){
        double begin=clockMs();
        auto baseline=fe.features(pcm);
        double mid=clockMs();
        auto live=fe.live_features(pcm,cache);
        all+=mid-begin;incremental+=clockMs()-mid;
        if(baseline.size()!=live.size()||memcmp(baseline.data(),live.data(),live.size()*sizeof(float)))
            throw std::runtime_error("changed features");
        signals++;values+=live.size();
    };
    for(int n:{1,199,200,201,399,400,401,559,560,561,1001,16000,16001,16320,32480,48211,
               80000,98160,117760,128000,131200,160000,222240,318400,402560,520000}){
        while(pcm.size()<size_t(n))
            pcm.push_back(std::uniform_real_distribution<float>(-.02f,.02f)(rng));
        if(n==117760)pcm.back()=1.f; // late loud frame
        compare();
    }
    pcm.resize(221000);compare(); // provisional cut
    pcm.resize(192000);pcm[15]=-.75f;compare(); // changed origin
    pcm.resize(217440,0.f);compare();
    pcm.assign(64000,0.f);compare();
    std::printf("cases=%zu floats=%zu features match %.1f -> %.1f ms\n",signals,values,all,incremental);
    return bad?4:0;
}
