# 后端 todos-004 实施记录（A26–A30）

- 日期：2026-11-21
- 范围：`docs/agent-todos-004.md` §4「后端下一批（A26–A30）」中与本对话相关的部分
- 前置文档（只追加不改）：`docs/backend-m2-round-002.md`、`docs/backend-m2-sediment-001.md`、`docs/backend-ai-round-001.md`
- 结论：**A26 / A27 / A28 已完成并验收；A29 在此更正（旧文档不动）；A30 仍挂着（等百炼账单）**

---

## 1. 本轮状态总表

| 编号 | 内容 | 状态 | 验收证据 |
|---|---|---|---|
| — | 「已完成的题目无法重复查看」bug | ✅ 已修（属后端） | `real-c1` 第 6 条、`m2-c1` 第 10/11 条 |
| **A26** | 纠错 3 端点：`split` / `skip` / `retry` | ✅ 完成 | `m2-c1` 第 5–8、21–23 条 |
| **A27** | 追问链 5 端点 | ✅ 完成 | `m2-c1` 第 12–17 条；`real-c1` 第 8–11 条（真上游） |
| **A28** | 可观测 3 端点：`export` / `trace` / `usage` | ✅ 完成 | `export-c1` 12/12；`m2-c1` 18–20 条 |
| **A29** | 文档笔误修正 | ✅ 在本文件更正 | 见 §5 |
| **A30** | 价目表按百炼账单校准 | ⛔ 阻塞 | 需免费额度用尽后的账单；阈值保持 100.00 |

回归：`mvnw test` 23/23、`smoke-m1` 85/85、`smoke-m1-edge` 27/27、`m2-big` 61/61、`m2-c1` 24/24、真上游 `real-c1` 11/11、`export-c1` 12/12。

---

## 2. bug 修复：已答题目无法回看（后端职责）

**归因**：前端拿到 `latestSessionId` 后调用的两个端点从未实现，导致「已完成的题目无法重复查看」。

| 端点 | 契约 | 实现 |
|---|---|---|
| `GET /api/sessions/{sessionId}/messages` | api-spec §5.5 | ✅ 分页包，`afterMessageId`/`page`/`size`（默认 1/50、上限 100、按 id 升序） |
| `GET /api/sessions/{sessionId}` | api-spec §5.5 | ✅ `{id,mode,title,questionId,lastActiveAt,archivedAt,messageCount}` |

- 越权：不存在 → `GLEAN-3001`（`details.sessionId`）；他人 → `GLEAN-1006`。
- 注意（与 mock 一致）：SOLVE 会话里只有 ASSISTANT 消息（求解请求体不落 USER 消息），前端不要假设一定有 USER 行。

新增文件：`demo/src/main/java/com/glean/domain/dto/MessageResponse.java`、`SessionResponse.java`、`demo/src/main/java/com/glean/service/SessionService.java`、`demo/src/main/java/com/glean/controller/SessionController.java`。

---

## 3. A26：`split` / `skip` / `retry`

| 端点 | 行为 |
|---|---|
| `POST /api/questions/{id}/split` | 2–10 段否则 `GLEAN-2009` + `details.reason`；原题软删、按原位置插入 `createSource=MANUAL_SPLIT` 新题；`page.question_count` 重算 |
| `POST /api/questions/{id}/skip` | 置 `skipped`；`running` → `GLEAN-3003`（`details.retryAfter`）；`done` → `GLEAN-3002`；已 `skipped` 幂等返回 |
| `POST /api/questions/{id}/retry` | 新建一条 `mode=SOLVE` 会话（旧会话保留可回看），题目置 `running`，返回 `{questionId, solveState:"running", sessionId}`；`running` → `GLEAN-3003` |

