# backend-a126-sse-error-json-001 — SSE 端点错误响应一律 JSON（A126）

> 日期：2026-11-29｜触发：所有者实测 `POST /api/sessions/{id}/messages`
> 带 `Accept: text/event-stream` 时空 `content` → **500 + Content-Length: 0 空体**
> 结论：契约无需改（v1.21 §6.4 本来就要求「首字节前业务异常落成普通 4xx + JSON」），是**实现缺陷**，已修。

## 1. 根因

`GlobalExceptionHandler` 原先返回 `ResponseEntity<ApiError>`，交给 Spring 做内容协商写响应体。
真 SSE 客户端只发 `Accept: text/event-stream`，此时 `ApiError` 找不到可写的消息转换器：

```
ExceptionHandlerExceptionResolver → HttpMessageNotWritable/NotAcceptable
→ HttpMediaTypeNotAcceptableException（在错误处理阶段再次抛出）
→ 容器兜底 500，且响应体已被标记为空 → Content-Length: 0
```

所以同一个请求换成 `Accept: */*` 就正常（能协商出 `application/json`）——表现与所有者描述完全一致。

## 2. 修法（一次性解决所有端点）

`demo/src/main/java/com/glean/common/error/GlobalExceptionHandler.java` 改为**完全绕开内容协商**：

- 全部 `@ExceptionHandler` 方法签名改为 `(异常, HttpServletResponse)`，返回 `void`；
- 新增私有 `write(response, status, code, message, details)`：
  - `response.isCommitted()` → 直接返回（流已开始，不再污染帧流，符合 §6.5）；
  - 显式 `setStatus`、`setContentType("application/json")`、`setCharacterEncoding("UTF-8")`、`setHeader("X-Trace-Id", …)`；
  - `details.retryAfter` 仍映射成 `Retry-After` 头（`GLEAN-3003`/`GLEAN-9004` 依赖它）；
  - 用 `tools.jackson.databind.ObjectMapper` 直接 `writeValue(response.getOutputStream(), ApiError)`；
  - 写失败（客户端已断开）只记 `debug`，不抛回容器造成二次错误日志。

因为改动在**全局异常处理器**，所以所有端点（含 `POST /api/questions/{id}/solve`、所有 SSE 与普通 JSON 端点）统一生效，不存在「只修了一个端点」的漏洞。

## 3. 顺带查出的第二个真 bug：追问端点**漏释放并发闸门**

排查时发现：连续两次追问中第二次稳定返回 `429 GLEAN-3003`，且**永久**如此（只能靠重启进程恢复）。

根因在 `demo/src/main/java/com/glean/service/FollowupService.java`：`SseRegistry` 有两张表——
`emitters`（心跳集合，`register/unregister`）与 `solving`（并发闸门，`tryAcquireSolve/releaseSolve`）。
追问端点 `finally` 里只调了 `registry.unregister(...)`，**没调 `releaseSolve(...)`** →
闸门位永远占着 → 该用户后续任何 SSE 都是 3003。`SolveService` 是对的（两个都调），追问端点漏了。

修法：`FollowupService` 收口成单一 `release(userId, emitter)`（`unregister` + `releaseSolve`），`finally` 与三处回调（onCompletion/onTimeout/onError）统一走它。
另加回归护栏 `demo/src/test/java/com/glean/m2/SseGateTest.java`（3 例）：占位成功 / 重复占位失败 / **只 unregister 不 releaseSolve 会一直占着**（把这个缺陷形状固定成测试）。

## 4. 判据（所有者口径）逐条证据

**判据：`Accept: text/event-stream` + 空 content → 400 + 完整 JSON（四键齐），不是 500、不是空体。**

```
PASS 空 content + Accept: text/event-stream → 400 JSON
     status=400 ct=application/json;charset=UTF-8
     {"code":"GLEAN-9001","message":"参数校验失败",
      "details":{"fields":{"content":"追问内容不能为空"}},
      "traceId":"d61b461d3cc645b7870fc0d0b239b2c3"}
PASS 空 content + Accept: */*        → 400 JSON（无回归，同体）
PASS 缺 content 字段 + Accept: text/event-stream → 400 JSON（same fields.content）
```

**同一个坑的自查（所有 SSE 端点 + 普通端点）：**

```
solve 不存在题 + Accept: text/event-stream → 404 {"code":"GLEAN-2006",…四个键齐…}
solve 非法 style + Accept: text/event-stream → 400 GLEAN-9001 details.fields.style
solve 他人题   + Accept: text/event-stream → 403 GLEAN-1006
追问 会话不存在 + Accept: text/event-stream → 404 GLEAN-3001 details.sessionId
solve 无 Accept 头                            → 404 GLEAN-2006（默认仍 JSON）
追问 并发超限（闸门被占）+ Accept: text/event-stream → 429 GLEAN-3003 + details.retryAfter + Retry-After
```

**正常 SSE 流不受影响，且闸门释放已修好（连续三次追问）：**

```
PASS 第一次正常追问 → 200 text/event-stream，首帧 event:meta，含 event:done
PASS 紧接着第二次   → 200（不是 429）
PASS 紧接着第三次   → 200（不是 429）
```

探针脚本：`demo/.tmp/exp/round031-a126.mjs`（8/8）、`-a126b.mjs`（3/3 JSON 路径）、`-a126d.mjs`（4/4 含闸门）。

## 5. 回归

| 项 | 结果 |
|---|---|
| `mvnw -B test` | **77 tests / 0 failures / 0 errors / 11 skipped**（新增 `SseGateTest` 3 例） |
| `node demo/scripts/smoke-m1.mjs` | **85 / 85** |
| `node demo/scripts/smoke-m1-edge.mjs` | **27 / 27** |
| 产物 | `demo/target/glean.jar` = `50,743,141 B`（repackage 成功） |
| 运行态 | 8080 = `--spring.profiles.active=local,local-fake`（pid 6368，`Started … in 7.764 s`），8000 假上游，schema v15 |

## 6. 改动文件

| 文件 | 改动 |
|---|---|
| `demo/src/main/java/com/glean/common/error/GlobalExceptionHandler.java` | 全部 handler 改为直写 JSON（绕开内容协商）；`isCommitted` 保护；保留 `Retry-After`/`X-Trace-Id` |
| `demo/src/main/java/com/glean/service/FollowupService.java` | 新增 `release(...)` = `unregister` + `releaseSolve`；`finally` 与三个回调统一走它 |
| `demo/src/test/java/com/glean/m2/SseGateTest.java`（新增） | 闸门三不变量回归测试 |

## 7. 给前端的说明

1. **SSE 端点的错误响应现在一律是 `application/json`**：即便请求头带了 `Accept: text/event-stream`，首字节前的失败（3003/3006/2006/9001…）也是 JSON 4xx。前端在 `fetch` 后应先看 `res.ok` 与 `content-type`，再决定「读 JSON 错误包」还是「读帧流」——之前那条「空体 500」的兜底分支可以删了。
2. 错误包仍是四键 `{code,message,details,traceId}`，`details.fields` 用于表单高亮（如追问输入框）。
3. 追问与求解共用同一个「单用户一条 SSE」闸门；修复后**串行连发**不会误报 3003，只有在真的有一条流在跑时才会 429 + `details.retryAfter`（倒计时后可重试）。
