# backend-todos-043 实现说明：`noSolutionClaim` 收窄到结论段

> 对应：`docs/archive/plans/agent-todos-043.md`（§1 契约偏差、§2 修法、§3 四条判据、§4 三条禁令）
> 交付日期：2026-12-03　构建：`demo/target/glean.jar` = **50,769,249 B**

## 1. 结论表

| 判据 | 结果 | 证据 |
| --- | --- | --- |
| §3.1 单测（正例）：3349 原文正文含「左段无解」→ 闸门里不出现 `noSolutionClaim` | ✅ | `NoSolutionScopeTest.bodyContainingNoSolutionDoesNotTriggerRule`（夹具=真机 3349 的 `solution_md` 原文） |
| §3.2 单测（反例）：结论段「本题无正确选项」/「不存在这样的函数」→ fail | ✅ | `conclusionClaimingNoCorrectOptionFails`、`conclusionClaimingNotExistFails`、`lastParagraphClaimStillFails`（无结论段时退化段落仍拦） |
| §3.3 真机单题：`retry` + `solve` 后 `sediment.status=pending` 且无 `noSolutionClaim` | ✅ | 3349 → `sediment 573`：`status=pending`、`final_answer=选 C：$[-1,+\infty)$`、`short_answer=C`、`gate_report` 无该规则 |
| §3.4 真机跑批：`draft` ≤ 1 且 3349 不再出现在 fail 明细 | ⚠️ 部分 | `noSolutionClaim=fail` **0 条**（判据目标达成）；但本轮 `draft=2`（3378、3390），两条都是 **`answerOptionConsistency`** 的误伤，与本次改动无关，见 §5.1 |

## 2. 改动清单

| 文件 | 位置 | 改动 |
| --- | --- | --- |
| `demo/src/main/java/com/glean/ai/SolvabilityChecker.java` | 常量区（原 `FALLBACK_TAIL_CHARS=200`） | 改 300，并新增 `AUX_SECTION_KEYWORDS`（考点/易错/误区/来源/备注/补充说明/延伸/复习提） |
| 同上 | `:85` `conclusionZone(...)` | 退化为 `conclusionSection(...)` 的薄封装（`solvability` 与 `noSolutionClaim` 从此同源，不再各写一份） |
| 同上 | 新增 `conclusionSection` / `stripAuxSections` / `lastParagraph` | 见 §4 口径 |
| `demo/src/main/java/com/glean/service/GateService.java` | `:397` `appendNoSolutionClaim` | 改为 `SolvabilityChecker.conclusionSection(draft.solutionMd())`；词表**未动**；命中时 `reason` 引用的仍是结论段片段 |
| `demo/src/test/java/com/glean/m2/NoSolutionScopeTest.java` | 新增 | 6 例（正例 1 + 边界 2 + 反例 3） |
| `demo/src/test/resources/fixtures/nosolution-3349.md` | 新增 | 真机 3349 的 `solution_md` 原文（1734 字 / 53 行，从库里 base64 导出，保留原换行） |
| `demo/src/test/java/com/glean/m2/NoSolutionClaimTest.java` | `:19-20` | 只改注释（说明结论段的新口径） |

未改动（遵守 §4 禁令）：`NO_SOLUTION_CLAIMS` 词表一条没删；`noSolutionClaim` 仍是 fail 级（没降级成警告）；没有加「答案对就 pass」的旁路；`answerUniqueness` 未动（3360 的 4 选项叙述仍由它拦）。

## 3. 证据

**单测**：`mvnw -B test` → **131 tests / 0 failures / 0 errors / 12 skipped**（`GLEAN_DB_TESTS` 未开；新增 6 例，其余为既有用例）。

**判据 3（真机单题，`eval_bot` 账号）**：

```
POST /api/questions/3349/retry → 200 {"questionId":3349,"solveState":"running","sessionId":762}
POST /api/questions/3349/solve → SSE 436 事件（meta,status,delta×432,status,done）
GET  /api/questions/3349      → solveState=done, shortAnswer="C"
查库：sediment 573 | status=pending | final_answer=选 C：$[-1,+\infty)$ | gate_report 含 noSolutionClaim = false
```

**判据 4（跑批）**：`node tools/eval/run-eval.mjs --file data/eval/sets/subset-30.jsonl --limit 30`
→ `data/eval/runs/run-2026-12-03T13-41-35.jsonl`：题数 30｜判出字母 30｜答对 **29**｜短答为空 0｜总耗时 3 分钟（7 s/题）。

查库（本轮 `question 3378–3407`）：

