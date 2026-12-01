# 后端交付 · `next-round-backlog-001` 主题 A/B + A59（backend-todos-010-impl-001）

> 版本：v1.0（2026-11-25）｜契约基线：**api-spec v1.14**（未升版；A60 落地时再升 v1.15）
> 范围：A55 → A57 → A56 → A51 → A52 → A53 → **A59（只报数字）**。A60/A61 未动。
> 本文只增不改；后续更正另起新文档。

---

## 0. 结论先行

| 项 | 状态 | 一句话证据 |
|---|---|---|
| **A55** 收窄逃生舱 | 完成 | 那道证明题真机重跑：正文含辅助函数 $F(x)=e^{-x}(f(x)+x+1)$，`条件不足/无解/无法确定/需补充/无法证明` 命中 **0** |
| **A57** 闸门 0.65 | 完成 | 3 道普通题仍 `parsed`（confidence 0.90/0.90/0.93），未误伤 |
| **A56** 可解性定向复核 | 完成 | 触发路径实测出处：`gate_report` 出现**第五行** `solvability`，`message.quality.solvability` 落库 |
| **A51** 答案移到末尾 | 完成 | 小节序实测 `思路 → 分步解析 → 涉及的考点 → 易错点 → 最终答案 → 来源`，`等等/更正/此前/表述有误` 命中 0 |
| **A52** 沉淀只留定稿 | 完成 | `prompts/sediment.md` 增 `selfCorrectionDetected`；模型自报 `true` 时落库可查（单测覆盖） |
| **A53** 落入调用记录 | 完成 | 新迁移 V7 加列；`llm_call_log.self_correction_detected` 有值（默认 `false`，不再写 null） |
| **A59** 覆盖率闸门 | 完成（只报数字） | **40/40 = 100.0%**；取数日志打出 `1:MATH.CALC.LIMIT.EQUIV, 2:MATH.PROB.NUM.EXPECT` |
| A60 / A61 | **未做**（按要求等确认） | — |

---

## 1. 改动文件

### 1.1 提示词（`demo/src/main/resources/prompts/`）

| 文件 | 改动 |
|---|---|
| `solve.md` | A55 删除「条件不足 → 按 Y 假设求解」逃生舱，改为「禁止对题面已给定的函数/条件追加假设」+ 五项穷举举证义务（辅助函数 / 中值定理 / 单调性与极值 / 放缩与不等式 / 反证）；A51 结构改为「思路方向（1 句）→ `## 分步解析` → `## 涉及的考点` → `## 易错点` → `## 最终答案` → `## 来源`」并加定稿纪律（禁自我纠错叙述） |
| `sediment.md` | A52 `solutionMd` 说明补「只保留定稿」，JSON 契约增 `"selfCorrectionDetected": false`（判据=输入正文是否含自我纠错叙述） |
| `solvability.md` | **新增**（A56）：先反面自证（逐条列试过的方向与失败点），穷举后才可判不足；输出 `{"solvable":true\|false,"reason":"…","triedApproaches":["…"]}` |

### 1.2 代码（`demo/src/main/java/com/glean/`）

| 文件 | 改动 |
|---|---|
| `ai/SolvabilityChecker.java` | **新增**：`mentionsEscapeHatch()` 判五种措辞；`shouldReview(solutionMd, confidence)` 命中措辞 / confidence 为 null / `< minConfidence(0.65)` 才触发；`check(...)` 走 `deepSeekChatModel` 非流式、`purpose=SELFCHECK`，失败记 `ok=false + GLEAN-3005` 并返回 null（不阻断主流程） |
| `ai/PromptRepository.java` | 增 `solvabilityPrompt()`（缺文件抛 `IllegalStateException`） |
| `ai/SedimentExtractor.java` | `SedimentDraft` 增 `Boolean selfCorrectionDetected`；日志延到 parse 之后写，才能带上该字段；缺省按 `false`（提示词要求必填，缺省视为未检测到） |
| `service/GateService.java` | 增 `evaluate(draft, followupChain, solvability)` 重载 + `appendSolvability()`：solvable=true → 第五行 `fail`；false → `pass`；null → 不追加（普通题仍四行） |
| `service/SedimentPipeline.java` | 构造增 `SolvabilityChecker`；`run()` 在 extract 后、gate 前触发复核，`storeQuality()` 把 `{"solvability":{trigger,solvable,reason,triedApproaches}}` 并入 `message.quality`（保留原键），再把复核结果传给闸门 |
| `service/LlmLogService.java` | 新增 12 参 `record(..., Boolean selfCorrectionDetected)` 重载（两个 public 重载均 `@Transactional(REQUIRES_NEW)`） |
| `domain/entity/LlmCallLog.java` | 加 `selfCorrectionDetected` 字段 |
| `service/MethodRetrievalService.java` | **新增**（A59）：`coverage()` + `retrieve(subject, limit)`；<50% 打 WARN，命中打 `method retrieval subject=… injected=[id:code, …] pct=…%` |
| `mapper/PublicQuestionMapper.java` | 增 `selectMethodCandidates(subject, limit)`（`verified` 优先、其次 `assumed`，JOIN `knowledge_point` 取 `code`）与 `selectMethodCoverage()` |
| `mapper/MethodCandidateRow.java` | **新增**：`record MethodCandidateRow(Long id, String code, String methodMd)` |

