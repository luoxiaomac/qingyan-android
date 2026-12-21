// SPDX-License-Identifier: LicenseRef-MITNC-1.0
#include <jni.h>
#include <new>
#include <stdlib.h>
#include "decoder.h"
#include "lexicon.h"
#include "gram.h"
#include "utf8.h"
#include <string.h>

using namespace ink;
namespace {
jclass strings;
}
extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm,void*) {
    JNIEnv* env=nullptr;
    if(vm->GetEnv(reinterpret_cast<void**>(&env),JNI_VERSION_1_6)!=JNI_OK) return JNI_ERR;
    jclass local=env->FindClass("java/lang/String");
    if(!local) return JNI_ERR;
    strings=static_cast<jclass>(env->NewGlobalRef(local));
    env->DeleteLocalRef(local);
    return strings ? JNI_VERSION_1_6 : JNI_ERR;
}
namespace {
// Destroy the decoder before unmapping its backing file.
struct Local {
    Dictionary custom;
    Gram gram;
    Decoder decoder;
    // Model searches may fault on cold storage. They have independent frames
    // and run on the serial ranking worker. Only immutable dictionary data is shared.
    Decoder* background=nullptr;
    ~Local() {
        if(background) { background->~Decoder(); free(background); }
    }
    explicit Local(bool external): decoder(Layout::Letters,nullptr,external ? custom : builtin()) {}
};
Decoder* get(jlong handle) {
    return handle ? &reinterpret_cast<Local*>(handle)->decoder : nullptr;
}
void dispose(Local* state) {
    if(!state) return;
    state->~Local();
    free(state);
}
bool put(JNIEnv* env,jobjectArray items,int i,const jchar* value,int length) {
    if(length<0) return false;
    jstring string=env->NewString(value,length);
    if(!string) return false;
    env->SetObjectArrayElement(items,i,string);
    env->DeleteLocalRef(string);
    return !env->ExceptionCheck();
}
template<size_t N> bool putText(JNIEnv* env,jobjectArray items,int i,const char* text) {
    size_t bytes=strnlen(text,N);
    if(bytes==N) return false;
    jchar result[N];
    return put(env,items,i,result,utf16(text,bytes,result,N));
}
jobjectArray candidates(JNIEnv* env,const Results& output) {
    jclass str=strings;
    if(!str) return nullptr;
    auto list=env->NewObjectArray(output.count*2,str,nullptr);
    if(!list) return nullptr;
    for(int i=0;i<output.count;i++) {
        const auto& c=output.items[i];
        if(!putText<sizeof(c.text)>(env,list,2*i,c.text) ||
           !putText<sizeof(c.spelling)>(env,list,2*i+1,c.spelling)) return nullptr;
    }
    return list;
}
bool toUtf8(JNIEnv* env,jstring s,char* out,size_t cap) {
    jsize len=env->GetStringLength(s);
    if(len<0 || size_t(len)>=cap) return false;
    jchar buf[4096];
    if(size_t(len)>sizeof(buf)/sizeof(buf[0])) return false;
    env->GetStringRegion(s,0,len,buf);
    if(env->ExceptionCheck()) return false;
    size_t n=0;
    for(jsize i=0;i<len;i++) {
        uint32_t cp=buf[i];
        if(cp==0) return false;
        if(cp>=0xd800 && cp<=0xdbff) {
            if(i+1>=len || buf[i+1]<0xdc00 || buf[i+1]>0xdfff) return false;
            cp=0x10000+(((cp-0xd800)<<10)|(buf[++i]-0xdc00));
        } else if(cp>=0xdc00 && cp<=0xdfff) return false;
        if(cp<0x80) {
            if(n+1>=cap) return false;
            out[n++]=char(cp);
        } else if(cp<0x800) {
            if(n+2>=cap) return false;
            out[n++]=char(0xc0|(cp>>6));
            out[n++]=char(0x80|(cp&0x3f));
        } else if(cp<0x10000) {
            if(n+3>=cap) return false;
            out[n++]=char(0xe0|(cp>>12));
            out[n++]=char(0x80|((cp>>6)&0x3f));
            out[n++]=char(0x80|(cp&0x3f));
        } else {
            if(n+4>=cap) return false;
            out[n++]=char(0xf0|(cp>>18));
            out[n++]=char(0x80|((cp>>12)&0x3f));
            out[n++]=char(0x80|((cp>>6)&0x3f));
            out[n++]=char(0x80|(cp&0x3f));
        }
    }
    out[n]=0;
    return true;
}
}

