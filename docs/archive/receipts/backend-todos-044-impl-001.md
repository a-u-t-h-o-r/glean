# todos-044 交付：修掉 `answerOptionConsistency` 的两类误伤，并顺带清掉两个同族误判

> 指令来源：`docs/backend-todos-043-impl-001.md` §5.1（用户只回了「改」）。
> 范围严格限定在**闸门归一化口径**：不动任何规则的名字、词表语义与落库结构，不动契约文档。

## 1. 结论

| 项 | 结果 |
| --- | --- |
| 3378（`\le` vs `\leq`）误伤 | ✅ 修好；真机重跑后 `sediment 602` = `pending`，`answerOptionConsistency` 计数 0 |
| 3390（选项原文后补括注）误伤 | ✅ 修好；真机重跑 `sediment 615` 已无该规则 fail（剩下的是 `confidence`/`solvability` 内容判定） |
| 3477（抄完选项再补「（严格验算：…）」） | ✅ 同族问题一并修好（前缀放宽） |
| 3467（`answerBodyConsistency`：值在推导段、字母单独一行） | ✅ 同族问题一并修好（剥括注字母后比数值核心） |
| 3509（`\mathbb{R}` vs `R`） | ✅ 同族问题一并修好（黑板粗体归一） |
| `mvnw -B test` | **139 / 0 / 0 / 12 skipped**（`GLEAN_DB_TESTS` 未开） |
| 真机跑批（30 题） | `data/eval/runs/run-2026-12-03T14-21-49.jsonl`：判出字母 **30/30**、答对 **29/30**、短答为空 **0**；查库 `draft=1`、`answerOptionConsistency=fail` **0**、`answerBodyConsistency=fail` **0** |
| 回归 | `smoke-m1` **85/85**、`smoke-m1-edge` **27/27**（同一 jar） |
| 产物 | `demo/target/glean.jar` = **50,770,048 B** |

## 2. 改动清单

全部在 `demo/src/main/java/com/glean/service/GateService.java`（一个文件，四处）：

1. **`:332-333`** 新增 `MATHBB_ONE_LETTER`（`\\mathbb\s*\{\s*([A-Za-z])\s*\}`）。
2. **`:339-360`** `normalizeTexAliases(...)`：
   - `:346-348` 黑板粗体三写法归一（`\mathbb{R}`→`R`，Unicode `ℝ`/`ℕ`/`ℤ`/`ℚ`/`ℂ`→`R`/`N`/`Z`/`Q`/`C`）；
   - `:355-359` 关系符号/竖线同义写法：`\leqslant|\leq|\le`→`≤`、`\geqslant|\geq|\ge`→`≥`、`\neq|\ne`→`≠`、`\lvert|\rvert|\vert|\mid`→`|`、`\lt`→`<`、`\gt`→`>`。**替换顺序先长后短**：`\le` 是 `\left`/`\leq` 的前缀，若先换短名会把 `\left` 吃成 `≤ft`（`\left` 在上一步已被删掉，这里仍按长→短排以防将来调序）。
3. **`:378-398`** 新增 `TRAILING_NOTE` + `stripTrailingNote(...)`；**`:406-407`** `sameOptionText(...)` 两侧都先剥末尾括注。
4. **`:419-426`** `sameOptionText(...)` 增加「逐字抄完后补话」的前缀放宽：仅当较短一侧 ≥12 字、且前缀后第一个字符**不是 ASCII 字母/数字/小数点**时才放行。

配套测试：

- `demo/src/test/java/com/glean/m2/AnswerOptionConsistencyTest.java`：3 → **10** 例。新增 `leAliasIsEquivalentForOptionText`(:103)、`midAliasIsEquivalentForOptionText`(:114)、`trailingNoteAfterVerbatimCopyPasses`(:124)、`trailingNoteDoesNotRescueWrongOption`(:137)、`trailingCommentaryAfterVerbatimCopyPasses`(:148)、`blackboardLetterIsEquivalent`(:161)、`differentBlackboardLetterStillFails`(:173)；题面用真机 3378/3390 的原文（`STEM_3378`/`STEM_3390`）。
- `demo/src/test/java/com/glean/m2/FinalAnswerGateTest.java`：11 → **12** 例，新增 `valueInsideDerivationWithLetterInParensPasses`(:86)（3467 原文）。

