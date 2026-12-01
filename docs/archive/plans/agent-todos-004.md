# agent-todos-004：三方交付核实与下一批待办

> 版本：v1.0（2026-11-21）
> 针对：`docs/agent-todos-003.md`（本文**追加并纠正**，不改写原文；两者冲突时以本文为准）
> 依据：`docs/backend-m2-round-002.md`、`docs/frontend-todos-003-impl-001.md`、`docs/frontend-todos-003-impl-002.md`，以及我对 `demo/src` 与 `web/src` 的逐条核实
> 契约：`docs/api-spec.md` **v1.8**

---

## 0. 我上一版写错的地方（先认错）

| # | 我写的 | 事实 | 处置 |
|---|---|---|---|
| 1 | todos-003 A23：「加第 4 个 `TYPICAL` → 409 `GLEAN-4002`」 | 契约 `api-spec:333`/`:873`/`:1230` 都是 **`GLEAN-4006`**（`4002` 是「沉淀状态不允许该操作」） | **以契约为准，后端实现正确**。后端在 round-002 §6 主动标出这处冲突，做得对 |
| 2 | todos-003 §3 把 A20/A22/A23/A24 列为待办 | 四条早已实现（证据见 todos-003 §0.1 与本文件 §2） | 已在 todos-003 §0.1 补状态复核 |
| 3 | 我暗示「题级 crop 应生成新题」（转述前端疑问时未纠正） | 题级 `POST /api/questions/{id}/crop` 的语义是**替换该题裁切图**，不新增题 | 已写入契约 v1.8 明示，见 §1 |

---

## 1. 契约 v1.8 已落地的四处澄清

| 契约位置 | 澄清内容 |
|---|---|
| §5.2 `POST /api/questions/{questionId}/crop` | **不新增题目**：返回同一 `id`，只替换裁切图与（可选）题面，`questionCount` 不变。要「多出一道题」用 `POST /api/pages/{pageId}/crop`（空页补题）或 `split` |
| `GLEAN-2009`（§5.2 + §7.2） | 语义扩展为「参数非法 **或** 框选区域无法识别」，后者 `details.reason` 给可操作提示（如「无法识别框选区域，请手动输入题面」），前端带 `stemMd` 重发即可绕过 |
| §5.9 `GET /api/meta/enums` | 允许额外返回 `labels` 对象（枚举键 → 中文标签），前端可选使用；缺失时回退本地映射 |
| §5.8 公共库 | **无 tree 端点**，只有分页平铺列表（`items[]` 含 `parentId`）。前端取全量（`size` 上限 100）后客户端组树；超 100 点再新增端点（须升版本号） |

两份手册的「依赖契约版本」行已同步到 **v1.8**。

---

## 2. 三方完成度总账（我核过的，不是转述）

| 侧 | 已完成 | 证据 |
|---|---|---|
| 后端 | **新增 21 个端点**（会话回看 2 修 bug + 复习 5 + 个人库 2 + 卡片 8 + 公共库 3 + meta 1）；A20 知识点挂载、A21 向量回填、A22/A23/A24 全落 | `mvnw -B test` 23/23、`smoke-m1` 85/85、`smoke-m1-edge` 27/27、综合探针 61/61 |
| 前端 | **B16–B22 全部完成**（含自纠：B21 一度误记为阻塞，是我给的路径不存在，已自查更正） | `typecheck`/`check:copy`/`build` 全 0，UI 走查 10/10 + 5/5，截图 9 张 |
| 公共库 | **仍为空**：`knowledge_point` 2 行、`public_question` 0 行，且这 2 行是**本地手工插入的验证数据，不是迁移脚本内容** | round-002 §7-2 |

> 一句提醒：那 2 行 `MATH.LIMIT` / `MATH.LIMIT.LHOSPITAL` 是手插的，**不能当种子**。真正的种子走 `docs/public-library-spec.md` 的 V5 流程。

---

## 3. 仍然欠着的 11 个端点（契约 55 − 实现 44）

| 簇 | 缺的端点 | 现在谁在等它 |
|---|---|---|
| **题目纠错 3** | `POST /api/questions/{id}/split`、`/skip`、`/retry` | **前端已经在调**（`web/src/api/questions.ts:32` skip、`:41` retry）→ 现在点「开始解答」重答会 404 |
| **追问链 5** | `POST /api/sessions`、`GET /api/sessions`、`POST /api/sessions/{id}/messages`、`GET /api/questions/{id}/sessions`、`GET /api/questions` | PRD S2 追问、M4 局部求解整条路（前端尚无页面） |
| **可观测 3** | `GET /api/export`、`GET /api/trace/messages/{id}`、`GET /api/usage/summary` | M15「来源可查 / 成本可见」，前端验收清单里已写 |

