# Glean 接口契约文档（api-spec）

> 版本：**v1.41**（2026-12-03，收尾冻结版：68 端点 / 22 表 / 42 错误码，冻结声明见 §8 末尾；v1.41 只补两条答案一致性的归一口径，不新增端点/表/错误码）
> 状态：**契约源（Single Source of Truth）**
> 适用：`docs/backend-guide.md` 与 `docs/frontend-guide.md` 都必须以本文档为准。

---

## 0. 必读摘要（先读这 30 行）

1. 本文档定义 **22 张表、68 个端点、6 个 SSE 事件（另有 1 条心跳注释）、42 个错误码**。
2. 两类角色：**注册用户**（`Authorization: Bearer`）、**管理员**（同上 + `role=ADMIN`，仅可访问 `/api/admin/**`）。**匿名只可访问 `/api/auth/*` 与健康检查**——2026-11-28 取消「未登录访客」；**v1.26 起 `/api/public/**` 已收紧为仅管理员可读**（见 §5.8 与铁律 6）。
3. 三种任务态：**解题态**（发题→拆题→逐题求解）、**维护态**（待定区→确认/修正→归档）、**复习态**（清单→会话→回写掌握度）。
4. 一页多题是**一等公民**：`POST /api/pages` 返回 `questions[]`，前端按 `orderIndex` 串行逐题调 SSE。
5. 沉淀抽取是**异步**的：SSE `done` 事件带 `jobId`，前端轮询 `GET /api/jobs/{jobId}`。
6. 所有列表分页**从 1 开始**（`page=1`），响应统一 `{items, page, size, total, hasNext}`。
7. 所有错误统一 `{code, message, details, traceId}`，并在响应头回 `X-Trace-Id`。
8. SSE 用 `POST` + `fetch` + `ReadableStream`（**不用 EventSource**），事件名与键名逐字固定。
9. 图片二进制必须鉴权：前端 `fetch` 拿 blob 转 `objectURL`，后端 `GET /api/files/{kind}/{id}`。
10. 任何写接口要么幂等、要么可安全重试；批量解题由**前端**驱动串行，后端不维护跨请求队列。

### 十条铁律（两端都不得违反）

| # | 铁律 |
|---|---|
| 1 | 字段名、枚举值、错误码、SSE 事件名**以本文档为准**，两端不得自创、不得改名、不得新增枚举分支。 |
| 2 | 业务规则以 `PRD-产品功能蓝图.md` 为准，本文档只做**接口映射**，不重写业务规则。 |
| 3 | 一条沉淀只属于一个用户；任何接口不得跨用户返回数据，越权一律 `GLEAN-1006`。 |
| 4 | 卡片是**视图**不是新事实：卡片不复制沉淀正文，只引用 `sedimentId`。 |
| 5 | 公共库对象**只读**；个人对象不得写入公共表（`knowledge_point` / `public_question` 无写端点）。 |
| 6 | 匿名只能访问 `/api/auth/*` 与 `/actuator/health`，其余一律 `GLEAN-1001`；**公共库 `/api/public/**` 仅管理员可读**（PRD v1.1 决议；v1.26 已收紧——匿名 `401 GLEAN-1001`、普通用户 `403 GLEAN-1006`）。 |
| 7 | 所有错误响应必须带统一错误包与 `X-Trace-Id`，禁止裸 500 文本。 |
| 8 | SSE 事件名与载荷键名逐字固定，**只追加不修改**（演进见 §10）。 |
| 9 | 分页一律 1-based；列表一律返回 `{items,page,size,total,hasNext}`。 |
| 10 | 任何写接口必须幂等或可安全重试（见 §2.6）；禁止依赖「用户只会点一次」。 |

---

## 1. 适用范围与权威关系

| 层 | 权威来源 | 说明 |
|---|---|---|
| 业务规则、角色、场景、降级策略、数据对象语义 | `PRD-产品功能蓝图.md` | 本文档只引用章节号（如「PRD §4-M6」），不复述规则 |
| 字段名、类型、枚举、错误码、SSE 事件 | **本文档** | 两端代码必须与之逐字一致 |
| 框架与实现细节 | `docs/backend-guide.md` / `docs/frontend-guide.md` | 冲突时以本文档为契约 |

**冲突处理**：实现方若认为契约有误，**不得自行修改**，应在交付说明中标注 `CONTRACT-ISSUE: <端点/字段> <理由>`，由契约维护者统一修订并升版本号。

---

## 2. 通用约定

### 2.1 传输与编码
- 协议：HTTP/1.1（SSE 亦用 HTTP/1.1，不强制 HTTP/2）。
- Base path：`/api`。
- 请求/响应体：`application/json; charset=utf-8`；上传接口用 `multipart/form-data`。
- 时间：ISO-8601 / RFC 3339 **带偏移**，例 `2026-11-09T14:20:00+08:00`；日期时间一律含秒，不含毫秒。**偏移可以是 `Z`（UTC）或 `+08:00` 等任意合法偏移，两种均为合法输出**；两端一律用日期库解析（`new Date()` / `OffsetDateTime`），**不得用字符串全等比较时间**。
- ID：服务端自增 `BIGINT`，JSON 中为 `number`（Node/浏览器安全整数内）。
- 金额：`number`，单位元，两位小数（如 `0.04`）。

### 2.2 请求头

| 头 | 必填 | 说明 |
|---|---|---|
| `Authorization: Bearer <accessToken>` | 除公开端点外必填 | access token 有效期 2h |
| `Content-Type` | 有 body 时必填 | `application/json` 或 `multipart/form-data` |
| `Idempotency-Key` | `POST /api/pages` **必填** | UUID；30 分钟内重复提交返回首次结果（顶层 `replayed: true`）。缺失或非合法 UUID → `GLEAN-9001` + `details.fields["Idempotency-Key"]` |
| `X-Request-Id` | 可选 | 前端传入则后端回显到 `traceId`，便于串联日志 |

### 2.3 响应头

| 头 | 说明 |
|---|---|
| `X-Trace-Id` | 每次响应都有；等于 `X-Request-Id` 或服务端生成的 UUID |
| `X-RateLimit-Remaining` | 有限流端点返回剩余次数 |

### 2.4 错误包

```json
{
  "code": "GLEAN-2004",
  "message": "未能自动拆分题目，请手动框选",
  "details": { "pageId": 12, "suggest": "manual_crop" },
  "traceId": "8f3c1e2a-..."
}
```

- `code`：字符串，格式 `GLEAN-<4 位数字>`，见 §7 全表。
- `message`：**可直接展示给用户**的中文短句（前端默认直接显示，不做二次映射）。
- `details`：可为 `null`；键名由各错误码约定。
- `traceId`：与响应头一致。

### 2.5 分页

请求：`?page=1&size=20`（`page` 从 **1** 开始，`size` 默认 20、上限 100）。

响应：

```json
{ "items": [], "page": 1, "size": 20, "total": 0, "hasNext": false }
```

### 2.6 幂等与重试

| 端点类别 | 策略 |
|---|---|
| `POST /api/pages` | 客户端带 `Idempotency-Key`（建页时**必带**）。同 key 在 **30 分钟内**重复请求 → 返回首次响应体（HTTP 状态不变，仍 `201`）+ **顶层** `replayed: true`；**超过 30 分钟**同 key 再来 → 视为新请求（删掉该 key 的旧记录后正常创建，不出现 `replayed`），不得报 `GLEAN-2007`。`replayed` 是**顶层字段**，`details` 只出现在错误包里。表内记录保留 30 天仅是清理策略，不参与判定。**重放时前端必须复用响应里的 `pageId`，不得新建页面** |
| 其他 `POST` 创建类 | 客户端可安全重试；服务端用业务唯一键去重（如 `sediment.question_id + user_id`） |
| `PATCH` / `DELETE` | 天然幂等 |
| SSE 求解 | **不可重试**：重连不恢复流；前端依 `question.solveState` 决定「继续/重发」 |

### 2.7 鉴权与令牌

| 令牌 | 有效期 | 传递 | 失效 |
|---|---|---|---|
| accessToken | 2h | `Authorization: Bearer` | 过期返回 `GLEAN-1002` |
| refreshToken | 14d | `POST /api/auth/refresh` body | 一次性轮换；失效返回 `GLEAN-1005` |

**前端处理规则（后端不得假设）**：
- 收到 `GLEAN-1002` → 用 refreshToken 换新 access **一次**并重放原请求；若 refresh 也失败 → 清本地态跳登录。
- 收到 `GLEAN-1005` → 直接跳登录，不重试。
- 并发请求同时 1002 时，前端必须**合并为一次刷新**（单飞），其余请求排队等待。

### 2.8 限流

| 端点 | 限制 | 超限码 |
|---|---|---|
| `POST /api/auth/login` | 5 次/分钟/IP | `GLEAN-9004` |
| `POST /api/pages` | 10 次/分钟/用户 | `GLEAN-9004` |
| 任意 SSE 求解 | 并发 1/用户（第二个直接拒绝） | `GLEAN-3003` |
| 其他 | 120 次/分钟/用户 | `GLEAN-9004` |

### 2.9 版本与演进
- 路径版本：当前 v1 = `/api`（不写 `/v1`）；破坏性变更时才引入 `/api/v2`。
- SSE 演进：**只允许追加新事件类型与新键**，不得删除或改名既有事件/键。
- 本文档每次修订必须更新 §10 变更记录，并同步修改 B/C 两份说明书的「依赖契约版本」行。

---

## 3. 数据字典（22 张表）

> 命名：表名 `snake_case` 单数；JSON 中字段名 `camelCase`（如 `solveState`）。下文「字段」列给 **DB 列名 / JSON 键名** 对照。
> 所有表默认含 `created_at timestamptz not null default now()`；含 `updated_at` 的表由触发器维护。
> 软删除：`deleted_at timestamptz null`，查询默认过滤。

### 3.1 `app_user` — 用户

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `id` `id` | bigint PK | ✓ | 自增 |
| `username` `username` | varchar(50) unique | ✓ | 登录名，大小写不敏感（建 `lower(username)` 唯一索引） |
| `password_hash` — | varchar(100) | ✓ | bcrypt，**永不出现在响应中** |
| `display_name` `displayName` | varchar(50) | ✓ | 默认取 username |
| `profile` `profile` | jsonb | | 轻画像：`{subject: "MATH", target: "期末", level: "中等", skippable: true}`，字段可空 |
| `profile_completed` `profileCompleted` | boolean | ✓ | 是否完成 3–5 问（可跳过，跳过记 false） |
| `role` `role` | varchar(16) | ✓ | `USER` \| `ADMIN`，默认 `USER`（v1.26）。**角色读库**：改角色即时生效，不需要重新签发 token |
| `created_at` `createdAt` | timestamptz | ✓ | |
| `updated_at` `updatedAt` | timestamptz | ✓ | |

> **无匿名写路径**：`app_user` 只存两类账号——注册用户与管理员（2026-11-28 取消「未登录访客」，故没有 guest 行、也没有"看完不留痕"的路径）。

### 3.2 `refresh_token` — 刷新令牌

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `id` `id` | bigint PK | ✓ | |
| `user_id` `userId` | bigint FK→app_user | ✓ | |
| `token_hash` — | varchar(64) | ✓ | SHA-256，明文不落库 |
| `expires_at` `expiresAt` | timestamptz | ✓ | 签发 +14d |
| `revoked_at` `revokedAt` | timestamptz | | 登出/轮换时置位 |
| `rotated_from` `rotatedFrom` | bigint | | 上一次的 id，用于盗用检测 |
| `created_at` `createdAt` | timestamptz | ✓ | |

### 3.3 `page` — 上传的一页（可含多题）

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `id` `id` | bigint PK | ✓ | |
| `user_id` `userId` | bigint FK | ✓ | 归属 |
| `status` `status` | varchar(20) | ✓ | `parsed` \| `needs_review` |
| `source` `source` | varchar(20) | ✓ | `PASTE` \| `UPLOAD` \| `CAPTURE`（`PASTE` 自 v1.29 起**可以是纯文本建页、无配图**） |
| `image_path` `imagePath` | varchar(300) | | 落盘相对路径，**不下发给前端**；**文本建页（v1.29，`source=PASTE` 且无图）时为空** |
| `image_width` / `image_height` `imageWidth`/`imageHeight` | int | | 像素 |
| `image_bytes` `imageBytes` | int | | 字节数 |
| `question_count` `questionCount` | int | ✓ | 默认 0 |
| `ocr_text` `ocrText` | text | | 识图原始文本（调试用，不下发） |
| `detect_note` `detectNote` | text | | 拆题失败原因/低置信说明 |
| `created_at` `createdAt` | timestamptz | ✓ | |
| `deleted_at` `deletedAt` | timestamptz | | 软删除；**原图 10 天后物理删除**（PRD §4-M14） |

### 3.4 `question` — 题目（一页中的第 N 题）

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `id` `id` | bigint PK | ✓ | |
| `page_id` `pageId` | bigint FK→page | ✓ | |
| `user_id` `userId` | bigint FK | ✓ | 冗余，便于权限过滤 |
| `order_index` `orderIndex` | int | ✓ | 从 0 开始，页内唯一（`(page_id, order_index)` 唯一） |
| `subject` `subject` | varchar(20) | ✓ | `MATH` \| `NETWORK` |
| `stem_md` `stemMd` | text | ✓ | 题面 Markdown，公式用 `$...$` / `$$...$$` |
| `stem_blocks` `stemBlocks` | jsonb | | 结构块（可空）：`[{type:"text"\|"formula"\|"table"\|"image", ...}]` |
| `short_answer` `shortAnswer` | varchar(200) | | **v1.29 新增**：短答，供卡片/复习正面展示；`solveState=done` 时由服务端从 `final_answer` 抽取首句（**抽不出即 `null`，不猜、不再调模型**；**v1.38：`final_answer` 本身畸形时同样置 `null`**——`$` 未闭合、整段只剩转义符、没有可读内容都算畸形，宁可空着也不落垃圾给卡片/复习展示）；前端**不得**自行截断正文伪造。**v1.40 按题型抽取**：`solveState=done` 时按题面题型取值——**选择**（题面有 ≥2 行 `A.`/`A、`/`(A)` 选项行）→ **只写字母**，升序去重、逗号统一为 `、`（如 `A、C`），字母优先取自答案「选 X / 答案 X」，取不到则用选项原文与答案**整段相等**反查（不做包含匹配）；**填空**（题面含 `____`/`（ ）`/`\underline{}`）→ 取答案段最后一个 `=` 右侧内容，保留 `$...$`；**计算/证明/其它** → 答案段首句（>200 字且含 `=` 时取等号右侧），≤200 字；一律**抽不出即 `null`**（不猜、不截断正文、不调模型）。**历史行不回填**：本规则只作用于新产生的行，库内按旧口径落下的首句保持不变 |
| `split_confidence` `splitConfidence` | numeric(3,2) | | **只读**（v1.23）：识图阶段该题的模型自评置信度 0~1 两位小数；`null` = 未提供。用于前端提示「识别可能有误」与人工优先核对，**不参与任何自动判定** |
| `split_bbox` `splitBbox` | jsonb | | **只读**（v1.23）：识图阶段该题在原图上的相对位置 `{x,y,w,h}`（0~1 比例，x/y 为左上角）；`null` = 未提供。可用于框选对话框的初始区域。**必须已被裁剪到 `0~1`**（v1.36）：实现若拿到 `y+h>1` 越界值须 clamp，前端不得收到越界坐标 |
| `solve_state` `solveState` | varchar(20) | ✓ | `pending`\|`running`\|`done`\|`skipped`\|`failed`\|`invalid`（v1.16 新增：题面经复核确认不足，本题作废、不生成沉淀） |
| `error_message` `errorMessage` | text | | 失败原因（可展示） |
| `merged_from` `mergedFrom` | jsonb | | 若由合并产生：`[原 id...]` |
| `create_source` `createSource` | varchar(20) | ✓ | `AUTO_SPLIT` \| `MANUAL_CROP` \| `MANUAL_SPLIT` |
| `deleted_at` `deletedAt` | timestamptz | | 软删除 |
| `created_at` `createdAt` | timestamptz | ✓ | |

### 3.5 `session` — 问答会话

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `id` `id` | bigint PK | ✓ | |
| `user_id` `userId` | bigint FK | ✓ | |
| `question_id` `questionId` | bigint FK→question NULL | | 解题会话绑定题目；闲聊为空 |
| `mode` `mode` | varchar(20) | ✓ | `SOLVE` \| `FOLLOWUP` \| `CHAT` |
| `title` `title` | varchar(120) | | 默认取首条消息前 40 字 |
| `last_active_at` `lastActiveAt` | timestamptz | ✓ | |
| `archived_at` `archivedAt` | timestamptz | | |
| `created_at` `createdAt` | timestamptz | ✓ | |

### 3.6 `message` — 会话消息（含追问链）

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `id` `id` | bigint PK | ✓ | |
| ` session_id ` sessionId | bigint FK | ✓ | |
| ` page_id ` pageId | bigint FK→page NULL | | 该条消息挂的拆题页（**v1.32 新增**）；只有显式挂了 pageId 的消息有值，其余为 
ull |
| `parent_message_id` `parentMessageId` | bigint NULL | | 追问链指针；顶层为 null |
| `role` `role` | varchar(12) | ✓ | `USER` \| `ASSISTANT` \| `SYSTEM` |
| `content_md` `contentMd` | text | ✓ | 流式结束后写全量；流式中为已产出部分 |
| `anchors` `anchors` | jsonb | | 追问定位：`{questionId, stepNo, quote}` |
| `quality` `quality` | jsonb | | 自检结果，**可扩展对象**（前端不得断言键集，只渲染认识的键）：三重自检四项 `{symbolCheck, optionCheck, multiSolveConsistent, passed}` **当前恒为 `null`**（M1 起占位，PRD §3.4 的正确性层尚未实现）；`solvability`（v1.15 新增、**可选**）= `{trigger, solvable, reason, triedApproaches[], answer}`，仅在触发定向复核时出现；其中 `answer`（v1.24 新增）是**盲复核**独立求解得到的答案摘要（复核者看不到原解答），用于人工比对「解答结论 vs 复核结论」，前端只展示不解析。**注意**：这里的 `optionCheck` 指三重自检的「选项回代」，与闸门规则 `answerUniqueness`（v1.19 时曾叫 `optionCheck`，v1.20 改名）**是两个东西**，不要混用 |
| `refs` `refs` | jsonb | | 引用来源（PRD §4-M15）：`[{type, id, title, used}]`；`type` ∈ `publicQuestion` \| `knowledgePoint` \| `sediment` \| **`method`**（v1.17 补，指公共库题目的方法层摘要）；`title` 为可展示短名（`method` 用知识点 `code`）；`used` 表示是否被正文实际引用 |
| `tokens_in` / `tokens_out` `tokensIn`/`tokensOut` | int | | 用量 |
| `model` `model` | varchar(60) | | 如 `deepseek-chat` |
| `status` `status` | varchar(16) | ✓ | `streaming` \| `done` \| `failed` \| `clarify` |
| `created_at` `createdAt` | timestamptz | ✓ | |

> 追问链 = 沿 `parent_message_id` 回溯；**不建独立表**，`anchors.stepNo` 表示「第 N 题第 M 步」。

