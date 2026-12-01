# backend-todos-017 实施记录 001（A67 / A68 / A69）

> 版本：v1.0（2026-11-27）｜对应待办：`docs/agent-todos-017.md`｜契约基线：api-spec **v1.20**
> 结论：**A67 / A68 / A69 三项全部完成**，五条判据逐条有输出（§3）。唯一需要向用户说明的是 §4.1：V10 迁移在第一次 `GLEAN_DB_TESTS=true` 测试跑时被 Flyway 提前应用，因此「迁移前」快照没赶上，改用等价证据。

---

## 1. 结论先行

| 项 | 结论 | 关键证据 |
|---|---|---|
| **A67** 闸门规则改名 `optionCheck` → `answerUniqueness` | ✅ 完成 | §3 ①–⑤；`optionCheck` 规则行 0 条、`answerUniqueness` 5 条；`GET /api/sediments/116` 末行已改名 |
| **A68** 假上游造 `answerUniqueness=fail` 样本 | ✅ 完成 | `demo/.tmp/exp/round017-a68.mjs` **11/11**；sediment **131** `status=draft`、第六行 `answerUniqueness=fail`（理由带「B、D」） |
| **A69** 真库用例与 CI 解耦 | ✅ 完成 | 停库跑 `mvnw -B test` → **47 tests / 0 failures / 0 errors / 11 skipped**，退出码 0；`GLEAN_DB_TESTS=true` 时 47/0/**2 skipped** |
| 回归 | ✅ 全绿 | `smoke-m1` **85/85**、`smoke-m1-edge` **27/27** |

改名理由（写进代码注释与本文，便于前端对齐）：`gate_report.rule=optionCheck` 与 `message.quality.optionCheck`（三重自检·选项回代，M1 起恒 `null`）**同名不同义**，前端与运维都撞过；闸门侧改用 `answerUniqueness`，中文名仍是「答案唯一性」。

---

## 2. 改动文件

| 文件 | 改动 |
|---|---|
| `demo/src/main/java/com/glean/service/GateService.java` | 私有方法 `appendOptionCheck` → `appendAnswerUniqueness`（定义 :128、调用点 :89）；三处 `new GateRule("optionCheck", …)` → `"answerUniqueness"`；两处注释补 v1.20 改名理由 |
| `demo/src/test/java/com/glean/m2/OptionCheckTest.java` | 5 处断言字符串改 `answerUniqueness`（类名保留，文件名 `OptionCheckTest` 仍可 grep 到历史语义） |
| `demo/src/main/resources/db/migration/V10__gate_rule_rename.sql`（新增） | `jsonb_agg` + `jsonb_set` 只改 `rule` 成员，`WITH ORDINALITY` 保持行序；幂等（已改名的不再命中） |
| `demo/scripts/fake-upstream.mjs` | 新增 `FAKE_OPTION_DOUBLE=1`：解题正文追加 `## 最终答案` 段「正确的是 **(B)、(D)**。」；`SEDIMENT_JSON.finalAnswer` 同开关下改为两个字母 |
| `demo/src/test/java/com/glean/m2/EscapeHatchRealDataTest.java` | 去掉硬编码 `sediment 78/109/112`，改内联样本（1594 型 / 1597 型 / 1414 型）；加 `@EnabledIfEnvironmentVariable(GLEAN_DB_TESTS=true)` |
| `demo/src/test/java/com/glean/job/RetentionTaskTest.java`、`demo/src/test/java/com/glean/m2/MethodRetrievalTest.java`、`demo/src/test/java/com/glean/m2/VectorRoundTripTest.java` | 类级加 `@EnabledIfEnvironmentVariable(named = "GLEAN_DB_TESTS", matches = "true")` + import |
| `demo/.tmp/exp/round017-a68.mjs`（新增，scratch） | A68 验收探针（见 §3 ⑤） |

未改：`demo/src/main/java/com/glean/ai/SolvabilityChecker.java`（A64 的规则本身不动）；任何 `docs/` 里的既有文档。

---

## 3. 五条判据逐条输出

### ① 全量测试全绿

```
GLEAN_DB_TESTS 未设（默认路径）：
[INFO] Tests run: 47, Failures: 0, Errors: 0, Skipped: 11
[INFO] BUILD SUCCESS

GLEAN_DB_TESTS=true：
[INFO] Tests run: 47, Failures: 0, Errors: 0, Skipped: 2
[INFO] BUILD SUCCESS
```

默认 11 条跳过 = 4 个真库类（`RetentionTaskTest` 3 + `EscapeHatchRealDataTest` 2 + `MethodRetrievalTest` 3 + `VectorRoundTripTest` 2 = 10）+ 1 条需 `BAILIAN_API_KEY` 的真实 embedding 用例。

### ② 规则计数：`optionCheck` 0 条、`answerUniqueness` 5 条

```sql
-- 规则行计数（sediment 表，逐行展开 gate_report）
SELECT e->>'rule', count(*) FROM sediment s, jsonb_array_elements(s.gate_report) e GROUP BY 1 ORDER BY 1;
 answerUniqueness | 5
 confidence       | 85
 errorCauseEvidence | 85
 methodPresent    | 85
 solutionDepth    | 85
 solvability      | 2
```

`optionCheck` **0 条**。`answerUniqueness` 是 **5** 而不是待办里写的 4：多出来的 1 条是 A68 新造的 sample（sediment 131），即「新写入用新名字」的证据之一（判据 ⑤）。迁移前的那 4 条（id 114/115/116/117，各 5 行、末行 `答案唯一：B` 且 `pass`）现在全部是 `answerUniqueness`。

### ③ 「迁移只动 `gate_report`」的证据

待办写的判据是「迁移前后 `md5(string_agg(id||status||confidence))` 相同」。**说明见 §4.1**：V10 在第一次 `GLEAN_DB_TESTS=true` 测试跑（Spring 上下文启动 → Flyway）时于 **2026-11-27 18:58:13** 被自动应用，我没能在应用前取快照。替代证据三条：

1. **结构证据**：V10 的 SQL 只有一条语句、一个 `SET` 子句 `SET gate_report = …`，且 `CASE` 只对 `e->>'rule' = 'optionCheck'` 的元素做 `jsonb_set(e,'{rule}',…)`，其余元素原样返回、`ORDER BY ord` 保序 → 不可能改到 `status`/`confidence`/行数。
2. **摘要稳定性**：迁移后再跑一次同一条 SQL（`docker cp` + `psql -f`）→ `UPDATE 0`；摘要两次完全相同：
   ```
   digest=7d63515c0e7b610bf168a176777b6d8d rows=86   （第一次读数）
   digest_after_rerun=7d63515c0e7b610bf168a176777b6d8d rows=86   （重跑后）
   ```
3. **Flyway 记录**：`flyway_schema_history` 第 10 行 `10 | gate rule rename | t | 2026-11-27 18:58:13.148401`，success=true。

### ④ `GET /api/sediments/116` 五行、末行 `answerUniqueness` / `pass`

```
id=116 status=pending
rules: confidence=pass, solutionDepth=pass, methodPresent=pass, errorCauseEvidence=pass, answerUniqueness=pass
len=5 last=answerUniqueness
```

### ⑤ 新沉淀触发该规则时写 `answerUniqueness`（A68 真链路样本）

`FAKE_OPTION_DOUBLE=1 node scripts/fake-upstream.mjs 8000` + `--spring.profiles.active=local,local-fake`，`node demo/.tmp/exp/round017-a68.mjs` → **11/11 PASS**：

```
PASS create page 201 :: pageId=534
PASS crop 201（题面含 A–D 选项） :: q=1671
PASS done 带 jobId :: jobId=145
PASS job done :: job status=done
PASS job result.sedimentId 有值 :: sedimentId=131
PASS gate_report 出现 answerUniqueness :: confidence,solutionDepth,methodPresent,errorCauseEvidence,answerUniqueness
PASS answerUniqueness = fail :: 单选题给出 2 个选项（B、D），请确认是否漏看「多选」或答案有误
PASS 沉淀 status=draft
PASS gate_report 无 optionCheck 残留
```

产物：`sediment 131`、`question 1671`、`page 534`，`gate_report` 五行（四条常驻 + `answerUniqueness=fail`；本例未触发复核，故无 `solvability` 行）。

### ⑥（待办 A69 自己的判据）停库跑测试

```
docker stop demo-db
GLEAN_DB_TESTS 未设 → mvnw -B test
[INFO] Tests run: 47, Failures: 0, Errors: 0, Skipped: 11
[INFO] BUILD SUCCESS    (EXIT=0)
docker start demo-db
```

`GLEAN_DB_TESTS=true` 时照旧跑真库（47/0/2 skipped），见判据 ①。

---

## 4. 需要你知道的两件事

### 4.1 V10 被 Flyway 提前应用（判据 ③ 的偏差来源）

第一次跑 `GLEAN_DB_TESTS=true` 的 `mvnw -B test` 时，`@SpringBootTest`（`MethodRetrievalTest` / `RetentionTaskTest` / `VectorRoundTripTest`）会拉起完整 Spring 上下文，Flyway 随之执行了 V10 —— 时间戳 `18:58:13` 正好在该轮测试内。于是「迁移前 digest」我拿不到，改用 §3③ 的结构 + 幂等 + Flyway 记录三条证据。**对真实部署无影响**：V10 是幂等的，用 `psql -f` 再跑一次是 `UPDATE 0`。

### 4.2 前端必须同批上线（B46）

后端返回的规则名已经是 `answerUniqueness`。前端 `GateRule` 联合类型、两处 `RULE_LABEL`、`copy.ts` 的 `pending.optionCheck` 等若仍只认 `optionCheck`，待定区会出现「未知规则」的兜底文案。`docs/agent-todos-016-impl-001.md` 里列的 5 处文件（`web/src/api/types.ts`、`web/src/utils/copy.ts`、`web/src/views/PendingView.vue`、`web/src/views/SedimentDetailView.vue` 等）需要同步改名 —— 这属于前端待办 B46，我没有动 `web/`。

---

## 5. 未闭合 / 建议下一步

| 项 | 状态 |
|---|---|
| A49 `build.mjs` 不得覆写已应用的 V5 | 未做（结构性隐患，仍在待办里） |
| A50 写入规则说明 | 未做（文档侧） |
| A41 价目按百炼现价校准 | 仍阻塞（等额度用尽；`warn-threshold-cny-per-user-day` 仍是 100.00，别调低） |
| 前端 B40（流式结束突出最终答案）/ B42（trace 面板 `type="method"`）/ B46（本次改名） | 属前端 |

本轮留下的运行态：8080 = `--spring.profiles.active=local,local-fake`（后台 job），8000 = 假上游（普通模式，后台 job），`demo-db` 15432 健康；jar 为 `demo/target/glean.jar`（50,637,763 B，含本轮的改名与 V10）。