## 3. 证据

### 3.1 单测

```
Tests run: 10, Failures: 0, Errors: 0, Skipped: 0 -- AnswerOptionConsistencyTest
Tests run: 12, Failures: 0, Errors: 0, Skipped: 0 -- FinalAnswerGateTest
[INFO] Tests run: 139, Failures: 0, Errors: 0, Skipped: 12   （全量，GLEAN_DB_TESTS 未开）
```

### 3.2 真机重跑（修复前两条误伤点）

`POST /api/questions/{id}/retry` + `POST /api/questions/{id}/solve`（`eval_bot`），等异步沉淀落库后查库：

```
id    | status  | answerOptionConsistency fail 计数
3378  | pending | 0
3390  | draft   | 0        ← fail 规则为 confidence(0.62)/solvability/answerUniqueness，属内容判定
```

### 3.3 真机跑批（30 题，真上游）

```
run-2026-12-03T14-21-49.jsonl : rows 30, graded 30, correct 29, empty 0   (question 3525–3554)
sediment 状态分布        : pending 29 / draft 1
draft 明细               : 3537 | confidence:fail,solvability:fail   （置信度 0.55 < 0.65）
answerOptionConsistency  : fail 0
answerBodyConsistency    : fail 0
short_answer 为空        : 0
```

唯一错答是 `i=29`（期望 B、模型给 A）——沉淀照常 `pending`，即模型答错但不属于「答案自相矛盾」，闸门本来就不负责判对错。

### 3.4 回归

```
[smoke-m1]      通过 85 条，失败 0 条
[smoke-m1-edge] 通过 27 条，失败 0 条
```

## 4. 口径说明（为什么这么改）

1. **为什么把记号归一放在 `normalizeTexAliases`，而不是给 `answerOptionConsistency` 单独写一套**：这条规则与 `answerBodyConsistency` 共用同一套「去掉排版差异」判断，两处再分叉就会出现「同一份答案一条规则 pass、另一条 fail」的自相矛盾。改一处、两条规则同时受益（3467 就是靠这一点顺带修好的）。
2. **为什么括注只能剥「注/说明/备注/按命题意图」开头的**：无差别剥末尾括号会把选项本身的括注内容吃掉（例如选项 `(A)（-1/2）`），反而制造新的误伤。3477 那种「（严格验算：…）」交给第 4 条前缀放宽处理，两者分工明确。
3. **为什么前缀放宽要限制「≥12 字 + 后面不是 ASCII 字母数字」**：放宽的本质是「抄完选项又补了一句自己的话」。选项极短时（真机 3481 的 OCR 错字 `3 或`）任何前缀都能命中，必须留出反例护栏——单测 `shortOcrOptionIsNotLoosened` 就是钉死这一点。
4. **为什么 `\mathbb{R}` 与 `R` 等价**：数据集里的选项是 OCR 后的裸字母，模型习惯写 `\mathbb{R}`；两者渲染指向同一个数集符号。不同字母（`\mathbb{R}` vs `\mathbb{Z}`）仍 fail，单测 `differentBlackboardLetterStillFails` 护栏。

## 5. 未闭合

1. **历史不回填**：本轮只修判定口径，`sediment`/`question.short_answer` 的存量行一律不动（与 041/042/043 口径一致）。
2. **3481 型（题面选项本身是 OCR 错字）仍会 fail**：`3 或` vs `3 盏` 是「无法核对」不是「答案不一致」，现阶段按 fail 落 draft 让人看一眼，属有意保守；要不要改成 skip 需另行裁决。
3. **脚本回执仍不可信**：`tools/eval/run-eval.mjs:199` 读 `d.gateReport`，而 `GET /api/questions/{id}` 不返回该字段 → 每行 `gateFails` 恒空。本轮所有闸门结论均以查库为准；修脚本属用户方（`tools/` 未动）。
4. **`question.sedimentId` 只在首次建页链路写入**：`retry` 之后详情里仍是 `null`（沉淀其实已生成、按 `question_id` 可查）。做探针/前端时不要以它判「有没有沉淀」。
