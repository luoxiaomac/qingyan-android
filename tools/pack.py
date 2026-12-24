# SPDX-License-Identifier: LicenseRef-MITNC-1.0
"""Make a standalone data-only QYD1 pack from a reviewed UTF-8 TSV."""
from pathlib import Path
import argparse
from collections import Counter
from hashlib import sha256
import json
import math
import os
import re
import tempfile
import binary
import lexicon

def load(path):
    records={}
    for line_no,raw in enumerate(Path(path).read_text(encoding="utf8").splitlines(),1):
        if not raw.strip() or raw.startswith("#"):
            continue
        fields=raw.split("\t")
        if len(fields)!=3:
            raise ValueError(f"Expected word, syllables and frequency at line {line_no}")
        word,spelling,count=fields
        py=spelling.replace("'"," ").split()
        if (not re.fullmatch("[一-鿿]+",word) or len(word)!=len(py) or
            not all(re.fullmatch("[a-z]{1,6}",s) for s in py) or
            len("".join(py))>48 or not count.isascii() or not count.isdigit() or
            int(count)>2**31-1):
            raise ValueError(f"Unsupported spelling, character or frequency at line {line_no}")
        key=word,"'".join(py)
        records[key]=max(records.get(key,0),int(count))
    if not records: raise ValueError("No entries")
    return records

def legal_syllable(py):
    # Full-pinyin edges must contain a vowel. Bare initials such as n/m/ng
    # are shorthand, not syllables, and must not create a complete parse.
    return any(ch in "aeiouv" for ch in py)

def normalize(records):
    # Approximate negative log probability, independent of evaluation samples.
    # Missing single readings remain selectable, without promoting inferred words.
    for word, py in records:
        for part in py.split("'"):
            if not legal_syllable(part):
                raise ValueError(f"Illegal syllable {part} in {word}/{py}")
    singles={(c,s) for w,py in records for c,s in zip(w,py.split("'"))}
    total=sum(max(n,1) for n in records.values())
    def weight(n):
        return max(1,min(109,124-round(5.5*math.log(total/max(1,n)))))
    # Break quantized score ties by the original count, then by source order.
    rows=[(w,py,weight(n),0) for (w,py),n in sorted(records.items(), key=lambda item: -item[1])]
    rows.extend((c,s,1,0) for c,s in sorted(singles-records.keys()))
    return rows

def write(rows,path,metadata):
    path=Path(path).resolve()
    path.parent.mkdir(parents=True,exist_ok=True)
    if path.suffix!='.qyd' or path==lexicon.ROOT/'build'/'ink.qyd':
        raise ValueError('Choose a path separate from the built-in dictionary')
    # A digit code includes all same-spelling letter matches. Apply the
    # reader's per-node work limit before allocating either large index.
    codes=Counter()
    sounds=set()
    for _,py,_,_ in rows:
        codes[py.replace("'","").translate(lexicon.KEYPAD)]+=1
        sounds.update(py.split("'"))
    if not rows or len(sounds)>65535 or max(codes.values())>4096:
        raise ValueError('Empty table, too many syllables or too many matches for one code')
    del codes
    payload=binary.pack(rows)
    if len(payload)>128*1024**2: raise ValueError('Pack exceeds 128 MiB')
    result=dict(metadata,format='QYD1',records=len(rows),singles=sum(len(w)==1 for w,*_ in rows),
                size=len(payload),sha256=sha256(payload).hexdigest())
    def save(target,data):
        with tempfile.NamedTemporaryFile(dir=target.parent,delete=False) as f:
            try:
                f.write(data)
                f.close()
                os.replace(f.name,target)
            finally:
                Path(f.name).unlink(missing_ok=True)
    save(path,payload)
    save(path.with_suffix('.json'),(json.dumps(result,ensure_ascii=False,indent=2)+'\n').encode('utf8'))
    print(path.name,result['records'],result['size'],result['sha256'],flush=True)
    return result

if __name__=='__main__':
    ap=argparse.ArgumentParser(description=__doc__)
    ap.add_argument('input',type=Path)
    ap.add_argument('output',type=Path)
    args=ap.parse_args()
    if args.output.suffix!='.qyd' or args.input.resolve() in [args.output.resolve(),args.output.with_suffix('.json').resolve()]:
        ap.error('Specify a separate .qyd output')
    rows=load(args.input)
    write(normalize(rows),args.output,dict(source_sha256=sha256(args.input.read_bytes()).hexdigest(),score='log-v1'))
