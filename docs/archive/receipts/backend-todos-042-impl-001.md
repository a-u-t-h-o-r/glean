# todos-042 落地说明（后端）

> 对应计划：`docs/archive/plans/agent-todos-042.md`。全部改动在 `demo/`，未改 `web/`。
> 本轮只做 §2（缺陷 E）、§3（缺陷 F）、§4（3220 处置）与 §6 验收；§7 明确不做的三条一律没做。

## 1. 结论先行

| 项 | 结果 |
|---|---|
| 缺陷 E（LaTeX 别名未归一，3230/3232 误伤） | 已修：`\dfrac`/`\tfrac`/`\cfrac` 与 `\frac` 视为同一写法；`\left`/`\right`、`\,`/`\;`/`\!`/`\ `、`\quad`/`\qquad`、`\cdot`/`\times`、全角括号与大小写一并归一 |
| 缺陷 F（`final_answer` 无「选 X」前缀解析不出字母，3224） | 已修：`故选`/`应选`/`答案为`/`答案`、`(B)`、`B．`、`B（` 五种前缀都能解析；**提取器**侧同步修好（真机 3243 的 `(D)$…$`） |
| §4（3220 叙述式正确答案被判 fail） | 已修：题面含 A–D 选项表且两侧字母相同 → `answerBodyConsistency` pass；字母冲突仍优先 fail |
| 真机 `subset-30`（`data/eval/runs/run-2026-12-03T05-32-05.jsonl`，查库） | `answerBodyConsistency=fail` **0**、`answerOptionConsistency=fail` **0**、被闸门清空 `short_answer` **0**；判出字母 29/30、答对 28/30 |
| 唯一一条短答为空（question 3243） | 不是被闸门清空，是**提取器**抽不出字母；修复后按 `POST /api/questions/3243/retry` + `solve` 复解，`short_answer="D"`、沉淀 `pending`、零 fail |
| 单测 | `mvnw -B test` **125 / 0 / 0 / 12 skipped**（`GLEAN_DB_TESTS` 未开） |
| 回归 | `smoke-m1` **85/85**、`smoke-m1-edge` **27/27**（同一 jar） |
| 产物 | `demo/target/glean.jar` **50,768,275 B** |

## 2. 改了什么

### 2.1 `demo/src/main/java/com/glean/service/GateService.java`

- `normalizeAnswer(...)`（`:703` 起）先走新增的 `normalizeTexAliases(...)`：`\dfrac|\tfrac|\cfrac` → `\frac`、删 `\left|\right|\ `、删 `\,|\;|\!`（替换为空串，不是逗号）、删 `\quad|\qquad`、`\cdot` → `·`、`\times` → `×`、`（ ）` → `( )`。**统一在归一化入口做，`answerOptionConsistency` 与 `answerBodyConsistency` 同时受益**。
- `ANSWER_LETTER`（`:625`）扩到五段前缀：`(?:选|故选|应选|答案为|答案)\s*[:：]?\s*[（(]?\s*([A-D])[）)]?` / `^[（(]\s*([A-D])\s*[）)]` / `^([A-D])\s*[:：，,]` / `^([A-D])\s*[．.、]` / `^([A-D])\s*[（(]`，并加 `(?i)`；`answerLetter(...)` 返回前 `toUpperCase(Locale.ROOT)`。
- `CHOICE_LETTER`、`VERBATIM_ANSWER`（`:209`/`:214`）加 `(?i)`，两处取字母改为 `toUpperCase(Locale.ROOT)`（判据 3 的大小写口径）。
- `appendAnswerBodyConsistency`（`:462`）判定顺序：① 两侧字母都解析出且不同 → fail（最硬信号，不被宽松比对放过）；② 核心相等 → pass；③ 定界子串（边界非数字/小数点）→ pass；④ **题面含选项表（`optionTable(stemMd).size() >= 2`）且两侧字母相同 → pass**（§4 新增）；⑤ 字母同 + 数值签名同 → pass；⑥ 否则 fail。

### 2.2 `demo/src/main/java/com/glean/common/util/ShortAnswerExtractor.java`

