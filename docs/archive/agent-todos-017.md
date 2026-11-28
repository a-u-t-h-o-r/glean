# 第十七轮：round-16 核实结论 + 闸门规则改名派发（agent-todos-017）

> 版本：**v1.0**（2026-11-27）
> 针对：`docs/agent-todos-016.md`（A64/A65/A66/B45）的两份实现记录 —— `docs/backend-todos-016-impl-001.md`、`docs/agent-todos-016-impl-001.md`
> 契约基线：`docs/api-spec.md` **v1.20**（本轮改的就是它）
> 纪律：本文只新增，不改写既有文档；代码改动一律写成待办，由用户转发给对应端

---

## 0. 结论表

| 项 | 结论 | 依据 |
|---|---|---|
| A64（逃生舱只看结论段） | ✅ **成立** | 代码 + 6 条单测 + 库内真数据（`sediment 109/112` 现在判 `null`）|
| A65（`optionCheck` 确定性判定） | ✅ **成立** | 代码 + 4 条单测；零模型调用属实 |
| A66（一次性重算） | ✅ **成立** | 我连库复核：`109/112` 已是 `pending` 且 4 行，`78` 仍 5 行 `solvability:pass`，`93` 仍 `draft` |
| B45（前端第六行） | ✅ **成立但只到拦截式** | 代码在位；`12/12` 是塞桩跑的，库内没有真实 `fail` 样本 → **A68** |
| 单测 | ✅ 与自述一致 | 47 用例：36 过、**10 个 error 全是 DB 未起**（`Connection to 127.0.0.1:15432 refused`）、1 个 `skipped`（`RecomputeGateTest` 按设计默认跳过） |
| 命名撞车 | ⚠️ **真问题，已按你的裁决改名** | `gate_report.rule=optionCheck` 与 `message.quality.optionCheck`（三重自检·选项回代）同名不同义 |
| 测试不孤立 | ⚠️ **真问题** | 4 个测试类依赖活库；`EscapeHatchRealDataTest` 还硬编码 `sediment id 78/109/112` |

---

## 1. 我亲自验的证据（不采信自述）

**库内（`docker exec demo-db psql -U glean -d glean`）**

| 查询 | 结果 |
|---|---|
| `select count(*) from sediment` | **85** |
| `114/115/116/117` 的 `gate_report` | 5 行，末行 `optionCheck:pass` → **全库只有这 4 行带该规则** |
| `109 / 112` | `pending`，**4 行**（`solvability` 已被移除） |
| `78` | `pending`，**5 行**，`solvability:pass`（真触发保留，未退化） |
| `93` | `draft`，`confidence:fail` + `solvability:fail`（按设计保留） |
| 全库 `rule/result` 分布 | `optionCheck:pass` 4、`solvability:pass` 1、`solvability:fail` 1、`confidence:fail` 6、`solutionDepth:fail` 9、`methodPresent:fail` 5、`errorCauseEvidence:fail` 0 |

**代码**

- `demo/src/main/java/com/glean/ai/SolvabilityChecker.java:75` `conclusionZone`、`:90` `EscapeHit`、`:94` `detectEscapeHatch`、`:120` `detectAndLog`、`:130` 兼容壳；`ESCAPE_HATCH_TERMS` 已删除。
- `demo/src/main/java/com/glean/service/GateService.java:127` `appendOptionCheck`、`:110` `OPTION_MARKER`、`:113` `MULTI_SELECT_HINTS`、`:117` `ANSWER_HINTS`、`:121` `ANSWER_TAIL_CHARS=100`；三处 `new GateRule("optionCheck", …)` 在 `:145/:148/:152`。

---

## 2. 契约 v1.20 变更清单（已落盘）

| 位置 | 改动 |
|---|---|
| `docs/api-spec.md:3` | 版本行 → **v1.20（2026-11-27）** |
| `docs/api-spec.md:231` | `quality` 行补消歧注记：这里的 `optionCheck` 是三重自检的「选项回代」，与闸门规则 `answerUniqueness` 是两个东西 |
| `docs/api-spec.md:260` | 第六值 `optionCheck` → **`answerUniqueness`**（六个取值不变）＋ 规则名沿革段（v1.19 叫 `optionCheck`，存量行由一次性迁移改写，两端只认新名） |
| `docs/api-spec.md` §10 | 新增 v1.20 changelog 行（含改名原因、影响面、`message.quality` 内的 `optionCheck` 不改名仍恒 `null`） |
| `docs/backend-guide.md:3` / `docs/frontend-guide.md:3` | 依赖契约版本 → v1.20 |

