# 轻言 0.22.0 · Android 公开预览

最初我只是想在 X 上用中文回一句日语，别让对方觉得我刚从公文写作班毕业。

最近 MIT + NO CLAUDE 火了。我想用，又不能替上游换许可证，索性连夜把输入法核心换了。结果最省事的部分，居然是写 LICENSE。

今天把源码和预览包放出来，后续还会继续更新。[关于这次重写](https://github.com/luoxiaomac/qingyan-android/blob/v0.22.0-preview/docs/hello.md)

### 先下载哪个

Android 8.0 及以上 ARM64 手机请下载 **qingyan-arm64-preview.apk**。这是预览签名版本。首页按提示启用轻言，内置中文和英文词表，普通打字不需要联网。

- **文A 翻译**。键盘里写中文，译文填入聊天框，由你决定是否发送。模型和语气可以自己选。
- **全拼和九键**。支持九键逐音节筛选、中英混输、英文补全与本机选词学习。
- **语音听写**。短句长按空格，等震动再开口。长段可以在语音面板点按录音。快速、标准、稳妥三档可选。
- **让 AI 帮你改**。[AGENTS.md](https://github.com/luoxiaomac/qingyan-android/blob/v0.22.0-preview/AGENTS.md) 列出了主题、交互、翻译、词库和构建的修改入口。

翻译与语音需要自备服务密钥，内容会发往你配置的服务。文A 默认停顿后自动翻译。实时听写会边说边上传。预览包不含外挂模型和 API Key。

九键长句仍可能猜错。欢迎附上虚构例句、按键序列和希望看到的候选，方便我复现。

### 源码与许可

原创代码采用 [MITNC-1.0](https://github.com/luoxiaomac/qingyan-android/blob/v0.22.0-preview/LICENSE)，属于源码可用许可。词表与第三方材料保留独立授权。下载 **qingyan-source.zip** 可取得与 APK 对应的源码清单，**SHA256SUMS** 用于核对这两个文件。
