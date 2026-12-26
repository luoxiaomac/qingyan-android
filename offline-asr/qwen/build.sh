#!/bin/bash
# SPDX-License-Identifier: LicenseRef-MITNC-1.0
set -eu
cd "$(dirname "$0")"
out="$(cd ../../build && pwd)/qwen"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
test -f "$out/src/src/families/qwen3-asr/encoder.cpp"
python3 split.py "$out/src"
build_cpu() {
    local variant="$1" arch="$2" lib="$3"
    cmake -S . -B "$out/$variant" -G Ninja -DCMAKE_TOOLCHAIN_FILE="$ANDROID_HOME/ndk/28.0.13004108/build/cmake/android.toolchain.cmake" -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-28 -DCMAKE_BUILD_TYPE=Release -DGGML_NATIVE=OFF -DGGML_OPENMP=OFF -DGGML_CPU_KLEIDIAI=OFF -DGGML_CPU_ARM_ARCH="$arch" -DGGML_CPU_REPACK=ON -DGGML_ACCELERATE=OFF -DGGML_METAL=OFF -DBUILD_SHARED_LIBS=OFF -DCMAKE_POLICY_VERSION_MINIMUM=3.5
    cmake --build "$out/$variant" --target qwen3asr speechcommon ggml -j 5
    bash native/build.sh "$out" "$variant" "$lib"
    shasum -a 256 "$out/$lib"
}
build_cpu cpu armv8.2-a+dotprod+i8mm+fp16 libqyqwen.so
build_cpu dot armv8.2-a+dotprod+fp16 libqyqwendot.so
