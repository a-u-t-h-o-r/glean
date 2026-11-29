# 待办 035 · 贴图发不出去 / 答完看不到（A131 + A132 + A133 + A134 / B98）

> 来源：所有者 2026-11-29 19:20 现场验收三句话——
> ①「现在贴图片后必须在对话框输入字才能发送」②「它会一直问是哪一步」③「如果不点进去会一直显示排队中，只有点进某题详细页才能看到答案」。
> 我按要求把形态问清后得到两条裁决：**拆完可以直接发送，发送后自动开始解答**；**对话里只显示最终答案，解析点「打开」看**。
> 契约已同步升 **v1.37**（见 §3）。

## 0. 结论与根因

| 现象 | 根因（我核到代码） | 归谁 |
| --- | --- | --- |
| 贴图后必须打字才能发 | `web/src/views/HomeView.vue:67-68` `canSend = draft.trim().length > 0 && ...`；`:455` 发送按钮 `:disabled="!canSend"`。契约 §5.3 当时也写死「`content` 必填、非空」 | 两边都要改 |
| 发出去后永远「排队中」 | 贴图只发 `POST /api/pages` + 一条消息，**没有任何地方调 `POST /api/questions/{id}/solve`**。老的「全部解答」属于 `WorkbenchView.vue`（D-2′ 已删除），并进对话时没搬过来。`web/src/components/MessagePageCard.vue` 只列状态 + 「打开」，不触发求解、也不显示答案 | 前端 |
| 一直问「你问的是第几步」 | **A131**：`FollowupService.java:103` 只把 intent 标成 `CHAT`，`:121` 仍走 `followupPrompt()`，CHAT 无题面时模型判「指代不明」回 `clarify` | 后端 |

## 1. A131（后端，**必修**，0.4 人日）：CHAT 不得发 `need_clarify`

- 判据三条（回执必须贴真实 `event:` 计数）：
  1. CHAT 会话问「求极限 lim_{x→0} sin(3x)/x」→ **无** `need_clarify`，且有 ≥5 个 `delta`；
  2. CHAT 会话问「你好，你能帮我做什么？」→ 仍 `delta`（回归）；
  3. FOLLOWUP 会话问「这一步为什么能这样代换」→ 行为不变。
- 修法：新增 `demo/src/main/resources/prompts/chat.md`（角色＝学生提问，直接作答 ≤500 字，**永不输出 clarify JSON**）；`PromptRepository` 增 `chatPrompt()`；`FollowupService` 在 `session.getQuestionId() == null` 时走 chat 分支，并把 `outcome.clarify()` 短路为 `false`。

## 2. A132（后端，**必修**，0.1 人日）：`splitBbox` 必须裁剪到 `0~1`

- 实测：新页 `813` 第 5 题 `bbox={x:0.03,y:1.08,w:0.92,h:0.22}`（`y+h=1.30`）；库内 506 条 bbox 有 6 条 `y+h>1`。
- 修法：落库前 clamp（`x,y` 截到 `[0,1]`，`w ≤ 1-x`、`h ≤ 1-y`），越界打 WARN 带 `pageId`/`orderIndex`。
- 判据：① 重新识图同一张图，`select count(*) ... where (split_bbox->>'y')::float + (split_bbox->>'h')::float > 1.0` 不新增；② 补一条 `y=1.08` 入单测，断言落库 `y+h ≤ 1`。

## 3. A133（后端，0.2 人日）：`content` 为空时也受理（当 `pageId` 非空）

- 现状：`FollowupRequest` 的 `content` 校验要求非空 → 空内容即使带 `pageId` 也 400。
- 目标（契约 v1.37 §5.3）：`pageId` 非空时允许 `content=""`，语义「直接解答这一页」，落库 `content_md=""`；`content` 与 `pageId` 都为空 → `GLEAN-9001`（`details.fields.content`）。
- 判据：① `POST /api/sessions/{id}/messages` body `{"content":"","pageId":<已拆页>}` → SSE 正常（`meta → status… → delta… → done`）；② `{"content":""}` 无 `pageId` → `400 GLEAN-9001` 且 `details.fields.content` 有值；③ `content` 仍受 ≤4000 字约束。

