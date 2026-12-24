# 9 键同码消歧冻结评测集

生成脚本：`tools/freeze_t9_eval.py`。语料为本地缓存的 LCCC validation（MIT），只保留抽出的短句与九键数字码，不附带原始对话。

- `t9_dev.tsv`：只用于调参
- `t9_blind.tsv`：冻结后只在候选版本上跑完整对比
- 两套集合的句子互不重叠，并排除 `heldout.txt`、`chat40.txt` 与既有混输评测句
- 字段：`split kind keys expect oov width`
- `kind` 为 `short`（2–3 字）/ `mid`（4–7 字）/ `long`（8–16 字）
- 各 300 条：short 100、mid 110、long 90
- 固定种子：Dev `2026122511`，Blind `2026122512`
