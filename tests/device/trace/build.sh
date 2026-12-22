#!/bin/bash
# SPDX-License-Identifier: LicenseRef-MITNC-1.0
set -eu
cd "$(dirname "$0")"
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
sdk="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
tools="$sdk/build-tools/36.0.0"
jar="$sdk/platforms/android-35/android.jar"
out="$(mktemp -d "$PWD/.temp.XXXXXXXX")"
trap 'rm -rf "$out"' EXIT
mkdir "$out/classes"
"$JAVA_HOME/bin/javac" --release 8 -Xlint:-options -encoding UTF-8 -cp "$jar" -d "$out/classes" Editor.java Replay.java
"$tools/d8" --lib "$jar" --min-api 30 --output "$out" "$out"/classes/lab/qymit/trace/*.class
"$tools/aapt2" link -I "$jar" --manifest AndroidManifest.xml -o "$out/raw.apk"
(cd "$out" && zip -q -0 raw.apk classes.dex)
"$tools/zipalign" -f 4 "$out/raw.apk" "$out/aligned.apk"
"$JAVA_HOME/bin/keytool" -genkeypair -alias lab -keyalg RSA -keysize 2048 -validity 14 \
  -keystore "$out/lab.p12" -storetype pkcs12 -storepass temporary -keypass temporary -dname 'CN=Temporary IME Trace'
"$tools/apksigner" sign --ks "$out/lab.p12" --ks-pass pass:temporary --v4-signing-enabled false --out "$out/trace.apk" "$out/aligned.apk"
"$tools/apksigner" verify --verbose "$out/trace.apk"
mv "$out/trace.apk" trace.apk
