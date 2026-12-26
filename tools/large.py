# SPDX-License-Identifier: LicenseRef-MITNC-1.0
"""Extend the pinned public v4 without renormalizing existing scores or ties."""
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

def build(folder, version=8):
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
    target = folder/f'qingyan-large-v{version}.qyd'
    info = pack.write(rows,target,dict(base=BASE,added=len(extra)))
    if list(records(target.read_bytes())) != rows:
        raise ValueError('QYD round trip failed')
    header = (f"Qingyan large v{version} · {info['records']} records · SHA-256 {info['sha256']}\n"
              f"Added {len(extra)} original Qingyan food and everyday readings (MIT).\n"
              "Existing scores and keypad biases preserved. Original notices follow.\n\n")
    license_text = (lexicon.ROOT/'data/licenses/Qingyan-MIT.txt').read_text()
    target.with_name(target.stem+'-NOTICES.txt').write_text(header+notices+'\n'+license_text)

if __name__=='__main__':
    import argparse
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('folder',type=Path)
    parser.add_argument('--version',type=int,choices=[5,6,7,8],default=8)
    args = parser.parse_args()
    build(args.folder,args.version)
