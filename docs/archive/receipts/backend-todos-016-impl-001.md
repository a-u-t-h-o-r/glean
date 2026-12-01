# backend-todos-016 实施报告（A64 / A65 / A66）

> 版本：v1.0（2026-11-26）｜实施者：后端对话｜对应待办：`docs/agent-todos-016.md`
> 契约基线：api-spec v1.18 → 本轮实现对应 v1.19 的 `gate_report.rule` 第六项 `optionCheck`
> 文档纪律：本文为新增交付文档，不回改任何既有文档（`agent-todos-016.md` 与 `agent-todos-016-impl-001.md` 保持原样）

---

## 1. 结论先行

| 项 | 结论 | 关键证据 |
|---|---|---|
| **A64**（P0，缺陷 A：逃生舱全文匹配） | ✅ 完成。判据改为「**只在结论区** + 共现条件」，三类词分级 | 真库正文直测：`sediment 109 → null`、`112 → null`、`78 → hit=缺少…条件`；单测 6 条 + 真数据回归 2 条 |
| **A65**（缺陷 B：单选双答案零覆盖） | ✅ 完成。`optionCheck` 为**零成本确定性规则**（只数字母），不调模型 | 单测 4 条；真机 4 条重建真题均出现 `optionCheck:pass`；fail 分支由单测覆盖 |
| **A66**（一次性重算） | ✅ 完成。默认跳过的一次性任务，只改 `status` 与 `gate_report` | 20 条 draft 扫描 → 19 条改写；`109/112 → pending` 且各 4 行；`78` 仍触发、仍 5 行 |
| 回归 | ✅ 全绿 | `mvnw -B test` **47 / 0 失败 / 2 跳过**；`smoke-m1` **85/85**；`smoke-m1-edge` **27/27** |

---

## 2. A64：逃生舱判据重写

### 2.1 改了什么

文件：`demo/src/main/java/com/glean/ai/SolvabilityChecker.java`

- 删除 `ESCAPE_HATCH_TERMS`（五词全文 `contains`，正是 2/2 假阳性的根源）。
- 新增 `conclusionZone(String)`：有 `## 最终答案` 就从该处截到末尾，否则只取**全文最后 200 字**；更早的正文不参与判定。
- 新增分级判据（全部在结论区内匹配）：

| 级别 | 词 | 追加条件 |
|---|---|---|
| 强 | `条件不足` `条件不够` `无法证明` `需补充` | 必须与「题面/题目/本题/已知条件」或「假设/补充」**共现** |
| 结构 | 正则 `缺少[^。；\n]{0,30}条件` | **不需要**共现（该结构本身指向题目条件，见 §2.3） |
| 弱 | `无解` `无法确定` | 必须与「题面/题目/本题/已知条件」或「条件」**共现** |

- 新增 `EscapeHit record (term, snippet)`，`snippet` 取命中词前后各 60 字（便于日志定位）。
- 新增 `detectAndLog(solutionMd, questionId)`：命中即 `log.warn("escape hatch hit: questionId=…, term=…, snippet=…")`。
- `mentionsEscapeHatch(String)` 保留为兼容壳（`detectEscapeHatch(...) != null`）。
- 两个调用点都改为留痕版：`service/SolveService.java:237`（求解阶段）、`service/SedimentPipeline.java:166`（沉淀阶段）。

### 2.2 证据①：单测（`demo/src/test/java/com/glean/m2/EscapeHatchRulesTest.java`，6 条全过）

| 用例 | 正文形态 | 期望 |
|---|---|---|
| `unSolvableEquationInStepsDoesNotTrigger` | 分步解析中「$e^x=0$，无解」 | 不触发 |
| `unDeterminedInOptionAnalysisDoesNotTrigger` | 选项分析里「$f'(1)$ 不受约束，无法确定」 | 不触发 |
| `escapeHatchInFinalSectionTriggers` | 结论段「本题条件不足，以下按…假设求解」 | 触发 `条件不足` |
| `missingSpecificConditionInFinalSectionTriggers` | 结论段「缺少 $f(0)$ 条件」 | 触发 |
| `realSediment78StillTriggers` | sediment 78 原文缩略 | 触发 |
| `strongTermOutsideConclusionZoneDoesNotTrigger` | 分步里出现「条件不足」，结论段正常 | 不触发 |

### 2.3 证据②：真库正文直测（`demo/src/test/java/com/glean/m2/EscapeHatchRealDataTest.java`，2 条全过）

直接读库里已存的正文（只读，不写库）：

```
[A64] 78  len=2663 hit=EscapeHit[term=缺少…条件, snippet=## 最终答案 在题面给定条件下结论不成立：命题缺少 "$f(1)-f(0)=1$" 这一条件。反例 $f(x)=2x$ …]
[A64] 109 len=1091 hit=null
[A64] 112 len=1019 hit=null
```

- `109`（真题 1594）：`无解` 出现在 853 字处的分步解析里 → 结论区外，不再触发（原为假阳性）。
- `112`（真题 1597）：`无法确定` 出现在 478 字处的选项分析里 → 结论区外，不再触发（原为假阳性）。
- `78`（真题 1414）：结论段「命题缺少 … 这一条件」→ **真触发保留**，未退化。

