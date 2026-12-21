// SPDX-License-Identifier: LicenseRef-MITNC-1.0
#include "lexicon.h"
#include <algorithm>
#include <cassert>
#include <chrono>
#include <cstdio>
#include <string>
#include <vector>
#include <sys/resource.h>

using namespace ink;
using Clock=std::chrono::steady_clock;
static double peakMiB() {
    rusage usage{};
    assert(getrusage(RUSAGE_SELF,&usage)==0);
#ifdef __APPLE__
    return usage.ru_maxrss/1048576.0;
#else
    return usage.ru_maxrss/1024.0;
#endif
}
int main(int argc,char** argv) {
    assert(argc==2);
    const double baseline=peakMiB();
    auto before=Clock::now();
    if(!loadDictionary(argv[1])) return 2;
    auto elapsed=std::chrono::duration<double,std::milli>(Clock::now()-before).count();
    printf("entries=%u open(map+validate+indexes)=%.2f ms peak_rss=%.2f MiB baseline=%.2f MiB decoder=%zu bytes\n",
           builtin().size(),elapsed,peakMiB(),baseline,sizeof(Decoder));
    for(Layout layout:{Layout::Letters,Layout::Digits}) {
        Decoder d(layout);
        std::vector<double> times;
        Results r;
        const char* inputs[]={"jintianwoquzhaoshangyinhang","nihaowanshanghaoma",
                              "womendenghuijian","mingtianzaoshangjidian","xiawuyiqichifanma"};
        for(int k=-5;k<200;k++) {
            std::string text=inputs[(k+5)%5];
            if(layout==Layout::Digits) for(char& c:text) c="22233344455566677778889999"[c-'a'];
            d.clear(layout);
            for(char c:text) {
                auto start=Clock::now();
                if(!d.push(c)) return 3;
                d.suggest(r);
                if(k>=0) times.push_back(std::chrono::duration<double,std::micro>(Clock::now()-start).count());
                assert(r.count>0);
            }
        }
        std::sort(times.begin(),times.end());
        printf("%s keys=%zu p50 %.2f p95 %.2f p99 %.2f us\n",layout==Layout::Digits?"9":"26",
               times.size(),times[(times.size()-1)/2],times[(times.size()*95-1)/100],times[(times.size()*99-1)/100]);
    }
    printf("peak_rss_after_decode=%.2f MiB\n",peakMiB());
}
