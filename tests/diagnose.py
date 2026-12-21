# SPDX-License-Identifier: LicenseRef-MITNC-1.0
"""Independent, unpruned reference for the default exact-input scorer.
Only use complete syllables. Repairs, completions and injected models have
different scores, so they are flagged separately if the winner disagrees.
"""
from collections import Counter,defaultdict
from functools import lru_cache
from pathlib import Path
import csv,os,subprocess,sys

root=Path(__file__).resolve().parents[1]
os.chdir(root)
sys.path.insert(0,str(root/'tools'))
from lexicon import KEYPAD,categories,read_words

def edited(seq):
    buf=[]
    for k in seq:
        if k=='-':
            removed=buf.pop()
            assert removed!='_'
        else:
            buf.append(k)
    return ''.join(buf)

def exact(code,nine,index,text=None):
    # No beam, no display cutoff. Carry just the information needed by the
    # current default scorer. A space ends a whole editor transaction.
    @lru_cache(None)
    def best(pos,number,at):
        if pos==len(code):
            return 0 if text is None or at==len(text) else None
        if code[pos]=='_':
            return best(pos+1,False,at)
        maximum=None
        for end in range(pos+1,len(code)+1):
            if code[end-1]=='_':
                break
            for word,gain,flags in index.get(code[pos:end],()):
                if text is not None and not text.startswith(word,at):
                    continue
                tail=best(end,bool(flags&1),at+len(word) if text is not None else 0)
                if tail is None:
                    continue
                score=gain+tail
                if nine and number and flags&2:
                    score+=12
                if nine and pos and code[pos-1]!='_' and flags&4 and (end==len(code) or code[end]=='_'):
                    score+=1
                if maximum is None or score>maximum:
                    maximum=score
        return maximum
    return best(0,False,0)

def classify(actual,target,best,winner,wanted):
    if actual==target:
        return '首选命中'
    if wanted is None:
        return '精确路径缺失'
    if best!=winner:
        return '需查剪枝、补全或纠错'
    return '与首选同分' if best==wanted else '目标得分低'

writer=csv.writer(sys.stdout,delimiter='\t',lineterminator='\n')
writer.writerow(['布局','目标','首选','按键','精确最优分','首选精确分','目标精确分','诊断'])
for nine in (True,False):
    data=defaultdict(list)
    for word,py,weight,bias in read_words():
        code=py.replace("'","")
        if nine: code=code.translate(KEYPAD)
        data[code].append((word,weight-124+(bias if nine else 0),categories(word)))
    layout='9' if nine else '26'
    stats=Counter()
    for line in Path('tests/device/heldout.txt').read_text().splitlines():
        _,seq,target=line.split()
        code=edited(seq.translate(KEYPAD) if nine else seq)
        keys=code.split('_')
        rows=subprocess.check_output(['build/core-test',*keys],text=True).splitlines()
        assert [row.split()[0] for row in rows]==keys
        actual=''.join((row.split()+[''])[1] for row in rows)
        best,winner,wanted=[exact(code,nine,data,t) for t in (None,actual,target)]
        reason=classify(actual,target,best,winner,wanted)
        stats[reason]+=1
        writer.writerow([layout,target,actual,code,best,winner,wanted,reason])
    print(layout,dict(stats),file=sys.stderr)
