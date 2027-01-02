// SPDX-License-Identifier: LicenseRef-MITNC-1.0
#include "decoder.h"
#include "lexicon.h"
#include "ranking.h"
#include "keypad.h"
#include <string.h>

namespace ink {
namespace {
// All three rows in half-key units, including the stagger at A and Z.
struct Position { int x, y; };
constexpr Position position(char letter) {
    constexpr const char* rows[] = {"qwertyuiop","asdfghjkl","zxcvbnm"};
    constexpr int offsets[] = {0,1,3};
    for (int row=0; row<3; ++row)
        for (int i=0; rows[row][i]; ++i)
            if (rows[row][i] == letter) return {2*i + offsets[row],row};
    return {-10,-10};
}
struct Keyboard {
    Position centers[26]{};
    constexpr Keyboard() {
        for (int i=0; i<26; ++i) centers[i] = position('a'+i);
    }
};
constexpr Keyboard qwerty;
int proximity(char a, char b) {
    if (a < 'a' || a > 'z' || b < 'a' || b > 'z' || a==b) return 0;
    auto p = qwerty.centers[a-'a'], q = qwerty.centers[b-'a'];
    int dx = p.x-q.x, dy = p.y-q.y;
    if(dx*dx+3*dy*dy<=4) return 4;
    // A and Z rows are offset by a full key. Allow a diagonal
    // in either direction, behind keys sharing an edge.
    return dy*dy==1 && dx*dx==4 ? 12 : 0;
}

bool valid(Layout layout, char ch) {
    return layout == Layout::Letters ? ch >= 'a' && ch <= 'z' : ch >= '2' && ch <= '9';
}
}

void Decoder::clear(Layout l) {
    fallbackCount=-1;
    layout = l;
    model = primary && primary->keypad && l==Layout::Digits ? primary->keypad : primary;
    length = locked = 0;
    keys[0] = 0;
    for (int i = 0; i <= kLimit; ++i) {
        frames[i].count = 0;
        frames[i].active = 0;
        frames[i].carried = false;
        frames[i].mixedCount = 0;
    }
    frames[0].count = 1;
    frames[0].paths[0] = {0, 0, 0, 0};
}

void Decoder::Frame::insertMixed(Path p) {
    int i = mixedCount;
    if (i == mixedBeam && mixed[i - 1].score >= p.score) return;
    if (p.fingerprint) for (int j = 0; j < mixedCount; ++j) {
        if (mixed[j].fingerprint != p.fingerprint) continue;
        if (mixed[j].score >= p.score) return;
        i = j;
        --mixedCount;
        break;
    }
    if (i == mixedBeam) --i;
    while (i && mixed[i - 1].score < p.score) {
        mixed[i] = mixed[i - 1];
        --i;
    }
    mixed[i] = p;
    if (mixedCount < mixedBeam) ++mixedCount;
}

void Decoder::Frame::insert(Path p) {
    int i = count;
    if (i == limit && paths[i - 1].score >= p.score) return;
    // Different segmentations can produce exactly the same Han sentence.
    // Merge those before they consume the limited slots for other readings.
    if(p.fingerprint) for(int j=0;j<count;j++) {
        if(paths[j].fingerprint!=p.fingerprint) continue;
        if(paths[j].score>=p.score) return;
        i=j;
        --count;
        break;
    }
    if (i == limit) --i;
    while (i && paths[i - 1].score < p.score) {
        paths[i] = paths[i - 1];
        --i;
    }
    paths[i] = p;
    if (count < limit) ++count;
}

// An alternate final word may be absent from all visible search paths
// yet still win on the next key. Preserve its backpointer separately.
void Decoder::Frame::retain(History state,Path p) {
    int slot=0;
    for (int i=0;i<active;i++) {
        if (states[i]==state) {
            if (p.score>paths[beam+i].score) {
                paths[beam+i]=p;
                lowest=-1;
            }
            return;
        }
        if(paths[beam+i].score<paths[beam+slot].score) slot=i;
    }
    if(active<histories) slot=active++;
    else if(paths[beam+slot].score>=p.score) return;
    lowest=-1;
    states[slot]=state;
    paths[beam+slot]=p;
}

// Retained paths compete independently of the visible beam. Both floors
// must be met before a candidate may be skipped, including on equal scores.
int Decoder::Frame::floor() const {
    if(count<limit || active<histories) return -2147483647;
    if(lowest<0) {
        lowest=0;
        for(int i=1;i<active;i++) if(paths[beam+i].score<paths[beam+lowest].score) lowest=i;
    }
    int threshold=paths[beam+lowest].score;
    return threshold<paths[limit-1].score?threshold:paths[limit-1].score;
}

Decoder::Sources::Sources(const Frame& prefix,bool contextual):end(prefix.count) {
    for(int i=0;i<end;i++) rank[i]=i;
    for(int i=0;i<prefix.active;i++) {
        const auto& alt=prefix.paths[beam+i];
        bool seen=false;
        for(int j=0;j<prefix.count;j++) {
            const auto& p=prefix.paths[j];
            if(p.word==alt.word && p.prev==alt.prev && p.rank==alt.rank) { seen=true;break; }
        }
        if(!seen) rank[end++]=beam+i;
    }
    if(contextual) for(int i=0;i<end;i++) {
        same[i]=i;
        for(int j=0;j<i;j++) if(prefix.paths[rank[j]].context==prefix.paths[rank[i]].context) {
            same[i]=j;
            break;
        }
    }
}

void Decoder::extend(Frame& dst,int start,unsigned id,const Word& w,const Sources& src) {
    const Frame& prefix=frames[start];
    int gain=ranking::exact(w,layout);
    if(!start && !locked && model && model->initial && !prefix.paths[0].context)
        gain+=model->initial(model->data,w);
    const bool join=layout==Layout::Digits && start && keys[start-1]!=39 && (w.categories&2);
    const bool contextual=model && (start ? keys[start-1]!=39 : prefix.paths[0].context!=0);
    const unsigned category=layout==Layout::Digits ? w.categories&1 : 0;
    // Keep one earlier full-keyboard repair alive through subsequent exact
    // words. It cannot displace a literal parse, or feed another repair.
    if(prefix.carried) {
        Path p{prefix.paths[repairSlot].score+gain,id,static_cast<int16_t>(start),static_cast<int8_t>(repairSlot)};
        if(!dst.carried || p.score>dst.paths[repairSlot].score) dst.paths[repairSlot]=p;
        dst.carried=true;
    }
    if(!prefix.count) return;
    const bool bounded=contextual && model->maxGain>=0 && model->maxGain<1000000;
    int floor=bounded ? dst.floor() : -2147483647;
    const bool byReading=layout==Layout::Digits && model && primary->keypad;
    const History state=byReading ? (History(w.syllables[w.count-1])<<1)|category : 0;
    // A path through this word can replace only its own reading's reserve.
    // The reserve may still have empty slots for other readings.
    if(bounded && byReading && dst.count==dst.limit) {
        for(int i=0;i<dst.active;i++) if(dst.states[i]==state) {
            int reserved=dst.paths[beam+i].score;
            int visible=dst.paths[dst.limit-1].score;
            floor=reserved<visible ? reserved : visible;
            break;
        }
    }
    const int ceiling=gain+(join && src.joins ? ranking::maxJoin:0)+(bounded?model->maxGain:0);
    // No retained winner can exceed the best visible score.
    if(bounded && prefix.paths[0].score+ceiling<=floor) return;
    uint64_t suffix=0,scale=1;
    int scores[repairSlot];
    uint64_t computed=0;
    Path best{-2147483647,id,static_cast<int16_t>(start),0};
    auto take=[&](int i) {
        int rank=src.rank[i];
        auto& prev=prefix.paths[rank];
        int value=prev.score+gain;
        if(join && (src.joins&(1ULL<<i))) value+=ranking::maxJoin;
        History prior=contextual ? prev.context : 0;
        if(prior) {
            int at=src.same[i];
            if(!(computed&(1ULL<<at))) {
                if(src.capped && w.count==1 && value+src.limits[at]<=floor) return;
                scores[at]=model->score(model->data,prior,w);
                computed|=1ULL<<at;
            }
            value+=scores[at];
        }
        if(value<=floor) return;
        if(prior && (src.penalized&(1ULL<<i))) value-=8;
        if(scale==1) for(int j=0;j<w.count*3;j++) {
            suffix=suffix*257+static_cast<unsigned char>(w.text[j]);
            scale*=257;
        }
        Path p{value,id,static_cast<int16_t>(start),static_cast<int8_t>(rank)};
        p.fingerprint=prev.fingerprint*scale+suffix;
        if(model) {
            p.context=model->advance(model->data,prior,w);
            if(!byReading) dst.retain((p.context<<1)|category,p);
        }
        if(value>best.score) best=p;
        dst.insert(p);
    };
    for(int i=0;i<prefix.count;i++) {
        if(bounded && prefix.paths[i].score+ceiling<=floor) break;
        if(i && !contextual && dst.count==dst.limit &&
           dst.paths[dst.limit-1].score>=prefix.paths[i].score+ceiling) break;
        take(i);
    }
    if(join || contextual) for(int i=prefix.count;i<src.end;i++)
        if(!bounded || prefix.paths[src.rank[i]].score+ceiling>floor) take(i);
    if(best.score==-2147483647) return;
    // All paths through this word share a last reading. Keep its best
    // backpointer once, so homophones cannot fill the reserve. The path
    // still carries the original context for the next transition.
    if(byReading) dst.retain(state,best);
    else if(!model && layout==Layout::Digits) dst.retain(category,best);
}

bool Decoder::push(char key) {
    fallbackCount=-1;
    if (length == kLimit || !words.ready()) return false;
    if (key == '\'') {
        if (!length || keys[length-1] == '\'') return false;
        const Frame& before = frames[length];
        keys[length++] = key;
        keys[length] = 0;
        graph.begin(length);
        Frame& boundary = frames[length];
        // Copy paths, not trie states. No word can cross a manual separator.
        boundary.active=0;
        boundary.carried=false;
        boundary.mixedCount=0;
        boundary.count = before.count;
        for (int i=0; i<before.count; ++i) boundary.paths[i] = before.paths[i];
        memset(boundary.suffix, 0, sizeof(boundary.suffix));
        return true;
    }
    if (!valid(layout, key)) return false;
    const Image* img = words.snapshot();
    auto& index = words.dictionary(img, layout);
    keys[length++] = key;
    keys[length] = 0;
    Frame& frame = frames[length];
    graph.begin(length);
    // Only the model-backed keypad search needs extra competing paths.
    // Keep the eight independent reading slots and the foreground beam intact.
    frame.limit=exactOnly ? 6 : wide && layout==Layout::Digits && primary && primary->keypad ? beam : normalBeam;
    frame.count = frame.active = 0;
    frame.carried=false;
    frame.mixedCount=0;
    // Each start position needs just one trie transition. An old dead suffix stays dead.
    for (int start = length>48?length-48:0; start < length; ++start) {
        unsigned prior = start == length - 1 ? 0 : frames[length - 1].node(length-1-start);
        unsigned node = (!prior && start < length - 1) ? 0 : index.step(prior, key);
        frame.suffix[length-start-1] = node;
        if (!node || (!frames[start].count && !frames[start].carried && !frames[start].mixedCount)) continue;
        const auto& n = index.nodes[node];
        if(!n.exact) continue;
        const Frame& prefix=frames[start];
        if (prefix.count || prefix.carried) {
            bool contextual=model && (start ? keys[start-1]!=39 : prefix.paths[0].context!=0);
            Sources src(prefix,contextual);
            if(layout==Layout::Digits && start && keys[start-1]!=39) {
                const bool weakCut=model && primary->keypad && start>locked && graph.ambiguousSingle(start);
                for(int i=0;i<src.end;i++) {
                    Word tail=words.entry(img, prefix.paths[src.rank[i]].word);
                    if(tail.categories&1) src.joins|=1ULL<<i;
                    if(weakCut && !words.syllable(img, tail.syllables[tail.count-1])[1]) src.penalized|=1ULL<<i;
                }
            }
            // Compute one exact upper bound per distinct history, only for
            // homophone sets large enough to amortize the prefix probes.
            if(contextual && model->singleBound && n.exact>=8 && length-start<=6) {
                src.capped=true;
                for(int i=0;i<src.end;i++) if(src.same[i]==i)
                    src.limits[i]=model->singleBound(model->data,prefix.paths[src.rank[i]].context);
            }
            // QYD1 does not require sorted ids. Only use the outer bound if
            // validation proved monotonicity including the keypad bias.
            const bool sorted=prefix.count && (start || !model || !model->initial) &&
                n.exact>unsigned(frame.limit) && !locked && !prefix.carried &&
                (!contextual || (model->maxGain>=0 && model->maxGain<1000000)) && words.ordered(layout);
            const int bonus=(sorted && contextual ? model->maxGain : 0)+
                (layout==Layout::Digits && start ? ranking::maxJoin : 0);
            for (unsigned j = 0; j < n.exact; ++j) {
                if(exactOnly && sorted && j>=16) break;
                unsigned id = index.ids[n.ids + j];
                const auto& word = words.entry(img, id);
                if (!matches(start, word)) continue;
                if(word.count==1) {
                    const char* py=words.syllable(img, word.syllables[0]);
                    bool vowel=false;
                    for(const char* p=py;*p;++p) if(strchr("aeiouv",*p)) vowel=true;
                    if(vowel) graph.connect(start,length);
                }
                // Never lose a syllable edge needed by the reading rail.
                if(sorted && j>=unsigned(frame.limit) && (length-start>6 || graph.has(start,length))) {
                    int threshold=!model && layout==Layout::Letters && frame.count==frame.limit
                        ? frame.paths[frame.limit-1].score : frame.floor();
                    if(prefix.paths[0].score+ranking::exact(word,layout)+bonus<=threshold) break;
                }
                extend(frame,start,id,word,src);
            }
        } else if (length - start <= 6 && !graph.has(start, length)) {
            for (unsigned j = 0; j < n.exact; ++j) {
                const auto& word = words.entry(img, index.ids[n.ids + j]);
                if (word.count != 1 || !matches(start, word)) continue;
                const char* py = words.syllable(img, word.syllables[0]);
                bool vowel = false;
                for (const char* p = py; *p; ++p) if (strchr("aeiouv", *p)) { vowel = true; break; }
                if (vowel) { graph.connect(start, length); break; }
            }
        }
        if(layout==Layout::Letters && frames[start].mixedCount && n.exact) {
            int mixedN=frames[start].mixedCount<8?frames[start].mixedCount:8;
            unsigned limit=n.exact<8?n.exact:8;
            for(int m=0;m<mixedN;m++) {
                const Path& mp=frames[start].mixed[m];
                for(unsigned j=0;j<limit;++j) {
                    unsigned id=index.ids[n.ids+j];
                    const Word& word=words.entry(img, id);
                    if(!matches(start,word)) continue;
                    int gain=ranking::exact(word,layout);
                    if(model && mp.context) gain+=model->score(model->data, mp.context, word);
                    Path p{mp.score+gain, id, static_cast<int16_t>(start), static_cast<int8_t>(m)};
                    p.setMixed(true);
                    if(model) p.context=model->advance(model->data, mp.context, word);
                    uint64_t suffix=0, scale=1;
                    for(int b=0;b<word.count*3;b++) {
                        suffix=suffix*257+static_cast<unsigned char>(word.text[b]);
                        scale*=257;
                    }
                    p.fingerprint=mp.fingerprint*scale+suffix;
                    frame.insertMixed(p);
                }
            }
        }
    }
    if(exactOnly) return true;
    if(fuzzyMask && layout==Layout::Letters && !locked) fuzzyExpand(frame);
    if(layout==Layout::Letters && !locked && !strchr(keys,'\'')) mix(frame);
    if(layout==Layout::Letters && !frame.count && length>=2 && !frame.node(length)) {
        Frame repaired;
        repaired.count=0;
        // Let a shorthand phrase continue into an ordinary exact suffix.
        // Only carry one fallback, and do not chain speculative repairs.
        abbreviate(repaired);
        repairs(repaired);
        fallbackCount=repaired.count;
        for(int i=0;i<fallbackCount;i++) fallback[i]=repaired.paths[i];
        if(repaired.count && (!frame.carried || repaired.paths[0].score>frame.paths[repairSlot].score)) {
            frame.paths[repairSlot]=repaired.paths[0];
            frame.carried=true;
        }
    }
    return true;
}

bool Decoder::pop() {
    fallbackCount=-1;
    if (!length) return false;
    if (length == locked) {
        char saved[kLimit+1];
        memcpy(saved, keys, length);
        saved[length-1] = 0;
        return sync(layout, saved, "", frames[0].paths[0].context);
    }
    keys[--length] = 0;
    return true;
}

bool Decoder::matches(int start, const Word& word) const {
    const Image* img = start < locked ? words.snapshot() : nullptr;
    for(int i=0;start<locked && i<word.count;i++) {
        const char* py=words.syllable(img, word.syllables[i]);
        while (*py && start<locked) {
            if (*py++!=lock[start] || ends[start]!=(!*py)) return false;
            ++start;
        }
    }
    return true;
}

int Decoder::syllables(const char **dest, int capacity,bool segmentOnly) const {
    if (layout != Layout::Digits || !capacity) return 0;
    bool ok[kLimit+1];
    if(segmentOnly) graph.cuts(keys,length,frames[length].suffix,ok);
    int start = locked;
    if (start < length && keys[start] == 39) ++start;
    const Image* img = words.snapshot();
    const auto& trie = words.dictionary(img, layout);
    int count=0;
    for(int end=start+6<length?start+6:length;end>start;--end) {
        if(!graph.has(start,end) || (segmentOnly && !ok[end])) continue;
        const Node& n=trie.nodes[frames[end].node(end-start)];
        for(unsigned j=0;j<n.exact;j++) {
            Word word=words.entry(img, trie.ids[n.ids+j]);
            if(word.count!=1) continue;
            const char* py=words.syllable(img, word.syllables[0]);
            int i=0;
            while(i<count && dest[i]!=py) ++i;
            if(i==count) dest[count++]=py;
            if(count==capacity) return count;
        }
    }
    return count;
}

// Enumerate words that consume a real prefix. Prefer longer dictionary
// spans. Within one span keep the lookup order, including distinct readings.
// A page can reach every single character, independent of sentence pruning.
int Decoder::segments(Results& output,int offset,const char* sound) const {
    output.count=0;
    output.anchored=output.common=false;
    if(!length || offset<0) return -1;
    const Image* img = words.snapshot();
    const Trie& trie=words.dictionary(img, layout);
    bool ok[kLimit+1];
    graph.cuts(keys,length,frames[length].suffix,ok);
    int visited=0;
    for(int end=length;end>0;--end) {
        unsigned node=frames[end].node(end);
        if(!node) continue;
        int used=end+(end<length && keys[end]==39);
        if(!ok[used]) continue;
        const Node& n=trie.nodes[node];
        for(unsigned j=0;j<n.exact;j++) {
            Word w=words.entry(img, trie.ids[n.ids+j]);
            if((used==length && w.count>1) || !matches(0,w)) continue;
            if(sound && strcmp(words.syllable(img, w.syllables[0]),sound)) continue;
            if(visited++<offset) continue;
            if(output.count==kChoices) return visited-1;
            auto& candidate=output.items[output.count++];
            strcpy(candidate.text,w.text);
            strcpy(candidate.spelling,w.reading);
            candidate.consumed=used;
        }
    }
    return -1;
}

bool Decoder::sync(Layout l, const char *s, const char *reading, History seed, unsigned fuzzy, bool exact) {
    int n = 0;
    while (s[n]) {
        if (n == kLimit) return false;
        if (s[n] == '\'') {
            if (!n || s[n-1] == '\'') return false;
        } else if (!valid(l, s[n])) return false;
        ++n;
    }
    // Translate a pinned phonetic prefix into constraints on raw key positions.
    // A pinned syllable may still be part of a longer word. A manual cut is stronger.
    int used = 0;
    char letters[kLimit+1] = {};
    bool cuts[kLimit] = {};
    if (*reading && l != Layout::Digits) return false;
    for (const char *p = reading; *p; ++p) {
        if (*p == 39) {
            if (!used || !p[1] || p[1] == 39) return false;
            if (s[used] == 39) letters[used++] = 39;
            continue;
        }
        if (*p < 'a' || *p > 'z' || used == n ||
                s[used] != "22233344455566677778889999"[*p-'a']) return false;
        cuts[used] = !p[1] || p[1] == 39;
        letters[used++] = *p;
    }
    if (!model || !n) seed=0;
    if (l != Layout::Letters || used > 0) fuzzy=0;
    exact=exact && l==Layout::Letters && !fuzzy && !used;
    if (exactOnly!=exact || frames[0].paths[0].context != seed || layout != l || fuzzyMask != fuzzy || used != locked || (used && (memcmp(lock, letters, used)
            || memcmp(ends, cuts, used * sizeof(bool))))) {
        clear(l);
        exactOnly=exact;
        fuzzyMask=fuzzy;
        frames[0].paths[0].context=seed;
        locked = used;
        memcpy(lock, letters, used);
        memcpy(ends, cuts, used * sizeof(bool));
    }
    int prefix = 0;
    while (prefix < length && prefix < n && keys[prefix] == s[prefix]) ++prefix;
    while (length > prefix) pop();
    while (length < n) if (!push(s[length])) return false;
    return true;
}

void Decoder::emit(Path path, Results& out) const {
    if (out.count == kChoices) return;
    const bool whole=!path.prev;
    int origScore = path.score;
    unsigned sequence[kLimit];
    int size = 0;
    while (true) {
        sequence[size++] = path.word;
        if (!path.prev) break;
        if (path.prev < 0 || path.prev > kLimit) return;
        const Frame& prior = frames[path.prev];
        if (path.isPredMixed()) {
            if (path.rank < 0 || path.rank >= prior.mixedCount) return;
            path = prior.mixed[path.rank];
        } else {
            if (path.rank < 0 || path.rank > repairSlot) return;
            path = prior.paths[path.rank];
        }
    }
    const Image* img = words.snapshot();
    auto& item = out.items[out.count];
    size_t t = 0, p = 0;
    while (size) {
        const auto& word = words.entry(img, sequence[--size]);
        size_t bytes = strlen(word.text), letters = strlen(word.reading);
        if (t + bytes >= sizeof(item.text) || p + letters + (p ? 1 : 0) >= sizeof(item.spelling)) return;
        memcpy(item.text + t, word.text, bytes);
        if (p) item.spelling[p++] = '\'';
        memcpy(item.spelling + p, word.reading, letters);
        t += bytes;
        p += letters;
    }
    item.consumed=length;
    item.score=origScore;
    item.text[t] = 0;
    item.spelling[p] = 0;
    for (int i = 0; i < out.count; ++i) {
        if (strcmp(item.text, out.items[i].text) == 0) return;
    }
    if(whole) out.whole|=1u<<out.count;
    ++out.count;
}

void Decoder::suggest(Results& out, bool standalone) const {
    out.anchored=out.common=false;
    out.whole=0;
    out.count = 0;
    if (!length) return;
    const Image* img = words.snapshot();
    const auto& index = words.dictionary(img, layout);
    const Frame& frame = frames[length];
    // Test the actual trie entries, before neural and UI reordering.
    // Only a direct spelling with three common words earns protected slots.
    if(layout==Layout::Letters && length>=4 && !locked && frame.node(length)) {
        const Node& node=index.nodes[frame.node(length)];
        if(node.exact>=3) {
            out.common=true;
            for(int i=0;i<3;i++)
                if(words.entry(img, index.ids[node.ids+i]).weight<65) out.common=false;
        }
    }
    bool standalonePair=false;
    // Whole dictionary matches are stable anchors. Rebuilding them from
    // smaller words must not win just because it collects more join bonuses.
    // This is a display preference only. All paths can extend on the next key.
    if(frame.node(length) && !frames[0].paths[0].context) {
        const Node& whole=index.nodes[frame.node(length)];
        for(unsigned k=0;k<whole.exact;++k) {
            unsigned id=index.ids[whole.ids+k];
            Word w=words.entry(img, id);
            if(!matches(0,w)) continue;
            if(w.count>1) {
                // Resolve only collisions between complete pairs. Never move a
                // single-character or longer anchor, or scan a very large bucket.
                standalonePair=standalone && layout==Layout::Digits && !locked && w.count==2 &&
                        whole.exact>=2 && whole.exact<=80 && !strchr(keys,39);
                int score=ranking::exact(w,layout);
                bool tied=false;
                if(standalonePair) {
                    score+=ranking::standaloneLift(w);
                    for(unsigned i=k+1;i<whole.exact;++i) {
                        unsigned other=index.ids[whole.ids+i];
                        Word next=words.entry(img, other);
                        int lift=ranking::standaloneLift(next);
                        if(!lift) continue;
                        int value=ranking::exact(next,layout)+lift;
                        if(value==score) tied=true;
                        if(value<=score) continue;
                        tied=false;
                        id=other;
                        w=next;
                        score=value;
                    }
                }
                emit({score,id,0,0},out);
                // Compare isolated words on the same scale. The later beam
                // also includes the grammar's initial-word bonus, which the
                // emitted anchor does not have. A genuine tie stays open.
                bool supportedPair=model && standalonePair && !tied &&
                        out.count==1 && ranking::standaloneLift(w)>0;
                // An explicit whole word, distinct from a completion or a
                // phrase stitched together from several readings.
                // On the full keyboard let the reranker resolve near-tied
                // homophones. A distinct exact winner needs no 4M pass.
                out.anchored=supportedPair || (w.count>=3 && out.count>0 && (layout==Layout::Digits ||
                        whole.exact==1 || w.weight>=words.entry(img, index.ids[whole.ids+1]).weight+8));
                // Reserve one slot for a frequent continuation of the exact
                // text AND reading. Never promote unrelated T9 collisions.
                if(!exactOnly && !locked && !strchr(keys,39)) {
                    int best=w.weight;
                    unsigned choice=0;
                    size_t bytes=strlen(w.reading);
                    for(unsigned j=0;j<whole.more;++j) {
                        unsigned next=index.ids[whole.ids+whole.exact+j];
                        const Word& longer=words.entry(img, next);
                        if(longer.weight<=best || longer.count<=w.count || longer.length-length>8) continue;
                        if(strncmp(longer.text,w.text,strlen(w.text)) ||
                           strncmp(longer.reading,w.reading,bytes) || longer.reading[bytes]!=39) continue;
                        best=longer.weight;
                        choice=next;
                    }
                    if(best>w.weight) emit({ranking::exact(words.entry(img, choice),layout),choice,0,0},out);
                }
            }
            break;
        }
    }
    Frame ranked;
    ranked.count = 0;
    for (int i = 0; i < frame.count; ++i) {
        Path p = frame.paths[i];
        // Match the anchor's prior on the other complete pair candidates.
        // Only modify the copy, so typing another digit discards the lift.
        if(standalonePair && !p.prev) p.score+=ranking::standaloneLift(words.entry(img, p.word));
        if (layout == Layout::Digits && p.prev && keys[p.prev-1] != 39) p.score += ranking::terminal(words.entry(img, p.word));
        if(model && model->ending && (!p.prev || keys[p.prev-1]!=39)) {
            History prior=frames[p.prev].paths[p.rank].context;
            if(prior) p.score+=model->ending(model->data,prior,words.entry(img, p.word));
        }
        ranked.insert(p);
    }

    if(exactOnly) {
        // Preserve the anchor and existing first path. The repair worker can
        // compare homophones from the same completed beam without a second search.
        int limit=layout==Layout::Letters ? 6 : 1;
        for(int i=0;i<ranked.count && out.count<limit;i++) emit(ranked.paths[i],out);
        return;
    }
    // Predict the unfinished last syllable, including when earlier words are complete.
    bool hasWholeWord=false;
    int bestWholeScore=-2147483647, bestWholeChars=0;
    if(frame.node(length)) {
        const Node& whole=index.nodes[frame.node(length)];
        for(unsigned k=0;k<whole.exact;++k) {
            Word w=words.entry(img, index.ids[whole.ids+k]);
            if(!matches(0,w)) continue;
            if(w.count>=2) {
                hasWholeWord=true;
                int sc=ranking::exact(w,layout)+(standalonePair?ranking::standaloneLift(w):0);
                if(sc>bestWholeScore) { bestWholeScore=sc; bestWholeChars=w.count; }
            }
        }
    }
    const bool shortWhole = hasWholeWord && bestWholeChars>=2 && bestWholeChars<=3 &&
            !locked && !strchr(keys,39);
    for (int start = length>48?length-48:0; start < length; ++start) {
        if (shortWhole && start > 0) continue;
        unsigned node = frame.node(length-start);
        if (!node || (!frames[start].count && (!frames[start].carried || frame.count))) continue;
        const auto& n = index.nodes[node];
        for (unsigned j = 0; j < n.more; ++j) {
            unsigned id = index.ids[n.ids + n.exact + j];
            const auto& word = words.entry(img, id);
            if (!matches(start, word)) continue;
            int missing = word.length - (length - start);
            int prefixRank=frames[start].count ? 0 : repairSlot;
            int score = frames[start].paths[prefixRank].score + ranking::completion(word, missing);
            // A longer phrase extending a complete multi-syllable entry should be
            // reachable before unrelated individual character combinations.
            bool cleanExt = false;
            if (start == 0 && n.exact && length >= 4) {
                for (unsigned k = 0; k < n.exact; ++k) {
                    const char* match = words.entry(img, index.ids[n.ids + k]).reading;
                    size_t bytes = strlen(match);
                    if (strchr(match, '\'') && !strncmp(match, word.reading, bytes)
                            && word.reading[bytes] == '\'') {
                        score = ranking::extension(word, missing);
                        cleanExt = true;
                        break;
                    }
                }
            }
            // For short whole words (2..3 chars), skip noisy mid-syllable or rare completions
            // (e.g. 吃饭按 for chifan, 怎么饿 for zenme).
            if (shortWhole && (!cleanExt || word.weight < 48)) continue;
            // Half weight on an unfinished word. Never use a cut as context.
            const History history=frames[start].paths[prefixRank].context;
            if(model && history && (!start || keys[start-1]!=39))
                score+=model->score(model->data,history,word)/2;
            ranked.insert({score, id, static_cast<int16_t>(start), static_cast<int8_t>(prefixRank)});
        }
    }

    // Only reuse the current key's fallback beam. It contains zero-hash
    // alternatives in stable order, so merging its best normalBeam paths
    // after the completions preserves their priority on ties.
    if(fallbackCount>=0) {
        for(int i=0;i<fallbackCount;++i) ranked.insert(fallback[i]);
    } else {
        abbreviate(ranked);
        repairs(ranked);
    }
    const bool covered = layout==Layout::Letters && graph.fullCover(length) && frame.count;
    // When full pinyin already matches an exact dictionary word or single syllable,
    // do not inject speculative mixed-shorthand paths (e.g. xinkule -> 洗内裤了).
    const bool suppressMixed = covered && frame.node(length) && index.nodes[frame.node(length)].exact > 0;
    if (!suppressMixed) {
        // Full-pinyin coverage keeps the exact Top-3 intact. Mixed paths may follow.
        int floorScore = ranked.count ? ranked.paths[0].score : -2147483647;
        if (covered && ranked.count >= 3) floorScore = ranked.paths[2].score;
        else if (covered && ranked.count) floorScore = ranked.paths[ranked.count - 1].score;
        for (int i = 0; i < frame.mixedCount; ++i) {
            Path p = frame.mixed[i];
            if (covered && p.score >= floorScore) p.score = floorScore - 1;
            ranked.insert(p);
        }
    }
    if(!frame.count && frame.carried) {
        const Path& extra=frame.paths[repairSlot];
        bool seen=false;
        for(int i=0;i<ranked.count;i++) {
            const Path& p=ranked.paths[i];
            if(p.word==extra.word && p.prev==extra.prev && p.rank==extra.rank) { seen=true; break; }
        }
        if(!seen) ranked.insert(extra);
    }
    // On short inputs (2..3 chars) that already match exact dictionary whole words:
    // keep the contextual/standalone #1 leader, prioritize exact whole-word homophones
    // ahead of compositional splits, and prune low-scoring filler splits (e.g. 吃反/吃凡,
    // 吗哈哈/那哈哈) so the candidate bar stays clean and surfaces prefix characters instead.
    if(shortWhole && ranked.count) {
        if(!out.count) emit(ranked.paths[0], out);
        // First emit all exact multi-char whole words from ranked in model/standalone order.
        for(int i=0;i<ranked.count;++i) {
            const Path& p=ranked.paths[i];
            if(p.prev) continue;
            const Word w=words.entry(img, p.word);
            if(w.count>=2 && w.length==length) emit(p, out);
        }
        // Then emit clean extensions and at most 1 close-scoring compositional split.
        const int splitLimit = 1;
        const int splitFloor = bestWholeScore - (layout==Layout::Digits ? 32 : 28);
        int splitsEmitted = 0;
        for(int i=0;i<ranked.count;++i) {
            const Path& p=ranked.paths[i];
            if(!p.prev) {
                emit(p, out);
                continue;
            }
            if(splitsEmitted < splitLimit && p.score >= splitFloor) {
                int before = out.count;
                emit(p, out);
                if(out.count > before) ++splitsEmitted;
            }
        }
        return;
    }
    // At a whole-word anchor, keep exact short dictionary alternatives in
    // model order before unrelated keypad splits. Leave explicit selections,
    // seeded input and an already pinned extension intact.
    if(layout==Layout::Digits && !locked && !frames[0].paths[0].context && out.count==1 &&
            length>=4 && length<=24 && ranked.count>2 && frame.node(length)) {
        const Node& whole=index.nodes[frame.node(length)];
        if(whole.exact>=2 && whole.exact<=32) {
            for(int i=0;i<ranked.count && out.count<3;++i) {
                const Path& p=ranked.paths[i];
                if(p.prev || p.score<ranked.paths[2].score-20) continue;
                Word w=words.entry(img, p.word);
                if(w.count<2 || w.count>4 || w.length!=length) continue;
                for(unsigned j=0;j<whole.exact;j++) if(index.ids[whole.ids+j]==p.word) {
                    emit(p,out);
                    break;
                }
            }
        }
    }
    for (int i = 0; i < ranked.count; ++i) emit(ranked.paths[i], out);
}

void Decoder::fuzzyExpand(Frame& frame) {
    const Image* img = words.snapshot();
    const auto& index = words.dictionary(img, Layout::Letters);
    auto isVowel = [](char c) {
        return c=='a'||c=='e'||c=='i'||c=='o'||c=='u'||c=='v';
    };
    auto isBoundaryBefore = [&](int pos, int start) {
        return pos == start || isVowel(keys[pos-1]) || keys[pos-1]=='n' || keys[pos-1]=='g';
    };
    constexpr int maxEdits = 2;
    struct State { unsigned node; int pos, edits; };
    int from = length > 18 ? length - 18 : 0;
    for (int start = from; start < length; ++start) {
        const Frame& prefix = frames[start];
        if (!prefix.count) continue;
        bool hasCut = false;
        for (int k = start; k < length; ++k) if (keys[k] == '\'') { hasCut = true; break; }
        if (hasCut) continue;
        const bool contextual = model && (start ? keys[start-1] != 39 : prefix.paths[0].context != 0);
        const int prefixN = prefix.count < 8 ? prefix.count : 8;
        State stack[64];
        int sp = 0;
        stack[sp++] = {0, start, 0};
        int budget = 96;
        while (sp && budget > 0) {
            State cur = stack[--sp];
            --budget;
            if (cur.pos == length) {
                if (!cur.edits || !cur.node) continue;
                const Node& n = index.nodes[cur.node];
                if (!n.exact) continue;
                unsigned limit = n.exact < 8 ? n.exact : 8;
                int penalty = 20 * cur.edits;
                for (unsigned j = 0; j < limit; ++j) {
                    unsigned id = index.ids[n.ids + j];
                    const Word& w = words.entry(img, id);
                    if (!matches(start, w)) continue;
                    int gain = ranking::exact(w, layout) - penalty;
                    if (!start && !locked && model && model->initial && !prefix.paths[0].context)
                        gain += model->initial(model->data, w);
                    uint64_t suffix = 0, scale = 1;
                    for (int b = 0; b < w.count * 3; ++b) {
                        suffix = suffix * 257 + static_cast<unsigned char>(w.text[b]);
                        scale *= 257;
                    }
                    for (int i = 0; i < prefixN; ++i) {
                        const Path& prev = prefix.paths[i];
                        int value = prev.score + gain;
                        History prior = contextual ? prev.context : 0;
                        if (prior) value += model->score(model->data, prior, w);
                        Path p{value, id, static_cast<int16_t>(start), static_cast<int8_t>(i)};
                        p.fingerprint = prev.fingerprint * scale + suffix;
                        if (model) {
                            p.context = model->advance(model->data, prior, w);
                            frame.retain(p.context << 1, p);
                        }
                        frame.insert(p);
                    }
                }
                continue;
            }
            char c = keys[cur.pos];
            unsigned exact = index.step(cur.node, c);
            if (exact && sp < 64) stack[sp++] = {exact, cur.pos + 1, cur.edits};
            if (cur.edits >= maxEdits) continue;
            if ((fuzzyMask & kFuzzyZh) && isBoundaryBefore(cur.pos, start) && (c=='z'||c=='c'||c=='s')) {
                // Insert 'h': z/c/s -> zh/ch/sh
                if (cur.pos + 1 == length || keys[cur.pos + 1] != 'h') {
                    unsigned n1 = index.step(cur.node, c);
                    unsigned n2 = n1 ? index.step(n1, 'h') : 0;
                    if (n2 && sp < 64) stack[sp++] = {n2, cur.pos + 1, cur.edits + 1};
                }
                // Delete 'h': zh/ch/sh -> z/c/s
                if (cur.pos + 1 < length && keys[cur.pos + 1] == 'h') {
                    unsigned n1 = index.step(cur.node, c);
                    if (n1 && sp < 64) stack[sp++] = {n1, cur.pos + 2, cur.edits + 1};
                }
            }
            if ((fuzzyMask & kFuzzyNg) && cur.pos > start && c == 'n') {
                char prev = keys[cur.pos - 1];
                if (prev=='a'||prev=='e'||prev=='i') {
                    // Insert 'g': an/en/in -> ang/eng/ing
                    if (cur.pos + 1 == length || keys[cur.pos + 1] != 'g') {
                        unsigned n1 = index.step(cur.node, 'n');
                        unsigned n2 = n1 ? index.step(n1, 'g') : 0;
                        if (n2 && sp < 64) stack[sp++] = {n2, cur.pos + 1, cur.edits + 1};
                    }
                    // Delete 'g': ang/eng/ing -> an/en/in
                    if (cur.pos + 1 < length && keys[cur.pos + 1] == 'g') {
                        unsigned n1 = index.step(cur.node, 'n');
                        if (n1 && sp < 64) stack[sp++] = {n1, cur.pos + 2, cur.edits + 1};
                    }
                }
            }
            if ((fuzzyMask & kFuzzyNl) && isBoundaryBefore(cur.pos, start) &&
                    cur.pos + 1 < length && isVowel(keys[cur.pos + 1]) && (c=='n'||c=='l')) {
                unsigned n1 = index.step(cur.node, c == 'n' ? 'l' : 'n');
                if (n1 && sp < 64) stack[sp++] = {n1, cur.pos + 1, cur.edits + 1};
            }
            if ((fuzzyMask & kFuzzyFh) && isBoundaryBefore(cur.pos, start) &&
                    !(cur.pos > start && (keys[cur.pos-1]=='z'||keys[cur.pos-1]=='c'||keys[cur.pos-1]=='s')) &&
                    (c=='f'||c=='h')) {
                unsigned n1 = index.step(cur.node, c == 'f' ? 'h' : 'f');
                if (n1 && sp < 64) stack[sp++] = {n1, cur.pos + 1, cur.edits + 1};
            }
        }
    }
}

void Decoder::mix(Frame& frame) {
    const Image* img = words.snapshot();
    auto initial=[](char c) {
        return c=='b'||c=='p'||c=='m'||c=='f'||c=='d'||c=='t'||c=='n'||c=='l'||c=='g'||c=='k'||
               c=='h'||c=='j'||c=='q'||c=='x'||c=='r'||c=='z'||c=='c'||c=='s'||c=='y'||c=='w';
    };
    if(length>=1 && initial(keys[length-1])) graph.connectAbbrev(length-1,length);
    if(length>=2 && keys[length-1]=='h' && (keys[length-2]=='z'||keys[length-2]=='c'||keys[length-2]=='s'))
        graph.connectAbbrev(length-2,length);

    auto reachable=[&](int start) {
        return start==0 || frames[start].count || frames[start].mixedCount || frames[start].carried;
    };
    auto offer=[&](int start,unsigned id,int abbrevSyllables,bool digraph) {
        if(!reachable(start)) return;
        Word word=words.entry(img, id);
        if(!matches(start,word)) return;
        const Frame& prefix=frames[start];
        bool single=word.count==1;
        int gain=ranking::abbrev(word,abbrevSyllables,single,digraph && single);
        uint64_t suffix=0, scale=1;
        for(int j=0;j<word.count*3;j++) {
            suffix=suffix*257+static_cast<unsigned char>(word.text[j]);
            scale*=257;
        }
        auto emitPrefix=[&](int base,int rank,bool predMixed,uint64_t fingerprint,History prior) {
            Path p{base+gain, id, static_cast<int16_t>(start), static_cast<int8_t>(rank)};
            p.setMixed(predMixed);
            p.fingerprint=fingerprint*scale+suffix;
            if(model) p.context=model->advance(model->data, prior, word);
            frame.insertMixed(p);
        };
        if(!start) {
            History seed=frames[0].paths[0].context;
            int base=0;
            if(model && seed) base+=model->score(model->data, seed, word);
            else if(!locked && model && model->initial) base+=model->initial(model->data, word);
            emitPrefix(base,0,false,0,seed);
            return;
        }
        int exactN=prefix.count<12?prefix.count:12;
        for(int i=0;i<exactN;i++) {
            int base=prefix.paths[i].score;
            if(model && prefix.paths[i].context)
                base+=model->score(model->data, prefix.paths[i].context, word);
            emitPrefix(base, i, false, prefix.paths[i].fingerprint, prefix.paths[i].context);
        }
        int mixedN=prefix.mixedCount<16?prefix.mixedCount:16;
        for(int i=0;i<mixedN;i++) {
            int base=prefix.mixed[i].score;
            if(model && prefix.mixed[i].context)
                base+=model->score(model->data, prefix.mixed[i].context, word);
            emitPrefix(base, i, true, prefix.mixed[i].fingerprint, prefix.mixed[i].context);
        }
        if(!exactN && !mixedN && prefix.carried)
            emitPrefix(prefix.paths[repairSlot].score, repairSlot, false, 0, 0);
    };

    int from=length>24?length-24:0;
    for(int start=from; start<length; ++start) {
        if(!reachable(start) || keys[start]<'a' || keys[start]>'z') continue;
        bool spanCover=true;
        {
            bool ok[25]{};
            ok[0]=true;
            int spanLen=length-start;
            for(int i=0;i<spanLen;i++) if(ok[i])
                for(int len=1;len<=6 && i+len<=spanLen;len++)
                    if(graph.has(start+i, start+i+len)) ok[i+len]=true;
            spanCover=ok[spanLen];
        }
        if(spanCover) continue;
        // Enumerate full/abbrev edge paths, then look up the complete onset signature.
        struct Step { int pos, chars, abbrev; char sig[8]; int cut[7]; unsigned char edge[6]; };
        Step stack[48];
        int sp=0;
        Step root{};
        root.pos=start;
        root.cut[0]=start;
        stack[sp++]=root;
        int seen=0;
        char seenSig[16][8]{};
        while(sp && seen<16) {
            Step cur=stack[--sp];
            if(cur.pos==length) {
                if(!cur.abbrev || cur.chars<2 || cur.chars>6) continue;
                bool dup=false;
                for(int s=0;s<seen;s++) if(!strcmp(seenSig[s], cur.sig)) dup=true;
                if(dup) continue;
                memcpy(seenSig[seen++], cur.sig, 8);
                unsigned count=0;
                auto rows=words.signature(img, cur.sig, count);
                // Cap matched candidates rather than raw signature rows so full-syllable
                // constraints (e.g. sheng+b or sh+bing) are not crowded out by top-32 initials.
                unsigned scanLimit=count<256?count:256;
                unsigned matchLimit=cur.abbrev<cur.chars?16u:24u;
                unsigned matched=0;
                for(unsigned i=0;i<scanLimit && matched<matchLimit;i++) {
                    Word word=words.entry(img, rows[i].id);
                    if(word.count!=cur.chars) continue;
                    bool ok=true, digraph=false;
                    int abbrevN=0;
                    for(int s=0;s<cur.chars && ok;s++) {
                        const char* py=words.syllable(img, word.syllables[s]);
                        int a=cur.cut[s], b=cur.cut[s+1];
                        if(cur.edge[s]) {
                            int size=b-a;
                            if(size==2 && py[1]=='h' && (py[0]=='z'||py[0]=='c'||py[0]=='s') &&
                               keys[a]==py[0] && keys[a+1]=='h') digraph=true;
                            else if(!(size==1 && keys[a]==py[0])) ok=false;
                            ++abbrevN;
                        } else if(b-a!=int(strlen(py)) || memcmp(keys+a, py, size_t(b-a))) ok=false;
                    }
                    if(ok && abbrevN) { offer(start, rows[i].id, abbrevN, digraph); ++matched; }
                }
                continue;
            }
            if(cur.chars>=6) continue;
            auto push=[&](int next, unsigned char abbrev) {
                if(sp>=48 || next>length) return;
                Step nxt=cur;
                nxt.sig[nxt.chars]=keys[cur.pos];
                nxt.cut[nxt.chars]=cur.pos;
                nxt.edge[nxt.chars]=abbrev;
                nxt.chars++;
                nxt.cut[nxt.chars]=next;
                nxt.abbrev+=abbrev;
                nxt.pos=next;
                stack[sp++]=nxt;
            };
            if(graph.hasAbbrev(cur.pos, cur.pos+1)) push(cur.pos+1, 1);
            if(cur.pos+2<=length && graph.hasAbbrev(cur.pos, cur.pos+2)) push(cur.pos+2, 1);
            for(int len=1; len<=6 && cur.pos+len<=length; ++len)
                if(graph.has(cur.pos, cur.pos+len)) push(cur.pos+len, 0);
        }
    }
    // Single-character fallback runs after word signatures so it cannot flood the beam.
    for(int start=from; start<length; ++start) {
        if(!reachable(start) || keys[start]<'a' || keys[start]>'z') continue;
        int span=length-start;
        if(!((span==1 && initial(keys[start]) && !graph.has(start,length)) ||
             (span==2 && graph.hasAbbrev(start,length) && !graph.has(start,length)))) continue;
        unsigned n=0;
        const uint32_t* ids = span==2 ? words.topDigraph(img, keys[start], n) : words.topChars(img, keys[start], n);
        for(unsigned i=0;i<n;i++) offer(start, ids[i], 1, span==2);
    }
}

// Resolve exact phonetic input first. A pinned reading or manual cut
// prevents any shorthand from jumping across the user's decision.
void Decoder::abbreviate(Frame& ranked) const {
    if(locked || length<2 || length>=48 || strchr(keys,39)) return;
    const Image* img = words.snapshot();
    const Frame& frame=frames[length];
    if(layout==Layout::Digits) {
        words.shortcuts().match(keys,length,[&](unsigned id) {
            const Word w=words.entry(img, id);
            if(w.length<=length) return;
            int score=ranking::exact(w,layout)-18;
            // Short numeric sequences have many legitimate full readings.
            // Preserve their best exact path and offer abbreviations below it.
            if(frame.count && score>=frame.paths[0].score) score=frame.paths[0].score-1;
            ranked.insert({score,id,0,0});
        });
        return;
    }
    // Do not inject 2-letter/partial shorthands when the typed letters already match
    // an exact single syllable or dictionary word (e.g. ne -> 女儿, le -> 绿萼, shangban -> 是航班).
    if(frame.node(length) && words.dictionary(img, layout).nodes[frame.node(length)].exact > 0) return;
    unsigned visited=0;
    int budget=4096;
    for(int split=1;split<=6 && split<length && budget>0;++split) {
        if(split>1 && !graph.has(0,split) && !(split==2 && keys[1]=='h' &&
                (keys[0]=='z'||keys[0]=='c'||keys[0]=='s'))) continue;
        unsigned bit=1u<<(keys[split]-'a');
        if(visited&bit) continue;
        visited|=bit;
        unsigned count=0;
        auto ids=words.initials(img, keys[0],keys[split],count);
        for(unsigned i=0;i<count && budget>0;++i,--budget) {
            const InitialMatch& item=ids[i];
            if(length<item.minimum || length>=item.full) continue;
            // Key two can only be the next initial or part of syllable one.
            if(keys[1]!=keys[split] && keys[1]!=item.second) continue;
            Word word=words.entry(img, item.id);
            // Each bit is a reachable raw-key offset. Never enumerate all 2^N
            // combinations of long and abbreviated syllables.
            uint64_t positions=1;
            for(int k=0;k<word.count && positions;k++) {
                uint64_t next=0;
                const char* py=words.syllable(img, word.syllables[k]);
                int size=int(strlen(py));
                while(positions) {
                    int at=__builtin_ctzll(positions);
                    positions&=positions-1;
                    if(at>=length || keys[at]!=*py) continue;
                    next|=1ULL<<(at+1);
                    if(size>2 && py[1]=='h' && at+1<length && keys[at+1]=='h' &&
                            (py[0]=='z'||py[0]=='c'||py[0]=='s')) next|=1ULL<<(at+2);
                    if(size>1 && at+size<=length && !memcmp(keys+at,py,size))
                        next|=1ULL<<(at+size);
                }
                positions=next;
            }
            if(!(positions&(1ULL<<length))) continue;
            int score=ranking::exact(word,layout)-18;
            // A complete reading takes precedence over shorthand.
            if(frame.count && score>=frame.paths[0].score) score=frame.paths[0].score-1;
            ranked.insert({score,item.id,0,0});
        }
    }
}

void Decoder::repairs(Frame& ranked) const {
    const Image* img = words.snapshot();
    const auto& index=words.dictionary(img, layout);
    const auto& frame=frames[length];
    // A repair consumes one entire dictionary phrase, optionally after a valid
    // prefix. Never repair across a user decision or a known full-word prefix.
    if (length >= 4 && !frame.node(length)) {
        // For an unrecognised keypad code, offer one nearby whole word.
        // Keep the main path intact: a single wrong digit still maps to
        // many perfectly valid syllables. Never carry this guess forward.
        const bool keypad=layout==Layout::Digits && (length>=6 || !ranked.count) && length<=18 &&
                !locked && !strchr(keys,39) && !frames[0].paths[0].context;
        Path fallback{-1000000,0,0,0};
        auto offer = [&](unsigned node, int start, int penalty) {
            if (!node) return;
            const Node& n = index.nodes[node];
            for (unsigned j = 0; j < n.exact && j < 4; ++j) {
                unsigned id = index.ids[n.ids + j];
                const Word& word = words.entry(img, id);
                if (!strchr(word.reading, 39)) continue;
                int score = frames[start].paths[0].score + ranking::repair(word) - penalty;
                if (penalty && frame.count && score >= frame.paths[0].score) score = frame.paths[0].score - 1;
                ranked.insert({score, id, static_cast<int16_t>(start), 0});
            }
        };
        for (int start = length-4; start >= locked && length-start<=49; --start) {
            if (keys[start] == 39) break;
            if (!frames[start].count || frame.node(length-start)) continue;
            if (start && (layout == Layout::Digits || frame.count)) continue;
            unsigned prefix = 0;
            for (int at = start; at < length; ++at) {
                char c = keys[at];
                if (c == 39) break;
                auto finish = [&](unsigned node, int next, int penalty) {
                    for (int i=next; node && i<length; ++i) node = index.step(node, keys[i]);
                    offer(node, start, penalty);
                };
                if(keypad && !start) {
                    auto check=[&](unsigned node,int next,int cost) {
                        for(int i=next;node && i<length;++i) node=index.step(node,keys[i]);
                        if(!node) return;
                        const Node& hit=index.nodes[node];
                        for(unsigned i=0;i<hit.exact && i<4;++i) {
                            unsigned id=index.ids[hit.ids+i];
                            Word w=words.entry(img, id);
                            if(w.count<2 || w.weight<45) continue;
                            int score=ranking::repair(w)+w.digitBias-cost;
                            if(score>fallback.score) fallback={score,id,0,0};
                        }
                    };
                    const Node& n=index.nodes[prefix];
                    for(unsigned j=n.arcs;j<n.arcs+n.degree;++j) {
                        const auto& arc=index.arcs[j];
                        int diff=arc.symbol-c;
                        if(diff<0) diff=-diff;
                        if(diff==3 || (diff==1 && (arc.symbol-'1')/3==(c-'1')/3))
                            check(arc.child,at+1,0);
                        if(at) check(arc.child,at,8); // missing internal key
                    }
                }
                if (at+1 < length && c == keys[at+1]) {
                    finish(index.step(prefix, c), at+2, 0);
                } else if (layout == Layout::Letters && at+1 < length) {
                    unsigned node = index.step(prefix, keys[at+1]);
                    if (node) finish(index.step(node, c), at+2, 0);
                }
                // Adjacent-letter substitution is a last resort. The keypad is
                // already ambiguous, so it has no such correction.
                if (layout == Layout::Letters && length-start >= 5) {
                    const Node& n = index.nodes[prefix];
                    for (unsigned j=n.arcs; j<n.arcs+n.degree; ++j) {
                        const auto& arc = index.arcs[j];
                        const int cost=proximity(c,arc.symbol);
                        if(!cost) continue;
                        finish(arc.child,at+1,cost);
                        // A second slip can be several keys later. Follow the
                        // intervening literal path only while it survives.
                        // Never chain two speculative words or rescore a
                        // valid parse, a partial word or a selected segment.
                        if(start || frame.count || length<6 || length>16 || at+1>=length) continue;
                        unsigned via=arc.child;
                        for(int b=at+1;via && b<length;++b) {
                            const Node& next=index.nodes[via];
                            for(unsigned k=next.arcs;k<next.arcs+next.degree;++k) {
                                const auto& second=index.arcs[k];
                                const int other=proximity(keys[b],second.symbol);
                                if(other) finish(second.child,b+1,cost+other+(b==at+1?12:18));
                            }
                            via=index.step(via,keys[b]);
                        }
                    }
                }
                prefix = index.step(prefix, c);
                if (!prefix) break;
            }
        }
        if(keypad && fallback.score>-1000000) {
            int keep=frame.count && ranked.count>1 ? 2 : ranked.count ? 1 : 0;
            if(keep && fallback.score>=ranked.paths[keep-1].score)
                fallback.score=ranked.paths[keep-1].score-1;
            ranked.insert(fallback);
        }
    }
}
}