**实现要点（踩坑，值得记）**：`question` 上的 `ux_question_page_order (page_id, order_index) WHERE deleted_at IS NULL` 是普通唯一索引、不可延迟。给后续题「让位」时**不能**一条 `order_index = order_index + shift` 搞定 —— 语句执行中途会撞已有行（实测 `duplicate key value violates unique constraint "ux_question_page_order"`，对外表现为 500 `GLEAN-9002`）。修法分两步：先 `order_index = -(order_index + 1)` 搬到负数区（与正数互不冲突），再 `order_index = -order_index - 1 + shift` 归位。

`retry` 复用会话的入口在 `SolveService`：`POST /api/questions/{id}/solve` 现在**支持**请求体里的 `sessionId`（契约 §5.3 本来就有该字段），复用时不新建会话、只追加 ASSISTANT 消息。

---

## 4. A27：追问链 5 端点

| 端点 | 行为 |
|---|---|
| `GET /api/sessions` | 分页；`mode` / `questionId` 过滤；`lastActiveAt` 降序；每行带 `messageCount` |
| `POST /api/sessions` | `{mode,title}` → 201；`mode` 默认 `CHAT`，仅 `CHAT|SOLVE|FOLLOWUP`，非法 → `GLEAN-9001`（`details.fields.mode`） |
| `GET /api/sessions/{id}` | 详情 + `messageCount` |
| `GET /api/sessions/{id}/messages` | 见 §2 |
| `POST /api/sessions/{id}/messages` | **SSE**，事件与 §6 完全一致：`meta` → `status(retrieving)` → `status(solving)` → `delta*` → [`status(selfcheck)`] → `done`；指代不明时 `need_clarify` + `done` |

- `meta.intent`：会话带 `questionId` → `FOLLOWUP`；否则 `CHAT`（`questionId=null`、`done.jobId=null`）。
- `need_clarify`：模型以 `{"clarify":true,...}` 作答时不向前端发该 JSON 正文，改发 `need_clarify{question,options}`，消息 `status='clarify'`，随后 `done`（HTTP 仍 200）。
- 首字节前：空 `content` → `GLEAN-9001`；会话不存在 → `GLEAN-3001`；归档 → `GLEAN-3002`（`details.reason`）；并发求解中 → `GLEAN-3003`（`details.retryAfter=5`）。
- 流内错误：`GLEAN-3005/3006/3007`，随后正常关闭；`finally` 里做 `cleanupAfterDisconnect`（`streaming → failed`）。
- 真上游实测：SOLVE 会话内追问 `intent=FOLLOWUP`、91 帧 delta、394 字、`done.jobId=null`；新建 CHAT 会话首问走了澄清分支（`need_clarify`，0 帧 delta）——两条分支都通。

新增/改动：`demo/src/main/java/com/glean/ai/FollowupOrchestrator.java`、`service/FollowupService.java`、`service/SolvePersistence.java`（`beginFollowup` / `finishFollowup*` / `finishClarify` / `beginInSession` / `createSession`）、`service/SessionService.java`、`controller/SessionController.java`。

---

## 5. A28：可观测 3 端点

| 端点 | 响应 |
|---|---|
| `GET /api/usage/summary?from=&to=` | `{from,to,totalCalls,totalTokensIn,totalTokensOut,estimatedCostCny,byPurpose[{purpose,calls,costCny}]}`，默认近 7 天；非法日期 → `GLEAN-9001` |
| `GET /api/trace/messages/{messageId}` | `{messageId,model,tokensIn,tokensOut,latencyMs,sources[],quality}`；不存在 → `GLEAN-2006`；非本人 → `GLEAN-1006` |
| `GET /api/export?format=json\|md&subject=` | `application/json` / `text/markdown; charset=utf-8` + `Content-Disposition: attachment; filename="glean-export-<date>.<ext>"`；**不含原图、不含 embedding** |

- 真上游 `usage` 实测：3 次调用（SPLIT ¥0.0139 / SOLVE ¥0.0112 / FOLLOWUP ¥0.0009），合计 ¥0.0248。
- `export` 实测：json 含 `sediments[]` 与 `cards[]`；md 含标题与逐条沉淀小节；`format=xml` → `GLEAN-9001`；未登录 → `GLEAN-1001`。

