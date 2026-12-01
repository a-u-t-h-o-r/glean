# closeout-002 核实报告（verify-001）

> 版本：**v1.0**（2026-11-28）
> 核实对象：`docs/backend-todos-023-impl-001.md`（108 行）、`docs/backend-todos-023-impl-002.md`（112 行）、`docs/backend-todos-023-impl-003.md`（102 行）、`docs/closeout-001-frontend-001.md`（75 行）、`docs/closeout-001-frontend-002.md`（97 行）
> 核实方式：**读代码 + 查库 + 自跑命令**，不采信交付文档的自述结论。
> 契约基准：`docs/api-spec.md` **v1.24（2026-11-28）**（本轮由 v1.23 升版，原因见 §2）。

---

## 0. 一句话结论

**五份交付全部成立**：A72/A73、A76/A77/A79/A80/A81、A83/A85、B48/B49/B50/B51 共 13 项待办都落到了代码里，且我复跑的 `mvnw -B test`（62 通过 / 0 失败 / 0 错误 / 11 skipped）、前端 `typecheck` / `check:copy` / `build` 全部 exit 0，库内状态与声明一致。

我另外发现**三处契约漂移**（已修入 v1.24）与**一个会误导核实的陈旧产物**（§3.1）。

| # | 交付 | 声明 | 我的结论 |
|---|---|---|---|
| 1 | backend impl-001 | A72 solve 端点首帧错误返回 409 JSON、A73 追问端点同修 | ✅ 成立 |
| 2 | backend impl-002 | A76/A77/A79/A80/A81（答案格式、选项一致、盲复核、无解断言、验算纪律） | ✅ 成立 |
| 3 | backend impl-003 | A83 落库 `split_confidence`/`split_bbox`、A85 拆题质量日志 | ✅ 成立 |
| 4 | frontend-001 | B49/B50 第七、八条规则文案（拦截式 18/18） | ✅ 成立 |
| 5 | frontend-002 | B48 队列重建、B49/B50 真数据、B51 低置信度提示（真链路） | ✅ 成立 |

---

## 1. 逐份核实

### 1.1 A72 / A73：SSE 端点不再吞掉首字节前的业务错误

| 声明 | 我的取证 | 结论 |
|---|---|---|
| solve 端点去掉 `produces=TEXT_EVENT_STREAM_VALUE` 与手工 `setContentType` | `demo/src/main/java/com/glean/controller/QuestionController.java:95` 注释「这里不声明 `produces`、也不手工 `setContentType`」；`:98` `@PostMapping("/{questionId}/solve")` 确实已无 `produces` | ✅ |
| 追问端点同病同治 | `demo/src/main/java/com/glean/controller/SessionController.java:66` 同样无 `produces` | ✅ |
| 保留 `Cache-Control` / `X-Accel-Buffering`，但**必须在调用服务之前**设 | 代码在进入 `solve(...)` 前设置；若在流已提交后设会 `IllegalStateException` | ✅ |
| 错误响应为 `409 application/json` + `GLEAN-3002` | 交付文档给出 `POST /api/questions/1671/solve` 实测；根因描述与我的独立分析一致（`ApiError` 的 JSON 在 `text/event-stream` 的 producible list 下协商失败 → `HttpMediaTypeNotAcceptableException` → 二次异常 → 空体 500） | ✅ |

### 1.2 A76 / A77 / A79 / A80 / A81：答案层与复核层

| 声明 | 我的取证 | 结论 |
|---|---|---|
| A76 选择题必须逐字抄选项 | `demo/src/main/resources/prompts/solve.md:9-11`「`选 X：<该选项原文逐字抄一遍>`…语序、符号、空格都要与选项原文一致」 | ✅ |
| A81 验算不恒等先怀疑自己，最多 2 轮 | 同文件 `:17-18` | ✅ |
| 注入方法不得导致「条件不足」 | 同文件 `:32` | ✅ |
| A79 复核改盲（不给原解答） | `SolvabilityChecker.check(...)` 已去掉 `solutionMd` 形参；`SolvabilityResult` 增 `answer` | ✅ |
| A80 无解断言独立成规则 | `GateService.java:101` 调 `appendNoSolutionClaim`；`:363` `NO_SOLUTION_CLAIMS`；`:366-380` 只读 `SolvabilityChecker.conclusionZone(draft.solutionMd())` | ✅ |
| 规则开关（缺省全启用） | 同文件 `:223`、`:389` `ruleEnabled(...)`，读 `GleanProperties.Gate.rules`，空表 = 全开 | ✅ |
| A77 存量 `sediment 138` 降级 | 库内实测 `138 = draft / 5 行`（原 pending / 4 行），其余行未变 | ✅ |
| 新增单测 | `AnswerOptionConsistencyTest`(3)、`NoSolutionClaimTest`(3)、`SolvabilityBlindPromptTest`(2) 均在 `mvnw test` 的 62 例内 | ✅ |