### 3.7 `sediment` — 沉淀记录（个人资产核心）

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `id` `id` | bigint PK | ✓ | |
| `user_id` `userId` | bigint FK | ✓ | |
| `question_id` `questionId` | bigint FK NULL | | 来源题目（一题一条） |
| `session_id` / `message_id` `sessionId`/`messageId` | bigint NULL | | 来源会话/消息 |
| `subject` `subject` | varchar(20) | ✓ | `MATH` \| `NETWORK` |
| `stem_md` `stemMd` | text | ✓ | 题面（快照，题干后续不随题目改动而变） |
| `solution_md` `solutionMd` | text | ✓ | 解答步骤 |
| `final_answer` `finalAnswer` | text | | 最终答案。**格式纪律（v1.22）**：**选择题**必须是 `选 X：<该选项原文逐字抄写>`（例 `选 B：$M = b, m = c$`），**非选择题不受限**；闸门规则 `answerOptionConsistency` 依赖此格式做逐字比对，前端按原样渲染、不得解析或改写该字段 |
| `method_md` `methodMd` | text | | 方法/套路 |
| `pitfalls_md` `pitfallsMd` | text | | 易错点 |
| `error_cause_md` `errorCauseMd` | text | | 错因描述（可为空） |
| `error_cause_source` `errorCauseSource` | varchar(20) | | `SYSTEM_GUESS` \| `USER_EDIT`；默认 `SYSTEM_GUESS` |
| `knowledge_point_ids` `knowledgePointIds` | jsonb | | 引用公共点 id 数组（PRD §3.5：**只引用标识**） |
| `knowledge_point_names` `—` | jsonb | | P4 返回的**原始知识点名**（未归一、未去重），仅用于匹配规则变更后重算 `knowledge_point_ids`；**不下发到任何响应**；历史行为 `NULL`（无法反推，v1.12 新增） |
| `status` `status` | varchar(16) | ✓ | `draft` \| `pending` \| `confirmed` |
| `confidence` `confidence` | numeric(3,2) | | 0.00–1.00，闸门给出 |
| `gate_report` `gateReport` | jsonb | | 闸门明细：`{rule, result, reason}` 数组；**`rule` 有十个取值（v1.23 起八值，v1.38 增两值）**：`confidence` \| `solutionDepth` \| `methodPresent` \| `errorCauseEvidence` \| `solvability` \| `answerUniqueness` \| `answerOptionConsistency` \| `noSolutionClaim` \| **`finalAnswerWellFormed`** \| **`answerBodyConsistency`**（前四者常驻，其余六个**可选**，条件不成立时整条不出现）。**v1.38 新增两条都是确定性检查、零模型成本**：`finalAnswerWellFormed=fail` 表示 `final_answer` 畸形（`$` 未闭合、只剩转义符、去空白后为空）；`answerBodyConsistency=fail` 表示 `final_answer` 与 `solution_md` 末尾「最终答案」段可读文本不一致（归一化后比对，畸形段先由前一条拦下）。实测背景：一次真实解答正文算出 `3`、最终答案段写成 `极限值为 \$。`、`final_answer` 落成 `1`，四条常驻闸门全绿。**过渡说明（v1.38 → v1.39 已完成）**：v1.38 曾刻意不动 `/enums` 的 `gateRule`（保持八值），以免 A130 的契约驱动用例 `EnumContractTest` 立刻变红；A135（v1.39）已把 `/enums` 与测试里「十个取值」的解析一起改成十值（`parseGateRules` 的 `values.size() < 10` / `== 10`），两处在同一次提交内完成。`result` ∈ `pass` \| `fail`。**语义**：`solvability=fail` 只表示「解答声称条件不足，而复核认为题面条件充分」；`solvability=pass` 表示「复核确认题面确实不足」——这是**题面问题**，不是解答错误。`answerUniqueness=fail` 表示「题面含选项，但答案字母数与单选/多选判定不符」（如单选题给出两个选项）——这是**答案问题**。**规则名沿革（v1.20）**：该规则在 v1.19 叫 `optionCheck`，与 `message.quality.optionCheck`（三重自检的「选项回代」）撞名不同义，故改名；存量 `gate_report` 里仍是 `optionCheck` 的行由一次性迁移改写为 `answerUniqueness`，两端**只认新名**。三者均**不**代表答案正确。**触发范围纪律（v1.19）**：`solvability` 的触发判定只看解答的**结论段**（`## 最终答案` 起；无该段则取全文末尾 200 字），**不得**对整篇正文做关键词包含匹配。**`answerOptionConsistency=fail`（v1.22）** 表示「选择题给出的字母与 `finalAnswer` 里抄写的选项原文不属于同一行」——属**答案问题**（落 `draft`，不是题面问题）；该规则**只读 `final_answer`**（`solution_md` 可能不含答案段），且当解答未按「选 X：<原文>」格式书写时**整条不出现**，服务端只打命中/未命中计数日志。**`noSolutionClaim=fail`（v1.23）** 表示「解答结论声称本题无解 / 题面自相矛盾 / 不存在这样的函数」——这类结论**不可自证**，故 `fail` 的语义是「需人工确认」，与 `solvability` 分开记：`solvability` 判「题面条件是否足够」，`noSolutionClaim` 判「答案是否宣称不存在」。该规则命中时**无论定向复核结果如何都落 `draft`**（不得直接进 `pending`）；判定只读结论段（同 `solvability` 的触发范围纪律）。**归一口径（v1.41）**：`answerOptionConsistency` 与 `answerBodyConsistency` 共用同一套「排版无关」判定，依次归一：① LaTeX 别名（`\dfrac`/`\tfrac`/`\cfrac` → `\frac`；`\left`/`\right`、`\,`/`\;`/`\!`/`\ `、`\quad`/`\qquad` 删除；`\cdot`/`\times` → `*`；全角括号与全角逗号分号转半角）② 关系符号与竖线（`\leqslant`/`\leq`/`\le` → `≤`，`\geqslant`/`\geq`/`\ge` → `≥`，`\neq`/`\ne` → `≠`，`\lvert`/`\rvert`/`\vert`/`\mid` → `|`，`\lt` → `<`，`\gt` → `>`；**替换必须先长名后短名**，否则 `\le` 会吃掉 `\leq`）③ 黑板粗体（`\mathbb{R}` 与 Unicode `ℝ` → `R`，仅单字母；`\mathbb{R}` 与 `\mathbb{Z}` 仍判不一致）④ 末尾括注（仅当括注以「注 / 说明 / 备注 / 按命题意图」等开头时剥离；无差别剥括注会吃掉选项本身的括号内容，属**禁止**做法）⑤ 抄完选项后又补一句话（**仅当较短一侧 ≥12 字、且前缀之后第一个字符不是 ASCII 字母 / 数字 / 小数点**才放行）。⑤ 是唯一带护栏的放宽，短选项一律不豁免（实测反例：OCR 错字 `3 或` 与 `3 盏` 必须仍判不一致）。**判定之前先归一、归一之后仍不一致才 fail**；两条规则不得各写一份归一逻辑（同一份答案出现「一条 pass、一条 fail」就是分叉的信号）。**`reason` 是纯文本（v1.31）**：可能夹带选项原文或畸形 LaTeX（实测出现过 `极限值为 \$`），前端**按原文纯文本展示**，不得当公式或 HTML 渲染，也不得据此反推答案 |
| `embedding` — | vector(1024) | | **不下发**，用于相似题召回 |
| `version` `version` | int | ✓ | 乐观锁，默认 0 |
| `deleted_at` `deletedAt` | timestamptz | | 软删除；7 天后物理清除 |
| `created_at` / `updated_at` | timestamptz | ✓ | |

> 唯一约束：`(user_id, question_id)` 部分唯一（`deleted_at is null`），保证「一题一条」。

### 3.8 `knowledge_point` — 公共知识点（只读）

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `id` `id` | bigint PK | ✓ | |
| `code` `code` | varchar(60) unique | ✓ | 稳定标识，如 `MATH.PROB.BAYES` |
| `name` `name` | varchar(120) | ✓ | 展示名 |
| `subject` `subject` | varchar(20) | ✓ | `MATH` \| `NETWORK` |
| `parent_id` `parentId` | bigint NULL | | 树结构 |
| `level` `level` | smallint | ✓ | 1=章 2=节 3=点 |
| `description_md` `descriptionMd` | text | | 点说明 |
| `aliases` `aliases` | jsonb | | 别名数组，用于召回匹配 |
| `sediment_count` `sedimentCount` | int | | **个人视角**：该点下本人沉淀数（由查询计算，非公共字段） |
| `is_active` `isActive` | boolean | ✓ | 下架后个人沉淀退化为「未挂载」 |
| `updated_at` `updatedAt` | timestamptz | ✓ | |

### 3.9 `knowledge_point_edge` — 知识点关系（只读）

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `from_id` `fromId` | bigint FK | ✓ | |
| `to_id` `toId` | bigint FK | ✓ | |
| `relation` `relation` | varchar(16) | ✓ | `PREREQ` \| `RELATED` |
| `weight` `weight` | numeric(3,2) | | 0–1，默认 1.00 |

主键：`(from_id, to_id, relation)`。

**方向语义（v1.9 明确）**：`PREREQ` 边中 `from_id` = **前置**（先学）、`to_id` = **后继**；对外字段 `prereqIds` 表示「本知识点的前置点 id 列表」，由 `to_id = 本点` 的边反查得出。`RELATED` 边无方向，两端对称。

### 3.10 `public_question` — 公共标杆题（只读）

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `id` `id` | bigint PK | ✓ | |
| `knowledge_point_id` `knowledgePointId` | bigint FK | ✓ | |
| `subject` `subject` | varchar(20) | ✓ | |
| `stem_md` `stemMd` | text | ✓ | |
| `solution_md` `solutionMd` | text | ✓ | 权威题解 |
| `answer` `answer` | text | | |
| `method_md` `methodMd` | text | | 方法 |
| `pitfalls_md` `pitfallsMd` | text | | 易错点 |
| `difficulty` `difficulty` | smallint | | 1–5 |
| `provenance` `provenance` | jsonb | ✓ | 出处：`{source, url, page, year, verifiedBy}`；`verifiedBy` ∈ `pending` / `assumed` / `verified`（`assumed` = 未人工复核、默认采信，v1.11 新增） |
| `embedding` — | vector(1024) | | 不下发 |
| `is_active` `isActive` | boolean | ✓ | |
| `updated_at` `updatedAt` | timestamptz | ✓ | |

### 3.11 `card` — 知识卡片（视图）

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `id` `id` | bigint PK | ✓ | |
| `user_id` `userId` | bigint FK | ✓ | |
| `title` `title` | varchar(120) | ✓ | |
| `knowledge_point_id` `knowledgePointId` | bigint NULL | | 可为「未挂载」 |
| `origin` `origin` | varchar(16) | ✓ | **v1.29 新增**：`MANUAL` \| `SEDIMENT` \| `SUGGEST`；由**服务端**按创建路径写入，缺省 `MANUAL`；前端只读。**v1.30 澄清**：`SUGGEST` 的判定依据是「推荐→建卡」的**内存指纹**（30 分钟窗口、命中即消费、进程重启即失效），重启后同一次推荐建卡会降级为 `MANUAL`——**属预期，不是缺陷**；前端不得由 `origin` 反推「模型是否给过建议」。**v1.33 增第四值 `AUTO`**：`A104` 卡片自动生成任务（每日 04:30、门槛「`pending`+`confirmed` 沉淀数 ≥ 3」）建出的卡，**落库持久**，与 `SUGGEST`（内存指纹、不持久）不是一回事——`SUGGEST` 是用户点了推荐、`AUTO` 是系统自己建 |
| `summary_md` `summaryMd` | text | | 由用户或聚合建议生成的概述，**不复制沉淀正文** |
| `sediment_count` `sedimentCount` | int | | 派生值，由 `card_sediment` 统计 |
| `created_at` / `updated_at` | timestamptz | ✓ | |

### 3.12 `card_sediment` — 卡片成员

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `card_id` `cardId` | bigint FK | ✓ | |
| `sediment_id` `sedimentId` | bigint FK | ✓ | |
| `role` `role` | varchar(16) | ✓ | `TYPICAL`（典型题，≤3）\| `DETAIL` |
| `order_index` `orderIndex` | int | ✓ | |

主键 `(card_id, sediment_id)`。约束：每卡 `TYPICAL` ≤3（应用层校验，错误码 `GLEAN-4006`）。

### 3.13 `review_item` — 复习项（间隔重复）

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `id` `id` | bigint PK | ✓ | |
| `user_id` `userId` | bigint FK | ✓ | |
| `sediment_id` `sedimentId` | bigint FK | ✓ | 一沉淀一项（唯一） |
| `knowledge_point_id` `knowledgePointId` | bigint NULL | | 冗余便于按点复习 |
| `due_at` `dueAt` | timestamptz | ✓ | 下次到期 |
| `interval_days` `intervalDays` | int | ✓ | 当前间隔，初始 1 |
| `ease` `ease` | numeric(4,2) | ✓ | 难度因子，初始 2.50 |
| `lapses` `lapses` | int | ✓ | 遗忘次数，初始 0 |
| `last_reviewed_at` `lastReviewedAt` | timestamptz | | |
| `created_at` `createdAt` | timestamptz | ✓ | |

### 3.14 `review_session` — 复习会话

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `id` `id` | bigint PK | ✓ | |
| `user_id` `userId` | bigint FK | ✓ | |
| `item_count` `itemCount` | int | ✓ | 开始时快照 |
| `done_count` `doneCount` | int | ✓ | 默认 0 |
| `started_at` / `ended_at` `startedAt`/`endedAt` | timestamptz | ✓/ | |
| `created_at` `createdAt` | timestamptz | ✓ | |

### 3.15 `review_record` — 复习记录

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `id` `id` | bigint PK | ✓ | |
| ` session_id ` sessionId | bigint FK | ✓ | |
| ` page_id ` pageId | bigint FK→page NULL | | 该条消息挂的拆题页（**v1.32 新增**）；只有显式挂了 pageId 的消息有值，其余为 
ull |
| `review_item_id` `reviewItemId` | bigint FK | ✓ | |
| `result` `result` | varchar(16) | ✓ | `AGAIN` \| `HARD` \| `GOOD` \| `EASY` |
| `mastery_before` / `mastery_after` `masteryBefore`/`masteryAfter` | smallint | ✓ | 0–3 |
| `elapsed_ms` `elapsedMs` | int | | 用户停留时长（可选） |
| `created_at` `createdAt` | timestamptz | ✓ | |

### 3.16 `mastery` — 掌握度（按知识点）

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `user_id` `userId` | bigint FK | ✓ | 复合主键 |
| `knowledge_point_id` `knowledgePointId` | bigint FK | ✓ | 复合主键 |
| `mastery` `mastery` | smallint | ✓ | 0 陌生 / 1 听过 / 2 会做 / 3 熟练 |
| `sample_count` `sampleCount` | int | ✓ | 参与计算的样本数 |
| `updated_at` `updatedAt` | timestamptz | ✓ | |

### 3.17 `llm_call_log` — 调用与来源记录（追溯/成本）

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `id` `id` | bigint PK | ✓ | |
| `user_id` `userId` | bigint FK NULL | | |
| `session_id` / `message_id` | bigint NULL | | 关联 |
| `purpose` `purpose` | varchar(20) | ✓ | `VISION` \| `SPLIT` \| `SOLVE` \| `FOLLOWUP` \| `SEDIMENT` \| `SELFCHECK` \| `KEYWORD` \| `EMBED` |
| `provider` `provider` | varchar(20) | ✓ | `deepseek` \| `bailian` |
| `model` `model` | varchar(60) | ✓ | 真实模型名；**v1.40 允许非模型值 `PAGE_ACK`**（服务端本地生成的固定开场白，`tokens_in/tokens_out` 恒 0），统计与成本计算必须把它排除在模型调用次数与 token 汇总之外 |
| `tokens_in` / `tokens_out` `tokensIn`/`tokensOut` | int | | |
| `cost_cny` `costCny` | numeric(10,4) | | 估算值 |
| `latency_ms` `latencyMs` | int | | |
| `ok` `ok` | boolean | ✓ | |
| `error_code` `errorCode` | varchar(40) | | 上游错误码 |
| `created_at` `createdAt` | timestamptz | ✓ | |

### 3.18 `async_job` — 异步任务（沉淀抽取等）

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `id` `id` | bigint PK | ✓ | |
| `user_id` `userId` | bigint FK | ✓ | |
| `type` `type` | varchar(20) | ✓ | `SEDIMENT_EXTRACT` \| `EMBED_BACKFILL` |
| `status` `status` | varchar(16) | ✓ | `queued` \| `running` \| `done` \| `failed` |
| `payload` `payload` | jsonb | | 输入：`{questionId, messageId}` |
| `result` `result` | jsonb | | 输出：`{sedimentId, status, gatePassed}` |
| `error_message` `errorMessage` | text | | 可展示 |
| `attempts` `attempts` | int | ✓ | 默认 0，最多 2 次重试 |
| `started_at` / `finished_at` `startedAt`/`finishedAt` | timestamptz | | |
| `created_at` `createdAt` | timestamptz | ✓ | |

### 3.19 `idempotency_record` — 幂等记录

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `key` `key` | varchar(64) PK | ✓ | 客户端 `Idempotency-Key` |
| `user_id` `userId` | bigint FK | ✓ | 按用户隔离 |
| `endpoint` `endpoint` | varchar(80) | ✓ | 如 `POST /api/pages` |
| `response_json` `responseJson` | jsonb | ✓ | 首次响应体（原样回放） |
| `status_code` `statusCode` | smallint | ✓ | 首次状态码 |
| `created_at` `createdAt` | timestamptz | ✓ | 30 天后清理 |

### 3.20 `subject` — 学科词表（v1.26）

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `code` `code` | varchar(32) PK | ✓ | `^[A-Z][A-Z0-9_]{0,31}$`；入库后**永不改名** |
| `label` `label` | varchar(50) | ✓ | 展示名（如「数学」），管理员可改 |
| `origin` `origin` | varchar(8) | ✓ | `SEED` / `MODEL` / `ADMIN`（谁创建的） |
| `status` `status` | varchar(10) | ✓ | `ACTIVE` / `PENDING` / `DISABLED`；取代原先的 `is_active` |
| `sort_order` `sortOrder` | int | | 下拉排序，可空 |
| `created_at` `createdAt` | timestamptz | ✓ | |

> 现只有种子两项 `MATH`/`NETWORK`（`SEED`+`ACTIVE`）。`PENDING` 语义＝模型造词待管理员确认：**题目照常可用**，但不出现在筛选下拉。学科自动识别接线（`SubjectResolver`）与 `GET /api/meta/subjects`、`PATCH /api/questions/{id}/subject` 属 v1.29，本轮未实现。

### 3.21 `public_import_batch` — 公共库 CSV 导入批次（v1.27）

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `id` | bigserial PK | ✓ | 批次号，`apply`/`rollback` 都用它 |
| `filename` | varchar(200) | ✓ | 上传文件名原样保存，供审计对账 |
| `sha256` | char(64) | ✓ | 文件内容哈希；与 `status` 组成索引，供「同文件幂等复用」 |
| `total_rows` | int | ✓ | 解析出的数据行数（不含表头） |
| `new_count` `update_count` `skip_count` `error_count` | int | ✓ | 预检分类计数，默认 0；`error_count` 含 `conflict` 行 |
| `status` | varchar(16) | ✓ | `validated` / `applied` / `rolled_back` / `failed` |
| `created_by` | bigint → `app_user.id` | ✓ | 谁导的 |
| `created_at` | timestamptz | ✓ | |
| `applied_at` | timestamptz | | 预检后为 `null` |

> 状态机：`validated` →(`apply`) `applied` →(`rollback`) `rolled_back`。`failed` 目前**不产生**（执行是单事务，任一行失败整批回滚并保持 `validated`）。`rolled_back` 的行**保留不删**（审计材料），清理任务不得删这两张表。

### 3.22 `public_import_row` — 导入逐行留痕（v1.27）

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `id` | bigserial PK | ✓ | |
| `batch_id` | bigint → `public_import_batch.id`（ON DELETE CASCADE） | ✓ | |
| `line_no` | int | ✓ | CSV 行号（从 2 起，第 1 行是表头） |
| `action` | varchar(12) | ✓ | `insert` / `update` / `skip` / `error` |
| `kp_code` | varchar(64) | | 行内知识点 code（解析成功时才有） |
| `question_id` | bigint | | 命中或写入的公共题 id（`update` 时有） |
| `before_jsonb` | jsonb | | 改动前整行快照（`insert` 为 `null`） |
| `after_jsonb` | jsonb | | 改动后整行快照，回滚据此恢复 |
| `message` | text | | 失败原因（`error` 行的可读说明） |