---

## 3. 本轮你的三项裁决

| 议题 | 你的裁定 |
|---|---|
| 复核环境 | 「不用在意之前，现在电脑重启了，我已打开 Docker Desktop」→ 我据此起了 `db` 容器做库内复核 |
| 命名撞车 | **把闸门规则改名为 `answerUniqueness`** |
| 真 fail 样本 | **给假上游加一个「单选却答两项」开关** |

---

## 4. 待办

### A67 后端：规则改名 + 存量迁移（P0，一次做完）

| 文件 | 位置 | 改什么 |
|---|---|---|
| `demo/src/main/java/com/glean/service/GateService.java` | `:145` | `new GateRule("optionCheck", "pass", "多选信号")` → `"answerUniqueness"` |
| 同上 | `:148` | `fail` 那条 → `"answerUniqueness"` |
| 同上 | `:152` | `pass`「答案唯一：X」那条 → `"answerUniqueness"` |
| 同上 | `:50`、`:127` | 两处注释里的 `optionCheck` 改为 `answerUniqueness`（中文名仍是「答案唯一性」） |
| `demo/src/test/java/com/glean/m2/OptionCheckTest.java` | `:50/:64/:75/:76/:86` | 断言字符串 `"optionCheck"` → `"answerUniqueness"`（类名可保留，避免无谓改文件） |
| 迁移（新） | `demo/src/main/resources/db/migration/V10__gate_rule_rename.sql` | 见下 |

```sql
-- V10：闸门规则 optionCheck → answerUniqueness（api-spec v1.20）
-- 真库基线：sediment 85 行，其中 4 行（id=114/115/116/117）携带该规则
UPDATE sediment s
   SET gate_report = (
         SELECT jsonb_agg(
                  CASE WHEN e->>'rule' = 'optionCheck'
                       THEN jsonb_set(e, '{rule}', '"answerUniqueness"'::jsonb, false)
                       ELSE e END
                  ORDER BY ord)
           FROM jsonb_array_elements(s.gate_report) WITH ORDINALITY AS t(e, ord))
 WHERE jsonb_typeof(s.gate_report) = 'array'
   AND EXISTS (SELECT 1 FROM jsonb_array_elements(s.gate_report) e
                WHERE e->>'rule' = 'optionCheck');
-- 期望：UPDATE 4
```

**判据（全绿才算完）**

1. `mvnw -B test` 全绿（含改名后的 `OptionCheckTest` 4 条）。
2. `select count(*) from sediment s where exists (select 1 from jsonb_array_elements(s.gate_report) e where e->>'rule'='optionCheck')` = **0**；`... ='answerUniqueness'` = **4**。
3. 迁移不改任何其他列：跑一次前后 `select md5(string_agg(id::text||status||confidence::text, ',' order by id)) from sediment` 必须相同（只有 `gate_report` 变）。
4. `GET /api/sediments/116` 返回 5 行，末行 `rule` 为 `answerUniqueness`、`result` 为 `pass`。
5. 新产出的沉淀里若触发该规则，`gate_report` 写 `answerUniqueness`（用 A68 的开关验）。

### A68 后端：假上游「单选却答两项」开关（P1）

- `demo/scripts/fake-upstream.mjs` 加 `FAKE_OPTION_DOUBLE=1`：在求解回答的「## 最终答案」段输出两个字母（如「正确的是 **(B)、(D)**」），其余正文照旧。
- **判据**：① `$env:FAKE_OPTION_DOUBLE='1'; node demo/scripts/fake-upstream.mjs --port 8000` + 后端 `local,local-fake` → 跑一道含 `(A)(B)(C)(D)` 的题 → `gate_report` 出现 `answerUniqueness:fail`、`sediment.status=draft`；② 不设该变量 → 同题不出现该行（4 行）或 `pass`（5 行）；③ 一次真链路截图/日志留档。

### A69 后端：让 `mvnw -B test` 在没有库的机器上也绿（P2）

- 4 个依赖活库的类：`RetentionTaskTest`、`EscapeHatchRealDataTest`、`MethodRetrievalTest`、`VectorRoundTripTest` → 统一加 `@EnabledIfEnvironmentVariable(named = "GLEAN_DB_TESTS", matches = "true")`（或 `@Tag("db")` + surefire 分组）。
- `EscapeHatchRealDataTest` 去掉 `solutionOf(109/112/78)` 的硬编码 id，改为**内联样本常量**（原文照抄进去），保留「库内真数据」作为可选的手工脚本。
- **判据**：停掉 `db` 容器后 `mvnw -B test` → **0 error**，且打印「跳过 N 个 DB 依赖用例」；`GLEAN_DB_TESTS=true` 时全部照旧跑。

