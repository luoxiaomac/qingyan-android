// SPDX-License-Identifier: LicenseRef-MITNC-1.0
// Uses a disposable copy. Never modify the supplied dictionary.
#include "lexicon.h"
#include <cassert>
#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <string>
#include <unistd.h>
using namespace ink;
using Clock=std::chrono::steady_clock;
static std::string trial(const char* file) {
    auto start=Clock::now();
    Dictionary d;
    if(!d.loadPrivate(file)) return {};
    printf("open %.3f ms\n",std::chrono::duration<double,std::milli>(Clock::now()-start).count());
    Decoder decoder(Layout::Letters,nullptr,d);
    std::string text;
    for(auto layout:{Layout::Letters,Layout::Digits}) {
        for(auto s:{"nihao","xx","zsyh","jintian","woxiangqubeijing"}) {
            decoder.clear(layout);
            for(const char* c=s;*c;c++) {
                assert(decoder.push(layout==Layout::Digits?"22233344455566677778889999"[*c-'a']:*c));
                Results r;
                decoder.suggest(r);
                for(int i=0;i<r.count;i++) text+=std::string(r.items[i].text)+",";
            }
        }
    }
    return text;
}
int main(int argc,char** argv) {
    if(argc!=2) return 1;
    char folder[]="/tmp/ink-reopen-XXXXXX";
    assert(mkdtemp(folder));
    std::string file=std::string(folder)+"/slot.qyd";
    FILE *in=fopen(argv[1],"rb"),*out=fopen(file.c_str(),"wb");
    assert(in && out);
    char buf[65536];
    while(size_t n=fread(buf,1,sizeof(buf),in)) assert(fwrite(buf,1,n,out)==n);
    fclose(in); fclose(out);
    // Model a stored ZIP entry surrounded by unrelated bytes in a single APK.
    std::string apk=file+".apk", cache=file+".builtin";
    in=fopen(file.c_str(),"rb"); out=fopen(apk.c_str(),"w+b");
    assert(in && out);
    for(int copy=0;copy<2;copy++) {
        assert(fwrite("head",1,4,out)==4);
        rewind(in);
        while(size_t n=fread(buf,1,sizeof(buf),in)) assert(fwrite(buf,1,n,out)==n);
    }
    long bytes=ftell(in);
    fclose(in);
    assert(!fflush(out));
    for(int i=0;i<2;i++) {
        Dictionary d;
        assert(d.map(fileno(out),4,bytes,cache.c_str()) && d.size()>0);
        assert(!access((cache+".stamp").c_str(),F_OK));
    }
    Dictionary bad;
    assert(!bad.map(fileno(out),0,bytes,cache.c_str()));
    assert(!bad.map(fileno(out),4,bytes-1,cache.c_str()));
    fclose(out);
    unlink((cache+".idx").c_str()); unlink((cache+".stamp").c_str()); unlink(apk.c_str());
    auto expected=trial(file.c_str());
    assert(!expected.empty());
    for(int i=0;i<5;i++) assert(trial(file.c_str())==expected);
    auto index=file+".idx";
    assert(!truncate(index.c_str(),12));
    assert(trial(file.c_str())==expected);
    FILE* f=fopen(file.c_str(),"r+b");
    assert(f && !fseek(f,16,SEEK_SET));
    int byte=fgetc(f);
    assert(!fseek(f,16,SEEK_SET));
    fputc(byte^1,f);
    fclose(f);
    assert(trial(file.c_str()).empty());
    unlink(index.c_str()); unlink((file+".stamp").c_str()); unlink(file.c_str()); rmdir(folder);
}
