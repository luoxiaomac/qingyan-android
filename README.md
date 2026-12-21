# 轻言输入法 · Qingyan

**用中文打草稿，用对方习惯的语言聊天。**

我想在 X 上回一句日语，结果翻译出来像在给对方发商务邮件。于是我做了轻言。它是一款 Android 拼音输入法，平时可以离线打字，想跨语言聊天时，点一下键盘上的 **文A**。

[下载 Android 预览版](https://github.com/luoxiaomac/qingyan-android/releases/tag/v0.22.0-preview) · [使用手册](GUIDE.md) · [让 AI 帮你改](AGENTS.md) · [为什么重写](docs/hello.md) · [更新计划](ROADMAP.md)

<p>
  <img src="docs/images/keyboard.png" width="31%" alt="全拼键盘和试打区">
  <img src="docs/images/mixed.png" width="31%" alt="中文模式输入 claudemoxing，候选显示 Claude模型">
  <img src="docs/images/voice.png" width="31%" alt="长按空格开始听写，上滑取消">
</p>

## 先试一句

安装 [ARM64 APK](https://github.com/luoxiaomac/qingyan-android/releases/download/v0.22.0-preview/qingyan-arm64-preview.apk)（Android 8.0 及以上）。打开轻言，按首页引导启用键盘，切换到轻言。全拼、九键和英文补全都能直接用，无需账号或下载模型。

1. 在「文A 翻译」里选 Gemini、DeepSeek 或 OpenAI 兼容接口，填入自己的 API Key。兼容服务可改地址和模型。
2. 在聊天框唤起键盘，点 **文A**，选「西班牙语（墨西哥）」和喜欢的表达风格。风格在轻言设置里选。
3. 在键盘上方的小框里打「刚看到，笑死我了」。选好字后停顿约 1.2 秒，译文会填入聊天框。看一眼，自己决定发不发。

还可以选英语、日语、韩语、葡萄牙语、法语、德语和简体中文。想先斟酌一下，可以关掉自动翻译。想让译文更像自己，可以把下面这句填进自定义风格。

> 像在回一个熟人的帖子。保留我的吐槽，别替我解释笑点，也别替我加感叹号。

## 平时怎么用

| 想做什么 | 怎么操作 |
| --- | --- |
| 打拼音 | 全拼试试 `xx`、`zsyh`。九键遇到同码词，点左侧拼音栏逐音节筛选。 |
| 中英混输 | 中文全拼下输入 `wifimima`、`claudemoxing`。切到英文，输入 `dont`，点候选得到 `don't`。 |
| 少切几次键盘 | 上滑逗号输入句号，横滑空格移动光标，双击英文 Shift 锁定大写。 |
| 说一小句 | 配置语音服务后，长按空格，等震动再说，松手识别，上滑取消。 |
| 说一长段 | 在语音面板点一下开始，再点一下结束。支持腾讯、豆包 Seed-ASR 和 Whisper 兼容接口。 |

内置 81,636 条中文词语与读音记录、18,000 个英文词。可以单独加装万象语法模型和 4M 神经重排模型。九键长句和同码词仍在优化，欢迎带着按键序列和期望候选来[提问题](https://github.com/luoxiaomac/qingyan-android/issues)，请用虚构示例，别贴私聊或密钥。

## 哪些内容会离开手机

- **普通打字离线运行。** 选词学习默认开启，记录留在本机，可关闭或清空。剪贴板历史默认关闭。
- **文A** 会把草稿和风格要求发给你选的服务。自动翻译默认开启，停顿就可能发出请求。只有你自己点发送，消息才会发给聊天对象。
- **语音** 会传送录音。实时识别会在说话时传送音频和配置的热词，上滑取消不能撤回已经传出的部分。轻点空格不会预录。
- **下载** 需要你确认。外部模型、服务密钥都没有打进 APK。云服务可能收费，具体以你的账号为准。详见[隐私与许可](GUIDE.md#隐私与许可)。

## 想改点什么

Java + C++17，直接用 Android SDK、NDK 和 Python 标准库构建。没有 Gradle、第三方运行库或内置云端账号。普通用户改翻译风格不用编译。想改主题、交互、词表或提示词默认值，见 [AGENTS.md](AGENTS.md)。

```sh
python3 tools/build.py test
python3 tests/composition.py
python3 tools/build.py apk
```

[构建环境与校验](GUIDE.md#构建与验证) · [解码引擎](engine) · [Android 端](app/src/main/java/org/qingyan/ink) · [解码设计记录](RIME-BOUNDARIES.md)

## 许可

轻言原创代码与文档采用 [MIT + NO CLAUDE（MITNC-1.0）](LICENSE)。这是一份带有特定主体排除条款的源码可用许可，与标准 MIT 不同，不符合 OSI 开源定义。独立用户为自己的目的选择工具，见第 2(c) 条。再分发时须保留声明和排除条款。

词典数据另行授权，第三方材料保留各自许可。详见 [NOTICE.md](NOTICE.md)、[中文词表来源](data/licenses/SOURCES.txt)及[英文词表来源](data/licenses/EN_SOURCES.txt)。
