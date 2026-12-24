# SPDX-License-Identifier: LicenseRef-MITNC-1.0
"""Exercise the actual Java preedit and JNI layer without UI or Android."""
from pathlib import Path
import os, platform, subprocess, tempfile, sys, struct

root = Path(__file__).resolve().parents[1]
os.chdir(root)
sys.path.insert(0,str(root/"tools"))
import binary, builtin
import pack
osname = platform.system()
app = root/"app/src/main"
package = app/"java/org/qingyan/ink"
jdk = os.getenv("JAVA_HOME") or (subprocess.check_output(["/usr/libexec/java_home","-v","21"],text=True).strip()
                                if osname == "Darwin" else None)
if not jdk:
    raise SystemExit("Set JAVA_HOME to your JDK")
jdk = Path(jdk)
with tempfile.TemporaryDirectory() as folder:
    def run(*args):
        subprocess.run(list(map(str,args)),check=True)
    builtin.triples(builtin.words(),Path(folder)/"triples.inc")
    lib = Path(folder)/("libink.dylib" if osname == "Darwin" else "libink.so")
    run(os.getenv("CXX","c++"),"-std=c++17","-O2","-shared","-fPIC","-Iengine","-I"+folder,"-Ibuild",
        "-I"+str(jdk/"include"),"-I"+str(jdk/"include"/osname.lower()),"engine/decoder.cpp",
        "engine/lexicon.cpp",app/"cpp/session.cpp","-o",lib)
    run(jdk/"bin/javac","-encoding","UTF-8","-d",folder,"tests/CompositionTest.java",
        *(package/(n+".java") for n in ("Session","Readings","Revision","Composition")))
    sample=Path(folder)/"sample.qyd"
    pack.write(pack.normalize({("米好","mi'hao"):100}),sample,{})
    # An artificial one-entry grammar. Exercises the adapter and history
    # reset without a network, a vendor model or an external dictionary.
    grammar=Path(folder)/"tiny.gram"
    def write_gram(path,phrase,strength):
        units=[0]*256
        node=0
        used={0}
        for ch in phrase:
            for byte in (64+(ord(ch)>>8), ord(ch)&255):
                base=next(b for b in range(1,256) if b!=node and (b^byte) not in used)
                units[node]|=(node^base)<<10
                node=base^byte
                used.add(node)
                units[node]=byte
        leaf=next(i for i in range(1,256) if i not in used)
        units[node]|=((node^leaf)<<10)|256
        units[leaf]=0x80000000|strength
        path.write_bytes(struct.pack("<32sIII256I",b"Rime::Grammar/1.0",0,256,4,*units))
    write_gram(grammar,"你好晚上",180000)
    # Force four distinct single-character transitions before the ambiguity.
    separate=Path(folder)/"separate.qyd"
    pack.write(pack.normalize({("你","ni"):100,("好","hao"):100,
                               ("早上","zao'shang"):10000,("晚上","wan'shang"):1000,
                               ("完上","wan'shang"):2000}),separate,{})
    span=Path(folder)/"span.gram"
    write_gram(span,"你好你好晚上",225000)
    initial=Path(folder)/"initial.gram"
    write_gram(initial,"晚上",225000)
    cut=Path(folder)/"cut.qyd"
    pack.write(pack.normalize({("洗啊","xi'a"):200,("下","xia"):100,
                               ("雨","yu"):100,("天","tian"):100000}),cut,{})
    java=[jdk/"bin/java","-ea","-Xcheck:jni","-Djava.library.path="+folder,"-cp",folder,
          "org.qingyan.ink.CompositionTest"]
    run(*java,"--builtin")
    # Small branching XOR trie. The high-scoring out-of-vocabulary continuation
    # must lose to a verified triple, and the original two-character lead stays.
    tree={}
    for phrase in ("我不","我不知","不知","不知道","我不知道","不知墨","我不知墨"):
        node=tree
        for ch in phrase:
            for byte in (64+(ord(ch)>>8),ord(ch)&255):
                node=node.setdefault(byte,{})
        node[0]=225000 if phrase.endswith("墨") else 150000
    units=[0]*1024
    used={0}
    def emit(node,at):
        base=next(b for b in range(1,1024) if b not in used and
                  all((b^byte) not in used for byte in node))
        used.add(base)
        used.update(base^byte for byte in node)
        units[at]|=((at^base)<<10) | (256 if 0 in node else 0)
        for byte,child in node.items():
            if byte==0: units[base]=0x80000000|child
            else:
                units[base^byte]=byte
                emit(child,base^byte)
    emit(tree,0)
    assoc=Path(folder)/"association.gram"
    assoc.write_bytes(struct.pack("<32sIII1024I",b"Rime::Grammar/1.0",0,1024,4,*units))
    run(*java,"--association",assoc)
    if os.getenv("QY_PAIR_REPLAY"):
        run(jdk/"bin/javac","-encoding","UTF-8","-cp",folder,"-d",folder,"tests/PairReplay.java",
            *(package/(n+".java") for n in ("RepairPolicy","Mixed","English")))
        model=os.getenv("QY_PAIR_GRAM")
        run(*java[:-1],"org.qingyan.ink.PairReplay",*([model] if model else []))
    if weights:=os.getenv("QY_4M"):
        import hashlib, json
        data=Path(weights).read_bytes()
        digest=hashlib.sha256(data).hexdigest()
        if len(data)!=4486280 or f'HASH="{digest}"' not in (package/"Neural.java").read_text():
            raise SystemExit("Expected the pinned 4M model")
        vocab=json.loads(json.loads(data[8:74376])["__metadata__"]["vocab"])
        ids=bytearray(65536*2)
        for i,ch in enumerate(vocab[3:8192],3):
            if len(ch)==1 and ord(ch)<65536:
                struct.pack_into("<H",ids,2*ord(ch),i)
        table=Path(folder)/"ids"
        table.write_bytes(ids)
        run(jdk/"bin/javac","-encoding","UTF-8","-cp",folder,"-d",folder,"tests/SemanticReplay.java",
            package/"SentenceRanker.java")
        model=os.getenv("QY_PAIR_GRAM")
        if dictionaries:=os.getenv("QY_COMPARE_DICTS"):
            if not model or len(dictionaries.split(os.pathsep))!=2:
                raise SystemExit("Set QY_PAIR_GRAM and two QYD paths in QY_COMPARE_DICTS")
            run(jdk/"bin/javac","-encoding","UTF-8","-cp",folder,"-d",folder,"tests/DictionaryReplay.java")
            fixtures=Path(folder)/"replay.txt"
            seen=set()
            rows=[]
            for suite in ("chat40","chat60","daily80","heldout","cases","life53","scenes60"):
                group=suite if suite in ("life53","scenes60") else "base"
                for line in Path(f"tests/device/{suite}.txt").read_text().splitlines():
                    fields=line.split()
                    if len(fields)!=3: continue
                    _,keys,word=fields
                    if not (keys.isascii() and keys.isalpha()) or (keys,word) in seen: continue
                    seen.add((keys,word))
                    rows.append(f"{group} {keys} {word}")
            fixtures.write_text("\n".join(rows)+"\n")
            def replay(path):
                cmd=[*java[:-1],"org.qingyan.ink.DictionaryReplay",table,weights,model,path,fixtures]
                lines=subprocess.check_output(cmd,text=True).splitlines()
                if len(lines)!=2*len(rows): raise ValueError("Incomplete dictionary replay")
                return [line.split() for line in lines]
            left,right=map(replay,dictionaries.split(os.pathsep))
            for group,layout in sorted({tuple(r[:2]) for r in left}):
                pairs=[]
                for a,b in zip(left,right):
                    if a[:3]!=b[:3]: raise ValueError("Replay order changed")
                    if a[:2]==[group,layout]: pairs.append((int(a[3]),int(b[3])))
                wins=sum(a!=1 and b==1 for a,b in pairs)
                losses=sum(a==1 and b!=1 for a,b in pairs)
                top=[sum(x==1 for x in col) for col in zip(*pairs)]
                covered=[sum(x>0 for x in col) for col in zip(*pairs)]
                print(group,layout,len(pairs),f"top={top} covered={covered} wins={wins} losses={losses}")
        else:
            run(*java[:-1],"org.qingyan.ink.SemanticReplay",table,weights,*([model] if model else []))
    fixture=Path(folder)
    (fixture/"build").mkdir()
    binary.generate(fixture/"build"/"ink.qyd")
    for name in ("data","tests"):
        (fixture/name).symlink_to(root/name,target_is_directory=True)
    subprocess.run([*java,sample,grammar,separate,span,cut,initial,*sys.argv[1:]],cwd=fixture,check=True)
