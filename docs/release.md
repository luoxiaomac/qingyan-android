# 轻言 0.3.3 预览版 · 离线短句标点与日常饮食词库

- 内置词典新增 900 条食材、菜品、调料和干货读音记录，包括「小龙虾」「五花肉」「生抽」「蚝油」。内置词典现有 82,592 条记录。独立下载的 14.5 万词大词典本次未更新。
- 离线听写现在也会为短句补标点、整理数字。预览保持原样，松手定稿时处理。可在「语音输入」关闭「自动标点与数字规整」，句尾标点仍有独立开关。

**安装与升级**  Android 8.0 及以上 ARM64 设备下载 qingyan-arm64-preview.apk，可覆盖安装。在「语音输入 → 离线听写」点「一键下载离线语音模型」（约 228 MiB）。下载后可点自检，无需开麦。已安装旧版独立扩展的用户可以继续使用，无需重复下载。

离线中文听写无需 API Key，失败不会自动转云端。翻译和 AI 润色仍需联网。

主包带 ONNX Runtime 1.25.1，可选下载的模型为阿里巴巴 FunAudioLLM 的 SenseVoiceSmall（csukuangfj INT8 导出）与词表。原创代码使用 MITNC-1.0，第三方内容各自授权，详见[来源声明](https://github.com/luoxiaomac/qingyan-android/blob/v0.3.3-preview/NOTICE.md)和 [FunASR 模型许可](https://github.com/modelscope/FunASR/blob/main/MODEL_LICENSE)。

对应源码见 qingyan-source.zip，两个文件的校验值见 SHA256SUMS。
