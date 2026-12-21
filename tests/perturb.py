# SPDX-License-Identifier: LicenseRef-MITNC-1.0
"""Synthetic key faults over the fixed phrase list. These are not everyday accuracy figures."""
from pathlib import Path
import subprocess
import sys
root = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(root/"tools"))
from lexicon import read_words, KEYPAD

def faults(py, nine):
    if nine:
        digits = py.translate(KEYPAD)
        for i in range(len(digits)):
            yield digits[:i]+digits[i]+digits[i:]
    else:
        rows = ("qwertyuiop","asdfghjkl","zxcvbnm")
        xy = {c:(x*2+offset,y) for y,(row,offset) in enumerate(zip(rows,(0,1,3))) for x,c in enumerate(row)}
        for i,c in enumerate(py):
            x,y=xy[c]
            for key,(u,v) in xy.items():
                if 0 < (x-u)**2+3*(y-v)**2 <= 4:
                    yield py[:i]+key+py[i+1:]

def measure(app,cases):
    hits = [0,0,0]
    cases = sorted(cases)
    for i in range(0,len(cases),256):
        batch=cases[i:i+256]
        rows=subprocess.check_output([app,*(k for k,_ in batch)], text=True).splitlines()
        assert len(rows)==len(batch)
        for (code,word),row in zip(batch,rows):
            key,*suggestions=row.split()
            assert key==code
            for j,limit in enumerate((1,3,16)):
                hits[j]+=word in suggestions[:limit]
    return len(cases),hits

for nine in (False,True):
    cases=set()
    for word,reading,_,_ in read_words():
        if len(word)>1:
            cases.update((code,word) for code in faults(reading.replace("'", ""),nine))
    for app in sys.argv[1:] or [root/"build/core-test"]:
        count,hits=measure(app,cases)
        print(Path(app).name, "9 duplicate" if nine else "26 adjacent", count,"top1/3/16", *hits,flush=True)

# Continue typing a second, intact word immediately after the first. Keep
# an exact-input control. All suffixes are fixed and shared between builds.
for broken in (False,True):
    cases=set()
    for word,reading,_,_ in read_words():
        if len(word)<2:
            continue
        raw=reading.replace("'","")
        for head in (faults(raw,False) if broken else (raw,)):
            for tail,text in (("xiexie","谢谢"),("nihao","你好"),("mingtian","明天")):
                cases.add((head+tail,word+text))
    for app in sys.argv[1:] or [root/"build/core-test"]:
        count,hits=measure(app,cases)
        print(Path(app).name, "26 continuation", "adjacent" if broken else "clean",
              count,"top1/3/16", *hits,flush=True)
