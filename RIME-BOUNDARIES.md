# 从按键到上屏 · 0.27 的输入与学习边界

这份对照只覆盖离线普通话输入。协议、插件、脚本、其他语种及任意用户配置不在范围内。源码参照 [librime 1.17.0](https://github.com/rime/librime/tree/1.17.0/src/rime)、[Octagram 57d18b9](https://github.com/lotem/librime-octagram/tree/57d18b9f58e5284bd891d559f6bdd16cf60341e9/src) 和 [fcitx5-rime 00be19a](https://github.com/fcitx/fcitx5-rime/tree/00be19a18ea5b5d1748f9fe6f6bad50f42f96781/src)。链接用于追踪设计来源。轻言使用独立的数据结构、实现、测试及分值。0.3.6 两版均内置 v8 大词典。模型按需下载，也可导入自己的词典。下表保留早期解码器设计对照，当前学习规则以 [使用手册](GUIDE.md#隐私与许可) 为准。

## 哪一层决定首选

| 遇到的情况 | 上游处理与源码入口 | 轻言 07.2 的处理与差距 |
| --- | --- | --- |
| 键被谁处理、何时写到编辑器 | [Fcitx 桥接](https://github.com/fcitx/fcitx5-rime/blob/00be19a18ea5b5d1748f9fe6f6bad50f42f96781/src/rimestate.cpp#L215-L242) 发送按键，取上屏文本，再取[组合和候选](https://github.com/fcitx/fcitx5-rime/blob/00be19a18ea5b5d1748f9fe6f6bad50f42f96781/src/rimestate.cpp#L410-L465) | 触摸、编辑器和组合在 Java，候选由 C++ 返回。空格确认当前可见结果，模型晚到不追改。桌面第一候选与 Android 上屏要分开测 |
| 开头、分隔符、上限 | [Speller](https://github.com/rime/librime/blob/1.17.0/src/rime/gear/speller.cc#L99-L152) 按方案判断首键、续键、最长码及是否自动选词 | 最多 128 键，保留旧输入并提示。开头、连续分隔无效。手动分隔强制切开词和语法关系，末尾分隔可回删 |
| 同一串有多种合法切法 | [Syllabifier](https://github.com/rime/librime/blob/1.17.0/src/rime/algo/syllabifier.cc#L30-L194) 从可达位置列出音节，考虑匹配质量，从最远点回溯去掉走不通的边 | 增量维护字母或数字前缀树状态和音节边。完整词与多段组合并行，回删恢复前一帧。前段选音检查余串可达性。不会把每个数字展开成所有字母串 |
| 一个长音节也可拆开读 | [重叠来源](https://github.com/rime/librime/blob/1.17.0/src/rime/algo/syllabifier.cc#L257-L289) 和[词典中的条件惩罚](https://github.com/rime/librime/blob/1.17.0/src/rime/dict/table.cc#L599-L610) 只在特定前驱成立时减分 | 优先完整的多字词，并保留分词候选。尚缺上游逐个前驱的重叠惩罚。单字长音与两字同码仍可能歧义，用户可分词或锁音 |
| 只打到半个音节 | [尾段补全](https://github.com/rime/librime/blob/1.17.0/src/rime/algo/syllabifier.cc#L196-L238) 在末尾不完整时有限扩展，搜索上限 512 | 从仍可延长的后缀取预存补全，按缺少的键数降分，完整多音节词的延长另算。补全只影响当前显示 |
| 简拼、模糊音、纠错 | [拼写变换](https://github.com/rime/librime/blob/1.17.0/src/rime/algo/calculus.cc#L201-L248) 分别记录类型、可信度和纠错标记 | 全键可交替输入完整音节、首字母和 zh/ch/sh。可尝试倒序、连按和部分邻键错误。沿途只留一条修复，不叠加多处猜测，不支持任意方案规则 |
| 九键同码和混拼 | 上游依赖词典与方案生成的读音映射，精确、缩写和纠错可走不同路径 | 精确数字树单独查询。简拼用词典打开时生成的索引，接受全首字母或若干完整音节再接首字母，仅 3–10 键、2–8 字。每桶最多看 4096 项。锁音、手动分隔后停用。保留同码精确解，不做字母邻键替换。暂不支持任意交错和简拼接长句 |
| 原始词频与量化同分 | [词典编译](https://github.com/rime/librime/blob/1.17.0/src/rime/dict/dict_compiler.cc#L257) 和[查询](https://github.com/rime/librime/blob/1.17.0/src/rime/dict/dictionary.cc#L163-L164) 在对数域使用频次和拼写可信度 | QYD1 制包按原始频次降序，相同频次保留源顺序，再用 log-v1 分数。避免量化并列后由文件顺序翻转高低频。旧包需重新制包才能获得这个次序 |
| 已有整词能否被拆词挤掉 | [ScriptTranslator](https://github.com/rime/librime/blob/1.17.0/src/rime/gear/script_translator.cc#L478-L505) 检查可靠词和用户词，两者都缺且至少两个音节时才尝试造句 | 无已确认上下文时，整串排序第一的精确匹配若为多字词，先显示它。组句路径继续保留，下一键可推翻。锁音排除不符的读音。高频同码词仍可能抢先 |
| 同音分支太多、同句重复 | [建词图](https://github.com/rime/librime/blob/1.17.0/src/rime/gear/script_translator.cc#L678-L731) 限同音数，[Poet](https://github.com/rime/librime/blob/1.17.0/src/rime/gear/poet.cc#L255-L351) 每个终点按句子数的三倍保留路径，合并同文、按阈值截断 | 每帧 20 条主路径和最多 8 条额外历史。接入语法模型后，九键按末音节和数词类别各留最优项，全拼沿用按上下文保留。备选仍可能在主路径内。用 64 位滚动指纹合并不同切法的同一句，显示时再按文本去重。指纹碰撞可能提前淘汰不同文本。最多 16 项整句，前段和单字另行分页 |
| 组句查多长的搭配 | [Poet 的历史](https://github.com/rime/librime/blob/1.17.0/src/rime/gear/poet.cc#L53-L59) 可回看两个词，[Octagram](https://github.com/lotem/librime-octagram/blob/57d18b9f58e5284bd891d559f6bdd16cf60341e9/src/octagram.cc#L107-L162) 比较左后缀和右前缀，区分强、弱、未命中与句尾 | 全拼保留前两词末四个基本汉字，九键保留最近四字。跨词匹配 2–6 字。全拼取最强项，九键限制二三字短搭配的影响，参考不同起止位置的支持，弱化孤立长匹配，优先采信能覆盖词尾的证据。句尾标志只在本次候选计算，续打不继承。已确认或改过的前段传最后四字，无完整词边界。固定评分，未复现全部可调参数 |
| 选音、选前段、改字、撤销 | [Context](https://github.com/rime/librime/blob/1.17.0/src/rime/context.cc#L180-L262) 区分选择、确认和撤销 | 锁音只约束读音，选前段保留余串，输入后退格先删新增键，随后退回已选前段。改字要求首选逐音对应。切输入框撤销旧任务，外部数据切换等待本次组合结束 |
| 一次误选会不会污染后续 | [Memory](https://github.com/rime/librime/blob/1.17.0/src/rime/gear/memory.cc#L99-L161) 按事务学习，特定退格可以撤销最近一次记录 | 普通词重复主动点选才保存，逐字拼出的 2～4 字短词首次保存。立即退格撤销学习，忘词跨布局清理相关搭配，隐私框停学 |
| 数据损坏、资源紧张 | 词典和模型各有文件格式，实际能力受方案配置影响 | QYD1 检查校验和、表边界、读音及索引。模型只校验头、大小、根节点与访问边界。只导入可信文件。简拼索引内存分配失败时仍可使用精确查词 |

## 可复核的例子

以下以早期手工回归词表为准。切换词库时，候选顺序和收录范围会变化。

* 全键输入 zhaoshang，再续打 yinhang，确认短词可延长。zhsyh 与 zhaoshyh 都能找到招商银行。
* 九键试 976、79773、9426794。再打 93476，确认简拼「为什么」保留在精确解之后。手动分隔为 934'76 时，这条简拼应消失。
* 输入 54326，按不同分隔方式比较，再删掉分隔。测试用的人工模型只在测试进程加载，用来检查低排名路径在后文能否恢复。
* 运行 python3 tools/build.py sanitize 检查原生代码、增删重放和词库工具。运行 python3 tests/composition.py 检查 Java 与原生接口、切换、选音、改字、撤销及候选分页。模拟器操作需另测。

适合继续做的两项是九键短码在同音整词之间的排序，以及句中混拼后的继续输入。比较时固定词表与模型，另留未用于改动的句子，记录回退例子。
