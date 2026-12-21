# SPDX-License-Identifier: LicenseRef-MITNC-1.0
"""Synthetic two-syllable index and mmap smoke test. Never changes the shipped data."""
import argparse
import os
from pathlib import Path
import random
import subprocess
import sys
import tempfile

root=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(root/'tools'))
from lexicon import read_words
from binary import pack

parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument('--words',type=int,default=250000,choices=[50000,200000,250000,500000])
parser.add_argument('--runs',type=int,default=3)
parser.add_argument('--dictionary',type=Path,help='Use a real QYD1 file instead of generating synthetic data')
parser.add_argument('--grammar',type=Path,help='Load a real .gram with --dictionary')
args=parser.parse_args()
if not 1<=args.runs<=100:
    parser.error("runs must be in 1..100")

if args.grammar and not args.dictionary:
    parser.error("--grammar requires --dictionary")
if args.dictionary:
    with tempfile.TemporaryDirectory() as work:
        for name in ('real','reopen'):
            exe=Path(work)/name
            subprocess.run([os.environ.get('CXX','c++'),'-std=c++17','-O2','-Iengine',
                            'engine/decoder.cpp','engine/lexicon.cpp',f'tests/{name}.cpp',
                            '-o',str(exe)],cwd=root,check=True)
            if name=='real':
                for _ in range(args.runs):
                    subprocess.run([exe,args.dictionary,args.grammar or '-'],check=True)
            else:
                subprocess.run([exe,args.dictionary],check=True)
    sys.exit(0)

# Deterministic pairs from our own table. These are not natural words.
singles=[w for w in read_words() if len(w[0])==1]
rng=random.Random(20261220)
pairs=set()
seen=set()
while len(pairs)+len(singles)<args.words:
    a,b=rng.choice(singles),rng.choice(singles)
    text=a[0]+b[0]
    code=a[1]+b[1]
    if (text,code) not in seen:
        seen.add((text,code))
        pairs.add((text,a[1]+"'"+b[1],80,0))
with tempfile.TemporaryDirectory() as work:
    exe=Path(work)/'probe'
    subprocess.run([os.environ.get('CXX','c++'),'-std=c++17','-O2','-Iengine',
                    'engine/decoder.cpp','engine/lexicon.cpp','tests/scale.cpp',
                    '-o',str(exe)],cwd=root,check=True)
    image=Path(work)/'synthetic.qyd'
    del seen
    image.write_bytes(pack(singles+sorted(pairs)))
    print(len(singles),'singles',len(pairs),'synthetic pairs',image.stat().st_size,'bytes',flush=True)
    for _ in range(args.runs):
        subprocess.run([str(exe),str(image)],check=True)
