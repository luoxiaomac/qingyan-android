#!/usr/bin/env python3
# SPDX-License-Identifier: LicenseRef-MITNC-1.0
"""Freeze mixed-pinyin Dev/Blind sets from public LCCC dialogue before engine edits."""
from hashlib import sha256
from pathlib import Path
import argparse
import gzip
import json
import random
import re

ROOT = Path(__file__).resolve().parents[1]
HAN = re.compile(r"[一-鿿]+")
SEED_DEV = 2026122501
SEED_BLIND = 2026122502


def load_lexicon():
    words = set()
    phrases = {}
    default = {}
    max_len = 1
    for line in (ROOT / "data/han.txt").read_text(encoding="utf8").splitlines():
        if not line or line.startswith("#"):
            continue
        py, chars = line.split()
        for ch in chars:
            default.setdefault(ch, py)
    for name in ("dictionary.tsv", "chat.tsv"):
        for line in (ROOT / "data" / name).read_text(encoding="utf8").splitlines():
            if not line or line.startswith("#"):
                continue
            word, spelling, *_ = line.split("\t")
            words.add(word)
            parts = spelling.replace("'", " ").split()
            if len(parts) == len(word) and all(p.isascii() and p.isalpha() for p in parts):
                phrases.setdefault(word, parts)
                if len(word) > max_len:
                    max_len = len(word)
    return words, phrases, default, max_len


def reading(text, phrases, default, max_len):
    out = []
    i = 0
    while i < len(text):
        hit = None
        upper = min(max_len, len(text) - i)
        for width in range(upper, 1, -1):
            parts = phrases.get(text[i:i + width])
            if parts:
                hit = parts
                break
        if hit:
            out.extend(hit)
            i += len(hit)
            continue
        py = default.get(text[i])
        if not py:
            return None
        out.append(py)
        i += 1
    return out


def initials(py, keep_digraph):
    if keep_digraph and py[:2] in ("zh", "ch", "sh"):
        return py[:2]
    return py[0]


def mixed_keys(syllables, rng):
    flags = [rng.randrange(2) == 0 for _ in syllables]
    if all(flags) or not any(flags):
        flags[rng.randrange(len(flags))] ^= True
    keys = []
    for full, py in zip(flags, syllables):
        keys.append(py if full else initials(py, rng.randrange(3) != 0))
    return "".join(keys)


def jianpin_keys(syllables, rng):
    return "".join(initials(py, rng.randrange(2) == 0) for py in syllables)


def sentences(path):
    seen = set()
    rows = []
    with gzip.open(path, "rt", encoding="utf8") as source:
        for line in source:
            dialog = json.loads(line)
            for turn in dialog:
                text = "".join(HAN.findall(turn.replace(" ", "")))
                if 2 <= len(text) <= 16 and text not in seen:
                    seen.add(text)
                    rows.append(text)
    return rows


def spans(text, rng):
    out = []
    for width in range(2, 7):
        if len(text) < width:
            continue
        start = rng.randrange(0, len(text) - width + 1)
        out.append(text[start:start + width])
    if 2 <= len(text) <= 6:
        out.append(text)
    return out


def take(items, n, rng):
    pool = list(items)
    rng.shuffle(pool)
    if len(pool) < n:
        raise SystemExit(f"need {n} items, have {len(pool)}")
    return pool[:n]


def emit(path, rows):
    path.write_text("".join("\t".join(row) + "\n" for row in rows), encoding="utf8")


def build_split(name, phrases, lexicon, default, max_len, rng, quotas):
    usable = []
    for text, syllables in phrases:
        if reading(text, lexicon, default, max_len) == syllables:
            usable.append((text, syllables))
    rng.shuffle(usable)
    rows = []

    def fill(kind, pool, n, keys_of):
        seen = set()
        got = 0
        for text, syllables in take(pool, len(pool), rng):
            if text in seen:
                continue
            keys = keys_of(syllables)
            if not keys:
                continue
            seen.add(text)
            rows.append((name, kind, keys, text, "1" if text not in WORDS else "0", str(len(text))))
            got += 1
            if got == n:
                return
        raise SystemExit(f"{name} {kind}: need {n}, have {got}")

    fill("full", [(t, s) for t, s in usable if 2 <= len(t) <= 16], quotas["full"], lambda s: "".join(s))
    fill("jian", [(t, s) for t, s in usable if 2 <= len(t) <= 8], quotas["jian"], lambda s: jianpin_keys(s, rng))
    mixed_oov = [(t, s) for t, s in usable if 2 <= len(t) <= 6 and t not in WORDS]
    mixed_iv = [(t, s) for t, s in usable if 2 <= len(t) <= 6 and t in WORDS]
    oov_n = int(round(quotas["mixed"] * 0.55))
    fill("mixed", mixed_oov, oov_n, lambda s: mixed_keys(s, rng))
    fill("mixed", mixed_iv, quotas["mixed"] - oov_n, lambda s: mixed_keys(s, rng))
    fill("neg", [(t, s) for t, s in usable if 4 <= len(t) <= 12], quotas["neg"], lambda s: "".join(s))
    return rows


WORDS = set()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--corpus", default=str(Path.home() / "develop/input_method/.cache/corpus/lccc_base_valid.jsonl.gz"))
    parser.add_argument("--out", default=str(ROOT / "tests/device"))
    args = parser.parse_args()
    global WORDS
    WORDS, lexicon, default, max_len = load_lexicon()
    raw = sentences(args.corpus)
    annotated = []
    for text in raw:
        syllables = reading(text, lexicon, default, max_len)
        if syllables and all(1 <= len(py) <= 6 for py in syllables):
            annotated.append((text, syllables))
    # Split sentences first so Dev/Blind share neither sentences nor extracted phrases.
    annotated.sort(key=lambda item: sha256(item[0].encode()).hexdigest())
    mid = len(annotated) // 2
    left, right = annotated[:mid], annotated[mid:]
    rng_dev = random.Random(SEED_DEV)
    rng_blind = random.Random(SEED_BLIND)
    rng_dev.shuffle(left)
    rng_blind.shuffle(right)

    def phrase_bank(rows, rng):
        bank = {}
        for text, _ in rows:
            for span in spans(text, rng):
                syllables = reading(span, lexicon, default, max_len)
                if syllables:
                    bank[span] = syllables
        return list(bank.items())

    dev_phrases = phrase_bank(left, rng_dev)
    blind_phrases = phrase_bank(right, rng_blind)
    overlap = {t for t, _ in dev_phrases} & {t for t, _ in blind_phrases}
    dev_phrases = [(t, s) for t, s in dev_phrases if t not in overlap]
    blind_phrases = [(t, s) for t, s in blind_phrases if t not in overlap]
    quotas = {"full": 400, "jian": 200, "mixed": 400, "neg": 200}
    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    emit(out / "mixed_dev.tsv", build_split("dev", dev_phrases, lexicon, default, max_len, rng_dev, quotas))
    emit(out / "mixed_blind.tsv", build_split("blind", blind_phrases, lexicon, default, max_len, rng_blind, quotas))
    sums = []
    for name in ("mixed_dev.tsv", "mixed_blind.tsv"):
        digest = sha256((out / name).read_bytes()).hexdigest()
        sums.append(f"{digest}  {name}")
    (out / "mixed_SHA256SUMS").write_text("\n".join(sums) + "\n", encoding="utf8")
    print("sentences", len(annotated), "dev_phrases", len(dev_phrases), "blind_phrases", len(blind_phrases))
    print("overlap_removed", len(overlap))
    print("\n".join(sums))


if __name__ == "__main__":
    main()
