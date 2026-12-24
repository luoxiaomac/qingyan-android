// SPDX-License-Identifier: LicenseRef-MITNC-1.0
#pragma once
#include <stdint.h>

namespace ink {
constexpr int kLimit=128;
// Incremental syllable DAG. Each set bit denotes a complete, allowed span.
// The corresponding IDs are shared by the two indexes and resolved lazily
// from the span's trie node, rather than expanding phoneme combinations.
class SyllableGraph {
    uint8_t endings[kLimit+1];
    uint8_t abbrev[kLimit+1];
public:
    void begin(int end) { endings[end]=0; abbrev[end]=0; }
    void connect(int start,int end) {
        if(end>start && end-start<=6) endings[end]|=1u<<(end-start-1);
    }
    void connectAbbrev(int start,int end) {
        if(end>start && end-start<=2) abbrev[end]|=1u<<(end-start-1);
    }
    bool has(int start,int end) const {
        return end>start && end-start<=6 && (endings[end] & (1u<<(end-start-1)));
    }
    bool hasAbbrev(int start,int end) const {
        return end>start && end-start<=2 && (abbrev[end] & (1u<<(end-start-1)));
    }
    bool fullCover(int n) const {
        bool ok[kLimit+1]{};
        ok[0]=true;
        for(int i=0;i<n;i++) if(ok[i])
            for(int len=1;len<=6 && i+len<=n;len++)
                if(has(i,i+len)) ok[i+len]=true;
        return n>0 && ok[n];
    }
    // A one-key reading and at least one longer syllable end here.
    bool ambiguousSingle(int end) const {
        return (endings[end]&1u) && endings[end]>1;
    }
    // Compute legal cuts backwards. Explicit separators consume a key but
    // cannot become the first key of the next segment.
    void cuts(const char* keys,int n,const unsigned* unfinished,bool* ok) const {
        ok[n]=true;
        for(int i=n-1;i>=0;i--) {
            // The final syllable or phrase may still be incomplete.
            ok[i]=(n-i<=48 && unfinished[n-i-1]) || (keys[i]==39 && ok[i+1]);
            for(int j=i+1;!ok[i] && j<=n && j<=i+6;j++)
                ok[i]=ok[j] && has(i,j);
        }
    }
};
}
