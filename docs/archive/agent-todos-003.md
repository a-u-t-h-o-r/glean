# Glean 待办 003（M2 第二批：沉淀链路之后）

> 版本 **v1.0（2026-11-21）**｜针对 `docs/agent-todos-002.md` 的 A/B/C 段做**增补与作废**，冲突时以本文为准（遵守"已生成文档只增不改"）。
> 依据：`docs/m2-real-upstream-frontend-impl-001.md`、`docs/backend-m2-v3-001.md`、`docs/backend-m2-sediment-001.md`、`docs/api-spec.md` **v1.7**。
> 用法：§3 整段贴给后端对话，§4 整段贴给前端对话。每条都自带验收判据，不需要再回来问。

---

## 0 已确认完成，不要再派发

| 项 | 证据 |
|---|---|
| A17 假上游隔离 | `application-local-fake.yml` 已建；`application.yml` 阈值 `5.00 → 100.00` |
| F1/F2/F3 公式与等待文案 | 四种定界符 5/5 PASS、`typecheck` exit 0、`check:copy` 0 命中 |
| V3 落表六张 + HNSW | `indexdef` 实测 `vector_cosine_ops WITH (m='16', ef_construction='64')` |
| 沉淀链路 8 端点 | `mvnw -B test` 23/23、真上游探针 28/28、`smoke-m1` 85/85、`smoke-m1-edge` 27/27 |
| 闸门规则写进契约 | api-spec **v1.7** §3 `gate_report` 行 + §5.5 示例 + changelog |

## 0.1 状态复核（2026-11-21 21:50，以代码为准）

**本文件 §3 的 A20–A24 已被后端做完**，别重复派发。证据（`demo/src/main/java/com/glean/controller/`）：

| 原待办 | 现状 | 证据 |
|---|---|---|
| A20 知识点自动挂载 | ✅ 已实现 | `SedimentPipeline.java:164` `matchKnowledgePoints(draft.knowledgePointNames(), subject)`，`:274` 定义；`:257` 写 `sediment.knowledgePointIds` |
| A22 复习 5 端点 | ✅ 已实现 | `ReviewController.java`：`/due`、`/sessions`(POST)、`/sessions/{id}/records`、`/sessions/{id}`、`/stats` |
| A23 库与卡片 10 端点 | ✅ 已实现 | `LibraryController`（`/tree`、`/knowledge-points/{id}`）+ `CardController`（列表/建/取/改/删/加引用/删引用/`suggest`） |
| A24 公共库 3 + `meta/enums` | ✅ 已实现 | `PublicController`（`/knowledge-points`、`/{id}`、`/questions/{id}`）→ `PublicService.java:63/74/89` 真查库；`MetaController.java:53` `/enums` |
| A21 `EMBED_BACKFILL` | 状态未知 | 未见实现线索，需后端确认 |

**契约 55 端点 vs 实现 44 端点，真正还缺的 11 个**（这就是后端下一批）：

| 簇 | 缺的端点 | 说明 |
|---|---|---|
| 追问链（5） | `POST /api/sessions`、`GET /api/sessions`、`POST /api/sessions/{id}/messages`、`GET /api/questions/{id}/sessions`（`GET /api/sessions/{id}` 与 `/{id}/messages` 已有） | M2 的 F2 追问、M4 局部求解 |
| 题目纠错（3） | `POST /api/questions/{id}/split`、`/skip`、`/retry` | 刷新恢复的「继续/跳过」依赖 retry/skip |
| 可观测（3） | `GET /api/export`、`GET /api/trace/messages/{id}`、`GET /api/usage/summary` | M15 追溯与成本可见 |

→ 后端下一批改为 **A26 追问链 5 端点 / A27 纠错 3 端点 / A28 可观测 3 端点**，优先级：A27（前端 F5 恢复要用）> A26 > A28。

## 1 三条已失效的口径（执行前先作废，别再照做）

| 编号 | 位置 | 原文大意 | 现在的真相 |
|---|---|---|---|
| C-12 | `agent-todos-002.md:59` | "jobs 恒 done、`sedimentId=null` 是 stub、前端不许当异常" | 已是**真异步任务**：`queued → running → done\|failed` |
| M1-§2-6 | `m1-integration-checklist.md` §2 第 6 项 | 轮询得 `result.sedimentId=null` 属正常 | 同上；`null` 现在只出现在 `failed` 或闸门未过 |
| 注释 | `web/src/api/jobs.ts:4` | 注释里引用 C-12 | 纯注释、不影响逻辑，但会误导 → **B16** |

