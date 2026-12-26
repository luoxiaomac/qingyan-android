# SPDX-License-Identifier: LicenseRef-MITNC-1.0
"""Match a preview APK to an allowlisted source snapshot without packaging local state."""
from hashlib import sha256
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED

root = Path(__file__).resolve().parents[1]
patterns = (
    ".gitignore", "LICENSE", "NOTICE.md", "README.md", "RIME-BOUNDARIES.md",
    "AGENTS.md", "GUIDE.md", "ROADMAP.md", "docs/*.md", "docs/images/*.png",
    "engine/*.cpp", "engine/*.h", "data/*.txt", "data/*.tsv", "data/licenses/*.txt",
    "app/src/main/AndroidManifest.xml", "app/src/main/res/*/*.xml",
    "app/src/main/java/org/qingyan/ink/*.java", "app/src/main/cpp/*.cpp",
    "app/src/main/java/org/qingyan/offline/*.java", "offline-asr/*.h", "offline-asr/*.cpp",
    "offline-asr/*.py", "offline-asr/pack/*.cpp", "offline-asr/pack/*.xml", "offline-asr/*.java",
    "tools/*.py", "tests/*.py", "tests/*.cpp", "tests/*.java",
    "tests/device/*.py", "tests/device/*.txt", "tests/device/*/*.java",
    *(f"tests/device/{kind}_{part}" for kind in ("context", "mixed", "t9")
      for part in ("README.md", "SHA256SUMS", "dev.tsv", "blind.tsv")),
    "tests/device/*/*.md", "tests/device/*/*.xml", "tests/device/*/*.sh",
)


trial = ("offline-asr/qwen/*.txt", "offline-asr/qwen/*-LICENSE", "offline-asr/qwen/*.md",
         "offline-asr/qwen/*.py", "offline-asr/qwen/*.sh", "offline-asr/qwen/native/*.cpp",
         "offline-asr/qwen/native/*.h", "offline-asr/qwen/native/*.sh")


def files(qwen=False):
    return sorted(p.relative_to(root) for pattern in (patterns + trial if qwen else patterns)
                  for p in root.glob(pattern) if p.is_file() and not p.is_symlink())


def manifest(qwen=False):
    return "".join(f"{sha256((root/p).read_bytes()).hexdigest()}  {p.as_posix()}\n"
                   for p in files(qwen)).encode()


def snapshot(with_model=False, qwen=False):
    build = root/"build"
    apk = build/("qingyan-qwen-arm64-preview.apk" if qwen else "qingyan-arm64-preview.apk")
    source = build/("qingyan-qwen-source.zip" if qwen else "qingyan-source.zip")
    expected = manifest(qwen)
    with ZipFile(apk) as package:
        extra = ("lib/arm64-v8a/libqyqwen.so","lib/arm64-v8a/libqyqwendot.so","assets/qwen.rows")
        if any((p in package.namelist()) != qwen for p in extra) or any(n.endswith(".gguf") for n in package.namelist()):
            raise SystemExit("Wrong Qwen build variant")
        if package.read("assets/legal/SOURCE.sha256") != expected:
            raise SystemExit("Sources changed since assembly. Rebuild before packaging.")
        if package.read("assets/legal/MITNC-1.0.txt") != (root/"LICENSE").read_bytes():
            raise SystemExit("License mismatch")
        for path in list((root/"data").glob("en_*.tsv")) + [root/"data/zh_s2t.tsv"]:
            if package.read("assets/"+path.name)!=path.read_bytes():
                raise ValueError("Asset table mismatch: "+path.name)
        expected_dict = build/"daily/qingyan-large-v8.qyd"
        if not expected_dict.is_file():
            raise SystemExit("Missing large dictionary: " + str(expected_dict))
        notices = expected_dict.with_name(expected_dict.stem+"-NOTICES.txt")
        if package.read("assets/legal/dictionary/LARGE-NOTICES.txt") != notices.read_bytes():
            raise SystemExit("Bundled dictionary notice mismatch")
        if package.getinfo("assets/ink.qyd").compress_type != 0:
            raise SystemExit("Dictionary must be uncompressed for mmap")
        if package.read("assets/ink.qyd") != expected_dict.read_bytes():
            raise SystemExit("Dictionary mismatch")
        for path in (root/"data/licenses").glob("*.txt"):
            if package.read("assets/legal/dictionary/"+path.name) != path.read_bytes():
                raise SystemExit("Dictionary notice mismatch: "+path.name)
    with ZipFile(source, "w", ZIP_DEFLATED) as bundle:
        for path in files(qwen):
            bundle.write(root/path, "qingyan-android/"+path.as_posix())
        bundle.writestr("qingyan-android/SOURCE.sha256", expected)
    artifacts = [apk, source]
    if with_model:
        model = build/"qingyan-offline-preview.apk"
        with ZipFile(model) as package:
            if "classes.dex" in package.namelist() or "assets/model.int8.onnx" not in package.namelist():
                raise SystemExit("Expected a data-only speech model APK")
            import voice
            for name,_,digest in voice.groups["sense"]:
                with package.open("assets/"+name) as src:
                    import hashlib
                    if hashlib.file_digest(src,"sha256").hexdigest()!=digest:
                        raise SystemExit("Speech data mismatch: "+name)
            if package.read("assets/legal/SOURCE.sha256") != expected:
                raise SystemExit("Offline source snapshot mismatch")
        artifacts.append(model)
    (build/("QWEN-SHA256SUMS" if qwen else "SHA256SUMS")).write_text("".join(
        f"{sha256(path.read_bytes()).hexdigest()}  {path.name}\n" for path in artifacts))
    print("Matched", len(files(qwen)), "source files")


if __name__ == "__main__":
    snapshot()
