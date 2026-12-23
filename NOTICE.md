# 软件与数据来源

轻言原创代码、图形、测试、构建脚本与项目文档使用 [MIT + NO CLAUDE 1.0](LICENSE)，标识为 `LicenseRef-MITNC-1.0`。许可文本采用 [the-shop/mitnc](https://github.com/the-shop/mitnc) 模板。APK 内可查阅 `assets/legal/MITNC-1.0.txt`。

**数据单独授权。** 根许可证的排除条款不适用于独立许可的词表及第三方内容。data/ 中轻言原创词表及修订沿用 [MIT](data/licenses/Qingyan-MIT.txt)，其他部分按各自来源的许可使用。

内置基础词表 data/dictionary.tsv 汇集公开词汇、读音、汇总频次与轻言原创词条，经过筛选、纠音和补词。第三方数据保留各自许可，详见 [来源与修改记录](data/licenses/SOURCES.txt) 及同目录许可原文，APK 内位于 assets/legal/dictionary/。data/chat.tsv 是手工设置的日常用语频次下限，不含用户输入记录。

英文补全、缩写和混输使用 data/en_*.tsv。上游包括 AOSP LatinIME 与 SymSpell 词频数据，另有轻言原创词条。详见 [英文数据来源与修改](data/licenses/EN_SOURCES.txt) 和同目录声明。第三方数据沿用原授权。

Android 框架、字体和系统输入服务由设备提供。构建使用 JDK、Android SDK 与 NDK，工具本身各自保留原授权。预览 APK 随附本项目许可及 NDK 自带的完整 NOTICE 与 NOTICE.toolchain，位于 assets/legal/，作为工具链及可能链接的运行时部分的声明。声明覆盖整个工具集，不能据此推断所有列出的组件都打入 APK。构建不链接 libc++。

旧版轻言、小企鹅输入法和 Rime 的代码、布局资源、词库、模型、脚本、构建产物不随本项目分发。旧项目的许可不变。未来导入任何外部内容前，应单独记录来源、版本、可再分发范围和需要随包保留的声明。

轻言支持从本地导入或按用户指令通过 HTTPS 下载外部 QYD1 词典和 Rime::Grammar/1.0 语法模型。外部文件在应用私有目录独立保存，不参与源码归档或构建，也不因导入而改用本项目的许可。

句内模型适配器按公开的 [Octagram 文件格式](https://github.com/lotem/librime-octagram/tree/57d18b9f58e5284bd891d559f6bdd16cf60341e9/src)独立实现，采用轻言自有的搜索和计分规则。外部模型示例为 amzxyz 的[万象 LTS](https://github.com/amzxyz/rime-wanxiang-data/releases/tag/LTS)，可查阅[作者授权答复](https://github.com/amzxyz/rime-wanxiang/discussions/1318)和 [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)。应用预设了万象简体 LTS 的上游下载地址及 SHA-256 校验值，用户主动确认下载后才获取文件。模型本体未随 APK 或源码包分发。轻言大词典是可选下载项，预设地址和校验值见 [PackSources.java](app/src/main/java/org/qingyan/ink/PackSources.java)，数据声明见 [随附许可](https://github.com/luoxiaomac/qingyan-android/releases/download/v0.26.0-preview/qingyan-large-v4-NOTICES.txt)。另行托管或分发时请核对所选版本的数据许可、署名与分发要求。

翻译及语音通道使用 Android 平台和 Java 标准接口独立实现，按服务商的 API 协议通信。未捆绑云端服务密钥或旧项目源码。服务由使用者自行选择和授权。

可选 [msime/pinyin-ime-reranker-4M](https://huggingface.co/msime/pinyin-ime-reranker-4M/tree/9b1234ccf92e1033ce4b77af0b96e04cfbbd53e7) 可由用户主动下载或导入。模型接口仅实现针对固定文件布局的本地计算。仓库未附带神经模型权重、词表或推理运行库。使用者导入的权重及其元数据、语料署名按文件原许可处理。导入时保留原文件，不改变其授权。对照测试中使用的外部文件不作为项目发布内容。

## 离线语音

主程序包含 Microsoft [ONNX Runtime Android 1.25.1](https://github.com/microsoft/onnxruntime/tree/v1.25.1) 的 ARM64 运行库。MIT 许可及第三方声明随主包放在 assets/legal/voice/。主包编译时使用下述词表生成本地词典索引。

可选扩展保留 [SenseVoiceSmall](https://huggingface.co/FunAudioLLM/SenseVoiceSmall) 模型名及来源。作者为 Alibaba Group / FunAudioLLM。采用 [csukuangfj 的 INT8 ONNX 导出及词表](https://huggingface.co/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17/tree/2365baeacb507f821a0c8120fcee3d484dba7a07)，权重未经轻言修改。适用 [FunASR Model Open Source License Agreement v1.1](https://github.com/modelscope/FunASR/blob/main/MODEL_LICENSE)，两包均附 FunASR.txt。扩展另含从内置词典构建的读音表，许可见 assets/legal/dictionary/。上述独立材料不受轻言原创代码排除条款约束。