> 两张表**只由导入三端点写入**，其它端点不得读写。索引 `ix_import_row_batch(batch_id)`、`ix_import_batch_sha(sha256, status)`。

---

## 4. 枚举与状态机
### 4.1 枚举全表（两端必须逐字一致）

| 枚举 | 取值（JSON 中的字面量） | 用于字段 |
|---|---|---|
| `subject` | `MATH`, `NETWORK`（**v1.26 起取值以 `subject` 词表为准**；种子只有这两项，自动识别与模型造词属 v1.29） | `question.subject`、`sediment.subject`、`subject.code` |
| `pageStatus` | `parsed`, `needs_review` | `page.status` |
| `pageSource` | `PASTE`, `UPLOAD`, `CAPTURE` | `page.source`（`PASTE` = 粘贴文本建页，v1.29 起无图也合法） |
| `solveState` | `pending`, `running`, `done`, `skipped`, `failed`, `invalid` | `question.solveState`（`invalid` = 题面作废，v1.16） |
| `questionSource` | `AUTO_SPLIT`, `MANUAL_CROP`, `MANUAL_SPLIT` | `question.createSource` |
| `sessionMode` | `SOLVE`, `FOLLOWUP`, `CHAT` | `session.mode` |
| `messageRole` | `USER`, `ASSISTANT`, `SYSTEM` | `message.role` |
| `messageStatus` | `streaming`, `done`, `failed`, `clarify` | `message.status` |
| `intent` | `NEW_SOLVE`, `FOLLOWUP`, `REVIEW`, `CHAT` | SSE `meta.intent`、`session.mode` 推导 |
| `sedimentStatus` | `draft`, `pending`, `confirmed` | `sediment.status` |
| `errorCauseSource` | `SYSTEM_GUESS`, `USER_EDIT` | `sediment.errorCauseSource` |
| `mastery` | `0`, `1`, `2`, `3`（数字） | `mastery.mastery`、`reviewRecord.masteryAfter` |
| `reviewResult` | `AGAIN`, `HARD`, `GOOD`, `EASY` | `reviewRecord.result` |
| `jobType` | `SEDIMENT_EXTRACT`, `EMBED_BACKFILL` | `asyncJob.type` |
| `jobStatus` | `queued`, `running`, `done`, `failed` | `asyncJob.status` |
| `llmPurpose` | `VISION`, `SPLIT`, `SOLVE`, `FOLLOWUP`, `SEDIMENT`, `SELFCHECK`, `KEYWORD`, `EMBED` | `llm_call_log.purpose` |
| `fileKind` | `page`, `crop` | `GET /api/files/{kind}/{id}`（`id`：`page`→`pageId`，`crop`→`questionId`） |
| `relation` | `PREREQ`, `RELATED` | `knowledge_point_edge.relation` |
| `solveStyle` | `step_by_step` | `POST /api/questions/{id}/solve` 请求体 `style`（M1 仅此一个值，白名单校验） |
| `mergeStrategy` | `concat` | `POST /api/pages/{pageId}/questions/merge` 请求体 `strategy`（M1 仅此一个值，白名单校验） |
| `userRole` | `USER`, `ADMIN` | `app_user.role`、`me.role`（v1.26） |
| `subjectOrigin` | `SEED`, `MODEL`, `ADMIN` | `subject.origin`（v1.26；`MODEL` = 模型造词） |
| `subjectStatus` | `ACTIVE`, `PENDING`, `DISABLED` | `subject.status`（v1.26；`PENDING` = 待管理员确认，题目照常可用） |
| `cardOrigin` | `MANUAL`, `SEDIMENT`, `SUGGEST`, `AUTO` | `card.origin`（v1.29；`AUTO` 见 v1.33） |

> **枚举大小写规则**：任务类/身份类用 `UPPER_SNAKE`；状态类用 `lower_snake`；`mastery` 用数字。**不要**在前端维护第二套映射文案表之外的命名。

### 4.2 掌握度取值与文案（前端唯一映射表）

| 值 | 文案 | 含义 |
|---|---|---|
| `0` | 陌生 | 看过但不会 |
| `1` | 听过 | 有印象，需提示 |
| `2` | 会做 | 独立能完成 |
| `3` | 熟练 | 快速且稳定 |

### 4.3 状态机

**question.solveState**
```
pending ──solve──> running ──done──> done
   │                  │
   │                  ├──error──> failed ──retry──> running
   ├──skip──> skipped（可再 solve 回到 running）
   └──复核判定题面不足──> invalid（作废：不跑沉淀抽取、不出 sediment）
```
- 允许转移：`pending→running`、`running→done|failed`、`failed→running`、`pending|failed→skipped`、`skipped→running`、**`running→invalid`（v1.16）、`invalid→pending`（仅由 `POST /api/questions/{id}/crop` 替换题面触发）**。
- `done` 为终态；重解需显式 `POST /api/questions/{id}/retry`（会新建 message，不改历史）。
- **`invalid`（v1.16）**：仅在可解性复核（api-spec §3.7 `gate_report.rule=solvability`）判定「题面确实不足」（`solvable=false`）时置入。语义是**这道题本身是无效输入**（截图没框全 / 题干缺条件 / 残题），不是解答失败：
  - **不触发异步沉淀抽取**（不写 `sediment`、不产生 `jobId`），因此个人库里不会出现「这题缺条件」这类不可复习的条目；
  - 前端批量队列**跳过** `invalid` 题（不调 `POST .../solve`），进度按「非 `invalid` 题数」计算；
  - 两条出路：① `POST /api/questions/{id}/crop` 替换题面 → 状态回 `pending`，可重新求解；② `POST /api/questions/{id}/skip` 放弃这题（置 `skipped`）；
  - `invalid` 题仍计入该页 `questionCount`（它确实是一道题），但**不计入**「待解答题数」类统计。

**page.status**
```
(上传) → parsed        （拆题成功，questionCount≥1）
       → needs_review  （未识别到题目 / 拆题失败 / 置信度低）
```
- `needs_review` 在任一纠错动作（reparse / merge / split / crop）成功后重新评估；若得到 ≥1 题则转 `parsed`。

**sediment.status**
```
draft ──gate pass──> pending ──user confirm──> confirmed
  │                    │
  └──gate fail──> draft（留在待定区）
                       └──user edit──> pending
```
- `draft`：抽取完成但闸门未过，进待定区（PRD §4-M7）。
- `pending`：闸门通过，等待用户确认（可编辑后确认）。
- `confirmed`：进库，参与卡片与复习。
- 用户 `reject` → 软删除（`deletedAt`），状态不再变化。

**asyncJob.status**
```
queued → running → done
              └──> failed（attempts<2 时自动重排为 queued）
```

**review_item（无 status 字段，用 dueAt 判断）**
- 到期：`dueAt <= now()`。
- 提交结果后按 Leitner/SM-2 变体更新 `dueAt`、`intervalDays`、`ease`、`lapses`。

---

## 5. 端点清单

> 约定：`鉴权` 列中「用户」= 需 `Authorization: Bearer`；「公开」= 无需令牌。
> 所有端点默认限流见 §2.8；下表不再重复。
> 错误码只列**该端点特有**的，通用错误（400/500/9001/9002/9004）不重复。
> 请求示例只给关键字段；完整字段以 §3 数据字典为准。

### 5.1 认证（5 个）

#### `POST /api/auth/register`
- 鉴权：公开
- 请求：`{ "username": "alice", "password": "********", "displayName": "Alice" }`
- 响应 `201`：`{ "userId": 1, "username": "alice", "displayName": "Alice", "accessToken": "...", "refreshToken": "...", "expiresIn": 7200 }`
- 特有错误：`GLEAN-1004`（用户名已存在）、`GLEAN-9001`（username 3–50、password ≥8）
- 说明：注册即登录；`profileCompleted=false`。

#### `POST /api/auth/login`
- 鉴权：公开｜限流 5 次/分钟/IP
- 请求：`{ "username": "alice", "password": "********" }`
- 响应 `200`：同 register 的响应体
- 特有错误：`GLEAN-1003`（凭据错误，**不区分用户不存在/密码错**）

#### `POST /api/auth/refresh`
- 鉴权：公开（凭 refreshToken）
- 请求：`{ "refreshToken": "..." }`
- 响应 `200`：`{ "accessToken": "...", "refreshToken": "...", "expiresIn": 7200 }`（**轮换**：旧 refresh 立即失效）
- 特有错误：`GLEAN-1005`（刷新令牌无效/过期/已轮换）

#### `POST /api/auth/logout`
- 鉴权：用户
- 请求：`{ "refreshToken": "..." }`（可选，不传则吊销该用户全部刷新令牌）
- 响应 `204`

#### `GET /api/auth/me`
- 鉴权：用户
- 响应 `200`：
```json
{ "id": 1, "username": "alice", "displayName": "Alice",
  "profile": { "subject": "MATH", "target": "期末", "level": "中等" },
  "profileCompleted": true, "createdAt": "2026-11-01T10:00:00+08:00", "role": "USER" }
```
- 说明：前端启动时的唯一身份来源；**不得**在本地持久化 username 之外的身份信息。`role` 为 `USER`/`ADMIN`（v1.26），前端据此决定是否展示管理台入口；它**不是**鉴权依据，服务端判断仍以 `/api/admin/**` 的 `403 GLEAN-1006` 为准。**v1.27 起后端已返回该字段**（A113 落地：`MeResponse` 第七键，读库、改库即时生效、无需重签 token）。`createdAt`（注册时间）同在响应里（`MeResponse` 第六键），**两者都已下发，前端可直接展示**（v1.31 追认；走查清单曾记「无注册时间/角色」属误报，真问题只是 `ProfileView` 没展示）。

---

### 5.2 页面与题目（13 个）

#### `POST /api/pages` ⭐核心
- 鉴权：用户｜限流 10 次/分钟/用户｜**必带** `Idempotency-Key`
- 请求：`multipart/form-data`
  - `file`: 图片二进制（jpg/png/webp，≤10MB）—— **与 `text` 二选一**
  - `text`: **v1.29** 纯文本题面（≤4000 字）—— **与 `file` 二选一**；无图时 `source` 必须是 `PASTE`
  - `source`: `PASTE` \| `UPLOAD` \| `CAPTURE`（有 `text` 传 `PASTE`；两者都缺或都传 → `GLEAN-2009`）
  - `subject`: 学科 code（取值须是 §3.20 词表里的 `ACTIVE` 项；用户可选，不传则自动判定）
  - **v1.30（A123）自动判定口径**：按配置关键词表 `glean.ai.subject-keywords`（`code → [关键词…]`，缺省内置 `MATH`/`NETWORK` 两表）逐题匹配题面；**只有「唯一命中且该 code 在词表中为 `ACTIVE`」才改写**，多命中/零命中/词表不可用一律**保持请求值**（不猜、不报错）。命中的 code 必然出现在 `GET /api/meta/subjects` 里，前端下拉直接用其 `label`
  - `hint`: 可选文本（如「第三题开始」）
- 响应 `201`：
```json
{
  "pageId": 12,
  "status": "parsed",
  "source": "PASTE",
  "imageWidth": 1440,
  "imageHeight": 2560,
  "questionCount": 3,
  "detectNote": null,
  "questions": [
    { "id": 31, "orderIndex": 0, "subject": "MATH", "stemMd": "求 $\\lim_{x\\to 0}\\frac{\\sin x}{x}$", "stemBlocks": [], "splitConfidence": 0.94, "splitBbox": {"x": 0.05, "y": 0.10, "w": 0.90, "h": 0.18}, "solveState": "pending", "shortAnswer": null },
    { "id": 32, "orderIndex": 1, "subject": "MATH", "stemMd": "...", "stemBlocks": [], "splitConfidence": 0.42, "splitBbox": {"x": 0.05, "y": 0.30, "w": 0.90, "h": 0.22}, "solveState": "pending" },
    { "id": 33, "orderIndex": 2, "subject": "MATH", "stemMd": "...", "stemBlocks": [], "splitConfidence": null, "splitBbox": null, "solveState": "pending" }
  ],
  "replayed": false
}
```
- 特有错误：
  - `GLEAN-2001` 图片格式不支持（仅 jpg/png/webp）
  - `GLEAN-2002` 图片过大（>10MB 或长边 >4000px）
  - `GLEAN-2003` 未识别到题目 → **仍返回 201**，但 `status="needs_review"`、`questionCount=0`（不使用错误码，因为页面已创建）
  - `GLEAN-2005` 题目数超上限（>10）→ 返回 201 + `status="needs_review"` + `detectNote`，前端提示「已识别 N 题，超过 10 题上限，请框选前 10 题」
  - 模型拆题调用失败（超时 / 两次 JSON 解析均不合法）→ **仍返回 201**，`status="needs_review"`，`detectNote="解析服务暂不可用，请手动框选或重新拆题"`（**不新增错误码**，前端按 `needs_review` 统一渲染）
  - `GLEAN-2007` 幂等键冲突（同 key 不同用户/不同端点）
  - `GLEAN-2009` **v1.29**：`file` 与 `text` 同时缺失或同时出现、`text` 超 4000 字、`source` 与入参形态不符（`details.reason` 给可操作提示）
- 说明：
  - 拆题失败的**兜底不是报错**，而是 `needs_review`（PRD §3.3 可降级）。
  - 服务端在此端点内完成：存盘 → 视觉模型识图 → 拆题 → 建 page + N 条 question（`solveState=pending`）。**不自动求解**。
  - `Idempotency-Key` 命中时 `replayed=true` 且 `status_code=201`。
    - **shortAnswer 按题型（v1.40）**：见 §3 表 `short_answer` 的题型表——选择题只给字母（多选形如 `A、C`，全角逗号统一为 `、`）、填空给应填内容（最后一个 `=` 右侧）、计算给最终结果、其它取首句；`solveState≠done`、答案闸门判 fail、或按题型抽不出时恒 `null`，前端**不得**自行截断正文伪造。
  - **shortAnswer（v1.37）**：题目摘要新增只读字段，等于 question.short_answer——solveState=done 时是 inalAnswer 的首句（≤200 字），其余状态为 
ull。用途：会话里的题目卡只显示这一行，不再为了看一眼答案去拉单题详情。

#### `GET /api/pages/{pageId}`
- 鉴权：用户（只能取自己的）
- 响应 `200`：同 `POST /api/pages` 响应的结构（不含 `replayed`）
- 特有错误：`GLEAN-2006`（页面不存在）、`GLEAN-1006`（越权）

#### `POST /api/pages/{pageId}/reparse`
- 鉴权：用户
- 请求：`{ "hint": "第二题和第三题其实是一题", "keepExisting": true }`
- 响应 `200`：page 结构（含重新生成的 questions）
- 特有错误：`GLEAN-2003`（仍无法识别）、`GLEAN-2004`（拆题需人工，建议改用手动框选）
- 说明：`keepExisting=true` 时保留已有 `confirmed/done` 的题目，仅重建其余。

#### `POST /api/pages/{pageId}/crop` ⭐空页补题
- 鉴权：用户
- 请求：`{ "box": { "x": 0.05, "y": 0.42, "w": 0.90, "h": 0.18 }, "stemMd": "可选，人工填写" }`
- 响应 `201`：`{ "question": {...} }`
- 特有错误：`GLEAN-2006`（页面不存在）、`GLEAN-2009`（box 越界或 w/h ≤0；或 `stemMd` 缺失且裁切区域无法识别，此时 `details.reason` 给出可操作提示，如「无法识别框选区域，请手动输入题面」）、`GLEAN-1006`（越权）
- 说明：**`questionCount=0` 或 `status="needs_review"` 的空页唯一可用的补题通道**——此时页内没有任何 `questionId`，`POST /api/questions/{questionId}/crop` 用不了（来源 CI-11）。`box` 为相对比例（0–1）、相对原图；新题 `orderIndex = 该页现有 orderIndex 最大值 + 1`、`createSource="MANUAL_CROP"`；`stemMd` 缺失时对该裁切图单独调一次视觉模型；该页首题创建成功后 `page.status` 由 `needs_review` 转 `parsed`，并重算该页 `questionCount`（= `count(question) where deleted_at is null`）。

#### `POST /api/pages/{pageId}/questions/merge`
- 鉴权：用户
- 请求：`{ "questionIds": [32, 33], "strategy": "concat", "keepOrder": true, "confirmDiscard": false }`
- 响应 `200`：`{ "question": {...合并后的题目...}, "removedIds": [33] }`
- 特有错误：`GLEAN-2008`（必须同页、不同 id、≥2 题、且不得含 `done` 之外的确认态冲突）
- 说明：合并后原题软删除；新题目 `createSource="MANUAL_SPLIT"`、`mergedFrom=[32,33]`（**与 `split` 产物用 `mergedFrom` 非空区分**，两者 `createSource` 相同）；若任一原题已 `done`，合并会丢弃其解答，**必须显式传 `confirmDiscard=true`**，缺省或 `false` → `GLEAN-2008`（不静默丢解答）。合并成功后重算该页 `questionCount`。

#### `POST /api/questions/{questionId}/split`
- 鉴权：用户
- 请求：`{ "splits": [ { "stemMd": "题 1 文本" }, { "stemMd": "题 2 文本" } ] }`
- 响应 `200`：`{ "questions": [ ... ] }`（原题软删，新题 orderIndex 自动插入）
- 特有错误：`GLEAN-2009`（splits 数量 <2 或 >10、`stemMd` 为空）
- 说明：这是「模型拆错了人工修正」的主通道；不重新调视觉模型。

#### `POST /api/questions/{questionId}/crop`
- 鉴权：用户
- 请求：`{ "box": { "x": 0.05, "y": 0.42, "w": 0.90, "h": 0.18 }, "stemMd": "可选，人工填写" }`
- 响应 `201`：`{ "question": {...} }`
- 特有错误：`GLEAN-2009`（box 越界或 w/h ≤0；或 `stemMd` 缺失且裁切区域无法识别，此时 `details.reason` 给可操作提示）、`GLEAN-1006`（越权）
- 说明：`box` 为**相对比例**（0–1），相对原图；服务端裁切后存为新图，`createSource="MANUAL_CROP"`；若 `stemMd` 缺失则对该裁切图单独调一次视觉模型。
- **它不新增题目**：返回的 `question.id` 与本请求的 `questionId` 相同，只替换该题的裁切图与（可选）题面，`questionCount` 不变。前端若期望「框一下多出一道题」，那是 `POST /api/pages/{pageId}/crop`（空页补题）或 `POST /api/questions/{questionId}/split`（拆题），不是本端点。
- **原状态为 `invalid` 时（v1.16）**：替换题面成功后该题 `solveState` 置回 `pending`（说明题面已修好、可以重新求解），响应里 `question.solveState="pending"`。这是「题面作废」两条出路中的第一条。

#### `GET /api/questions`
- 鉴权：用户
- 查询：`page`、`size`、`subject`、`solveState`、`pageId`、`sort`（`createdAt_desc` 默认 \| `createdAt_asc`）
- 响应 `200`：分页包，`items[]` 为题目摘要：
```json
{ "items": [ { "id": 31, "pageId": 12, "orderIndex": 0, "subject": "MATH",
  "stemMd": "求 ...", "splitConfidence": 0.94, "splitBbox": {"x":0.05,"y":0.10,"w":0.90,"h":0.18},
  "solveState": "done", "shortAnswer": "选 C：$\ln b - \ln a$", "createdAt": "..." } ],
  "page": 1, "size": 20, "total": 1, "hasNext": false }
```
- 说明（v1.37）：`items[]` 与 `POST /api/pages` 的 `questions[]` 是同一 `QuestionSummary`，同样带 `shortAnswer`（`done` 才有值）。前端**不得**为了显示答案去逐题调 `GET /api/questions/{id}`。