```
noSolutionClaim=fail            0 条
draft                          2 条：3378、3390，fail 规则均为 answerOptionConsistency
pending（含 3360 类真错对照）    28 条
```

**回归**：同一 jar 上 `smoke-m1` **85/85**、`smoke-m1-edge` **27/27**（需 `--spring.profiles.active=local,local-fake` + 8000 假上游）。

## 4. 口径说明（为什么这样截，而不是照字面「末 300 字」）

原写法有两个问题，缺一都会让 3349 继续被误伤：

1. **有 `## 最终答案` 时截到文末**：3360 的 `## 最终答案` 后面紧跟「验算」，早期实现一律 `substring(idx)` 到文末；现在也截到下一个 `## `。
2. **没有 `## 最终答案` 时取「全文末 N 字」**：3349 的正文结构是 `无标题引言 → ## 分步解析 → ## 涉及的考点 → ## 易错点`，**完全没有「最终答案」段**，而「左段无解」既出现在「分步解析」末尾的验算里，也出现在「易错点」第 2 条里。末尾 200 字（300 字更糟）恰好落在「易错点」里 → 命中。

因此 `conclusionSection` 的顺序是：

1. 有 `## 最终答案` → 从该标题截到下一个 `\n## `（不含）或文末；
2. 没有 → **先切掉末尾辅助小节**（从第一个标题含「考点/易错/误区/来源/备注/补充说明/延伸/复习提」的 `## ` 起截断）；
3. 再取**正文最后一个非空段落**（跳过纯标题行）；
4. 该段超过 300 字才截末尾 300 字。

3349 走这条路径得到 `结果为 $a\in[-1,+\infty)$，对应选项 (C)。`——结论干净、不含「无解」，与 §3 判据 1 一致；3360 有 `## 最终答案`，段内「本题按题面选项**无正确选项**」仍被拦下。

`solvability` 与 `noSolutionClaim` 现在共用这一个函数（`conclusionZone` 只是别名），下次再调口径只改一处。

## 5. 未闭合

### 5.1 判据 4 的「draft ≤ 1」没达成：两条 `answerOptionConsistency` 误伤（新缺陷，未修）

| 题 | 期望/得到 | 走向 | `gate_report` 原文 |
| --- | --- | --- | --- |
| 3378 | D / D（对） | draft | 选项原文 `$\{x \mid 1 \leq x<2\}$`，答案 `$\{x\mid 1\le x<2\}$` → 「字母与原文不一致」 |
| 3390 | D / D（对） | draft | 答案在选项原文后缀了一段「（注：严格按变换推导应为…按命题意图选 D）」，逐字比对不等 |

- 3378 是 **LaTeX 同义写法未归一**（`\le` vs `\leq`、`\mid` 两侧空格）——todos-042 只给 `normalizeAnswer` 补了别名表，`answerOptionConsistency` 的比对路径没走同一张表。
- 3390 是**模型在选项原文后追加注释**，按契约「字母与原文不一致即 fail」判 fail 是合规的，但导致正确答案落 draft。
- 两条都不属 043 的修法范围（043 明确「`answerUniqueness` 不动」、且未授权改 `answerOptionConsistency`），故本轮**只诊断不改**，建议作为独立待办：把 `normalizeTexAliases` 应用到选项比对的归一化上（修 3378），并约定「选项原文后缀括号注释」的处置（修 3390）。

### 5.2 跑批脚本的闸门回执仍不可信

`tools/eval/run-eval.mjs:199` 读的是 `d.gateReport`，而 `GET /api/questions/{id}` **没有这个字段**（只有 `sedimentId`）→ 每行 `gateFails` 恒为 `[]`。本轮「闸门fail=无」全部是假信号，结论一律以查库为准。脚本已在 21:16 被改（90 秒轮询已去掉，总耗时从 48 分钟降到 3 分钟），但闸门数据源仍需改成 `GET /api/sediments/{sedimentId}`。

### 5.3 其余

- 本轮唯一错答是 `3407`（期望 B 得 A）→ 沉淀 `pending`；这是模型答错，属内容正确性问题，不在闸门能力范围内（闸门只覆盖可机械判定的形态）。
- 历史沉淀未回填：`gate_report` 里既有的 `noSolutionClaim` 误伤行保持原样（043 未要求回填，且 `noSolutionClaim` 只有 fail 行、没有 pass 行，无法从库里区分「当时没命中」与「当时命中但已修」）。
- 3349/3360 是**上一轮**的题号，本轮跑批会生成新题号（3378–3407），对齐关系靠 `subset-30` 的行号（[i]）。