---

## 4. 后端下一批（A26–A30）

| 编号 | 内容 | 为什么排这个位置 |
|---|---|---|
| **A26**（最高） | 纠错 3 端点：`split` / `skip` / `retry` | 前端**已经调用**这两个端点（`:32`/`:41`），当前 404 是用户可见的坏路径。`retry` 语义：`done` 题重新开一条 `mode='SOLVE'` 会话（旧会话保留可回看） |
| **A27** | 追问链 5 端点 | 补齐 PRD §2.2-S2 与 §4-M4；`POST /api/sessions/{id}/messages` 必须复用现有 SSE 事件与 `need_clarify` 语义 |
| **A28** | 可观测 3 端点 | `usage/summary` 直接读 `llm_call_log` 聚合；`export` 出 json/md 且**不含原图** |
| **A29** | 文档笔误修正 | `backend-m2-round-002.md` §8-2 写「`GET /api/reviews/sessions/{id}/records` 返回 `session.doneCount`」——**该 GET 端点不存在**（只有 `POST .../records`），实际是 `GET /api/reviews/sessions/{id}` 的响应带 records 与计数 |
| **A30** | A25 价目表校准（仍挂着） | 等免费额度用尽拿百炼账单；在那之前阈值 100.00 不要调低 |

---

## 5. 前端下一批（B23–B27）

| 编号 | 内容 | 说明 |
|---|---|---|
| **B23** | 按契约 v1.8 改两处文案/逻辑 | ① 题级 crop 现在语义明确（替换该题图片），把「这个框没生成新题」改成「已更新这道题的图片」；② `meta/enums` 的 `labels` 可选使用，缺失回退本地 `RULE_LABEL` |
| **B24** | 真实数据路径走查（上一版只验了空态） | 卡片加满 4 个 `TYPICAL`、真实沉淀到期进复习、公共题入库后 `GLEAN-6001` 灰态——这三条**只有真实数据才能验** |
| **B25** | 等 A26 落地后接 retry/skip | 端点通了再补「继续 / 跳过」按钮的真实链路；在那之前点重答会 404，属已知阻塞 |
| **B26** | 包体优化（M3 前） | `MarkdownView` chunk 1.35MB / gzip 440kB，katex + hljs 全量。M2 接受，M3 前做按需引入 |
| **B27** | 公共库组树（可选） | 契约无 tree 端点，如需树形：一次 `size=100` 取全量，按 `parentId` 客户端组装 |

---

## 6. 公共库对话（独立开工包）

现成材料：`docs/public-library-spec.md` §9 的开场提示。首批 **B1 = 20 点 / 40 题（数学）**，四件交付物：2 份 CSV + `V5__seed_public.sql` + `verify.md` + `README.md`。

**我提醒过的两条硬规矩**（对方最容易踩）：
1. `public_question` 只能挂 **level 3** 的知识点；挂到章/节直接返工。
2. `(knowledge_point_id, md5(stem_md))` 唯一索引目前**不存在**——不要自建索引，改用 `WHERE NOT EXISTS`，并写进 `docs/public-questions-001.md`，由后端决定是否加 V6。

---

## 7. 已知缺口与风险

| 风险 | 影响 | 兜底 |
|---|---|---|
| `VectorRoundTripTest` 因无 Key 跳过 1 条 | 向量往返只验了类型，未验真实 embedding | 切真 Key 后单独补跑一次 |
| 公共库为空 | 个人库树、公共库列表、`similar` 在真实数据下都是空结构 | 按 §6 入库后再走 B24 |
| 前端调了未实现的端点（retry/skip） | 重答 404 | A26 优先做 |
| 价目表仍用 DeepSeek 官方价 | `cost_cny` 与百炼账单偏离 | 阈值先 100.00；A30 再校准 |

---

## 8. 变更记录

| 版本 | 日期 | 内容 |
|---|---|---|
| v1.0 | 2026-11-21 | 首版：纠正 todos-003 的 `4002→4006`；记录契约 v1.8 四处澄清；三方完成度总账；欠账 11 端点分簇；A26–A30 / B23–B27 编号 |