#### `GET /api/questions/{questionId}`
- 鉴权：用户
- 响应 `200`：
```json
{ "id": 31, "pageId": 12, "orderIndex": 0, "subject": "MATH", "stemMd": "...",
  "stemBlocks": [], "solveState": "done", "errorMessage": null,
  "createSource": "AUTO_SPLIT", "mergedFrom": null,
  "latestSessionId": 88, "sedimentId": 5, "createdAt": "..." }
```
- 特有错误：`GLEAN-2006`

#### `POST /api/questions/{questionId}/skip`
- 鉴权：用户
- 请求：`{}`
- 响应 `200`：`{ "id": 31, "solveState": "skipped" }`
- 特有错误：`GLEAN-2006`、`GLEAN-3003`（正在 solving 不可跳过）、`GLEAN-3002`（题目已 `done`，终态不可跳过；需先 `retry` 再重答）
- 说明：仅改状态，不删除；前端在批量队列里用于「这题先放着」。
- **`solveState=invalid` 时（v1.16）**：放弃这题是**幂等成功**（`200`，照常置 `skipped`），不报错。语义上它是 `invalid` 的第二条出路（第一条是 `crop` 替换题面回 `pending`）。

#### `POST /api/questions/{questionId}/retry`
- 鉴权：用户
- 请求：`{ "hint": "用洛必达" }`（可选）
- 响应 `200`：`{ "questionId": 31, "solveState": "running", "sessionId": 89 }`
- 特有错误：`GLEAN-3003`（已有 running）、`GLEAN-3002`（`solveState=invalid`：题面疑似不完整，先用 `POST /api/questions/{questionId}/crop` 替换题面再解）
- 说明：`failed` 或 `done` 后重解；**新建 session**，旧解答保留在历史里。**`invalid` 不可直接 retry**（重跑还是同一个残题，只会再判一次无效）。

#### `GET /api/questions/{questionId}/sessions`
- 鉴权：用户
- 响应 `200`：分页包，`items[]` 为 `{id, mode, title, lastActiveAt}`

---

#### `PATCH /api/questions/{questionId}/subject` （v1.29）

- 鉴权：用户（仅本人的题）｜限流 30 次/分钟/用户｜**幂等**（同值重复提交返回 `200`，不报错）
- 请求：`application/json`

```json
{ "subject": "NETWORK" }
```

- 响应 `200`：`{ "id": 31, "subject": "NETWORK", "updatedAt": "2026-11-28T10:00:00Z" }`
- 特有错误：
  - `GLEAN-2009` 参数非法（`subject` 不在词表内，或该词条 `status != ACTIVE`），`details.reason` 给可操作提示
  - `GLEAN-2006` 题目不存在 ｜ `GLEAN-1006` 越权
- 说明：供「自动识别学科不准，用户手改」。只改 `question.subject`；**已解答的题改了学科不重算解答**（学科只影响检索、分组与统计）。与 §5.10 管理员 `merge` 互不冲突。

### 5.3 求解与追问（3 个，均为 SSE）

#### `POST /api/questions/{questionId}/solve` ⭐SSE
- 鉴权：用户｜**并发 1/用户**
- 请求：
```json
{ "subject": "MATH", "style": "step_by_step", "hint": null, "sessionId": null }
```
- 响应：`text/event-stream`，事件见 §6
- 特有错误（以 SSE `error` 事件或 HTTP 4xx 返回，见 §6.4）：
  - `GLEAN-3003` 已有并发求解
  - `GLEAN-2006` 题目不存在
  - `GLEAN-3002` 题目已结束（`solveState=done`，需先调 `POST /api/questions/{questionId}/retry`）；或题目已**作废**（`solveState=invalid`，v1.16 —— 题面经复核确认不足，需先 `crop` 替换题面）
- 说明：
  - 服务端流程：`question.solveState=running` → 建 `session(mode=SOLVE)` → 多路召回（M2/M3）→ 流式作答 → 三重自检 → `done` 时触发**异步沉淀抽取**（返回 `jobId`）。
  - **例外（v1.18）**：若正文命中「条件不足」类措辞并触发可解性复核、且复核确认题面不足 → 该题置 `solveState=invalid`，**不入队沉淀抽取**，`done.jobId` 为 **`null`**（详见 §6.2 `done`）。
  - 前端断流后**不可续传**，重连需重新发请求（会产生新 message）。

#### `POST /api/sessions/{sessionId}/messages` ⭐SSE
- 鉴权：用户｜并发 1/用户
- 请求：
```json
{ "content": "第二步为什么能直接代入？", "anchors": { "questionId": 31, "stepNo": 2, "quote": "lim" } }
- 请求字段（v1.32，v1.37 放宽）：`content`（≤4000 字）、`anchors`（可选，追问定位）、`pageId`（可选，把一条**已拆好的页**挂到这条消息上，用于在会话里渲染题目卡；闲聊不传）
  - **`content` 可为空串（v1.37）**：仅当 `pageId` 非空时允许，语义是「**直接解答这一页**」——用户贴完图不该被迫再打一句废话。`content` 为空且 `pageId` 也为空 → `GLEAN-9001`（`details.fields.content`）。空内容消息落库时 `content_md=""`，前端气泡显示「已发送 1 页题目」类占位，不要渲染成空白气泡。
    - **空 `content` + `pageId` 不调用任何模型（v1.40）**：服务端直接落一条固定开场白并走 SSE——N = 该页 `solve_state <> 'invalid'` 且 `deleted_at IS NULL` 的题数；N>0 → `这一页共 N 题，答案显示在下方题目卡片。`，N=0 → `这一页没识别出题目，可以点『重试』换一张图。`；事件序列**恰为 `meta` → 单个 `delta`（整段一次推完）→ `done`**，`status` 与 `need_clarify` 都不出现；`done.jobId=null`、`done.usage={tokensIn:0,tokensOut:0}`；落库 `message.model="PAGE_ACK"`、`tokens_*=0`、`status=done`。前端遇 `PAGE_ACK` 消息按普通助手气泡渲染，不要因为没有 `status` 事件就卡住 loading。
- **`pageId` 是双写（v1.33）**：同一次请求产生的 USER 消息与它触发的 ASSISTANT 消息，两行的 `page_id` **相同**。前端无需自己配对，直接按当前消息的 `pageId` 取题即可；`pageId` 校验失败（不存在/非本人 → `GLEAN-2006`，页状态不是 `parsed` → `GLEAN-2009`）必须在 SSE 首字节**之前**返回 JSON
```
- 响应：`text/event-stream`，事件见 §6（`meta.intent` 为 `FOLLOWUP` 或 `CHAT`）
- 特有错误：`GLEAN-3001`（会话不存在）、`GLEAN-3002`（会话已归档）、`GLEAN-3003`（并发：同用户已有求解在跑，`details.retryAfter`＝整数秒）、**`GLEAN-2006`（v1.32：`pageId` 不存在或不是本人的页）**、**`GLEAN-2009`（v1.32：`pageId` 指向的页 `status` 不是 `parsed`）**
- 指代不明**不返回错误包**：改发 `need_clarify` 事件后正常 `done`（HTTP 200，消息 `status="clarify"`）。`GLEAN-3004` 仅作语义占位保留，实际不下发（v1.9）
- 说明：
  - 意图判定（PRD §4-M2）在此端点内完成；`CHAT` 模式的回答**不得**触发沉淀抽取（AC-07）。
  - 若判定为 `FOLLOWUP` 且指代失败 → 发 `need_clarify` 而不是猜（PRD §5-F2）。
- **intent=CHAT 不得发 
eed_clarify（v1.36）**：CHAT 是没有题面的独立提问，「你问的是哪一步」在这条路径上没有意义；实现必须给 delta 答案。前端收到 intent=CHAT 的 
eed_clarify 时按**实现缺陷**处理（照常渲染气泡，但请把该条记入问题清单）。

#### `GET /api/sessions/{sessionId}/messages`
- 鉴权：用户
- 查询：`afterMessageId`（可选，做增量拉取）、`page`、`size`
- 响应 `200`：分页包，`items[]` 为消息：
```json
{ "id": 401, "sessionId": 88, "parentMessageId": 400, "pageId": null, "role": "ASSISTANT",
  "contentMd": "第二步可以直接代入，因为 ...", "anchors": {"stepNo":2},
  "quality": {"symbolCheck":true,"optionCheck":null,"multiSolveConsistent":true,"passed":true},
  "refs": [{"type":"publicQuestion","id":7,"title":"同类题"}],
  "tokensIn": 1200, "tokensOut": 380, "model": "deepseek-chat",
  "status": "done", "createdAt": "..." }
```

---

### 5.4 会话（3 个）

#### `GET /api/sessions`
- 鉴权：用户
- 查询：`page`、`size`、`mode`、`questionId`
- 响应 `200`：分页包，`items[]` 为 `{id, mode, title, questionId, lastActiveAt, messageCount}`

#### `POST /api/sessions`
- 鉴权：用户
- 请求：`{ "mode": "CHAT", "title": "随便问问" }`
- 响应 `201`：`{ "id": 90, "mode": "CHAT", "title": "随便问问" }`
- 说明：仅用于纯闲聊会话；解题/追问会话由 solve / messages 端点**自动创建**。

#### `GET /api/sessions/{sessionId}`
- 鉴权：用户
- 响应 `200`：`{id, mode, title, questionId, lastActiveAt, archivedAt, messageCount}`
- 特有错误：`GLEAN-3001`、`GLEAN-1006`

---

### 5.5 沉淀（8 个）

#### `GET /api/sediments`
- 鉴权：用户
- 查询：`page`、`size`、`subject`、`status`、`knowledgePointId`、`q`（全文，匹配 stem/method/pitfalls）、`sort`（`createdAt_desc` 默认）
- 响应 `200`：分页包，`items[]` 为**列表摘要**（不含 `solutionMd` 全文，避免体积）：
- 说明：列表摘要**不含 `version`**（也不含 `gateReport`）。要 `PATCH` 或 `confirm` 必须先 `GET /api/sediments/{sedimentId}` 取 `version`；用 `0`/`1` 之类的猜测值会稳定得到 `GLEAN-9003`。
- **掌握度不在列表里（v1.34）**：`items[]` **不含** `mastery`，也不含知识点名称。掌握度是**知识点维度**的数据（§3.12 `mastery` 表；`review_item` 没有 `mastery` 列），前端要显示掌握度或知识点名，用**已经拉过的** `GET /api/library/tree` 按 `knowledgePointIds` 映射（多个知识点取**最大值**，查不到显示「—」）；**不得**为此要求列表新增字段，也不得按 `subject` 猜测掌握度。
```json
{ "id": 5, "subject": "MATH", "stemMd": "求 ...", "methodMd": "夹逼",
  "status": "confirmed", "errorCauseSource": "SYSTEM_GUESS",
  "knowledgePointIds": [101, 102], "confidence": 0.86,
  "createdAt": "...", "updatedAt": "..." }
```

#### `GET /api/sediments/{sedimentId}`
- 鉴权：用户
- 响应 `200`：完整对象（见 §3.7 全部可下发字段；`embedding` **不下发**）
- 特有错误：`GLEAN-4001`、`GLEAN-1006`

#### `PATCH /api/sediments/{sedimentId}`
- 鉴权：用户
- 请求（部分更新，只允许这些字段）：
```json
{ "methodMd": "...", "pitfallsMd": "...", "errorCauseMd": "...",
  "knowledgePointIds": [101], "version": 3 }
```
- 响应 `200`：完整对象
- 特有错误：`GLEAN-4002`（状态非法，`confirmed` 也允许编辑但需 `version`）、`GLEAN-9003`（`version` 冲突，需重新拉取）
- 说明：
  - **一旦用户改了 `errorCauseMd`，服务端强制把 `errorCauseSource` 置为 `USER_EDIT`**（PRD §4-M6 错因保护）。
  - 改 `knowledgePointIds` 时只接受 `knowledge_point.id`，若含不存在/已下架的点 → `GLEAN-6001`。

#### `POST /api/sediments/{sedimentId}/confirm`
- 鉴权：用户
- 请求：`{ "patch": { "methodMd": "..." }, "version": 3 }`
- 响应 `200`：`{ "id": 5, "status": "confirmed", "version": 4, "reviewItemId": 12 }`
- 特有错误：`GLEAN-4007`（闸门未通过**且**未做人工修正，不允许直接确认）、`GLEAN-9003`
- 说明：确认后**必须**创建 `review_item`（PRD §4-M11）并回写 `mastery.sampleCount`。闸门共 **4 条常驻规则**（`confidence` / `solutionDepth` / `methodPresent` / `errorCauseEvidence`），外加 **4 条可选规则**（`solvability` v1.14、`answerUniqueness` v1.20、`answerOptionConsistency` v1.22、`noSolutionClaim` v1.23——条件不成立时整条不出现，见 §3.7 `gate_report`）；**全部出现且全部 `pass` 才算通过**；任一 `fail` 且用户未做人工修正 → `GLEAN-4007`。前端一律按数组遍历渲染，不得假定行数。
  - `version` **必须**取自 `GET /api/sediments/{sedimentId}` 的返回值（`GET /api/sediments` 的列表摘要不含 `version`）。传错/猜测值会稳定得到 `GLEAN-9003`，且错误包里 `details.version` 是**服务端当前版本**。

#### `POST /api/sediments/{sedimentId}/reject`
- 鉴权：用户
- 请求：`{ "reason": "抽错了" }`（可选）
- 响应 `204`
- 说明：软删除；`deletedAt` 置位；7 天后物理清除。

#### `DELETE /api/sediments/{sedimentId}`
- 鉴权：用户
- 响应 `204`
- 说明：同 reject，但语义是「已有沉淀主动删除」；会级联处理 `card_sediment`（移除成员）与 `review_item`（删除）。

#### `GET /api/sediments/pending`（待定区）
- 鉴权：用户
- 查询：`page`、`size`、`subject`
- 响应 `200`：分页包；`items[]` 是**精简 DTO `SedimentPendingItem`**（**不是** `SedimentSummary`）——只有下列 6 个字段，其余摘要字段（`version` / `errorCauseSource` / `knowledgePointIds` / `updatedAt` / `embedding` 等）**一律不下发**，要用请按 `id` 取详情：
```json
{ "id": 6, "stemMd": "...", "status": "draft", "subject": "MATH", "confidence": 0.42,
  "gateReport": [ {"rule":"confidence","result":"fail","reason":"置信度 0.42 低于阈值 0.60"} ] }
```
- `subject` 必填（`MATH` / `NETWORK`）：待定区列表要能显示科目标签，缺了前端只能整块不渲染。

#### `GET /api/sediments/{sedimentId}/similar`
- 鉴权：用户
- 查询：`limit`（默认 5，上限 10）
- 响应 `200`：`{ "items": [ { "sedimentId": 9, "stemMd": "...", "similarity": 0.87 } ] }`
- 说明：用 `embedding <=> $1::vector` 做 ANN；**未生成 embedding 时返回空数组**（不是错误）。

---

### 5.6 个人库与卡片（10 个）

#### `GET /api/library/tree`
- 鉴权：用户
- 查询：`subject`（可选）
- 响应 `200`：
```json
{ "subject": "MATH",
  "nodes": [
    { "knowledgePointId": 100, "code": "MATH.LIMIT", "name": "极限", "level": 1,
      "source": "PUBLIC", "sedimentCount": 0, "mastery": 0,
      "children": [
        { "knowledgePointId": 101, "code": "MATH.LIMIT.LHOSPITAL", "name": "洛必达法则",
          "level": 3, "source": "PUBLIC", "sedimentCount": 3, "mastery": 2, "children": [] }
      ] } ],
  "unmountedCount": 2 }
```
- 说明：
  - **公共骨架影子**（PRD §4-M9）：即便 `sedimentCount=0` 也返回该节点，`source="PUBLIC"`。
  - 用户自己的未挂载沉淀汇总在 `unmountedCount`，通过 `GET /api/sediments?status=confirmed` 看不到它们时用专门筛选。
  - `mastery` 为 `null` 表示无样本。

#### `GET /api/library/knowledge-points/{knowledgePointId}`
- 鉴权：用户
- 响应 `200`：
```json
{ "id": 101, "code": "MATH.LIMIT.LHOSPITAL", "name": "洛必达法则", "subject": "MATH",
  "descriptionMd": "...", "mastery": 2, "sampleCount": 4,
  "sediments": [ {"id":5,"stemMd":"...","methodMd":"..."} ],
  "publicQuestions": [ {"id":7,"stemMd":"...","difficulty":3} ] }
```
- 特有错误：`GLEAN-6001`

#### `GET /api/cards`
- 鉴权：用户
- 查询：`page`、`size`、`knowledgePointId`
- 响应 `200`：分页包，`items[]` 为 `{id, title, knowledgePointId, sedimentCount, updatedAt}`

#### `POST /api/cards`
- 鉴权：用户
- 请求：`{ "title": "洛必达三类陷阱", "knowledgePointId": 101, "summaryMd": "...", "sedimentIds": [5, 9] }`
- 响应 `201`：`{ "id": 3, "title": "...", "sedimentCount": 2 }`
- 特有错误：`GLEAN-4003`（同用户 title 重复）、`GLEAN-4005`（`sedimentIds` 中含非本人沉淀）、`GLEAN-6001`

#### `GET /api/cards/{cardId}`
- 鉴权：用户
- 响应 `200`：
```json
{ "id": 3, "title": "...", "knowledgePointId": 101, "summaryMd": "...",
  "items": [ { "sedimentId": 5, "role": "TYPICAL", "orderIndex": 0,
               "stemMd": "...", "methodMd": "...", "status": "confirmed" } ] }
```
- 特有错误：`GLEAN-4004`（卡片不存在时按 404 返回该码）

#### `PATCH /api/cards/{cardId}`
- 鉴权：用户
- 请求：`{ "title": "...", "summaryMd": "...", "knowledgePointId": 101 }`
- 响应 `200`：卡片完整对象
- 特有错误：`GLEAN-4003`

#### `DELETE /api/cards/{cardId}`
- 鉴权：用户
- 响应 `204`
- 说明：**只删卡片，不删沉淀**（铁律 4）。

#### `POST /api/cards/{cardId}/sediments`
- 鉴权：用户
- 请求：`{ "sedimentIds": [12, 13], "role": "DETAIL" }`
- 响应 `200`：`{ "cardId": 3, "added": [12, 13], "skipped": [] }`
- 特有错误：`GLEAN-4006`（`role=TYPICAL` 且已有 3 个典型题）、`GLEAN-4005`

#### `DELETE /api/cards/{cardId}/sediments/{sedimentId}`
- 鉴权：用户
- 响应 `204`
- 特有错误：`GLEAN-4004`

#### `POST /api/cards/suggest`（聚合建议）
- 鉴权：用户
- 请求：`{ "knowledgePointId": 101, "limit": 5 }`
- 响应 `200`：
```json
{ "suggestion": {
    "title": "洛必达法则的三类陷阱",
    "knowledgePointId": 101,
    "summaryMd": "建议概述 ...",
    "items": [ {"sedimentId": 5, "role": "TYPICAL", "reason": "覆盖最典型的 0/0 型"} ],
    "mergeablePairs": [ {"fromId": 5, "toId": 9, "reason": "题干高度相似"} ] } }
```
- 说明：
  - **先建议后确认**（PRD §4-M10）：本端点**不落库**，用户点「采纳」后调 `POST /api/cards`。
  - `mergeablePairs` 只做提示，合并动作必须走 `POST /api/cards/{id}/sediments` 或沉淀级合并接口。

---

### 5.7 复习（5 个）

