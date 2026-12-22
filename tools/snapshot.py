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
    "tools/*.py", "tests/*.py", "tests/*.cpp", "tests/*.java",
    "tests/device/*.py", "tests/device/*.txt", "tests/device/*/*.java",
    "tests/device/*/*.md", "tests/device/*/*.xml", "tests/device/*/*.sh",
)


def files():
    return sorted(p.relative_to(root) for pattern in patterns
                  for p in root.glob(pattern) if p.is_file() and not p.is_symlink())


def manifest():
    return "".join(f"{sha256((root/p).read_bytes()).hexdigest()}  {p.as_posix()}\n"
                   for p in files()).encode()


def snapshot():
    build = root/"build"
    apk = build/"qingyan-arm64-preview.apk"
    source = build/"qingyan-source.zip"
    expected = manifest()
    with ZipFile(apk) as package:
        if package.read("assets/legal/SOURCE.sha256") != expected:
            raise SystemExit("Sources changed since assembly. Rebuild before packaging.")
        if package.read("assets/legal/MITNC-1.0.txt") != (root/"LICENSE").read_bytes():
            raise SystemExit("License mismatch")
        for path in list((root/"data").glob("en_*.tsv")) + [root/"data/zh_s2t.tsv"]:
            if package.read("assets/"+path.name)!=path.read_bytes():
                raise ValueError("Asset table mismatch: "+path.name)
        if package.read("assets/ink.qyd") != (build/"ink.qyd").read_bytes():
            raise SystemExit("Dictionary mismatch")
        for path in (root/"data/licenses").glob("*.txt"):
            if package.read("assets/legal/dictionary/"+path.name) != path.read_bytes():
                raise SystemExit("Dictionary notice mismatch: "+path.name)
    with ZipFile(source, "w", ZIP_DEFLATED) as bundle:
        for path in files():
            bundle.write(root/path, "qingyan-android/"+path.as_posix())
        bundle.writestr("qingyan-android/SOURCE.sha256", expected)
    (build/"SHA256SUMS").write_text("".join(
        f"{sha256(path.read_bytes()).hexdigest()}  {path.name}\n" for path in (apk, source)))
    print("Matched", len(files()), "source files")


if __name__ == "__main__":
    snapshot()
