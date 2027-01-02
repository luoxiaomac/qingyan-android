// SPDX-License-Identifier: LicenseRef-MITNC-1.0
#include <jni.h>
#include <atomic>
#include <new>
#include <stdlib.h>
#include "decoder.h"
#include "lexicon.h"
#include "ranking.h"
#include "gram.h"
#include "utf8.h"
#include <string.h>

using namespace ink;
namespace {
#include "triples.inc"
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
    Decoder* repairProbe=nullptr;
    std::atomic_flag repairBusy=ATOMIC_FLAG_INIT;
    ~Local() {
        if(background) { background->~Decoder(); free(background); }
        if(repairProbe) { repairProbe->~Decoder(); free(repairProbe); }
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
        state->decoder.attach(state->gram.model(), false);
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

// Original beam indices, before 4M, personal choices or UI reordering.
// Stop after the leader unless it has independent multi-character support.
static jint pairSupport(const Gram& gram,History seed,const Results& out) {
    if(!(seed>>15) || !(out.whole&1u) || out.count<2) return 0;
    unsigned mask=0;
    for(int i=0;i<out.count && i<8;++i) {
        if(!(out.whole&(1u<<i))) continue;
        const char* text=out.items[i].text;
        uint16_t pair[2];
        if(strlen(text)==6 && utf16(text,6,pair,2)==2 &&
                gram.supportsPair(seed,pair[0],pair[1])) mask|=1u<<i;
        if(!mask) return 0;
    }
    return static_cast<jint>(mask);
}

extern "C" JNIEXPORT void JNICALL
Java_org_qingyan_ink_Session_retireGrammar(JNIEnv*,jclass,jlong handle,jint slice) {
    if(handle) reinterpret_cast<Local*>(handle)->gram.retireSlice(static_cast<unsigned>(slice));
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_org_qingyan_ink_Session_decode(JNIEnv* env, jclass, jlong handle, jboolean digits, jstring raw, jstring pinned,
                                    jboolean contextual, jlong seed, jintArray scores, jint fuzzy, jboolean standalone) {
    auto* session = contextual && handle ? reinterpret_cast<Local*>(handle)->background : get(handle);
    if (!session || !raw || !session->words.ready()) return nullptr;
    const char* code = env->GetStringUTFChars(raw, nullptr);
    if (!code) return nullptr;
    const char* reading = pinned ? env->GetStringUTFChars(pinned, nullptr) : "";
    bool ok = reading && session->sync(digits ? Layout::Digits : Layout::Letters, code, reading, static_cast<History>(seed), static_cast<unsigned>(fuzzy),contextual && !standalone);
    if (pinned && reading) env->ReleaseStringUTFChars(pinned, reading);
    env->ReleaseStringUTFChars(raw, code);
    if (!ok) return nullptr;
    Results output;
    session->suggest(output,standalone);
    // Ranking flags follow the scores if the caller requested space for them.
    const int capacity=scores ? env->GetArrayLength(scores) : 0;
    if (scores && capacity >= output.count) {
        jint values[kChoices+1];
        for (int i = 0; i < output.count; ++i) values[i] = output.items[i].score;
        values[output.count] = (output.anchored ? 1 : 0) | (output.common ? 2 : 0) | (output.whole<<2);
        env->SetIntArrayRegion(scores, 0, output.count+(capacity>output.count), values);
        // Only the background 4M path requests a separate metadata slot.
        if(capacity>=kChoices+2 && contextual && digits && standalone && seed && !env->ExceptionCheck()) {
            const auto& gram=reinterpret_cast<Local*>(handle)->gram;
            jint support=pairSupport(gram,static_cast<History>(seed),output);
            if(support) env->SetIntArrayRegion(scores,kChoices+1,1,&support);
        }
    }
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

// The grammar can crowd entire readings out of the beam. Fetch just enough
// exact alternatives to fill slots 4/5 after deduplication, without another
// model pass or touching the decoder frames. The caller holds the pack lock.
extern "C" JNIEXPORT jobjectArray JNICALL
Java_org_qingyan_ink_Session_commonPairs(JNIEnv* env,jclass,jlong handle,jstring raw) {
    const auto* session=get(handle);
    if(!session || !raw || !session->words.ready()) return nullptr;
    const int size=env->GetStringLength(raw);
    if(size<4 || size>12) return nullptr;
    jchar digits[12];
    env->GetStringRegion(raw,0,size,digits);
    if(env->ExceptionCheck()) return nullptr;
    const auto& dict=session->words;
    const auto& trie=dict.dictionary(Layout::Digits);
    unsigned node=0;
    for(int i=0;i<size;i++) {
        if(digits[i]<'2' || digits[i]>'9') return nullptr;
        node=trie.step(node,char(digits[i]));
        if(!node) return nullptr;
    }
    const auto& bucket=trie.nodes[node];
    if(!bucket.exact || bucket.exact>80) return nullptr;
    struct Option { const char *text,*reading; int score; };
    constexpr int limit=5, minimum=55;
    Option top[limit];
    int count=0;
    for(unsigned i=0;i<bucket.exact;i++) {
        const auto w=dict.entry(trie.ids[bucket.ids+i]);
        if(w.count!=2) continue;
        int score=w.weight+w.digitBias+ranking::standaloneLift(w);
        if(score<minimum || (count==limit && score<=top[limit-1].score)) continue;
        int at=0;
        while(at<count && strcmp(top[at].text,w.text)) at++;
        if(at<count && top[at].score>=score) continue;
        if(at==count && count<limit) count++;
        if(at==limit) at--;
        while(at>0 && score>top[at-1].score) {
            top[at]=top[at-1];
            at--;
        }
        top[at]={w.text,w.reading,score};
    }
    if(!count) return nullptr;
    auto list=env->NewObjectArray(2*count,strings,nullptr);
    if(!list) return nullptr;
    for(int i=0;i<count;i++) {
        if(!putText<9>(env,list,2*i,top[i].text) ||
           !putText<14>(env,list,2*i+1,top[i].reading)) return nullptr;
    }
    return list;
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

// Fast path for Mixed.add(): validate and return only the first single-char Han match.
extern "C" JNIEXPORT jstring JNICALL
Java_org_qingyan_ink_Session_lookupTop(JNIEnv* env, jclass, jlong handle, jboolean digits, jstring raw) {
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
    for (unsigned j=0;j<n.exact;++j) {
        Word w=session->words.entry(index.ids[n.ids+j]);
        if(w.count!=1) continue;
        jchar pair[7];
        size_t bytes=strnlen(w.text,5);
        if(bytes==5 || utf16(w.text,bytes,pair,1)!=1 ||
           pair[0]<0x4e00 || pair[0]>0x9fff || w.length<1 || w.length>6 ||
           utf16(w.reading,w.length,pair+1,6)!=w.length) return nullptr;
        return env->NewString(pair,1);
    }
    return nullptr;
}

// Allocation-free O(1) lookup for a single-syllable top Han char and its dictionary weight.
// Returns (weight << 16) | utf16_han, or 0 if no single-character entry matches.
extern "C" JNIEXPORT jint JNICALL
Java_org_qingyan_ink_Session_singleTop(JNIEnv* env, jclass, jlong handle, jstring raw) {
    auto* session=get(handle);
    if (!session || !raw || !session->words.ready()) return 0;
    const int size = env->GetStringLength(raw);
    if (size < 1 || size > 6) return 0;
    jchar buf[6];
    env->GetStringRegion(raw, 0, size, buf);
    if (env->ExceptionCheck()) return 0;
    const Trie& index = session->words.dictionary(Layout::Letters);
    unsigned node = 0;
    for (int i = 0; i < size; ++i) {
        if (buf[i] < 'a' || buf[i] > 'z') return 0;
        node = index.step(node, char(buf[i]));
        if (!node) return 0;
    }
    const Node& n = index.nodes[node];
    for (unsigned j=0; j<n.exact; ++j) {
        Word w=session->words.entry(index.ids[n.ids+j]);
        if (w.count != 1) continue;
        jchar han[1];
        size_t bytes=strnlen(w.text,5);
        if (bytes==5 || utf16(w.text,bytes,han,1)!=1 ||
            han[0]<0x4e00 || han[0]>0x9fff) return 0;
        return (static_cast<jint>(w.weight) << 16) | static_cast<jint>(han[0]);
    }
    return 0;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_org_qingyan_ink_Session_moreThan(JNIEnv*, jclass, jlong handle, jint count) {
    auto* session = get(handle);
    const char *py[2];
    return session && session->words.ready() && count >= 0 && count < 2 && session->syllables(py, count+1) > count;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_org_qingyan_ink_Session_install(JNIEnv* env,jclass,jint fd,jlong offset,jlong bytes,jstring cache) {
    const char* path=cache ? env->GetStringUTFChars(cache,nullptr) : nullptr;
    if(cache && !path) return JNI_FALSE;
    bool ok=builtin().map(fd,offset,bytes,path);
    if(path) env->ReleaseStringUTFChars(cache,path);
    return ok;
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

// QWERTY physical adjacency table for fast neighbor-graze filtering.
static bool qwertyNeighbor(char a, char b) {
    if(a<'a'||a>'z'||b<'a'||b>'z'||a==b) return false;
    static const char* const kAdj[26]={
        "qwsz","vghn","xdfv","serfcx","wsdr","drtgvc","ftyhbv","gyujnb",
        "ujko","huikmn","jiolm","kop","njk","bhjm","iklp","ol",
        "wa","edft","awedxz","rfgy","yhji","cfgb","qase","zsdc","tghu","asx"
    };
    return strchr(kAdj[a-'a'], b)!=nullptr;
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
    int edgePos[16], edgeCount=0;
    for(int i=0;i<size;i++) {
        if(!valid(keys[i])) return nullptr;
        if(valid(nearby[i]) && nearby[i]!=keys[i]) {
            touched=true;
            if(edgeCount<6) edgePos[edgeCount++]=i;
        }
    }
    if(digits && !touched) return nullptr;
    const Dictionary& words=decoder->words;
    const Trie& trie=words.dictionary(digits?Layout::Digits:Layout::Letters);
    unsigned rawNode=0;
    for(int i=0;i<size;i++) { rawNode=trie.step(rawNode,char(keys[i])); if(!rawNode) break; }
    bool rawExact=rawNode && trie.nodes[rawNode].exact>0;
    int rawExactMultiWeight=0;
    if(rawExact) {
        const Node& rn=trie.nodes[rawNode];
        for(unsigned j=0;j<rn.exact && j<4;j++) {
            Word rw=words.entry(trie.ids[rn.ids+j]);
            if(rw.count>1 && rw.weight>rawExactMultiWeight) rawExactMultiWeight=rw.weight;
        }
    }
    // When 26-key input has no edge-touch hint and no fuzzy pinyin, and already
    // matches an exact multi-char word, ignore much rarer speculative edits
    // (e.g. chifan -> 垂范) while keeping plausible colliding typos (e.g. diqu -> 地球).
    const int minWeight=(!digits && !touched && !fuzzy && rawExactMultiWeight>16)
            ? rawExactMultiWeight-16 : 0;
    unsigned best=0;
    int high=0;
    auto finish=[&](unsigned node,int from,int bonus) {
        while(node && from<size) node=trie.step(node,char(keys[from++]));
        if(!node) return;
        const Node& n=trie.nodes[node];
        for(unsigned j=0;j<n.exact && j<4;j++) {
            unsigned id=trie.ids[n.ids+j];
            Word w=words.entry(id);
            if(w.count>1 && w.weight>=minWeight && w.weight+bonus>high) { high=w.weight+bonus; best=id; }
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
        // Accidental neighbor graze deletion (e.g. nijhao -> nihao, bnihao -> nihao) when raw is not an exact word.
        if(!digits && !rawExact && size>=5 &&
                ((i>0 && qwertyNeighbor(c,char(keys[i-1]))) ||
                 (i+1<size && qwertyNeighbor(c,char(keys[i+1]))))) {
            if(i>0) finish(prefix,i+1,4);
            else finish(trie.step(0,char(keys[1])),2,4);
        }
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
    // Two distinct edge-neighbor substitutions on >=6-key phrases.
    if(size>=6 && edgeCount>=2) {
        for(int a=0;a<edgeCount;a++) for(int b=a+1;b<edgeCount;b++) {
            int p1=edgePos[a], p2=edgePos[b];
            unsigned node=0;
            for(int i=0;i<size;i++) {
                char ch=char(i==p1 ? nearby[p1] : i==p2 ? nearby[p2] : keys[i]);
                node=trie.step(node,ch);
                if(!node) break;
            }
            if(node) {
                const Node& n=trie.nodes[node];
                for(unsigned j=0;j<n.exact && j<4;j++) {
                    unsigned id=trie.ids[n.ids+j];
                    Word w=words.entry(id);
                    if(w.count>1 && w.weight+12>high) { high=w.weight+12; best=id; }
                }
            }
        }
    }
    if(!high) return nullptr;
    Word w=words.entry(best);
    auto list=env->NewObjectArray(2,strings,nullptr);
    if(!list || !putText<145>(env,list,0,w.text) || !putText<98>(env,list,1,w.reading)) return nullptr;
    return list;
}

// Score exact left and right spans once. Explore one inserted letter inside
// one word, without running a complete decoder for every possible spelling.
template<class Offer>
static void missingLetter(const Dictionary& words,const char* base,int size,Offer offer) {
    const Trie& trie=words.dictionary(Layout::Letters);
    constexpr int absent=-1000000;
    int left[25],right[25],span[25],cost[25][25];
    for(int i=0;i<=size;i++) left[i]=right[i]=absent;
    left[0]=right[size]=0;
    auto score=[&](unsigned node) {
        const Node& n=trie.nodes[node];
        int best=absent;
        for(unsigned k=0;k<n.exact && k<4;k++) {
            const Word w=words.entry(trie.ids[n.ids+k]);
            if(w.count==1 && w.length==1 && (w.reading[0]=='n' || w.reading[0]=='m')) continue;
            int value=w.weight-124;
            if(value>best) best=value;
        }
        return best;
    };
    for(int i=0;i<size;i++) {
        unsigned node=0;
        span[i]=0;
        for(int j=i;j<size;j++) {
            node=trie.step(node,base[j]);
            if(!node) break;
            span[i]++;
            int value=cost[i][j+1]=score(node);
            if(value!=absent && left[i]!=absent && left[i]+value>left[j+1])
                left[j+1]=left[i]+value;
        }
    }
    if(left[size]!=absent) return;
    for(int i=size-1;i>=0;i--) for(int j=i+1;j<=i+span[i];j++) {
        if(cost[i][j]!=absent && right[j]!=absent && cost[i][j]+right[j]>right[i])
            right[i]=cost[i][j]+right[j];
    }
    int best=absent,pos=-1;
    char letter=0;
    for(int i=0;i<size;i++) {
        if(left[i]==absent) continue;
        unsigned prefix=0;
        for(int at=i;at<size;at++) {
            const Node& n=trie.nodes[prefix];
            if(at) for(unsigned k=n.arcs;k<n.arcs+n.degree;k++) {
                auto arc=trie.arcs[k];
                unsigned node=arc.child;
                for(int j=at;j<=size;j++) {
                    if(j>i && right[j]!=absent && j-i>=2) {
                        int gain=score(node);
                        if(gain!=absent && left[i]+gain+right[j]>best) {
                            best=left[i]+gain+right[j]; pos=at; letter=arc.symbol;
                        }
                    }
                    if(j==size || !(node=trie.step(node,base[j]))) break;
                }
            }
            prefix=trie.step(prefix,base[at]);
            if(!prefix) break;
        }
    }
    if(pos<0) return;
    char buf[25];
    memcpy(buf,base,pos);
    buf[pos]=letter;
    memcpy(buf+pos+1,base+pos,size-pos+1);
    offer(buf,90);
}

constexpr int adjacentSlipCost=16, keypadSwapCost=19;

// Cheap exact-segmentation screen shared by swaps and spatial alternatives.
// Each pass is bounded by 24 keys, independent of the homophone count.
struct RepairScreen {
    const Dictionary& words;
    int size;
    bool digits;
    static constexpr int absent=-1000000;
    int operator()(const char* keys) const {
        const Trie& trie=words.dictionary(digits?Layout::Digits:Layout::Letters);
        int cost[25]={};
        for(int i=1;i<=size;i++) cost[i]=absent;
        for(int i=0;i<size;i++) {
            if(cost[i]==absent) continue;
            unsigned node=0;
            for(int j=i;j<size;j++) {
                node=trie.step(node,keys[j]);
                if(!node) break;
                const Node& n=trie.nodes[node];
                if(!n.exact) continue;
                Word w=words.entry(trie.ids[n.ids]);
                if(!digits && i==j && (keys[i]=='n' || keys[i]=='m')) continue;
                int v=cost[i]+w.weight-124+(digits?w.digitBias:0);
                if(v>cost[j+1]) cost[j+1]=v;
            }
        }
        return cost[size];
    }
};

// Screen adjacent transpositions with a bounded exact-word DP. This includes
// swaps across word boundaries. Only the strongest enters the repair decoder.
template<class Offer>
static void swappedPair(const Dictionary& words,const char* base,int size,
                        bool digits,const jint* dt,Offer offer) {
    const RepairScreen score{words,size,digits};
    constexpr int absent=RepairScreen::absent;
    int raw=score(base);
    if(!digits && raw!=absent) return;
    int best=absent,at=-1;
    char buf[25];
    memcpy(buf,base,size+1);
    for(int i=1;i<size;i++) {
        if(base[i-1]==base[i]) continue;
        bool fast=dt[i]>0 && dt[i]<=115;
        if(digits && !fast && raw!=absent) continue;
        buf[i-1]=base[i]; buf[i]=base[i-1];
        int value=score(buf)+(fast?14:0);
        buf[i-1]=base[i-1]; buf[i]=base[i];
        if(value>absent+14 && value>best) { at=i; best=value; }
    }
    if(at<0 || (raw!=absent && best<raw+35)) return;
    buf[at]=base[at-1]; buf[at-1]=base[at];
    offer(buf,digits ? keypadSwapCost : 85);
}

// Joint edit and segmentation search. Only the grammar worker calls this.
// Each state retains distinct corrected spellings, not homophone variants.
// Reuse the existing 28-point substitution cost and the keyboard-edge discount.
namespace {
struct SpellPath {
    static constexpr int limit=63;
    int score, cost;
    char code[limit+2];
};
struct SpellBeam {
    static constexpr int width=4;
    SpellPath paths[width];
    int count=0;
    void add(const SpellPath& path) {
        int pos=0;
        while(pos<count && strcmp(paths[pos].code,path.code)) ++pos;
        if(pos<count && paths[pos].score>=path.score) return;
        if(pos==width && paths[width-1].score>=path.score) return;
        if(pos==width) --pos;
        else if(pos==count) ++count;
        while(pos>0 && paths[pos-1].score<path.score) {
            paths[pos]=paths[pos-1];
            --pos;
        }
        paths[pos]=path;
    }
};
struct SpellSearch {
    const Dictionary& words;
    const Trie& trie;
    const char* raw;
    const char* hints;
    int size;
    // 0 literal, 1 one substitution, 2 closed (two slips or one other edit).
    // Keep insertions out of competition with deletions until the end.
    // A supplied letter often needs the following word to disambiguate it.
    static constexpr int insertion=3;
    SpellBeam states[SpellPath::limit+1][4];
    static constexpr int cost=28;
    // A supplied letter has to overcome the word cost of a longer path.
    // Only compensate on broken input, never on a legal literal.
    int insertCost=cost;
    void walk(int start,int pos,unsigned node,int edits,int penalty) {
        const Node& n=trie.nodes[node];
        if(n.exact && pos>start) {
            Word word=words.entry(trie.ids[n.ids]);
            if(word.length>1 || (*word.reading!='n' && *word.reading!='m')) {
                for(int state=0;state<=insertion;state++) {
                    if(edits && state && (edits!=1 || state!=1)) continue;
                    const auto& src=states[start][state];
                    for(int k=0;k<src.count;k++) {
                        SpellPath path=src.paths[k];
                        path.score+=ranking::exact(word,Layout::Letters)-penalty;
                        path.cost+=penalty;
                        int len=int(strlen(path.code));
                        for(auto c=word.reading;*c;c++) if(*c!=39) path.code[len++]=*c;
                        path.code[len]=0;
                        states[pos][state+edits].add(path);
                    }
                }
            }
        }
        bool fresh=states[start][0].count!=0;
        bool change=edits<2 && (fresh || (!edits && states[start][1].count));
        if(pos<size) {
            unsigned next=trie.step(node,raw[pos]);
            if(next) walk(start,pos+1,next,edits,penalty);
        }
        if(!change) return;
        if(!edits && fresh && pos<size) {
            // A duplicate is stronger evidence than an arbitrary extra tap.
            bool bounce=pos && raw[pos]==raw[pos-1];
            walk(start,pos+1,node,2,bounce?adjacentSlipCost:cost);
            if(pos+1<size && raw[pos]!=raw[pos+1]) {
                unsigned next=trie.step(node,raw[pos+1]);
                if(next && (next=trie.step(next,raw[pos])))
                    walk(start,pos+2,next,2,cost);
            }
        }
        for(unsigned a=n.arcs;a<n.arcs+n.degree;a++) {
            Arc arc=trie.arcs[a];
            if(pos<size && qwertyNeighbor(raw[pos],arc.symbol))
                walk(start,pos+1,arc.child,edits+1,penalty+(arc.symbol==hints[pos]?adjacentSlipCost:cost));
            if(!edits && fresh) walk(start,pos,arc.child,insertion,insertCost);
        }
    }
    SpellBeam run(bool weakLiteral=false) {
        insertCost=weakLiteral ? cost : adjacentSlipCost;
        states[0][0].add({});
        for(int start=0;start<size;start++)
            if(states[start][0].count || states[start][1].count || states[start][2].count || states[start][insertion].count)
                walk(start,start,0,0,0);
        SpellBeam result;
        if(!weakLiteral && states[size][0].count) return result;
        for(int e=1;e<=insertion;e++)
            for(int i=0;i<states[size][e].count;i++) result.add(states[size][e].paths[i]);
        return result;
    }

    // One insertion can survive even if substitutions filled the shortlist.
    const SpellPath* supplemental(const SpellBeam& result) const {
        if(!result.count) return nullptr;
        const auto& extra=states[size][insertion];
        for(int j=0;j<extra.count;j++) {
            int i=0;
            while(i<result.count && strcmp(result.paths[i].code,extra.paths[j].code)) ++i;
            if(i==result.count) return &extra.paths[j];
        }
        return nullptr;
    }
};
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_org_qingyan_ink_Session_spellings(JNIEnv* env,jclass,jlong handle,jstring raw,jstring hints,jintArray costs,jboolean weakLiteral) {
    auto* decoder=get(handle);
    if(!decoder || !decoder->words.ready() || !raw || !hints || !costs ||
            env->GetArrayLength(costs)<SpellBeam::width) return nullptr;
    int size=env->GetStringLength(raw);
    if(size<4 || size>SpellPath::limit || env->GetStringLength(hints)!=size) return nullptr;
    char code[SpellPath::limit+1],edges[SpellPath::limit];
    jchar buffer[SpellPath::limit];
    env->GetStringRegion(raw,0,size,buffer);
    for(int i=0;i<size;i++) {
        if(buffer[i]<'a'||buffer[i]>'z') return nullptr;
        code[i]=char(buffer[i]);
    }
    code[size]=0;
    env->GetStringRegion(hints,0,size,buffer);
    for(int i=0;i<size;i++) edges[i]=char(buffer[i]);
    const auto& words=decoder->words;
    SpellSearch search{words,words.dictionary(Layout::Letters),code,edges,size,{}};
    SpellBeam beam=search.run(weakLiteral);
    if(!beam.count) return nullptr;
    const SpellPath* extra=beam.count<env->GetArrayLength(costs) ? search.supplemental(beam) : nullptr;
    int count=beam.count+(extra?1:0);
    auto result=env->NewObjectArray(count,strings,nullptr);
    if(!result) return nullptr;
    jint weights[SpellBeam::width+1];
    for(int i=0;i<count;i++) {
        const auto& path=i<beam.count?beam.paths[i]:*extra;
        auto s=env->NewStringUTF(path.code);
        if(!s) return nullptr;
        env->SetObjectArrayElement(result,i,s);
        env->DeleteLocalRef(s);
        weights[i]=path.cost;
    }
    env->SetIntArrayRegion(costs,0,count,weights);
    return result;
}

// No touch evidence. Only consider a broken spelling. Find the best
// segmentation with at most one substitution per word and two overall.
// Each surviving prefix is walked once, not once per alternative sentence.
extern "C" JNIEXPORT jstring JNICALL
Java_org_qingyan_ink_Session_neighborSpelling(JNIEnv* env,jclass,jlong handle,jstring input) {
    auto* decoder=get(handle);
    if(!decoder || !decoder->words.ready() || !input) return nullptr;
    int size=env->GetStringLength(input);
    if(size<9 || size>24) return nullptr;
    jchar raw[24];
    env->GetStringRegion(input,0,size,raw);
    for(int i=0;i<size;i++) if(raw[i]<'a' || raw[i]>'z') return nullptr;
    const Dictionary& words=decoder->words;
    const Trie& trie=words.dictionary(Layout::Letters);
    struct State { int score=RepairScreen::absent; unsigned word=0; int prev=0,edits=0; };
    State best[25][3];
    best[0][0].score=0;
    for(int start=0;start<size;++start) {
        State* src=best[start];
        if(src[0].score==RepairScreen::absent && src[1].score==RepairScreen::absent &&
                src[2].score==RepairScreen::absent) continue;
        auto take=[&](unsigned node,int end,int change) {
            const Node& n=trie.nodes[node];
            if(!n.exact) return;
            unsigned id=trie.ids[n.ids];
            Word w=words.entry(id);
            if(w.length==1 && (change || *w.reading=='n' || *w.reading=='m')) return;
            if(change && w.weight<45) return;
            for(int e=0;e+change<=2;e++) {
                if(src[e].score==RepairScreen::absent) continue;
                int score=src[e].score+w.weight-124-change*28;
                auto& dst=best[end][e+change];
                if(score>dst.score) dst={score,id,start,e};
            }
        };
        unsigned pre=0;
        for(int i=start;i<size;++i) {
            if(src[0].score!=RepairScreen::absent || src[1].score!=RepairScreen::absent) {
                const Node& n=trie.nodes[pre];
                for(unsigned a=n.arcs;a<n.arcs+n.degree;a++) {
                    auto arc=trie.arcs[a];
                    if(!qwertyNeighbor(raw[i],arc.symbol)) continue;
                    unsigned next=arc.child;
                    for(int j=i+1;next;j++) {
                        take(next,j,1);
                        if(j==size) break;
                        next=trie.step(next,raw[j]);
                    }
                }
            }
            pre=trie.step(pre,raw[i]);
            if(!pre) break;
            take(pre,i+1,0);
        }
    }
    int e=best[size][1].score>=best[size][2].score?1:2;
    if(best[size][0].score!=RepairScreen::absent || best[size][e].score==RepairScreen::absent ||
            best[size][e].prev==0) return nullptr;
    // Reconstruct only the corrected ASCII keys. The normal worker then
    // scores this spelling with the same history and installed grammar.
    for(int end=size;end;) {
        const auto& b=best[end][e];
        const Word& w=words.entry(b.word);
        int p=b.prev;
        for(const char* c=w.reading;*c;++c) {
            if(*c==39) continue;
            if(p>=end) return nullptr;
            raw[p++]=static_cast<jchar>(*c);
        }
        if(p!=end) return nullptr;
        end=b.prev;
        e=b.edits;
    }
    return env->NewString(raw,size);
}

// Stateless whole-sentence spatial repair using a heap-allocated temporary Decoder.
// Handles multi-word sentences with 1-2 neighbor edits or fast neighbor grazes.
extern "C" JNIEXPORT jobjectArray JNICALL
Java_org_qingyan_ink_Session_repairSentence(JNIEnv* env,jclass,jlong handle,jboolean digits,
        jstring raw,jstring edges,jintArray deltas) {
    auto* decoder=get(handle);
    if(!decoder || !decoder->words.ready() || !raw || !edges) return nullptr;
    int size=env->GetStringLength(raw);
    if(size<4 || size>24 || env->GetStringLength(edges)!=size) return nullptr;
    jchar keys[24], nearby[24];
    jint dt[24]={};
    env->GetStringRegion(raw,0,size,keys);
    env->GetStringRegion(edges,0,size,nearby);
    if(deltas && env->GetArrayLength(deltas)>=size) env->GetIntArrayRegion(deltas,0,size,dt);

    auto valid=[digits](jchar ch){ return digits ? ch>='2' && ch<='9' : ch>='a' && ch<='z'; };
    char base[25];
    int edgePos[24], edgeCount=0;
    for(int i=0;i<size;i++) {
        if(!valid(keys[i])) return nullptr;
        base[i]=char(keys[i]);
        if(valid(nearby[i]) && nearby[i]!=keys[i]) edgePos[edgeCount++]=i;
    }
    base[size]=0;

    char cands[8][25];
    int candPenalty[8];
    int candCount=0;
    auto pushCand=[&](const char* s,int penalty) {
        if(candCount>=8 || !s[0] || strcmp(s,base)==0) return;
        for(int k=0;k<candCount;k++) if(strcmp(cands[k],s)==0) return;
        strncpy(cands[candCount],s,24);
        cands[candCount][24]=0;
        candPenalty[candCount]=penalty;
        candCount++;
    };

    // 1. Fast (<95ms) neighbor graze or duplicate bounce deletion (26-key)
    if(!digits && size>=5) {
        for(int i=1;i<size && candCount<3;i++) {
            bool dup=(base[i]==base[i-1]);
            // Timing and adjacency must refer to the same pair of taps.
            bool graze=(dt[i]>0 && dt[i]<95 && qwertyNeighbor(base[i],base[i-1])) ||
                    (i+1<size && dt[i+1]>0 && dt[i+1]<95 && qwertyNeighbor(base[i],base[i+1]));
            if(dup || graze) {
                char buf[25];
                memcpy(buf,base,i);
                memcpy(buf+i,base+i+1,size-i);
                pushCand(buf, dup ? 55 : 75);
            }
        }
    }
    // A pair of consecutive slips may come after several harmless edge
    // taps. Screen every adjacent pair before spending a full decode on it.
    if(edgeCount>=2) {
        RepairScreen score{decoder->words,size,bool(digits)};
        int best=RepairScreen::absent, at=-1;
        char buf[25];
        memcpy(buf,base,size+1);
        for(int e=1;e<edgeCount;e++) {
            int i=edgePos[e];
            if(edgePos[e-1]!=i-1) continue;
            buf[i-1]=char(nearby[i-1]); buf[i]=char(nearby[i]);
            int value=score(buf);
            if(value>best) { at=i; best=value; }
            buf[i-1]=base[i-1]; buf[i]=base[i];
        }
        if(at>=0) {
            buf[at-1]=char(nearby[at-1]); buf[at]=char(nearby[at]);
            pushCand(buf,adjacentSlipCost);
        }
    }
    // 2. Single edge-neighbor substitution
    for(int e=0;e<edgeCount && candCount<6;e++) {
        char buf[25];
        memcpy(buf,base,size+1);
        buf[edgePos[e]]=char(nearby[edgePos[e]]);
        pushCand(buf, 40);
    }
    // 3. Two edge-neighbor substitutions
    // Keep the same eight-probe ceiling; an earlier harmless edge touch
    // should not disqualify a later pair of real slips.
    int pairs=digits && edgeCount>2 ? 2 : edgeCount;
    for(int right=1;right<pairs && candCount<8;right++) {
        for(int left=right-1;left>=0 && candCount<8;left--) {
            char buf[25];
            memcpy(buf,base,size+1);
            buf[edgePos[left]]=char(nearby[edgePos[left]]);
            buf[edgePos[right]]=char(nearby[edgePos[right]]);
            pushCand(buf,105);
        }
    }
    if(candCount<8) swappedPair(decoder->words,base,size,digits,dt,pushCand);
    if(!digits && size>=6 && size<24 && edgeCount==0)
        missingLetter(decoder->words,base,size,pushCand);
    if(candCount==0) return nullptr;

    Layout layout=digits ? Layout::Digits : Layout::Letters;
    auto* local=reinterpret_cast<Local*>(handle);
    bool ownBuf=false;
    bool usingShared=!local->repairBusy.test_and_set(std::memory_order_acquire);
    Decoder* probe=nullptr;
    if(usingShared) {
        if(!local->repairProbe) {
            void* mem=malloc(sizeof(Decoder));
            if(mem) local->repairProbe=new (mem) Decoder(layout, nullptr, decoder->words);
        }
        probe=local->repairProbe;
    } else {
        void* mem=malloc(sizeof(Decoder));
        if(mem) { probe=new (mem) Decoder(layout, nullptr, decoder->words); ownBuf=true; }
    }
    if(!probe) {
        if(usingShared) local->repairBusy.clear(std::memory_order_release);
        return nullptr;
    }
    probe->clear(layout);
    Results res;
    auto isFullParse=[&](const Candidate& cand, const char* input, int len) {
        if(cand.consumed!=len) return false;
        static const char kT9[27]="22233344455566677778889999";
        int p=0;
        for(const char* s=cand.spelling; *s; ++s) {
            if(*s=='\'') continue;
            if(p>=len) return false;
            if(digits) {
                if(*s<'a' || *s>'z' || kT9[*s-'a']!=input[p]) return false;
            } else if(*s!=input[p]) return false;
            p++;
        }
        return p==len;
    };

    int rawScore=-1000000;
    bool rawFull=false;
    if(probe->sync(layout, base, "", 0)) {
        probe->suggest(res,false);
        if(res.count>0) {
            rawScore=res.items[0].score;
            rawFull=isFullParse(res.items[0], base, size);
        }
    }

    int bestScore=-1000000;
    Candidate best={};
    bool found=false;
    for(int c=0;c<candCount;c++) {
        int len=int(strlen(cands[c]));
        if(!probe->sync(layout, cands[c], "", 0, 0, !digits)) continue;
        probe->suggest(res,false);
        if(res.count==0 || !isFullParse(res.items[0], cands[c], len)) continue;
        int adjusted=res.items[0].score - candPenalty[c];
        // A full parse is possible even after two wrong keys. Admit a
        // close spatial runner-up; only the background grammar may promote it.
        bool closePair=size>=7 && (candPenalty[c]==adjacentSlipCost ||
                                   (digits && candPenalty[c]==keypadSwapCost));
        bool beats=!rawFull || adjusted>rawScore+(closePair?-24:20);
        if(beats && adjusted > bestScore) {
            bestScore=adjusted;
            best=res.items[0];
            found=true;
        }
    }
    if(ownBuf) { probe->~Decoder(); free(probe); }
    if(usingShared) local->repairBusy.clear(std::memory_order_release);
    if(!found) return nullptr;
    auto list=env->NewObjectArray(2,strings,nullptr);
    if(!list || !putText<145>(env,list,0,best.text) || !putText<98>(env,list,1,best.spelling)) return nullptr;
    return list;
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_org_qingyan_ink_Session_predict(JNIEnv* env,jclass,jlong handle,jstring tail) {
    if(!handle || !tail || !strings) return nullptr;
    auto* local=reinterpret_cast<Local*>(handle);
    if(!local->gram.model()) return nullptr;
    jsize len=env->GetStringLength(tail);
    if(len<=0) return nullptr;
    jchar buf[16];
    int start=len>16 ? len-16 : 0;
    int take=len-start;
    env->GetStringRegion(tail,start,take,buf);
    if(env->ExceptionCheck()) return nullptr;
    uint16_t han[4];
    int n=0;
    for(int i=take-1;i>=0 && n<4;i--) {
        if(buf[i]<0x4e00 || buf[i]>0x9fff) break;
        han[n++]=buf[i];
    }
    if(!n) return nullptr;
    for(int i=0;i<n/2;i++) { uint16_t tmp=han[i]; han[i]=han[n-1-i]; han[n-1-i]=tmp; }
    uint16_t out[8][3];
    uint8_t outLen[8];
    int count=local->gram.predict(han,n,out,outLen,8,triples,sizeof(triples)/sizeof(triples[0]));
    if(count<=0) return nullptr;
    auto list=env->NewObjectArray(count,strings,nullptr);
    if(!list) return nullptr;
    for(int i=0;i<count;i++) {
        jchar w[3]={out[i][0],out[i][1],out[i][2]};
        if(!put(env,list,i,w,outLen[i])) return nullptr;
    }
    return list;
}

#include "neural.h"
extern "C" JNIEXPORT jfloat JNICALL
Java_org_qingyan_ink_SentenceRanker_difference(JNIEnv* env,jclass,jobject weights,jintArray tokens,jboolean follow) {
    if(!tokens || !weights || env->GetDirectBufferCapacity(weights)!=NextChar::bytes) return 0;
    auto base=env->GetDirectBufferAddress(weights);
    int n=env->GetArrayLength(tokens);
    if(!base || (reinterpret_cast<uintptr_t>(base)&3) || n<3 || n>9) return 0;
    jint ids[9];
    env->GetIntArrayRegion(tokens,0,n,ids);
    return follow ? NextChar(base).pairDelta(ids,n) : NextChar(base).delta(ids,n);
}

extern "C" JNIEXPORT jint JNICALL
Java_org_qingyan_ink_SentenceRanker_best(JNIEnv* env,jclass,jobject weights,jintArray prefix,jintArray tokens,
                                 jintArray decScores,jint count,jint seqLen,jfloat lambda,jobject windows,jobject scratch) {
    if(!weights || !tokens || !decScores || env->GetDirectBufferCapacity(weights)!=NextChar::bytes) return 0;
    auto base=env->GetDirectBufferAddress(weights);
    if(!base || (reinterpret_cast<uintptr_t>(base)&3)) return 0;
    if(count<2 || count>8 || seqLen<1 || seqLen>48) return 0;
    int prefixLen=prefix ? env->GetArrayLength(prefix) : 0;
    if(prefixLen<0 || prefixLen>4) return 0;
    if(env->GetArrayLength(tokens)<count*seqLen || env->GetArrayLength(decScores)<count) return 0;
    jint pre[4]={};
    if(prefixLen) env->GetIntArrayRegion(prefix,0,prefixLen,pre);
    jint flat[8*48];
    jint scores[8];
    env->GetIntArrayRegion(tokens,0,count*seqLen,flat);
    env->GetIntArrayRegion(decScores,0,count,scores);
    auto cache=windows && env->GetDirectBufferCapacity(windows)==NextChar::cacheBytes ?
        static_cast<unsigned char*>(env->GetDirectBufferAddress(windows)) : nullptr;
    void* work=nullptr;
    if(scratch && env->GetDirectBufferCapacity(scratch)>=NextChar::scratchBytes) {
        void* p=env->GetDirectBufferAddress(scratch);
        if(p && (reinterpret_cast<uintptr_t>(p)&3)==0) work=p;
    }
    int second=-1;
    float lead=0;
    int best=NextChar(base).rerank(prefixLen?pre:nullptr,prefixLen,flat,scores,count,seqLen,lambda,28,cache,&second,work,&lead);
    // Two four-bit indices, then a flag for a lead below one fused score unit.
    return best | ((second+1)<<4) | (best>0 && lead<1.f ? 256 : 0);
}
