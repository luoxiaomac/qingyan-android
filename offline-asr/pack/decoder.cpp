// SPDX-License-Identifier: LicenseRef-MITNC-1.0
#include "../features.h"
#include "../hotwords.h"
#include <android/asset_manager_jni.h>
#include <jni.h>
#include <onnxruntime_cxx_api.h>
#include <sstream>
#include <memory>

namespace {
using Asset=std::unique_ptr<AAsset,decltype(&AAsset_close)>;
Asset openAsset(AAssetManager* mgr,const char* name) {
    Asset p(AAssetManager_open(mgr,name,AASSET_MODE_BUFFER),AAsset_close);
    if(!p || !AAsset_getBuffer(p.get()))throw std::runtime_error("asset");
    return p;
}
std::array<float,560> cmvn(const Ort::ModelMetadata& meta,const char* key) {
    Ort::AllocatorWithDefaultOptions allocator;
    auto field=meta.LookupCustomMetadataMapAllocated(key,allocator);
    if(!field) throw std::runtime_error("metadata");
    std::istringstream stream(field.get());
    std::array<float,560> values;
    for(float& v:values) {
        if(!(stream>>v) || !std::isfinite(v))throw std::runtime_error("CMVN");
        if(stream.peek()==',')stream.get();
    }
    return values;
}
struct Decoder {
    Ort::Env env{ORT_LOGGING_LEVEL_ERROR,"qy"};
    Ort::Session session{nullptr};
    qy::Frontend frontend;
    std::unique_ptr<qy::Hotwords> hot;
    std::array<float,560> mean,inv;
    explicit Decoder(AAssetManager* mgr,const char* modelPath=nullptr) {
        auto terms=openAsset(mgr,"terms.dat");
        std::istringstream in(std::string(static_cast<const char*>(AAsset_getBuffer(terms.get())),AAsset_getLength(terms.get())));
        hot=std::make_unique<qy::Hotwords>(in);
        Ort::SessionOptions options;
        options.SetIntraOpNumThreads(2);
        options.AddConfigEntry("session.intra_op.allow_spinning","0");
        if(modelPath && *modelPath) {
            session=Ort::Session(env,modelPath,options);
        } else {
            auto model=openAsset(mgr,"model.int8.onnx");
            session=Ort::Session(env,AAsset_getBuffer(model.get()),AAsset_getLength(model.get()),options);
        }
        auto meta=session.GetModelMetadata();
        mean=cmvn(meta,"neg_mean");
        inv=cmvn(meta,"inv_stddev");
    }
    std::vector<int> run(const std::vector<int16_t>& pcm,bool boost,const int* terms,int count,bool useItn) {
        // Reject digital silence/constant input without trimming a quiet onset.
        auto range=std::minmax_element(pcm.begin(),pcm.end());
        if(int(*range.second)-int(*range.first)<16)return {};
        auto x=frontend.compute(pcm.data(),int(pcm.size()),mean.data(),inv.data());
        auto memory=Ort::MemoryInfo::CreateCpu(OrtArenaAllocator,OrtMemTypeDefault);
        int length=x.size()/560,lang=3,itn=useItn?14:15;
        int64_t shape[]={1,length,560};
        auto scalar=[&](int& v){return Ort::Value::CreateTensor<int>(memory,&v,1,shape,1);};
        Ort::Value inputs[]={Ort::Value::CreateTensor<float>(memory,x.data(),x.size(),shape,3),
                             scalar(length),scalar(lang),scalar(itn)};
        const char* names[]={"x","x_length","language","text_norm"};
        const char* output[]={"logits"};
        auto result=session.Run(Ort::RunOptions{nullptr},names,inputs,4,output,1);
        auto dims=result[0].GetTensorTypeAndShapeInfo().GetShape();
        if(dims.size()!=3 || dims[0]!=1 || dims[1]<1 || dims[1]>512 || dims[2]!=25055)
            throw std::runtime_error("output");
        auto h=hot->decode(result[0].GetTensorData<float>(),int(dims[1]),boost,terms,count);
        // The pinned token map reserves 24992 for the no-speech event.
        if(std::find(h.raw.begin(),h.raw.end(),24992)!=h.raw.end())return {};
        return std::move(h.corrected);
    }
};
}
extern "C" JNIEXPORT jlong JNICALL Java_org_qingyan_offline_DecoderService_open(JNIEnv* e,jclass,jobject assets) {
    try {
        auto mgr=AAssetManager_fromJava(e,assets);
        return mgr?reinterpret_cast<jlong>(new Decoder(mgr)):0;
    } catch(...) {return 0;}
}
extern "C" JNIEXPORT jlong JNICALL Java_org_qingyan_offline_DecoderService_openFile(JNIEnv* e,jclass,jobject assets,jstring modelPath) {
    if(!assets || !modelPath)return 0;
    const char* path=e->GetStringUTFChars(modelPath,nullptr);
    if(!path)return 0;
    jlong result=0;
    try {
        auto mgr=AAssetManager_fromJava(e,assets);
        if(mgr)result=reinterpret_cast<jlong>(new Decoder(mgr,path));
    } catch(...) {result=0;}
    e->ReleaseStringUTFChars(modelPath,path);
    return result;
}
extern "C" JNIEXPORT void JNICALL Java_org_qingyan_offline_DecoderService_close(JNIEnv*,jclass,jlong ptr) {
    delete reinterpret_cast<Decoder*>(ptr);
}
extern "C" JNIEXPORT jintArray JNICALL Java_org_qingyan_offline_DecoderService_decode(JNIEnv* e,jclass,jlong ptr,jbyteArray data,jboolean boost,jintArray hints,jboolean useItn) {
    if(!ptr || !data)return nullptr;
    int bytes=e->GetArrayLength(data);
    if(bytes<3840 || bytes>512000 || (bytes&1))return nullptr;
    try {
        std::vector<int16_t> pcm(bytes/2);
        e->GetByteArrayRegion(data,0,bytes,reinterpret_cast<jbyte*>(pcm.data()));
        if(e->ExceptionCheck())return nullptr;
        jint terms[220];
        int n=hints?e->GetArrayLength(hints):0;
        if(n>220)return nullptr;
        if(n)e->GetIntArrayRegion(hints,0,n,terms);
        if(e->ExceptionCheck())return nullptr;
        auto ids=reinterpret_cast<Decoder*>(ptr)->run(pcm,boost,terms,n,useItn);
        jintArray out=e->NewIntArray(ids.size());
        if(out && !ids.empty())e->SetIntArrayRegion(out,0,ids.size(),ids.data());
        return out;
    } catch(...) {return nullptr;}
}
