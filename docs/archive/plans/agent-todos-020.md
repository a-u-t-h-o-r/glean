# 待办 · 第二十轮（首字节前错误变成 500 + 前端队列丢失）

> 版本：**v1.0**（2026-11-27）
> 依据：用户实测截图与描述（m03265）+ 我直接查库、查日志、复现探针
> 契约基线：`docs/api-spec.md` **v1.21**（本文含 1 处契约澄清）
> 定位：**两个 P0 缺陷**。一个是后端违背契约（§6.4），一个是前端把服务端状态当成了内存态。

---

## 0. 一句话

用户第一次「全部解答」**服务端全部成功**（4 题 `done`）；离开页面再回来，前端把队列丢了（显示 `0/4` 空白）；再点「全部解答」，后端对已 `done` 的题抛 `GLEAN-3002`，但**这个业务异常从 SSE 端点逃出去变成了 500 空体**，前端回落成 `GLEAN-9002`，把 4 张卡全标成「求解失败」。

| 编号 | 缺陷 | 归属 | 严重度 |
|---|---|---|---|
| **D-1** | `POST /api/questions/{id}/solve` 上**任何**首字节前业务错误 → `500` + 空体（`1006`/`3002`/`3001` 全中），前端回落 `GLEAN-9002` | 后端 | P0（违背契约 §6.4） |
| **D-2** | 离开工作台再回来，队列状态丢失；「全部解答」无条件对全部题发请求；业务 4xx 被渲染成「求解失败」并标红整队 | 前端 | P0 |

---

## 1. 证据（都可复现）

### 1.1 服务端其实是成功的

```
page 555   created_at=2026-11-27 19:28:06.301685+08   status=parsed   question_count=4
question 1734 / 1735 / 1736 / 1737  solve_state 全 = done   error_message 全空
```

→ 第一次「全部解答」在服务端**四题全部解完**。前端显示的空白与 `0/4` 是它自己丢的。

### 1.2 第二次点击在前端看到的是 500

`demo/.tmp/app-run.log`：

```
2026-11-27T19:29:41.400+08:00 ERROR ... o.a.c.c.C.[.[.[/].[dispatcherServlet] :
  Servlet.service() for servlet [dispatcherServlet] in context with path [] threw exception
  [RequestProcessing failed: com.glean.common.error.GleanException: 会话已归档或题目已结束] with root cause
com.glean.common.error.GleanException: 会话已归档或题目已结束
```

### 1.3 我的复现（不只那一题）

`demo/.tmp/probe-3002.mjs` 拿另一个账号对**不属于自己**的两道已 `done` 题打 `POST /solve`：

```
q=1734  -> 500  content-type=null  len=0
q=1735  -> 500  content-type=null  len=0
```

同一时刻日志多出两条同样的 `Servlet.service() ... threw exception`。
**关键**：这两次本该是 `403 GLEAN-1006`（他人资源），却也变成 500 —— 说明**不是 3002 特有，而是这个端点上所有首字节前的业务异常都变 500 空体**。

### 1.4 契约本来就要求 4xx JSON

- `docs/api-spec.md:1135`（§6.4 表）：**「首个字节发出前（鉴权失败、参数错、并发冲突、题目不存在）→ 普通 HTTP `4xx` + JSON 错误包（§2.4），**不建立 SSE**」**
- `docs/api-spec.md:1216`（§7.3）：`GLEAN-3002` → **409**

→ 这是**实现违背契约**，不是契约缺口。（我在本次已把「题目已结束 / 已作废」补进 §6.4 的举例，见 §4。）

### 1.5 前端为何显示 9002

`web/src/api/request.ts` 对**非 JSON** 响应回落 `GLEAN-9002`。500 空体没有 JSON，于是四张卡拿到的是同一个兜底码。

---

## 2. 根因（后端）

`demo/src/main/java/com/glean/controller/QuestionController.java`：

```java
94: /** 流式求解（api-spec §6）：首字节前错误由全局 Advice 输出 4xx JSON。 */   ← 注释写的是对的
95: @PostMapping(value = "/{questionId}/solve", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
96: public SseEmitter solve(@PathVariable Long questionId, ...
98:         HttpServletResponse response) {
99:     response.setContentType("text/event-stream; charset=utf-8");
100:    response.setHeader("Cache-Control", "no-cache");
101:    response.setHeader("X-Accel-Buffering", "no");
102:    return solveService.solve(CurrentUser.id(), questionId, request);
103: }
```

