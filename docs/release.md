# 轻言 0.3.1 预览版 · 离线中文听写

**只用打字、翻译或云端语音，安装 qingyan-arm64-preview.apk 即可。** 支持 Android 8.0 及以上 ARM64 设备。已装上一版可直接覆盖。

**想在断网时说中文**，再安装同一页的 qingyan-offline-preview.apk（约 228 MiB）。打开轻言 → 语音输入 → 使用离线中文。扩展没有桌面图标，可在系统应用管理中单独卸载。自检不使用麦克风。

- 按住空格说话，松手定稿，上滑松手取消。长段听写可在语音面板点按开始、再次点按停止。
- 离线听写最长 60 秒，边说边预览，支持本地热词和点选改词。超过约 7 秒的录音在封段、定稿时自动补标点和规整数字，可关闭。
- 离线听写无需密钥，失败不会转云端。预览可能修订，专名、数字和嘈杂环境下建议核对。翻译和 AI 润色仍依赖网络。
- 云端按服务分别加密保存密钥。服务商明确返回欠费、余额不足或额度耗尽时，轻言会提示具体原因。

主包带 ONNX Runtime 1.25.1，扩展含阿里巴巴 FunAudioLLM 的 SenseVoiceSmall（csukuangfj INT8 导出）与词表。原创代码使用 MITNC-1.0，第三方内容各自授权，详见[来源声明](https://github.com/luoxiaomac/qingyan-android/blob/v0.3.1-preview/NOTICE.md)和 [FunASR 模型许可](https://github.com/modelscope/FunASR/blob/main/MODEL_LICENSE)。

对应源码见 qingyan-source.zip，三个文件的校验值见 SHA256SUMS。
