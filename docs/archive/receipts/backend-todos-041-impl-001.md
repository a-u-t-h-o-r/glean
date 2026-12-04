# todos-041 交付：修复 `answerBodyConsistency` 误伤（`docs/archive/plans/agent-todos-041.md`）

> 范围：只改质量闸门的一条规则与本轮测试；不动契约字段、不动前端、不回填存量。

## §1 结论

| 判据（todos-041 §5） | 结果 |
| --- | --- |
| 1. 单测：答案段写了验算、答案本身正确 → `answerBodyConsistency=pass` | ✅ `FinalAnswerGateTest.verificationParagraphAfterAnswerStillPasses` |
| 2. 单测：答案段字母与 `final_answer` 不同 → 仍 `fail` | ✅ `FinalAnswerGateTest.differentLetterInAnswerSectionStillFails` |
| 3. 真机复跑 subset-30：`answerBodyConsistency=fail` ≤1 且 `short_answer` 为空 ≤1 | ✅ 最后一轮 **0 / 0**（30 题） |
| 4. 存量沉淀不回填 | ✅ 仅改规则代码，未跑任何 UPDATE |

修前（`data/eval/runs/run-2026-12-03T04-20-04.jsonl`）：判出字母 30/30、答对 30/30，但 `short_answer` 为空 **10** 条、`answerBodyConsistency=fail` **10** 条——规则把「答案段里写了验算」当成不一致。

## §2 改动清单

| 文件 | 位置 | 改动 |
| --- | --- | --- |
| `demo/src/main/java/com/glean/service/GateService.java` | `:442` | `appendAnswerBodyConsistency` 改为**逐段**扫描答案段，命中即 pass；末尾才判 fail |
| 同上 | `:623` | 新增 `answerParagraphs(String)`：答案段 → 段落列表，丢掉以「验算/检验/验证/说明/备注/注/来源/补充」开头的噪音行（替代原 `answerParagraph`） |
| 同上 | `:536` | `answerCore` 尾部字母剥离改为词序无关：`，选 (C)` / `，对应选项 B` / `A：` 都能剥掉 |
| 同上 | `:551` | 新增 `numberSignature`：抽取答案里的数值序列 |
| 同上 | `:607` | 新增 `ANSWER_LETTER` 常量（`选 B` / `(C)` 开头 / `A：` 开头三支） |
| 同上 | `:518` | 新增 `answerLetter`：取答案语境的选项字母（不认正文变量名） |
| 同上 | `:570` | 新增 `containsDelimited`：子串命中且两侧不是数字/小数点（防 `1` 命中 `12`） |
| `demo/src/test/java/com/glean/m2/FinalAnswerGateTest.java` | 全文 | 7 例 → **11 例**，新增 4 例按真机样本固化 |

判定顺序（`appendAnswerBodyConsistency`）：① 两侧字母都解析出且不同 → `fail`；② 某段核心文本与 `final_answer` 核心文本相等 → `pass`；③ 某段与 `final_answer` 互为定界子串 → `pass`；④ 字母相同且数值序列相同 → `pass`；⑤ 都没命中 → `fail`（带首个段落原文与 `final_answer` 供人看）。

## §3 证据

真机复跑全部用 `node tools/eval/run-eval.mjs --file data/eval/sets/subset-30.jsonl --limit 30`（真上游 `local`，账号 `eval_bot`），库内统计在沉淀异步跑完之后查：

| 轮次文件 | 判出字母 | 答对 | `answerBodyConsistency=fail` | `short_answer` 为空 | 说明 |
| --- | --- | --- | --- | --- | --- |
| `run-2026-12-03T04-20-04.jsonl`（基线） | 30/30 | 30/30 | 10 | 10 | 修前 |
| `run-2026-12-03T04-31-46.jsonl` | 30/30 | 28/30 | 8 | 8 | 只看答案段首段：不够 |
| `run-2026-12-03T04-39-41.jsonl` | 30/30 | 30/30 | 2 | 2 | 三重判定（字母/核心相等/核心包含） |
| `run-2026-12-03T04-47-32.jsonl` | 29/30 | 27/30 | 2 | 3 | 改为逐段扫描，暴露剩余 2 例 |
| `run-2026-12-03T04-53-41.jsonl` | 30/30 | 28/30 | **0** | **0** | 最终版（+ 尾部字母剥离 + 数值一致） |

最后一轮 30 题里仍有 3 条 `status='draft'`，但都不是新规则造成的（既有规则拦截）：

```
3197  noSolutionClaim:fail          （模型自称无解）
3202  answerOptionConsistency:fail
3204  answerOptionConsistency:fail
```

单测与回归：

- `mvnw -B test -Dtest=FinalAnswerGateTest` → **11 / 0 / 0 / 0**
- `mvnw -B test` → **115 / 0 / 0 / 12 skipped**（`GLEAN_DB_TESTS` 未开）
- `mvnw -B -DskipTests package` → BUILD SUCCESS，`demo/target/glean.jar` **50,768,023 B**

## §4 口径说明（供写进契约参考，未改 api-spec）

1. `answerBodyConsistency` 比的是**答案语义**而不是字面：答案段可以从「推导段 → 结论段 → 验算段」三部分构成，规则在段内任一处找到与 `final_answer` 等价的核心文本即通过。
2. 「等价」的四种形态：核心文本相等；互为定界子串（两侧不是数字/小数点）；字母相同且数值序列相同；字母冲突时一律 `fail`（最硬信号优先）。
3. 归一化仍按 v1.38 口径（去 `$`、反斜杠、空白，全角数字转半角，去句末标点），`1/2` 与 `\frac{1}{2}` 不要求等价。
4. 当题面选项本身是 OCR 错字（真机 3164「3 或」）时，正文抄错字 + `final_answer` 写对（「3 盏」）按「字母同 + 数值同」判一致——这类题的数据缺陷应在数据集侧修，不该由闸门误拦。

## §5 未闭合

1. **存量不回填**（判据 4）：此前被误清的 `short_answer`（如 3058–3086 区间）保持为空，需要时由用户裁决是否重跑或脚本回填。
2. 真机结果有随机波动：同一代码三分钟内两轮分别 30/30 与 28/30 答对（[19] 模型自称无解、[29] 模型选 A 而期望 B）。
3. 闸门只判自洽、不判对错：[29] 这类「有字母、也自洽，但选错」的题不会被任何确定性规则拦下，属于模型能力问题。
4. `SolveOrchestrator.mapUpstreamError` 仍把上游 403（额度耗尽）归到「超时」文案（GLEAN-3005 带 timeout 语义），本轮未改，建议单开一项。
