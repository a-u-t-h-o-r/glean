# 待办 030 —— round-032 交付核实（A126 SSE 错误响应 + 三包交付）与下一轮派发

> 版本：**v1.0**（2026-11-29）
> 来源交付：`docs/backend-a126-sse-error-json-001.md`（103 行）、`docs/refactor-consolidated-delivery-001.md`（78 行）
> 依赖契约：`docs/api-spec.md` **v1.32**（本轮由我改动，见 §2）
> 权威顺序：契约 > PRD > 本待办。本文只写「谁做什么、怎么验收」，字段级细节一律以契约为准。

---

## 0. 核实表（我自跑、自打、自取，不采信自述）

| # | 交付声称 | 我的核实方式 | 结论 |
|---|---|---|---|
| 1 | `GlobalExceptionHandler` 绕开内容协商直写 JSON | 读 `demo/src/main/java/com/glean/config/GlobalExceptionHandler.java:24`（import servlet）、`:50/:63/:71/:83/:91/:97/:108` 七个 handler 签名 `(…, HttpServletResponse)` 返回 `void`、`:116`/`:126` 两个 `write` 重载、`:127 isCommitted` 早退、`:133 setContentType`、`:140 objectMapper.writeValue` | ✅ 成立 |
| 2 | 追问端点漏释放并发闸门已修 | `demo/src/main/java/com/glean/service/FollowupService.java:80-82` 三个回调 → `release(...)`、`:85`、`:170 finally`、`:199-205` `release = unregister + releaseSolve` | ✅ 成立（**这是本轮最有价值的发现**：原缺陷会让该用户永久吃 `GLEAN-3003`，只能重启恢复） |
| 3 | 新增 `SseGateTest` 三例 | `demo/src/test/java/com/glean/m2/SseGateTest.java`：`acquireSucceedsThenBlocksUntilReleased` / `unregisterAloneDoesNotReleaseGate` / `gateIsPerUser` | ✅ 三例都在，且把缺陷形状固定成测试 |
| 4 | 测试通过 | 我自跑 `mvnw -B test`（日志 `demo\.tmp\test-20261129-151259.log`） | ✅ `Tests run: 77, Failures: 0, Errors: 0, Skipped: 11` + BUILD SUCCESS |
| 5 | SSE 客户端拿到 4xx JSON | 活体 `curl -H 'Accept: text/event-stream'` + 空 `content`（8080 = pid 7100） | ✅ `HTTP/1.1 400` + `Content-Type: application/json;charset=UTF-8` + 157 字节四键包；修复前是 `500` 空体 |
| 6 | 闸门不再泄漏 | 同一 token 连发 3 次正常追问 | ✅ 三次全 `200`，帧统计各 `meta×1 status×3 delta×15 done×1` |
| 7 | 首页已是真会话（B58） | 读 `web/src/views/HomeView.vue`（514 行）+ 自跑 `node .tmp/ui-chat-real.mjs` | ✅ 真 SSE（无假打字机）、7/7 PASS |
| 8 | 包 F 的 B72/B73/B75 | `web/src/layouts/AppSidebar.vue:30-34` 五项、`/cards` 重定向、`ProfileView.vue` 双 tab + `router.replace` | ✅ 成立 |
| 9 | 前端三闸门 | 我自跑 `typecheck` / `check:copy` / `build`（`web\.tmp\gates-20261129-151433.log`） | ✅ 全过；`index-DuIWjPO1.js` 1,109.65 kB / gzip 368.28 kB；主入口 `echarts\|zrender` 命中 **0** |
| 10 | B59 因缺 `message.pageId` 阻塞 | `docs/api-spec.md:509` 的 `cardOrigin` 只有三值；`message` 表原无 `pageId` | ✅ 阻塞真实存在（已由我升 v1.32 解阻） |
| 11 | B74 因缺「系统生成」数据源阻塞 | 同上（`cardOrigin` 三值，无此语义） | ✅ 阻塞真实存在，**判不落**（见 §4.3） |
| 12 | B89/B90 | 查 `docs/agent-todos-028-impl-001.md:11-12` + 全仓文档 + 库内 `subject` 词表 | ❌ **仍无回执**（详见 §1.1） |

---

## 1. 需要纠正的三处说法

### 1.1 B89/B90「被环境阻塞」这次是真的没做，而环境一直是好的

- `docs/agent-todos-028-impl-001.md:11-12` 把 B89/B90 记成「被环境阻塞」。事实：`subject` 词表里 `TESTSUB` 在 14:35 我起环境时是 `ACTIVE`（`sort_order=99`），而现在已 `DISABLED`——说明**有人跑过收尾动作**，但**没有交回执**。
- 结论按「未完成」计。B93 要求补回执（§4.2）。

### 1.2 B-09 的两条要求本来就是互斥的，是我在 029 §1 写错了

`docs/agent-todos-029.md` §1 同时写了「不新增历史条目」和「后退回到上一个 tab」。页签用 `replaceState` 时后者不可能成立；用 `pushState` 则前者不成立。**保持 `replaceState`，撤回「后退回到上一个 tab」**（已写进契约 v1.32 的「本版不含」）。

