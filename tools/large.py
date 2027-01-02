# SPDX-License-Identifier: LicenseRef-MITNC-1.0
"""Extend the pinned public v4 with versioned, reproducible local overlays."""
from pathlib import Path
import hashlib
import struct
import pack
import lexicon

BASE = '0c67834bea0f004f7450b98297700f950fe300518767582ddf60dc25df97abb4'
NOTICE = '31db523cba778bb79e4c22dd2181d442cca97d31db6cb00740796f5ac115ae65'

def checked(path, expected):
    data = path.read_bytes()
    if hashlib.sha256(data).hexdigest() != expected:
        raise ValueError(f'Unexpected base file: {path}')
    return data

def records(data):
    offset, count = struct.unpack_from('<II', data, 16)
    pool = struct.unpack_from('<I', data, 16 + 9 * 8)[0]
    def text(i):
        return data[pool+i:data.index(b'\0',pool+i)].decode()
    for w,p,_,weight,bias,_,_ in struct.iter_unpack('<IIIBbBB',data[offset:offset+16*count]):
        yield text(w),text(p),weight,bias

SPOKEN = ('large-mined-spoken.tsv', 'large-modern-spoken.tsv')
VERSION = 32
FILENAME = f'qingyan-large-v{VERSION}.qyd'


def reweight_existing(rows, path):
    """Adjust weights of reviewed existing (word, reading) entries without adding or deleting."""
    updates = pack.load(path)
    lines = path.read_text(encoding='utf8').splitlines()
    if len(updates) != sum(bool(line.strip()) and not line.startswith('#') for line in lines):
        raise ValueError(f'Duplicate word/reading in {path.name}')
    present = {(w, p) for w, p, _, _ in rows}
    missing = set(updates) - present
    if missing:
        raise ValueError(f'Unknown reweight entry in {path.name}: {sorted(missing)[:3]}')
    for (w, p), score in updates.items():
        if not 1 <= score <= 109:
            raise ValueError(f'Invalid reweight score in {path.name}: {w} {p} {score}')
    rows[:] = [(w, p, updates.get((w, p), score), bias) for w, p, score, bias in rows]
    rows.sort(key=lambda r: -r[2])
    return updates

def append_spoken(rows, path, *, guard_keypad=False, max_score=16, pair_limit=0):
    """Protect prior spellings and tie order. Multiple readings can enter together."""
    additions = pack.load(path)
    lines = path.read_text(encoding='utf8').splitlines()
    if len(additions) != sum(bool(line.strip()) and not line.startswith('#') for line in lines):
        raise ValueError(f'Duplicate word/reading in {path.name}')
    words = set()
    singles = set()
    best = {}
    occupied = set()
    for word, py, score, _ in rows:
        words.add(word)
        if len(word) == 1:
            singles.add((word,py))
        # Full pinyin is typed without syllable separators.
        code = py.replace("'", "")
        if guard_keypad:
            occupied.add(code.translate(lexicon.KEYPAD))
        else:
            best[code] = max(best.get(code, 0), score)
    for (word, py), score in additions.items():
        code = py.replace("'", "")
        if guard_keypad:
            # A full-spelling collision is also a digit collision. Do not
            # introduce new competitors for any existing complete T9 code.
            digits = code.translate(lexicon.KEYPAD)
            if digits in occupied:
                raise ValueError(f'Keypad collision in {path.name}: {word} {py}')
            occupied.add(digits)
            limit = max_score if 3 <= len(word) <= 8 else 0
            # Pairs need explicit opt-in and the same full-code collision check.
            if len(word) == 2:
                limit = pair_limit
        else:
            limit = {2:60, 3:56, 4:52, 5:52}.get(len(word), 0)
            previous = best.get(code)
            if previous is not None:
                limit = min(limit, previous - 2)
        if (word in words or not 1 <= score <= limit or
                any(pair not in singles for pair in zip(word, py.split("'")))):
            raise ValueError(f'Invalid spoken entry in {path.name}: {word} {py} {score}')
    rows.extend((w,p,score,0) for (w,p),score in additions.items())
    rows.sort(key=lambda r:-r[2])
    return additions