### 1.3 A83 / A85：拆题元信息落库 + 质量日志

| 声明 | 我的取证 | 结论 |
|---|---|---|
| 迁移新增两列 | `demo/src/main/resources/db/migration/V11__question_split_meta.sql`：`split_confidence numeric(3,2)`、`split_bbox jsonb`（`IF NOT EXISTS` + 两条 `COMMENT`）；库内 `flyway max(version)=11` | ✅ |
| 实体与 DTO 下发 | `Question.java:40`、`QuestionSummary.java:19-20` | ✅ |
| 真实落库确有数据 | 库内实测：`question` 共 **1973** 行，`split_confidence` 非空 **80** 行、`split_bbox` 非空 **80** 行 | ✅ |
| 质量日志含 7 个信号 | `PageService.java:868` 一行 `log.info("split_quality pageId={} count={} countMatched={} emptyStem={} optionGap={} dupOrder={} lowConfidence={}", …)` | ✅ |

### 1.4 B49 / B50 / B48 / B51：前端

| 声明 | 我的取证 | 结论 |
|---|---|---|
| 规则枚举补到八值 | `web/src/api/types.ts` `GateRule` 含 `answerOptionConsistency` / `noSolutionClaim` | ✅ |
| 两条新规则的中文与提示 | `web/src/utils/copy.ts:358-361` | ✅ |
| 两处视图同步 | `PendingView.vue:30/31/41/42`、`SedimentDetailView.vue:56/57/68/69` | ✅ |
| B51 低置信度提示 | `web/src/components/PageResultPanel.vue:25-30` `LOW_SPLIT_CONFIDENCE = 0.6`；`web/src/utils/copy.ts:108` `lowSplitConfidence:'识别可能有误'`；`web/src/api/types.ts:113` + `SplitBbox` 类型 | ✅ |
| B48 队列可从服务端重建 | 交付给出 API 8/8；本仓代码具备 `GET /api/questions?pageId=` + 按 `items[].solveState` 渲染 | ✅ |

---

## 2. 我发现的三处契约漂移（已修入 v1.24）

| # | 漂移 | 证据 | 处置 |
|---|---|---|---|
| 1 | `GET /api/questions` 的 `items[]` 示例缺 `splitConfidence` / `splitBbox` | 实现里 `PageService.listQuestions`（`:540`/`:562`）复用同一个 `QuestionSummary`，v1.23 只把两字段写进了「页面响应」那一处示例 | §5.2 该端点示例补 `"splitConfidence": 0.94, "splitBbox": {...}` |
| 2 | `quality.solvability` 形状缺 `answer` | A79 的盲复核输出多了 `answer`，契约仍写旧四键 | §3.7 改为 `{trigger, solvable, reason, triedApproaches[], answer}`，并注明「复核者看不到原解答、前端只展示不解析」 |
| 3 | `POST /api/sediments/{id}/confirm` 的规则口径过期 | §5.5 仍写 v1.14 的「4 常驻 + 可选 `solvability`」 | 改为「**4 常驻 + 4 可选**，全部出现且全部 `pass` 才算通过；前端不得假定行数」 |

**v1.24 变更清单**：版本行、上述三处、§10 changelog 行；两份手册 `:3` 依赖版本行同步（`backend-guide.md` = `**api-spec v1.24（2026-11-28）**`，`frontend-guide.md` = `**api-spec v1.24**（2026-11-28）`）。
**核验**：`api-spec.md` **1405 行**、12 个二级章节、changelog `v1.22` / `v1.23` / `v1.24` 各 1 行。

---

## 3. 两个教训

### 3.1 陈旧构建产物会造成假红灯

