# backend-todos-023 实施记录 001（第 1 批：A72 + A73）

> 版本：v1.0（2026-11-28）｜待办来源：`docs/closeout-001.md` §2.1 / §3 第 1 批 / §4.1｜契约基线：api-spec **v1.23**（涉及 §6.4 首字节前错误）
> 结论：**A72 / A73 完成**。两个 SSE 端点的「首字节前错误」现在稳定落成**普通 4xx + JSON 错误包**，不再是空体 500；正常路径仍是 `200 + text/event-stream` 且逐字出帧。四条判据全部真机核对（§3）。

---

## 1. 改了什么

| 文件 | 改动 |
|---|---|
| `demo/src/main/java/com/glean/controller/QuestionController.java` | `@PostMapping("/{questionId}/solve")`：删掉 `produces = MediaType.TEXT_EVENT_STREAM_VALUE`；删掉 `response.setContentType("text/event-stream; charset=utf-8")`；保留 `Cache-Control: no-cache` / `X-Accel-Buffering: no` 两个头；删掉不再使用的 `MediaType` import |
| `demo/src/main/java/com/glean/controller/SessionController.java` | `@PostMapping("/{sessionId}/messages")`：同上三处（A73） |

没有改动 Service 层：`SolveService.solve(...)` 与 `FollowupService.followup(...)` 的校验本来就全部在 `new SseEmitter(...)` 之前（`SolveService.java:73-101`、`FollowupService.java:64-77`），不需要挪代码。

### 根因（一句话）

`produces = text/event-stream` 会把「这个 handler 只能产出 event-stream」写进请求的 producible media types；异常冒到 `GlobalExceptionHandler` 时，`ApiError` 的 JSON 与这个约束协商失败（`HttpMediaTypeNotAcceptableException`），二次异常导致**响应体为空、状态 500**——用户看到的就是「点了没反应 / GLEAN-9002」。去掉 `produces` 后，成功路径由 `SseEmitterRetvalHandler` 设 `text/event-stream`，失败路径由内容协商拿到 `application/json`。

### 一处保留的取舍（写在这里免得被当成遗漏）

两个 `SseEmitter` 相关的响应头（`Cache-Control: no-cache`、`X-Accel-Buffering: no`）仍在控制器里、**调用服务之前**设置。因为一旦 `SseEmitter` 已开始写帧，响应已提交，再设头会抛 `IllegalStateException`；而放在服务之后又有并发竞态。副作用是**错误 JSON 也会带这两个头**——对客户端无影响（`X-Accel-Buffering` 只对 nginx 有意义，`no-cache` 对错误响应无害），判据要求的 `content-type: application/json` + 4xx + 错误包都成立。

---

## 2. 判据（§2.1 四条）

真机环境：`--spring.profiles.active=local,local-fake`（8080）+ `node demo/scripts/fake-upstream.mjs 8000`；账号 `demo_accept`。

### 判据 ① 已 `done` 的题再求解 → 409 + `GLEAN-3002` + JSON

```
POST /api/questions/1671/solve   (1671 = demo_accept 的 done 题)
status=409   content-type=application/json
body={"code":"GLEAN-3002","message":"会话已归档或题目已结束",
      "details":{"reason":"题目已解答，如需重新求解请先 retry"},"traceId":"71c560b1…"}
```

### 判据 ② 其余三类首字节前错误

```
invalid 题（1670 临时置 invalid）：
  status=409  ct=application/json
  body={"code":"GLEAN-3002", …, "details":{"reason":"题面疑似不完整，先用 POST /api/questions/1670/crop 替换题面再解"}}
他人题目（1594，属 test1）：
  status=403  ct=application/json  body={"code":"GLEAN-1006","message":"无权访问该资源", …}
不存在（99999999）：
  status=404  ct=application/json  body={"code":"GLEAN-2006","message":"资源不存在", …}
```

### 判据 ③ 正常题仍是 200 + `text/event-stream` 且出帧

```
POST /api/questions/1668/solve
status=200   content-type=text/event-stream
首帧：event:meta
      data:{"sessionId":212,"messageId":213,"questionId":1668,"intent":"NEW_SOLVE"}
（随后 event:status × 3 正常出现）
```

### 判据 ④ 日志不再新增 `Servlet.service() ... threw exception`

```
app-a72.log：'Servlet.service()' 命中 0 条；'ERROR … 500' 命中 0 条
（上面 8 次错误请求全部走完，日志零异常栈）
```

### 附：A73 的三条（同一份探针）

```
POST /api/sessions/138/messages  {"content":""}
  status=400 ct=application/json {"code":"GLEAN-9001","details":{"fields":{"content":"追问内容不能为空"}}}
POST /api/sessions/211/messages   （test1 的会话）
  status=403 ct=application/json {"code":"GLEAN-1006"}
POST /api/sessions/99999999/messages
  status=404 ct=application/json {"code":"GLEAN-3001","details":{"sessionId":99999999}}
```

探针：`demo/.tmp/exp/round023-a72.mjs`（8 条断言 **8/8 PASS**）。

---

## 3. 回归

| 命令 | 结果 |
|---|---|
| `mvnw -B -DskipTests package` | BUILD SUCCESS，`target/glean.jar` 50,637,595 B |
| `mvnw -B test` | **47 tests / 0 failures / 0 errors / 11 skipped**（默认路径） |
| `node demo/scripts/smoke-m1.mjs` | **85 通过 / 0 失败** |
| `node demo/scripts/smoke-m1-edge.mjs` | **27 通过 / 0 失败** |

前端 B48（队列按 `solveState` 重建 + 3002/3003 软错误）按 closeout 说法「已基本具备」，A72 修好后自然生效——本轮未改 web/，需要前端侧回归一次。

---

## 4. 环境备注（会影响别人复跑）

- 开工时 `demo-db` 容器是 **Exited (0)** 状态（15432 上那个监听是残留代理），应用起不来报 `Connection refused`；已 `docker start demo-db` 恢复（healthy）。
- 当前运行态：8080（`local,local-fake`）+ 8000（假上游，普通模式）两个后台 job；数据库 schema version 10。
- 测试用临时数据已还原：1670 从 `invalid` 改回 `pending`、`error_message` 清空。

---

## 5. 未做 / 下一批

- 第 2 批（A76 + A81 + A77、A79 + A80）与第 3 批（A83 + A85）未开始。
- A41（价目校准）仍阻塞，等百炼额度用尽后的真实账单。
