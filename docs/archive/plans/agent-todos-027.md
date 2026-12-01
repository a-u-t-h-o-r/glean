# agent-todos-027 — round-029 核实与收口（A117–A123 / B81–B87）

- 日期：2026-11-28
- 契约基线：`docs/api-spec.md` **v1.30**（本文件即 v1.30 的派发单）
- 针对的交付：`docs/backend-todos-026-impl-001.md`（158 行）、`docs/agent-todos-026-impl-001.md`（137 行）
- 派发来源：`docs/agent-todos-026.md`（统一批次，约 9 人日）
- 我的核实口径：**不采信自述**——每个 ✅ 都核到代码行、库内数据或活体探针（详见 §1 证据列）

## 0. 核实表（我复查过的结论）

| 编号 | 内容 | 结论 | 我取到的证据 |
|---|---|---|---|
| A117 | preview 覆盖同 `sha256` 旧 `validated` 批次 | ✅ | 库内 `smoke-good.csv`（sha `1e3123c9cb`）预检 6 次后**只剩 1 条 `validated`**（id 31），`rolled_back` 9 条历史保留；另一条 `validated`（id 51）是**别的 sha**（`44055e4d2a`），符合按 sha 覆盖语义 |
| A118 | `POST /api/pages` 的 `text` | ✅ | `PageController.java:40` 有 `text` 形参；`PageService.java:91` `MAX_TEXT_CHARS=4000`、`:236 createTextPage`、`:265 splitTextToPlans`、`:285 splitByNumbering`；**活体实测 201**：`pageId=737`、`status=parsed`、`source=PASTE`、`questionCount=2`、`imageWidth/Height=null`、两题 `subject=MATH`（我建完即删，开发库未留脏数据） |
| A119 | `question.short_answer` | ✅（口径要补） | `SolvePersistence.java:100/107-108`、`SolveService.java:186` 调 `ShortAnswerExtractor.extract`；库内 8 条非空，值都是「答案段首句」——**注意**它们全是 `极限值为 \$`，因为**解答原文本身**就这么写（local-fake 输出），**不是抽取截断**；历史 done 题仍 NULL |
| A120 | `card.origin` 三路径 | ✅ | `CardService.java:95 setOrigin(resolveOrigin(...))`、`:232-236`（`SUGGEST` / `sedimentIds.isEmpty()?MANUAL:SEDIMENT`）；`CardSuggestionMemory` 为内存指纹（30 分钟、命中即消费）；库内 **23 张卡**：`MANUAL` 14 / `SEDIMENT` 7 / `SUGGEST` 2 |
| A121 | `GET /api/me/stats` 六组 | ✅ | `MeController`（`/api/me`）+ `MeStatsService`；**活体实测**返回 `questions{total,solved}`、`sediments{total,pending,confirmed}`、`cards{total}`、`reviews{dueToday,completed7d}`、`mastery{touched,mastered}`、`active{streakDays,days7d}`，与契约 §5.9 逐键一致 |
| A122 | `PATCH .../subject` + `GET /api/meta/subjects` | ✅ | `QuestionController.java:91`、`MetaController.java:73`（base `/api/meta`）；`SecurityConfig.java` 只放行 `/api/meta/enums`，故 `subjects` 需登录、**不挂 admin**（符合契约）；**活体实测**：不存在的题 → `404 GLEAN-2006`、他人题 → `403 GLEAN-1006`、非法码 → `400 GLEAN-2009`；`meta/subjects` 只返 `ACTIVE` 两项（`MATH` 40 题 / `NETWORK` 0 题） |
| A123 | `SubjectResolver` 关键词推断 | ✅ | `PageService.java:943` 逐题调用；`SubjectResolver.resolve` 仅在「唯一命中 **且** 词表中 `ACTIVE`」时返回 code，多命中/零命中打日志并返回 `null`（调用方保持原值）；关键词表来自 `GleanProperties.subjectKeywords`（默认 `MATH`/`NETWORK`，可用 `glean.ai.subject-keywords` 覆盖） |
| B81 | 导入 `summary` 五键 | ✅ | 全仓 `ci-import-summary-keys` **0 命中**；`web/src/api/admin.ts:145` 有 `unchanged`；`AdminPublicQuestionsView.vue:165-169` 五格分别渲染 `new/update/unchanged/conflict/error`，无 `skip ?? unchanged` 回退 |
| B82 | `GLEAN-2010` / `GLEAN-2011` 分流 | ✅ | `AdminPublicQuestionsView.vue:209`（2010：留在弹窗、清空选中文件）/`:231`（2011：关弹窗并重新预检） |
| B83 | 探针写库自清 | ✅ | `web/.tmp/ui-b80.mjs:127-150` 最外层 `finally` 调 `demo/scripts/cleanup-import-batches.sql`；库内 `validated AND error_count>0` 现为 **0**、`public_question` 仍 **40** |
| 测试 | 后端回归 | ✅ | 我自跑 `mvnw -B test`：**22:14 批 = 74 例 / 0 失败 / 11 跳过**（新增 `ShortAnswerExtractorTest` 6 例、`SubjectAndImportRulesTest` 6 例）。⚠️ `demo/target/surefire-reports` 里另有两条 `DebugGateProbe*Test` 失败报告，时间 **16:14**、对应源文件已删——是**旧残留**，不是当前失败 |

## 1. 三处需要纠正的说法

