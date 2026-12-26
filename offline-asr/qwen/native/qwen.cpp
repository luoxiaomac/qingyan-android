// SPDX-License-Identifier: LicenseRef-MITNC-1.0
#include <jni.h>
#include <memory>
#include <sched.h>
#include "replay.h"
#include "ggml-cpu.h"
using namespace live;
namespace {
// Only on V2337A / SM8650 do we know CPUs 0-1 are the efficiency
// cluster. A four-way graph barrier stalls when one worker must run there.
// Choose only among CPUs Android currently grants this service. On an unusual
// cpuset or a failed affinity query, leave placement to the scheduler.
struct Placement {
    ggml_threadpool_params options=ggml_threadpool_params_default(4);
    explicit Placement(bool vivo){
        if(!vivo)return;
        cpu_set_t allowed;
        CPU_ZERO(&allowed);
        if(sched_getaffinity(0,sizeof(allowed),&allowed)!=0)return;
        int fast=0;
        for(int i=2;i<8;i++)if(CPU_ISSET(i,&allowed))fast++;
        if(fast<2)return;
        options=ggml_threadpool_params_default(min(fast,4));
        for(int i=2;i<8;i++)options.cpumask[i]=CPU_ISSET(i,&allowed);
    }
};
// Keep the workers with the model. They sleep between short graph runs.
struct Workers {
    ggml_backend_t cpu;
    ggml_threadpool_t pool;
    Workers(ggml_backend_t b,ggml_threadpool_params options):cpu(b),pool(nullptr){
        options.poll=10;
        pool=ggml_threadpool_new(&options);
        if(!pool)throw runtime_error("CPU thread pool");
        ggml_backend_cpu_set_threadpool(cpu,pool);
    }
    ~Workers(){
        ggml_backend_cpu_set_threadpool(cpu,nullptr);
        ggml_threadpool_free(pool);
    }
    Workers(const Workers&)=delete;
    Workers& operator=(const Workers&)=delete;
};
struct Model {
    Placement placement;
    unique_ptr<ggml_backend,decltype(&ggml_backend_free)> backend{start_device(find_device("cpu"),placement.options.n_threads),ggml_backend_free};
    Workers workers{backend.get(),placement.options};
    Inference engine;
    Model(const string& path,bool vivo):placement(vivo),engine(backend.get(),path){}
};
struct Sample { Feed pipe; };
}
#define METHOD(name) Java_org_qingyan_ink_QwenService_##name
extern "C" JNIEXPORT jlong JNICALL METHOD(load)(JNIEnv* env,jclass,jstring path,jboolean vivo){
    const char* p=env->GetStringUTFChars(path,nullptr);
    if(!p)return 0;
    jlong model=0;
    try{model=reinterpret_cast<jlong>(new Model(p,vivo));}catch(...){}
    env->ReleaseStringUTFChars(path,p);
    return model;
}
extern "C" JNIEXPORT void JNICALL METHOD(unload)(JNIEnv*,jclass,jlong m){delete reinterpret_cast<Model*>(m);}
extern "C" JNIEXPORT jlong JNICALL METHOD(allocate)(JNIEnv*,jclass){
    try{return reinterpret_cast<jlong>(new Sample());}catch(...){return 0;}
}
extern "C" JNIEXPORT void JNICALL METHOD(drop)(JNIEnv*,jclass,jlong s){delete reinterpret_cast<Sample*>(s);}
extern "C" JNIEXPORT void JNICALL METHOD(cancel)(JNIEnv*,jclass,jlong s){
    reinterpret_cast<Sample*>(s)->pipe.abort();
}
extern "C" JNIEXPORT void JNICALL METHOD(push)(JNIEnv* env,jclass,jlong s,jbyteArray pcm,jint off,jint n,jboolean end){
    auto& feed=reinterpret_cast<Sample*>(s)->pipe;
    if(!pcm&&end&&n==0){int16_t blank=0;feed.append(&blank,0,true);return;}
    if(!pcm||off<0||n<2||n>8192||n%2||off>env->GetArrayLength(pcm)-n){feed.abort();return;}
    int16_t data[4096];env->GetByteArrayRegion(pcm,off,n,reinterpret_cast<jbyte*>(data));
    if(env->ExceptionCheck()){feed.abort();return;}
    try{feed.append(data,n/2,end);}catch(...){feed.abort();}
}
extern "C" JNIEXPORT jboolean JNICALL METHOD(run)(JNIEnv* env,jobject self,jlong m,jlong s,jint ticket){
    auto& model=*reinterpret_cast<Model*>(m);
    auto& feed=reinterpret_cast<Sample*>(s)->pipe;
    jclass cl=env->GetObjectClass(self);
    jmethodID send=env->GetMethodID(cl,"event","(I[BZ)V");
    if(!send)return false;
    try{
        bool finished=false;
        decode(model.engine,feed,7,[&](const Event& e){
            if(e.r.cut||(!e.final&&(e.r.text.empty()||feed.done))||feed.cancel)return;
            const auto& text=e.r.text;
            jbyteArray bytes=env->NewByteArray(text.size());
            if(!bytes){feed.abort();return;}
            env->SetByteArrayRegion(bytes,0,text.size(),reinterpret_cast<const jbyte*>(text.data()));
            env->CallVoidMethod(self,send,ticket,bytes,jboolean(e.final));
            env->DeleteLocalRef(bytes);
            if(env->ExceptionCheck()){feed.abort();return;}
            finished=e.final;
        });
        return finished;
    }catch(...){feed.abort();model.engine.reset();return false;}
}
