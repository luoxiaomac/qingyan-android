#!/usr/bin/env python3
# SPDX-License-Identifier: LicenseRef-MITNC-1.0
"""Freeze context-aware Dev/Blind sets from public LCCC dialogues."""
from hashlib import sha256
from pathlib import Path
import argparse
import gzip
import json
import random
import re

ROOT = Path(__file__).resolve().parents[1]
HAN = re.compile(r"[一-鿿]+")
SEED_DEV = 2026122521
SEED_BLIND = 2026122522
DIGIT = str.maketrans("abcdefghijklmnopqrstuvwxyz", "22233344455566677778889999")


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


def tail4(text):
    chars = [ch for ch in text if "\u4e00" <= ch <= "\u9fff"]
    return "".join(chars[-4:])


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


def blocked_texts():
    blocked = set()
    folder = ROOT / "tests/device"
    for name in ("heldout.txt", "chat40.txt"):
        path = folder / name
        if not path.exists():
            continue
        for line in path.read_text(encoding="utf8").splitlines():
            parts = line.split()
            if len(parts) >= 3:
                blocked.add(parts[-1])
    for name in ("mixed_dev.tsv", "mixed_blind.tsv", "t9_dev.tsv", "t9_blind.tsv"):
        path = folder / name
        if not path.exists():
            continue
        for line in path.read_text(encoding="utf8").splitlines():
            cols = line.split("\t")
            if len(cols) >= 4:
                blocked.add(cols[3])
    return blocked


def dialogs(path, blocked):
    rows = []
    with gzip.open(path, "rt", encoding="utf8") as source:
        for line in source:
            turns = []
            for turn in json.loads(line):
                text = "".join(HAN.findall(turn.replace(" ", "")))
                if text:
                    turns.append(text)
            if len(turns) >= 2:
                rows.append(turns)
    usable = []
    for turns in rows:
        pairs = []
        for i in range(1, len(turns)):
            expect = turns[i]
            context = tail4(turns[i - 1])
            if (2 <= len(expect) <= 12 and context and expect not in blocked
                    and turns[i - 1] not in blocked and expect not in context):
                pairs.append((context, expect))
        if pairs:
            usable.append(pairs)
    return usable


def emit(path, rows):
    path.write_text("".join("\t".join(row) + "\n" for row in rows), encoding="utf8")


def take_pairs(dialogs, n, rng):
    pool = [pair for group in dialogs for pair in group]
    rng.shuffle(pool)
    seen = set()
    out = []
    for context, expect in pool:
        key = context + "\t" + expect
        if key in seen:
            continue
        seen.add(key)
        out.append((context, expect))
        if len(out) == n:
            return out
    raise SystemExit(f"need {n} pairs, have {len(out)}")


def build_rows(split, pairs, lexicon, default, max_len, words, rng):
    rows = []
    for context, expect in pairs:
        syllables = reading(expect, lexicon, default, max_len)
        if not syllables or not all(1 <= len(py) <= 6 for py in syllables):
            continue
        oov = "0" if expect in words else "1"
        width = str(len(expect))
        rows.append((split, "full", context, "".join(syllables), expect, "26", oov, width))
        if 2 <= len(expect) <= 6:
            rows.append((split, "mixed", context, mixed_keys(syllables, rng), expect, "26", oov, width))
        rows.append((split, "t9", context, "".join(syllables).translate(DIGIT), expect, "9", oov, width))
    return rows


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--corpus", default=str(Path.home() / "develop/input_method/.cache/corpus/lccc_base_valid.jsonl.gz"))
    parser.add_argument("--out", default=str(ROOT / "tests/device"))
    args = parser.parse_args()
    words, lexicon, default, max_len = load_lexicon()
    blocked = blocked_texts()
    groups = dialogs(args.corpus, blocked)
    groups.sort(key=lambda item: sha256("".join(expect for _, expect in item).encode()).hexdigest())
    mid = len(groups) // 2
    left, right = groups[:mid], groups[mid:]
    rng_dev = random.Random(SEED_DEV)
    rng_blind = random.Random(SEED_BLIND)
    # Keep a surplus so unreadable targets can be skipped without shrinking quotas.
    dev_pairs = take_pairs(left, 220, rng_dev)
    blind_pairs = take_pairs(right, 220, rng_blind)
    overlap = {expect for _, expect in dev_pairs} & {expect for _, expect in blind_pairs}
    dev_pairs = [(c, e) for c, e in dev_pairs if e not in overlap]
    blind_pairs = [(c, e) for c, e in blind_pairs if e not in overlap]
    if len(dev_pairs) < 200 or len(blind_pairs) < 200:
        raise SystemExit(f"too few pairs after overlap removal: {len(dev_pairs)} {len(blind_pairs)}")
    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    emit(out / "context_dev.tsv", build_rows("dev", dev_pairs, lexicon, default, max_len, words, rng_dev))
    emit(out / "context_blind.tsv", build_rows("blind", blind_pairs, lexicon, default, max_len, words, rng_blind))
    sums = []
    for name in ("context_dev.tsv", "context_blind.tsv"):
        digest = sha256((out / name).read_bytes()).hexdigest()
        sums.append(f"{digest}  {name}")
    (out / "context_SHA256SUMS").write_text("\n".join(sums) + "\n", encoding="utf8")
    print("dialogs", len(groups), "blocked", len(blocked), "overlap", len(overlap))
    print("\n".join(sums))


if __name__ == "__main__":
    main()
