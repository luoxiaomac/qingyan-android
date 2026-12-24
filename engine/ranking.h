// SPDX-License-Identifier: LicenseRef-MITNC-1.0
#pragma once
#include "lexicon.h"

// Scoring rules only. Per-reading priorities come from the data module.
namespace ink::ranking {
inline int exact(const Word& w, Layout layout) {
    return w.weight - 124 + (layout == Layout::Digits ? w.digitBias : 0);
}
// Weak grammatical evidence applies only to adjacent tokens in the same span.
// A standalone key and an explicit separator must keep their normal order.
constexpr int maxJoin = 12;
inline int join(const Word& left, const Word& right) {
    return (left.categories & 1) && (right.categories & 2) ? maxJoin : 0;
}

// Sentence-final particles get a modest conversational prior only at the current end.
// Do not carry this preference into cached prefixes as more keys arrive.
inline int terminal(const Word& word) {
    return (word.categories & 4) ? 5 : 0;
}

inline int completion(const Word& w, int remaining) {
    return w.weight - 166 - 9 * remaining;
}
inline int extension(const Word& w, int remaining) {
    return w.weight - 149 - 4 * remaining;
}
inline int repair(const Word& w) {
    return w.weight - 165;
}
// Mixed and shorthand paths stay below a complete full-pinyin parse.
// Tuned only on the frozen Dev set; Blind must not feed these constants.
constexpr int abbrevWord = 18;
constexpr int abbrevChar = 32;
constexpr int abbrevDigraph = 12;
inline int abbrev(const Word& w, int abbrevSyllables, bool single, bool digraph) {
    int penalty = single ? abbrevChar : abbrevWord;
    if (digraph) penalty = abbrevDigraph;
    if (abbrevSyllables > 1) penalty += (abbrevSyllables - 1) * 6;
    return exact(w, Layout::Letters) - penalty;
}
}