#### `GET /api/reviews/due`
- 鉴权：用户
- 查询：`limit`（默认 20，上限 50）、`subject`
- 响应 `200`：
```json
{ "items": [ { "reviewItemId": 12, "sedimentId": 5, "knowledgePointId": 101,
  "stemMd": "...", "methodMd": "...", "dueAt": "...", "intervalDays": 3,
  "lastMastery": 2, "imageAvailable": false } ],
  "totalDue": 7 }
```
- 说明：
  - 排序：`dueAt asc`，最多 `limit` 条。
  - `imageAvailable=false` 表示原图已过 10 天清理（PRD §5-F5：**原图过期仍完整可用**，因为 `stemMd` 是快照）。
- **钉住规则**：该页存在 `status="confirmed"` 且 `deleted_at IS NULL` 的沉淀时，原图**钉住不清理**；判定只看「有没有已确认沉淀」，与题数、时间无关。清理只删磁盘文件，`page` 行与 `image_path` 保留——过期与否靠文件是否存在判定，不新增列（v1.12）。
  - **零沉淀**时返回 `items=[]`、`totalDue=0`，前端展示「去解题」引导（不是错误）。

#### `POST /api/reviews/sessions`
- 鉴权：用户
- 请求：`{ "limit": 20, "subject": "MATH" }`
- 响应 `201`：`{ "id": 4, "itemCount": 7, "items": [ ...同 due 的 items... ] }`
- 说明：会话开始时**快照**题目集合，中途新到期的题不加入本会话。

#### `POST /api/reviews/sessions/{sessionId}/records`
- 鉴权：用户
- 请求：`{ "reviewItemId": 12, "result": "GOOD", "elapsedMs": 42000 }`
- 响应 `200`：
```json
{ "reviewItemId": 12, "dueAt": "2026-11-13T09:00:00+08:00", "intervalDays": 4,
  "masteryBefore": 2, "masteryAfter": 2, "knowledgePointId": 101,
  "session": { "doneCount": 3, "itemCount": 7 } }
```
- 特有错误：`GLEAN-5001`（复习项不存在/不属于本人）、`GLEAN-5002`（result 非法）、`GLEAN-5003`（会话已结束）

#### `GET /api/reviews/sessions/{sessionId}`
- 鉴权：用户
- 响应 `200`：`{id, itemCount, doneCount, startedAt, endedAt, records:[...]}`

#### `GET /api/reviews/stats`
- 鉴权：用户
- 响应 `200`：
```json
{ "dueToday": 7, "learnedTotal": 42, "masteryDistribution": {"0":5,"1":10,"2":20,"3":7},
  "streakDays": 3, "nextDueAt": "..." }
```

---

### 5.8 公共库（3 个，只读，**仅 ADMIN**）

> v1.26 起本节三个端点的鉴权由「公开」收紧为 `role=ADMIN`（A108）：匿名 `401 GLEAN-1001`、普通用户 `403 GLEAN-1006`。**前端影响**：主站不得再向普通用户展示「公共库」页签，公共库管理能力改由管理台承接（见 §5.10）。

#### `GET /api/public/knowledge-points`
- 鉴权：管理员（ADMIN）
- 查询：`subject`、`level`、`parentId`、`page`、`size`
- 响应 `200`：分页包，`items[]` 为 `{id, code, name, subject, level, parentId}`

#### `GET /api/public/knowledge-points/{knowledgePointId}`
- 鉴权：管理员（ADMIN）
- 响应 `200`：`{id, code, name, subject, level, descriptionMd, aliases, prereqIds:[], relatedIds:[], publicQuestionCount}`
- 特有错误：`GLEAN-6001`

#### `GET /api/public/questions/{publicQuestionId}`
- 鉴权：管理员（ADMIN）
- 响应 `200`：`{id, knowledgePointId, subject, stemMd, solutionMd, answer, methodMd, pitfallsMd, difficulty, provenance}`
- 特有错误：`GLEAN-6001`

> 公共库**无任何写端点**（铁律 5）；内容由后台手工入库（PRD §7.3 冷启动）。
>
> **公共库没有 tree 端点**：`GET /api/public/knowledge-points` 只给分页平铺列表（`items[]` 含 `parentId`）。前端要树形就一次取全量（`size` 上限 100，首批规模 ≤100 点足够）在客户端按 `parentId` 组装；超过 100 点时再新增 tree 端点（属新增端点，须升版本号）。

---

### 5.9 文件、任务、用量、追溯、导出、元数据与个人统计（8 个）

#### `GET /api/files/{kind}/{id}`
- 鉴权：用户（文件归属校验）
- 参数：`kind` ∈ `page` \| `crop`；`id` 为对应业务对象 id（**`kind=page` → `pageId`；`kind=crop` → `questionId`**）
- 响应 `200`：二进制（`Content-Type: image/jpeg|png|webp`，`Cache-Control: private, max-age=86400`）
- 特有错误：`GLEAN-2006`（对象不存在）、`GLEAN-1006`、`GLEAN-2001`（原图已过期清理，此时 `details.expired=true`）
- 说明：**必须带 Bearer**；前端用 `fetch` 取 blob 再 `URL.createObjectURL`（铁律见 §0.9）。

#### `GET /api/jobs/{jobId}`
- 鉴权：用户
- 响应 `200`：
```json
{ "id": 77, "type": "SEDIMENT_EXTRACT", "status": "done",
  "result": { "sedimentId": 8, "status": "pending", "gatePassed": true },
  "errorMessage": null, "attempts": 1, "createdAt": "...", "finishedAt": "..." }
```
- 特有错误：`GLEAN-2006`（job 不存在，按 404）；`GLEAN-1006`（越权）
- 说明：前端轮询间隔 **1s**，总上限 **90s**；超时视为抽取失败但**不影响已完成的解答**。

#### `GET /api/usage/summary`
- 鉴权：用户
- 查询：`from`、`to`（默认近 30 天）
- 响应 `200`：
```json
{ "from": "2026-10-10", "to": "2026-11-09",
  "totalCalls": 128, "totalTokensIn": 152000, "totalTokensOut": 48000,
  "estimatedCostCny": 6.42,
  "byPurpose": [ {"purpose":"SOLVE","calls":60,"costCny":3.10} ] }
```
- 说明：**只做成本观测，不做限额与拦截**（PRD §4-M15 明确不做计费额度）。

#### `GET /api/trace/messages/{messageId}`
- 鉴权：用户
- 响应 `200`：
```json
{ "messageId": 401, "model": "deepseek-v4.1-flash", "tokensIn": 1200, "tokensOut": 380,
  "latencyMs": 8300, "sources": [ {"type":"method","id":7,"title":"MATH.CALC.LIMIT.EQUIV","used":false},
                                {"type":"publicQuestion","id":7,"title":"...","used":true},
                                {"type":"sediment","id":5,"title":"...","used":false} ],
  "quality": {"symbolCheck":null,"optionCheck":null,"multiSolveConsistent":null,"passed":null} }
```
- 说明：PRD §4-M15「来源可查」的最小实现；`used=false` 表示召回了但未被引用。
- **`type="method"`（v1.17）**：P2 注入的**公共库方法层摘要**（`public_question.method_md`），`id` = 该公共题 id，`title` = 其所属知识点 `code`。注入受 `glean.ai.method-injection.enabled` 控制（默认关）；关时该类型不出现，`sources` 可能为空数组。方法摘要按所有者裁定「默认采信未复核」，前端展示时应标注「未复核」。

#### `GET /api/export`
- 鉴权：用户
- 查询：`format`（`json` 默认 \| `md`）、`subject`
- 响应 `200`：`application/json` 或 `text/markdown`，`Content-Disposition: attachment`
- 说明：导出全部个人沉淀 + 卡片（PRD §4-M14）；**不导出原图**。

#### `GET /api/meta/enums`
- 鉴权：公开
- 响应 `200`：`{ "subject": ["MATH","NETWORK"], "solveState": [...], ... }`；实现**可**额外返回 `labels` 对象（枚举键 → 中文标签，如 `{"solveState":{"pending":"待解答"}}`），前端**可选**使用，缺失时回退本地映射。
- 说明：供前端开发期做一致性自检（`pnpm check:enums`），其余枚举**生产可由前端静态维护**。
- **`subject` 例外（v1.33）**：必须由学科词表（§3.20）的 `ACTIVE` 项按 `sortOrder` 生成，不得硬编码；`labels.subject` 同源取 `label`。理由：v1.26 起学科以词表为准，若 `/enums` 另给一份名单就会出现两套真相（实测实现仍硬编码 `[MATH, NETWORK]`，已派 A129）
- **`solveState` 与 `gateRule` 必须与 §4.1 逐字一致（v1.34）**：`solveState` 必须含 `invalid`（六值）；`gateRule` 必须是**十个**取值（`confidence`/`solutionDepth`/`methodPresent`/`errorCauseEvidence` + `solvability`/`answerUniqueness`/`answerOptionConsistency`/`noSolutionClaim` + `finalAnswerWellFormed`/`answerBodyConsistency`）。**v1.34 实测曾漏 `invalid` 与四条可选规则（5 值 / 4 值），A130 已补齐；A135（v1.39）再把 `gateRule` 补到十值（实测 6 值 / 10 值）**，并有契约驱动用例 `demo/src/test/java/com/glean/m2/EnumContractTest.java` 从本文 §4.1 解析期望集合逐一比对（找不到契约文件时跳过而非失败）。前端开发期自检仍以 §4.1 为裁判：`/enums` 与 §4.1 不一致时，先怀疑实现，不要改断言。

#### `GET /api/meta/subjects` （v1.29）
- 鉴权：用户（**不需要 ADMIN**；与 §5.10 的 `/api/admin/subjects` 区分——本端点只读、只返回 `ACTIVE`）
- 响应 `200`：

```json
[ { "code": "MATH", "label": "高等数学", "questionCount": 40, "sortOrder": 10 },
  { "code": "NETWORK", "label": "计算机网络", "questionCount": 0, "sortOrder": 20 } ]
```

- 说明：供建页与「改学科」下拉框使用。按 `sortOrder` 升序；**非 `ACTIVE` 一律不返回**。前端**不得写死**学科列表（v1.26 起学科以词表为准）。

#### `GET /api/me/stats` （v1.29）
- 鉴权：用户
- 响应 `200`：

```json
{ "questions": { "total": 128, "solved": 96 },
  "sediments": { "total": 74, "pending": 3, "confirmed": 68 },
  "cards": { "total": 12 },
  "reviews": { "dueToday": 5, "completed7d": 33 },
  "mastery": { "touched": 21, "mastered": 6 },
  "active": { "streakDays": 4, "days7d": 5 } }
```

- 说明：「我的」页**唯一**数据来源。全部为派生统计，按当前用户实时算，**不建缓存表**；空账号返回全零对象（**不返回 `null`、不 404**）。`mastery.mastered` 口径见 §4.2（`mastery=3`）。

---

### 5.10 管理台（10 个，**仅 ADMIN**）

> 权限：本组全部端点要求 `role=ADMIN`（A106/A108）。匿名 → `401 GLEAN-1001`；普通用户 → `403 GLEAN-1006`。
> 成本纪律：`estimatedCostCny` 直接聚合 `llm_call_log.cost_cny`，而单价仍是 DeepSeek 官方价、实际走百炼（A41 未做）→ **任何展示成本的界面必须与 `costNote` 同屏**，禁止单独展示金额。
> 本组**包含** CSV 导入三端点（`import/preview`、`import`、`import/{batchId}/rollback`；v1.27 起入契约，审计表迁移 `V14`），故本组小计 10 个。

#### `GET /api/admin/stats`
- 鉴权：管理员（ADMIN）
- 查询：`from`、`to`（`yyyy-MM-dd`，可选；默认近 30 天，按 `Asia/Shanghai` 切天）
- 响应 `200`：
```json
{ "range": { "from": "2026-10-30", "to": "2026-11-28" },
  "totalCalls": 1235, "totalTokensIn": 812345, "totalTokensOut": 456789,
  "estimatedCostCny": 2.3456, "costNote": "估算·价目未校准",
  "byPurpose": [ { "purpose": "SOLVE", "calls": 420, "tokensIn": 120000, "tokensOut": 80000, "estimatedCostCny": 1.23 } ],
  "byDay": [ { "date": "2026-11-28", "calls": 37, "tokensIn": 9000, "tokensOut": 6000, "estimatedCostCny": 0.12 } ],
  "users": { "total": 301, "activeLast7d": 3 } }
```
- 说明：跨用户**聚合**，不含任何用户身份明细；`byPurpose[].purpose` 取值同 §4.1 `llmPurpose`；`costNote` 前端原文直出，不得改写成自己的措辞。

#### `GET /api/admin/public-questions`
- 鉴权：管理员（ADMIN）
- 查询：`page`、`size`、`subject`、`knowledgePointId`、`q`（题干 ILIKE 模糊）、`isActive`（`true`/`false`）、`verifiedBy`
- 响应 `200`：分页包（§2 统一形状），`items[]` 为：
```json
{ "id": 26, "knowledgePointId": 41, "knowledgePointCode": "MATH.CALC.LIMIT.EQUIV",
  "subject": "MATH", "stemMd": "…", "finalAnswer": "…", "difficulty": 3,
  "isActive": true, "verifiedBy": "assumed", "provenance": "{\"book\":\"…\"}",
  "sedimentRefCount": 3, "updatedAt": "2026-11-28T10:00:00+08:00" }
```
- 说明：`sedimentRefCount` = 个人沉淀正文中出现 `[公共题#{id}]` 引用标记的条数（与 §6.7 规则 6 同一口径，不是外键计数）；`provenance` 是**字符串**（DB `jsonb` 列原样序列化），前端按文本展示、不得当对象解析；`verifiedBy` 见 §4.1/v1.11 三态。

#### `PATCH /api/admin/public-questions/{publicQuestionId}`
- 鉴权：管理员（ADMIN）
- 请求：`{ "isActive": false }`（`isActive` 必填）
- 响应 `200`：更新后的行（同上一端点 `items[]` 形状）
- 特有错误：`GLEAN-6001`（公共题不存在）
- 说明：**幂等**——同值重复调用返回 `200` 与原值相同；只改 `is_active`，**不做物理删除**（口径 96「删除＝停用」）。

#### `GET /api/admin/subjects`
- 鉴权：管理员（ADMIN）
- 查询：`status`（`ACTIVE`/`PENDING`/`DISABLED`，可选）
- 响应 `200`：`{ "items": [ … ], "total": 2 }`，`items[]` 为 `{code, label, origin, status, sortOrder, questionCount, sedimentCount}`

#### `POST /api/admin/subjects/{code}/activate`
- 鉴权：管理员（ADMIN）
- 响应 `200`：单个 item（同上形状），`status` 变为 `ACTIVE`
- 特有错误：`GLEAN-2006`（`code` 不存在）。**注意**：学科词表项不属于「知识点/公共题不存在」的范围，故不复用 `GLEAN-6001`。

#### `POST /api/admin/subjects/{code}/disable`
- 鉴权：管理员（ADMIN）
- 响应 `200`：单个 item，`status` 变为 `DISABLED`
- 特有错误：`GLEAN-2006`
- 说明：停用后不再出现在学科下拉与 `GET /api/admin/subjects` 的默认筛选里，**历史数据不受影响**（`question.subject` 保留原 code）。

#### `POST /api/admin/subjects/{code}/merge`
- 鉴权：管理员（ADMIN）
- 请求：`{ "into": "MATH" }`（`into` 必须是已存在且 `ACTIVE` 的词表 code）
- 响应 `200`：`{ "code": "MODEL_KIN", "status": "DISABLED", "into": "MATH", "questionsRewritten": 1, "sedimentsRewritten": 0 }`
- 特有错误：`GLEAN-2006`（源 code 或 `into` 不存在）、`GLEAN-2009`（`into` 不是 ACTIVE）
- 说明：把源 code 的题目与沉淀改写到 `into`，源 code 置 `DISABLED` 但**不删行**（可回溯）；同 code 自合并应拒绝（否则等于无操作）。

#### `POST /api/admin/public-questions/import/preview`

- 鉴权：管理员（ADMIN）
- 请求：`multipart/form-data`，唯一字段 **`file`**（CSV，UTF-8，≤5 MB、≤2000 数据行）
- CSV 列（以 `docs/public-library/public_questions.csv` 真实文件为准）：`knowledge_point_code, subject, stem_md, solution_md, answer, method_md, pitfalls_md, difficulty, provenance, is_active`
  - **没有 `options_md` 列**（v1.27 口径）：选择题的选项从 `stem_md` 里提取字母；`answer` 必须写成 `选 X：<选项原文逐字>`，`X` 必须在提取到的选项内
  - `answer` 的别名 `final_answer` 也接受（兼容早期文档写法）
- 响应 `200`：
  `{ "batchId": 9, "filename": "a.csv", "sha256": "…", "totalRows": 2, "summary": { "new": 2, "update": 0, "unchanged": 0, "conflict": 0, "error": 0 }, "rows": [{ "lineNo": 2, "action": "insert", "kpCode": "MATH.CALC", "questionId": null, "message": null }], "status": "validated", "appliedAt": null, "reused": false }`
- 特有错误：`GLEAN-1002`（`file` 缺失或为空）、`GLEAN-2010`（文件 >5 MB 或数据行 >2000，`details.reason` 给出实际字节数/行数）
- 说明：**预检不写公共库**，只写 §3.21/§3.22 两张审计表；`reused=true` 表示同 `sha256` 已存在 `applied` 批次，此时返回**旧批次**而不新建。**v1.30（A117）**：同 `sha256` 若已有 `validated`（预检过但未执行）批次，服务端会**先删旧批次与其行、再建新批次**——同一份文件反复预检只会留最新一条审计；`applied` / `rolled_back` 历史不受影响，也不会被复用。

#### `POST /api/admin/public-questions/import`

- 鉴权：管理员（ADMIN）
- 请求：`{ "batchId": 9 }`（`batchId` 必填；缺失 → `GLEAN-1002`）
- 响应 `200`：`{ "batchId": 9, "status": "applied", "inserted": 2, "updated": 0, "skipped": 0, "errors": 0, "appliedAt": "2026-11-28T20:18:00+08:00" }`
- 幂等：请求的批次已是 `applied` → 返回它本身且计数**全零**（不重复写库）；同 `sha256` 已有别的 `applied` 批次 → 返回**那个**批次。**前端必须以响应里的 `batchId` 为准**，它可能不等于请求值。
- 特有错误：`GLEAN-2006`（批次不存在）、`GLEAN-2011`（批次状态不是 `validated`；或 `error_count > 0`，需先修 CSV 再重新预检）
- 说明：**单事务**，任一行失败整批回滚、批次保持 `validated`，所以没有「部分成功」。

#### `POST /api/admin/public-questions/import/{batchId}/rollback`

- 鉴权：管理员（ADMIN）
- 请求：查询参数 `force`（`true` / `false`，默认 `false`）
- 响应 `200`：`{ "batchId": 9, "status": "rolled_back", "deleted": 2, "deactivated": 0, "restored": 0, "partial": false }`
- 特有错误：`GLEAN-2006`（批次不存在）、`GLEAN-2011`（批次状态不是 `applied`；或已应用超过 24 小时且未带 `force=true`）
- 说明：按 `after_jsonb` 反向恢复；`partial=true` 表示期间有沉淀正文引用过这些题（标记 `[公共题#{id}]`），此时**只把被引用的题置 `is_active=false`**，不物理删除。

