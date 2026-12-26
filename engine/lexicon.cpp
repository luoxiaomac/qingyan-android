// SPDX-License-Identifier: LicenseRef-MITNC-1.0
#include "lexicon.h"
#include "keypad.h"
#include <fcntl.h>
#include <stdlib.h>
#include <algorithm>
#include <new>
#include <string.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <unistd.h>

namespace ink {
struct Record {
    uint32_t text, reading, first;
    uint8_t weight;
    int8_t bias;
    uint8_t categories, count;
};
struct Slice { uint32_t start, count; };
struct Header { char magic[4]; uint32_t version, bytes, checksum; Slice slices[10]; };
static_assert(sizeof(Header)==96 && sizeof(Record)==16 && sizeof(Arc)==8 && sizeof(Node)==20);
struct Image {
    void* cache;
    size_t cacheSize;
    void* base;
    size_t length;
    unsigned count;
    const Record* records;
    const uint32_t* sounds;
    const uint16_t* ids;
    Trie tries[2];
    bool ordered[2]={true,true};
    uint32_t offsets[26*26+1];
    InitialMatch* phrases;
    uint32_t mixedTotal=0;
    MixedEntry* mixedRows;
    uint32_t charTop[26][64];
    uint8_t charTopN[26];
    uint32_t digraphTop[3][64];
    uint8_t digraphTopN[3];
    KeypadShortcuts shortcuts;
    int group(const Record& r) const {
        const char* py=pool+r.reading;
        return 26*(py[0]-'a')+(strchr(py,39)[1]-'a');
    }
    void indexPhrases() {
        // Two passes at open time, without rebuilding or modifying the QYD file.
        // Preserve insertion order, avoid scanning the dictionary per keystroke.
        for(unsigned i=0;i<count;++i) if(records[i].count>1) ++offsets[group(records[i])+1];
        for(int i=1;i<=676;++i) offsets[i]+=offsets[i-1];
        if(!offsets[676]) return;
        phrases=static_cast<InitialMatch*>(malloc(sizeof(InitialMatch)*offsets[676]));
        if(!phrases) return;
        uint32_t next[676];
        memcpy(next,offsets,sizeof(next));
        for(unsigned i=0;i<count;++i) {
            const Record& r=records[i];
            if(r.count<2) continue;
            const char* py=pool+r.reading;
            phrases[next[group(r)]++]={i,r.count,uint8_t(strlen(py)+1-r.count),py[1]};
        }
    }
    void indexMixed() {
        memset(charTopN,0,sizeof(charTopN));
        memset(digraphTopN,0,sizeof(digraphTopN));
        unsigned total=0;
        for(unsigned i=0;i<count;++i) {
            const Record& r=records[i];
            if(r.count>=2 && r.count<=6) ++total;
        }
        mixedRows=total ? static_cast<MixedEntry*>(malloc(sizeof(MixedEntry)*total)) : nullptr;
        mixedTotal=mixedRows ? total : 0;
        struct Rank { uint32_t id; int weight; };
        Rank chars[26][64]{};
        Rank graphs[3][64]{};
        auto consider=[&](Rank* slot,uint8_t& n,uint32_t id,int weight) {
            int at=n;
            if(at==64 && weight<=slot[63].weight) return;
            if(at<64) ++n; else at=63;
            while(at && slot[at-1].weight<weight) { slot[at]=slot[at-1]; --at; }
            slot[at]={id,weight};
        };
        unsigned next=0;
        for(unsigned i=0;i<count;++i) {
            const Record& r=records[i];
            const char* py=pool+r.reading;
            if(py[0]<'a' || py[0]>'z') continue;
            if(r.count>=2 && r.count<=6 && mixedRows) {
                MixedEntry& row=mixedRows[next++];
                row.id=i;
                row.chars=r.count;
                memset(row.signature,0,sizeof(row.signature));
                const char* p=py;
                for(int s=0;s<r.count && *p;++s) {
                    row.signature[s]=*p;
                    while(*p && *p!=39) ++p;
                    if(*p==39) ++p;
                }
            }
            if(r.count==1) {
                consider(chars[py[0]-'a'], charTopN[py[0]-'a'], i, r.weight);
                if(py[1]=='h' && (py[0]=='z'||py[0]=='c'||py[0]=='s')) {
                    int g=py[0]=='z'?0:py[0]=='c'?1:2;
                    consider(graphs[g], digraphTopN[g], i, r.weight);
                }
            }
        }
        mixedTotal=next;
        if(mixedRows && mixedTotal>1) {
            std::sort(mixedRows, mixedRows+mixedTotal, [&](const MixedEntry& a, const MixedEntry& b) {
                int cmp=strcmp(a.signature, b.signature);
                if(cmp) return cmp<0;
                return records[a.id].weight>records[b.id].weight;
            });
        }
        for(int i=0;i<26;i++) for(int j=0;j<charTopN[i];j++) charTop[i][j]=chars[i][j].id;
        for(int i=0;i<3;i++) for(int j=0;j<digraphTopN[i];j++) digraphTop[i][j]=graphs[i][j].id;
    }
    const char* pool;
};
namespace {
constexpr size_t maxBytes=128u*1024*1024;
struct Marks {
    unsigned char* seen;
    ~Marks() { free(seen); }
};
// The checksum is not authentication. Check both trees and their spelling
// against the records, including strict completions. Bound every traversal.
bool visit(Image& table, int t, unsigned index, char* path, unsigned depth,
           unsigned char* seen) {
    if(seen[index] || depth>48) return false;
    seen[index]=1;
    const Trie& tree=table.tries[t];
    const auto& node=tree.nodes[index];
    int lastGain=125;
    for(unsigned i=0;i<node.exact+node.more;i++) {
        unsigned id=tree.ids[node.ids+i];
        if(id>=table.count) return false;
        const Record& entry=table.records[id];
        if(i<node.exact) {
            int gain=entry.weight+(t?entry.bias:0);
            if(gain>lastGain) table.ordered[t]=false;
            lastGain=gain;
        }
        const char* p=table.pool+entry.reading;
        for(unsigned j=0;j<depth;j++) {
            if(*p==39) ++p;
            if(!*p || path[j]!=(t ? "22233344455566677778889999"[*p-'a'] : *p)) return false;
            ++p;
        }
        if((i<node.exact)!=(*p==0)) return false;
    }
    char last=0;
    for(unsigned i=0;i<node.degree;i++) {
        const auto& arc=tree.arcs[node.arcs+i];
        if(depth==48 || arc.symbol<=last || arc.child<=index ||
           (t ? (arc.symbol<'2' || arc.symbol>'9') : (arc.symbol<'a' || arc.symbol>'z'))) return false;
        path[depth]=last=arc.symbol;
        if(!visit(table,t,arc.child,path,depth+1,seen)) return false;
    }
    return true;
}
bool validImage(const void* data, size_t size, Image& next,bool verified=false) {
    if (!data || size>maxBytes || size<sizeof(Header) || uintptr_t(data)%4) return false;
    const auto* h=static_cast<const Header*>(data);
    auto bytes=static_cast<const unsigned char*>(data);
    if (memcmp(h->magic,"QYD1",4) || h->version!=1 || size!=h->bytes) return false;
    if(!verified) {
        uint32_t hash=2166136261u;
        for (size_t i=16;i<size;i++) hash=(hash^bytes[i])*16777619u;
        if (hash!=h->checksum) return false;
    }
    const unsigned widths[]={16,4,2,20,8,4,20,8,4,1};
    const Slice* s=h->slices;
    size_t end=sizeof(Header);
    const void* ptr[10];
    for (int i=0;i<10;i++) {
        auto a=s[i];
        if (!a.count || a.start%4 || a.start<end || a.start>=size ||
            a.count>(size-a.start)/widths[i]) return false;
        ptr[i]=bytes+a.start;
        end=a.start+size_t(a.count)*widths[i];
    }
    if (end!=size || bytes[size-1] || s[1].count>65535) return false;
    next.count=s[0].count;
    next.records=static_cast<const Record*>(ptr[0]);
    next.sounds=static_cast<const uint32_t*>(ptr[1]);
    next.ids=static_cast<const uint16_t*>(ptr[2]);
    next.pool=static_cast<const char*>(ptr[9]);
    for(int t=0;t<2;t++) {
        int k=3+3*t;
        next.tries[t]={static_cast<const Node*>(ptr[k]),static_cast<const Arc*>(ptr[k+1]),
                       static_cast<const uint32_t*>(ptr[k+2])};
    }
    if(verified) return true;
    for (unsigned i=0;i<s[1].count;i++) {
        auto off=next.sounds[i];
        if (off>=s[9].count) return false;
        const char* t=next.pool+off;
        size_t n=strnlen(t,7);
        if (!n || n>6 || strspn(t,"abcdefghijklmnopqrstuvwxyz")!=n) return false;
    }
    for (unsigned i=0;i<s[2].count;i++) if (next.ids[i]>=s[1].count) return false;
    for (unsigned i=0;i<s[0].count;i++) {
        const auto& w=next.records[i];
        if (!w.weight || w.weight>=110 || w.bias < -15 || w.bias>15 ||
            !w.count || w.count>48 || w.text>=s[9].count || w.reading>=s[9].count ||
            w.first>s[2].count || w.count>s[2].count-w.first ||
            strnlen(next.pool+w.text,145)!=3u*w.count) return false;
        const char* p=next.pool+w.reading;
        for (int j=0;j<w.count;j++) {
            const auto* ch=bytes+s[9].start+w.text+3*j;
            if(ch[0]<0xe4 || ch[0]>0xe9 || (ch[0]==0xe4 && ch[1]<0xb8) ||
               (ch[1]&0xc0)!=0x80 || (ch[2]&0xc0)!=0x80) return false;
            const char* py=next.pool+next.sounds[next.ids[w.first+j]];
            size_t n=strlen(py);
            if (strncmp(p,py,n)) return false;
            p+=n;
            if (j+1<w.count && *p++!=39) return false;
        }
        if (*p || p-(next.pool+w.reading)+1-w.count>48) return false;
    }
    for (int t=0;t<2;t++) {
        int k=3+3*t;
        auto& trie=next.tries[t];
        if(s[k+1].count!=s[k].count-1) return false;
        unsigned arcs=0,ids=0;
        for(unsigned i=0;i<s[k].count;i++) {
            const Node& n=trie.nodes[i];
            if (n.arcs!=arcs || n.ids!=ids || n.degree>(t?8u:26u) ||
                n.exact>4096 || n.more>8 || (!i && n.exact)) return false;
            arcs+=n.degree;
            ids+=n.exact+n.more;
            if(arcs>s[k+1].count || ids>s[k+2].count) return false;
        }
        if(arcs!=s[k+1].count || ids!=s[k+2].count) return false;
        for(unsigned i=0;i<arcs;i++) if(trie.arcs[i].child>=s[k].count) return false;
        Marks marks{static_cast<unsigned char*>(calloc(s[k].count,1))};
        char path[48];
        if(!marks.seen || !visit(next,t,0,path,0,marks.seen) ||
           memchr(marks.seen,0,s[k].count)) return false;
    }
    return true;
}
// Derived indexes live in private storage, bound to a slot or APK range. Neither is
// accepted as an import. Replacing a slot changes its inode or change time.
// A failed write or stale receipt always falls back to the full validator.
struct Identity {
    uint64_t dev,ino,bytes,seconds,nanos;
    bool capture(int fd) {
        struct stat st{};
        if(fstat(fd,&st) || !S_ISREG(st.st_mode) || st.st_size<=0) return false;
#ifdef __APPLE__
        auto time=st.st_ctimespec;
#else
        auto time=st.st_ctim;
#endif
        *this={uint64_t(st.st_dev),uint64_t(st.st_ino),uint64_t(st.st_size),
               uint64_t(time.tv_sec),uint64_t(time.tv_nsec)};
        return true;
    }
};
struct Receipt {
    uint64_t version=4;
    uint64_t offset=0,length=0;
    uint64_t sorted=0;
    Identity dictionary{},index{};
};
struct MixedCacheHeader {
    uint32_t mixedTotal;
    uint32_t charTop[26][64];
    uint32_t digraphTop[3][64];
    uint8_t charTopN[26];
    uint8_t digraphTopN[3];
    uint8_t pad[3];
};
static_assert(sizeof(MixedCacheHeader)%4==0 && sizeof(MixedEntry)%4==0);
struct File {
    int fd;
    ~File() { if(fd>=0) close(fd); }
    bool send(const void* ptr,size_t bytes) {
        auto p=static_cast<const char*>(ptr);
        while(bytes) {
            ssize_t n=write(fd,p,bytes);
            if(n<=0) return false;
            p+=n;
            bytes-=size_t(n);
        }
        return true;
    }
};
struct IndexCache {
    char index[4096],stamp[4096];
    Receipt current;
    bool init(const char* path,int fd,uint64_t offset,uint64_t length) {
        current.offset=offset;
        current.length=length;
        if(strlen(path)+8>=sizeof(index) || !current.dictionary.capture(fd)) return false;
        strcpy(index,path); strcat(index,".idx");
        strcpy(stamp,path); strcat(stamp,".stamp");
        return true;
    }
    bool reuse(Image& image,const void* source,size_t dictBytes) {
        File proof{open(stamp,O_RDONLY|O_CLOEXEC|O_NOFOLLOW)};
        Receipt expected;
        if(proof.fd<0 || read(proof.fd,&expected,sizeof(expected))!=sizeof(expected)) return false;
        current.sorted=expected.sorted;
        File file{open(index,O_RDONLY|O_CLOEXEC|O_NOFOLLOW)};
        if(file.fd<0 || !current.index.capture(file.fd) ||
           current.length!=dictBytes ||
           memcmp(&expected,&current,sizeof(expected))) return false;
        size_t bytes=current.index.bytes;
        if(bytes<sizeof(image.offsets) || bytes>maxBytes ||
           !validImage(source,dictBytes,image,true)) return false;
        void* data=mmap(nullptr,bytes,PROT_READ,MAP_PRIVATE,file.fd,0);
        if(data==MAP_FAILED) return false;
        memcpy(image.offsets,data,sizeof(image.offsets));
        bool monotonic=image.offsets[0]==0 && image.offsets[676]<=image.count;
        for(int i=0;monotonic && i<676;i++) monotonic=image.offsets[i]<=image.offsets[i+1];
        size_t front=sizeof(image.offsets)+size_t(image.offsets[676])*sizeof(InitialMatch);
        if(!monotonic || front+sizeof(MixedCacheHeader)>bytes) {
            munmap(data,bytes);
            return false;
        }
        MixedCacheHeader mh{};
        memcpy(&mh,static_cast<char*>(data)+front,sizeof(mh));
        front+=sizeof(mh);
        size_t mixedBytes=size_t(mh.mixedTotal)*sizeof(MixedEntry);
        if(mh.mixedTotal>image.count || mixedBytes>bytes-front ||
           !image.shortcuts.attach(static_cast<char*>(data)+front+mixedBytes,bytes-front-mixedBytes,image.count)) {
            munmap(data,bytes);
            return false;
        }
        auto* phrases=reinterpret_cast<InitialMatch*>(static_cast<char*>(data)+sizeof(image.offsets));
        for(uint32_t i=0;i<image.offsets[676];i++) {
            if(phrases[i].id>=image.count) {
                munmap(data,bytes);
                return false;
            }
        }
        auto* mixed=mh.mixedTotal ? reinterpret_cast<MixedEntry*>(static_cast<char*>(data)+front) : nullptr;
        for(uint32_t i=0;i<mh.mixedTotal;i++) {
            if(mixed[i].id>=image.count || mixed[i].signature[7]!=0) {
                munmap(data,bytes);
                return false;
            }
        }
        for(int i=0;i<26;i++) {
            if(mh.charTopN[i]>64) { munmap(data,bytes); return false; }
            for(int j=0;j<mh.charTopN[i];j++)
                if(mh.charTop[i][j]>=image.count) { munmap(data,bytes); return false; }
        }
        for(int i=0;i<3;i++) {
            if(mh.digraphTopN[i]>64) { munmap(data,bytes); return false; }
            for(int j=0;j<mh.digraphTopN[i];j++)
                if(mh.digraphTop[i][j]>=image.count) { munmap(data,bytes); return false; }
        }
        image.phrases=phrases;
        image.mixedTotal=mh.mixedTotal;
        image.mixedRows=mixed;
        memcpy(image.charTop,mh.charTop,sizeof(image.charTop));
        memcpy(image.charTopN,mh.charTopN,sizeof(image.charTopN));
        memcpy(image.digraphTop,mh.digraphTop,sizeof(image.digraphTop));
        memcpy(image.digraphTopN,mh.digraphTopN,sizeof(image.digraphTopN));
        image.ordered[0]=current.sorted&1;
        image.ordered[1]=current.sorted&2;
        image.cache=data;
        image.cacheSize=bytes;
        return true;
    }
    void save(const Image& image) {
        if(!image.phrases || !image.shortcuts.complete() || (image.mixedTotal && !image.mixedRows)) return;
        // Never truncate a file that another decoder may still have mapped.
        unlink(stamp);
        unlink(index);
        MixedCacheHeader mh{};
        mh.mixedTotal=image.mixedTotal;
        memcpy(mh.charTop,image.charTop,sizeof(mh.charTop));
        memcpy(mh.charTopN,image.charTopN,sizeof(mh.charTopN));
        memcpy(mh.digraphTop,image.digraphTop,sizeof(mh.digraphTop));
        memcpy(mh.digraphTopN,image.digraphTopN,sizeof(mh.digraphTopN));
        constexpr int flags=O_WRONLY|O_CREAT|O_EXCL|O_CLOEXEC;
        File file{open(index,flags,0600)};
        if(file.fd<0 || !file.send(image.offsets,sizeof(image.offsets)) ||
           !file.send(image.phrases,image.offsets[676]*sizeof(InitialMatch)) ||
           !file.send(&mh,sizeof(mh)) ||
           (image.mixedTotal && !file.send(image.mixedRows,size_t(image.mixedTotal)*sizeof(MixedEntry))) ||
           !image.shortcuts.save(file) || fsync(file.fd) || !current.index.capture(file.fd)) return;
        current.sorted=image.ordered[0]+2*image.ordered[1];
        File proof{open(stamp,flags,0600)};
        if(proof.fd>=0 && proof.send(&current,sizeof(current))) fsync(proof.fd);
    }
};
}
bool validateDictionary(const void* data, size_t size) {
    Image check;
    return validImage(data,size,check);
}
static Dictionary defaults;
Dictionary& builtin() { return defaults; }
Dictionary::~Dictionary() {
    Image* img=data.exchange(nullptr,std::memory_order_acq_rel);
    if(img) {
        if(img->cache) munmap(img->cache,img->cacheSize);
        else {
            img->shortcuts.release();
            free(img->phrases);
            free(img->mixedRows);
        }
        munmap(img->base,img->length);
        free(img);
    }
}
bool Dictionary::ordered(Layout layout) const { return data.load(std::memory_order_acquire)->ordered[layout==Layout::Digits]; }
unsigned Dictionary::size() const {
    Image* img=data.load(std::memory_order_acquire);
    return img ? img->count : 0;
}
// Called from synchronized initialization, before opening any session.
bool Dictionary::map(int fd, int64_t first, int64_t size,const char* cachePath) {
    return openImage(fd,first,size,cachePath);
}
bool Dictionary::openImage(int fd,int64_t first,int64_t size,const char* privatePath) {
    struct stat st;
    if (fd<0 || first<0 || size<=0 || size>int64_t(maxBytes) || fstat(fd,&st) ||
        first>st.st_size || size>st.st_size-first || first%4) return false;
    if (ready()) return this==&builtin();
    long page=sysconf(_SC_PAGESIZE);
    if (page<=0) return false;
    size_t skip=first%page;
    size_t length=size+skip;
    void* base=mmap(nullptr,length,PROT_READ,MAP_PRIVATE,fd,first-skip);
    if(base==MAP_FAILED) return false;
    // Warm up header and hot root trie pages asynchronously during background load.
    madvise(base, length < 4*1024*1024 ? length : 4*1024*1024, MADV_WILLNEED);
    auto* memory=malloc(sizeof(Image));
    Image* next=memory ? new(memory) Image{} : nullptr;
    IndexCache cache;
    const bool store=privatePath && cache.init(privatePath,fd,first,size);
    if(next && store && cache.reuse(*next,static_cast<const char*>(base)+skip,size_t(size))) {
        next->base=base;
        next->length=length;
        data.store(next,std::memory_order_release);
        return true;
    }
    if(next) *next=Image{};
    if(!next || !validImage(static_cast<char*>(base)+skip,size,*next)) {
        free(next);
        munmap(base,length);
        return false;
    }
    next->base=base;
    next->length=length;
    next->indexPhrases();
    next->indexMixed();
    struct Reading { const char* py; int n; };
    next->shortcuts.build(next->count,[&](unsigned i) {
        const Record& r=next->records[i];
        return Reading{next->pool+r.reading,r.count};
    });
    if(store) cache.save(*next);
    data.store(next,std::memory_order_release);
    return true;
}
bool Dictionary::loadPrivate(const char* path) {
    if(ready()) return false;
    File fd{open(path,O_RDONLY|O_CLOEXEC|O_NOFOLLOW)};
    struct stat st{};
    return fd.fd>=0 && !fstat(fd.fd,&st) && openImage(fd.fd,0,st.st_size,path);
}
bool Dictionary::load(const char* path) {
    if(ready()) return false;
    int fd=open(path,O_RDONLY);
    if (fd<0) return false;
    struct stat st;
    bool ok=!fstat(fd,&st) && map(fd,0,st.st_size);
    close(fd);
    return ok;
}
const Trie& Dictionary::dictionary(Layout l) const { return data.load(std::memory_order_acquire)->tries[l==Layout::Digits]; }
const char* Dictionary::syllable(uint16_t id) const { Image* img=data.load(std::memory_order_acquire); return img->pool+img->sounds[id]; }
const KeypadShortcuts& Dictionary::shortcuts() const { return data.load(std::memory_order_acquire)->shortcuts; }
const InitialMatch* Dictionary::initials(char a,char b,unsigned& count) const {
    count=0;
    Image* img=data.load(std::memory_order_acquire);
    if(!img || !img->phrases || a<'a' || a>'z' || b<'a' || b>'z') return nullptr;
    int index=26*(a-'a')+b-'a';
    count=img->offsets[index+1]-img->offsets[index];
    return img->phrases+img->offsets[index];
}
const MixedEntry* Dictionary::signature(const char* key,unsigned& count) const {
    count=0;
    Image* img=data.load(std::memory_order_acquire);
    if(!img || !img->mixedRows || !key || !*key) return nullptr;
    unsigned lo=0, hi=img->mixedTotal;
    while(lo<hi) {
        unsigned mid=(lo+hi)/2;
        if(strcmp(img->mixedRows[mid].signature, key)<0) lo=mid+1;
        else hi=mid;
    }
    if(lo>=img->mixedTotal || strcmp(img->mixedRows[lo].signature, key)) return nullptr;
    unsigned end=lo+1;
    while(end<img->mixedTotal && !strcmp(img->mixedRows[end].signature, key)) ++end;
    count=end-lo;
    return img->mixedRows+lo;
}
const uint32_t* Dictionary::topChars(char initial,unsigned& count) const {
    count=0;
    Image* img=data.load(std::memory_order_acquire);
    if(!img || initial<'a' || initial>'z') return nullptr;
    count=img->charTopN[initial-'a'];
    return img->charTop[initial-'a'];
}
const uint32_t* Dictionary::topDigraph(char first,unsigned& count) const {
    count=0;
    Image* img=data.load(std::memory_order_acquire);
    if(!img || (first!='z' && first!='c' && first!='s')) return nullptr;
    int i=first=='z'?0:first=='c'?1:2;
    count=img->digraphTopN[i];
    return img->digraphTop[i];
}
Word Dictionary::entry(unsigned id) const {
    Image* img=data.load(std::memory_order_acquire);
    const Record& r=img->records[id];
    const char* py=img->pool+r.reading;
    return {img->pool+r.text,py,r.weight,int(strlen(py))+1-r.count,r.bias,r.categories,
            img->ids+r.first,r.count};
}
}