1. **「B84 / B86 / B87 真链路待后端、A118/A121/A122 未落」——不成立。** 现在的 8080（pid **11452**，2026-11-28 **22:02:46** 启动）已含这三个端点，我逐条活体验过（见 §0 A118/A121/A122 证据）。前端当初拿到 400/404 的真实原因有两条：
   - (a) 打的是**旧构建**的实例（21:17 之前那个 pid 13772，见 §4 纪律）；
   - (b) 探针发 `POST /api/pages` **漏了 `Idempotency-Key`** → 后端回 `400 GLEAN-9001 details.fields["Idempotency-Key"]="该请求头必填"`（契约 §2.6 从 **v1.5** 起就是必填）。这条错误信息与「A118 未落」毫无关系。
2. **后端文档「新解一题 `shortAnswer="极限值为 $3$"`」与库内不一致**：实际 8 条全是 `极限值为 \$`，源头是解答正文本身写作 `\$`（local-fake 的产物）。**抽取逻辑没问题**，已在契约 §3.4 注明「原样保存、前端按 Markdown 渲染，不要二次清洗」。
3. **「`validated` 只剩 1 个」对、但口径要补**：现存 2 条 `validated` 属于**两个不同 `sha256`**，是按 sha 覆盖后的正常结果。契约 §5.10 preview 已把「同 sha 覆盖、跨 sha 共存」写清。

## 2. 前端待办（转给前端对话）

### B88（缺陷·必修）待定区学科徽标硬编码
`web/src/views/PendingView.vue:74-75` 仍是 `if (item.subject === 'MATH') ... if (item.subject === 'NETWORK') ...`，绕过词表。
- 改法：改用 `useSubjects().labelOf(item.subject)` 取标签；`web/src/composables/useSubjects.ts:19-22` 的 `fallbackLabel` 只作「词表没拉到」的兜底，不得作为主路径。
- 判据：词表新增一项后，**待定区卡片徽标**跟着显示新 `label`，不再是原始 code。

### B89（回归）词表驱动自证
- 做法：管理员 `POST /api/admin/subjects/{code}/activate` 临时启用一个测试码（或直接改库），前端**手刷**后确认：建页下拉、改学科下拉、列表/徽标标签三处都出现该项；再 `disable` 掉确认消失。
- 判据：**不许出现**为了新学科而改代码/硬编码中文标签的提交。

### B90（收口）B84 / B86 / B87 真链路复跑
上一轮这三项都是「拦截式」结论，现已具备真链路条件，请重跑并贴证据：
- 贴题建页：Network 里 `POST /api/pages` 请求头**必须含 `Idempotency-Key`**，返回 201 且 `questionCount ≥ 1`；
- 「我的」页：只有**一次** `/api/me/stats`，六组数字非占位；
- 学科下拉：只有**一次** `/api/meta/subjects`，选项来自响应而非本地数组。

## 3. 后端待办

### A124（待裁决，我建议不做）
`card.origin=SUGGEST` 依赖 `CardSuggestionMemory`（进程内存、30 分钟、重启即失效）→ 重启后同一次推荐建卡会降级为 `MANUAL`。
- 我的建议：**不落表**（为一条来源标记加表+清理任务不值），契约已写明「属预期，不是缺陷」；若产品要做「推荐采纳率」统计，则必须落表，届时单开一版。
- 需所有者一句话裁决。

### A125（明确不做）
`short_answer` 遇到 `$` / `\$` / LaTeX 一律原样保存，**不要**做二次清洗或再抽取。

## 4. 环境纪律（新增，长期有效）

**验收前必须确认 8080 跑的是当前代码**，否则会得出「后端未落」的假结论：
1. `netstat -ano | Select-String ':8080'` 取 pid；
2. `Get-Process -Id <pid> | Select StartTime`，与 `demo/target/classes` 最新 `.class` / `demo/target/*.jar` 时间比较；
3. 进程启动时间**早于**最新构建 → 先 `kill → package → run`，再验收。

另：任何 `POST /api/pages` 探针（含脚本、curl、前端联调）**必须带 `Idempotency-Key`**（合法 UUID），否则稳定 400 `GLEAN-9001`。

## 5. 我的文档动作（本轮已落）

| 文件 | 改动 |
|---|---|
| `docs/api-spec.md` | 升 **v1.30**：§3.11 `origin` 增 `SUGGEST` 内存指纹与降级说明；§5.2 `subject` 增 A123 自动判定口径；§5.10 preview 增 A117 覆盖语义；删 §5.10 顶部「本组不含导入三端点」过时段落；§10 增 v1.30 行 |
| `docs/backend-guide.md` `:3` | 依赖契约版本 → `**api-spec v1.30（2026-11-28）**` |
| `docs/frontend-guide.md` `:3` | 依赖契约版本 → `**api-spec v1.30**（2026-11-28）` |
| `docs/refactor-consolidated-001.md` | 末尾追加「再更新（2026-11-28 22:20）」：学科接线不再单占一版，功能侧四目标完成 |
| `docs/agent-todos-027.md` | 本文件 |

## 6. 给两端的一句话

- **前端**：B88 是唯一必修缺陷（待定区徽标硬编码）；B89 用词表自证；B90 把上一轮「拦截式」的三项换成真链路证据，注意 `Idempotency-Key`。
- **后端**：A124 只需所有者一句话裁决；A125 不动代码；测试基线以 **22:14 批（74/0/11）** 为准，`target/surefire-reports` 里 16:14 的 `DebugGateProbe*` 是已删类的残留报告，不要当成本轮失败。
