#!/bin/bash
# SPDX-License-Identifier: LicenseRef-MITNC-1.0
set -eu
cd "$(dirname "$0")"
out="$1";src="$out/src";lib="$out/$2/src"
cc="$ANDROID_HOME/ndk/28.0.13004108/toolchains/llvm/prebuilt/darwin-x86_64/bin"
"$cc/clang++" --target=aarch64-none-linux-android28 -std=c++17 "-ffile-prefix-map=$out=qy" -static-libstdc++ -shared -fPIC -O3 -DNDEBUG -march=armv8.2-a+dotprod -I"$src/include" -I"$src/src/families" -I"$src/src/common" -I"$src/ggml/include" -DGGML_USE_CPU -fvisibility=hidden -fdata-sections -ffunction-sections -Wl,--gc-sections -Wl,-z,max-page-size=16384 -Wl,--no-undefined -DSPEECH_VERSION='"0.11.3"' qwen.cpp packed.cpp "$lib/libqwen3asr.a" "$lib/libspeechcommon.a" "$lib/ggml/src/"libggml{,-cpu,-base}.a -llog -latomic -ldl -lm -o "$out/$3"
"$cc/llvm-strip" "$out/$3"
