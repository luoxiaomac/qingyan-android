<p align="center">
  <img src="docs/images/logo.png" width="88" alt="轻言输入法 Logo">
</p>

<h1 align="center">轻言输入法 · Qingyan</h1>

<p align="center">
  <strong>说中文，直接打出英文。没网，也能把一段话说成文字。</strong>
</p>

<p align="center">
  Android · 全拼 / 九键 · 无广告 · 免注册<br>
  <a href="README.en.md">English</a> · <a href="#下载与安装">下载轻言</a> · <a href="GUIDE.md">使用手册</a> · <a href="docs/benchmarks.md">打字与语音实测</a> · <a href="docs/hello.md">为什么自己做输入法</a>
</p>

<p align="center">
  <img src="docs/images/show-typing.png" width="31%" alt="浅色全拼，输入 luying 首选露营">
  <img src="docs/images/show-nine.png" width="31%" alt="深色九键，输入 52334 出现咖啡和咖啡表情">
  <img src="docs/images/show-pink.png" width="31%" alt="马卡龙主题，连打 wifimima 得到 WiFi密码">
</p>
<p align="center"><sub>全拼 · 今天去露营　 / 　九键 · 我想喝咖啡　 / 　中英混输 · WiFi 密码</sub></p>

我做轻言，最早是想去 X 的日文区跟人聊天。翻译得让人看懂还不够，我希望它读起来像当地人随手回的一句话，还得保留我自己的语气。

后来我越来越常用语音跟 AI 聊天，又希望能一口气说完一大段，中间夹着英文、数字和产品名，松手就能发。现在，想要快就开实时听写，想要一段整理好的文字就用 DeepSeek，想全程离线就选 Qwen。

至于每天用得最多的中文打字，**我的标准是，从大厂输入法换过来，手感不能打折。** 为了这个目标，从拇指落在键缝时算哪个字母，到空格多长、删除键多高、按下去震几分，我们都来回试过。

同样的 82 句，断网用全拼打完，按一次空格，轻言整句打对了 **75 句**，搜狗 71 句，微信 69 句。换成九键，微信和搜狗都领先。我们也故意按错、漏按，看看有多少句能救回来。[看完整对照](docs/benchmarks.md) · Android 14 模拟器，轻言 0.3.8 开启万象和 4M，开发者自测。

![0.3.8 开启万象和 4M，正常全拼和九键离线同题测试](docs/images/compare-typing.png)

## 放心打快一点

- **全拼打偏了，先别急着删。** 轻言会慢慢适应你拇指的落点。连着按偏两次，或者隔几个字母又按偏了，拼音切不开时也会尝试纠正。中文里夹英文，直接打 `wifimima` 就能选「WiFi密码」。
- **英文不用来回切。** 中文状态下可以补全英文单词，切到英文还能纠正换序、漏键和邻键。想连打英文，双击 Shift 锁定大写，选词后的自动空格也能关。
- **九键少翻几页。** 同一串数字可以是好几个词。比如打完「明天早上」再按 `22694`，装好可选的语言模型，前面的字就能帮「包子」往前排。想自己定读音，左边直接选。
- **记得住，也忘得掉。** 两到四个字的生僻人名，逐字选出来一次就能记住。学错了，长按候选点「忘记这个词」。
- **删多了，滑回来。** 全拼和英文没有待选内容时，左滑删除键预选文字，松手删除。误删了，3 秒内上滑删除键撤销。横滑空格还能微调光标。

**0.4 新增**　打「策略」时，`celue` 和 `celve` 都行。选对了误触后的候选，也尽量避免把错拼记成你的偏好。下面是 0.4 开发期间的同题回放，和上面的三家对比使用不同的测试工具。

![全拼 92 个错键用例，首选整句命中从 23 增至 51](docs/images/compare-repair.png)

## 语音输入

**想体验轻言最完整的语音功能，我推荐先用实时 ASR。** 在「语音输入 → 实时听写」里选腾讯混元 Hy-ASR 或豆包 Seed-ASR。边说边出字，常用的人名可以加进热词。再配好「文A」，左右滑动切换语言，说中文就能直接打出英文或日文。

**短句按住空格，震一下就说，松手结束。** 想说一长段，切到语音键盘，点一下开始，再点一下停止。

| 你想怎么说 | 推荐方式 | 录音去哪儿 |
| --- | --- | --- |
| 回消息，边说边出字，尽量少等 | **实时听写** · 腾讯混元 Hy-ASR 或豆包 Seed-ASR，还能接翻译 | 发给所选语音服务 |
| 给 AI 讲需求，一口气说完再断句 | **智能整理** · 手机上的 Paraformer 先听写，DeepSeek 再补标点、理数字、校对英文。随时可选「用原稿」 | 录音留在手机，整理时发送文字和相关提示 |
| 飞行模式下记灵感，或者不想把话发给任何服务 | **本机听写** · 按需下载 Paraformer 或 Qwen | 默认完全离线，录音和文字都留在手机 |

