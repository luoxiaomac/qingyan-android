# 轻言 0.27.0 · Android 公开预览

[下载 ARM64 安装包](https://github.com/luoxiaomac/qingyan-android/releases/download/v0.27.0-preview/qingyan-arm64-preview.apk) · [全部附件与校验值](https://github.com/luoxiaomac/qingyan-android/releases/tag/v0.27.0-preview) · [对应源码](https://github.com/luoxiaomac/qingyan-android/tree/v0.27.0-preview)

## 这版有什么变化

- **表情和下一词联想**。打出「哈哈」可以接 😄，「笑死」接 🤣，「谢谢」接 🙏。点中文联想词后能继续接词。安装万象后，联想栏还会尝试补一个三字词，保留原有二字首选。
- **退格重选**。中文上屏后 3.5 秒内，光标还在原处且前文匹配时，按退格可以恢复拼音或九键编码，并撤销最近一次学习。
- **大屏分体键盘**。展开折叠屏或使用平板时，26 键可左右分体，两侧都有空格。按键和候选字号可以分开调整。
- **快捷短语与英文输入**。在「输入与隐私」里添加缩写。邮箱和网址框提供常用后缀，英文支持句首大写与双空格补句号。
- **最近使用**。常用表情和符号保存在本机。关闭学习或进入隐私框时不读取、不记录，可在「输入与隐私」中清空。
- **后台处理**。万象联想和 4M 神经重排分开执行。增加纠错耗时跟踪，保留原有拼音解码和纠错规则。

## 下载与升级

Android 8.0 及以上 ARM64 设备下载 `qingyan-arm64-preview.apk`。与 0.26.0 公开版签名一致，可直接覆盖升级。大词典没有变化，已安装的用户无需重复下载。

`qingyan-source.zip` 是本次构建的对应源码。可选词典 `qingyan-large-v4.qyd` 的许可见 `qingyan-large-v4-NOTICES.txt`。附件校验值见 `SHA256SUMS`。程序采用 [MITNC-1.0](https://github.com/luoxiaomac/qingyan-android/blob/v0.27.0-preview/LICENSE)，数据与第三方材料见 [NOTICE](https://github.com/luoxiaomac/qingyan-android/blob/v0.27.0-preview/NOTICE.md)。
