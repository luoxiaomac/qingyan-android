// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.content.Context;
import java.util.Locale;
import java.util.TimeZone;

// Public HTTPS release URLs only. All presets are SHA-256 pinned so every mirror is tamper-evident.
final class PackSources {
    static final int MIRROR_AUTO = 0;
    static final int MIRROR_CHINA = 1;
    static final int MIRROR_OFFICIAL = 2;

    static final String[] MIRROR_LABELS = {
        "自动选择（国内优先，失败自动切换）",
        "国内加速（CNB / HF 镜像 / 代理）",
        "官方源（GitHub / HuggingFace）"
    };

    // Convention: chinaUrls come first (ordered by reliability), officialUrl is the canonical upstream.
    static final PackSources DICT = new PackSources(
        "dict",
        "轻言精洗大词典（约 25.5 MiB）",
        "14.5 万纯净词条 + 全部基本汉字（含人名生僻字）",
        "0c67834bea0f004f7450b98297700f950fe300518767582ddf60dc25df97abb4",
        new String[] {
            "https://gh-proxy.com/https://github.com/luoxiaomac/qingyan-android/releases/download/v0.25.0-preview/qingyan-large-v4.qyd",
            "https://ghfast.top/https://github.com/luoxiaomac/qingyan-android/releases/download/v0.25.0-preview/qingyan-large-v4.qyd"
        },
        "https://github.com/luoxiaomac/qingyan-android/releases/download/v0.25.0-preview/qingyan-large-v4.qyd"
    );

    static final PackSources NEURAL = new PackSources(
        "neural",
        "4M 神经重排（约 4.3 MiB）",
        "离线语义重排，显著提升全拼与九键整句首选",
        Neural.HASH,
        new String[] {
            "https://hf-mirror.com/msime/pinyin-ime-reranker-4M/resolve/9b1234ccf92e1033ce4b77af0b96e04cfbbd53e7/sentence-model.safetensors"
        },
        "https://huggingface.co/msime/pinyin-ime-reranker-4M/resolve/9b1234ccf92e1033ce4b77af0b96e04cfbbd53e7/sentence-model.safetensors"
    );

    static final PackSources GRAMMAR = new PackSources(
        "gram",
        "万象简体 LTS .gram（约 366 MiB）",
        "句内语法与上下文消歧模型，建议 Wi-Fi 下载",
        "f524299e34277883f36068ec2cd036bac91d16656c39f66279c91408aa0a742b",
        new String[] {
            "https://cnb.cool/amzxyz/rime-wanxiang/-/releases/download/model/wanxiang-lts-zh-hans.gram",
            "https://gh-proxy.com/https://github.com/amzxyz/rime-wanxiang-data/releases/download/LTS/wanxiang-lts-zh-hans.gram",
            "https://ghfast.top/https://github.com/amzxyz/rime-wanxiang-data/releases/download/LTS/wanxiang-lts-zh-hans.gram"
        },
        "https://github.com/amzxyz/rime-wanxiang-data/releases/download/LTS/wanxiang-lts-zh-hans.gram"
    );

    static final PackSources VOICE = new PackSources(
        "voice",
        "SenseVoice 离线语音（约 228 MiB）",
        "本机中英离线听写，免密钥不联网，建议 Wi-Fi 下载",
        "c71f0ce00bec95b07744e116345e33d8cbbe08cef896382cf907bf4b51a2cd51",
        new String[] {
            "https://hf-mirror.com/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17/resolve/2365baeacb507f821a0c8120fcee3d484dba7a07/model.int8.onnx"
        },
        "https://huggingface.co/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17/resolve/2365baeacb507f821a0c8120fcee3d484dba7a07/model.int8.onnx"
    );

    static final PackSources[] PRESETS = { DICT, NEURAL, GRAMMAR };

    private static final boolean HAS_DICTIONARY = checkDictionary();
    static boolean hasDictionary() { return HAS_DICTIONARY; }

    static int mirror(Context context) {
        int m = Cloud.prefs(context).getInt("packMirrorV2", MIRROR_AUTO);
        return (m >= 0 && m < MIRROR_LABELS.length) ? m : MIRROR_AUTO;
    }

    static void setMirror(Context context, int index) {
        int clamped = (index >= 0 && index < MIRROR_LABELS.length) ? index : MIRROR_AUTO;
        Cloud.prefs(context).edit().putInt("packMirrorV2", clamped).apply();
    }

    private static boolean preferChina() {
        String tz = TimeZone.getDefault().getID();
        if ("Asia/Shanghai".equals(tz) || "Asia/Chongqing".equals(tz)
                || "Asia/Harbin".equals(tz) || "Asia/Urumqi".equals(tz)) return true;
        return "CN".equalsIgnoreCase(Locale.getDefault().getCountry());
    }

    private static boolean checkDictionary() {
        for (PackSources preset : PRESETS) {
            if (preset.url.isEmpty()) continue;
            try {
                PackDownload job = new PackDownload(preset.urlsForMirror(MIRROR_AUTO), preset.sha256);
                if (!job.grammar && !job.neural && !job.onnx) return true;
            } catch (PackDownload.Failure | IllegalArgumentException ignored) {}
        }
        return false;
    }

    final String key, label, desc, url, sha256;
    private final String[] chinaUrls;

    private PackSources(String key, String label, String desc, String sha256,
                        String[] chinaUrls, String officialUrl) {
        this.key = key;
        this.label = label;
        this.desc = desc;
        this.sha256 = sha256;
        this.chinaUrls = chinaUrls;
        this.url = officialUrl;
    }

    String[] urlsForMirror(int mirror) {
        boolean chinaFirst = mirror == MIRROR_CHINA || (mirror == MIRROR_AUTO && preferChina());
        String[] ordered = new String[chinaUrls.length + 1];
        if (chinaFirst) {
            System.arraycopy(chinaUrls, 0, ordered, 0, chinaUrls.length);
            ordered[chinaUrls.length] = url;
        } else {
            ordered[0] = url;
            System.arraycopy(chinaUrls, 0, ordered, 1, chinaUrls.length);
        }
        return ordered;
    }
}
