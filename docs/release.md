# 轻言 0.4.8 预览版 · v32 全量现代词频校准、短词候选栏收敛与冷门纠错收紧

**[下载轻言 APK](https://github.com/luoxiao42/qingyan-input-method-android/releases/download/v0.4.8-preview/qingyan-arm64-preview.apk)** · Android 8.0 及以上 · ARM64

统一安装包可直接覆盖升级旧版，保留原有配置、学习记录与已下载语音模型。内置 [v32 词典](https://github.com/luoxiao42/qingyan-input-method-android/blob/v0.4.8-preview/docs/spoken.md#v32-现代词频校准)（184,461 个词形、185,033 条读音）。

## 本版更新

- **v32 全量现代同音词频校准（2,363 条纯调权）**：结合 LCCC-base / CrossWOZ / KdConv 对话语料统计、万象语法与 4M 神经模型三路信号，全量扫描 14,133 组二字同音词并分级处理争议词。修正了大批冷门书面/古籍词压过日常高频词的问题（如 `钱包` 胜过 `欠曝`、`整体` 胜过 `政体`、`早饭` 胜过 `造反`、`职场` 胜过 `直肠`、`医院` 胜过 `亿元`、`收到` 胜过 `受到`、`通知` 胜过 `统治`、`公园` 胜过 `公元`、`那个` 胜过 `哪个`、`他的` 胜过 `它的`、`哥哥` 胜过 `各个`、`搬家` 胜过 `半价`、`尺码` 胜过 `斥骂`），并将被埋没的高频生活词拉回第 2 位（如 `唯一/卫衣`、`只能/智能`、`花费/话费`、`气球/起球`）。零通胀调权，全部 6 个官方基准集（`t9` / `mixed` / `context` 开发与盲测共 3,929 条）MRR 全线上涨。
- **短词垃圾切分收敛 + 前缀单字补位（6 槽）**：在 1～3 字已有精确整词或单音节命中时，阻止 2 字母简拼与低分凑词挤占候选栏（例如不再出现 `ne → 女儿`、`le → 绿萼`、`chifan → 吃反/吃翻`、`xinkule → 洗内裤了`、`ningbukai → 你能够不开`、`3842874 → 对猝死/对不死`），并将前缀单字补位由 2 槽扩展到 6 槽，顺排前缀字支持点选锁定续打；纯简拼（`yw`、`nh`）与无整词口语组合（`wokan`）保持不变。
- **26 键无触控证据冷门纠错收紧**：在 26 键无边缘误触且输入本身已是高频多字整词时，拦截词频远低于原词的猜测性纠错（如 `chifan → 垂范`、`yixie → 淫邪`、`zhuyao → 抓药`、`erqie → 热切`），同时完整保留真实错键、边缘误触、九键及整句纠错（`PairReplay` 3,328 组纠错对零回归）。

## 语音模型（按需下载）

- **实时听写** · 推荐腾讯混元或豆包，边说边出字，需填写自己的服务凭据。
- **智能整理** · Paraformer 在本机听写，DeepSeek 等服务整理文字。
- **本机听写** · 支持 Paraformer（232 MiB）、Qwen 0.6B（803 MiB）或 Qwen 1.7B（1.47 GiB），点「下载并启用」才下载，默认离线。

[1.7B 专用模型](https://github.com/luoxiao42/qingyan-input-method-android/releases/download/qwen17-v1/qingyan-qwen3-asr-1.7b-zh-en-v1.gguf) · [备用镜像与校验值](https://github.com/luoxiao42/qingyan-input-method-android/blob/v0.4.8-preview/offline-asr/qwen/README.md#mirrors) · [模型许可与修改说明](https://github.com/luoxiao42/qingyan-input-method-android/releases/tag/qwen17-v1)

## English · Qingyan 0.4.8 preview

One ARM64 APK upgrades previous editions in place while keeping your settings and downloaded speech models.

- **Dictionary v32 full modern homophone calibration (2,363 reweighted entries)**: combines LCCC/CrossWOZ/KdConv dialogue counts, Wanxiang grammar, and the 4M neural LM across all 14,133 two-character homophone groups to promote modern everyday words over archaic/literary entries and rescue buried runner-up words while preserving group ceilings. MRR improves across all 6 dev and blind benchmarks (`t9`, `mixed`, `context`).
- **Cleaner short-word candidates & 6-slot prefix chips**: suppresses speculative shorthands and low-frequency filler splits on exact 1–3 character words and expands prefix-character chips from 2 to 6 slots for smooth prefix-locked continuation.
- **Guarded un-hinted 26-key speculative repair**: prevents much rarer un-hinted edits (e.g. `chifan → 垂范`, `yixie → 淫邪`) from intruding on clean high-frequency words while keeping `PairReplay` (3,328 repair pairs) 100% unchanged. [English guide](https://github.com/luoxiao42/qingyan-input-method-android/blob/v0.4.8-preview/README.en.md)

## 源码与核验

[配套源码包](https://github.com/luoxiao42/qingyan-input-method-android/releases/download/v0.4.8-preview/qingyan-source.zip) · [SHA256SUMS](https://github.com/luoxiao42/qingyan-input-method-android/releases/download/v0.4.8-preview/SHA256SUMS)

将 APK、配套源码包和校验清单放在同一目录，执行 `shasum -a 256 -c SHA256SUMS`。APK 内的 `assets/legal/SOURCE.sha256` 与配套源码包的 `SOURCE.sha256` 一致。

[使用手册](https://github.com/luoxiao42/qingyan-input-method-android/blob/v0.4.8-preview/GUIDE.md) · [第三方声明](https://github.com/luoxiao42/qingyan-input-method-android/blob/v0.4.8-preview/NOTICE.md) · [版本差异](https://github.com/luoxiao42/qingyan-input-method-android/compare/v0.4.7-preview...v0.4.8-preview)
