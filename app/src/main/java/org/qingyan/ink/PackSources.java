// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.content.Context;

// Public HTTPS release URLs only. All presets are SHA-256 pinned so every mirror is tamper-evident.
final class PackSources {
    static final String[] MIRROR_LABELS = {
        "官方源（GitHub / HuggingFace）",
        "国内加速（CNB / HF 镜像 / 代理）"
    };

    static final PackSources DICT = new PackSources(
        "dict",
        "轻言精洗大词典（约 25.5 MiB）",
        "14.5 万纯净词条 + 全部基本汉字（含人名生僻字）",
        "0c67834bea0f004f7450b98297700f950fe300518767582ddf60dc25df97abb4",
        new String[] { "GitHub 官方", "国内加速镜像" },
        new String[] {
            "https://github.com/luoxiaomac/qingyan-android/releases/download/v0.25.0-preview/qingyan-large-v4.qyd",
            "https://gh-proxy.com/https://github.com/luoxiaomac/qingyan-android/releases/download/v0.25.0-preview/qingyan-large-v4.qyd"
        }
    );

    static final PackSources NEURAL = new PackSources(
        "neural",
        "4M 神经重排（约 4.3 MiB）",
        "离线语义重排，显著提升全拼与九键整句首选",
        Neural.HASH,
        new String[] { "HuggingFace 官方", "HF 国内镜像" },
        new String[] {
            "https://huggingface.co/msime/pinyin-ime-reranker-4M/resolve/9b1234ccf92e1033ce4b77af0b96e04cfbbd53e7/sentence-model.safetensors",
            "https://hf-mirror.com/msime/pinyin-ime-reranker-4M/resolve/9b1234ccf92e1033ce4b77af0b96e04cfbbd53e7/sentence-model.safetensors"
        }
    );

    static final PackSources GRAMMAR = new PackSources(
        "gram",
        "万象简体 LTS .gram（约 366 MiB）",
        "句内语法与上下文消歧模型，建议 Wi-Fi 下载",
        "f524299e34277883f36068ec2cd036bac91d16656c39f66279c91408aa0a742b",
        new String[] { "GitHub 官方", "腾讯 CNB 国内直连", "GitHub 加速镜像" },
        new String[] {
            "https://github.com/amzxyz/rime-wanxiang-data/releases/download/LTS/wanxiang-lts-zh-hans.gram",
            "https://cnb.cool/amzxyz/rime-wanxiang/-/releases/download/model/wanxiang-lts-zh-hans.gram",
            "https://gh-proxy.com/https://github.com/amzxyz/rime-wanxiang-data/releases/download/LTS/wanxiang-lts-zh-hans.gram"
        }
    );

    static final PackSources[] PRESETS = { DICT, NEURAL, GRAMMAR };

    private static final boolean HAS_DICTIONARY = checkDictionary();
    static boolean hasDictionary() { return HAS_DICTIONARY; }

    static int mirror(Context context) {
        int m = Cloud.prefs(context).getInt("packMirror", 0);
        return (m >= 0 && m < MIRROR_LABELS.length) ? m : 0;
    }

    static void setMirror(Context context, int index) {
        int clamped = (index >= 0 && index < MIRROR_LABELS.length) ? index : 0;
        Cloud.prefs(context).edit().putInt("packMirror", clamped).apply();
    }

    private static boolean checkDictionary() {
        for (PackSources preset : PRESETS) {
            if (preset.url.isEmpty()) continue;
            try {
                PackDownload job = new PackDownload(preset.url, preset.sha256);
                if (!job.grammar && !job.neural) return true;
            } catch (PackDownload.Failure | IllegalArgumentException ignored) {}
        }
        return false;
    }

    final String key, label, desc, url, sha256;
    final String[] sourceNames, urls;

    private PackSources(String key, String label, String desc, String sha256,
                        String[] sourceNames, String[] urls) {
        this.key = key;
        this.label = label;
        this.desc = desc;
        this.sha256 = sha256;
        this.sourceNames = sourceNames;
        this.urls = urls;
        this.url = urls.length > 0 ? urls[0] : "";
    }

    String urlForMirror(int mirror) {
        if (urls.length == 0) return "";
        return urls[Math.min(Math.max(0, mirror), urls.length - 1)];
    }

    String sourceNameForMirror(int mirror) {
        if (sourceNames.length == 0) return "";
        return sourceNames[Math.min(Math.max(0, mirror), sourceNames.length - 1)];
    }
}