### 1.3 配置与迁移

| 文件 | 改动 |
|---|---|
| `demo/src/main/resources/application.yml` | A57：`glean.gate.min-confidence: 0.55` → `0.65`（附注释说明来源） |
| `demo/src/main/resources/db/migration/V7__llm_log_self_correction.sql` | **新增**：`ALTER TABLE llm_call_log ADD COLUMN IF NOT EXISTS self_correction_detected boolean` + COMMENT |

### 1.4 测试

| 文件 | 内容 |
|---|---|
| `src/test/java/com/glean/m2/SolvabilityGateTest.java` | **新增** 4 例：solvable=true → 第五行 fail 且闸门不过；false → pass；null → 四行；confidence 0.60 → 触发复核 |
| `src/test/java/com/glean/m2/MethodRetrievalTest.java` | **新增** 3 例（真库只读）：覆盖率、MATH 取数、空学科回落 |
| `src/test/java/com/glean/ai/SedimentExtractorTest.java` | 补 12 参重载覆盖 + `selfCorrections` 采集 + 新用例 `flagsSelfCorrectionWhenModelReportsIt` |

---

## 2. §9 出口判据：逐条证据

### ① 「条件不足」那道题（辅助函数构造题）

题面按 backlog 复刻为：`f(x)` 在 `[0,1]` 连续、`(0,1)` 可导、`f(0)=f(1)=-2`、`∫_0^1 f dx = 0`，证存在 `ξ` 使 `f'(ξ)-f(ξ)-ξ=0`。
真上游（`--spring.profiles.active=local`，`deepseek-v4.1-flash`）实测：

| 检查点 | 结果 |
|---|---|
| 辅助函数 | **有**：正文构造 $F(x)=e^{-x}(f(x)+x+1)$ 并用罗尔定理 |
| 逃生舱措辞 | `条件不足/无解/无法确定/需补充/无法证明` 命中 **0** |
| 小节顺序 | `分步解析 → 涉及的考点 → 易错点 → 最终答案 → 来源` |
| 流式 | 141 会话 397 帧、首字 559 ms、总 6.46 s |
| 沉淀 | job 115 → sediment 73 `status=pending`、confidence 0.90 |
| `gate_report` | **四行**（A55 生效后不再触发复核） |

**偏差说明（需要你裁决）**：本文 §9① 另要求「`gate_report` 五条含 `solvability=fail` + 沉淀 `draft`」。该组合在 A55 生效后**结构上不可达**——那道题模型已不声称条件不足，`shouldReview` 自然不触发；若强行判 fail，等于对「复核认为可解」的题也判不过，与 A56 语义相反。
因此我把这条拆成三段证据，均可在真机复核：
1. 主路径（上面这张表）：不触发 → 四行 → `pending`（正确行为）。
2. 触发路径（真机）：手工插入**真不足**的题「设 $f$ 在 [0,1] 可导，证存在 $\xi$ 使 $f'(\xi)=1$」→ 正文出现 `条件不足` → `gate_report` **五行**、第五行 `solvability=pass`（复核给出反例 $f(x)=2x$ 论证题面不足，5 条 `triedApproaches`）→ `message.quality.solvability={"trigger":"escape-hatch","solvable":false,…}`。
3. `fail → draft` 分支：`SolvabilityGateTest` 单测覆盖（无法在已修好的提示词下真机复现）。
若要「真机看到 fail 行」，需要临时把 `solvability.md` 换成故意回 `solvable:true` 的桩——**会污染提示词产物**，未做。