链条：

1. 映射声明 `produces = text/event-stream`，且方法体第 99 行**手工把响应 content-type 设为 `text/event-stream`**；
2. `solveService.solve(...)` 内部的校验（`SolveService.java:85`、`:89`、`:96`，以及归属校验）是**同步抛** `GleanException`；
3. `GlobalExceptionHandler.java:33` 的 `@ExceptionHandler(GleanException.class)` 确实存在、也确实返回 `new ResponseEntity<>(ApiError, headers, code.httpStatus())`，但此时响应已按 `text/event-stream` 协商 —— `ApiError` **无法以 JSON 写进这个 content-type**；
4. 渲染失败 → 异常继续上抛到容器 → **500、无 content-type、空体**（这也解释了日志里那句 `Servlet.service() ... threw exception`）；
5. 前端收到非 JSON 的 500 → 兜底 `GLEAN-9002`。

**结论：`@ExceptionHandler` 没坏，坏的是「先声明 event-stream，再做可能抛异常的校验」这个顺序。**

---

## 3. 待办

### A72（后端 · P0）让首字节前的业务错误真的变成 4xx JSON

**最小改法（按顺序照做）**：

1. `QuestionController` 的 `@PostMapping` 去掉 `produces = MediaType.TEXT_EVENT_STREAM_VALUE`（返回 `SseEmitter` 时 Spring 会自己把 content-type 设成 `text/event-stream`）。
2. 去掉方法体 `:99-101` 的三行手工设置；`Cache-Control` / `X-Accel-Buffering` 若要保留，交给 `SseEmitter` 真正开始写流之后再设（或在 `solve` 内部、确定不会抛异常之后设）。
3. 确保所有校验（题存在、归属、`done`、`invalid`、并发会话）都在**任何响应写操作之前**完成 —— 现状 `SolveService` 已满足，关键是别在控制器里提前设 content-type。
4. 不改全局 Advice（它是对的）。

**验收判据（必须四项全部真机打到）**：

| 场景 | 期望 |
|---|---|
| 对 `done` 题 `POST /solve` | **409** + `content-type: application/json` + `{"code":"GLEAN-3002", "details":{"reason":"题目已解答完成；如需重做请先 retry"}}` |
| 对 `invalid` 题 `POST /solve` | **409** + `GLEAN-3002`（题面作废，须先换题面） |
| 他人题 / 不存在题 | **403 `GLEAN-1006`** / **404 `GLEAN-2006`** |
| 正常 `pending` 题 | **200** + `text/event-stream`，首帧 `meta` 正常，流正常结束 |

附加判据：上述四种各打一次后，`app-run.log` **不新增** `Servlet.service() ... threw exception` 行。

### A73（后端 · P1）同样体检另一个 SSE 端点

`POST /api/sessions/{id}/messages`（追问）走同一套「controller 声明 event-stream + service 同步校验」结构，用 A72 的四条判据同样打一次（空 content → `9001`、会话不存在 → `3001`、归档 → `3002`、并发 → `3003`）。若同病，一并按 A72 改。

### B48（前端 · P0）队列以服务端为事实源

分四小步，可独立验收：

1. **挂载即重建**：进入工作台 / `pageId` 变化时调 `GET /api/questions?pageId={pageId}&page=1&size=100`，用 `items[].solveState` 重建每题状态。
   - 该端点**已存在**且 `QuestionSummary` 含 `solveState`（`demo/src/main/java/com/glean/domain/dto/QuestionSummary.java:12`）。
   - 文案映射：`done`「已完成」/ `skipped`「已跳过」/ `invalid`「题面作废」/ `failed`「失败（可重试）」/ `pending`「未解答」。
2. **「全部解答」只跑该跑的**：仅对 `pending` 与 `failed` 发 `POST /solve`；`done`/`skipped`/`invalid` **直接跳过**，进度分母继续用现有 `solvableCount` 口径。
3. **错误分级**（把「求解失败」的适用范围收窄）：
   - `1002` → 静默刷新重放（已有）；
   - `3002` / `3003` → **软提示**（页面顶部提示条 / 单卡浅黄），**不标红、不置 failed**；
   - `4007` / `6001` → 局部提示；
   - 只有 5xx / 网络错误 / 无 JSON 兜底（`GLEAN-9002`）才显示「求解失败」。