def build(folder, version=VERSION):
    if not 5 <= version <= VERSION:
        raise ValueError(f'Unknown dictionary version {version}')
    base = list(records(checked(folder/'qingyan-large-v4.qyd',BASE)))
    notices = checked(folder/'qingyan-large-v4-NOTICES.txt',NOTICE).decode()
    extra = pack.load(lexicon.ROOT/'data/large-daily.tsv')
    current = {(w,p) for w,p,_,_ in base}
    if current.intersection(extra):
        raise ValueError('Duplicate base entry')
    singles = {(c,s) for w,p in extra for c,s in zip(w,p.split("'"))}
    rows = base + [(c,s,1,0) for c,s in sorted(singles-current)]
    for (w,p),weight in extra.items():
        if not 1 <= weight <= 109:
            raise ValueError(w)
        rows.append((w,p,weight,0))
    rows.sort(key=lambda r:-r[2])
    extras = ('large-life.tsv','large-scenes.tsv','large-newwords.tsv')[:version-5]
    for path in extras:
        # Append only. Stable sort keeps all v5 tie-breaks and keypad biases.
        life = pack.load(lexicon.ROOT/'data'/path)
        current = {(w,p) for w,p,_,_ in rows}
        if current.intersection(life):
            raise ValueError(f'Duplicate existing entry in {path}')
        for (w,p),weight in life.items():
            if not 1 <= weight <= 109 or any((c,s) not in current for c,s in zip(w,p.split("'"))):
                raise ValueError((w,p,weight))
            rows.append((w,p,weight,0))
        rows.sort(key=lambda r:-r[2])
        extra.update(life)
    if version>=9:
        # The base stays immutable. Only reviewed (word, reading) pairs can
        # change. Keep the original order of ties and all keypad biases.
        current = {(w,p) for w,p,_,_ in rows}
        weights = pack.load(lexicon.ROOT/'data/large-dialogue.tsv')
        spoken = pack.load(lexicon.ROOT/'data/large-spoken.tsv')
        if set(spoken).intersection(current) or set(spoken).intersection(weights):
            raise ValueError('Duplicate spoken entry')
        weights.update(spoken)
        for (w,p),score in weights.items():
            if not 1 <= score <= 109 or any((c,s) not in current for c,s in zip(w,p.split("'"))):
                raise ValueError((w,p,score))
        rows = [(w,p,weights.pop((w,p),score),bias) for w,p,score,bias in rows]
        rows.extend((w,p,score,0) for (w,p),score in weights.items())
        rows.sort(key=lambda r:-r[2])
        extra.update(weights)
    prior_added = len(extra)
    for name in SPOKEN[:max(0, version-11)]:
        extra.update(append_spoken(rows, lexicon.ROOT/'data'/name))
    overlays = (("everyday", 16), ("kitchen", 16), ("living", 16), ("services", 16),
                ("replies", 16), ("phrases", 16), ("links", 64), ("dishes", 56),
                ("conversation", 60), ("social", 60), ("exchange", 60), ("global", 60),
                ("colloquial", 60), ("routines", 60), ("collocations", 60))
    for v, (name, ceiling) in enumerate(overlays, 16):
        if version < v:
            break
        path = lexicon.ROOT / "data" / f"large-{name}-v{v}.tsv"
        extra.update(append_spoken(rows, path, guard_keypad=True, max_score=ceiling))
    if version >= 31:
        extra.update(append_spoken(rows, lexicon.ROOT/'data/large-verbs-v31.tsv',
                                   guard_keypad=True, max_score=54, pair_limit=52))
    if version >= 32:
        reweight_existing(rows, lexicon.ROOT/'data/large-reweight-v32.tsv')
    lifts = None
    if version>=10:
        table = 'large-keypad-v11.tsv' if version>=11 else 'large-keypad.tsv'
        if version>=14:
            table = f'large-keypad-v{min(version,15)}.tsv'
        lifts = pack.load(lexicon.ROOT/'data'/table)
        if not lifts.keys() <= {(w,p) for w,p,_,_ in rows}:
            raise ValueError('Keypad lift without matching word and reading')
    target = folder/f'qingyan-large-v{version}.qyd'
    info = pack.write(rows,target,dict(base=BASE,added=len(extra)),keypad_lifts=lifts)
    if list(records(target.read_bytes())) != rows:
        raise ValueError('QYD round trip failed')
    header = (f"Qingyan large v{version} · {info['records']} records · SHA-256 {info['sha256']}\n"
              f"Added {prior_added} original Qingyan food and everyday readings (MIT).\n")
    if version >= 12:
        header += (f"Added {len(extra)-prior_added} reviewed conversational readings.\n"
                   "Dialogue statistics: LCCC-base train (MIT), CrossWOZ and KdConv training splits "
                   "(Apache-2.0, https://github.com/thu-coai/CrossWOZ and https://github.com/thu-coai/KdConv).\n"
                   "Readings checked against mozillazg/phrase-pinyin-data and Unicode Unihan. "
                   "No dialogue transcripts included.\n")
        if version >= 13:
            header += "Qingyan modern spoken editorial additions (MIT).\n"
        if version >= 16:
            header += ("Qingyan everyday expressions and sayings (MIT), with idiom selection "
                       "from thunlp/THUOCL (MIT, notice below). Editorial scores only.\n")
        if version >= 17:
            header += ("Qingyan food, tools and computing additions (MIT). Food and IT selection "
                       "checked against thunlp/THUOCL (MIT, notice below). Editorial scores only.\n")
        if version >= 18:
            header += "Qingyan everyday services and family life (MIT). Editorial scores only.\n"
        if version >= 19:
            header += ("Qingyan daily vocabulary (original additions MIT). Selection based on "
                       "aggregate counts from LCCC-base (MIT), CrossWOZ and KdConv (Apache-2.0) "
                       "training splits. Scores assigned by Qingyan. No raw conversation files.\n")
        if version >= 22:
            header += "Qingyan everyday phrase combinations (MIT). Editorial scores only.\n"
        if version >= 23:
            header += "Qingyan meat cuts and Sichuan and Cantonese dishes (MIT). Editorial scores only.\n"
        if version >= 24:
            header += "Qingyan conversational phrases, overseas life and online communication (original additions MIT). Editorial scores only.\n"
        if version >= 25:
            header += "Qingyan social, travel and everyday phrases (original additions MIT). Editorial scores only.\n"
        if version >= 26:
            header += "Qingyan conversational replies and everyday life abroad (original additions MIT). Editorial scores only.\n"
        if version >= 27:
            header += "Qingyan conversations, technology and everyday services (original additions MIT). Editorial scores only.\n"
        if version >= 28:
            header += "Qingyan spoken complements and conversational replies (original additions MIT). Editorial scores only.\n"
        if version >= 29:
            header += "Qingyan daily tasks and technology (original additions MIT). Editorial scores only.\n"
        if version >= 30:
            header += "Qingyan everyday collocations (original additions MIT). Editorial scores only.\n"
        if version >= 31:
            header += "Qingyan verb phrases (MIT). Reviewed training aggregates and editorial scores.\n"
        if version >= 32:
            header += "Qingyan modern homophone weight calibration (MIT). Editorial scores over existing entries only.\n"
        for name in ('Apache-2.0.txt','mozillazg-phrase-pinyin-data.txt','Unicode-3.0.txt'):
            text = (lexicon.ROOT/'data/licenses'/name).read_text()
            if text.strip() not in notices:
                header += text + '\n'
    if version>=14:
        header += 'Standalone keypad pair ranking uses LCCC-base train counts within each digit code.\n'
    elif lifts:
        header += 'Standalone keypad lifts use LCCC-base training counts and Qingyan phrase boundaries.\n'
    if version>=9:
        header += ('Conversational scores use LCCC-base train aggregate counts (MIT). '
                   'Keypad biases preserved. Original notices follow.\n\n')
        header += (lexicon.ROOT/'data/licenses/LCCC-MIT.txt').read_text()+'\n'
    else:
        header += "Existing scores and keypad biases preserved. Original notices follow.\n\n"
    license_text = (lexicon.ROOT/'data/licenses/Qingyan-MIT.txt').read_text()
    target.with_name(target.stem+'-NOTICES.txt').write_text(header+notices+'\n'+license_text)

if __name__=='__main__':
    import argparse
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('folder',type=Path)
    parser.add_argument('--version',type=int,choices=range(5,VERSION+1),default=VERSION)
    args = parser.parse_args()
    build(args.folder,args.version)
