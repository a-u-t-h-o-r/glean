# agent-todos-005 前端实现记录 001（B28 / B29）

- 文档版本：v1.0（2026-11-22）
- 对应派发：`docs/agent-todos-005.md` §4「前端」B28、B29（B30 见 §4）
- 契约基线：`docs/api-spec.md` v1.9（本次涉及的实体：skip / retry / public knowledge-points / public questions）
- 纪律：本文件只新增，不改写 `agent-todos-005.md` 与既有记录文档（用户 2026-11-20 指令）

---

## 1. 结论

| 项 | 状态 | 一句话 |
|---|---|---|
| B28 retry / skip 重跑 | **完成** | done 题点跳过 → 409 `GLEAN-3002` → 黄色软提示「该题已解答，如需重做请先重试」，不弹红框；`retry` 后的新 `sessionId` 会被带进下一次 `/solve` |
| B29 公共库组树 + 待复核小标 | **完成** | 32 个知识点按 `parentId` 客户端组树（最大深度 3），公共题详情「来源」取 `provenance.source`，`verifiedBy=pending` 的题显示灰色「待复核」 |
| B30 真实数据走查 | **未开工** | 依赖 A31 之后的真上游产出与沉淀数据；当前账号里还没有可供走查的真实沉淀/卡片/复习项 |

---

## 2. 契约与后端实测（本轮自己跑出来的，不是文档复述）

| 调用 | 结果 |
|---|---|
| `GET /api/public/knowledge-points?page=1&size=100` | 200，`total=32`，32 个里 29 个 `parentId` 非空（可以组树） |
| `GET /api/public/knowledge-points/20` | 200，`code=MATH.CALC.DIFF.CHAIN`、`level=3`、`publicQuestionCount=2` |
| `GET /api/public/questions/26` | 200，`provenance` 是**对象** `{url,page,year,source,verifiedBy}`，`verifiedBy="pending"`；顶层没有 `verifiedBy` |
| `POST /api/questions/{id}/skip`（`done` 题） | 409 `GLEAN-3002`，`details.reason="题目已解答完成；如需重做请先 retry"` |
| `POST /api/questions/{id}/skip`（`running` 题） | 429 `GLEAN-3003` + `details.retryAfter=5` |
| `POST /api/questions/{id}/retry` | 200 `{questionId, solveState:"running", sessionId}`；带该 `sessionId` 再 `/solve`，SSE `meta.sessionId` 与新 id 一致 |
| `POST /api/pages/{pageId}/crop`（空页 + `stemMd`） | 201 `{question{id,createSource:"MANUAL_CROP"}}`，`questionCount` 0→1（空页唯一补题通道） |

口径落地位置（`agent-todos-005.md` §C）：

- 口径 16「`GLEAN-3004` 永不下发」→ `web/src/composables/useSolveQueue.ts` 的 `onNeedClarify` 已改为只记录提示文本，删掉了原先伪造 `GLEAN-3004` 并把题置 failed 的分支。
- 口径 17「retry 一定新建会话」→ 同一文件 `solveOne()` 用 `item.useRetriedSession` 决定是否把 `sessionId` 传给 `/solve`，只有刚 retry 过才传；`retryOne()` 成功后置 true，用后即清。
- 口径 18「3002/3003 不是失败」→ `web/src/components/PageResultPanel.vue` 的 `skip()` 对 3002/3003 走 `ElMessage.warning`，题行错误块加 `isSoftError()` 判定走 `.is-soft` 浅黄样式，不出现红色失败态。
- 口径 19「无 tree 端点，客户端组树」→ `web/src/views/LibraryView.vue` 的 `loadPublic()` 一次取 `size=100`，`publicTree` 按 `parentId` 组树，找不到父节点的挂根（不丢数据）。
- 口径 20「未复核题只加灰标」→ `web/src/views/KnowledgePointView.vue` 的 `isUnverified()` 读 `provenance.verifiedBy`，非 `verified` 时渲染 `待复核` 灰 tag，不阻断阅读与引用。