### B46 前端：跟着改名（P0，与 A67 同批发）

| 文件 | 位置 | 改什么 |
|---|---|---|
| `web/src/api/types.ts` | `:243` | 联合类型 `\| 'optionCheck'` → `\| 'answerUniqueness'` |
| 同上 | `:221`、`:234` | 注释里的规则名同步改 |
| 同上 | `:143` | **不要动**：`optionCheck: boolean \| null` 属 `quality`（三重自检） |
| `web/src/utils/copy.ts` | `:351-352` | 键名 `optionCheck` / `optionCheckHint` → `answerUniqueness` / `answerUniquenessHint`（值不变：「答案唯一性」/「指向答案本身，与题面无关」） |
| 同上 | `:366-369` | `gateOptionCheck` / `gateOptionCheckHint` → `gateAnswerUniqueness` / `gateAnswerUniquenessHint` |
| `web/src/views/PendingView.vue` | `:25`、`:33` | `RULE_LABEL` 键与 `ruleHint()` 判断字符串 |
| `web/src/views/SedimentDetailView.vue` | `:55`、`:63` | 同上 |
| `web/.tmp/ui-b45.mjs` | 桩数据 | `rule: 'optionCheck'` → `'answerUniqueness'` |

**判据**：① `npm run typecheck` / `check:copy` / `build` 全绿；② 拦截式用例仍 12/12；③ A68 落地后，在真数据上看到「答案唯一性 · 未通过」+ 提示「指向答案本身，与题面无关」；④ 页面出现未知 rule 时仍原样显示（既有兜底不许因改名而崩）。

---

## 5. 新增口径

- **56** 契约里「规则名」与「自检字段名」**不得同名**：命名前先在同一份契约里搜一遍（本次 `optionCheck` 撞的是 `message.quality.optionCheck`，两者含义完全不同）。
- **57** 改名属破坏性变更 → 必须同时给**存量数据迁移 SQL** 与 **before/after 计数判据**；只改代码不动存量，会让前端按新名筛不到老数据。
- **58** 依赖外部环境（库/模型/端口）的测试必须能**一键排除**：`mvnw -B test` 在没有任何外部依赖的机器上必须绿，否则「回归全绿」这条证据不可携带。

---

## 6. 可直接粘贴的派发语

**给后端对话：**

> 契约升到 `api-spec v1.20`：闸门规则 `optionCheck` 改名为 **`answerUniqueness`**（中文名仍「答案唯一性」），原因是它和 `message.quality.optionCheck`（三重自检·选项回代，恒 null）同名不同义。
> 请按 `docs/agent-todos-017.md` 做三件：**A67** 改 `GateService.java:145/:148/:152` 与 `OptionCheckTest` 断言，并新增 `V10__gate_rule_rename.sql` 把存量 4 行（`sediment 114/115/116/117`）的 `gate_report.rule` 改写；**A68** 给 `fake-upstream.mjs` 加 `FAKE_OPTION_DOUBLE=1` 造一条真 `answerUniqueness:fail`；**A69** 让 `mvnw -B test` 无库也绿（4 个类加环境变量开关，`EscapeHatchRealDataTest` 去掉硬编码 id）。
> 判据见该文档 §4，请逐条回执；A67 与 B46 必须同一批上线，否则前端会有一段时间读不到老数据。

**给前端对话：**

> 契约升到 `api-spec v1.20`：闸门规则 `optionCheck` 改名为 `answerUniqueness`（中文名不变）。
> 请按 `docs/agent-todos-017.md` §4 B46 改：`types.ts:243` 联合类型、`:221/:234` 注释、`copy.ts:351-352` 与 `:366-369` 的键名、`PendingView.vue:25/:33`、`SedimentDetailView.vue:55/:63`、`ui-b45.mjs` 的桩数据。
> **`types.ts:143` 的 `optionCheck` 不要动**（那是 `quality` 里的三重自检字段）。未知 `rule` 的原样显示兜底必须保留。

---

## 7. 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-11-27 | 首版：round-16 两份交付的独立核实（含库内数据）、契约 v1.20 改名记录、A67/A68/A69/B46 派发、口径 56–58 |
