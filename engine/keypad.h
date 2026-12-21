// SPDX-License-Identifier: LicenseRef-MITNC-1.0
#pragma once
#include <stdint.h>
#include <stdlib.h>
#include <string.h>

namespace ink {
// Full readings use the ordinary digit trie. Only index the cheap, useful
// transitions from a fully spelled prefix to a run of initials. No expansion
// of the input into letter strings at keystroke time.
class KeypadShortcuts {
    struct Item { uint32_t code,word; };
    static constexpr unsigned bins=16384;
    Item* items=nullptr;
    uint32_t* starts=nullptr;
    uint32_t wordLimit=0;
    static unsigned bucket(uint32_t code) { return (code*2654435761u)>>18; }
    template<class Emit> static void enumerate(const char* py,int n,Emit emit) {
        if(n<2 || n>8) return;
        unsigned compressed[8],initial[8],shift[8];
        constexpr char digits[]="22233344455566677778889999";
        for(int i=0;i<n;i++) {
            unsigned code=0,len=0;
            initial[i]=digits[*py-'a']-'2';
            while(*py && *py!=39) {
                code=(code<<3)|(digits[*py++-'a']-'2');
                len+=3;
            }
            compressed[i]=code;
            shift[i]=len;
            if(*py) ++py;
        }
        unsigned bits=0,front=1;
        for(int split=0;split<n;split++) {
            if(bits+3*(n-split)>30) break;
            if(!split || shift[split-1]>3) {
                uint32_t code=front;
                for(int i=split;i<n;i++) code=(code<<3)|initial[i];
                if(bits+3*(n-split)>=9) emit(code);
            }
            front=(front<<shift[split])|compressed[split];
            bits+=shift[split];
        }
    }
public:
    bool complete() const { return starts && (items || !starts[bins]); }
    template<class Writer> bool save(Writer& out) const {
        return out.send(starts,(bins+1)*sizeof(uint32_t)) &&
               out.send(items,starts[bins]*sizeof(Item));
    }
    bool attach(void* data,size_t size,uint32_t limit) {
        constexpr size_t header=(bins+1)*sizeof(uint32_t);
        auto offsets=static_cast<uint32_t*>(data);
        if(size<header || (size-header)%sizeof(Item) || offsets[0]!=0 ||
           offsets[bins]!=(size-header)/sizeof(Item)) return false;
        for(unsigned i=0;i<bins;i++) if(offsets[i]>offsets[i+1]) return false;
        starts=offsets;
        items=reinterpret_cast<Item*>(offsets+bins+1);
        wordLimit=limit;
        return true;
    }
    void release() { free(items);free(starts);items=nullptr;starts=nullptr;wordLimit=0; }
    template<class Row> void build(unsigned count,Row row) {
        wordLimit=count;
        starts=static_cast<uint32_t*>(calloc(bins+1,sizeof(uint32_t)));
        if(!starts) return;
        for(unsigned i=0;i<count;i++) {
            auto r=row(i);
            enumerate(r.py,r.n,[&](unsigned code){ ++starts[bucket(code)+1]; });
        }
        for(unsigned i=1;i<=bins;i++) starts[i]+=starts[i-1];
        if(starts[bins]==0) return;
        items=static_cast<Item*>(malloc(sizeof(Item)*starts[bins]));
        if(!items) return;
        // Fill backwards using the end offsets as write cursors. The new
        // offsets are starts shifted right by one slot; restore the sentinel.
        uint32_t total=starts[bins];
        for(unsigned i=count;i--;) {
            auto r=row(i);
            enumerate(r.py,r.n,[&](unsigned code){ items[--starts[bucket(code)+1]]={code,i}; });
        }
        memmove(starts,starts+1,bins*sizeof(uint32_t));
        starts[bins]=total;
    }
    template<class Emit> void match(const char* digits,int length,Emit emit) const {
        if(!items || length<3 || length>10) return;
        uint32_t code=1;
        for(int i=0;i<length;i++) {
            if(digits[i]<'2'||digits[i]>'9') return;
            code=(code<<3)|(digits[i]-'2');
        }
        unsigned b=bucket(code);
        for(unsigned i=starts[b],end=starts[b+1];i<end && i-starts[b]<4096;i++)
            if(items[i].code==code && items[i].word<wordLimit) emit(items[i].word);
    }
};
}