### ② 「自我纠错」那道题（隐函数极值）

自构题：$e^{y}+xy=e$、$y(0)=1$，求 $y''(0)$ 与极值。真上游实测（题 1410）：正文 `等等/更正/此前/表述有误` 命中 **0**；末尾存在独立 `## 最终答案`；答案 $y''(0)=1/e^{2}$，并正确指出 $y'(0)\neq 0$ 故无极值（我独立复算一致）；job 116 → sediment 74 `pending` 0.90、四行。

### ③ 3 道普通题仍正常入库

题 1411/1412/1413（同页上传 `demo/scripts/fixtures/img_1.png`，page 431 共 5 题，21.9 s）：全部 `status=pending`、confidence 0.93/0.93/0.90、`forbidden-word` 命中全空、`gate_report` 四行——A57 的 0.65 阈值没有误伤。

### ④ A59 覆盖率数字

```
SELECT count(*) FILTER (WHERE method_md IS NOT NULL AND btrim(method_md) <> '') ,
       count(*) FROM public_question WHERE is_active;
→ 40 | 40          （覆盖率 100.0%）
出处分档：verifiedBy = assumed 40 / 40
```

取数日志（`MethodRetrievalTest` 真库只读，3/3 通过）：

```
method retrieval subject=MATH  injected=[1:MATH.CALC.LIMIT.EQUIV, 2:MATH.PROB.NUM.EXPECT] pct=100.0%
method retrieval subject=PHYSICS injected=[] (无方法非空的公共题)
```

覆盖率 ≥ 50%，故本轮**不触发** WARN；A60 是否要做由你决定（本层已具备「取 1–2 条 + 打出 id/code」的能力）。

### ⑤ 全量回归

| 项 | 结果 |
|---|---|
| `.\mvnw.cmd -B test` | **34 tests / 0 failures / 0 errors / 1 skipped**（跳过=真实上游 embedding 用例） |
| `node scripts/smoke-m1.mjs` | **85 / 85** |
| `node scripts/smoke-m1-edge.mjs` | **27 / 27** |

（smoke 在 `--spring.profiles.active=local,local-fake` + `node scripts/fake-upstream.mjs 8000` 下跑，零外部费用。）

---

## 3. 现状与运行

- 8080：`java -jar target\glean.jar --spring.profiles.active=local,local-fake`（当前跑着，配合 8000 假上游）。
- 8090 compose 栈：`demo-db` healthy；`demo-app`/`demo-nginx` 需带 `JWT_SECRET` 才起（`$env:JWT_SECRET='...'; docker compose --profile full up -d`）。
- 数据库已到 schema version 7。

## 4. 未闭合

1. **A60/A61 未做**（按要求等确认）；`sources[].type="method"` 与 v1.15 均未落地。
2. **§9① 的「五条 + draft 真机」**：如上偏差说明，需你裁决是否接受三段证据替代。
3. `solvability=pass` 的沉淀仍是 `pending`（闸门四行+第五行全 pass）——若希望「题面确实不足」的沉淀自动进待定区，需要单独口径。
4. A41 价目校准仍未做（阈值 `warn-threshold-cny-per-user-day` 仍 100.00）。

## 5. 给前端（B41 / B40）

- **B41（P0）**：`gate_report` 现在是**可变长数组**，第四行之后可能多出 `{"rule":"solvability","result":"pass|fail","reason":"…"}`。渲染请遍历数组、按 `rule` 取中文名，`solvability` → 「可解性」。
- **B40（可选）**：正文最后是独立 `## 最终答案` 小节（不再是最初的加粗首段）；流式结束后可对该小节做视觉突出，但**不得从正文正则提取答案**（口径 40）。
- `GET /api/trace/messages/{id}` 的 `quality` 里现在可能带 `solvability` 子对象（trigger/solvable/reason/triedApproaches）。