**整理这一步值不值得开？** 我们拿 187 段合成语音回放，其中 125 段夹了英文。按忽略标点、大小写等差异后的整句匹配算，Paraformer 原稿对了 127 段。把听写文字和备选交给 DeepSeek，救回 45 段，也改错了 3 段，最后对了 **169 段**。[听写准确率与等待时间](docs/benchmarks.md#语音)

![187 段合成录音听写实测，豆包 2.5 为接口单测，Qwen 1.7B 需专用权重](docs/images/compare-speech.png)

装好 Qwen 1.7B 后，可以单独开启「DeepSeek 智能纠错」。原文先上屏，遇到拿不准的英文词，候选栏可能提示「JetLab → GitLab」。点一下才换。仅发送两种拼法和附近的听写文字，不发送录音。[设置与隐私说明](GUIDE.md#qwen-check)

## 你说中文，输入框里直接出英文

在「文A」选英语，配好实时听写和翻译，说一句「我快到了，你们先点，不用等我」，聊天框里就能直接填入英文。译文上屏后，中文原稿会留在键盘上。把「我快到了」改成「我还有十分钟到」，轻言会更新刚才那段英文。点「完成」退出，消息由你自己发送。

不方便说话，就在键盘上方的小框里打中文。想回日本网友、跟墨西哥朋友开玩笑，切一下目标语言就好。**连翻译的脾气都可以自己写。**

> 像给熟人回消息，句子短一点。保留我的吐槽，别解释笑点，也别替我加感叹号。

没想好怎么回？复制对方的消息，点「AI 怎么回」，有三种回复可以挑。已经写好的文字也能直接选中润色、精简或翻译。

## 皮肤，说一句就能做

打开「文A 翻译 → AI 一句话定制」，试试这句。

> 给我一套雨天的键盘。雾灰色底，按键像白瓷，回车键用偏深的松绿色，字要清楚。

在输入法里就能生成、预览和保存配色。也能让 AI 帮你做快捷短语和翻译风格。平时还可以自己调按键回弹、震动、字号和工具栏，折叠屏展开后支持左右分体。

<p align="center">
  <img src="docs/images/show-speech.png" width="31%" alt="实时听写、智能整理和完全离线">
  <img src="docs/images/show-styles.png" width="31%" alt="文A 翻译语气，从好友聊天到自定义">
  <img src="docs/images/show-theme.png" width="31%" alt="键盘配色与用 AI 设计皮肤入口">
</p>
<p align="center"><sub>三种听写方式　 / 　自选翻译语气　 / 　键盘主题与 AI 定制</sub></p>

## 隐私

**无广告。日常打字、纠错、联想和个人学习都在本机完成。** 不用注册，不用填密钥。密码框和无痕输入停学，普通输入框可关闭读取光标前文。

剪贴板历史默认关闭，验证码提示默认在本机检查最近 60 秒内的非敏感剪贴内容。启用空格听写后，默认按下就开始本机预录，短按或滑动移光标会丢弃缓冲，不上传。预录可在「按键手感」关闭。

云端功能使用你自己配置的服务。翻译会发出草稿，生成回复要点「AI 怎么回」才会发送对方的消息。[哪些数据会发送、如何关闭和清除](GUIDE.md#隐私与许可)

## 下载与安装

**[下载轻言 0.4.8 预览版](https://github.com/luoxiao42/qingyan-input-method-android/releases/download/v0.4.8-preview/qingyan-arm64-preview.apk)**　Android 8.0 及以上 · ARM64　[更新日志与文件校验](docs/release.md)

只装一个 APK。旧标准版和 Qwen 离线版都可以直接覆盖升级。打字开箱即用，离线语音模型按需下载。

| 想怎么说 | 在「语音输入」里选 | 额外下载 |
| --- | --- | ---: |
| 实时出字、语音直译 | 实时听写 · 腾讯混元或豆包，需要自己的 API 凭据 | 无 |
| 轻量中文听写，或搭配 DeepSeek 整理 | 本机听写 · Paraformer，或选智能整理 | 232 MiB |
| 中英混说，优先轻快 | 本机听写 · Qwen 0.6B | 803 MiB |
| 中英混说和长句，优先精度 | 本机听写 · Qwen 1.7B | 1.47 GiB |

Qwen 需要 Android 9 及以上和兼容的 ARM64 处理器。点选模型后再确认下载。也可手动下载 [1.7B 专用模型](https://github.com/luoxiao42/qingyan-input-method-android/releases/download/qwen17-v1/qingyan-qwen3-asr-1.7b-zh-en-v1.gguf)，在「备用线路与本地导入」中选择文件。[备用镜像与校验值](offline-asr/qwen/README.md#mirrors) · [模型声明](https://github.com/luoxiao42/qingyan-input-method-android/releases/tag/qwen17-v1)

安装后打开轻言，点「去系统设置开启」，再回来点「选择轻言输入法」。之前装过外挂词典的用户，想用新版内置词典，请先留好自己的原文件，再到「词典与增强」点「恢复内置词典」。

<details>
<summary><strong>想开通语音、翻译或 AI 皮肤？点这里看接口和密钥</strong></summary>

只打字或完全离线听写，无需密钥。智能整理推荐 DeepSeek，翻译推荐 Gemini Flash，生成皮肤复用翻译配置。语音直译需要实时听写和翻译各配一家。智能整理也能选 Gemini、OpenAI 或兼容服务。

| 在轻言里选 | 开通或查看接口 | 需要填写 |
| --- | --- | --- |
| 腾讯混元 · 实时 | [腾讯云实时语音识别](https://cloud.tencent.com/document/product/1093/48982) | AppID、SecretId、SecretKey。默认引擎 `Hy-ASR` |
| 豆包 Seed-ASR · 实时 | [火山引擎语音识别](https://www.volcengine.com/docs/6561/1354869) | 新版填 API Key。资源 ID 有默认值，旧版在「接口与模型」补 App Key 并用 Access Key 鉴权 |
| Whisper 兼容 · 停止后识别 | [音频转写接口](https://platform.openai.com/docs/guides/speech-to-text) | API Key、HTTPS 基础地址、转写模型。服务须支持 `/audio/transcriptions` |
| Gemini | [Google AI Studio](https://ai.google.dev/gemini-api/docs/api-key) | Gemini API Key，选择账号可用的 Flash 模型 |
| DeepSeek | [DeepSeek 开放平台](https://platform.deepseek.com/api_keys) | API Key，默认 `deepseek-flash`（[模型列表](https://api-docs.deepseek.com/quick_start/pricing/)） |
| OpenAI 兼容 | 已有的聊天模型服务 | API Key、HTTPS 基础地址、模型名。服务须支持 `/chat/completions` |

展开「接口与模型」可以修改模型或资源 ID。兼容接口填到基础路径即可，例如 `https://api.openai.com/v1`，轻言会自动补上操作路径。

腾讯默认开启「整句复识」，符合条件的录音会在实时识别之外再提交一次，可能单独计费。只想用实时识别，可以在「实时听写 → 听写偏好与热词」里关掉。各服务独立计费，遇到欠费或额度不足，先检查对应平台的 API 余额和权限。

[三种听写方式、热词与原稿恢复](GUIDE.md#语音输入的三种方式)

</details>

## 技术与实测

内置 [v32 词典](docs/spoken.md#v32-现代词频校准)，共 **184,461 个不同词形**。这次全量校准了 2,363 条现代常用词频（清理冷门书面词压过日常高频词的问题），并收敛短词垃圾切分与冷门纠错。前台先给候选，可选的万象语法模型和 4M 神经模型在后台重排。按空格就确认眼前的候选，迟到的结果不会追改。

九键连打时，手指落在两键边缘，语法模型有足够把握才会把单次误触的修正提到首位，原首选仍可点选。中文 26 键支持 288 个混输组合，连打 `yongclaudecode` 可选「用Claude Code」。

在 Android 14 离线模拟器上，90 道有上文的九键同码题，双模型 **65 道首选命中，89 道在前五找到目标**。单开万象首选命中 67 道。不同场景各有优势。[按键和上屏延迟](docs/benchmarks.md#打字延迟) · [九键实测](docs/spoken.md#九键实测) · [全拼与九键回放](docs/typing-review.md)

<details>
<summary><strong>自己构建，或让 AI Agent 接着改</strong></summary>

纯 Java + C++17，直接用 Android SDK、NDK 和 Python 标准库构建。想改主题、手势、词表或提示词默认值，把仓库和 [AGENTS.md](AGENTS.md) 交给你喜欢的 AI。

首次打包会自动获取并核验 Qwen 引擎，也可[自行编译](offline-asr/qwen/README.md)。运行测试无需下载语音模型。

```sh
python3 tools/build.py test
python3 tools/build.py apk
```

`apk` 与 `release` 生成同一个安装包。

[构建环境与校验](GUIDE.md#构建与验证) · [解码引擎](engine) · [Android 端](app/src/main/java/org/qingyan/ink) · [解码设计记录](RIME-BOUNDARIES.md)

</details>

[后续计划](ROADMAP.md) · [全部版本与配套源码](https://github.com/luoxiao42/qingyan-input-method-android/releases/)

## 许可

轻言原创代码与文档采用 [MIT + NO CLAUDE（MITNC-1.0）](LICENSE)（带有特定主体排除条款的源码可用许可，不符合 OSI 开源定义。独立用户为自己的目的选择工具见第 2(c) 条）。词典数据与第三方材料保留各自许可，详见 [NOTICE.md](NOTICE.md)、[中文词表来源](data/licenses/SOURCES.txt)与[英文词表来源](data/licenses/EN_SOURCES.txt)。
