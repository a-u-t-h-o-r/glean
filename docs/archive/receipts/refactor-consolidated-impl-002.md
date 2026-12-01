# refactor-consolidated 实施记录 002（B60 追问 composer + 包 C/F 阻塞取证）

- 针对文档：`docs/refactor-consolidated-001.md` §3（包 B → 包 C → 包 F，顺序执行）、`docs/chat-first-001.md`、`docs/chat-first-002.md`
- 只新增，不改写既有的 `docs/refactor-consolidated-impl-001.md`
- 记录时间：2026-11-28；真链路账号 `b60<stamp>`（本轮新建，库里未复用旧号）

## 0. 回执总表

| 编号 | 状态 | 说明 |
|---|---|---|
| B76 管理台骨架 + 守卫 + 双入口 | ✅ 完成 | 见 `refactor-consolidated-impl-001.md` |
| B77 管理台看板（ECharts 只进 /admin chunk） | ✅ 完成 | 同上；主入口 gzip 357.03 kB，未增长 |
| **B60 SolveView 追问 composer + 历史渲染** | ✅ **完成** | 本文 §1–§2；真链路 12/12 |
| B58 新建 ChatHomeView（消息流 + composer，`/` 重定向） | ⛔ 阻塞 | 需要 `page.source=TEXT` 与文本建页入参；契约仍 v1.25 |
| B59 PageResultPanel 改消息内卡片 | ⛔ 阻塞 | 依赖 B58 的消息结构 |
| B63 AnswerIndexCard（答案索引卡） | ⛔ 阻塞 | 需要 `question.short_answer`（varchar(80)），契约与库都没有 |
| B64 视觉骨架（空态问候 / 底部大 composer / 右侧气泡 / 侧栏收起） | ⛔ 阻塞 | 依赖 B58 的容器 |
| B65 就地展开流式 | ⛔ 阻塞 | 依赖 B58 |
| B66 解答下方就地追问 | ⛔ 阻塞 | 依赖 B58/B59 |
| B72–B75 我的页与卡片自动化 | ⛔ 阻塞 | 需要 `GET /api/me/stats`、`card.origin`，后端与契约都没有 |

## 1. B60 代码改动

`web/src/views/SolveView.vue`（531 行）：

- 新增状态：`followupText`、`followupSending`、`followupStream`、`followupError`、`followupClarify`、`followupAbort`（`AbortController`）。
- `thread`：把 `messages` 里的 `USER` / `ASSISTANT` 合成一条时间线渲染，用户气泡右对齐（`.solve-bubble`，背景 `--glean-accent-soft`），助手消息仍走 `MarkdownView`。
- `canFollowup`：有 `latestSessionId` 才允许追问；没有会话时 composer 禁用并提示「先解一次这题」。
- `sendFollowup()`：`streamMessage(sessionId, { content, anchors: { questionId, stepNo: null, quote: '' } }, { onDelta, onNeedClarify, onError }, { signal })`，流结束后 `reloadMessages(sessionId)` 以服务端为事实源重拉（口径 64「队列/会话不得以内存为事实源」）。
- 错误分流：`GLEAN-3002` → 「这次会话已归档，重新解题即可继续追问」（`COPY.solve.followupArchived`）；`GLEAN-3001` → `followupMissing`；其余落 `el-alert` 带错误码。
- `onFollowupKeydown`：Enter 发送、Shift+Enter 换行（与工作台一致）。
- `onBeforeUnmount` 追加 `followupAbort?.abort()`；删除不再使用的 `answers` computed。

`web/src/utils/copy.ts` 新增 `solve.*`：`followupPlaceholder`、`followupSend`（发送追问）、`followupSending`、`followupHint`、`followupNeedSolve`、`followupArchived`、`followupMissing`、`followupFailed`、`youPrefix`。

