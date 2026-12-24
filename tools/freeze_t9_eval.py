#!/usr/bin/env python3
# SPDX-License-Identifier: LicenseRef-MITNC-1.0
"""Freeze 9-key Dev/Blind sets from public LCCC dialogue before engine edits."""
from hashlib import sha256
from pathlib import Path
import argparse
import gzip
import json
import random
import re

ROOT = Path(__file__).resolve().parents[1]
HAN = re.compile(r"[一-鿿]+")
SEED_DEV = 2026122511
SEED_BLIND = 2026122512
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


def blocked_texts():
    blocked = set()
    for name in ("heldout.txt", "chat40.txt"):
        for line in (ROOT / "tests/device" / name).read_text(encoding="utf8").splitlines():
            parts = line.split()
            if len(parts) >= 3:
                blocked.add(parts[-1])
    for name in ("mixed_dev.tsv", "mixed_blind.tsv"):
        path = ROOT / "tests/device" / name
        if not path.exists():
            continue
        for line in path.read_text(encoding="utf8").splitlines():
            cols = line.split("\t")
            if len(cols) >= 4:
                blocked.add(cols[3])
    return blocked


def sentences(path, blocked):
    seen = set()
    rows = []
    with gzip.open(path, "rt", encoding="utf8") as source:
        for line in source:
            dialog = json.loads(line)
            for turn in dialog:
                text = "".join(HAN.findall(turn.replace(" ", "")))
                if 2 <= len(text) <= 16 and text not in seen and text not in blocked:
                    seen.add(text)
                    rows.append(text)
    return rows


def t9_keys(syllables):
    return "".join(syllables).translate(DIGIT)


def take(items, n, rng):
    pool = list(items)
    rng.shuffle(pool)
    if len(pool) < n:
        raise SystemExit(f"need {n} items, have {len(pool)}")
    return pool[:n]


def emit(path, rows):
    path.write_text("".join("\t".join(row) + "\n" for row in rows), encoding="utf8")


def build_split(name, phrases, words, rng):
    usable = [(text, syllables) for text, syllables in phrases if t9_keys(syllables)]
    rows = []

    def fill(kind, pool, n):
        seen = set()
        got = 0
        for text, syllables in take(pool, len(pool), rng):
            if text in seen:
                continue
            seen.add(text)
            rows.append((name, kind, t9_keys(syllables), text, "1" if text not in words else "0", str(len(text))))
            got += 1
            if got == n:
                return
        raise SystemExit(f"{name} {kind}: need {n}, have {got}")

    fill("short", [(t, s) for t, s in usable if 2 <= len(t) <= 3], 100)
    fill("mid", [(t, s) for t, s in usable if 4 <= len(t) <= 7], 110)
    fill("long", [(t, s) for t, s in usable if 8 <= len(t) <= 16], 90)
    return rows


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--corpus", default=str(Path.home() / "develop/input_method/.cache/corpus/lccc_base_valid.jsonl.gz"))
    parser.add_argument("--out", default=str(ROOT / "tests/device"))
    args = parser.parse_args()
    words, lexicon, default, max_len = load_lexicon()
    blocked = blocked_texts()
    raw = sentences(args.corpus, blocked)
    annotated = []
    for text in raw:
        syllables = reading(text, lexicon, default, max_len)
        if syllables and all(1 <= len(py) <= 6 for py in syllables):
            annotated.append((text, syllables))
    annotated.sort(key=lambda item: sha256(item[0].encode()).hexdigest())
    mid = len(annotated) // 2
    left, right = annotated[:mid], annotated[mid:]
    rng_dev = random.Random(SEED_DEV)
    rng_blind = random.Random(SEED_BLIND)
    rng_dev.shuffle(left)
    rng_blind.shuffle(right)
    overlap = {t for t, _ in left} & {t for t, _ in right}
    left = [(t, s) for t, s in left if t not in overlap]
    right = [(t, s) for t, s in right if t not in overlap]
    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    emit(out / "t9_dev.tsv", build_split("dev", left, words, rng_dev))
    emit(out / "t9_blind.tsv", build_split("blind", right, words, rng_blind))
    sums = []
    for name in ("t9_dev.tsv", "t9_blind.tsv"):
        digest = sha256((out / name).read_bytes()).hexdigest()
        sums.append(f"{digest}  {name}")
    (out / "t9_SHA256SUMS").write_text("\n".join(sums) + "\n", encoding="utf8")
    print("sentences", len(annotated), "blocked", len(blocked), "overlap", len(overlap))
    print("\n".join(sums))


if __name__ == "__main__":
    main()
