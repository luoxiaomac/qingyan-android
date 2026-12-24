// SPDX-License-Identifier: LicenseRef-MITNC-1.0
#pragma once
#include "syllables.h"

namespace ink {
struct Word;
class Dictionary;
Dictionary& builtin();
enum class Layout { Letters, Digits };
constexpr int kChoices = 16;
struct Candidate {
    char text[3*kLimit+1];
    char spelling[2*kLimit+1];
    int consumed;
    int score;
};
struct Results { int count; Candidate items[kChoices]; };

// A scoring state summarizes all history relevant to the next transition.
// States are independent of candidate ranks. No context is read from the host.
using History = uint64_t;
struct LanguageModel {
    void* data;
    History (*advance)(void*,History,const Word&);
    int (*score)(void*,History,const Word&);
    int (*ending)(void*,History,const Word&)=nullptr;
    const LanguageModel* keypad=nullptr;
    // Negative means an arbitrary model with no proven upper bound.
    int maxGain=-1;
    int (*initial)(void*,const Word&)=nullptr;
};

class Decoder {
public:
    explicit Decoder(Layout l=Layout::Letters, const LanguageModel* m=nullptr,
                     const Dictionary& source=builtin()): words(source),primary(m),model(m) { clear(l); }
    const Dictionary& words;
    void clear(Layout l);
    bool push(char key);
    bool pop();
    bool sync(Layout l,const char* s,const char* reading="",History seed=0);
    int syllables(const char** dest, int capacity,bool segmentOnly=false) const;
    void suggest(Results& output) const;
    // Offset counts dictionary hits, not screen slots. A negative next means end.
    int segments(Results& output,int offset,const char* sound=nullptr) const;
    const char* code() const { return keys; }
private:
    static constexpr int normalBeam=20, beam=36, histories=8, repairSlot=beam+histories, mixedBeam=32;
    static_assert(repairSlot<=64,"rank masks use one bit per source");
    struct Path { int score; unsigned word; int prev,rank; History context=0; uint64_t fingerprint=0; unsigned char mixed=0, predMixed=0; };
    struct Frame {
        unsigned suffix[48];
        unsigned node(int span) const { return span>0 && span<=48 ? suffix[span-1] : 0; }
        int count, limit=normalBeam;
        Path paths[repairSlot+1];
        History states[histories];
        int active;
        mutable int lowest=-1;
        int floor() const;
        bool carried;
        int mixedCount=0;
        Path mixed[mixedBeam];
        void insert(Path p);
        void insertMixed(Path p);
        void retain(History state,Path p);
    };
    struct Sources {
        int end;
        int rank[repairSlot],same[repairSlot];
        uint64_t penalized=0,joins=0;
        Sources(const Frame& prefix,bool contextual);
    };
    int fallbackAt=-1, fallbackCount=0;
    Path fallback[beam];
    SyllableGraph graph;
    Frame frames[kLimit+1];
    const LanguageModel* const primary;
    const LanguageModel* model;
    Layout layout;
    int length,locked;
    char lock[kLimit+1];
    bool ends[kLimit];
    bool matches(int start,const Word& w) const;
    char keys[kLimit+1];
    void emit(Path p, Results& out) const;
    void repairs(Frame& out) const;
    void abbreviate(Frame& out) const;
    void extend(Frame& dst,int start,unsigned id,const Word& word,const Sources& src);
    void mix(Frame& frame);
    bool matchMixed(int start,int end,const Word& word,int& abbrevSyllables,bool& digraph) const;
};
}