设计取舍：**没有新建会话**。`POST /api/sessions` 按 api-spec §5.4 只用于 CHAT；解题与追问都由 `solve` / `messages` 自动建会话，所以追问直接复用 `question.latestSessionId`，避免造出两条并行会话。

## 2. 真链路验收（`web/.tmp/ui-b60.mjs`，12/12）

真实后端 8080 + 假上游 8000 + vite 5173，账号当轮新注册（`userId=322`）：

```
PASS  注册成功                       userId=322
PASS  建页成功                       pageId=651 status=parsed q=3
PASS  首解建立会话                   sessionId=238
PASS  首解完成                       messageId=239
PASS  追问 composer 出现在详情页
PASS  追问后助手多了一条消息         before=1 after=2
PASS  用户气泡显示追问原文           ["第二步为什么可以直接代入？请只用一句话回答。"]
PASS  新解答有正文                   「答案：1/2 ## 分步解析 …」
PASS  没有错误提示
PASS  刷新后仍有用户气泡             （数据来自 GET /api/sessions/238/messages）
PASS  刷新后助手消息数一致           2 vs 2
PASS  无页面异常
```

截图：`web/.tmp/shots/b60-composer.png`（composer + 发送按钮）、`b60-followup.png`（用户气泡 + 第二条助手回答）。

闸门：`npm run typecheck` exit 0、`npm run check:copy`「文案检查通过：无裸中文、无禁词」。

## 3. 阻塞取证（逐条实测，不是猜）

| 依赖 | 实测命令/位置 | 结果 |
|---|---|---|
| 契约版本 | `docs/api-spec.md:2` | `版本：**v1.25**`（v1.26/v1.27 未落） |
| `page.source=TEXT` | `docs/api-spec.md:180` | 仍是 `PASTE \| UPLOAD \| CAPTURE` |
| `question.short_answer` | `Select-String -Pattern short_answer`（全仓） | 0 命中 |
| 文本建页入参 | `demo/src/main/java/.../PageController.java:39` | `@RequestParam("file") MultipartFile file`（file 必填，无 `text`） |
| 迁移脚本 | `demo/src/main/resources/db/migration` | 只到 `V13__subject_vocab.sql`，无 `*page_text_input*` / `*short_answer*` |
| 卡片自动化 | `Select-String -Pattern "card.origin\|origin"`（契约） | 0 命中；后端也无 `CardAuto` |
| 我的页统计 | `Select-String -Pattern "/api/me/stats"` | 0 命中 |

结论：包 C 的 6 条与包 F 的 4 条，若现在动手就必然要自造字段名或自造端点，直接违反「不改字段名」的纪律，所以停在这里等契约与后端。

## 4. 解阻后我可以立刻开工的条件

1. `docs/api-spec.md` 升到 **v1.26**，且 §3 的 `page.source` 加 `TEXT`、建页入参写明 `text` 字段的必填/互斥规则（`file` 与 `text` 二选一）、`question.short_answer` 字段与「后端从 `【短答案】…` 解析」的说明。
2. 后端 A97–A101 落地：文本建页、短答案解析、`solve` 输出带短答案、迁移 `V14`。
3. 包 F 需要 **v1.27**：`card.origin`、`GET /api/me/stats` 的响应形状（字段名我要照抄，不接受我这边的推断）。
4. 想让我把看板真数据跑完：给我一句 `UPDATE app_user SET role='ADMIN' WHERE username='<某账号>'`（我没权限连库）。

## 5. 顺手记下的两件事（不属本轮范围）

- `/api/admin/stats` 的真实 DTO 已在后端实现，但**没有任何文档写它**——我在 `impl-001` 里按 javadoc + 响应实测绑定，属于「先实现后补契约」。建议 v1.28 把它写进 api-spec，否则下一个人只能再摸一遍。
- 主站「公共库」页签仍对所有用户可见，而 `/api/public/**` 已只给 ADMIN → 普通用户点进去会吃 403。这是包 D 的 B71（未派发），我按纪律没动。
