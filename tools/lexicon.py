# SPDX-License-Identifier: LicenseRef-MITNC-1.0
"""Build compact, read-only lookup tables. No downloads or system dictionaries."""
import bisect
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
KEYPAD = str.maketrans("abcdefghijklmnopqrstuvwxyz", "22233344455566677778889999")


def lines(name, folder):
    for line in (folder / name).read_text(encoding="utf-8").splitlines():
        if line.strip() and not line.startswith("#"):
            yield line.split()


def read_words(folder=ROOT / "data"):
    words, seen, syllables = [], set(), {}
    scores = {}
    if (folder / "scores.tsv").is_file():
        for word, py, base, numeric in lines("scores.tsv", folder):
            if (word, py) in scores or not -15 <= int(numeric) <= 15:
                raise ValueError(f"Invalid score for {word}/{py}")
            scores[word, py] = int(base), int(numeric)

    def add(text, spelling):
        weight, bias = scores.pop((text, spelling), (64 if len(text) == 1 else 80, 0))
        if not re.fullmatch("[一-鿿]+", text) or not 0 < weight < 110:
            raise ValueError((text, weight))
        code = spelling.replace("'", "")
        if (text, code) in seen or len(code) > 48:
            raise ValueError(f"Duplicate or oversized word {text} {code}")
        words.append((text, spelling, weight, bias))
        seen.add((text, code))

    for py, chars in lines("han.txt", folder):
        if py in syllables or not re.fullmatch("[a-z]{1,6}", py):
            raise ValueError(py)
        syllables[py] = chars
        for ch in chars:
            add(ch, py)
    for text, spelling in lines("phrases.txt", folder):
        parts = spelling.split("'")
        if len(parts) != len(text) or any(c not in syllables.get(p, "") for c, p in zip(text, parts)):
            raise ValueError(f"Check pronunciation {text}/{spelling}")
        add(text, spelling)
    if scores:
        raise ValueError(f"Unknown reading in scores: {next(iter(scores))}")
    if not words:
        raise ValueError("Empty vocabulary")
    return words


def index(words, numeric):
    # Node = outgoing edges, terminal ids, bounded list of strict completions.
    costs = [len(py.replace("'", ""))*9-w for _,py,w,_ in words]
    nodes = [({}, [], [])]
    for i, (_, spelling, _, _) in enumerate(words):
        key = spelling.replace("'", "")
        if numeric:
            key = key.translate(KEYPAD)
        at = 0
        for ch in key:
            edges, _, possible = nodes[at]
            # Keep the eight best descendants, never all words passing a node.
            # Ties preserve the original source order.
            keycost = (costs[i], i)
            if len(possible) < 8 or keycost < possible[-1]:
                bisect.insort(possible, keycost)
                if len(possible) > 8:
                    possible.pop()
            if ch not in edges:
                edges[ch] = len(nodes)
                nodes.append(({}, [], []))
            at = edges[ch]
        nodes[at][1].append(i)
    offsets, arcs, ids = [], [], []
    for outgoing, ends, completions in nodes:
        ends.sort(key=lambda i: -words[i][2] - (words[i][3] if numeric else 0))
        best = [i for _,i in completions]
        offsets.append((len(arcs), len(ids), len(outgoing), len(ends), len(best)))
        arcs.extend(sorted(outgoing.items()))
        ids.extend(ends + best)
    return offsets, arcs, ids


def categories(text):
    # Structural flags, independent of either keyboard and of the weights file.
    flags = int(text[-1] in "零一二两三四五六七八九十百千万几每这那哪")
    if len(text) == 1:
        if text in "个只件本台份位杯条点张次辆双把块家支封颗片座间天分钟岁米斤遍套种":
            flags |= 2
        if text in "了嘛吗呢吧呀啦啊哇哦呗喽咯":
            flags |= 4
    return flags
