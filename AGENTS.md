# 给帮忙改轻言的 AI

先读 [README](README.md) 了解使用流程，再看 [手册](GUIDE.md) 与 [许可边界](NOTICE.md)。这是独立的 Android 输入法工程。用户只想改翻译语气、主题、工具栏或震动时，先看看设置里能否直接完成。

## 从哪里改

APK 的中文拼音词典来自 `tools/large.py` 和 `data/large-*.tsv`，构建会核对 v4 基线和声明。改动增量词条后核对生成的 SHA-256 和条数，同步更新 `tools/build.py`、版本及说明。已公开的版本号不可复用。`build/ink.qyd` 是基础回归词典，不能代替 APK 实际内置的 v8 做验收。

下表的 Java 文件都在 [org.qingyan.ink](app/src/main/java/org/qingyan/ink)。

| 目标 | 入口 | 容易漏掉的事 |
| --- | --- | --- |
| 翻译、润色与 AI 定制 | Cloud.java（translate、rewrite、generateProfile），ServiceSettings.java，QingyanService.java 的草稿与选区改写流程 | 保持已有语言下标与用户选项一致。原文按数据处理，保留名字、语气、换行和链接，输出只有正文；AI 生成的配置必须过 Profile.read 严格校验并由用户确认。 |
| 外观、键位、面板与配置分享 | Appearance.java、Keyboard.java、DeckPanels.java、DialogStyle.java、KeyArt.java、NineRail.java、Profile.java | 检查浅色、深色、拟态、横屏、系统底栏和窄屏。图标变小也要保留足够的触控范围。导出配置严禁包含密钥或隐私数据。 |
| 滑动、震动、音效、剪贴板与热区 | KeyGrid.java、Hitbox.java、KeyPulse.java、KeySound.java、SpaceHold.java、DeleteDrag.java、TouchCalibrator.java、ClipboardController.java | 选词优先，横滑移光标，左滑删词先预选再删，默认长按才开麦且按下即预录（可关），确认长按前不发送音频，首帧就绪再给提示。测试多指、取消和切换输入框。 |
| 语音三档 | VoiceSettings.java、ServiceSettings.java、Cloud.Target、QwenPack.java、QwenService.java | 浏览和取消不能切档。智能整理独立选择模型。完全离线不能发送音频或文字。改动后核对轻量版和完整版，见 offline-asr/qwen/README.md。 |
| 语音链路与后处理 | SpeechController.java、Microphone.java、SpeechFrames.java、LiveSpeech.java、TencentSentence.java、Dictation.java、SpeechText.java、VoicePanel.java、VoiceOverlay.java | 保留首帧，取消和切换输入框后丢弃迟到的结果。真实录音与云端测试须由用户授权。 |
| 中文词、简繁、排版、算式、学习与表情 | data/chat.tsv、readings.tsv、keypad.tsv、zh_s2t.tsv，Personal.java、LearningStore.java、NextWord.java、EmojiSuggest.java、SmartCandidate.java、Traditional.java、TextPolish.java、RepairPolicy.java，tools/builtin.py | 一个词的多种读音可共存。别用整句硬编码修一条测试。词库更新先保留原始频次，改读音时指定旧音。 |
| 英文补全与混输 | data/en_*.tsv、English.java、Mixed.java | 词表按小写键排序，检查中文简拼与完整读音冲突。补全要点选，空格不代替用户改词。 |
| 拼音切分、重排与候选 | engine/decoder.cpp、keypad.h、ranking.h、gram.h、neural.h，app/src/main/cpp/session.cpp，Neural.java、SentenceRanker.java | 分开测全拼、九键。比较开关语法模型与 4M 重排前后的首选、前五和尾延迟。 |
| 包导入与构建 | PackSettings.java、DictionaryStore.java、PackDownload.java、PackSources.java、tools/build.py、tools/snapshot.py | 验证、索引和下载放后台。新增源码或资源后检查源码归档白名单。 |

## 给设置增加功能

