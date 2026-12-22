#!/usr/bin/env python3
# SPDX-License-Identifier: LicenseRef-MITNC-1.0
"""Build directly with the Android platform tools. All source inputs are local."""
import os
from pathlib import Path
import shutil
import subprocess
import sys
import zipfile
import binary
import builtin
import snapshot

root = Path(__file__).resolve().parents[1]
os.chdir(root)
dest = root / "build"
dest.mkdir(exist_ok=True)
sdk = Path(os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or Path.home() / "Library/Android/sdk")
ndk = sdk / "ndk/28.0.13004108"
bt = sdk / "build-tools/36.0.0"
jar = sdk / "platforms/android-35/android.jar"
app = root / "app/src/main"
compile_options = ["-std=c++17", "-O2", "-Wall", "-Wextra", "-Werror", "-Iengine", "-Ibuild"]


def run(*args):
    subprocess.run(list(map(str, args)), check=True)


def check(sanitize):
    out = dest / "core-test"
    args = ["-fsanitize=address,undefined", "-fno-omit-frame-pointer", "-g"] if sanitize else []
    run(os.environ.get("CXX", "c++"), *compile_options, *args, "engine/decoder.cpp", "engine/lexicon.cpp", "tests/core.cpp", "-o", out)
    # Keep the synthetic ranking tests independent of release vocabulary.
    fixture=dest/"fixture"
    (fixture/"build").mkdir(parents=True,exist_ok=True)
    binary.generate(fixture/"build"/"ink.qyd")
    subprocess.run([out],cwd=fixture,check=True)
    reopen=dest/"reopen-test"
    run(os.environ.get("CXX","c++"),*compile_options,*args,"engine/decoder.cpp","engine/lexicon.cpp","tests/reopen.cpp","-o",reopen)
    run(reopen,dest/"ink.qyd")
    run(sys.executable, "tests/modules.py")
    if not sanitize:
        run(sys.executable, "tests/download.py")
        run(sys.executable, "tests/composition.py")


def apk():
    work = dest / "android"
    if work.is_dir():
        shutil.rmtree(work)
    for folder in ["classes", "gen", "dex"]:
        (work / folder).mkdir(parents=True, exist_ok=True)
    tools = next((ndk / "toolchains/llvm/prebuilt").glob("*/bin"))
    run(bt/"aapt2", "compile", "--dir", app/"res", "-o", work/"res.zip")
    run(bt/"aapt2", "link", "-I", jar, "--manifest", app/"AndroidManifest.xml",
        "-o", work/"base.apk", "--java", work/"gen", work/"res.zip")
    run("javac", "--release", "11", "-encoding", "UTF-8", "-classpath", jar,
        "-d", work/"classes", *sorted((app/"java").rglob("*.java")), *sorted((work/"gen").rglob("*.java")))
    run("jar", "cf", work/"java.jar", "-C", work/"classes", ".")
    run(bt/"d8", "--min-api", "26", "--lib", jar, "--output", work/"dex", work/"java.jar")
    native = work/"libink.so"
    run(tools/"aarch64-linux-android26-clang++", *compile_options, "-fno-rtti", "-fno-exceptions",
        "-fvisibility=hidden", "-fPIC", "-shared", "-nostdlib++", "-Wl,-z,max-page-size=16384",
        "-Wl,--no-undefined", "-Wl,--build-id=none", "-Wl,-s",
        "engine/decoder.cpp", "engine/lexicon.cpp", app/"cpp/session.cpp", "-o", native)
    with zipfile.ZipFile(work/"base.apk", "a", compression=zipfile.ZIP_DEFLATED) as package:
        package.write(work/"dex/classes.dex", "classes.dex")
        for name in ("en_words.tsv","en_shortcuts.tsv","en_mixed.tsv","zh_s2t.tsv"):
            package.write(root/"data"/name,"assets/"+name,compress_type=zipfile.ZIP_DEFLATED)
        package.write(dest/"ink.qyd","assets/ink.qyd",compress_type=zipfile.ZIP_STORED)
        package.write(native, "lib/arm64-v8a/libink.so")
        package.writestr("assets/legal/SOURCE.sha256", sources)
        package.write("LICENSE", "assets/legal/MITNC-1.0.txt")
        for path in sorted((root/"data/licenses").glob("*.txt")):
            package.write(path,"assets/legal/dictionary/"+path.name)
        package.write("NOTICE.md", "assets/legal/NOTICE.md")
        for name in ("NOTICE", "NOTICE.toolchain"):
            package.write(ndk/name, "assets/legal/NDK-" + name + ".txt")
    run(bt/"zipalign", "-f", "-P", "16", "4", work/"base.apk", work/"aligned.apk")
    key = dest / "preview.keystore"
    if not key.exists():
        run("keytool", "-genkeypair", "-keystore", key, "-storepass", "android", "-keypass", "android",
            "-alias", "preview", "-keyalg", "RSA", "-keysize", "2048", "-validity", "3650", "-dname", "CN=Local Preview")
    signed = dest / "qingyan-arm64-preview.apk"
    run(bt/"apksigner", "sign", "--ks", key, "--ks-pass", "pass:android", "--out", signed, work/"aligned.apk")
    run(bt/"apksigner", "verify", signed)
    run(bt/"zipalign", "-c", "-P", "16", "4", signed)
    print(f"Verified {signed.name} ({signed.stat().st_size} bytes)")


if __name__ == "__main__":
    target = sys.argv[1] if len(sys.argv) == 2 else "all"
    if target not in ("test", "sanitize", "apk", "all"):
        raise SystemExit("Choose test | sanitize | apk | all")
    sources = snapshot.manifest()
    builtin.generate(dest/"ink.qyd")
    if target != "apk":
        check(target == "sanitize")
    if target in ("apk", "all"):
        apk()
        snapshot.snapshot()
