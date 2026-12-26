// SPDX-License-Identifier: LicenseRef-MITNC-1.0
// Compile with the baseline IME library. Never load a specialized backend to probe it.
#include <jni.h>
#include <sys/auxv.h>
#include <asm/hwcap.h>

extern "C" JNIEXPORT jint JNICALL
Java_org_qingyan_ink_QwenService_cpu(JNIEnv*,jclass) {
    constexpr unsigned long required = HWCAP_FP | HWCAP_ASIMD | HWCAP_ATOMICS |
        HWCAP_FPHP | HWCAP_ASIMDHP | HWCAP_ASIMDRDM | HWCAP_ASIMDDP | HWCAP_CRC32;
    if ((getauxval(AT_HWCAP) & required) != required) return 0;
    return (getauxval(AT_HWCAP2) & HWCAP2_I8MM) ? 2 : 1;
}