1. 先在现有页面找位置。`KeyboardSettings` 管键盘偏好、隐私和配置，`VoiceSettings` 管听写方式，`ServiceSettings` 管翻译及云端凭据，`PackSettings` 管词典。首页只放常用入口和当前状态。
2. 在 `SettingsCatalog` 登记用户能想到的搜索词。用唯一、稳定的英文标签标记直接挂在页面正文的目标卡片，和 Link 的 anchor 保持一致。搜索只读静态目录。
3. 新页面只追加 ID，保留旧版键盘快捷入口。在 `SettingsCatalog` 增加标题和分组，在 `SettingsHome` 增加图标与摘要，在 `MainActivity` 接到对应的页面构建器。不要在浏览或取消时启动下载、替用户切换云服务或扩大授权范围。
4. 更新 `tests/SettingsTest.java` 和使用手册。用 `tests/settings_device.py` 回放首次开启与选择、搜索和取消。再检查窄屏放大字号、深色和横屏软键盘，确认固定按钮不挡输入框。普通输入、试打和本机搜索不得触发网络请求。

## 可以直接交给 Agent 的任务

> 帮我加一套暖灰色主题，保留现有主题编号和默认值。先列出要改的文件，再做最小改动。用浅色和深色输入框检查全拼、九键、候选和按下状态，给我截图和测试结果。只在本地构建。

> 帮我把墨西哥西班牙语的社交翻译调得更像朋友间聊天。先给我一段可粘贴到自定义风格的提示词，再用五句虚构对话解释如何判断效果。不要读取密钥或调用付费服务。

## 修改和交付

- 应用用 Android SDK、Java 和 C++17，构建用 Python 标准库。保留直接构建流程。不要引入旧工程源码或不明来源的数据。
- 不把输入框内容、剪贴板、音频、密钥、签名文件写进日志、样例或提交。测试使用虚构文本与临时凭据。没有用户指令时不联网发送内容。
- 改引擎先跑 `python3 tools/build.py sanitize`。通用检查为 `python3 tools/build.py test`（已含 `tests/composition.py`）、`python3 tools/build.py apk` 和 `(cd build && shasum -a 256 -c SHA256SUMS)`。环境版本见 [构建说明](GUIDE.md#构建与验证)。
- 交付两版时，按 [Qwen 构建说明](offline-asr/qwen/README.md) 准备引擎，再运行 `python3 tools/build.py release` 和 `(cd build && shasum -a 256 -c QWEN-SHA256SUMS)`。核对两个 APK 的签名、各自的源码清单和 Git 标签。解包检查凭据与私有文件，只上传逐项确认过的附件。
- 新增项目源码使用 `SPDX-License-Identifier: LicenseRef-MITNC-1.0`。独立数据按其原许可保留声明和来源。发布包里不要混入私有模型、真实用户数据或本地签名文件。
- 交付时写明改动、实测环境、尚未验证的项目。没有明确授权时不提交、不推送、不安装到用户手机。

## 可分享配置

在「更多设置 → 分享设置」导出 JSON。优先只修改需要的字段，保存为 UTF-8，最多 64 KiB。导入需用户看过预览并确认。示例使用虚构短语。

```json
{
  "version": 1,
  "theme": 5,
  "height": 100,
  "symbolSwipe": 0,
  "colors": {"accent": "#0D8174", "orbTop": "#E9FFF9"},
  "ninePunctuation": ["，", "。", "！", "？"],
  "phrases": {"wmdh": "我们待会儿见"},
  "style": 5,
  "custom": "保持原意，像朋友聊天一样简短自然。"
}
```

- version 必填。主题编号 0–6 对应 Appearance.THEMES，键高 85–125，滑动方式 0–2。颜色键见 Profile.PALETTE，值为 #RRGGBB 或 #AARRGGBB。导入 theme 时不带 colors 或手动换主题会重置自定义颜色。
- 九键标点 1–9 项，互不重复，每项一至两个标点或符号。短语最多 128 条，编码是 2–32 个小写英文字母或 2–9 组成的 2–32 位数字，内容最多 64 字。提供 colors、phrases 或 ninePunctuation 会替换对应的整组设置。
- 风格编号见 Cloud.STYLE，仅 5 需要同时给出 custom，最多 2048 字。默认导出不含自定义短语或自定义提示词。请勿索取用户的私密配置或把真实数据写进示例。