> **`summary` 语义（v1.28 校正）**：`summary` 是**五键** `{new, update, unchanged, conflict, error}`。`unchanged` ＝ 内容完全相同的跳过行；`conflict` ＝ 库内已是 `verified`、CSV 却要降级的行；**`error` 不含 `conflict`**（两者分别计数），而 §3.21 的 `error_count` **含** `conflict`（`error + conflict`）。
>
> **`rows[].action` 只有四值**：`insert` / `update` / `skip` / `error`；`conflict` 行落库时以 `action='error'` 记录，原因写在 `message`。
>
> **两层别混（v1.31）**：`summary.unchanged`（汇总层五键之一）与 `rows[].action='skip'`（行层四值之一）是**两个不同层级的字段**，不得互相替换、也不得互相校验；把「契约写 `skip`、实测 `unchanged`」当缺陷是误报。
>
> **CSV 单元格校验（预检即执行，后端 `PublicImportService`）**：`knowledge_point_code` 必须存在、`is_active=true` 且 `level=3`；`subject` 若给出须与知识点一致；`stem_md` 10–2000 字且**禁止出现** `\(` `\)` `\[` `\]`；`solution_md` ≥40 字；`answer` 必填（选择题须写成 `选 X：<选项原文逐字>`，`X` 必须在题面提取到的选项内）；`method_md` ≤300、`pitfalls_md` ≤120、`difficulty` ∈ 1–5；`provenance` 必须是 JSON 且**五键齐全**（`url`/`page`/`year` 可为 `null`，`source` 与 `verifiedBy` 必填）、`verifiedBy ∈ {pending, assumed, verified}`；库内已是 `verified` 而 CSV 降级 → `conflict`；同一知识点下题干 `md5` 重复 → `error`。

---

## 5.11 端点总数
认证 5 + 页面题目 13 + 求解追问 3 + 会话 3 + 沉淀 8 + 库与卡片 10 + 复习 5 + 公共库 3 + 其他 8 + 管理台 10（含导入 3）= **68 个端点**。

> v1.29 新增 3 个：`PATCH /api/questions/{questionId}/subject`（页面题目组）、`GET /api/meta/subjects`、`GET /api/me/stats`（其他组）。

---

## 6. SSE 协议（逐字锁死）

### 6.1 传输

| 项 | 约定 |
|---|---|
| 请求方法 | `POST`（**不用 EventSource**，因为它不支持 POST 与自定义头） |
| 请求头 | `Accept: text/event-stream`、`Content-Type: application/json`、`Authorization: Bearer <token>` |
| 响应头 | `Content-Type: text/event-stream; charset=utf-8`、`Cache-Control: no-cache`、`X-Accel-Buffering: no`（Nginx 必须关缓冲） |
| 帧格式 | `event: <name>\n` + `data: <json>\n\n`（`data` 为**单行** JSON，不含内部换行） |
| 心跳 | `: ping\n\n`（注释行）每 **15s** 一次，用于保活与探测断连 |
| 超时 | 服务端 `SseEmitter` 超时 **10 分钟**；前端无数据 30s 视为异常 |

### 6.2 事件总表（6 个，名称逐字固定；另有 1 条心跳注释，不是事件）

| 事件名 | 何时发 | 载荷键（**只允许这些键**） |
|---|---|---|
| `meta` | 流开始，**第一帧** | `sessionId`, `messageId`, `questionId`, `intent` |
| `status` | 阶段切换 | `stage` |
| `delta` | 文本增量 | `text` |
| `need_clarify` | 指代不明/信息不足 | `question`, `options` |
| `done` | 正常结束，**最后一帧** | `messageId`, `usage{tokensIn,tokensOut}`, `jobId` |
| `error` | 流中断 | `code`, `message` |
| `: ping` | 每 15s | 无（注释行，不是事件） |

### 6.3 各事件详解

#### `meta`
```
event: meta
data: {"sessionId":88,"messageId":401,"questionId":31,"intent":"NEW_SOLVE"}
```
- `intent` ∈ `NEW_SOLVE` \| `FOLLOWUP` \| `REVIEW` \| `CHAT`。
- `questionId` 在 `CHAT` 会话中为 `null`。
- **前端必须在收到 `meta` 后才把流式气泡挂到具体会话/题目上**（此前先挂到临时占位）。

#### `status`
```
event: status
data: {"stage":"retrieving"}
```
- `stage` ∈ `retrieving`（召回中）\| `solving`（作答中）\| `selfcheck`（自检中）。
- 前端用 `stage` 切换骨架文案；**不得**用它推断进度百分比。

#### `delta`
```
event: delta
data: {"text":"由洛必达法则，"}
```
- 增量文本，可能是**半个 Markdown 标记**（如 `**`、`$`），前端必须做「闭合成对符号」的容错渲染（见前端说明 §6.4）。
- 累计文本 = 所有 `delta.text` 顺序拼接，**不得**在服务端重发全文。

#### `need_clarify`
```
event: need_clarify
data: {"question":"你说的是第 2 题的哪一步？","options":["求导那步","代入那步"]}
```
- 发出后服务端**关闭流**（不跟 `done`）。
- 前端把 `question` 渲染成一条 `status="clarify"` 的消息，用户回答后**再发一次** `POST /api/sessions/{id}/messages`（PRD §5-F2：指代失败要反问不猜）。
- `options` 可为 `null`。

#### `done`
```
event: done
data: {"messageId":401,"usage":{"tokensIn":1200,"tokensOut":380},"jobId":77}
```
- `jobId` 可为 `null`，且**只有两种成因**（v1.18）：
  1. `session.mode=CHAT`（闲聊一定为 `null`，因为闲聊不进沉淀，AC-07）；
  2. `session.mode=SOLVE` 且本题被判**作废**（`solveState=invalid`，即题面经复核确认不足）——此时不入队抽取，也就没有 job。
  因此 **`jobId=null` 不等于「后端忘了建任务」，也不等于「抽取失败」**：`mode=SOLVE` 收到 `null` 时，前端应 `GET /api/questions/{questionId}` 读 `solveState` 与 `errorMessage` 再决定 UI，**不要**当作"正在抽取"去等待或重试。
- 前端收到 `done` 后才允许：① 把消息状态置 `done`；② 当 `jobId` **非 `null`** 时开始轮询 `GET /api/jobs/{jobId}`。

#### `error`
```
event: error
data: {"code":"GLEAN-3005","message":"模型响应超时，请重试"}
```
- 发出后服务端关闭流。
- 前端把已收到的 `delta` 文本**保留**并标记该消息 `status="failed"`（不要清空，用户可能已读了一部分）。

### 6.4 错误的两种形态（必须区分）

| 时机 | 形式 |
|---|---|
| **首个字节发出前**（鉴权失败、参数错、并发冲突、题目不存在、题目已结束 `3002`、题目已作废 `invalid`） | 普通 HTTP `4xx` + JSON 错误包（§2.4），**不建立 SSE** |
| **流已开始后**（上游超时、限流、上下文超长） | `error` 事件 + 正常关闭 |

前端据此判断：`response.ok === false` 则按 HTTP 错误处理；`response.ok === true` 则不解析 JSON，直接进流解析器。

**错误响应一律是 `application/json`，与请求的 `Accept` 无关（v1.32）**：客户端只发 `Accept: text/event-stream` 时，首字节前的失败也必须拿到完整 JSON 错误包（四键 `code/message/details/traceId`），不得是空体、不得是 `500`。前端据此可以删掉「空体 500」这类兜底分支。

### 6.5 断线语义

- **不续传**：连接断开后不能恢复同一流。
- 服务端在 `finally` 中：若消息仍 `streaming` → 置 `failed`，`question.solveState` 置 `failed`。
- 前端刷新后：依 `GET /api/questions/{id}` 的 `solveState` 决定 UI（`running` 但无流 = 异常残留，前端调 `retry` 或提示）。
- 前端主动取消：`AbortController.abort()`；服务端收到 `AsyncRequestNotUsableException` 后同样走上面的 `finally` 清理。

### 6.6 一次完整求解的帧序列（示例）

```
event: meta
data: {"sessionId":88,"messageId":401,"questionId":31,"intent":"NEW_SOLVE"}

event: status
data: {"stage":"retrieving"}

event: status
data: {"stage":"solving"}

event: delta
data: {"text":"令 $f(x)=\\frac{\\sin x}{x}$，"}

event: delta
data: {"text":"由洛必达法则，"}

: ping

event: delta
data: {"text":"$\\lim_{x\\to0}\\frac{\\cos x}{1}=1$。"}

event: status
data: {"stage":"selfcheck"}

event: done
data: {"messageId":401,"usage":{"tokensIn":1200,"tokensOut":380},"jobId":77}
```

### 6.7 客户端解析规则（前端必须严格遵守）

1. 用 `TextDecoder` 流式解码，**保留跨 chunk 的残余字符串**。
2. 以 `\n\n` 切帧（兼容 `\r\n\r\n`）；**不完整尾部留在缓冲区**。
3. 每帧内：以 `:` 开头的行是注释（心跳），忽略；`event:` 行取事件名；`data:` 行取内容并 `JSON.parse`。
4. `JSON.parse` 失败 → 该帧丢弃并记录 `console.warn`，**不得**中断整个流。
5. 收到 `done` / `error` / `need_clarify` 后主动 `cancel()` reader。
6. `delta` 文本中会出现来源标记 `[公共题#{id}]` / `[我的沉淀#{id}]` / `[联网·未核验]`：后端**原样透传，不得改写、拼接或剥离**；前端负责渲染为可点角标（`[联网·未核验]` 渲染为「未核验」警示标）。渲染失败时退化为原样文本，**不得吞掉标记**。

---

## 7. 错误码总表（42 个）

> 前端动作列是本契约的一部分：前端必须按此行为处理，不得自行发挥。
> 全部错误均为 `{code,message,details,traceId}` 结构。

### 7.1 认证与权限（1xxx）

| 码 | HTTP | 含义 | 前端动作 |
|---|---|---|---|
| `GLEAN-1001` | 401 | 未登录或缺少令牌 | 跳登录页 |
| `GLEAN-1002` | 401 | access token 已过期 | **静默刷新一次并重放**；失败则跳登录 |
| `GLEAN-1003` | 401 | 用户名或密码错误 | 提示，不跳转 |
| `GLEAN-1004` | 409 | 用户名已存在 | 提示换名 |
| `GLEAN-1005` | 401 | 刷新令牌无效/过期/已轮换 | 清本地态，跳登录，**不重试** |
| `GLEAN-1006` | 403 | 越权访问他人资源 | 提示并回到列表 |

### 7.2 页面与题目（2xxx）

| 码 | HTTP | 含义 | 前端动作 |
|---|---|---|---|
| `GLEAN-2001` | 400 | 图片格式不支持；**或原图/裁剪图已过保留期被清理**（此时 `details.expired=true`） | 前者提示仅支持 jpg/png/webp；后者提示「原图已过期」并改用快照（`stemMd`）显示，不报错 |
| `GLEAN-2002` | 413 | 图片过大 | 提示压缩后重传 |
| `GLEAN-2003` | **201（软降级）** | 未识别到题目：页面仍创建（见 §5.2） | 不报错，按 `needs_review` 渲染并引导手动框选 |
| `GLEAN-2004` | 422 | 重拆仍失败需人工（**仅 reparse/evaluate 路径**，页面已存在） | 展示 `details.suggest`，保留页面并引导框选 |
| `GLEAN-2005` | **201（软降级）** | 题目数超上限（>10）：页面仍创建 | 不报错，展示 `detectNote` 并引导框选前 10 题 |
| `GLEAN-2006` | 404 | 题目/页面不存在 | 回列表并刷新 |
| `GLEAN-2007` | 409 | 幂等键冲突 | 换新 `Idempotency-Key` 重试一次 |
| `GLEAN-2008` | 409 | 合并非法（跨页/同 id/含已解答题未确认） | 提示具体原因，弹二次确认 |
| `GLEAN-2009` | 400 | 拆分/框选参数非法，或框选区域无法识别（此时 `details.reason` 给可操作提示，如「无法识别框选区域，请手动输入题面」） | 提示重选区域；带 `stemMd` 重发可绕过 |
| `GLEAN-2010` | 400 | 导入文件或内容非法（>5 MB、>2000 行、CSV 结构不可解析） | 按 `details.reason` 改文件后重新预检 |
| `GLEAN-2011` | 409 | 导入批次状态不允许该操作（error/conflict 未修就要执行、非 `applied` 想回滚、超 24 小时未带 `force=true`） | 先改 CSV 重新预检；回滚超 24 小时带 `?force=true` |

#### 7.2.1 `detectNote` 固定文案（逐字固定，前端原文直出）

`detectNote` 是**用户可见文案**，前端不加工、直接显示（`web/src/components/PageResultPanel.vue:233`）。因此后端与提示词只能产出下列取值，不得改写措辞、不得追加 emoji、换行或标点：

| 触发场景 | `detectNote` 取值 | 同时的 `status` |
|---|---|---|
| `GLEAN-2003` 未识别到题目（§5.2 软降级） | `未识别到题目` | `needs_review` |
| `GLEAN-2005` 识别超过 10 题、页面只保留前 10 题（§5.2 软降级） | `已识别 {N} 题，超过 10 题上限，请框选前 10 题`（`{N}`＝实际识别题数，必须 >10） | `needs_review` |
| 模型拆题调用失败（超时 / 上游 5xx / JSON 解析失败，见 §5.2 软降级行） | `解析服务暂不可用，请手动框选或重新拆题` | `needs_review` |
| 识别正常 | `null` | `parsed` |

**本表是 `detectNote` 的唯一来源**：`prompts/split.md`（P1）的提示词示例与前端 mock fixture 必须逐字引用本表，不得自拟第三版措辞。`{N}` 由**模型**按实际识别题数写入（不得写「约 12 题」「十余题」这类模糊词）；后端只做格式校验（正则 `^已识别 \d+ 题，超过 10 题上限，请框选前 10 题$`），不符时回落为 `已识别 10 题以上，超过 10 题上限，请框选前 10 题`（兜底文案本身不满足该正则，属**预期例外**：仅在 `{N}` 无法解析时使用，**不得对兜底文案再做二次校验**）。

**采信前置条件（不准无条件相信模型自报）**：模型自报的 `已识别 {N} 题…` 只有在本次响应**确实返回了 10 条题目**（说明 P1 按提示词做过截断）时才采信，并置 `needs_review`；返回条数 **< 10** 说明并未截断，模型的自报一律**忽略**，按 `status="parsed"` + `detectNote=null` 处理。实测依据：同一张只有 6 题的图，模型也会自称「已识别 10 题以上」（`docs/backend-ai-round-001.md` §6.3）。

### 7.3 会话与求解（3xxx）

| 码 | HTTP | 含义 | 前端动作 |
|---|---|---|---|
| `GLEAN-3001` | 404 | 会话不存在 | 新建会话 |
| `GLEAN-3002` | 409 | 会话已归档 / 题目已结束（需先 `retry`） | 提示不可继续；题目场景提示先重试 |
| `GLEAN-3003` | 429 | 已有求解在进行（`details.retryAfter`＝整数秒，同时返回 `Retry-After` 头） | 按 `details.retryAfter`（缺省 5 秒）倒计时；**不整体禁用界面** |
| `GLEAN-3004` | 200(SSE) | 指代不明，需澄清 | 渲染 `need_clarify` 气泡 |
| `GLEAN-3005` | 504(SSE) | 上游模型超时 | 保留已收文本，提供「重试」 |
| `GLEAN-3006` | 429(SSE) | 上游限流 | 提示稍后重试，退避 5s |
| `GLEAN-3007` | 413(SSE) | 上下文超长 | 提示「追问太多，请新开会话」 |
| `GLEAN-3008` | —(SSE) | 流已被客户端关闭 | 无需处理（正常取消） |

### 7.4 沉淀与卡片（4xxx）

| 码 | HTTP | 含义 | 前端动作 |
|---|---|---|---|
| `GLEAN-4001` | 404 | 沉淀不存在 | 回列表 |
| `GLEAN-4002` | 409 | 沉淀状态不允许该操作 | 刷新后按新状态展示 |
| `GLEAN-4003` | 409 | 卡片标题重复 | 提示改名 |
| `GLEAN-4004` | 404 | 卡片或成员不存在 | 刷新卡片 |
| `GLEAN-4005` | 403 | 含非本人的沉淀 | 过滤后重试 |
| `GLEAN-4006` | 409 | 典型题已有 3 个 / 拆分冷却中（24h） | 展示 `details.reason` |
| `GLEAN-4007` | 422 | 闸门未通过，不允许直接确认 | 引导先编辑修正 |

### 7.5 复习（5xxx）

| 码 | HTTP | 含义 | 前端动作 |
|---|---|---|---|
| `GLEAN-5001` | 404 | 复习项不存在或不属于本人 | 刷新清单 |
| `GLEAN-5002` | 400 | `result` 取值非法 | 修 bug，上报 |
| `GLEAN-5003` | 409 | 复习会话已结束 | 结束本轮，回统计页 |

### 7.6 公共库（6xxx）

| 码 | HTTP | 含义 | 前端动作 |
|---|---|---|---|
| `GLEAN-6001` | 404 | 知识点或公共题不存在/已下架 | 展示「未挂载」态 |
| `GLEAN-6002` | 405 | 公共库只读（误调用写方法） | 修 bug，上报 |

### 7.7 系统（9xxx）

| 码 | HTTP | 含义 | 前端动作 |
|---|---|---|---|
| `GLEAN-9001` | 400 | 参数校验失败（`details.fields`） | 在表单字段旁展示 |
| `GLEAN-9002` | 500 | 未预期异常 | 提示并展示 `traceId` |
| `GLEAN-9003` | 409 | 乐观锁版本冲突 | 重新拉取再让用户重试 |
| `GLEAN-9004` | 429 | 触发限流 | 按 `Retry-After` 退避 |
| `GLEAN-9005` | 503 | 功能未开通/维护中 | 提示稍后 |

---

## 8. 联调里程碑（两端按此对齐）

### M1「能发题、能出解」（最小闭环）

**后端交付**：
- 表：`app_user`、`refresh_token`、`page`、`question`、`session`、`message`、`llm_call_log`、`async_job`、`idempotency_record`
- 端点：5 个认证 + `POST /api/pages` + `GET /api/pages/{id}` + `GET /api/questions/{id}` + `POST /api/questions/{id}/solve`(SSE) + `GET /api/files/{kind}/{id}` + `GET /api/jobs/{id}` + 三个纠错动作四条：`POST /api/pages/{id}/reparse`、`POST /api/pages/{id}/questions/merge`、`POST /api/pages/{id}/crop`（空页补题）、`POST /api/questions/{id}/crop`
- 模型：视觉（Qwen-VL）拆题 + 文本（DeepSeek）单题流式解答

**前端交付**：
- 登录/注册页 + `request.ts`（含 1002 单飞刷新）
- 工作台：粘贴/拖拽/拍照三入口 + 上传 + 题目列表 + 流式解答区（含 `status` 骨架、`delta` 增量、`need_clarify`、`error`）

**验收口径**：
1. 上传一张含 **3 道数学题** 的截图 → 返回 `questionCount=3`，题目文本正确、顺序正确。
2. 逐题点「解答」→ 每题都能流式出完整解，`done` 后 `usage` 有值。
3. 断网/刷新后重进 → `solveState` 与现实一致（`done` 的题不重跑）。
4. 未登录访问 `/api/questions` → `GLEAN-1001`。
5. access 过期 → 前端静默刷新并重放成功，用户无感。
6. 一页拆出 0 题（`GLEAN-2003` 软降级）或超 10 题（`GLEAN-2005` 软降级）→ 仍是 `201` + `status="needs_review"` + `detectNote`；此时用 `POST /api/pages/{pageId}/crop` 框出第一题 → `201` 返回 `question`，该页 `status` 转 `parsed`。

### M2「能沉淀、能维护」

**后端交付**：
- 表：`sediment`、`knowledge_point`、`public_question`、`card`、`card_sediment`
- 端点：沉淀 8 个 + 库与卡片 9 个 + 公共库 3 个
- 异步：`SEDIMENT_EXTRACT` 任务、质量闸门（三重自检）、embedding 生成

**前端交付**：
- 沉淀详情/编辑/确认、待定区、个人库树（含公共骨架影子）、卡片增删改与成员管理

**验收口径**：
1. 一题解答完成后 ≤90s 内出现沉淀（`draft` 或 `pending`）。
2. 闸门不通过的沉淀**只进待定区**，不出现在正式库。
3. 用户改错因后 `errorCauseSource` 变 `USER_EDIT` 且不再被系统覆盖。
4. 卡片只引用沉淀、不复制正文；删除卡片后沉淀仍在。
5. 公共库无写端点（`GLEAN-6002`）。

