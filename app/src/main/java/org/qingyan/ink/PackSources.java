// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.content.Context;
import org.qingyan.offline.VoiceModel;
import java.util.Locale;
import java.util.TimeZone;

// Public HTTPS release URLs only. All presets are SHA-256 pinned so every mirror is tamper-evident.
final class PackSources {
    static final int MIRROR_AUTO = 0;
    static final int MIRROR_CHINA = 1;
    static final int MIRROR_OFFICIAL = 2;

    static final String[] MIRROR_LABELS = {
        "自动选择",
        "优先用国内镜像",
        "优先用官方源"
    };

    // Convention: chinaUrls come first (ordered by reliability), officialUrl is the canonical upstream.
    // The 160k large dictionary v8 is now bundled directly inside the APK (assets/ink.qyd).
    static final PackSources NEURAL = new PackSources(
        "neural",
        "句子排序 · 约 4.3 MiB",
        "用 4M 模型把更通顺的句子排在前面。",
        Neural.HASH,
        new String[] {
            "https://hf-mirror.com/msime/pinyin-ime-reranker-4M/resolve/9b1234ccf92e1033ce4b77af0b96e04cfbbd53e7/sentence-model.safetensors"
        },
        "https://huggingface.co/msime/pinyin-ime-reranker-4M/resolve/9b1234ccf92e1033ce4b77af0b96e04cfbbd53e7/sentence-model.safetensors"
    );

    static final PackSources GRAMMAR = new PackSources(
        "gram",
        "万象语法 · 约 366 MiB",
        "根据前后文区分同音词。建议用 Wi-Fi 下载。",
        "f524299e34277883f36068ec2cd036bac91d16656c39f66279c91408aa0a742b",
        new String[] {
            "https://cnb.cool/amzxyz/rime-wanxiang/-/releases/download/model/wanxiang-lts-zh-hans.gram",
            "https://gh-proxy.com/https://github.com/amzxyz/rime-wanxiang-data/releases/download/LTS/wanxiang-lts-zh-hans.gram",
            "https://ghfast.top/https://github.com/amzxyz/rime-wanxiang-data/releases/download/LTS/wanxiang-lts-zh-hans.gram"
        },
        "https://github.com/amzxyz/rime-wanxiang-data/releases/download/LTS/wanxiang-lts-zh-hans.gram"
    );

    private static final String QWEN_PATH = "/sakasegawa/Qwen3-ASR-0.6B-GGUF/resolve/e6744a19008a6296a361d58868077101e85d210b/Qwen3-ASR-0.6B-Q8_0.gguf";
    static final PackSources QWEN = new PackSources(
        "qwen", "Qwen3-ASR 中英版", "下载约 803 MiB，本机精简至 719 MiB",
        QwenPack.SOURCE,new String[]{
            "https://hf-cdn.sufy.com"+QWEN_PATH,
            "https://hf-mirror.com"+QWEN_PATH
        },
        "https://huggingface.co"+QWEN_PATH
    );
    private static final String PARA_PATH = "/csukuangfj/sherpa-onnx-paraformer-zh-2023-09-14/resolve/def027084691107096b5ebba69785756d63de6c5/model.int8.onnx";
    static final PackSources PARA = new PackSources(
        "paraformer", "Paraformer 离线语音（约 232 MiB）", "中英混说，配合 AI 整理补标点",
        VoiceModel.PARA.sha, new String[]{"https://hf-mirror.com"+PARA_PATH},
        "https://huggingface.co"+PARA_PATH
    );

    static final PackSources[] PRESETS = { NEURAL, GRAMMAR };

    static boolean hasModels() { return PRESETS.length > 0; }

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
