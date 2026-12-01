# M1 前后端联调清单

> 版本：**v1.1**（2026-11-21）
> 契约：`docs/api-spec.md` **v1.7**｜后端：`demo/` M1 已交付（`demo/DELIVERY.md`、`-002`、`-003`），M2 沉淀链路已并入（`docs/backend-m2-sediment-001.md`）
> 给谁：**前端对话**（把本文档 + `api-spec.md` 一起粘过去）；后端只看 §5 的「给后端的 3 条」。
> 原则：一条一条打勾，**不允许"看起来能用"就当过**；每条都要有可复现的证据（截图 / 响应体 / traceId）。

---

## 1. 启动顺序（4 步，顺序不能换）

```powershell
# 1) 数据库（已在跑，若停了再起）
cd demo; docker compose up -d db          # 宿主 15432 → 容器 5432

# 2) 假上游（已在跑，端口 8000）
node demo/scripts/fake-upstream.mjs

# 3) 后端（8080）
cd demo
$env:MAVEN_USER_HOME='D:\javaspace\Agent\Glean\demo\.mvn-home'
$env:MAVEN_ARGS='-Dmaven.repo.local=D:\javaspace\Agent\Glean\demo\.mvn-home\repository'
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"

# 4) 前端（5173）——注意 .env.local 必须 VITE_USE_MOCK=false
cd web; npm run dev
```

**自检**：浏览器开 `http://localhost:5173`，Network 里 `/api/*` 必须打到 **8080**。若看到 5174，说明 `VITE_USE_MOCK` 还是 `true` 或 vite 没重启。

---

## 2. 联调清单（14 项）

| # | 操作 | 期望 | 不对时看哪里 |
|---|---|---|---|
| 1 | 登录 `alice` / 正确密码 | 200 + `accessToken` + `refreshToken`；localStorage 落地 | 认证 5 端点见 api-spec §5.1 |
| 2 | 工作台粘贴截图（Ctrl+V）→ 建页 | `201`，`status` `parsed` 或 `needs_review`，`questions[]` 按 `orderIndex` 升序，`detectNote` 原文直出 | 建页永远 201，**不是** 422 |
| 3 | 同一张图**再点一次**上传（同 `Idempotency-Key`） | `201` + **顶层** `replayed: true`，且 `pageId` 与第一次**相同**；不得新建第二页 | `replayed` 不在 `details` 里 |
| 4 | 单题求解（点第一题的「解答」） | SSE 顺序：`meta` → `status` → 多个 `delta` → `done`；`done.jobId` **非空** | 用 `fetch` + `ReadableStream`，不是 EventSource |
| 5 | 首字延迟体感 | 首个 `delta` 在 2s 内出现（假上游会更快）；期间必须有「正在…」的状态文案 | 无首字说明流没起来 |
| 6 | 拿 `done.jobId` 轮询 `GET /api/jobs/{id}` | `200`，`status='done'`，`result.sedimentId` 非空（M2 起已是**真异步任务**，`null` 只出现在 `failed`） | 404 说明任务行没插入，报后端 |
| 7 | 图片回读 | `GET /api/files/page/{pageId}` 经 `fetch` + blob → objectURL，图能显示且带 `Authorization` | 不能用 `<img src>` 直连 |
| 8 | 拆错纠错：reparse（改提示重拆） | `201` 或 `422 GLEAN-2004` + 展示 `details.suggest` 原文 | reparse 是**唯一**会 422 的纠错动作 |
| 9 | 拆错纠错：merge 两题 | 未传 `confirmDiscard` → `409 GLEAN-2008`（安全拒绝）；确认后传 `true` → `200/201` | M1 前端若未做二次确认，先报 409 属正常 |
| 10 | 拆错纠错：页级 crop（0 题 / 漏题） | `201` + 返回新 `question`；`page.status` 由 `needs_review` → `parsed`；`questionCount` 已重算 | 空页也能用（CI-11 就是为此加的） |
| 11 | 限流：连点建页 11 次 | 第 11 次 `429 GLEAN-9004` + `Retry-After` 头；**按 `details.retryAfter` 倒计时，不整页禁用** | 只禁用那个按钮 |
| 12 | `401 GLEAN-1002`（access 过期）→ 无感刷新 | 前端单飞刷新后**自动重放**原请求，用户无感；刷新也失败才登出 | 这是 §8 M1 ⑤，**前端责任** |
| 13 | 刷新页面（F5）恢复 | 列表按 `GET /api/questions/{id}.solveState` 还原；`done` 的题显示已解答，未做的可继续 | 不维护跨请求队列（api-spec §0-10） |
| 14 | 错误路径：GIF 图 / >10MB / 14 天前的图 | 分别 `400 GLEAN-2001` / `413 GLEAN-2002` / `400 GLEAN-2001` + `details.expired=true` → 前端标「原图不可用」且**不重试** | 文案不许自造，用契约 §7 的 message |

---

## 3. 已知坑（后端交付里给的，别再踩）

**后端侧**
1. 连跑 smoke 会撞登录限流（5 次/分钟/IP → `9004`）：加间隔，别放松限流。
2. `Cache-Control` 是 `max-age=86400, private`（顺序与示例不同，**合法，不修**）。
3. `GET /api/meta/enums` 未实现（返 404 `2006` 而非 500），前端**不要依赖**它做枚举校验。

**前端侧**
4. 求解流中途 `error` 帧（`3005/3006/3007`）必须能显示 message 并允许重试；`3006` 是并发上限、`3003` 是已有流在进行。
5. 来源标记 `[公共题#{id}]` 等是**原样透传**的文本，前端在 `MarkdownView` 里做角标渲染（见 `docs/agent-todos.md` B2），M1 内容为空所以看不到。

---

## 4. 通过判定（M1 出口）

三条闸门全绿才算 M1 完成：

1. **14 项联调全部打勾**，每项有证据（响应体或截图）。
2. **零契约违背**：出现的错误码全部在 api-spec §7 的 40 个之内，无自创 code / 无自创事件名 / 无自创字段。
3. **无 mock 残留**：`.env.local` 里 `VITE_USE_MOCK=false`，代码里没有 `if (mock)` 分支。

**已知缺口（不进闸门，但要记录）**：真实识图质量与真实解题质量未验（假上游不读像素）——等切真 Key 后单独验一次，那是 M2 的事。

---

## 5. 给后端的 3 条（联调期）

1. 日志按 `X-Trace-Id` 可查；前端报问题时给 `traceId`，别靠时间对。
2. 联调期**不要再改行为**；发现契约缺口 → 写 `docs/backend-questions-003.md`。
3. `GET /api/questions/{id}` 的 `solveState` 是刷新恢复的唯一依据，务必与流内 `done` 同步。

---

## 6. M1 明确不做（冲突时以此为准）

`sessions` / `messages` 列表、`sediments`（沉淀）、`reviews`（复习）、`library`（个人库树）、`cards`（卡片）、`public/*`（公共库）、`questions/{id}/split|skip|retry`、`usage/summary`、`meta/enums`。

前端这些页面是占位（0KB），**M1 不联调、不验收**。

---

## 7. 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-11-20 | 首版：14 项联调 + 三条闸门，对齐 api-spec v1.5 与 DELIVERY 001–003 |
| v1.1 | 2026-11-21 | 第 6 项失效更正：`jobs` 已是真异步任务，`result.sedimentId` 非空，`null` 只出现在 `failed`（原"M1 是 stub"口径作废，见 `docs/agent-todos-003.md` §1） |
