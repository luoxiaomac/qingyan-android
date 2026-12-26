// SPDX-License-Identifier: LicenseRef-MITNC-1.0
#pragma once
#include "decoder.h"
#include <atomic>
#include <stddef.h>

namespace ink {
struct Word {
    const char *text, *reading;
    int weight, length, digitBias, categories;
    const uint16_t *syllables;
    int count;
};
struct Node { uint32_t arcs, ids, degree, exact, more; };
struct Arc { char symbol; uint32_t child; };
struct Trie {
    const Node *nodes;
    const Arc *arcs;
    const uint32_t *ids;
    unsigned step(unsigned node, char ch) const {
        const Node& n = nodes[node];
        for (unsigned i=n.arcs; i<n.arcs+n.degree; ++i)
            if (arcs[i].symbol==ch) return arcs[i].child;
        return 0;
    }
};
// An opened dictionary is immutable and outlives its decoder. Descriptors
// stay with their callers. Only the small default is shared across sessions.
// Reject impossible mixed spellings without fetching scattered word and
// syllable records. Each row is eight bytes in the contiguous initials index.
struct InitialMatch {
    uint32_t id;
    uint8_t minimum,full;
    char second;
};
// Open-time mixed index. signature[] is the full onset string, e.g. fm / xy / zsyh.
struct MixedEntry {
    uint32_t id;
    uint8_t chars;
    char signature[8];
};
struct Image;
class KeypadShortcuts;
class Dictionary {
    std::atomic<Image*> data{nullptr};
    bool openImage(int fd,int64_t first,int64_t size,const char* privatePath);
public:
    Dictionary()=default;
    Dictionary(const Dictionary&)=delete;
    Dictionary& operator=(const Dictionary&)=delete;
    ~Dictionary();
    // cachePath is permitted only for an immutable APK and app-private index.
    bool map(int fd, int64_t first, int64_t size,const char* cachePath=nullptr);
    bool load(const char* path);
    // Only for immutable, app-private slots. Never pass a caller-supplied path.
    bool loadPrivate(const char* path);
    bool ready() const { return data.load(std::memory_order_acquire)!=nullptr; }
    unsigned size() const;
    bool ordered(Layout layout) const;
    const Trie& dictionary(Layout layout) const;
    Word entry(unsigned id) const;
    const KeypadShortcuts& shortcuts() const;
    // Secondary index for full-keyboard initial/full syllable mixtures.
    const InitialMatch* initials(char first,char second,unsigned& count) const;
    const MixedEntry* signature(const char* key,unsigned& count) const;
    const uint32_t* topChars(char initial,unsigned& count) const;
    const uint32_t* topDigraph(char first,unsigned& count) const;
    const char* syllable(uint16_t id) const;
};
inline bool mapDictionary(int fd,int64_t first,int64_t size) { return builtin().map(fd,first,size); }
inline bool loadDictionary(const char* path) { return builtin().load(path); }
inline bool dictionaryReady() { return builtin().ready(); }
bool validateDictionary(const void* data, size_t size);
}
