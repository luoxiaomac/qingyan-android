# 轻言 0.28.2 · Android 公开预览

[下载 ARM64 安装包](https://github.com/luoxiaomac/qingyan-android/releases/download/v0.28.2-preview/qingyan-arm64-preview.apk) · [全部附件与校验值](https://github.com/luoxiaomac/qingyan-android/releases/tag/v0.28.2-preview) · [对应源码](https://github.com/luoxiaomac/qingyan-android/tree/v0.28.2-preview)

## 这版有什么变化

- **松手继续录音。** 长按空格或按语音键盘的录音球，松手后都可以继续说，再点中央方块停止。按住时上滑取消，松手后可点「取消」或 ×。两种入口都处理过短录音、近乎静音和流式识别没有文字的情况，减少无效重试弹窗。
- **防止误触。** 空格录音浮层显示时，底下的按键暂停响应。点空白处不会结束录音，点中央方块或「点击停止」才会结束。
- **复制后点文字粘贴。** 「AI 怎么回」工具栏左侧直接显示单行文字预览，移除剪贴板图标。长消息自动省略，点预览可粘贴全文。右侧按钮用于请求 AI 回复。

使用实时听写时，长按激活后音频会发送至你配置的服务。取消可以停止后续发送，已经发送的部分无法撤回。

## 下载与升级

Android 8.0 及以上 ARM64 设备下载 `qingyan-arm64-preview.apk`。与 0.28.1 预览版签名一致，可直接覆盖升级。大词典没有变化，已安装的用户无需重复下载。

`qingyan-source.zip` 是本次构建的对应源码。可选词典 `qingyan-large-v4.qyd` 的许可见 `qingyan-large-v4-NOTICES.txt`。附件校验值见 `SHA256SUMS`。程序采用 [MITNC-1.0](https://github.com/luoxiaomac/qingyan-android/blob/v0.28.2-preview/LICENSE)，数据与第三方材料见 [NOTICE](https://github.com/luoxiaomac/qingyan-android/blob/v0.28.2-preview/NOTICE.md)。
