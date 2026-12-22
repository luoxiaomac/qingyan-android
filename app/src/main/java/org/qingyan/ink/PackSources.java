// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

// Public HTTPS release URLs only. Empty entries are hidden. No manifest requests.
final class PackSources {
    static final PackSources[] PRESETS = {
        new PackSources("4M 神经重排（约 4.3 MiB）",
            "https://huggingface.co/msime/pinyin-ime-reranker-4M/resolve/9b1234ccf92e1033ce4b77af0b96e04cfbbd53e7/sentence-model.safetensors",
            Neural.HASH),
        new PackSources("大词典 .qyd", "", ""),
        new PackSources("万象简体 LTS .gram（约 366 MiB）",
            "https://github.com/amzxyz/rime-wanxiang-data/releases/download/LTS/wanxiang-lts-zh-hans.gram",
            "f524299e34277883f36068ec2cd036bac91d16656c39f66279c91408aa0a742b")
    };
    private static final boolean HAS_DICTIONARY=checkDictionary();
    static boolean hasDictionary() { return HAS_DICTIONARY; }
    private static boolean checkDictionary() {
        for(PackSources preset:PRESETS) {
            if(preset.url.isEmpty()) continue;
            try {
                PackDownload job=new PackDownload(preset.url,preset.sha256);
                if(!job.grammar && !job.neural) return true;
            } catch(PackDownload.Failure | IllegalArgumentException ignored) {
                // The manual download screen reports invalid presets.
            }
        }
        return false;
    }
    final String label, url, sha256;
    private PackSources(String label, String url, String sha256) {
        this.label=label;
        this.url=url;
        this.sha256=sha256;
    }
}