4. **已完成的题能看答案**：`done` 卡片提供「查看详情」，用 `GET /api/questions/{id}/sessions` + `GET /api/sessions/{id}/messages` 回看已存答案（两个端点均已实现）。

**验收判据**：

- 复现路径（拆题 4 题 → 全部解答 → 进某题详情 → 返回工作台）：回来时**显示 `4/4` 且四张卡是「已完成」**，不是 `0/4`。
- 再点「全部解答」：**不出现任何红字「求解失败」**，可在网络面板看到零个 `POST /solve`（全部跳过）。
- 人为让某题 `failed`（可用假上游 `__fail500`）后点「全部解答」：只有该题重试，其余不动。
- 人为造 `3002`（把某题置 `done` 后强制发一次 solve）：出现软提示，卡片状态不变。

---

## 4. 本轮我做的契约澄清（v1.20 → v1.21）

`docs/api-spec.md:1135` §6.4 那行的举例从「鉴权失败、参数错、并发冲突、题目不存在」扩为**「鉴权失败、参数错、并发冲突、题目不存在、题目已结束（`3002`）、题目已作废（`invalid`）**」——原文只是举例，补全后才对得上本次缺陷，也让 A72 的判据直接有契约支撑。§10 已加 v1.21 行，两份手册版本行同步。

**没有新增端点、没有改字段、没有改错误码**：`3002` 本来就是 409（`api-spec.md:1216`）。

---

## 5. 口径（新增 63–65）

- **63**：**「契约写了 4xx JSON」不等于实现真的 4xx JSON**。凡是 SSE 端点，验收必须真机打一次「首字节前错误」，并核对 **status + content-type + body** 三件。只看代码里有 `@ExceptionHandler` 不算验过。
- **64**：**前端队列不得以内存为事实源**。任何「离开页面再回来」都必须能从服务端 `solveState` 重建；内存态只用于「本次会话内的流式进度」，不作为唯一依据。
- **65**：**「求解失败」只能给真正的失败**（5xx / 网络 / 无 JSON 兜底）。业务 4xx 一律软提示——把 `3002` 显示成「求解失败」会让用户以为系统坏了，实际是他已经解过了。

---

## 6. 派发语（可直接粘贴）

### 6.1 给后端对话

```
读 docs/agent-todos-020.md 的 A72（P0）与 A73（P1），按 §3 的最小改法改：
QuestionController 的 @PostMapping 去掉 produces=TEXT_EVENT_STREAM_VALUE，去掉方法体里手工
response.setContentType/setHeader 三行，让 SseEmitter 自己设 event-stream；校验保持同步抛不管。
改完按 §3 的验收表四项真机打到（409 done / 409 invalid / 403 他人 / 404 不存在 / 200 正常流），
并确认 app-run.log 不再新增 "Servlet.service() ... threw exception"。
之后用同样判据体检 POST /api/sessions/{id}/messages（A73）。
环境：DB 15432 容器常驻；后端 local profile 真上游（BAILIAN_API_KEY 在 User scope）；
8080 当前由旧实例占用，改完务必先 kill 再 package 再 run（否则 fat jar 被原地覆盖会让运行中的实例崩）。
产出：写 docs/backend-todos-020-impl-001.md，含四条判据的真实 status/content-type/body 摘录。
```

### 6.2 给前端对话

```
读 docs/agent-todos-020.md 的 B48（P0），四小步：①进入工作台按 GET /api/questions?pageId= 的
items[].solveState 重建队列（done/skipped/invalid/failed/pending 五态分别显示）；
②「全部解答」只对 pending 与 failed 发请求，其余跳过；③错误分级：1002 静默重放、3002/3003 软提示
不标红、只有 5xx/网络/9002 才显示「求解失败」；④done 卡片提供「查看详情」，用
GET /api/questions/{id}/sessions + GET /api/sessions/{id}/messages 回看。
验收见 §3 B48 的四条判据。前端在 http://localhost:5173（注意是 localhost 不是 127.0.0.1）。
产出：写 docs/agent-todos-020-impl-001.md，附复现路径的截图（回来显示 4/4、再点全部解答零请求）。
```

---

## 7. 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-11-27 | 首版：D-1（SSE 端点首字节前错误变 500，违背 §6.4）+ D-2（队列内存态丢失、无脑全量重解、业务 4xx 被渲染成求解失败）；A72/A73/B48；口径 63–65；契约 v1.21 澄清 |
