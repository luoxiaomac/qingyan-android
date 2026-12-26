// SPDX-License-Identifier: LicenseRef-MITNC-1.0
#include "decoder.h"
#include "../offline-asr/choices.h"
#include "gram.h"
#include "lexicon.h"
#include "utf8.h"
#include <algorithm>
#include <cassert>
#include <chrono>
#include <cstdio>
#include <cstring>
#include <random>
#include <string>
#include <vector>
using namespace ink;

static void test(Decoder& d, const char* code, const char* word) {
    Results r;
    assert(d.sync(code[0] <= '9' ? Layout::Digits : Layout::Letters, code));
    d.suggest(r);
    if (!r.count || strcmp(r.items[0].text, word)) {
        fprintf(stderr, "%s: wanted %s, got", code, word);
        for (int i = 0; i < r.count; ++i) fprintf(stderr, " %s", r.items[i].text);
        fprintf(stderr, "\n");
        exit(1);
    }
}

static void unicodeTests() {
    uint16_t out[8]{};
    assert(utf16(u8"我𠀀🙂!é",14,out,7)==7);
    assert(out[0]==0x6211 && out[1]==0xd840 && out[2]==0xdc00);
    assert(out[3]==0xd83d && out[4]==0xde42 && out[5]=='!' && out[6]==0xe9);
    assert(utf16(u8"𠀀",4,out,1)<0);
    assert(utf16("\xF0\x90\x80",3,out,8)<0);
    assert(utf16("\x80",1,out,8)<0);
    assert(utf16("\xE5\x20\x80",3,out,8)<0);
    assert(utf16("\xC0\x80",2,out,8)<0);
    assert(utf16("\xE0\x80\x80",3,out,8)<0);
    assert(utf16("\xED\xA0\x80",3,out,8)<0);
    assert(utf16("\xF4\x90\x80\x80",4,out,8)<0);
}

static void dictionaryTests() {
    FILE* f=fopen("build/ink.qyd","rb");
    assert(f);
    assert(!fseek(f,0,SEEK_END));
    long size=ftell(f);
    assert(size>96);
    rewind(f);
    std::vector<unsigned char> bytes(size);
    assert(fread(bytes.data(),1,size,f)==bytes.size());
    fclose(f);
    assert(validateDictionary(bytes.data(),bytes.size()));
    assert(!validateDictionary(bytes.data()+1,bytes.size()-1));
    for(size_t n:{size_t(0),size_t(95),bytes.size()-1})
        assert(!validateDictionary(bytes.data(),n));
    bytes[120]^=1;
    assert(!validateDictionary(bytes.data(),bytes.size()));
    bytes[120]^=1;
    // A matching checksum alone must not let an invalid table offset through.
    memset(bytes.data()+16,0xff,4);
    uint32_t checksum=2166136261u;
    for(size_t i=16;i<bytes.size();i++) checksum=(checksum^bytes[i])*16777619u;
    memcpy(bytes.data()+12,&checksum,4);
    assert(!validateDictionary(bytes.data(),bytes.size()));
    assert(dictionaryReady());
}

static void modelTests() {
    // A deliberately artificial connection. This model is never packaged.
    const LanguageModel fixture{
        nullptr,
        [](void*,History,const Word& word)->History { return !strcmp(word.text,"鸡"); },
        [](void*,History history,const Word& word) {
            return history==1 && !strcmp(word.text,"蛋") ? 180 : 0;
        }
    };
    Decoder d(Layout::Digits,&fixture);
    Results r;
    assert(d.sync(Layout::Digits,"54"));
    d.suggest(r);
    for(int i=0;i<r.count;i++) assert(strcmp(r.items[i].text,"鸡"));
    test(d,"54326","鸡蛋");
    test(d,"54'326","里到");
    test(d,"54326","鸡蛋");

    // 54 represents both ji and li. A synthetic prefix favors over 20 ji
    // homophones at first, then a later syllable makes li the better path.
    // Use a distinct history for each Han to stress reserve-slot diversity.
    const LanguageModel keypad{
        nullptr,
        [](void*,History,const Word& w)->History {
            if(!strcmp(w.text,"里")) return 2;
            return 3+static_cast<unsigned char>(w.text[1])*256u+static_cast<unsigned char>(w.text[2]);
        },
        [](void*,History h,const Word& w) {
            if(h==1 && !strcmp(w.reading,"ji")) return 64;
            if(h==2 && !strcmp(w.text,"蛋")) return 180;
            return 0;
        }
    };
    auto both=fixture;
    both.keypad=&keypad;
    Decoder mixed(Layout::Letters,&both);
    auto seeded=[&](const char* keys,const char* lock="") {
        assert(mixed.sync(Layout::Digits,keys,lock,1));
        mixed.suggest(r);
        assert(r.count);
    };
    seeded("54");
    for(int i=0;i<r.count;i++) assert(!strcmp(r.items[i].spelling,"ji"));
    seeded("54326");
    assert(!strcmp(r.items[0].text,"里蛋"));
    assert(!strcmp(r.items[0].spelling,"li'dan"));
    assert(mixed.pop() && mixed.push('6'));
    mixed.suggest(r);
    assert(r.count && !strcmp(r.items[0].text,"里蛋"));
    seeded("54326","ji");
    assert(strncmp(r.items[0].spelling,"ji'",3)==0);
    seeded("54'326");
    assert(strcmp(r.items[0].text,"里蛋"));
    test(mixed,"jidan","鸡蛋");
    seeded("54326");
    assert(!strcmp(r.items[0].text,"里蛋"));
}

