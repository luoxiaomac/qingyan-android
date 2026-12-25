# 带上下文冻结评测集

生成脚本：`tools/freeze_context_eval.py`。语料为本地缓存的 LCCC validation（MIT），按对话对半切分，只保留上一句末四字上文、当前句和键码。

- `context_dev.tsv`：只用于观察，不回灌本轮引擎常数
- `context_blind.tsv`：冻结后只做「无上文 vs 有上文」对照
- 与 `mixed_*.tsv`、`t9_*.tsv`、`heldout.txt`、`chat40.txt` 的目标句零重叠
- 字段：`split kind context keys expect layout oov width`
- `kind` 为 `full` / `mixed` / `t9`
- 固定种子：Dev `2026122521`，Blind `2026122522`
