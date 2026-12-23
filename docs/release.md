# 轻言 0.28.1 · Android 公开预览

[下载 ARM64 安装包](https://github.com/luoxiaomac/qingyan-android/releases/download/v0.28.1-preview/qingyan-arm64-preview.apk) · [全部附件与校验值](https://github.com/luoxiaomac/qingyan-android/releases/tag/v0.28.1-preview) · [对应源码](https://github.com/luoxiaomac/qingyan-android/tree/v0.28.1-preview)

## 这版有什么变化

- **退格正常删字。** 中文刚上屏，按退格也只删一个字。需要改整句时，3.5 秒内点右侧「重选」恢复全拼或九键编码。
- **长按空格后，松手继续录音。** 点中央停止键结束听写并上屏。按住时可以上滑取消，松手后也可以点左上角「取消」。单次最长 60 秒。独立语音键盘的操作不变。
- **减少误触后的弹窗。** 刚启动就点停、录音近乎无声，或流式识别明确返回空结果且没有预览文字时，不再提示重试。真正的识别故障仍保留重试入口。
- **「AI 怎么回」靠右显示。** 左侧留给粘贴和剪贴板，工具栏不再展示复制的消息。点「AI 怎么回」才会请求生成回复。

使用实时听写时，长按激活后音频会发送至你配置的服务。取消可以停止后续发送，已经发送的部分无法撤回。

## 下载与升级

Android 8.0 及以上 ARM64 设备下载 `qingyan-arm64-preview.apk`。与 0.27.0、0.28.0 预览版签名一致，可直接覆盖升级。大词典没有变化，已安装的用户无需重复下载。

`qingyan-source.zip` 是本次构建的对应源码。可选词典 `qingyan-large-v4.qyd` 的许可见 `qingyan-large-v4-NOTICES.txt`。附件校验值见 `SHA256SUMS`。程序采用 [MITNC-1.0](https://github.com/luoxiaomac/qingyan-android/blob/v0.28.1-preview/LICENSE)，数据与第三方材料见 [NOTICE](https://github.com/luoxiaomac/qingyan-android/blob/v0.28.1-preview/NOTICE.md)。
