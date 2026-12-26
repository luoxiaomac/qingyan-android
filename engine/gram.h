// SPDX-License-Identifier: LicenseRef-MITNC-1.0
#pragma once
#include "lexicon.h"
#include <fcntl.h>
#include <string.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <unistd.h>

namespace ink {
// Read-only Rime::Grammar/1.0 file adapter for QYD's basic Han repertoire.
// The decoder owns no mapping. A session keeps the file alive across searches.
class Gram {
    void* mapping=MAP_FAILED;
    size_t bytes=0;
    const uint32_t* table=nullptr;
    uint32_t count=0;
    static constexpr uint32_t leaf=0x80000000u;
    static constexpr uint32_t absent=0xffffffffu;
    static uint16_t han(const Word& w,int i) {
        auto p=reinterpret_cast<const unsigned char*>(w.text)+i*3;
        return ((p[0]&15)<<12) | ((p[1]&63)<<6) | (p[2]&63);
    }
    static History extend(void*,History prior,const Word& w) {
        // Both layouts retain four Han across word boundaries. The upper
        // bits carry the most recent word width, outside the 60-bit tail.
        for(int i=w.count>4 ? w.count-4 : 0;i<w.count;++i)
            prior=(prior<<15)|(han(w,i)-0x4dffu);
        return (prior&0x0fffffffffffffffULL) | (History(w.count<4?w.count:4)<<60);
    }
    // A branch stores a relative XOR offset in either bytes or blocks of 256.
    uint32_t base(uint32_t node) const {
        uint32_t unit=table[node];
        uint32_t offset=unit>>10;
        if(unit&512u) offset*=256;
        return node^offset;
    }
    uint32_t step(uint32_t node,uint32_t key) const {
        if(node>=count) return absent;
        uint32_t next=base(node)^key;
        if(next>=count || (table[next]&(leaf|255u))!=key) return absent;
        return next;
    }
    uint32_t follow(uint32_t node,uint16_t ch) const {
        uint32_t high=64+(ch>>8), low=ch&255;
        if(!low) return step(step(node,225),high);
        return step(step(node,high),low);
    }
    // Keep common left contexts hot across a fan-out of keypad alternatives.
    // Different histories can share one or more suffixes. Stored per thread
    // so foreground and background decoders can share one read-only Gram
    // without locking or data races, and auto-cleared if a Gram is reloaded.
    struct Prefix {
        History key;
        uint32_t node;
    };
    struct Tail {
        History prior;
        uint32_t nodes[4];
        unsigned mask;
    };
    struct Scratch {
        const uint32_t* owner;
        Prefix cache[512];
        Tail tails[256];
    };
    Scratch& scratch() const {
        thread_local Scratch local{};
        if(local.owner!=table) {
            memset(&local,0,sizeof(local));
            local.owner=table;
        }
        return local;
    }
    Prefix& find(Scratch& s,History key,int length) const {
        auto &item=s.cache[(key*0x9e3779b97f4a7c15ULL)>>55];
        if(item.key!=key) {
            uint32_t node=0;
            while(length && node!=absent) node=follow(node,0x4dffu+((key>>(15*--length))&32767));
            item={key,node};
        }
        return item;
    }
    // For one prior, locate every live suffix once across the entire fan-out.
    const Tail& suffixes(History prior) const {
        Scratch& s=scratch();
        auto &t=s.tails[(prior*0x9e3779b97f4a7c15ULL)>>56];
        if(t.prior!=prior) {
            t.prior=prior;
            t.mask=0;
            for(int left=1;left<=4 && (prior>>(15*(left-1)));++left) {
                History key=prior&((History(1)<<(15*left))-1);
                uint32_t node=find(s,key,left).node;
                if(node==absent) continue;
                t.mask|=1u<<left;
                t.nodes[left-1]=node;
            }
        }
        return t;
    }
    int weight(uint32_t node,int penalty) const {
        if(node==absent || !(table[node]&256u)) return 0;
        uint32_t at=base(node);
        if(at>=count || !(table[at]&leaf)) return 0;
        uint32_t raw=table[at]&~leaf;
        if(raw<=uint32_t(penalty)) return 0;
        // Convert natural-log scores to the QYD log-v1 scale (5.5 units
        // per nat). Clamp malformed and extreme hits before multiplication.
        uint32_t lift=raw-penalty;
        return lift>=145000 ? 80 : int((lift*11+10000)/20000);
    }
    struct Evidence {
        int strongest=0;
        unsigned starts=0, ends=0;
        template<bool digits> void add(int left,int right,int lift) {
            if(!lift) return;
            if(digits) {
                // Isolated short matches can be much more common than the
                // surrounding phrase. Limit how much they can decide alone.
                const int size=left+right;
                if(size==2 && lift>22) lift=22;
                if(size==3 && lift>40) lift=40;
                starts|=1u<<left;
                ends|=1u<<right;
            }
            if(lift>strongest) strongest=lift;
        }
        int keypad(int characters) const {
            if(!strongest) return 0;
            // Count distinct start and end points, not every overlapping
            // n-gram. A lone long hit with no shorter support is less reliable.
            const int widths=__builtin_popcount(starts)+__builtin_popcount(ends);
            int lift=strongest;
            if(widths==2 && __builtin_ctz(starts)+__builtin_ctz(ends)>=4)
                lift=lift*3/5;
            const int support=widths>=4 ? 16 : widths==3 ? 8 : 0;
            // Prefer evidence reaching the actual end of the new word over
            // a match that explains only its prefix. Single-character lookups
            // have no incomplete prefix.
            const bool complete=characters>1 && characters<=5 && (ends&(1u<<characters));
            return (lift*4+2)/5+support+(complete?7:0);
        }
    };
    template<bool digits> int join(History prior,const Word& w,bool final=false) {
        if(!prior) return 0;
        prior&=0x0fffffffffffffffULL;
        int rear=0;
        if(final) {
            if(w.count>5) return 0;
            uint32_t node=0;
            for(int j=0;j<w.count && node!=absent;++j) node=follow(node,han(w,j));
            rear=weight(step(node,'$'),140000);
            if(digits) rear=(rear*4+2)/5;
            if(!rear) return 0;
        }
        Evidence hits;
        const uint16_t first=han(w,0);
        const auto& t=suffixes(prior);
        for(unsigned bits=t.mask;bits;bits&=bits-1) {
            int left=__builtin_ctz(bits);
            uint32_t node=follow(t.nodes[left-1],first);
            hits.add<digits>(left,1,weight(node,80000));
            for(int j=1;j<w.count && left+j<6 && node!=absent;j++) {
                node=follow(node,han(w,j));
                hits.add<digits>(left,j+1,weight(node,80000));
            }
        }
        const int best=digits ? hits.keypad(w.count) : hits.strongest;
        if(final) return rear>best ? rear-best : 0;
        // Charge for each additional split. Recombining common single
        // characters should need evidence stronger than a whole word.
        // Short histories and single-character continuations have fewer
        // ways to show agreement. Reduce the split cost only on a real hit.
        if(digits && best && (w.count==1 || !(prior>>30))) return best-26;
        return best-(digits ? 30 : 17);
    }
    template<bool digits, bool final> static int score(void* data, History h, const Word& w) {
        return static_cast<Gram*>(data)->join<digits>(h,w,final);
    }
    // Regular phrase evidence, not a sentence-start probability. LTS
    // has no ^ branch. Apply once, before pruning the first keypad word.
    static int initial(void* data,const Word& w) {
        auto g=static_cast<Gram*>(data);
        if(w.count<2 || w.count>4) return 0;
        uint32_t node=0;
        for(int i=0;i<w.count && node!=absent;i++) node=g->follow(node,han(w,i));
        return g->weight(node,80000)/3;
    }
    // 64 strongest + 16 widths + 7 complete - 26 minimum split cost.
    LanguageModel keypad{this,extend,score<true,false>,score<true,true>,nullptr,61,initial};
    LanguageModel adapter{this,extend,score<false,false>,score<false,true>,&keypad,63};
public:
    Gram()=default;
    Gram(const Gram&)=delete;
    Gram& operator=(const Gram&)=delete;
    ~Gram() { if(mapping!=MAP_FAILED) munmap(mapping,bytes); }
    const LanguageModel* model() const { return table ? &adapter : nullptr; }
    // Fast, allocation-free next-word association from the Rime::Grammar/1.0 trie.
    // Enumerates 2-3 char Han continuations that are also valid independent words at root.
    int predict(const uint16_t* tail,int tailLen,uint16_t out[][3],uint8_t outLen[],int maxOut,
                const uint16_t (*terms)[3],int termCount) const {
        if(!table || !tail || tailLen<=0 || maxOut<=0) return 0;
        if(maxOut>8) maxOut=8;
        auto isJunkStart=[](uint16_t c) {
            switch(c) {
                case 0x7684: case 0x4E86: case 0x7740: case 0x8FC7: case 0x5730: case 0x5F97:
                case 0x4E0E: case 0x548C: case 0x6216: case 0x53CA: case 0x628A: case 0x88AB:
                case 0x5728: case 0x5411: case 0x5BF9: case 0x4ECE: case 0x4E4B: case 0x662F:
                case 0x4E5F: case 0x90FD: case 0x5C31: case 0x800C: case 0x4F46: case 0x5374:
                    return true;
                default: return false;
            }
        };
        auto isJunkEnd=[](uint16_t c) {
            switch(c) {
                case 0x7684: case 0x5730: case 0x5F97: case 0x4E0E: case 0x548C: case 0x6216:
                case 0x53CA: case 0x628A: case 0x88AB: case 0x5728: case 0x5411: case 0x5BF9:
                case 0x4ECE: case 0x4E4B: case 0x4E00: case 0x4E2A:
                    return true;
                default: return false;
            }
        };
        struct Cand { uint16_t ch[3]; uint8_t len; int score; };
        Cand best[8];
        int found=0;
        auto offer=[&](uint16_t c0,uint16_t c1,uint16_t c2,uint8_t len,int sc) {
            // Skip exact repetition of tail
            if(len<=tailLen) {
                bool dup=true;
                for(int i=0;i<len;i++) if(tail[tailLen-len+i]!=(i==0?c0:i==1?c1:c2)) { dup=false; break; }
                if(dup) return;
            }
            for(int i=0;i<found;i++) {
                if(best[i].len==len && best[i].ch[0]==c0 && best[i].ch[1]==c1 && (len<3 || best[i].ch[2]==c2)) {
                    if(sc>best[i].score) best[i].score=sc;
                    return;
                }
            }
            if(found<maxOut) {
                best[found++]={{c0,c1,c2},len,sc};
            } else {
                int low=0;
                for(int i=1;i<found;i++) if(best[i].score<best[low].score) low=i;
                if(sc>best[low].score) best[low]={{c0,c1,c2},len,sc};
            }
        };
        struct Child { uint16_t ch; uint32_t node; int score; };
        auto enumChildren=[&](uint32_t parent,Child* dst,int cap,bool filterStart) -> int {
            int n=0;
            uint32_t zeroMid=step(parent,225);
            for(uint32_t h=0x4E;h<=0x9F;h++) {
                uint32_t key=64+h;
                if(zeroMid!=absent) {
                    uint32_t leafNode=step(zeroMid,key);
                    if(leafNode!=absent) {
                        uint16_t ch=uint16_t(h<<8);
                        int w=weight(leafNode,80000);
                        if(w>0 && (!filterStart || !isJunkStart(ch))) {
                            if(n<cap) dst[n++]={ch,leafNode,w};
                            else {
                                int low=0;
                                for(int i=1;i<n;i++) if(dst[i].score<dst[low].score) low=i;
                                if(w>dst[low].score) dst[low]={ch,leafNode,w};
                            }
                        }
                    }
                }
                uint32_t mid=step(parent,key);
                if(mid==absent) continue;
                for(uint32_t lo=1;lo<=255;lo++) {
                    uint32_t leafNode=step(mid,lo);
                    if(leafNode==absent) continue;
                    uint16_t ch=uint16_t((h<<8)|lo);
                    if(filterStart && isJunkStart(ch)) continue;
                    int w=weight(leafNode,80000);
                    if(w<=0) continue;
                    if(n<cap) dst[n++]={ch,leafNode,w};
                    else {
                        int low=0;
                        for(int i=1;i<n;i++) if(dst[i].score<dst[low].score) low=i;
                        if(w>dst[low].score) dst[low]={ch,leafNode,w};
                    }
                }
            }
            // Sort descending by score
            for(int i=1;i<n;i++) {
                Child cur=dst[i]; int j=i-1;
                while(j>=0 && dst[j].score<cur.score) { dst[j+1]=dst[j]; j--; }
                dst[j+1]=cur;
            }
            return n;
        };

        // A high n-gram score alone can describe a cut through two words.
        // Only extend to reviewed three-character terms with contextual evidence.
        Cand triple{};
        int maxLeft=tailLen<2 ? tailLen : 2;
        for(int left=maxLeft;left>=1;left--) {
            uint32_t pnode=0;
            for(int i=tailLen-left;i<tailLen && pnode!=absent;i++) pnode=follow(pnode,tail[i]);
            if(pnode==absent) continue;
            int ctxBonus=left==2 ? 14 : 0;
            Child c1s[8];
            int n1=enumChildren(pnode,c1s,8,true);
            for(int i=0;i<n1;i++) {
                uint32_t r1=follow(0,c1s[i].ch);
                if(r1==absent) continue;
                uint16_t a=c1s[i].ch;
                int lo=0,hi=termCount;
                while(lo<hi) {
                    int mid=(lo+hi)/2;
                    if(terms[mid][0]<a) lo=mid+1; else hi=mid;
                }
                for(int k=lo;left==maxLeft && k<termCount && terms[k][0]==a;k++) {
                    uint16_t b=terms[k][1],c=terms[k][2];
                    if(isJunkEnd(c) || (tailLen>=3 && tail[tailLen-3]==a &&
                            tail[tailLen-2]==b && tail[tailLen-1]==c)) continue;
                    int linked=weight(follow(follow(c1s[i].node,b),c),80000);
                    if(linked<18) continue;
                    int standalone=weight(follow(follow(r1,b),c),80000);
                    if(standalone<18) continue;
                    // Require overlapping contexts to agree. Five-gram hits alone
                    // often saturate and produce arbitrary, unrelated continuations.
                    int shorter=left==2 ? weight(follow(follow(follow(follow(0,tail[tailLen-1]),a),b),c),80000) : linked;
                    int middle=weight(follow(c1s[i].node,b),80000);
                    if(shorter<18 || middle<18) continue;
                    int score=(linked+shorter+middle)/3+ctxBonus+standalone/3;
                    if(score>triple.score) triple={{a,b,c},3,score};
                }
                Child c2s[6];
                int n2=enumChildren(c1s[i].node,c2s,6,false);
                for(int j=0;j<n2;j++) {
                    uint16_t b=c2s[j].ch;
                    if(isJunkEnd(b)) continue;
                    int rootW=weight(follow(r1,b),80000);
                    if(rootW>=18) offer(a,b,0,2,c2s[j].score+ctxBonus+(rootW/3));
                }
            }
            if(found>=maxOut) break;
        }
        // Sort final results descending
        for(int i=1;i<found;i++) {
            Cand cur=best[i]; int j=i-1;
            while(j>=0 && best[j].score<cur.score) { best[j+1]=best[j]; j--; }
            best[j+1]=cur;
        }
        // At most one verified triple. Preserve the original first suggestion.
        if(triple.score && (found<maxOut || (found>1 && triple.score>best[found-1].score))) {
            if(found<maxOut) ++found;
            int at=found-1;
            while(at>1 && triple.score>best[at-1].score) { best[at]=best[at-1]; --at; }
            best[at]=triple;
        }
        for(int i=0;i<found;i++) {
            out[i][0]=best[i].ch[0];
            out[i][1]=best[i].ch[1];
            out[i][2]=best[i].ch[2];
            outLen[i]=best[i].len;
        }
        return found;
    }
    bool load(const char* path) {
        if(!path || table) return false;
        int fd=open(path,O_RDONLY|O_CLOEXEC);
        if(fd<0) return false;
        struct stat meta{};
        if(!fstat(fd,&meta) && S_ISREG(meta.st_mode) && meta.st_size>=44+1024 &&
                meta.st_size<=512*1024*1024) {
            bytes=static_cast<size_t>(meta.st_size);
            mapping=mmap(nullptr,bytes,PROT_READ,MAP_PRIVATE,fd,0);
        }
        close(fd);
        if(mapping==MAP_FAILED) return false;
#if defined(__ANDROID__) && defined(MADV_RANDOM)
        // Advisory only. Sparse trie lookups don't require sequential readahead.
        (void)madvise(mapping,bytes,MADV_RANDOM);
#endif
        auto head=static_cast<const uint32_t*>(mapping);
        constexpr char magic[]="Rime::Grammar/1.0";
        // Bytes 32..35 are reserved for the source checksum. Offset at 40
        // is relative to its own address, never an absolute mapped pointer.
        uint64_t start=40ULL+head[10];
        uint32_t units=head[9];
        if(!memcmp(mapping,magic,sizeof(magic)) && start>=44 && !(start%4) &&
                units>=256 && !(units%256) && start+4ULL*units==bytes) {
            auto data=head+(start/4);
            if(!(data[0]&(leaf|511u)) && (data[0]>>10)) {
                table=data;
                count=units;
                if(base(0)<count) return true;
                table=nullptr;
            }
        }
        munmap(mapping,bytes);
        mapping=MAP_FAILED;
        return false;
    }
};
}
