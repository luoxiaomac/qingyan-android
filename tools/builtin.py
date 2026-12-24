# SPDX-License-Identifier: LicenseRef-MITNC-1.0
"""Compile the reviewed local TSV and independent conversational frequency floors."""
from pathlib import Path
import binary
import lexicon
import pack

def words(folder=lexicon.ROOT/'data'):
    records=pack.load(folder/'dictionary.tsv')
    # Corrections survive a base vocabulary refresh. Keep the source counts
    # and leave other legitimate readings of the same word untouched.
    for row in (folder/'readings.tsv').read_text(encoding='utf8').splitlines():
        if not row or row.startswith('#'): continue
        word,before,after=row.split('\t')
        count=records.pop((word,before.replace(" ","'")),None)
        if count is not None and after!='-':
            if len(after.split())!=len(word) or len("".join(after.split()))>48 or not all(x.isascii() and x.isalpha() and x.islower() and len(x)<=6 for x in after.split()):
                raise ValueError(row)
            key=word,"'".join(after.split())
            records[key]=max(records.get(key,0),count)
    for key,count in pack.load(folder/'chat.tsv').items():
        records[key]=max(records.get(key,0),count)
    # Legacy offsets were tuned for the tiny fixture. In log units 10
    # would multiply frequency by about six; cap that influence here.
    bias={(w,p):b//3 for w,p,_,b in lexicon.read_words(folder) if b}
    keypad=pack.load(folder/'keypad.tsv')
    for key,value in keypad.items():
        if key not in records or value>10:
            raise ValueError(f"Invalid keypad preference: {key}")
    bias.update(keypad)
    rows=[(w,p,score,bias.get((w,p),0)) for w,p,score,_ in pack.normalize(records)]
    for word, py, *_ in rows:
        for part in py.split("'"):
            if not pack.legal_syllable(part):
                raise ValueError(f"Illegal syllable {part} in {word}/{py}")
    return sorted(rows,key=lambda r:(-r[2],-records.get(r[:2],0),r[0],r[1]))

def triples(rows, path):
    # Sorted UTF-16 triples for association only. Never change spelling scores.
    words=sorted({w for w,_,_,_ in rows if len(w)==3})
    Path(path).write_text("static constexpr uint16_t triples[][3]={\n"+
        "".join("{%d,%d,%d},\n"%tuple(map(ord,w)) for w in words)+"};\n")

def generate(path):
    rows=words()
    triples(rows,Path(path).with_name("triples.inc"))
    image=binary.pack(rows)
    Path(path).write_bytes(image)
    print('QYD1',len(rows),'entries,',len(image),'bytes')