## 4. A134（后端，0.2 人日）：`QuestionSummary` 增 `shortAnswer`

- 现状：`demo/src/main/java/com/glean/domain/dto/QuestionSummary.java:13-21` 只有 `id/orderIndex/subject/stemMd/stemBlocks/splitConfidence/splitBbox/solveState`；答案只在 `GET /api/questions/{id}` 详情里（前端为看一眼答案得逐题拉详情）。
- 目标：`QuestionSummary` 增 `shortAnswer`（取自 `question.short_answer`），`POST /api/pages` 的 `questions[]` 与 `GET /api/questions` 的 `items[]` 都要带（两者本来就共用这个 DTO）。
- 判据：① `GET /api/questions?pageId=<已解答页>` 的 `items[]` 每条都有 `shortAnswer` 键（`done` 才有值，其余 `null`）；② 抽 3 条 `done` 题，`shortAnswer` 与库内 `question.short_answer` 逐字相等；③ 契约示例里的字段顺序不必对齐，但键必须存在。

## 5. B98（前端，1.0 人日）：发送闸门 + 自动解答 + 卡上显示答案

三处改动，都在 `web/src/views/HomeView.vue` 与 `web/src/components/MessagePageCard.vue`：

1. **发送闸门**（`HomeView.vue:67-68`、`:455`）：`canSend = (draft.trim().length > 0 || attachedPageId !== null) && !draftTooLong && !sending`；发送时 `content: draft.trim()`（可为空串）、`pageId: attachedPageId`。
2. **自动解答**：消息 `done` 之后，若该条消息带 `pageId` → 取这一页的题，把 `solveState` 还是 `pending/failed` 的题**按 `orderIndex` 串行**跑 `streamSolve`（复用 `web/src/composables/useSolveQueue.ts` 的 `load()` + `run()`，它有并发 1/用户、`GLEAN-3003` 退避、`retryOne` 的现成逻辑）。**不要显示 `delta` 文本**（所有者只要答案），每题 `done` 后重拉一次 `GET /api/questions?pageId=` 刷新状态与 `shortAnswer`。
3. **卡片显示**（`MessagePageCard.vue`）：`done` 的行右侧显示 `COPY.home.answerPrefix + shortAnswer`；`shortAnswer` 为 `null` → 显示「已完成」；`pending`/`running` 用现有「排队中/解答中」但**必须有进度感**（自动解答跑起来后自然变化）；`failed` 行给「重试」。保留「打开」跳 `/questions/{id}` 看完整解析。

**判据（贴真实请求/事件计数）**：
1. 贴图 → 拆完 → **不打字**直接点发送 → 请求体是 `{"content":"","pageId":N}`，消息正常发出；
2. 发送后 10 秒内能看到该页每题的 `POST /api/questions/{id}/solve` 各 1 次（串行，不并发）；
3. 卡片上每题 `done` 后显示最终答案一行；下拉/刷新后仍在（不依赖内存）；
4. 全程**不出现** `need_clarify`（依赖 A131 先修）；
5. 失败题有「重试」，点击后只重跑那一题。

## 6. 我改的契约（v1.37）

| 位置 | 改动 |
| --- | --- |
| 版本行 | v1.36 → **v1.37**（2026-11-29） |
| §5.3 请求字段 | `content` 可为空串（仅 `pageId` 非空时），语义「直接解答这一页」；两者都空 → `GLEAN-9001`；空内容气泡显示占位，不渲染空白 |
| §5.2 `POST /api/pages` 说明 | 新增 `shortAnswer` 只读字段规则（`done` 时为首句 ≤200 字，否则 `null`） |
| §5.2 `GET /api/questions` | 示例补 `shortAnswer`；明确「前端不得为了显示答案逐题拉详情」 |
| §10 changelog | 追加 v1.37 行（含现场实测背景） |
| 两份手册 `:3` | 后端 `**api-spec v1.37（2026-11-29）**`、前端 `**api-spec v1.37**（2026-11-29）` |

## 7. 顺序

`A131`（否则一切提问都被打断）→ `A133` + `A134`（同一批迁移无关，纯 Java）→ `A132` → `B98`。前端可以在 A133/A134 落地后自测；A131 未修前 B98 的判据 4 过不去。