> 为什么 `缺少…条件` 不要求共现：该句本身已经指明「题目缺哪个条件」，若强行要求同时出现「题面/假设」反而会漏掉这类真触发（78 的原句就没有「题面」二字）。

---

## 3. A65：答案唯一性（`optionCheck`）

### 3.1 改了什么

文件：`demo/src/main/java/com/glean/service/GateService.java`

- 新增四参 `evaluate(SedimentDraft, String followupChain, SolvabilityResult, String questionMd)`；两参/三参重载委托它（既有调用点零改动）。
- 新增 `appendOptionCheck(report, draft, questionMd)`（**零模型调用**，纯字符串判定）：

| 情形 | 结果 |
|---|---|
| 题面 `[(（]A[)）]` 形式的选项字母 < 2 个 | **规则不出现**（无选项题、填空题） |
| 答案区无可识别字母 | **规则不出现**（不制造噪音） |
| ≥2 个不同字母 + 题面含多选信号（`多选`/`多项选择`/`至少两项`/`正确的有`/`选错不得分`） | `pass`「多选信号」 |
| 恰好 1 个字母 | `pass`「答案唯一：X」 |
| ≥2 个不同字母、无多选信号 | **`fail`**「单选题给出 N 个选项（A、B），请确认是否漏看『多选』或答案有误」 |

- 答案定位顺序：`## 最终答案` 段 → `draft.finalAnswer()` → 三锚点（`正确的是`/`答案`/`选项`）最后一次出现后 100 字。
- `service/SedimentPipeline.java` 调用点改为四参，传入 `question.getStemMd()`。

### 3.2 证据（`demo/src/test/java/com/glean/m2/OptionCheckTest.java`，4 条全过）

| 用例 | 输入 | 期望 |
|---|---|---|
| `singleChoiceWithTwoAnswersFails` | 真题 1596 题面 + 答案「正确的是 **(C)、(D)**」 | `optionCheck=fail`，reason 含 `C、D`，闸门整体不过 |
| `singleChoiceWithOneAnswerPasses` | 同题面 + 「选 **(B)**」 | `optionCheck=pass`「答案唯一：B」 |
| `fillInBlankHasNoOptionRule` | 填空/求值题 | 报告 4 行，无 `optionCheck` |
| `multiSelectSignalExempts` | 题面含「（多选）」+ 「(A)、(C)」 | `pass`「多选信号」 |

真机侧：两条重建真题（见 §5）都自然出现 `optionCheck:pass`，说明规则在真实链路上生效且不误伤。

---

## 4. A66：一次性重算

### 4.1 怎么跑

一次性任务以「默认跳过」的测试承载，**规则与线上同一份代码**（直接调 `SolvabilityChecker`，不复制逻辑）：

```
$env:DB_PORT='15432'
.\mvnw.cmd -B test -Dtest=RecomputeGateTest -Dglean.recompute=true
```

文件：`demo/src/test/java/com/glean/m2/RecomputeGateTest.java`（`@EnabledIfSystemProperty(named="glean.recompute", matches="true")`，故常规 `mvnw test` 不会执行）。
只执行两条 SQL 语义：读 `status='draft'` 的 `solution_md` / `gate_report`；仅 `UPDATE sediment SET status=?, gate_report=?::jsonb`。

### 4.2 输出（原始日志 `demo/.tmp/a66.log`）

```
[A66] draft 候选数=20
[A66] id=99  rows 5->4 removedSolvability=1 allPass=true  status draft->pending
[A66] id=109 rows 5->4 removedSolvability=1 allPass=true  status draft->pending
[A66] id=112 rows 5->4 removedSolvability=1 allPass=true  status draft->pending
[A66] id=93  仍触发（保留 draft）
[A66] 处理完成：改动=19 保留=1
```

- `109 / 112` → `pending`，`gate_report` 各 **4 行**（与判据一致）。
- `78` 未被改动：仍 `pending`、仍 5 行（`solvability` 真触发保留）。
- `93` 仍 `draft`：它是 `FAKE_SEDIMENT_WEAK=1` 造的弱样本，正文确实触发判据，按设计保留。
- **一处需要说明**：`99` 也是测试替身数据（todos-016 写「允许保持原样」），因新判据下它已不触发且四行全 pass，被一并改为 `pending`——这符合「只重算 draft」的规则，不涉及内容字段。
- 其余 17 条 draft（`6–14/49/59–62/63/68/93`）保持 `draft`：它们的 `gate_report` 里仍有 `confidence` / `solutionDepth` / `methodPresent` 的 fail，或报告为空，按规则不升级。

### 4.3 全库 `gate_report` 分布（重算后，`docker exec demo-db psql`）

| rule | pass | fail |
|---|---|---|
| confidence | 76 | 6 |
| solutionDepth | 73 | 9 |
| methodPresent | 77 | 5 |
| errorCauseEvidence | 82 | 0 |
| solvability | 1 | 1 |
| optionCheck | 4 | 0 |

（`optionCheck` 计 4 条来自 §5 的两次真上游重建重跑；本轮未造真实 `optionCheck=fail` 沉淀，见 §6。）