### 1.3 `card` 表 23 → 30 是探针造的，不是缺陷

14:35 我抽到的 30 张里，有 7 张是 B74 探针建的。清理口径仍是 `demo/scripts/cleanup-import-batches.sql`；卡片**不要手工删**（有复习关联）。

---

## 2. 我本轮改的契约（v1.32，已落并 grep 自检）

1. §3.6 `message` 表新增 `page_id` / `pageId`（bigint FK→page，NULL）。
2. §5.3 请求新增可选 `pageId`；`GET /messages` 响应补 `pageId`。
3. §5.3 特有错误补 `GLEAN-2006`（`pageId` 不存在或非本人）、`GLEAN-2009`（页状态不是 `parsed`）。
4. §6.4 补「错误响应一律 `application/json`，与 `Accept` 无关」——**A126 已由我活体验证通过**，前端可删「空体 500」兜底分支。
5. §10 changelog 新增 v1.32 行；表数仍 22（字段 +1）。

---

## 3. 后端派发（两条，同一个迁移）

### A127 —— 把 `pageId` 真正落库与下发（P1）

- `V16__message_page_id.sql`：`alter table message add column page_id bigint references page(id);`（可空；不建索引不够用，加 `create index ix_message_page on message(page_id) where page_id is not null;`）。
- `Message` 实体加 `pageId`；`MessageResponse`（`GET /api/sessions/{id}/messages` 的元素）加 `pageId`。
- 消息落库处写入：`POST /api/sessions/{id}/messages` 带 `pageId` 时落到该条 USER 消息，并**同时**落到它触发的 ASSISTANT 消息（同一次请求，两个 `message` 行的 `page_id` 相同）。
- 判据：① `select count(*) from message where page_id is not null` 在跑完一次带 `pageId` 的追问后 ≥ 2；② `GET /messages` 每条都带 `pageId` 键（无则 `null`）；③ 不带 `pageId` 的旧消息不受影响。

### A128 —— `pageId` 的三类校验（P1，与 A127 同批）

- 页不存在、或 `page.user_id <> 当前用户` → `GLEAN-2006`（404）。
- 页 `status <> 'parsed'` → `GLEAN-2009`（400）。
- 校验**必须在 SSE 首字节之前**完成（A126 之后这条路径已能正确返回 JSON，写测试固定：`Accept: text/event-stream` + 非法 `pageId` → 4xx JSON）。
- 判据：三种错误各一个测试；错误响应 `Content-Type` 是 `application/json`。

---

## 4. 前端派发（三条）

### 4.1 B92 —— 消息内题目卡接 `pageId`（P2，等 A127/A128）

- 有 `pageId` 的消息下方渲染题目卡，数据用 `GET /api/questions?pageId={pageId}`（**不要**用 `pageId` 去猜题号）。
- 卡片复用现有题目卡组件；无 `pageId` 的消息不渲染任何占位。
- 判据：真会话里挂页后刷新页面，卡片仍在；错误页（403/404）时卡片区显示文案而不是破图。

### 4.2 B93 —— 补 B89/B90 回执（P0，最快）

- 跑 `web/.tmp/ui-027.mjs`（词表已有 `TESTSUB`？没有就先 `insert` 一条 `TESTSUB`/`sort_order=99`/`ACTIVE`）。
- 跑完 `update subject set status='DISABLED' where code='TESTSUB';` 并**在回执里写这两条 SQL 的执行结果**。
- 判据：回执含「改库 → 下拉多一项」「置 DISABLED → 下拉少一项」两条实测证据，不许只写「已验过 API」。

### 4.3 B94 —— B-09 定案：不改代码（P0，只是结论）

- 保持 `replaceState`；不回退到 `pushState`。验收清单 §B 的 B-09 改为「已定案」。
- **B74 判不落**：`cardOrigin` 只有 `MANUAL`/`SEDIMENT`/`SUGGEST`，没有「系统生成」的数据源。等真有自动建卡再谈，不许造第二套叫法。

---

## 5. 明确不做（防止再发明）

1. 不加 `session.kind`（`mode` 已够用，同义字段只会分裂真相）。
2. 不给 `cardOrigin` 加值、不改卡片三态徽标文案。
3. 不做假流式 / 打字机 / 假「正在思考」。
4. 不在消息里伪造 `questionId` 或 `anchors`（CHAT 会话恒 `null` / `[]`）。

---

## 6. 我的文档动作（已完成 / 待做）

| 动作 | 状态 |
|---|---|
| 契约升 v1.32（六处 + changelog） | ✅ 已完成，1622 行 |
| 两份手册 `:3` 同步 v1.32 | ✅ 已完成 |
| 本待办 030 | ✅ 本次新建 |
| 提交代码 + 文档 | 待执行 |

---

## 7. 两端各一句话

- **后端**：先做 A127+A128（一个迁移、一个校验，约 0.5 人日），做完请回「`message.page_id` 已落库 + 三类错误各有测试」。
- **前端**：先做 B93（补两份回执，30 分钟内），再做 B94（只改文档结论，不动代码）；B92 等后端 A127 落地后再接。
