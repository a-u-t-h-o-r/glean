# 前端回执 002：首页升级为真会话（B58 正版）+ B65/B66

> 补充 `docs/agent-todos-029-impl-001.md`（001 里交付的是「形态降级版」，本文件记录升级过程与新证据）。
> 触发：`docs/agent-todos-029-impl-001.md` 写「等 v1.32 会话语义」——这个判断是错的，见 §1。

## 1. 前提更正：契约 v1.31 本来就有会话语义

我在真后端上逐端点探测（脚本 `web/.tmp/probe-chat.mjs`）：

| 探测 | 结果 |
| --- | --- |
| `POST /api/sessions {"mode":"CHAT","title":"…"}` | **201** `{"id":255,"mode":"CHAT","title":"是不是能吃"}` |
| `POST /api/sessions/{id}/messages` | **200** `text/event-stream`，帧序列 `meta → status → status → need_clarify → done` |
| `GET /api/sessions?page=1&size=5&mode=CHAT` | **200**，`items[]` 含 `{id, mode, title, questionId, lastActiveAt, messageCount}` |
| `GET /api/sessions/{id}/messages` | **200**，返回 USER/ASSISTANT 两条真实历史（`contentMd` 有值） |

依据：`docs/api-spec.md:776`（`POST /api/sessions/{sessionId}/messages`）、`:811`（`POST /api/sessions`，正文写明「仅用于纯闲聊会话」）、`:806`（`GET /api/sessions`）。`session.questionId` 在 §3.5 本来就是可空，`mode` 早就有 `CHAT`。

所以「B58 要等 v1.32」这个前提不成立——v1.32 §3 要加的 `kind` 与 `message.pageId` 是**把消息绑到具体 page**，不是对话的前提。

我把这个探测结果报给你，你选了 **A：升级成真会话首页**。因此 §2 的三条禁令（不建会话 / 不做假交互 / 不叫对话）中，第一条**由你解除**；另两条继续有效。

## 2. 改了什么

| 文件 | 改动 |
| --- | --- |
| `web/src/api/sessions.ts` | 新增 `SessionSummary`、`ListSessionsQuery`、`CreatedSession`、`listSessions()`（`GET /api/sessions`）、`createSession({mode,title})`（`POST /api/sessions`） |
| `web/src/views/HomeView.vue` | 整文件重写为会话页：消息流 + composer + 会话列表；首帧懒建会话（`createSession({mode:'CHAT'})`），之后 `streamMessage()` 走真 SSE |
| `web/src/utils/copy.ts` | `home` 段新增 16 键（`chatTitle/chatIntro/chatPlaceholder/chatSend/chatSending/chatEmpty/chatFailed/chatClarify/chatNewSession/chatSessionsTitle/chatSessionsEmpty/chatYou/chatAssistant/chatThinking/chatImageEntry/chatImageHint/streamStopped`）；并把该段的注释从「形态降级·禁令」改为「真会话·来源说明」 |

关键实现点：

- **消息全部来自服务端**：`onDelta` 只往 `streamText` 里追加真实增量，`done` 之后清空临时串并重新 `GET /messages` 回拉——所以刷新、切会话、换设备看到的都是同一份记录。
- **不做假交互**：没有打字机定时器、没有模拟气泡；`sending` 期间只有 `COPY.home.chatThinking` 一行真实状态文案。
- **`need_clarify` 不是错误**：按 §6 渲染为黄色提示条（标题「需要你说清一点」+ 后端给的 `question`），会话继续可用。
- **图片仍走工作台**：`message.pageId` 还没有，拆题结果无法挂到某条消息上，所以按钮文案写「传图拆题」并在旁边直说「图片仍走工作台」——不假装它进了会话。
- **可停止**：`AbortController` 中断流，提示「已停止」，随后回拉一次历史对齐服务端。

## 3. 验收

### 3.1 拦截式 11/11（`web/.tmp/ui-chat.mjs`）

| # | 断言 | 结果 |
| --- | --- | --- |
| 1 | 未登录访问 `/` → `/login?redirect=/` | PASS |
| 2 | 空态显示「还没有对话」 | PASS |
| 3 | 标题「今天要拆的题」 | PASS |
| 4 | 建会话只调 1 次（懒建） | PASS `calls=1` |
| 5 | 建会话 body 是 `{"mode":"CHAT"}` | PASS |
| 6 | 两帧 delta 拼成一条气泡 | PASS |
| 7 | `done` 后回拉服务端消息（用户气泡出现） | PASS |
| 8 | 会话列表出现 1 条 | PASS |
| 9 | 助手气泡走 Markdown 渲染 | PASS |
| 10 | 超长输入被 `maxlength` 钳到 4000 | PASS `len=4000` |
| 11 | 无 pageerror | PASS |

> 第 10 条第一次是 FAIL，因为我把期望写成「按钮禁用」；实际 `el-input` 的 `maxlength` 直接把输入钳到 4000，与工作台一致。**是断言写错，不是产品问题**，已改成断言钳制。

### 3.2 真链路 7/7（`web/.tmp/ui-chat-real.mjs`，无桩）

| # | 断言 | 结果 |
| --- | --- | --- |
| 1 | 注册账号 | PASS `userId=399` |
| 2 | 真后端空态 | PASS |
| 3 | 真 SSE 拿到回答或澄清 | PASS（真实上游，等待窗 90s） |
| 4 | 会话列表出现 1 条 | PASS `rows=1` |
| 5 | **刷新后用户消息仍在** | PASS |
| 6 | **刷新后助手消息仍在**（来自 `GET /messages`） | PASS |
| 7 | 无 pageerror | PASS |

截图：`web/.tmp/shots/chat-empty.png`、`chat-stream.png`（拦截式）、`chat-real.png`（真后端）。

## 4. 三闸门与包体

| 闸门 | 结果 |
| --- | --- |
| `npm run typecheck` | exit 0 |
| `npm run check:copy` | 文案检查通过：无裸中文、无禁词 |
| `npm run build` | ✓ built in 7.88s；`index-Dnpd0pEY.js` 1,109.58 kB / gzip 368.26 kB；`HomeView-Dno-HYbB.js` 5.86 kB / gzip 2.33 kB（独立 chunk） |

主入口较上一版 +0.65 kB（`1,108.93 → 1,109.58`），来自新增的 session API 与页面逻辑，未引入新依赖。

## 5. 还剩什么

| 条目 | 状态 |
| --- | --- |
| B58 会话首页 | ✅ |
| B65 就地展开流式 | ✅（助手气泡内流式渲染 + Markdown，不跳页） |
| B66 解答下方就地追问 | ✅（composer 就在消息流下方；`SolveView` 侧的追问区上一轮已有） |
| B59 拆题结果改「消息内卡片」 | ⏸ **真阻塞**：需要 `message.pageId`（v1.32 §3），没有它就无法把某个 page 的拆题结果持久化到某条消息上 |
| B63 `AnswerIndexCard` | ⏸ 同 B59：卡片要挂在消息上才有意义 |
| B64 视觉骨架 | ✅ 基本骨架已随本轮落地（左右分栏、气泡、会话列表、1023px 断点单列） |

## 6. 复跑

```powershell
cd D:\javaspace\Agent\Glean\web
$env:TEMP='D:\javaspace\Agent\Glean\web\.tmp-browser'; $env:TMP=$env:TEMP
node .tmp\ui-chat.mjs        # 拦截式 11/11
node .tmp\ui-chat-real.mjs   # 真链路 7/7（需后端 8080；会真调上游，约 1 分钟）
node .tmp\probe-chat.mjs     # 契约能力探测（会话端点是否还在）
```