## 2 契约现状（v1.7 相对 v1.6 只改三处）

1. `gate_report[].rule` 只有四个取值：**`confidence` / `solutionDepth` / `methodPresent` / `errorCauseEvidence`**；`result ∈ pass|fail`；`passed` = 四条全 `pass`。
2. §5.5 待定区示例里原来写的 **`symbolCheck` 是 PRD 概念，代码永不产生** → 示例已改 `confidence`。
3. `GET /api/jobs/{id}` 的 `result` 形状 `{sedimentId,status,gatePassed}` **没变**，只是从 stub 换真行。

## 3 后端下一批（A20–A25）

### A20 知识点自动挂载 ⭐ 最高优先

**问题**：P4 只回 `knowledgePointNames`（字符串数组），后端尚未用它去匹配 `knowledge_point` 表、也未写 `sediment.knowledge_point_ids`。
**后果**：个人库树、卡片按知识点聚合、知识点维度的复习全部只能显示"未挂载"；`GLEAN-6001`（引用已下架知识点）永远不触发。
**做法**：`SedimentPipeline` 在抽取成功后按 `knowledgePointNames` 与 `knowledge_point.name`（同 `subject`、`deleted_at is null`）做精确匹配 → 命中写 id 数组，未命中保留原名（供 M3 公共库回填时再挂）。
**验收**：抽一条数学沉淀，`GET /api/sediments/{id}` 的 `knowledgePointIds` 非空；`GET /api/library/tree` 对应节点计数 +1。
**不做也行，但别假装做了**：若判定留 M3，必须在交付说明写明"库树当前按 0 计数"。

### A21 `EMBED_BACKFILL` 回填任务

历史沉淀（M2 之前写入、`embedding is null`）永远不会被 `similar` 命中。
**做法**：`async_job.type='EMBED_BACKFILL'`（枚举已有），单次批量 ≤20 条（百炼硬上限，21 条报 `batch size is invalid`）。
**验收**：对 `embedding is null` 的沉淀跑一次后，`GET /api/sediments/{id}/similar` 不再恒空。

### A22 复习 5 端点（V4 表已就绪，只缺接口）

`GET /api/reviews/due`、`POST /api/reviews/sessions`、`POST /api/reviews/sessions/{id}/records`、`GET /api/reviews/sessions/{id}`、`GET /api/reviews/stats`。
**注意**：四档自评（0 陌生/1 听过/2 会做/3 熟练）必须回写 `mastery` 并重算 `dueAt`/`intervalDays`；`imageAvailable=false` 时不下发图片 URL。
**验收**：确认一条沉淀 → `due` 出现该项且 `dueAt` 为次日；提交自评后 `intervalDays` 与响应一致。

### A23 个人库/卡片 10 端点

`GET /api/library/tree`、`GET /api/knowledge-points/{id}`、卡片四件套（列表/详情/新建/改）+ 卡片引用增删 + `POST /api/cards/suggest`。
**硬约束**（PRD §6 铁律 2）：**卡片是视图不是新事实** —— 删卡不得删沉淀；`card_sediment` 只存引用。
**验收**：删卡后 `GET /api/sediments/{sedimentId}` 仍 200；第 4 个 `TYPICAL` → 409 `GLEAN-4002` 且带 `details.reason`。

### A24 公共库读 + `meta/enums`

`GET /api/public/knowledge-points`、`/api/public/knowledge-points/{id}`、`/api/public/questions`、`GET /api/meta/enums`。
`meta/enums` 要下发**语义化枚举**（`subject` / `mastery` / `sedimentStatus` 的中文标签），前端不再硬编码文案。
**验收**：`GET /api/meta/enums` 200 且键名与 api-spec §4 一致；停用 `knowledge_point` 后 `GET /api/sediments/{id}` 的 `knowledgePointIds` 保留原 id（不删沉淀）。

### A25 价目表按百炼现价校准（**等免费额度用尽再做**）

