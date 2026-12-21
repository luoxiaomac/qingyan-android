# SPDX-License-Identifier: LicenseRef-MITNC-1.0
"""QYD1, little-endian. No process addresses, no generated C++ source."""
from pathlib import Path
import struct
import lexicon

def pack(words):
    sections = []
    pool = bytearray()
    offsets = {}
    def string(s):
        if s not in offsets:
            offsets[s] = len(pool)
            pool.extend(s.encode('utf8') + b'\0')
        return offsets[s]
    def table(fmt, rows):
        record = struct.Struct('<'+fmt)
        data = bytearray()
        for row in rows:
            data.extend(record.pack(*row))
        sections.append((data,len(data)//record.size))

    # Stable within a dictionary revision. Both layouts point to the same
    # word IDs and syllables. Surface indexes also serve fast completions.
    sounds = sorted({py for _,py,_,_ in words if "'" not in py})
    ids = {s:i for i,s in enumerate(sounds)}
    sequence = []
    def records():
        for text,py,w,bias in words:
            parts = py.split("'")
            start = len(sequence)
            sequence.extend(ids[s] for s in parts)
            yield (string(text),string(py),start,w,bias,lexicon.categories(text),len(parts))
    table('IIIBbBB', records())
    table('I', ((string(s),) for s in sounds))
    table('H', ((i,) for i in sequence))
    for numeric in (False,True):
        nodes,arcs,matches=lexicon.index(words,numeric)
        table('IIIII',nodes)
        table('B3xI',((ord(c),child) for c,child in arcs))
        table('I',((i,) for i in matches))
        print('digits' if numeric else 'letters',len(nodes),'nodes')
    sections.append((pool,len(pool)))
    # FNV-1a checks accidental corruption. The APK signature authenticates the asset.
    result = bytearray(16+8*len(sections))
    for i,(data,count) in enumerate(sections):
        result.extend(bytes(-len(result)%4))
        struct.pack_into('<II',result,16+i*8,len(result),count)
        result.extend(data)
    checksum=2166136261
    for ch in memoryview(result)[16:]:
        checksum=((checksum ^ ch)*16777619)&0xffffffff
    struct.pack_into('<4sIII',result,0,b'QYD1',1,len(result),checksum)
    return result

def generate(path, folder=lexicon.ROOT/'data'):
    data=pack(lexicon.read_words(folder))
    Path(path).write_bytes(data)
    print('QYD1',len(data),'bytes')