新增：`service/ObservabilityService.java`、`service/ExportService.java`、`controller/ObservabilityController.java`。

### A29 更正（旧文档不改，在此说明）

`docs/backend-m2-round-002.md` §8-2 写的「`GET /api/reviews/sessions/{id}/records` 返回 `session.doneCount`」有误：**该 GET 端点不存在**，`/records` 只有 `POST`。正确读法是 `GET /api/reviews/sessions/{sessionId}`，其响应带 `records[]` 与 `doneCount/itemCount`。实现按契约，未新增端点。

### A30（仍挂着）

`glean.cost.price.*` 目前仍是 DeepSeek 官方价（deepseek-in 2.00 / out 8.00），而实际调用走百炼计费 → `cost_cny` 与百炼账单会偏离。等免费额度用尽拿到真实账单再校准；在那之前 `glean.cost.warn-threshold-cny-per-user-day` 保持 **100.00**，**不要调低**。

---

## 6. 与契约的偏差 / 需前端注意的取值

| 项 | 实现取值 | 说明 |
|---|---|---|
| `POST /api/questions/{id}/retry` 响应 | `{questionId, solveState, sessionId}` | 契约未逐字给响应体；todos-004 A26 定义语义为「建新 SOLVE 会话」 |
| `POST /api/questions/{id}/solve` 的 `sessionId` | **已支持复用**（M1 时忽略） | 复用时不新建会话，`meta.sessionId` 回该值 |
| `need_clarify` 后是否继续 | 发 `need_clarify` 再发 `done` | 与 api-spec §5.4 一致；HTTP 200 |
| `GET /api/usage/summary` 字段名 | `totalTokensIn/totalTokensOut/estimatedCostCny` | 前端按此三键读，别用 `tokensIn/costCny` |
| `GET /api/export` 内容 | 沉淀 + 卡片，**无原图、无 embedding** | 契约 §5.9 明确不导出原图 |
| `GET /api/reviews`（裸路径） | 404 `GLEAN-2006` | 契约只有 `/api/reviews/due|sessions|stats` 等具体路径 |
| 第 4 个 `TYPICAL` 卡片成员 | `GLEAN-4006`（不是 4002） | 契约 v1.8 已纠正，todos-003 的 4002 作废 |

---

## 7. 环境与运行（给联调同学）

- 真上游：`java -jar target\glean.jar --spring.profiles.active=local`（Key 由环境变量 `BAILIAN_API_KEY` 提供；`glean.ai.deepseek.base-url` 已指向百炼兼容模式）。
- 假上游（省钱、快，默认联调用）：先 `node demo/scripts/fake-upstream.mjs 8000`，再 `--spring.profiles.active=local,local-fake`。
- **两家 Key 不可互换（实测）**：DeepSeek Key 打百炼 → `401 Incorrect API key provided`；百炼 Key 打 `api.deepseek.com` → `401 Authentication Fails`。所以「让 DeepSeek 走百炼 Key」成立的前提是请求打到百炼端点（当前配置就是这样），而不是把 DeepSeek 的 Key 填到百炼配置里。
- 打包前先停掉占用 `target\glean.jar` 的实例，否则报 `Unable to rename 'glean.jar' to 'glean.jar.original'`；旧实例占用 8080 时用 `taskkill /PID <pid> /F`。
- 连续跑探针会撞「登录 5 次/分钟/IP」限流（表现为 `GLEAN-9004`，前端若只看 message 会误判成密码错），间隔 60 秒即可。

---

## 8. 未完成 / 下一批

1. **A30 价目校准**（阻塞：等账单）。
2. `GET /api/public/**` 的公共库种子仍为空（`public_question` 无数据）→ 前端公共库页只有骨架，需 D 段文档侧补种子（属文档/数据，不是我这轮范围）。
3. 本轮新增端点的**前端接入**属 B23–B27（另一对话），后端侧已就绪：`retry/skip` 不再 404。
