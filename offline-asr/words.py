# SPDX-License-Identifier: LicenseRef-MITNC-1.0
"""Build a compact vocabulary from the stock keyboard dictionary and model token IDs."""
from pathlib import Path
import sys,math
root=Path(__file__).resolve().parents[1]
ids={word:int(i) for word,i in (s.rsplit(' ',1) for s in Path(sys.argv[1]).read_text().splitlines())}
words={}
tables=('dictionary.tsv','large-daily.tsv','large-life.tsv','large-scenes.tsv')
for name in tables:
    path=root/'data'/name
    if not path.exists():continue
    for line in path.read_text().splitlines():
        if not line or line.startswith('#'):continue
        word,reading,n=line.split('\t')[:3]
        if not 2<=len(word)<=4 or len(reading.split())!=len(word):continue
        if not all('一'<=c<='鿿' and 0<ids.get(c,0)<25055 for c in word):continue
        key=0
        for c in word:key=(key<<15)|ids[c]
        words[key]=max(words.get(key,0),min(15,round(math.log1p(int(n)))))
with Path(sys.argv[2]).open('w') as out:
    print('static constexpr uint64_t vocabulary[]={',file=out)
    for k,v in sorted(words.items()):print(f'{k*16+v}ULL,',file=out)
    print('};',file=out)
    print('static constexpr int protectedIds[]={'+','.join(str(ids[c]) for c in '他她它祂你您我零一二三四五六七八九十百千万亿' if c in ids)+'};',file=out)
