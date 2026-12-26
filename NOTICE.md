# 软件与数据来源

轻言原创代码、图形、测试、构建脚本与项目文档使用 [MIT + NO CLAUDE 1.0](LICENSE)，标识为 `LicenseRef-MITNC-1.0`。许可文本采用 [the-shop/mitnc](https://github.com/the-shop/mitnc) 模板。APK 内可查阅 `assets/legal/MITNC-1.0.txt`。

**数据单独授权。** 根许可证的排除条款不适用于独立许可的词表及第三方内容。data/ 中轻言原创词表及修订沿用 [MIT](data/licenses/Qingyan-MIT.txt)，其他部分按各自来源的许可使用。

内置基础词表 data/dictionary.tsv 汇集公开词汇、读音、汇总频次与轻言原创词条，经过筛选、纠音和补词。第三方数据保留各自许可，详见 [来源与修改记录](data/licenses/SOURCES.txt) 及同目录许可原文，APK 内位于 assets/legal/dictionary/。data/chat.tsv 是手工设置的日常用语频次下限，不含用户输入记录。

英文补全、缩写和混输使用 data/en_*.tsv。上游包括 AOSP LatinIME 与 SymSpell 词频数据，另有轻言原创词条。详见 [英文数据来源与修改](data/licenses/EN_SOURCES.txt) 和同目录声明。第三方数据沿用原授权。

Android 框架、字体和系统输入服务由设备提供。构建使用 JDK、Android SDK 与 NDK，工具本身各自保留原授权。预览 APK 随附本项目许可及 NDK 自带的完整 NOTICE 与 NOTICE.toolchain，位于 assets/legal/，作为工具链及可能链接的运行时部分的声明。声明覆盖整个工具集，不能据此推断所有列出的组件都打入 APK。打字引擎 libink 不链接 libc++。本机语音桥接库使用 NDK 静态 C++ 运行库。

旧版轻言、小企鹅输入法和 Rime 的代码、布局资源、词库、模型、脚本、构建产物不随本项目分发。旧项目的许可不变。未来导入任何外部内容前，应单独记录来源、版本、可再分发范围和需要随包保留的声明。

轻言支持从本地导入或按用户指令通过 HTTPS 下载外部 QYD1 词典和 Rime::Grammar/1.0 语法模型。外部文件在应用私有目录独立保存，不参与源码归档或构建，也不因导入而改用本项目的许可。

句内模型适配器按公开的 [Octagram 文件格式](https://github.com/lotem/librime-octagram/tree/57d18b9f58e5284bd891d559f6bdd16cf60341e9/src)独立实现，采用轻言自有的搜索和计分规则。外部模型示例为 amzxyz 的[万象 LTS](https://github.com/amzxyz/rime-wanxiang-data/releases/tag/LTS)，可查阅[作者授权答复](https://github.com/amzxyz/rime-wanxiang/discussions/1318)和 [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)。应用预设了万象简体 LTS 的上游下载地址及 SHA-256 校验值，用户主动确认下载后才获取文件。模型本体未随 APK 或源码包分发。0.3.6 两版 APK 均内置轻言大词典 v8，基于 v4 及四份轻言增量词表构建，保留原始许可和署名，详见 APK 中的 assets/legal/dictionary/LARGE-NOTICES.txt 及 [构建说明](GUIDE.md#构建与验证)。另行托管或分发时请核对所选版本的数据许可、署名与分发要求。

翻译及语音通道使用 Android 平台和 Java 标准接口独立实现，按服务商的 API 协议通信。未捆绑云端服务密钥或旧项目源码。服务由使用者自行选择和授权。

可选 [msime/pinyin-ime-reranker-4M](https://huggingface.co/msime/pinyin-ime-reranker-4M/tree/9b1234ccf92e1033ce4b77af0b96e04cfbbd53e7) 可由用户主动下载或导入。模型接口仅实现针对固定文件布局的本地计算。仓库未附带该 4M 模型的权重或配套词表。使用者导入的权重及其元数据、语料署名按文件原许可处理。导入时保留原文件，不改变其授权。对照测试中使用的外部文件不作为项目发布内容。

## 测试数据

tests/device/ 中的 context、mixed、t9 三组评测样本来自 [LCCC 验证集](https://github.com/thu-coai/CDial-GPT)。脚本抽取短句、部分上文及按键编码，供回放评测。上游 [MIT 声明](tests/device/LCCC-LICENSE.txt) 随源码保留。评测文件不进入 APK，也不作为 v8 词典的来源。

## 离线语音

主程序包含 Microsoft [ONNX Runtime Android 1.25.1](https://github.com/microsoft/onnxruntime/tree/v1.25.1) 的 ARM64 运行库。MIT 许可及第三方声明随主包放在 assets/legal/voice/。主包编译时使用下述词表生成本地词典索引。

为兼容旧版，保留 [SenseVoiceSmall](https://huggingface.co/FunAudioLLM/SenseVoiceSmall) 模型名及来源。作者为 Alibaba Group / FunAudioLLM。采用 [csukuangfj 的 INT8 ONNX 导出及词表](https://huggingface.co/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17/tree/2365baeacb507f821a0c8120fcee3d484dba7a07)，权重未经轻言修改。适用 [FunASR Model Open Source License Agreement v1.1](https://github.com/modelscope/FunASR/blob/main/MODEL_LICENSE)，两版 APK 均附 FunASR.txt。旧版扩展另含从内置词典构建的读音表，许可见 assets/legal/dictionary/。上述独立材料不受轻言原创代码排除条款约束。

离线 Paraformer 使用阿里达摩院 [Paraformer 中文通用模型](https://www.modelscope.cn/models/damo/speech_paraformer-large-vad-punc_asr_nat-zh-cn-16k-common-vocab8404-onnx) 的 [csukuangfj INT8 导出与词表](https://huggingface.co/csukuangfj/sherpa-onnx-paraformer-zh-2023-09-14/tree/def027084691107096b5ebba69785756d63de6c5)。该导出仓库标注 Apache-2.0，主包包含未修改的 tokens.txt（文件名 para-tokens.txt）和 assets/legal/dictionary/Apache-2.0.txt，保留上游 FunASR 模型许可说明。权重按需单独下载，主包不包含 sherpa-onnx 代码。


完整版的 Qwen 引擎基于 [speech.cpp](https://github.com/nyosegawa/speech.cpp/tree/d4b53e6091d28e0f127e718aec06eaa433f407dd) 和 ggml，使用各自的 MIT 许可。轻言增加增量编码、模型裁剪与 Android 接口，相关版本及声明见 `assets/legal/qwen/`。用户主动下载 [Qwen3-ASR-0.6B](https://huggingface.co/Qwen/Qwen3-ASR-0.6B) 的 [sakasegawa Q8_0 GGUF](https://huggingface.co/sakasegawa/Qwen3-ASR-0.6B-GGUF/tree/e6744a19008a6296a361d58868077101e85d210b)，轻言在本机裁剪词表、合并规则和对应权重行，生成修改版。权重沿用 Apache-2.0，未放入 APK 或源码包。上游许可独立保留。