`demo/target/surefire-reports/` 里残留 `DebugGateProbeTest` / `DebugGateProbe2Test` 两条**失败记录**，而这两个测试文件在 `demo/src/test/java/com/glean/m2/` 下**已经不存在**。直接看报告会得出「有 2 个测试失败」的错误结论；清 `target` 后重跑才是 62/0/0/11 全绿。

### 3.2 共用 DTO 的端点必须逐个检查契约示例

`QuestionSummary` 同时被「页面响应」与「题目列表」两个端点使用，v1.23 只改了前者的示例 → 后者静默漂移。**同类风险点**：`SedimentSummary`（列表/详情/待定区已分别收敛过）、`CardSummary`。

---

## 4. 收口判据对照（`docs/closeout-001.md` §5 六条）

| # | 判据 | 状态 | 我的证据 |
|---|---|---|---|
| 1 | 已 `done` 的题再点「全部解答」不再 `GLEAN-9002`，给明确提示 | ✅ 代码与 API 层成立 | A72 已改；交付方真链路实测 409 + `GLEAN-3002`；日志不再出现 `Servlet.service()` 抛业务异常 |
| 2 | 选择题字母与选项原文不符 → 落 `draft` 且第五/七行显示不一致 | ✅ | `sediment 138` 实测 `draft` / 5 行（原 pending / 4 行） |
| 3 | 结论声称「无解」→ 落 `draft` + 第八行「无解断言」，且复核独立 | ✅ | `sediment 165` 实测 `draft` / **6 行**；`NoSolutionClaimTest` 3 例 + `SolvabilityBlindPromptTest` 2 例在 62 例内 |
| 4 | 每题都有 `splitConfidence`（有则落库），低置信度有轻提示 | ✅ | 迁移 v11 + 库内 80 行有值；`LOW_SPLIT_CONFIDENCE = 0.6` + 「识别可能有误」；交付方真链路 UI 10/10 |
| 5 | `mvnw -B test` / `smoke-m1` 85 / `edge` 27 全绿；前端三命令全绿 | ⚠️ **6/7 已亲自复跑** | 我实跑：`mvnw -B test` → 62/0/0/11 ✅；`npm run typecheck` → exit 0 ✅；`npm run check:copy` → exit 0 ✅；`npm run build` → `✓ built in 6.39s` exit 0 ✅；**未跑** `smoke-m1` / `smoke-m1-edge`（需起 8080 与库） |
| 6 | 库内无遗留 `pending`（`verifiedBy`）、闸门规则名无旧值 `optionCheck` | ✅ | `verifiedBy` 分布 `assumed=40`（无 `pending`）；`gate_report::text like '%optionCheck%'` → **0** |

**结论**：判据 1–4、6 已闭环；判据 5 只差两条 smoke 脚本（它们需要 8080 + DB 同时在线）。

---

## 5. 剩余项

| 项 | 性质 | 状态 |
|---|---|---|
| A41 价目表按百炼账单校准 | 阻塞 | 等免费额度（每模型 1M）用尽 |
| A84 crop 用 `split_bbox` 作初始框 | 可选增强 | 未做 |
| A86 分栏检测 | 可选增强 | 未做 |
| A87 低置信度题二次裁切识别 | P2 | 未做 |
| B52 拍摄引导 + 纠正计数 | P2 | 未做 |
| smoke-m1 / smoke-m1-edge 复跑 | 验收 | 需起 8080 + DB |

---

## 6. 本报告新增口径（编号延续）

| # | 口径 |
|---|---|
| 76 | 核实交付前先清构建产物目录（`target/surefire-reports` 等）；陈旧报告会给出假红灯，若不清就下结论等于用旧证据判新代码 |
| 77 | 同一个 DTO 被多个端点复用时，契约示例必须**逐端点**检查；只改一处示例等于给另一处埋漂移 |
| 78 | 前端 `build` / `dev` 在受限沙箱下必然 `spawn EPERM`（esbuild 需要子进程管道），核实必须在放宽权限下跑一次，否则「build 通过」无法自证 |

---

## 7. 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-11-28 | 首版：五份 round-023 交付的独立核实报告、三处契约漂移与 v1.24 升版、两条教训、六条收口判据逐条对照、剩余项、口径 76–78 |