`application.yml:85-92` 现在 `deepseek-in/out = 2.00/8.00` 是 **DeepSeek 官方价**，实际走百炼计费；`vision-in/out = 3.00/9.00` 是 `qwen-vl-max` 的价，实际模型是 `qwen3-vl-plus`。
**判据**：拿实测的 `SPLIT 1414/1058 ¥0.0138`、`SOLVE 569/1166 ¥0.0105` 反推真实单价，与账单对账后再填。
**在额度期内**：`cost.warn-threshold-cny-per-user-day` 已经是 `100.00`，别再往下调，否则按旧价算的天天误报。

## 4 前端下一批（B16–B22）

> 前置：`web/.env.local` 的 `VITE_USE_MOCK=false`，Vite 代理打 8080。除 B16 外都依赖 §3 的端点，**先看后端哪条落了再动**。

| 编号 | 任务 | 依赖 | 验收判据 |
|---|---|---|---|
| **B16** | 改 `web/src/api/jobs.ts:4` 注释；补 `status='failed'` 分支 | 无（现在就能做） | 注入 `failed` 后展示「整理失败，可重试」，不再说"这是设计如此" |
| **B17** | `PendingView` 待定区（0KB） | A20 可选、其余已就绪 | 列表只含 `status=draft`；点开显示四条 `gateReport` 与 `reason`；确认后跳正式库 |
| **B18** | `LibraryView` + `KnowledgePointView` 个人库树 | **A20 + A23** | 节点计数正确；`sedimentCount=0` 节点仍可见、显示「陌生」 |
| **B19** | 卡片四页（`CardList/CardDetail/CardEdit`） | **A23** | 删卡后沉淀仍在；第 4 个 TYPICAL 展示 `details.reason` |
| **B20** | 复习三页（`ReviewHome/Session/Result`） | **A22** | 四档自评后 `dueAt` 变化；`imageAvailable=false` 不发图请求、题干仍可读 |
| **B21** | 公共库浏览（`KnowledgePointView` 的公共选项卡） | **A24** | 只读、无编辑按钮；引用已下架 → 「未挂载」灰态、不弹红错 |
| **B22** | 沉淀详情页加「相似沉淀」区块 | A21 | 无向量时整块隐藏，不显示空框 |

## 5 C 段口径 16–19（新增，冲突时覆盖 002 的 C-12）

- **C-16** `GET /api/jobs/{id}` 是**真任务**：`queued|running|done|failed`，轮询 1s、90s 上限（`web/src/api/jobs.ts:35-55` 现有实现正确，不要改）。
- **C-17** `result.sedimentId = null` 现在只有两种含义：`failed`、或闸门未过但抽取成功（后者仍会给 id，故实际只剩 `failed`）。**展示「整理失败，可重试」，不许静默吞掉**。
- **C-18** `gateReport[].rule` 只有四值，前端如需中文标签用 `src/utils/copy.ts` 映射，**不许自造规则名**（`symbolCheck` 已作废）。
- **C-19** 单题成本随沉淀链路上升：`SPLIT ¥0.0138 + SOLVE ¥0.0105 + SEDIMENT + EMBED` ≈ **¥0.03–0.05/题**（原估 ¥0.04–0.08 仍成立）。别在 UI 上写死金额。

## 6 我方（文档侧）待办

| 编号 | 内容 |
|---|---|
| D1 | `backend-guide.md` §6.5：触发器函数 `trg_touch()` → 实际 `set_updated_at()`；HNSW 位置 V4 → **V3**（实现已按交接单提前） |
| D2 | `m1-integration-checklist.md` §2 第 6 项标注失效 |
| D3 | 下次升契约时确认 `docs/api-spec.md` §3 `gate_report` 的四个 `rule` 已成唯一权威表述 |

## 7 风险

| 风险 | 影响 | 缓解 |
|---|---|---|
| A20 不做 | 库树/卡片/知识点复习三块全是空壳 | 要么做，要么在交付说明显式写明"M3 前按 0 计数" |
| 单价未校准 | `cost_cny` 与账单偏离 | 额度期内只看趋势不看金额；额度用尽立刻做 A25 |
| 真上游慢流 20–30s | 用户以为卡死 | 已由 F3 文案兜住；B 段新页面沿用同一套等待文案 |
| 前端一次开太多页面 | 每页都半成品 | 按 B16→B17→B20 顺序，一页做完再下一张 |

## 8 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-11-21 | 首版。作废 3 条失效口径，新增 A20–A25 / B16–B22 / C-16–C-19，记录契约 v1.7 |