- 新增 `ANSWER_LETTER_PREFIX`（`:69`）：`^[(（]([A-D])[)）]` / `^([A-D])[：:．.、]` / `^([A-D])[（(]`。
- `choiceAnswer(...)` 在 `ANSWER_LETTERS`（要求「选/答案」前缀）之后、`ANSWER_OPTION_REF` 之前使用它——真机 3243 的 `final_answer` 是 `(D)$\frac{28\sqrt{2}}{3}$`，没有「选 X」前缀，原实现只能落空。

### 2.3 测试

- 新增 `demo/src/test/java/com/glean/m2/GateTickets042Test.java`（9 例）：3232/3230 原文由 fail 变 pass；`\frac{1}{2}` vs `\frac{1}{3}` 仍 fail；大小写 + 全角括号不影响；3224 `B（3 盏）` 与正文 `选 B：3 或` → pass；`B` vs 正文 `选 C` → fail；3220 叙述段 + `选 D：…` → pass；推导段变量名 `$A=\left…$` 不得当字母（`reason` 不含「都指向选项」）；题面无选项表时字母相同也不 pass。
- `ShortAnswerExtractorTest` 新增 `choiceAnswerWithoutChoicePrefix`（`(D)$…$` / `B（3 盏）` / `B．3 盏` / `（A）$…$`）。

## 3. 证据

### 3.1 真机 `subset-30`（查库，`question.id` 3238–3267）

```
3243 | D | pending | (无 fail)     ← 修复后单独 retry+solve 的结果
其余 29 题：answerBodyConsistency / answerOptionConsistency 均无 fail
draft 仅 2 条，且都是既有规则：3239 noSolutionClaim、3250 confidence + solvability
```

`run-eval` 回执：判出字母 29/30、答对 28/30、短答为空 1（3243，已单独修复并复验）、总耗时 48 分钟。

### 3.2 3243 复验（新 jar，真上游）

```
POST /api/questions/3243/retry → 200 {"questionId":3243,"solveState":"running","sessionId":720}
POST /api/questions/3243/solve（SSE，读到 done）
查库：short_answer=D，solve_state=done，sediment pending，fail 规则 = 无，final_answer=`D，$\frac{28\sqrt{2}}{3}$`
```

## 4. 口径说明（写进契约前请确认）

1. `answerBodyConsistency` 的 §4 降级：**题面含 A–D 选项表 + 两侧字母相同 ⇒ pass**。理由是该规则的本意是「答案段与最终答案不打架」，字母一致已足够承担这个职能；反例（字母不同）仍 fail，且有单测锁定。
2. LaTeX 别名归一放在 `normalizeAnswer` 入口，因此 `answerOptionConsistency` 的选项原文比对同样享受别名归一（3230/3232 就是这样过的）。
3. 历史沉淀与 `question.short_answer` **不回填**（§7 第 1 条），本轮只影响新跑。
4. 题面没有选项表时不做 §4 降级（无选项可对应）。

## 5. 未闭合 / 需要你处理

- **评测脚本的 90 秒轮询无效**：`tools/eval/run-eval.mjs:202` 轮询的是 `GET /api/questions/{id}` 的 `gateReport`，但该端点不返回 `gateReport`（返回键为 `id,pageId,orderIndex,subject,stemMd,stemBlocks,solveState,errorMessage,createSource,mergedFrom,latestSessionId,sedimentId,createdAt,shortAnswer`），所以每题固定空转 90 秒（本轮 96 秒/题、总计 48 分钟）。建议改成轮询 `GET /api/sediments/{sedimentId}`（该响应含 `gateReport`）或直接 `sleep` 固定时长后查库。**这是脚本侧改动，我没有动 `tools/`。**
- 本轮 `subset-30` 的 30 题是全量重跑结果，但 3243 的修复发生在该次运行之后；如需一份「全部在最新构建上跑」的记录，请在上面的轮询修好后再重跑一次（48 分钟 → 修好后约 12 分钟）。
- 3239（`noSolutionClaim` fail）与 3250（`confidence` + `solvability` fail）是既有规则拦下的，不属于 042 范围，未动。
- 历史 `split_bbox` 越界值、历史 `short_answer` 回填仍是旧待裁决项。