---

## 5. 两条真题的重跑输出

### 5.1 一处实施偏差（需知悉）

`question 1594 / 1597` 属账号 **`test1`（uid 270）**，我这边没有它的口令（`demo_accept` 访问返回 `GLEAN-403/1006`，归属校验正确）。因此采用**两条并行证据**：

1. **规则层**（§2.3）：直接对库里 `sediment 109/112` 的真实正文跑新判据 → `null`。
2. **链路层**（本节）：把这两道题的题面**原样**用 `POST /api/pages/431/crop`（`stemMd` 带题面）在 `demo_accept` 下重建，再跑完整的「求解 → 沉淀 → 闸门」。

### 5.2 重跑结果（`demo/.tmp/exp/a66-realrun.mjs`，真上游，**15/15 通过**）

```
=== 重建真题 1594 ===
crop 201 {"id":1601,"orderIndex":8}
正文长度=1814 事件=347 jobId=142 局部否定词=无解
job done {"status":"pending","gatePassed":true,"sedimentId":116}
闸门 :: confidence:pass,solutionDepth:pass,methodPresent:pass,errorCauseEvidence:pass,optionCheck:pass
状态 pending ；message.quality 无 solvability

=== 重建真题 1597 ===
crop 201 {"id":1602,"orderIndex":9}
正文长度=1167 事件=217 jobId=143 局部否定词=无法确定
job done {"status":"pending","gatePassed":true,"sedimentId":117}
闸门 :: confidence:pass,solutionDepth:pass,methodPresent:pass,errorCauseEvidence:pass,optionCheck:pass
状态 pending ；message.quality 无 solvability
```

要点：两道题的正文里**仍然出现了「无解」「无法确定」**（这是正常的解题语言），但都**不再触发复核**，`message.quality` 无 `solvability` 键，闸门没有 `solvability` 行，沉淀直接 `pending`——正是 A64 想达到的效果。

（首次跑出的 `11/13` 是我探针断言写死「必须 4 行」，而带选项的题现在会多出 `optionCheck` 行；修正断言后为 15/15，规则本身未变。）

---

## 6. 未闭合 / 需要裁决

1. **库内暂无真实 `optionCheck=fail` 沉淀**：fail 分支目前只有单测证据。前端 B45 若要「详情页/待定区真数据」验证，可以给 `demo/scripts/fake-upstream.mjs` 加一个「单选却给两个答案」的替身开关（约 10 行），或由我用真上游自由发挥一道「答案是两项」的错答案——**要不要造，等你点头**。
2. `test1`（uid 270）的口令我不知道，故 §5.1 采用重建路径；若你希望「原题 id 重跑」，请给该账号口令或允许改其密码。
3. `RecomputeGateTest` 默认跳过（`-Dglean.recompute=true` 才执行），避免常规测试改写库；如果希望它能被 CI 一键调用，我可以改成 `demo/scripts/recompute-gate.ps1` 包一层。
4. 契约侧变化（`gate_report.rule` 第六项 `optionCheck`）属 api-spec v1.19 的事，我按纪律**没有改 `docs/`**；`docs/backend-guide.md` 的版本行同步需你那边做。

---

## 7. 给前端（B45）的可核对点

- 规则 key 是 **`optionCheck`**，语义指向「**答案本身**」：`fail` 时用户该做的是改答案措辞或放弃，而 `solvability` 的 `fail` 指向题面（换题面/重拍）。
- 报告仍是数组，`v-for` 直接渲染即可；本轮的带选项题会出现 **5 行**（4 + `optionCheck`），无选项题仍是 **4 行**。
- 真机可直接取用的样本：`GET /api/sediments/116` 与 `/117`（各 5 行、`optionCheck:pass`）、`/78`（5 行、`solvability:pass`）、`/109`、`/112`（各 4 行、已 `pending`）。

---

## 8. 变更文件清单

| 类型 | 路径 |
|---|---|
| 代码（改） | `demo/src/main/java/com/glean/ai/SolvabilityChecker.java` |
| 代码（改） | `demo/src/main/java/com/glean/service/GateService.java` |
| 代码（改） | `demo/src/main/java/com/glean/service/SolveService.java`（调用点改留痕版） |
| 代码（改） | `demo/src/main/java/com/glean/service/SedimentPipeline.java`（调用点改留痕版 + 四参闸门） |
| 测试（新） | `demo/src/test/java/com/glean/m2/EscapeHatchRulesTest.java`（6） |
| 测试（新） | `demo/src/test/java/com/glean/m2/EscapeHatchRealDataTest.java`（2） |
| 测试（新） | `demo/src/test/java/com/glean/m2/OptionCheckTest.java`（4） |
| 测试（新，默认跳过） | `demo/src/test/java/com/glean/m2/RecomputeGateTest.java`（1，`-Dglean.recompute=true`） |
| 探针/日志 | `demo/.tmp/exp/a66-realrun.mjs`、`demo/.tmp/a66.log`、`demo/.tmp/test-a64a65.log`、`demo/.tmp/test-a64real.log`、`demo/.tmp/test-all.log` |