---

## 3. 代码改动清单

| 文件 | 改动 |
|---|---|
| `web/src/api/types.ts` | 新增 `PublicQuestionProvenance`，`PublicQuestion.provenance` 由 `string \| null` 改为 `PublicQuestionProvenance \| null`（实测后端返回对象，原类型是错的） |
| `web/src/api/public.ts` | 未改（3 个只读端点已够用；确认契约里不存在 `/public/knowledge-points/{id}/questions`） |
| `web/src/views/LibraryView.vue` | 公共库由「平铺 + 分页」改为 `el-tree` 组树；删除 `publicPage/publicSize/publicTotal` 与 `.public-list` / `.public-pager` 样式 |
| `web/src/views/KnowledgePointView.vue` | 公共题详情「来源」改读 `provenance.source`（原来会渲染成 `[object Object]`）；新增「待复核」灰标；答案区由纯文本改为 `MarkdownView`（原来原样显示 `$y'=\dfrac{1}{\sqrt{x^2+1}}$`） |
| `web/src/components/PageResultPanel.vue` | `isSoftError()` + `.question-item__error.is-soft` + `.question-item__clarify`（追问提示）；`skip()` 的 3002/3003 走 warning 提示 |
| `web/src/composables/useSolveQueue.ts` | `QueueItem` 增 `clarify` / `useRetriedSession`；`onNeedClarify` 只记提示；`retryOne()` 成功后标记用新会话 |
| `web/src/utils/copy.ts` | 新增 `workbench.skipDoneNeedsRetry`、`workbench.skipRunning`、`workbench.clarifyPrefix`、`library.unverified` |

---

## 4. 验收证据

脚本（一次性，均在 `web/.tmp/`，不进 `package.json`）：`ui-b2829.mjs`、`ui-b29-dialog.mjs`

`node .tmp/ui-b2829.mjs` → **10/10 PASS**

| 用例 | 实测 |
|---|---|
| 公共库组树 | `nodes=32 有子节点的=12 最大深度=3` |
| 公共题详情来源 | `来源 同济大学数学系《高等数学》第七版 上册…第二章 §2.3 复合函数的求导法则` |
| 待复核灰标 | 出现（`verifiedBy=pending`） |
| 空页补题（crop + stemMd） | 201 `id=1122` |
| done 题 skip | 409 `GLEAN-3002` |
| UI 软提示 | `该题已解答，如需重做请先重试`，无红色错误块 |
| 无 pageerror / 无 5174 请求 | 62 次 `/api` 全打 8080 |

截图：`web/.tmp/shots/b29-public-tree.png`（三级树）、`b29-public-question.png`、`b29-public-dialog.png`（来源 + 待复核 + 公式已渲染）、`b28-skip-soft.png`

闸门：

| 命令 | 结果 |
|---|---|
| `npm run typecheck` | exit 0 |
| `npm run check:copy` | 文案检查通过：无裸中文、无禁词 |
| `npm run build` | `✓ built in 7.46s`（`MarkdownView` 418.21 kB / gzip 141.38 kB，`index` 1,095.29 kB / gzip 363.15 kB；>500kB 警告为已知项） |

---

## 5. 顺带修掉的两个真实缺陷

1. `PublicQuestion.provenance` 类型错（声明成 `string`），导致公共题详情把对象渲染成 `[object Object]`；改动见 §3。
2. 公共题「答案」字段直接插值，KaTeX 源码裸露在界面上；已改为 `MarkdownView` 渲染，与工作台答案一致。

## 6. 未完成 / 待条件

- B30：需要真实沉淀、卡片、复习项（真上游产出 + 闸门通过之后）。目前账号里没有可用数据，`/reviews/due` 与 `/cards` 都为空，走查会退化成空态检查，没有验证价值。
- 待复核灰标的「反向」用例（`verifiedBy=verified` 时不显示灰标）：库里现有 40 道公共题全是 `pending`，没有 `verified` 样本，等复核流程落库后再补一条。
