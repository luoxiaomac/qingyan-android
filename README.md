<p align="center">
  <img src="docs/images/logo.png" width="88" alt="轻言输入法 Logo">
</p>

<h1 align="center">轻言输入法 · Qingyan</h1>

<p align="center">
  <strong>说中文、打中文，直接用对方的母语发 X 和聊天。</strong>
</p>

<p align="center">
  <a href="https://github.com/luoxiaomac/qingyan-android/releases/tag/v0.24.0-preview">下载 Android 预览版</a> ·
  <a href="GUIDE.md">使用手册</a> ·
  <a href="AGENTS.md">让 AI 帮你改</a> ·
  <a href="docs/hello.md">为什么重写</a> ·
  <a href="ROADMAP.md">更新计划</a>
</p>

轻言是一款独立的 Android 拼音输入法（Java + C++17，无 Gradle、零第三方运行库），平时完全离线打字，同时把**语音听写**和**大模型翻译**直接做进键盘——特别适合在 X 上刷时间线、发帖、回日本/欧美/拉美网友评论，不用来回切翻译软件，也不会把一句吐槽翻成商务邮件。

<p align="center">
  <img src="docs/images/voice.png" width="31%" alt="长按空格开始听写，上滑取消">
  <img src="docs/images/mixed.png" width="31%" alt="中文模式输入 claudemoxing，候选显示 Claude模型">
  <img src="docs/images/keyboard.png" width="31%" alt="全拼键盘和试打区">
</p>

当前源码还支持长按九键拼音定位读音、听写后 3 秒撤回或改标点，以及用 [JSON 配置](AGENTS.md#可分享配置) 定制配色、快捷短语和翻译风格。已发布的预览包可能尚未包含这些改动。

## 语音输入：短句顺手，长段不累

- **说一小句，长按空格**：无拼音时按住空格，首帧录音就绪即震动提示，松手出字，上滑取消。支持快速（120ms）/ 标准（220ms）/ 稳妥（400ms）三档，连打时自动延后防误触，默认短按和横滑不开麦。可单独开启「空格按下即预录」，短按也会启用麦克风，确认长按后才向识别服务发送音频。
- **说一长段，用语音面板**：点一下开始，再点一下结束（最长 60 秒）；实时识别中可直接用两侧键删字、插标点、换行。
- **语音引擎自选**：支持 **腾讯混元**（实时流式 + 可选整句复识）、**豆包 Seed-ASR**（实时流式）以及任意 **Whisper 兼容接口**，支持最多 20 个个人热词。
- **张嘴说中文，直接出外语**：配好「文A」后，在语音面板左右一扫切目标语言，说完直接翻译上屏。

## 文A 翻译：发 X、回评论像本地人

- **草稿即译**：在 X 或任意聊天框里点 **文A**，用中文打草稿（或直接语音），选好字停顿约 1.2 秒，译文自动填入输入框；看一眼，自己决定发不发（也可关闭自动翻译改为手动点译）。
- **模型自选**：支持 **Gemini**、**DeepSeek** 和任意 **OpenAI 兼容接口**（自填 API Key，可改地址与模型），支持英、日、西语（墨西哥）、韩、葡、法、德和简中。
- **语气自己定**：内置自然、社交平台、好友聊天、理性讨论、商务风格，也可填自定义风格——发 X 回熟人帖子直接这么写：

> 像在回一个熟人的帖子。保留我的吐槽，别替我解释笑点，也别替我加感叹号。

## 日常打字与隐私

- **安装即用**：安装 [ARM64 APK](https://github.com/luoxiaomac/qingyan-android/releases/download/v0.24.0-preview/qingyan-arm64-preview.apk)（Android 8.0+），全拼、九键、中英混输（如 `wifimima`、`claudemoxing`）与英文补全直接可用；内置 81,636 条中文词条、18,000 英文词，支持加装万象语法模型和 4M 神经重排。
- **顺手手势**：上滑逗号输句号，横滑空格移光标，双击英文 Shift 锁定大写，九键左侧拼音栏逐音节筛选。
- **离线打字**：拼音、候选排序和个人学习在本机完成。剪贴板历史默认关闭。验证码提示默认开启，仅在普通输入框中检查 60 秒内的非敏感剪贴板，可在设置中关闭。
- **自备密钥**：公开安装包不附赠翻译或听写账号。首次使用需自行配置。覆盖安装通常会保留手机里已有的密钥。[查看 0.24.0 安装包核验记录](docs/verification-0.24.md)。
- **何时联网**：文A 默认在草稿停顿后自动发送翻译请求。实时听写会边说边上传，整句复识可能再发送一次录音。在线下载词典和模型也会访问下载源。详见[隐私与许可](GUIDE.md#隐私与许可)。

九键和全拼的回放结果、测试条件和已知局限见[打字实测](docs/typing-review.md)。

## 构建与 AI Agent 定制

纯 Java + C++17，直接用 Android SDK、NDK 和 Python 标准库构建。想改主题、手势、词表或提示词默认值，把仓库和 [AGENTS.md](AGENTS.md) 交给你喜欢的 AI 即可：

```sh
python3 tools/build.py test
python3 tests/composition.py
python3 tools/build.py apk
```

[构建环境与校验](GUIDE.md#构建与验证) · [解码引擎](engine) · [Android 端](app/src/main/java/org/qingyan/ink) · [解码设计记录](RIME-BOUNDARIES.md)

## 许可

轻言原创代码与文档采用 [MIT + NO CLAUDE（MITNC-1.0）](LICENSE)（带有特定主体排除条款的源码可用许可，不符合 OSI 开源定义；独立用户为自己的目的选择工具见第 2(c) 条）。词典数据与第三方材料保留各自许可，详见 [NOTICE.md](NOTICE.md)、[中文词表来源](data/licenses/SOURCES.txt)与[英文词表来源](data/licenses/EN_SOURCES.txt)。
