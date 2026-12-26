# SPDX-License-Identifier: LicenseRef-MITNC-1.0
"""Pinned build inputs for the dictation runtime and optional data APK."""
from pathlib import Path
import sys,hashlib,os,tempfile,urllib.request,shutil

out=Path(__file__).resolve().parents[1]/'build/asr'
sv='https://huggingface.co/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17/resolve/2365baeacb507f821a0c8120fcee3d484dba7a07/'
groups={
 'notices':[
 ('notices/FunASR.txt','https://raw.githubusercontent.com/modelscope/FunASR/main/MODEL_LICENSE','7dba975a2069691db4992b0592d70828b330d2f8a30a71450f4e152a554e84f8'),
 ('notices/ORT-LICENSE','https://raw.githubusercontent.com/microsoft/onnxruntime/v1.25.1/LICENSE','2f07c72751aed99790b8a4869cf2311df85a860b22ded05fa22803587a48922c'),
 ('notices/ORT-ThirdPartyNotices.txt','https://raw.githubusercontent.com/microsoft/onnxruntime/v1.25.1/ThirdPartyNotices.txt','0e07b95f3a8d6230037707c5c4a2b554d12c4cb67369669ac255635528ffcee2')],

 'sense':[
 ('model.int8.onnx',sv+'model.int8.onnx','c71f0ce00bec95b07744e116345e33d8cbbe08cef896382cf907bf4b51a2cd51'),
 ('tokens.txt',sv+'tokens.txt','f449eb28dc567533d7fa59be34e2abca8784f771850c78a47fb731a31429a1dc')],
 'para':[
 ('para-tokens.txt','https://huggingface.co/csukuangfj/sherpa-onnx-paraformer-zh-2023-09-14/resolve/def027084691107096b5ebba69785756d63de6c5/tokens.txt','59aba8873a2ed1e122c25fee421e25f283b63290efbde85c1f01a853d83cb6e6')],
 'android':[('ort.aar','https://repo.maven.apache.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/1.25.1/onnxruntime-android-1.25.1.aar','08ccb60c93bd027843e8227743ddcb0275a00ee706cb0df4bae91cc1a21a55f5')],
}
def digest(p):
    with p.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def fetch(name,url,expected,out=out):
    out.mkdir(exist_ok=True,parents=True)
    p=out/name
    if p.exists():
        if digest(p)!=expected:raise ValueError('unexpected local file '+name)
        print(name,'OK')
        return
    with tempfile.TemporaryDirectory(dir=out) as d:
        p.parent.mkdir(parents=True,exist_ok=True)
        tmp=Path(d)/p.name
        with urllib.request.urlopen(url,timeout=120) as r,tmp.open('wb') as f:
            if not r.geturl().startswith('https://'):raise ValueError('HTTPS required')
            shutil.copyfileobj(r,f)
        if digest(tmp)!=expected:raise ValueError('digest mismatch '+name)
        os.replace(tmp,p)
        print(name,'verified')

def prepare(include_model):
    for group in groups.values():
        for name,url,expected in group:
            if name!='model.int8.onnx' or include_model:
                fetch(name,url,expected)
    from zipfile import ZipFile
    with ZipFile(out/'ort.aar') as z:
        for n in z.namelist():
            if n.startswith('headers/') or n=='jni/arm64-v8a/libonnxruntime.so':
                z.extract(n,out)
    return out


def terms(root):
    tokens={w:int(i) for w,i in (s.rsplit(' ',1) for s in (out/'tokens.txt').read_text().splitlines())}
    py={}
    for line in (root/'data/dictionary.tsv').read_text().splitlines():
        if not line or line.startswith('#'):continue
        w,p,_=line.split('\t')[:3]
        if len(w)==1:py.setdefault(w,p)
    codes={p:i+1 for i,p in enumerate(sorted(set(py.values())))}
    sounds=[0]*25055
    for w,i in tokens.items():sounds[i]=codes.get(py.get(w),0)
    with (out/'default.dat').open('w') as f:
        print(tokens['的'],1,file=f)
        print(*sounds,file=f)
        print(5,*(tokens[c] for c in '轻言输入法'),file=f)
