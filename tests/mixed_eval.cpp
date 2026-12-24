// SPDX-License-Identifier: LicenseRef-MITNC-1.0
// Score a frozen mixed-pinyin TSV against the real decoder. No sample-specific rules.
#include "decoder.h"
#include "gram.h"
#include "lexicon.h"
#include "neural.h"
#include "utf8.h"
#include <algorithm>
#include <chrono>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <sstream>
#include <string>
#include <vector>
using namespace ink;
using Clock = std::chrono::steady_clock;

struct Case { std::string split, kind, keys, expect, oov, width; };

static int rankOf(const Results& r, const std::string& expect) {
    for (int i = 0; i < r.count; ++i)
        if (expect == r.items[i].text) return i + 1;
    return 0;
}

int main(int argc, char** argv) {
    const char* dict = nullptr;
    const char* cases = nullptr;
    const char* grammar = nullptr;
    const char* neural = nullptr;
    for (int i = 1; i < argc; ++i) {
        if (!strcmp(argv[i], "--dict") && i + 1 < argc) dict = argv[++i];
        else if (!strcmp(argv[i], "--cases") && i + 1 < argc) cases = argv[++i];
        else if (!strcmp(argv[i], "--grammar") && i + 1 < argc) grammar = argv[++i];
        else if (!strcmp(argv[i], "--neural") && i + 1 < argc) neural = argv[++i];
    }
    if (!dict || !cases || !loadDictionary(dict)) return 2;
    Gram gram;
    if (grammar && !gram.load(grammar)) return 3;
    Decoder d(Layout::Letters, grammar ? gram.model() : nullptr);
    void* neuralBytes = nullptr;
    short ids[65536]{};
    if (neural) {
        FILE* in = fopen(neural, "rb");
        neuralBytes = malloc(NextChar::bytes);
        if (!in || !neuralBytes || fread(neuralBytes, 1, NextChar::bytes, in) != NextChar::bytes) return 5;
        fclose(in);
        // Vocabulary lives in the pinned Safetensors metadata JSON.
        const char* meta = static_cast<const char*>(neuralBytes) + 8;
        const char* vocab = strstr(meta, "\"vocab\":\"[");
        if (!vocab) return 5;
        vocab = strchr(vocab, '[');
        if (!vocab) return 5;
        ++vocab;
        for (int i = 0; i < 8192 && *vocab; ++i) {
            while (*vocab && *vocab != '"' && *vocab != ']') ++vocab;
            if (*vocab != '"') break;
            ++vocab;
            char token[8];
            int n = 0;
            while (*vocab && n < 7) {
                if (*vocab == '\\' && vocab[1] == '"') { ++vocab; break; }
                if (*vocab == '"') break;
                token[n++] = *vocab++;
            }
            token[n] = 0;
            if (i >= 3) {
                uint16_t unit = 0;
                if (utf16(token, size_t(n), &unit, 1) == 1) ids[unit] = short(i);
            }
            if (*vocab == '"') ++vocab;
        }
        if (!ids[0x4f60]) return 5; // 你
    }
    NextChar* net = neuralBytes ? new NextChar(neuralBytes) : nullptr;
    std::ifstream in(cases);
    if (!in) return 4;
    std::string line;
    int n = 0, top1 = 0, top3 = 0, top5 = 0, hijack = 0;
    double mrr = 0;
    std::vector<double> times;
    while (std::getline(in, line)) {
        if (line.empty() || line[0] == '#') continue;
        std::stringstream ss(line);
        Case c;
        if (!std::getline(ss, c.split, '\t') || !std::getline(ss, c.kind, '\t') ||
            !std::getline(ss, c.keys, '\t') || !std::getline(ss, c.expect, '\t'))
            continue;
        std::getline(ss, c.oov, '\t');
        std::getline(ss, c.width, '\t');
        d.clear(Layout::Letters);
        Results r{};
        auto t0 = Clock::now();
        for (char ch : c.keys) {
            if (!d.push(ch)) break;
            d.suggest(r);
        }
        times.push_back(std::chrono::duration<double, std::micro>(Clock::now() - t0).count() /
                        std::max<size_t>(1, c.keys.size()));
        if (neural && r.count >= 2) {
            int firstLen = int(strlen(r.items[0].text) / 3);
            int margin = grammar ? 45 : 60;
            int tokens[6 * 48]{};
            int scores[6]{};
            int map[6]{};
            int count = 0;
            for (int i = 0; i < r.count && count < 6; ++i) {
                int len = int(strlen(r.items[i].text) / 3);
                if (len != firstLen || firstLen < 1 || firstLen > 48) continue;
                if (i && r.items[0].score - r.items[i].score > margin) continue;
                bool ok = true;
                for (int j = 0; j < firstLen; ++j) {
                    uint16_t unit = 0;
                    if (utf16(r.items[i].text + j * 3, 3, &unit, 1) != 1 || !ids[unit]) { ok = false; break; }
                    tokens[count * firstLen + j] = ids[unit];
                }
                if (!ok) continue;
                map[count] = i;
                scores[count] = r.items[i].score;
                ++count;
            }
            if (count >= 2 && map[0] == 0) {
                float weight = 0.70f;
                // Mirror the app guard: exact full-pinyin or pure-initial hits
                // need a larger fused margin before the reranker may replace them.
                std::string spelling = r.items[0].spelling;
                std::string flat;
                for (char ch : spelling) if (ch != '\'') flat.push_back(ch);
                bool full = flat == c.keys;
                bool initials = false;
                if (!full) {
                    int parts = 1;
                    for (char ch : spelling) if (ch == '\'') ++parts;
                    if (parts >= 2 && parts == int(c.keys.size())) {
                        initials = true;
                        int at = 0;
                        for (size_t i = 0; i < spelling.size() && initials; ++i) {
                            if (i == 0 || spelling[i - 1] == '\'') {
                                if (at >= int(c.keys.size()) || spelling[i] != c.keys[size_t(at)]) initials = false;
                                ++at;
                            }
                        }
                    }
                }
                if (initials) {
                    weight = 1.25f;
                    scores[0] += 48;
                }
                (void)full;
                int winner = net->rerank(nullptr, 0, tokens, scores, count, firstLen, weight);
                if (winner > 0 && winner < count) {
                    Candidate best = r.items[map[winner]];
                    for (int i = map[winner]; i > 0; --i) r.items[i] = r.items[i - 1];
                    r.items[0] = best;
                }
            }
        }
        int rank = rankOf(r, c.expect);
        ++n;
        if (rank == 1) ++top1;
        if (rank && rank <= 3) ++top3;
        if (rank && rank <= 5) ++top5;
        if (rank) mrr += 1.0 / rank;
        if (c.kind == "neg" && r.count && c.expect != r.items[0].text) ++hijack;
        printf("CASE\t%s\t%s\t%s\t%s\t%d\t%s\n", c.kind.c_str(), c.keys.c_str(), c.expect.c_str(),
               r.count ? r.items[0].text : "", rank, c.oov.c_str());
    }
    std::sort(times.begin(), times.end());
    double avg = 0;
    for (double v : times) avg += v;
    if (!times.empty()) avg /= times.size();
    double p95 = times.empty() ? 0 : times[size_t((times.size() - 1) * 0.95)];
    fprintf(stderr, "SUMMARY n=%d top1=%d top3=%d top5=%d mrr=%.4f hijack=%d avg_us=%.2f p95_us=%.2f\n",
            n, top1, top3, top5, n ? mrr / n : 0, hijack, avg, p95);
    return 0;
}
