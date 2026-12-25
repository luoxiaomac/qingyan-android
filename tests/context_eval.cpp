// SPDX-License-Identifier: LicenseRef-MITNC-1.0
// Score a frozen context TSV with and without the packed four-character seed.
#include "decoder.h"
#include "gram.h"
#include "lexicon.h"
#include <cstdio>
#include <cstring>
#include <fstream>
#include <sstream>
#include <string>
#include <vector>
using namespace ink;

static History pack(const std::string& context) {
    History seed = 0;
    for (unsigned char ch : context) {
        (void)ch;
    }
    // Context files store BMP Han only. Decode UTF-8 triples.
    for (size_t i = 0; i + 2 < context.size(); i += 3) {
        unsigned char a = context[i], b = context[i + 1], c = context[i + 2];
        unsigned cp = ((a & 15u) << 12) | ((b & 63u) << 6) | (c & 63u);
        if (cp < 0x4e00 || cp > 0x9fff) {
            seed = 0;
            continue;
        }
        seed = (seed << 15) | (cp - 0x4dffu);
    }
    return seed & 0x0fffffffffffffffULL;
}

static int rankOf(const Results& r, const std::string& expect) {
    for (int i = 0; i < r.count; ++i)
        if (expect == r.items[i].text) return i + 1;
    return 0;
}

struct Stat {
    int n = 0, top1 = 0, top3 = 0, regress = 0;
    double mrr = 0;
};

int main(int argc, char** argv) {
    const char* dict = nullptr;
    const char* cases = nullptr;
    const char* grammar = nullptr;
    for (int i = 1; i < argc; ++i) {
        if (!strcmp(argv[i], "--dict") && i + 1 < argc) dict = argv[++i];
        else if (!strcmp(argv[i], "--cases") && i + 1 < argc) cases = argv[++i];
        else if (!strcmp(argv[i], "--grammar") && i + 1 < argc) grammar = argv[++i];
    }
    if (!dict || !cases || !grammar || !loadDictionary(dict)) return 2;
    Gram gram;
    if (!gram.load(grammar)) return 3;
    Decoder d(Layout::Letters, gram.model());
    std::ifstream in(cases);
    if (!in) return 4;
    std::string line;
    Stat none, with;
    while (std::getline(in, line)) {
        if (line.empty() || line[0] == '#') continue;
        std::stringstream ss(line);
        std::string split, kind, context, keys, expect, layout, oov, width;
        if (!std::getline(ss, split, '\t') || !std::getline(ss, kind, '\t') ||
            !std::getline(ss, context, '\t') || !std::getline(ss, keys, '\t') ||
            !std::getline(ss, expect, '\t') || !std::getline(ss, layout, '\t'))
            continue;
        Layout mode = layout == "9" ? Layout::Digits : Layout::Letters;
        auto decode = [&](History seed) {
            d.clear(mode);
            d.sync(mode, keys.c_str(), "", seed);
            Results r{};
            d.suggest(r);
            return r;
        };
        Results bare = decode(0);
        Results primed = decode(pack(context));
        int r0 = rankOf(bare, expect);
        int r1 = rankOf(primed, expect);
        auto add = [](Stat& s, int rank) {
            ++s.n;
            if (rank == 1) ++s.top1;
            if (rank && rank <= 3) ++s.top3;
            if (rank) s.mrr += 1.0 / rank;
        };
        add(none, r0);
        add(with, r1);
        if (r0 == 1 && r1 != 1) ++with.regress;
        printf("CASE\t%s\t%s\t%s\t%s\t%s\t%d\t%d\t%s\t%s\n", kind.c_str(), context.c_str(),
               keys.c_str(), expect.c_str(), layout.c_str(), r0, r1,
               bare.count ? bare.items[0].text : "", primed.count ? primed.items[0].text : "");
    }
    auto dump = [](const char* tag, const Stat& s) {
        fprintf(stderr, "%s n=%d top1=%d top3=%d mrr=%.4f regress=%d\n", tag, s.n, s.top1, s.top3,
                s.n ? s.mrr / s.n : 0, s.regress);
    };
    dump("NONE", none);
    dump("WITH", with);
    fprintf(stderr, "DELTA top1=%+d top3=%+d mrr=%+.4f regress=%d\n", with.top1 - none.top1,
            with.top3 - none.top3, (with.n ? with.mrr / with.n : 0) - (none.n ? none.mrr / none.n : 0),
            with.regress);
    return 0;
}