static void acousticChoices() {
    float logits[]={-7,9,10,7,8,8,6,5,9,4,3};
    int out[qy::fanout];
    qy::alternatives(logits,11,2,out);
    int expected[]={1,8,4,5,3,6};
    for(int i=0;i<qy::fanout;i++) {
        assert((out[i]&65535)==expected[i]);
        assert((out[i]>>16)==(10-logits[expected[i]])*100);
    }
    logits[2]=14.5f;
    qy::alternatives(logits,11,2,out);
    assert((out[0]>>16)==550 && (out[1]&65535)==8 && out[2]==0);
    logits[2]=INFINITY;
    qy::alternatives(logits,11,2,out);
    for(int x:out)assert(!x);
}

int main(int argc, char** argv) {
    acousticChoices();
    const char* file="build/ink.qyd";
    if (argc>=3 && !strcmp(argv[1],"--dictionary")) {
        file=argv[2];
        argc-=2;
        argv+=2;
        if(argc==1) return loadDictionary(file) ? 0 : 2;
    }
    if(!loadDictionary(file)) return 2;
    Gram gram;
    if(argc>=3 && !strcmp(argv[1],"--grammar")) {
        if(!gram.load(argv[2])) return 3;
        argc-=2;
        argv+=2;
        if(argc==1) return 0;
    }
    Decoder d(Layout::Letters,gram.model());
    Results r;
    if (argc > 1) {
        for (int a = 1; a < argc; ++a) {
            assert(d.sync(argv[a][0] <= '9' ? Layout::Digits : Layout::Letters, argv[a]));
            d.suggest(r);
            printf("%s", argv[a]);
            for (int i = 0; i < r.count; ++i) printf(" %s", r.items[i].text);
            puts("");
        }
        return 0;
    }
    unicodeTests();
    dictionaryTests();
    modelTests();
    test(d,"nh","你好");
    test(d,"nhao","你好");
    test(d,"zsyh","招商银行");
    test(d,"zhaosyh","招商银行");
    test(d,"zhsyh","招商银行");
    test(d,"zhaoshyh","招商银行");
    test(d,"976","为什么");
    test(d,"79773","轻言输入法");
    test(d,"9426794","招商银行");
    assert(d.sync(Layout::Digits,"93476"));
    d.suggest(r);
    assert(r.count>1 && !strcmp(r.items[1].text,"为什么"));
    assert(d.sync(Layout::Digits,"934'76"));
    d.suggest(r);
    for(int i=0;i<r.count;++i) assert(strcmp(r.items[i].text,"为什么"));
    test(d,"qysrf","轻言输入法");
    test(d,"nhxiexie","你好谢谢");
    test(d, "nihoaxiexie", "你好谢谢");
    test(d, "nihapxiexie", "你好谢谢");
    test(d, "nihaixiexie", "你还谢谢");
    test(d, "nihao", "你好");
    for (const char* code : {"xi'an", "94'26"}) {
        auto layout = code[0] == '9' ? Layout::Digits : Layout::Letters;
        assert(d.sync(layout, code));
        d.suggest(r);
        assert(r.count);
        for (int j=0; j<r.count; ++j) {
            assert(strchr(r.items[j].spelling, '\''));
            assert(strcmp(r.items[j].spelling, "xian"));
        }
        assert(d.pop() && d.pop() && d.pop());
        assert(strlen(d.code()) == 2);
    }
    assert(!d.sync(Layout::Letters, "xi''an"));
    assert(!d.sync(Layout::Letters, "'abc"));
    {
        auto type=[](Decoder& target,const char* keys) {
            for (const char* p=keys; *p; ++p) assert(target.push(*p));
        };
        auto same=[](Decoder& left, Decoder& right) {
            Results a,b;
            left.suggest(a);
            right.suggest(b);
            assert(a.count==b.count);
            for (int i=0;i<a.count;++i) {
                assert(!strcmp(a.items[i].text,b.items[i].text));
                assert(!strcmp(a.items[i].spelling,b.items[i].spelling));
            }
        };
        const char* cases[][2]={{"zhongguo","n'"},{"women","xi'an"},{"nihao","ni'"}};
        for (auto& item: cases) {
            Decoder dirty(Layout::Letters), clean(Layout::Letters);
            type(dirty, item[0]);
            dirty.clear(Layout::Letters);
            type(dirty, item[1]);
            type(clean, item[1]);
            same(dirty, clean);
        }
        // Extending a mixed-only prefix with an exact syllable must not read
        // uninitialized exact-frame slots or corrupt candidates.
        Decoder mixed(Layout::Letters);
        assert(mixed.sync(Layout::Letters, "zhgshi"));
        Results mr{};
        mixed.suggest(mr);
        assert(mr.count > 0);
        assert(mixed.sync(Layout::Letters, "zhaosyh"));
        mixed.suggest(mr);
        bool hasBank = false;
        for (int i = 0; i < mr.count; ++i)
            if (!strcmp(mr.items[i].text, "招商银行")) hasBank = true;
        assert(hasBank);
        // Bidirectional sentence-level fuzzy pinyin stays strictly gated by fuzzyMask.
        auto contains = [](Decoder& dec, const char* keys, unsigned mask, const char* target) {
            Results out{};
            assert(dec.sync(Layout::Letters, keys, "", 0, mask));
            dec.suggest(out);
            for (int i = 0; i < out.count; ++i)
                if (!strcmp(out.items[i].text, target)) return true;
            return false;
        };
        Decoder fz(Layout::Letters);
        assert(!contains(fz, "sanghai", 0, "上海"));
        assert(contains(fz, "sanghai", kFuzzyZh, "上海"));
        assert(!contains(fz, "xianzhai", 0, "现在"));
        assert(contains(fz, "xianzhai", kFuzzyZh, "现在"));
        assert(!contains(fz, "penyou", 0, "朋友"));
        assert(contains(fz, "penyou", kFuzzyNg, "朋友"));
        assert(!contains(fz, "zengme", 0, "怎么"));
        assert(contains(fz, "zengme", kFuzzyNg, "怎么"));
        assert(!contains(fz, "lihao", 0, "你好"));
        assert(contains(fz, "lihao", kFuzzyNl, "你好"));
        assert(!contains(fz, "nianxi", 0, "联系"));
        assert(contains(fz, "nianxi", kFuzzyNl, "联系"));
        assert(!contains(fz, "shuruha", 0, "输入法"));
        assert(contains(fz, "shuruha", kFuzzyFh, "输入法"));
        assert(!contains(fz, "nifao", 0, "你好"));
        assert(contains(fz, "nifao", kFuzzyFh, "你好"));
        assert(!contains(fz, "zaosang", 0, "招商"));
        assert(contains(fz, "zaosang", kFuzzyZh | kFuzzyNg, "招商"));
        assert(!contains(fz, "wosanghai", 0, "我上海"));
        assert(contains(fz, "wosanghai", kFuzzyZh, "我上海"));
        // Exact full-pinyin match remains #1 even when fuzzy matching is enabled.
        assert(fz.sync(Layout::Letters, "nihao", "", 0, kFuzzyZh | kFuzzyNg | kFuzzyNl | kFuzzyFh));
        fz.suggest(mr);
        assert(mr.count > 0 && !strcmp(mr.items[0].text, "你好"));
        assert(fz.sync(Layout::Letters, "sanghai", "", 0, 0));
        fz.suggest(mr);
        for (int i = 0; i < mr.count; ++i) assert(strcmp(mr.items[i].text, "上海") != 0);
    }
    test(d, "zhaoshang", "招商");
    d.suggest(r);
    assert(r.count >= 2 && !strcmp(r.items[1].text, "招商银行"));
    test(d, "zhaoshangyinhang", "招商银行");
    test(d, "zhaoshangyinhan", "招商银行");
    test(d, "zhaoshangyinhangka", "招商银行卡");
    test(d, "wojintianqushanghai", "我今天去上海");
    test(d, "qingyanshurufa", "轻言输入法");
    test(d, "nihaozaijian", "你好再见");
    test(d, "nihoa", "你好");
    test(d, "shuruffa", "输入法");
    test(d, "64426", "你好");
    test(d, "64", "你");
    test(d, "426", "好");
    test(d, "94", "一");
    test(d, "486", "过");
    test(d, "942674264", "招商");
    d.suggest(r);
    assert(r.count >= 2 && !strcmp(r.items[1].text, "招商银行"));
    test(d, "942694", "消息");
    test(d, "746854", "手机");
    test(d, "744", "是");
    test(d, "9426742649464264", "招商银行");
    test(d, "644426", "你好");
    test(d, "64426", "你好");
    assert(!d.sync(Layout::Letters, "ni1"));
    assert(!strcmp(d.code(), "64426"));
    for (int i = 0; i < 5; ++i) assert(d.pop());
    assert(!d.pop());
    d.suggest(r);
    assert(!r.count);
    for (int i = 0; i < kLimit; ++i) assert(d.push('2'));
    assert(!d.push('3'));
    d.suggest(r);
    d.clear(Layout::Letters);
    assert(!d.sync(Layout::Letters, std::string(kLimit + 1,'a').c_str()));
    assert(!d.push('9'));

    // Neighbour repairs must remain below plausible exact input, including
    // multiple words, and may not silently change a user-selected syllable.
    test(d, "nihap", "你好");
    test(d, "nihai", "你还");
    d.suggest(r);
    assert(r.count > 1 && !strcmp(r.items[1].text, "你好"));
    test(d, "zhaosgang", "招商");
    test(d, "wozhaosgang", "我招商");
    test(d, "644426", "你好");
    assert(d.sync(Layout::Digits, "92674264", "wan"));
    d.suggest(r);
    assert(r.count && !strcmp(r.items[0].text,"晚上"));
    assert(!d.sync(Layout::Digits, "926", "ni"));
    assert(!d.sync(Layout::Digits, "926", "wan'"));
    assert(!d.sync(Layout::Digits, "926", "wan''shang"));
    assert(!d.sync(Layout::Digits, "926", "'wan"));
    assert(!d.sync(Layout::Digits, "926", "WAN"));
    assert(!d.sync(Layout::Letters, "wan", "wan"));
    assert(!strcmp(d.code(), "92674264"));
    assert(d.sync(Layout::Digits, "94'26", "xi'an"));
    d.suggest(r);
    assert(r.count);
    for (int i=0; i<r.count; ++i) assert(!strcmp(r.items[i].spelling, "xi'an"));
    assert(d.pop() && !strcmp(d.code(),"94'2"));
    assert(d.sync(Layout::Digits, "92674264", "wan'shang"));
    assert(d.sync(Layout::Digits, "92674264"));
    d.suggest(r);
    assert(r.count && !strcmp(r.items[0].text,"早上"));
    // A reading discarded by the unconstrained beam is still recoverable.
    assert(d.sync(Layout::Digits, "64426", "mi'gan"));
    d.suggest(r);
    assert(r.count);
    for (int i=0; i<r.count; ++i) assert(!strcmp(r.items[i].spelling,"mi'gan"));

    // Random editing traces must agree with a fresh replay on every key.
    std::mt19937 rng(123);
    for (auto l : {Layout::Letters, Layout::Digits}) {
        std::string alphabet = l == Layout::Letters ? "nihaoqingyanshurufazhexie" : "23456789";
        d.clear(l);
        for (int i = 0; i < 4000; ++i) {
            if (i % 73 == 0) d.clear(l);
            if (rng() % 3) d.push(alphabet[rng() % alphabet.size()]);
            else d.pop();
            Decoder rebuilt(l);
            assert(rebuilt.sync(l, d.code()));
            Results check;
            rebuilt.suggest(check);
            d.suggest(r);
            assert(check.count == r.count);
            for (int j = 0; j < r.count; ++j) {
                assert(!strcmp(r.items[j].text, check.items[j].text));
                assert(!strcmp(r.items[j].spelling, check.items[j].spelling));
                for (int k = 0; k < j; ++k) assert(strcmp(r.items[j].text, r.items[k].text));
            }
        }
    }
    puts("edit replay: 8000 checks passed");
    for (const std::string s : {"jintianwoquzhaoshangyinhang", "546842696789426742649464264"}) {
        std::vector<long long> ns;
        for (int trial = 0; trial < 500; ++trial) {
            d.clear(s[0] < 'a' ? Layout::Digits : Layout::Letters);
            for (char ch : s) {
                auto a = std::chrono::steady_clock::now();
                assert(d.push(ch));
                d.suggest(r);
                auto b = std::chrono::steady_clock::now();
                ns.push_back(std::chrono::duration_cast<std::chrono::nanoseconds>(b-a).count());
            }
        }
        std::sort(ns.begin(),ns.end());
        printf("%s keys=%zu p50=%.2f us p95=%.2f us p99=%.2f us\n", s.c_str(), ns.size(),
               ns[ns.size()/2]/1000., ns[ns.size()*95/100]/1000., ns[ns.size()*99/100]/1000.);
    }
}