### M3「能复习、能追溯」

**后端交付**：
- 表：`review_item`、`review_session`、`review_record`、`mastery`、`knowledge_point_edge`
- 端点：复习 5 个 + `GET /api/usage/summary` + `GET /api/trace/messages/{id}` + `GET /api/export`
- 定时任务：原图 10 天清理、软删 7 天物理清除

**前端交付**：
- 复习清单/会话/结果回写、个人统计、导出入口

**验收口径**：
1. 确认沉淀后自动生成 `review_item`，`dueAt` 为次日。
2. 答完一轮 `result` 回写，`dueAt` 与 `intervalDays` 变化符合算法。
3. 原图被清理后复习页仍能完整显示（`stemMd` 快照），`imageAvailable=false`。
4. 零沉淀用户进复习页 → 空态引导「去解题」，不报错。
5. `GET /api/trace/messages/{id}` 能列出该次回答引用过的来源。

---

### 收尾冻结（v1.40，2026-11-30）

M1–M4 里程碑全部达成，并逐轮核过代码、库、活体与自跑测试。**冻结声明**：

1. **范围**：68 个端点、22 张表、42 个错误码、`gate_report.rule` 十个取值、`/enums` 与 §4.1 逐字一致（由 `EnumContractTest` 守护）。此后只接受缺陷修复，不再扩功能。
2. **契约不声明什么**：本契约不声明「答案正确」。闸门只做**形式**检查（置信度、篇幅、方法、错因、可解性、答案唯一性、选项一致性、无解声明、答案格式、答案与正文一致），正确性靠「触发式独立复核 + 人看」。界面上的「全部通过」不得被读成「答案已核对」。
3. **已知边界（均在文档里裁定为不做或不做本期）**：历史 `short_answer` 不回填；`card.origin=SUGGEST` 不落表（进程内指纹）；学科种子只有 `MATH`/`NETWORK`；复习漏斗暂不改造；单题 CRUD、学科管理页不做；`PAGE_ACK` 不计入模型调用统计。
4. **改动纪律不变**：仍按 §10 的修订纪律执行；本冻结不降低同步要求。
## 9. Mock 约定（前端先行）

- 开关：`VITE_USE_MOCK=true`（`.env.local`）。**默认 `false`**。
- 实现：`mock/server.mjs`（Node 内置 http，**无第三方依赖**），`pnpm dev:mock` 启动，端口 **5174**。
- Vite 代理：`/api → http://localhost:8080`（正常）；mock 模式下 `/api → http://localhost:5174`。
- 目录：
```
mock/
  server.mjs           # 路由分发 + SSE 模拟
  fixtures/
    auth.json          # 登录/me
    page-multi.json    # 一页 3 题的典型响应
    page-empty.json    # needs_review 场景
    questions.json
    sediments-pending.json
    library-tree.json
    cards.json
    reviews-due.json
    errors.json        # 各错误码示例响应
```
- SSE 模拟：`/api/questions/:id/solve` 返回 `text/event-stream`，按 §6.6 的帧序列每 120ms 发一帧，可用于验证前端解析器与中断逻辑。
- 数据形态：fixtures 必须**逐字复制**本文档的响应示例结构（含 `hasNext`、`traceId` 以外的全部键）。
- 切换真实后端：只改 `.env.local` 的 `VITE_USE_MOCK`；**代码中不得出现 `if (mock)` 分支**（全部走 `request.ts`）。

---

## 10. 变更记录

| 版本 | 日期 | 变更 | 影响 |
|---|---|---|---|
| v1.0 | 2026-11-09 | 首版：19 表 / 54 端点 / 6 SSE 事件 / 40 错误码 | B、C 均依赖 |
| v1.1 | 2026-11-19 | 响应 `frontend-open-issues.md` v1：`GLEAN-2003`/`GLEAN-2005` 明确为 201 软降级、`GLEAN-2004` 限定 reparse/evaluate、`GLEAN-3002` 含义扩展为「会话已归档 / 题目已结束」、`GLEAN-3003` 增 `details.retryAfter` 与 `Retry-After`、幂等重放须复用 `pageId`、修正「7 个 SSE 事件」笔误（3 处）；首次上传「拆题调用失败」明确为 201 软降级（CI-07） | B、C 同步升 v1.1 |
| v1.2 | 2026-11-20 | 响应 CI-11：新增 `POST /api/pages/{pageId}/crop`（空页/`needs_review` 页补题，此前无 `questionId` 可用）；端点 54→55、§5.2 11→12 | B、C 同步升 v1.2 |
| v1.3 | 2026-11-20 | 新增 §7.2.1 `detectNote` 固定文案表（唯一来源）；§6.7 新增解析规则 6：来源标记 `[公共题#{id}]`/`[我的沉淀#{id}]`/`[联网·未核验]` 后端原样透传 | B、C 同步升 v1.3 |
| v1.4 | 2026-11-20 | 响应 `backend-questions-001.md`：§4.1 补 `solveStyle`/`mergeStrategy` 两枚举与 `fileKind` 的 id 映射；`GET /api/files/{kind}/{id}` 的 404 码由 `GLEAN-9002` 改 `GLEAN-2006`；`GET /api/jobs/{id}` 404 明确用 `GLEAN-2006`；merge 请求补 `confirmDiscard`（缺省 false → `GLEAN-2008`）并明确 `mergedFrom` 非空区分于 split；crop/merge 成功后重算 `questionCount`；§2.6 幂等窗口 30 分钟、`replayed` 只在顶层、超时视为新请求；§7.2 `GLEAN-2001` 补双义（格式不支持 / 原图已过期 `details.expired=true`）；§7.2.1 兜底文案豁免正则 | B、C 同步升 v1.4 |
| v1.5 | 2026-11-20 | 响应 `backend-questions-002.md`：§2.2 `Idempotency-Key` 由「建议填」改**必填**（消除与 §2.6 的矛盾），§5.2 元信息行同步；§2.1 明确时间偏移可为 `Z` 或 `+08:00`，禁止字符串全等比较；§8 M1 ⑤「无感刷新」明确为**前端责任**（后端只保证 1002 与 refresh 轮换） | B、C 同步升 v1.5 |
| v1.6 | 2026-11-21 | 响应 `backend-ai-round-001.md` §6.3：§7.2.1 新增**采信前置条件**——模型自报「已识别 {N} 题」只有在本响应确实返回 10 条时才采信并置 `needs_review`，返回 <10 条一律忽略自报（按 `parsed` + `detectNote=null`）；补充说明该规则对 `POST /api/pages` 与 `reparse` 两条路径同样生效 | B、C 同步升 v1.6 |
| v1.7 | 2026-11-21 | 响应 `backend-m2-sediment-001.md`：§3.7 `gate_report` 的行格式从「`{rule, result, reason}` 数组」补齐**`rule` 四值枚举**（`confidence`/`solutionDepth`/`methodPresent`/`errorCauseEvidence`）与 `result` 两值（`pass`/`fail`）；§5.5 待定区示例里不存在的 `symbolCheck` 改为真实的 `confidence`；`confirm` 说明补「4 条全 `pass` 才算通过」 | B、C 同步升 v1.7 |
| v1.8 | 2026-11-21 | 响应 `backend-m2-round-002.md` / `frontend-todos-003-impl-001/002.md`：§5.2 `POST /api/questions/{questionId}/crop` 明确「**不新增题目**，返回同一 `id`，只替换裁切图与可选题面，`questionCount` 不变」（前端曾按「新增题」处理）；`GLEAN-2009` 语义扩展为「参数非法**或**框选区域无法识别，`details.reason` 给可操作提示」（页级 crop 与题级 crop 均已实现该分支）；§5.9 `GET /api/meta/enums` 允许额外返回 `labels` 对象（可选使用）；§5.8 补「公共库**无 tree 端点**，前端一次取全量后按 `parentId` 客户端组树，`size` 上限 100」 | B、C 同步升 v1.8 |
| v1.9 | 2026-11-21 | 响应 `backend-todos-004-impl-001.md` / `docs/public-library/verify.md`：§5.2 `skip` 特有错误补 `GLEAN-3002`（题目已 `done` 终态不可跳过，需先 `retry`）；§5.3 明确「指代不明不返回错误包，改发 `need_clarify` + 正常 `done`」，`GLEAN-3004` 降为语义占位、补 `GLEAN-3003` 到特有错误；§3.9 新增 `knowledge_point_edge` **方向语义**（`PREREQ` 的 `from_id`=前置、`to_id`=后继，`prereqIds` 反查；`RELATED` 无向） | B、C 同步升 v1.9 |
| v1.10 | 2026-11-22 | 响应 `frontend-todos-005-impl-002.md` §3.3：§5.5 明确「列表摘要**不含 `version`**、不含 `gateReport`」，`confirm` / `PATCH` 的 `version` **必须**取自 `GET /api/sediments/{sedimentId}`；用猜测值会稳定得到 `GLEAN-9003`，且 `details.version` 为服务端当前版本 | B、C 同步升 v1.10 |
| v1.11 | 2026-11-22 | 公共库复核流程改为**事后抽查**：§3.10 `public_question.provenance.verifiedBy` 由两态扩为三态 `pending` / `assumed` / `verified`。`assumed` = 未人工复核、按默认采信入库（当前 40 题全部），**不声称已复核**；`verified` 只由所有者手工签字产生；发现问题的题**下架**用 `is_active=false`，不改 `verifiedBy` | B、C 同步升 v1.11 |
| v1.12 | 2026-11-22 | 响应 `backend-todos-007-impl-001.md`：§3.7 `sediment` 新增列 `knowledge_point_names jsonb`（P4 原始名，仅用于重算 `knowledge_point_ids`，**不下发**，历史行为 `NULL`）；§5.5 明确原图清理的**钉住规则**（该页有 `confirmed` 且未删沉淀即钉住；只删文件、保留 `page` 行与 `image_path`，过期靠文件存在性判定而不加列） | B、C 同步升 v1.12 |
| v1.13 | 2026-11-22 | 响应 CI-13（`frontend-todos-008-impl-001.md` §5）：§5.5 `GET /api/sediments/pending` 的 `items[]` 明确为**精简 DTO `SedimentPendingItem`**（`id`/`stemMd`/`status`/`subject`/`confidence`/`gateReport` 六字段），**不是** `SedimentSummary`；其余摘要字段一律不下发。后端需补 `subject`（现缺，前端已按「缺就不显示」降级） | B、C 同步升 v1.13 |
| v1.14 | 2026-11-23 | 响应两个真实使用缺陷（`agent-todos-011.md` / `agent-todos-012.md`）：§3.7 `gate_report.rule` 增第五值 **`solvability`**（**可选**，仅当触发定向复核时出现；不出现＝未触发，前端必须按「四行」渲染）；§5.5 `confirm` 同步为「4 条常驻 + 可选第 5 条」。**`gate.min-confidence` 0.55→0.65 属服务端配置，不入契约**（前端不得据此推断闸门松紧）。另注：讲题正文结构可变（答案不再固定在最前），前端**不得**从正文提取答案或依赖小节顺序 | B、C 同步升 v1.14 |
| v1.15 | 2026-11-25 | 响应 `backend-todos-010-impl-001.md`（A56 可解性复核上线）：§3.7 `quality` 由固定四键改为**可扩展对象**——三重自检四项当前恒 `null`（占位，尚未实现），新增可选 `solvability` 子对象 `{trigger, solvable, reason, triedApproaches[]}`；§3.7 `gate_report` 补第五值 `solvability` 的**语义**（`fail` = 解答称条件不足但复核认为充分；`pass` = 复核确认题面确实不足，属题面问题），两者均不等于「答案正确」。渲染纪律：闸门一律按数组遍历、`rule` 取中文名、未知 `rule` 原样显示、不补空行 | B、C 同步升 v1.15 |
| v1.16 | 2026-11-25 | 响应 D2 裁决（`agent-todos-013.md` §3）：题目新增终态 **`solveState=invalid`**（题面经可解性复核确认不足 → 本题作废）。语义：不触发沉淀抽取、不写 `sediment`、不产生 `jobId`（个人库不会出现「这题缺条件」这类不可复习条目）；前端批量队列**跳过** `invalid` 题、进度按非 `invalid` 题数计；仍计入 `questionCount` 但不计入「待解答题数」。两条出路：`POST /api/questions/{id}/crop` 替换题面 → 回 `pending`；`POST /api/questions/{id}/skip` → `skipped`（幂等成功）。`retry` 对 `invalid` 返回 `GLEAN-3002`（重跑同一残题无意义）。§4.1/§4.3 枚举与状态机同步 | B、C 同步升 v1.16 |
| v1.17 | 2026-11-25 | 响应 A60 落地（`backend-todos-013-impl-001.md`）与 B42 裁决：§3.7 `refs` 的 `type` 枚举补 **`method`**（公共库方法层摘要，`title` 用知识点 `code`）并明确 `used` 键；§5.9 `GET /api/trace/messages/{id}` 的 `sources[]` 补 `type="method"` 示例与语义（受 `glean.ai.method-injection.enabled` 控制、默认关、关时不出现、展示须标「未复核」）。另附：该端点 `quality` 示例改为**当前真实取值**（四项恒 `null`，M1 起占位） | B、C 同步升 v1.17 |
| v1.18 | 2026-11-26 | 响应 `agent-todos-013-impl-002.md` §3.3 的真链路实测：明确 **`done.jobId=null` 只有两种成因**（① `CHAT`；② `SOLVE` 且本题 `solveState=invalid`），并写明「`null` 既不代表抽取失败、也不代表正在抽取」，`SOLVE` 收到 `null` 时前端须 `GET /api/questions/{id}` 读 `solveState`/`errorMessage`；轮询 `GET /api/jobs/{jobId}` 的前置条件改为「`jobId` 非 `null`」。§5.3 服务端流程同步补「作废不入队」例外。**背景**：v1.16 只写了「不产生 `jobId`」，没写它在 `done` 帧里表现为 `null`，导致验收判据把它误写成「`jobId` 非空」 | B、C 同步升 v1.18 |
| v1.19 | 2026-11-26 | 响应 `docs/agent-todos-016.md` 的两个实测缺陷：§3.7 `gate_report.rule` 增**第六值 `optionCheck`**（可选；语义＝题面含选项但答案字母数与单选/多选判定不符，属**答案问题**，落 `draft` 而非 `invalid`），并写明 `solvability` 的触发判定**只看结论段**、不得对全文做关键词包含匹配。**背景**：真库 78 条沉淀中 `solvability` 只触发 5 次，其中真实案例 2/2 **全为假阳性**（正文「$e^x=0$，无解」「该选项不受约束，无法确定」被当成"声称条件不足"）；同轮另一道**单选题**答「(C)、(D)」而四条闸门全绿。前端 `RULE_LABEL` 与 `copy.ts` 需补 `optionCheck` →「答案唯一性」 | B、C 同步升 v1.19 |
| v1.20 | 2026-11-27 | 响应核实结论（`docs/agent-todos-017.md`）：**闸门规则改名 `optionCheck` → `answerUniqueness`**（中文名仍「答案唯一性」）。**原因**：`optionCheck` 与 §3.6 `message.quality.optionCheck`（三重自检的「选项回代」，M1 起恒 `null`）同名不同义，同处一份契约必然被两端之一读错。**影响**：① `gate_report.rule` 的第六值改名（六个取值不变）；② 存量数据一次性改写——真库 `sediment` 85 行中仅 4 行（`id=114/115/116/117`）携带该规则，迁移后两端只认 `answerUniqueness`，旧名不再下发；③ `message.quality` 内的 `optionCheck` **不改名、不实现、仍恒 `null`**（属 PRD §3.4 三重自检占位）。**同时提示**：该规则自身的 fail 语义未变（题面含选项、答案字母数 ≥2 且无多选信号 → 答案问题，落 `draft`） | B、C 同步升 v1.20 |
| v1.21 | 2026-11-27 | 响应实测缺陷（`docs/agent-todos-020.md` D-1）：§6.4「首个字节发出前的错误」举例补全为**鉴权失败、参数错、并发冲突、题目不存在、题目已结束 `3002`、题目已作废 `invalid`**——原文只是举例，实测中后端因「先声明 `produces=text/event-stream` 再做同步校验」导致**任何**首字节前业务异常都退化成 `500` 空体（前端回落 `GLEAN-9002`），契约侧仅补齐举例、不改语义（`3002` 仍是 409，见 §7.3）。**同时强调**：本条是硬要求，验收必须核对 status + content-type + body 三件，不能只看有没有 `@ExceptionHandler` | B、C 同步升 v1.21 |
| v1.22 | 2026-11-27 | 响应实测缺陷 D-3（`docs/agent-todos-021.md`）：**选择题「算对了但字母标错」无规则可拦**（`sediment 138`：结论 $M=b,m=c$ 正确、写「选 C」，而 C 是 $M=b,m=d$；当时四条闸门全 pass）。两处改动：① §3.7 `final_answer` 增**格式纪律**——选择题必须写成 `选 X：<该选项原文逐字抄写>`（非选择题不受限，前端按原样渲染不得解析）；② `gate_report.rule` 增**第七值 `answerOptionConsistency`**（可选；只读 `final_answer` 做逐字比对；未按格式书写时整条不出现并打计数日志；fail 属答案问题、落 `draft`）。**背景**：全库 93 条沉淀中选择题 13 道、答案含单一字母 9 条，用「结论子句 vs 选项原文」回扫只能高置信命中 4 条（约 44%），且历史 `final_answer` 里带选项原文的为 **0 条**——故必须先固定输出格式，规则才有覆盖面 | B、C 同步升 v1.22 |
| v1.23 | 2026-11-27 | 收尾两件事合并一个版本（`docs/agent-todos-022.md` + `docs/vision-quality-001.md`）：① **`gate_report.rule` 增第八值 `noSolutionClaim`**——解答结论声称「无解/题面自相矛盾/不存在」时置 `fail`，语义是「需人工确认」；这类结论不可自证，命中即落 `draft`，与 `solvability`（题面条件是否足够）分开记。背景：`sediment 142`（question 1741）把一次代数化简错误（丢 `−y'` 项、`+2x²` 写成 `−2x²`）推成「无解」，而可解性复核因**输入里带着原解答**而复述了同一个错误方程，两方一致判错。② `question` 增两个**只读**字段 `split_confidence` / `split_bbox`（识图阶段的每题置信度与原图相对位置，`null` 表示未提供），供前端提示「识别可能有误」与框选初始化，**不参与任何自动判定**。背景：P1 一直返回这两个信号，后端解析了 confidence 却无字段可落、bbox 从未解析，等于把「模型自陈的不确定」丢掉了 | B、C 同步升 v1.23 |
| v1.24 | 2026-11-28 | 校核 `backend-todos-023-impl-001/002/003` 与 `closeout-001-frontend-001/002` 五份交付后的**三处契约漂移**（实现已对、契约没跟）：① §5.2 `GET /api/questions` 的 `items[]` 示例补 `splitConfidence` / `splitBbox`（实现在 `PageService.listQuestions` 复用同一 `QuestionSummary`，v1.23 只写了页面响应那一处）；② §3.7 `quality.solvability` 形状补 `answer` 字段——A79 盲复核后会独立求解出一个答案摘要，前端只展示不解析；③ §5.5 `confirm` 说明由 v1.14 的「4 常驻 + 可选 `solvability`」更正为「4 常驻 + 4 可选」（`solvability` / `answerUniqueness` / `answerOptionConsistency` / `noSolutionClaim`），并明确「**全部出现且全部 `pass` 才算通过**、前端不得假定行数」 | B、C 同步升 v1.24 |
| v1.25 | 2026-11-28 | **身份模型收缩**（`PRD-产品功能蓝图.md` v1.1 决议，蓝图见 `docs/refactor-consolidated-001.md` §3）：① 取消「未登录访客」，角色由三类改为两类——**注册用户**（`Bearer`）与**管理员**（`Bearer` + `role=ADMIN`，仅 `/api/admin/**`）；② 匿名可访问面收缩为 `/api/auth/*` 与 `/actuator/health`；③ `/api/public/**` 目标为「仅管理员可读」，在此之前**暂保留匿名只读**，实现收紧时以本行为准；④ §3.1 `app_user` 说明改为「只存两类账号、无 guest 行、无匿名写路径」。**本版不含**：`app_user.role` 字段、`/api/admin/**` 端点、公共库管理写端点、学科词表（`subject` 表）——分别落在 v1.26（对话式 + `question.short_answer`）、v1.27（卡片 `origin` + `/api/me/stats`）、v1.28（admin）、v1.29（学科词表），见蓝图 §3 的版本路线 | B、C 同步升 v1.25 |
| v1.26 | 2026-11-28 | **管理台骨架入契约，追认已落地实现**（核实 `docs/backend-refactor-consolidated-001-impl-001.md` 与 `docs/refactor-consolidated-impl-001/002/003.md` 四份交付，并自查代码/库/测试）：① 新增 **§3.20 `subject` 学科词表**（`code`/`label`/`origin`/`status`/`sortOrder`）——表数 19 → **20**；② §3.1 `app_user` 增 **`role varchar(16)` 默认 `USER`**，且**角色读库**（`JwtAuthenticationFilter` 按库内 `role` 生成 `ROLE_ADMIN`/`ROLE_USER`，改角色无需重签 token）；③ §4.1 新增三个枚举 `userRole`/`subjectOrigin`/`subjectStatus`，并注明 `subject` 取值自此以词表为准；④ **新增 §5.10 管理台 7 个端点**（`GET /api/admin/stats`、`GET /api/admin/public-questions`、`PATCH /api/admin/public-questions/{id}`、`GET /api/admin/subjects` 与 `activate`/`disable`/`merge`），含 DTO 逐字形状与「成本必须与 `costNote` 同屏」纪律；端点总数 55 → **62**（原 §5.10 合计改为 §5.11）；⑤ **§5.8 公共库三个端点鉴权由「公开」改为 ADMIN**（A108 已实现：匿名 401、普通用户 403 `GLEAN-1006`）——铁律 6 同步改为「已收紧」；⑥ §5.1 `GET /api/auth/me` 响应增 **`role`**（⚠️ **实现尚未返回该字段**，`MeResponse.java` 只有 id/username/displayName/profile/profileCompleted/createdAt，已作为 A113 派发；前端暂时只能靠探测 `/api/admin/stats` 的 403 判定）。**本版不含**：CSV 导入三端点与两张审计表（`A110–A112`，迁移从 V14 起）；`page.source=TEXT`、文本建页入参、`question.short_answer`（对话式，落 v1.27）；`card.origin`、`GET /api/me/stats`（v1.28）；学科自动识别接线与 `GET /api/meta/subjects`、`PATCH /api/questions/{id}/subject`（v1.29） | B、C 同步升 v1.26 |