extern "C" JNIEXPORT jlong JNICALL
Java_org_qingyan_ink_Session_open(JNIEnv* env, jclass, jstring path, jstring grammar) {
#ifndef __ANDROID__
    if(!path && !dictionaryReady() && !loadDictionary("build/ink.qyd")) return 0;
#else
    if(!path && !dictionaryReady()) return 0;
#endif
    void* memory=malloc(sizeof(Local));
    if(!memory) return 0;
    auto* state=new(memory) Local(path!=nullptr);
    if(path) {
        char name[4096];
#ifdef __ANDROID__
        bool ok=toUtf8(env,path,name,sizeof(name)) && state->custom.loadPrivate(name);
#else
        bool ok=toUtf8(env,path,name,sizeof(name)) && state->custom.load(name);
#endif
        if(!ok) {
            dispose(state);
            return 0;
        }
    }
    if(grammar) {
        char filename[4096];
        bool loaded=toUtf8(env,grammar,filename,sizeof(filename)) && state->gram.load(filename);
        void* extra=loaded ? malloc(sizeof(Decoder)) : nullptr;
        if(!extra) { dispose(state); return 0; }
        state->background=new(extra) Decoder(Layout::Letters,state->gram.model(),state->decoder.words);
    }
    return reinterpret_cast<jlong>(state);
}

extern "C" JNIEXPORT jint JNICALL
Java_org_qingyan_ink_Session_count(JNIEnv*, jclass, jlong handle) {
    auto* session=get(handle);
    return session ? session->words.size() : 0;
}

