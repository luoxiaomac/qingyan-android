# 全简混输冻结评测集

生成脚本：`tools/freeze_mixed_eval.py`。语料为本地缓存的 LCCC validation（MIT），只保留抽出的短句与键码，不附带原始对话。

- `mixed_dev.tsv`：只用于调参
- `mixed_blind.tsv`：冻结后只在候选版本上跑完整对比
- 两套集合的句子和抽出短语互不重叠
- 字段：`split kind keys expect oov width`
- `kind` 为 `full` / `jian` / `mixed` / `neg`
- `oov=1` 表示期望文本不是内置词库整词，必须靠组句

用户演示串如 `jiubx`、`yehenzy` 不写入本集，避免把缺陷描述当成调参目标。
