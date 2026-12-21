// SPDX-License-Identifier: LicenseRef-MITNC-1.0
// Run once per process. Keep result dumps outside timed sections.
#include "gram.h"
#include <algorithm>
#include <chrono>
#include <cstdio>
#include <string>
#include <vector>
#include <sys/resource.h>
using namespace ink;
using Clock=std::chrono::steady_clock;
static double us(Clock::time_point t) {
    return std::chrono::duration<double,std::micro>(Clock::now()-t).count();
}
int main(int argc,char** argv) {
    if(argc<3) return 1;
    Gram gram;
    auto t=Clock::now();
    if(!loadDictionary(argv[1])) return 2;
    double open=us(t);
    if(strcmp(argv[2],"-") && !gram.load(argv[2])) return 3;
    fprintf(stderr,"open %.2f ms Decoder %zu B\n",open/1000,sizeof(Decoder));
    std::vector<std::string> cases={"zhezhangzhaopianpaidezhenhao","jintianwoquzhaoshangyinhang","nihaowanshanghaoma","womendenghuijian","mingtianzaoshangjidian","xiawuyiqichifanma","shishishishishi","wozhidaonishizenmexiangde","womingtianzaoshangjiudianqujieshi","woxiangqubeijingkanyikan"};
    if(argc>3) {
        cases.clear();
        char line[129];
        while(scanf("%128s",line)==1) cases.emplace_back(line);
    }
    for(auto layout:{Layout::Letters,Layout::Digits}) {
        Decoder d(layout,gram.model());
        Results r;
        std::vector<double> samples;
        double worst=0;
        for(int run=argc>3?0:-1;run<(argc>3?1:8);run++) for(auto keys:cases) {
            d.clear(layout);
            double total=0;
            for(char c:keys) {
                if(layout==Layout::Digits && c>='a' && c<='z') c="22233344455566677778889999"[c-'a'];
                t=Clock::now();
                if(!d.push(c)) return 4;
                d.suggest(r);
                double spent=us(t);
                if(run>=0) {samples.push_back(spent);total+=spent;}
                if(argc>3) {
                    printf("%s",d.code());
                    for(int i=0;i<r.count;i++) printf("\t%s:%s:%d",r.items[i].text,r.items[i].spelling,r.items[i].consumed);
                    puts("");
                }
            }
            worst=std::max(total,worst);
        }
        if(samples.empty()) return 5;
        std::sort(samples.begin(),samples.end());
        auto pct=[&](int p){return samples[(samples.size()*p-1)/100];};
        fprintf(stderr,"%d n=%zu us median %.1f p95 %.1f p99 %.1f max %.1f worst_sentence %.2f ms\n",layout==Layout::Letters?26:9,samples.size(),pct(50),pct(95),pct(99),samples.back(),worst/1000);
    }
    rusage usage{};
    getrusage(RUSAGE_SELF,&usage);
    fprintf(stderr,"peak RSS %.1f MiB\n",usage.ru_maxrss/
#ifdef __APPLE__
    1048576.
#else
    1024.
#endif
    );
}