| v1.27 | 2026-11-28 | **公共库 CSV 导入入契约**（核实 `docs/backend-admin-import-001.md`、`docs/agent-todos-023-impl-001/002.md` 三份交付，并自查代码/库/测试）：① 新增 **§3.21 `public_import_batch`、§3.22 `public_import_row`**（导入批次与逐行留痕，`before/after` 快照支持回滚）——表数 20 → **22**；② §5.10 增**导入三端点**（`import/preview` multipart、`import`、`import/{batchId}/rollback`），管理台端点 7 → **10**，端点总数 62 → **65**；③ **A113 已落地**：§5.1 `role` 由「实现未返回」改为「已返回」（`MeResponse` 第七键，读库）；④ CSV 口径澄清：真实文件**无 `options_md` 列**，选择题校验＝「从 `stem_md` 提取选项字母 + `answer` 必须写成 `选 X：<选项原文逐字>`」，`final_answer` 作为 `answer` 别名接受；⑤ 幂等与状态机写明：`apply` 对已 `applied` 批次返回全零计数、同 `sha256` 复用旧批次（前端以响应 `batchId` 为准）、`rollback` 仅 `applied` 可回滚且超 24 小时需 `?force=true`、回滚遇沉淀引用时置 `is_active=false` 而非物理删；⑥ **遗留语义告示**：导入的「文件过大 / 批次状态不对」当前复用 `GLEAN-2009`（message 为「拆分或框选参数非法」，语义不贴），已派发 **A114** 新增 `GLEAN-2010`/`GLEAN-2011`，批准后 v1.28 收编，在此之前前端显示 `details.reason`。**本版不含**：`page.source=TEXT`、文本建页入参、`question.short_answer`（对话式，顺延 v1.28）；`card.origin`、`GET /api/me/stats`（v1.29）；学科自动识别接线与 `GET /api/meta/subjects`（v1.30） | B、C 同步升 v1.27 |
| v1.28 | 2026-11-28 | **导入错误码自立门户 + `summary` 形状校正**（核实 `docs/backend-todos-024-impl-001.md`、`docs/agent-todos-024-impl-001.md`，并自查代码行/库/测试）：① 新增 **`GLEAN-2010 IMPORT_INVALID`（400）** 与 **`GLEAN-2011 IMPORT_STATE_INVALID`（409）**，`PublicImportService` 六处 `SPLIT_CROP_INVALID` 全部替换（复查该文件 **0 残留**，crop/split 的 2009 用途一处未动）；错误码 40 → **42**；② **§5.10 导入 `summary` 校正为五键 `{new, update, unchanged, conflict, error}`**——v1.27 写成四键 `{new, update, skip, error}` 是**我的错**（照抄交付文档未核代码），并写明 `summary.error` 不含 `conflict`、而库内 `error_count` 含 `conflict`；③ §5.10 补「CSV 单元格校验」清单（`stem_md` 10–2000 且禁 `\(`/`\[`、`solution_md` ≥40、`provenance` 五键、`verifiedBy` 三值、`verified` 降级即 `conflict`、同知识点题干去重）；④ 三处「特有错误」由 `GLEAN-2009` 改为 2010/2011，v1.27 的「语义告示」段落撤销。**本版不含**：`page.source=TEXT`/`question.short_answer`（对话式 v1.29）、`card.origin`/`GET /api/me/stats`（v1.30）、学科自动识别接线（v1.31）、5 MB / 2000 行额度放宽（A116 待裁决） | B、C 同步升 v1.28 |
| v1.29 | 2026-11-28 | **对话式 / 卡片来源 / 个人统计 / 学科元数据入契约**（为统一派发批次 `docs/agent-todos-026.md` 锁字段）：① `POST /api/pages` 增 **`text` 入参**（≤4000 字，与 `file` **二选一**；无图时 `source=PASTE`），`page.image_path` 改为可空，两类冲突或超长 → `GLEAN-2009`；**并纠正 v1.27 的措辞**：文本建页用已有的 `PASTE`，**不引入 `TEXT` 值、无需迁移**；② `question` 增 **`short_answer`**（varchar(200)，`done` 时由服务端从 `final_answer` 抽首句，抽不出即 `null`）；③ `card` 增 **`origin`**（`MANUAL`/`SEDIMENT`/`SUGGEST`，服务端写入）+ §4.1 新增 `cardOrigin` 枚举；④ 新增 **`PATCH /api/questions/{questionId}/subject`**（用户改自己的学科，幂等，`GLEAN-2009` 非法/`GLEAN-2006` 不存在）；⑤ 新增 **`GET /api/meta/subjects`**（非管理员只读词表，仅 `ACTIVE`）；⑥ 新增 **`GET /api/me/stats`**（「我的」页唯一来源，六组派生统计，空账号返回全零对象）。端点 65 → **68**；§7 标题漏改的「40 个」一并纠正为 **42**。**本版不含**：学科自动识别接线（`SubjectResolver`，v1.30）、学科种子补到 10 项（等管理页验收）、导入额度放宽（A116 已裁决不放宽） | B、C 同步升 v1.29 |
| v1.30 | 2026-11-28 | **统一批次 026 追认（A117–A123）+ 三处过时表述纠正**（核实 `docs/backend-todos-026-impl-001.md`、`docs/agent-todos-026-impl-001.md`，并自查代码、库内数据、22:14 测试（74 例 / 0 失败 / 11 跳过）与活体探针）：① **A117 写入 §5.10 preview**——同 `sha256` 已有 `validated` 批次时先删旧批次与其行再建新批，同文件反复预检只留最新审计（实测 `smoke-good.csv` 6 次预检后仅存 1 条 `validated`，`rolled_back` 9 条历史保留）；② **A123 写入 §5.2**——学科自动判定按 `glean.ai.subject-keywords` 逐题匹配，唯一命中且 `ACTIVE` 才改写，多命中/零命中一律保持请求值；③ §3.11 `card.origin` 的 `SUGGEST` 明确为**内存指纹**（30 分钟、重启即失效），重启后降级 `MANUAL` 属预期；④ 删掉 §5.10 顶部「本组不含导入三端点、A110–A112 未实现」的过时段落（v1.27 已实现，本组 10 个）；⑤ 追认已落实现并用活体验证：`POST /api/pages` 的 `text`（201 / `questionCount=2` / 无图三列 `null` / `source=PASTE`）、`question.shortAnswer`（穷举 8 条均为「答案段首句」，其中 `极限值为 \\$` 是解答原文本身，非抽取截断）、`GET /api/me/stats`（六组键全中，空账号全零）、`GET /api/meta/subjects`（只返 `ACTIVE`、按 `sortOrder`）、`PATCH /api/questions/`{id}`/subject`（`GLEAN-2006`→404、`GLEAN-1006`→403、`GLEAN-2009`→400，均实测）。**本版不含**：学科种子补到 10 项（等管理页验收）、`card.origin` 指纹持久化（A124 待裁决）、导入额度放宽（A116 已裁决不放宽） | B、C 同步升 v1.30 |
| v1.31 | 2026-11-28 | **响应走查清单 `docs/acceptance-checklist-001.md` §B：三处澄清（不新增功能）** —— ① §5.1 `GET /api/auth/me` 补明「`createdAt`（注册时间）与 `role` **都已下发**，前端可直接展示」；② §3.7 `gate_report` 补明「`reason` 是**纯文本**，可能夹带选项原文或畸形 LaTeX（实测 `极限值为 \$`），前端按原文展示、不当公式渲染、不据此反推答案」；③ §5.10 补明「`summary.unchanged`（汇总层五键）与 `rows[].action=skip`（行层四值）是**两层字段**，不得互替互校」。对应 §B 的三条误报：B-02（卡片来源看不到——前端 `CardListView.vue:85` / `CardDetailView.vue:145` 已渲染三态徽标、库内 23 张卡含 `SUGGEST` 2 张）、B-03（「契约写 `skip`」过时）、B-07（`MeResponse` 早就有 `createdAt`/`role`，真问题是 `ProfileView.vue` 没展示）。**本版不含**：`card.origin=SUGGEST` 落表（A124 判不落，要做从 V16 起）、题号从 1 起（B-08 待裁决，建议前端显示层 `orderIndex+1`、契约不动）、单题 CRUD（B-05 未做）、学科管理页面（B-06 有 API 无页面） |
| v1.32 | 2026-11-29 | **A126 错误响应固化 + B59 解阻（`message.pageId`）**（核实 `docs/backend-a126-sse-error-json-001.md`、`docs/refactor-consolidated-delivery-001.md`，并自跑 `mvnw -B test` = 77 tests / 0 failures / 11 skipped、活体三连追问 200×3、前端三闸门 typecheck+check:copy+build 全过）：① **§6.4 补明「错误响应一律 `application/json`，与请求的 `Accept` 无关」**——`GlobalExceptionHandler` 已改为绕开内容协商直写 JSON（`isCommitted` 保护、保留 `Retry-After` 与 `X-Trace-Id`），`Accept: text/event-stream` + 空 `content` 实测 `400` + 四键 JSON（修复前是 `500` 空体）；② 同轮修掉**追问端点漏释放并发闸门**（`FollowupService` 只 `unregister` 不 `releaseSolve` → 该用户此后永久吃 `GLEAN-3003`，只能重启恢复），新增 `SseGateTest` 三例把缺陷形状固定成测试；③ **§3.6 `message` 新增 `page_id`、§5.3 请求新增可选 `pageId`、消息响应补 `pageId`**——解阻 B59「拆题结果进消息内卡片」：`pageId` 不存在或非本人 → `GLEAN-2006`，页状态不是 `parsed` → `GLEAN-2009`；表数不变（22），字段 +1。**本版不含**：`session.kind`（`mode` 已够用，不引入同义字段）、`card.origin` 新枚举值（B74 无数据源，不造假徽标）、B-09 页签历史策略（保持 `replaceState`，并撤回 029 §1 里「后退回到上一个 tab」那条与「不新增历史条目」互斥的要求） |
| v1.33 | 2026-11-29 | **剩余任务一次派发前的三处契约锁定**（对应 `docs/agent-todos-031.md` 的五波派发）：① §5.3 写明 **`pageId` 双写**——同一次请求产生的 USER 与 ASSISTANT 两行 `page_id` 相同，前端无需自己配对；`pageId` 校验（不存在/非本人 → `GLEAN-2006`、页状态不是 `parsed` → `GLEAN-2009`）必须在 SSE 首字节**之前**落成 JSON；② §3.11 `origin` 与 §4.1 `cardOrigin` 增**第四值 `AUTO`**（A104 每日 04:30 自动建卡、门槛 `pending`+`confirmed` ≥ 3，**落库持久**，与 `SUGGEST` 的内存指纹不是一回事）；③ §5.9 `GET /api/meta/enums` 的 `subject` 与 `labels.subject` **必须由词表 `ACTIVE` 项按 `sortOrder` 生成**，其余枚举仍允许前端静态维护（实测实现仍硬编码 `[MATH, NETWORK]`，已派 A129）。端点 68 / 表 22 不变。**本版不含**：学科种子补到 10 项（等管理页验收后再补）、单题 CRUD（B-05）、`session.kind`（`mode` 已够用） |
| v1.34 | 2026-11-29 | **`/enums` 漂移与掌握度口径**（round-033 活体实测）：① §5.9 要求 `solveState` 含 `invalid`、`gateRule` 八值并与 §4.1 逐字一致（实测 5 值 / 4 值，派 A130）；② §5.5 写明沉淀列表**不含** `mastery`——掌握度属知识点维度，前端用 `GET /api/library/tree` 按 `knowledgePointIds` 映射（多知识点取最大、无值「—」），**不新增列表字段**。本版不含：`card.origin` 新值、单题 CRUD、学科种子扩容。 |
| v1.35 | 2026-11-29 | **把 v1.34 的「实现漏项」改成「已补齐」**（round-034 复核）：§5.9 的 `solveState`/`gateRule` 段不再声称实现缺值，改为记录 A130 已补齐并有契约驱动用例 `EnumContractTest` 守着（实测 6 值 / 8 值）。口径不变：`/enums` 与 §4.1 冲突时改实现、不改断言。本版不含：任何字段/枚举变更。 |
| v1.36 | 2026-11-29 | **验收集（033 交付 + 两处实现缺陷）**：① §5.3 增「`intent=CHAT` 不得发 `need_clarify`」——实测 `POST /api/sessions/{id}/messages` 在 CHAT 会话里对「求极限 lim sin3x/x」这种完整题面回 `need_clarify`（`你问的是哪一步？`），根因是 CHAT 复用了 `prompts/followup.md`；② §3.6 `split_bbox` 增「必须已裁剪到 `0~1`」——实测库内 506 条 bbox 有 6 条 `y+h>1`（本轮新增页 `813` 的 `orderIndex=4` 为 `y=1.08,h=0.22`）。本版不含：任何字段/枚举/错误码新增（两处都是实现要追平契约）。 |
| v1.37 | 2026-11-29 | **对话即入口的两处补口（所有者验收现场）**：① §5.3 放宽 `content`——`pageId` 非空时允许空串，语义「直接解答这一页」，否则 `GLEAN-9001`；② §5.2 `QuestionSummary` 增只读 `shortAnswer`（= `question.short_answer`，`done` 时为首句 ≤200 字），会话题目卡用它显示答案，不再逐题拉详情。实测背景：贴图后 `canSend = draft.trim().length > 0` 导致「拆好了却发不出去」，且旧工作台的「全部解答」没有随 D-2′ 搬进对话，题卡永远停在 `pending`。本版不含：新增端点/错误码。 |
| v1.38 | 2026-11-29 | **对话链路两处纠偏（验收现场实测）**：① §5.3 明确「composer 里像题的文本走建页+解答流水线，CHAT 直答只用于闲聊」——实测同一道题 CHAT 直答给 `\frac{1}{2}`（正确答案 3），而走 `POST /api/pages`(text) + `solve` 的正文算对了 3；② §3.7 `gate_report.rule` 增两值 `finalAnswerWellFormed` / `answerBodyConsistency`（确定性、零模型成本），因为实测出现「正文 3 / 最终答案段 `极限值为 \$。` / `final_answer=1` 三处矛盾而四闸全绿」；③ §3.1 `short_answer` 补「`final_answer` 畸形时置 `null`」。**过渡**：本版不动 `/enums` 的 `gateRule`（仍八值），A135 落地时与 `EnumContractTest` 同一次提交改十值。 |
| v1.39 | 2026-11-29 | **A135 落地：答案闸门与十值口径**：§3.7 两条新规则进实现（`finalAnswerWellFormed` / `answerBodyConsistency`，确定性、零模型成本），`fail` 一律落 `draft` 且 `question.short_answer` 置 `null`；`/api/meta/enums` 的 `gateRule` 由八值改**十值**，§5.9 同口径，`EnumContractTest.parseGateRules` 改为解析「十个取值」（`< 10` / `== 10`），三处同一次提交。 |
| v1.40 | 2026-11-30 | **收尾冻结版（P1/P2/P3 入契约）**（核实 `docs/backend-todos-038-impl-001.md`，并自跑 `mvnw -B test` = 94 tests / 0 failures / 12 skipped、活体 PAGE_ACK 探针、前端三闸门 typecheck+check:copy+build 全过）：① **§3 表 `short_answer` 改「按题型抽取」**——选择只写字母（多选 `A、C`、整段相等反查）、填空取最后一个 `=` 右侧、计算取结果、其它首句，一律抽不出即 `null`，且**历史行不回填**；② **§5.2 前置一条同义说明**；③ **§5.3 空 `content`+`pageId` 不调模型**——固定开场白、事件恰 `meta→delta→done`、`done.usage={0,0}`、落库 `model=PAGE_ACK`；④ **§3 表 `message.model` 允许 `PAGE_ACK`**，统计与成本必须排除；⑤ **§8 末尾新增「收尾冻结」声明**（68 端点/22 表/42 错误码、闸门不声明答案正确、已知边界清单、修订纪律不变）。**本版不含**：`A137`（P4 是否保留「## 最终答案」段，所有者裁定后端先不改）、历史 `short_answer` 回填、`B57` 学科管理页、学科种子扩到 10 项、单题 CRUD、复习漏斗改造 |
| v1.41 | 2026-12-03 | 补两条答案一致性规则的**归一口径**（§3.7）：LaTeX 别名 / 关系符号与竖线 / 黑板粗体 / 末尾括注 / 抄完再补话的护栏；
oSolutionClaim 与 solvability 改为共用同一「结论段」提取（无 ## 最终答案 时先切掉考点 / 易错 / 来源等辅助小节再取最后一段）。本版不含：端点、表、错误码、枚举值的任何变化；历史 gate_report 与 short_answer 不回填 |

**修订纪律**：
1. 任何字段/枚举/错误码/事件改动 = 版本号 +0.1，并同步改 B/C 的「依赖契约版本」行。
2. 新增端点或新增事件 = 向后兼容，只需追加。
3. 删除/改名 = 破坏性，必须走 `/api/v2`。