extern "C" JNIEXPORT void JNICALL
Java_org_qingyan_ink_Session_release(JNIEnv*, jclass, jlong handle) {
    dispose(reinterpret_cast<Local*>(handle));
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_org_qingyan_ink_Session_decode(JNIEnv* env, jclass, jlong handle, jboolean digits, jstring raw, jstring pinned,
                                    jboolean contextual, jlong seed) {
    auto* session = contextual && handle ? reinterpret_cast<Local*>(handle)->background : get(handle);
    if (!session || !raw || !session->words.ready()) return nullptr;
    const char* code = env->GetStringUTFChars(raw, nullptr);
    if (!code) return nullptr;
    const char* reading = pinned ? env->GetStringUTFChars(pinned, nullptr) : "";
    bool ok = reading && session->sync(digits ? Layout::Digits : Layout::Letters, code, reading, static_cast<History>(seed));
    if (pinned && reading) env->ReleaseStringUTFChars(pinned, reading);
    env->ReleaseStringUTFChars(raw, code);
    if (!ok) return nullptr;
    Results output;
    session->suggest(output);
    return candidates(env,output);
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_org_qingyan_ink_Session_syllables(JNIEnv* env, jclass, jlong handle, jboolean segmentOnly) {
    auto* session = get(handle);
    if (!session || !session->words.ready()) return nullptr;
    const char *readings[16];
    int count = session->syllables(readings, 16, segmentOnly);
    jclass str=strings;
    if (!str) return nullptr;
    jobjectArray items = env->NewObjectArray(count, str, nullptr);
    if (!items) return nullptr;
    for (int i=0;i<count;++i)
        if(!putText<7>(env,items,i,readings[i])) return nullptr;
    return items;
}

// Only requested when the user opens the character picker. This lookup is
// deliberately independent of the sentence beam and never mutates the session.
extern "C" JNIEXPORT jobjectArray JNICALL
Java_org_qingyan_ink_Session_lookup(JNIEnv* env, jclass, jlong handle, jboolean digits, jstring raw) {
    auto* session=get(handle);
    if (!session || !raw || !session->words.ready()) return nullptr;
    const char* code = env->GetStringUTFChars(raw, nullptr);
    if (!code) return nullptr;
    const Trie& index = session->words.dictionary(digits ? Layout::Digits : Layout::Letters);
    unsigned node = 0;
    for (const char* p = code; *p; ++p) {
        node = index.step(node, *p);
        if (!node) break;
    }
    env->ReleaseStringUTFChars(raw, code);
    if (!node) return nullptr;
    const Node& n = index.nodes[node];
    jclass str=strings;
    if (!str) return nullptr;
    int count = 0;
    for (unsigned j = 0; j < n.exact; ++j)
        if (session->words.entry(index.ids[n.ids+j]).count==1) ++count;
    jobjectArray items = env->NewObjectArray(count, str, nullptr);
    if (!items) return nullptr;
    int i = 0;
    for (unsigned j=0;j<n.exact;++j) {
        Word w=session->words.entry(index.ids[n.ids+j]);
        if(w.count!=1) continue;
        // QYD1 and the Java revision UI require one BMP Han followed by
        // one ASCII syllable. Never slice an arbitrary character by bytes.
        jchar pair[7];
        size_t bytes=strnlen(w.text,5);
        if(bytes==5 || utf16(w.text,bytes,pair,1)!=1 ||
           pair[0]<0x4e00 || pair[0]>0x9fff || w.length<1 || w.length>6 ||
           utf16(w.reading,w.length,pair+1,6)!=w.length ||
           !put(env,items,i++,pair,w.length+1)) return nullptr;
    }
    return items;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_org_qingyan_ink_Session_moreThan(JNIEnv*, jclass, jlong handle, jint count) {
    auto* session = get(handle);
    const char *py[2];
    return session && session->words.ready() && count >= 0 && count < 2 && session->syllables(py, count+1) > count;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_org_qingyan_ink_Session_install(JNIEnv*,jclass,jint fd,jlong offset,jlong bytes) {
    return mapDictionary(fd,offset,bytes);
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_org_qingyan_ink_Session_segments(JNIEnv* env,jclass,jlong handle,jint offset,jintArray spans,jstring sound) {
    auto* session=get(handle);
    if(!session || !session->words.ready() || !spans || env->GetArrayLength(spans)<kChoices+1) return nullptr;
    Results output;
    jint data[kChoices+1];
    const char* py=sound ? env->GetStringUTFChars(sound,nullptr) : nullptr;
    if(sound && !py) return nullptr;
    data[0]=session->segments(output,offset,py);
    if(py) env->ReleaseStringUTFChars(sound,py);
    auto list=candidates(env,output);
    if(!list) return nullptr;
    for(int i=0;i<output.count;i++) data[1+i]=output.items[i].consumed;
    env->SetIntArrayRegion(spans,0,output.count+1,data);
    return list;
}

// Bounded full-keyboard fallback. This never touches the model or advances
// either decoder. Return a separate alternative, preserving the literal parse.
extern "C" JNIEXPORT jobjectArray JNICALL
Java_org_qingyan_ink_Session_repair(JNIEnv* env,jclass,jlong handle,jstring raw,jstring edges,jboolean fuzzy) {
    auto* decoder=get(handle);
    if(!decoder || !decoder->words.ready() || !raw || !edges) return nullptr;
    int size=env->GetStringLength(raw);
    if(size<4 || size>16 || env->GetStringLength(edges)!=size) return nullptr;
    jchar keys[16], nearby[16];
    env->GetStringRegion(raw,0,size,keys);
    env->GetStringRegion(edges,0,size,nearby);
    bool digits=keys[0]>='2' && keys[0]<='9';
    auto valid=[digits](jchar ch){ return digits ? ch>='2' && ch<='9' : ch>='a' && ch<='z'; };
    bool touched=false;
    for(int i=0;i<size;i++) {
        if(!valid(keys[i])) return nullptr;
        touched |= valid(nearby[i]);
    }
    if(digits && !touched) return nullptr;
    const Dictionary& words=decoder->words;
    const Trie& trie=words.dictionary(digits?Layout::Digits:Layout::Letters);
    unsigned best=0;
    int high=0;
    auto finish=[&](unsigned node,int from,int bonus) {
        while(node && from<size) node=trie.step(node,char(keys[from++]));
        if(!node) return;
        const Node& n=trie.nodes[node];
        for(unsigned j=0;j<n.exact && j<4;j++) {
            unsigned id=trie.ids[n.ids+j];
            Word w=words.entry(id);
            if(w.count>1 && w.weight+bonus>high) { high=w.weight+bonus; best=id; }
        }
    };
    unsigned prefix=0;
    for(int i=0;i<size;i++) {
        char c=char(keys[i]);
        if(valid(nearby[i]) && nearby[i]!=keys[i])
            finish(trie.step(prefix,char(nearby[i])),i+1,18);
        // Reversed consecutive taps, or a bounced key. Never modify the raw preedit.
        if(!digits && i+1<size && keys[i]!=keys[i+1]) {
            unsigned other=trie.step(prefix,char(keys[i+1]));
            if(other) finish(trie.step(other,c),i+2,3);
        }
        if(!digits && i && keys[i]==keys[i-1]) finish(prefix,i+1,5);
        if(!digits && fuzzy) {
            if(c=='l'||c=='n') finish(trie.step(prefix,c=='n'?'l':'n'),i+1,4);
            if(i && ((c=='h' && strchr("zcs",keys[i-1])) ||
                     (c=='g' && keys[i-1]=='n'))) finish(prefix,i+1,4);
        }
        // Insert a single missing letter inside a phrase. A missing final
        // letter is already covered by ordinary completions.
        if(!digits && i) {
            const Node& n=trie.nodes[prefix];
            for(unsigned j=0;j<n.degree;j++) finish(trie.arcs[n.arcs+j].child,i,0);
        }
        prefix=trie.step(prefix,c);
        if(!prefix) break;
    }
    if(!high) return nullptr;
    Word w=words.entry(best);
    auto list=env->NewObjectArray(2,strings,nullptr);
    if(!list || !putText<145>(env,list,0,w.text) || !putText<98>(env,list,1,w.reading)) return nullptr;
    return list;
}

#include "neural.h"
extern "C" JNIEXPORT jfloat JNICALL
Java_org_qingyan_ink_Neural_difference(JNIEnv* env,jclass,jobject weights,jintArray tokens,jboolean follow) {
    if(!tokens || !weights || env->GetDirectBufferCapacity(weights)!=NextChar::bytes) return 0;
    auto base=env->GetDirectBufferAddress(weights);
    int n=env->GetArrayLength(tokens);
    if(!base || (reinterpret_cast<uintptr_t>(base)&3) || n<3 || n>9) return 0;
    jint ids[9];
    env->GetIntArrayRegion(tokens,0,n,ids);
    return follow ? NextChar(base).pairDelta(ids,n) : NextChar(base).delta(ids,n);
}
