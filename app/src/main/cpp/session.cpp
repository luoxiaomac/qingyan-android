// SPDX-License-Identifier: LicenseRef-MITNC-1.0
#include <jni.h>
#include <atomic>
#include <new>
#include <stdlib.h>
#include "decoder.h"
#include "lexicon.h"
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

extern "C" JNIEXPORT jobjectArray JNICALL
Java_org_qingyan_ink_Session_decode(JNIEnv* env, jclass, jlong handle, jboolean digits, jstring raw, jstring pinned,
                                    jboolean contextual, jlong seed, jintArray scores, jint fuzzy) {
    auto* session = contextual && handle ? reinterpret_cast<Local*>(handle)->background : get(handle);
    if (!session || !raw || !session->words.ready()) return nullptr;
    const char* code = env->GetStringUTFChars(raw, nullptr);
    if (!code) return nullptr;
    const char* reading = pinned ? env->GetStringUTFChars(pinned, nullptr) : "";
    bool ok = reading && session->sync(digits ? Layout::Digits : Layout::Letters, code, reading, static_cast<History>(seed), static_cast<unsigned>(fuzzy));
    if (pinned && reading) env->ReleaseStringUTFChars(pinned, reading);
    env->ReleaseStringUTFChars(raw, code);
    if (!ok) return nullptr;
    Results output;
    session->suggest(output);
    if (scores && env->GetArrayLength(scores) >= output.count) {
        jint values[kChoices];
        for (int i = 0; i < output.count; ++i) values[i] = output.items[i].score;
        env->SetIntArrayRegion(scores, 0, output.count, values);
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
    unsigned rawNode=0;
    for(int i=0;i<size;i++) { rawNode=trie.step(rawNode,char(keys[i])); if(!rawNode) break; }
    bool rawExact=rawNode && trie.nodes[rawNode].exact>0;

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
        probe->suggest(res);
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
        if(!probe->sync(layout, cands[c], "", 0)) continue;
        probe->suggest(res);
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
                                 jintArray decScores,jint count,jint seqLen,jfloat lambda,jobject windows) {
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
    return NextChar(base).rerank(prefixLen?pre:nullptr,prefixLen,flat,scores,count,seqLen,lambda,28,cache);
}
