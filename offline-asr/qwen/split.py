# SPDX-License-Identifier: LicenseRef-MITNC-1.0
# Extend only the isolated, pinned lab checkout. Does not change the standard path.
import sys
from pathlib import Path
p=Path(sys.argv[1])/'src/families/qwen3-asr'
h=p/'encoder.h'; c=p/'encoder.cpp'
s=h.read_text(); t=c.read_text()
# Re-apply on an existing lab checkout without stacking copies of the patch.
if 'Encoder::live_convolve(' in t:
    a=t.index('// QY lab: compute the graph')
    b=t.index('std::optional<std::vector<float>> Encoder::encode(',a)
    t=t[:a].rstrip('\n')+'\n\n'+t[b:]
if 'live_convolve(' not in s:
    assert s.count('    int d_model() const')==1
    s=s.replace('    int d_model() const','''    std::vector<float> live_convolve(const std::vector<float>& features);
    std::vector<float> live_attend(std::vector<float> state, const std::function<bool()>& stop);
    int d_model() const''')
j=t.index('std::optional<std::vector<float>> Encoder::encode(')
t=t[:j]+'''
// QY lab: compute the graph only up to the positioned convolution output.
// One tensor slice per independent chunk. No attention result from a partial
// window is reused after that window grows.
std::vector<float> Encoder::live_convolve(const std::vector<float>& features) {
    const int64_t frames=features.size()/mels_;
    if (frames<=0 || frames>chunk_frames_ || frames*mels_!=int64_t(features.size()))
        throw std::logic_error("expected one convolution block");
    // Three stride-2 convolutions with radius 1 read up to input index
    // 8*t+7 for token t. Pad to that bound, never crop a real frame.
    // Keep groups of four projections aligned for the Q8 matrix kernels.
    const int64_t keep=tokens(frames);
    const int64_t cols=std::min(chunk_tokens_,((keep+3)/4)*4);
    const int64_t width=std::min<int64_t>(chunk_frames_,8*cols);
    if (width<frames || tokens(width)!=cols || kConvLayers!=3)
        throw std::logic_error("unexpected convolution layout");
    std::vector<float> input(width*mels_,0.0f);
    for(int64_t i=0;i<frames;++i)
        for(int m=0;m<mels_;++m)input[m*width+i]=features[i*mels_+m];
    Graph g(kGraphSize);
    auto* ctx=g.ctx();
    auto* x=g.input(input,width,mels_,1,1);
    for(int l=1;l<=kConvLayers;++l)
        x=convolution(ctx,x,"enc.conv."+std::to_string(l));
    auto* ordered=ggml_cont(ctx,ggml_permute(ctx,x,2,0,1,3));
    auto* rows=ggml_reshape_2d(ctx,ordered,channels_*x->ne[1],cols);
    auto* projected=mul_mat(ctx,m_.tensor("enc.conv_out.weight"),rows);
    std::vector<float> pos(positions_.begin(),positions_.begin()+cols*d_model_);
    auto* y=ggml_add(ctx,projected,g.input(pos,d_model_,cols));
    g.output(y);
    g.compute(backend_,allocr_);
    auto result=Graph::read(y);
    result.resize(keep*d_model_);
    return result;
}

// A preview can yield to final audio between groups of transformer layers.
std::vector<float> Encoder::live_attend(std::vector<float> state, const std::function<bool()>& stop) {
    const int64_t tokens=state.size()/d_model_;
    if (!tokens || tokens*d_model_!=(int64_t)state.size()) throw std::logic_error("bad window");
    for (int start=0;start<layers_;start+=6) {
        Graph g(kGraphSize);
        auto* x=g.input(state,d_model_,tokens);
        const int end=std::min(layers_,start+6);
        for (int l=start;l<end;l++) x=layer(g.ctx(),x,nullptr,"enc.blk."+std::to_string(l)+".");
        if(end==layers_) {
            x=layer_norm(g.ctx(),x,"enc.norm");
            x=linear(g.ctx(),ggml_gelu_erf(g.ctx(),linear(g.ctx(),x,"proj.1")),"proj.2");
        }
        g.output(x);
        g.compute(backend_,allocr_);
        if(stop())return {};
        state=Graph::read(x);
    }
    return state;
}

'''+t[j:]
if h.read_text()!=s:h.write_text(s)
if c.read_text()!=t:c.write_text(t)

# Keep raw log-mel values in the streaming caller, never in a shared model.
# Compute only STFT windows wholly inside the common PCM prefix. Re-apply
# the full dynamic range floor for every snapshot, including final audio.
h=p/'frontend.h'; c=p/'frontend.cpp'
s=h.read_text(); t=c.read_text()
if 'Frontend::live_features(' in t:
    assert 'struct FrameCache' in s
    sys.exit(0)
def once(text,old,new):
    if text.count(old)!=1:
        raise ValueError('Unexpected frontend revision near '+old[:45])
    return text.replace(old,new)
start='std::vector<float> Frontend::features(const std::vector<float> & samples) const {'
s=once(s,'    explicit Frontend(','''    struct FrameCache {
        std::vector<float> pcm;
        std::vector<double> raw;
    };
    std::vector<float> live_features(const std::vector<float>& samples, FrameCache& cache) const;
    explicit Frontend(''')
t=once(t,start,start+'''
    FrameCache scratch;
    return live_features(samples,scratch);
}

std::vector<float> Frontend::live_features(const std::vector<float>& samples, FrameCache& cache) const {''')
t=once(t,'    std::vector<double> mel((size_t) (frames * mels_));','''    const size_t shared=std::min(cache.pcm.size(),samples.size());
    int64_t reuse=0;
    if(shared>=size_t(n_fft_) && std::equal(cache.pcm.begin(),cache.pcm.begin()+shared,samples.begin())){
        // The trailing reflection and any zeros beyond the real input can
        // change on an append. Also handle a shorter speculative cut.
        const int64_t stable=(int64_t(shared)-(n_fft_-n_fft_/2))/hop_+1;
        reuse=std::min({frames,int64_t(cache.raw.size()/mels_),stable});
    }
    cache.pcm=samples;
    auto& mel=cache.raw;
    mel.resize(size_t(frames*mels_));''')
t=once(t,'    for (int64_t f = 0; f < frames; f++) {','''    for(int64_t i=0;i<reuse*mels_;++i)largest=std::max(largest,mel[i]);
    for (int64_t f = reuse; f < frames; f++) {''')
h.write_text(s);c.write_text(t)
