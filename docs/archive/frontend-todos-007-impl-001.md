# todos-007 前端实施记录 001（B36 掌握度口径 + 复习闭环验证）

- 针对文档：`docs/agent-todos-007.md`（v1.0，依赖契约 api-spec v1.10）§6 前端 B34–B36、§7 口径 26–28
- 只记录本轮新增，不改写 `agent-todos-007.md` 与既有的 `frontend-todos-005/006-impl-*`
- 记录时间：2026-11-22；走查账号 `b30128889`

## 0. 结论表

| 项 | 状态 | 依据 |
|---|---|---|
| **B36** `mastery=null` 显示「—」+ 复习闭环验证 | **完成** | 代码改动 + UI 走查 9/9 + API 端到端实测 |
| B34 draft 态走查 | **仍阻塞（缺样本）** | `GET /api/sediments/pending` 实测 `total=0`，A38 的低质量开关尚未落 |
| B35 待复核反向用例 | **仍阻塞（缺签字）** | 40 条公共题 `provenance.verifiedBy` 全 `pending` |

## 1. B36 代码改动

| 文件 | 改动 |
|---|---|
| `web/src/utils/copy.ts` | `review.mastery1` `眼熟`→**`听过`**、`mastery2` `会用`→**`会做`**（对齐 `docs/api-spec.md:381` 的「0 陌生 / 1 听过 / 2 会做 / 3 熟练」）；新增 `review.masteryNone: '—'` |
| `web/src/views/KnowledgePointView.vue` | `masteryText` 的 null 分支由 `COPY.library.strange`（「陌生」）改为 `COPY.review.masteryNone`（「—」）；掌握度从浅灰 `el-tag` 改成正文色 `span.kp-mastery`，避免「—」在浅灰底上看不清（截图对比见 §3）；删除随之不再使用的 `masteryTagType` |

说明两点判断：

1. `LibraryView` 里的「陌生」标签是**另一种含义**（`sedimentCount === 0`，公共骨架影子节点，todos-005 B18 的验收项），与 `mastery` 无关，本轮不动。口径 27 只约束 `mastery`。
2. 掌握度从标签改为文字，是因为 `el-tag type="info"` 的浅灰字在 1440 白底上对比过低（实测 `color: #909399`），「掌握度 —」几乎读不出来；改成 `color: var(--glean-text)`（实测 `rgb(31,35,40)`、13px、高 21px）。

## 2. 复习闭环端到端验证（B36 的核心）

用真实链路跑通「解题 → 沉淀挂载 → 确认 → 复习自评 → mastery 落数 → 树/详情/统计三处一致」：

| 步骤 | 实测 |
|---|---|
| 建页 + 手输题面补题 | 201，`pageId=362`，`questionId=1223` |
| 解题（SSE） | 200，`sessionId=119`，`jobId=94`，帧 20 个 |
| job 轮询 | `status=done`，`gatePassed=true`，`sedimentId=44` |
| 沉淀详情 | `status=pending`，`knowledgePointIds=[20,19]`（A34 修复后短名命中成功），闸门 4 条全 pass |
| 确认入库 | 200 `{id:44,status:confirmed,version:1,reviewItemId:10}` |
| 复习记录 GOOD | 200 `masteryBefore:0 → masteryAfter:1`，`knowledgePointId=20`，`intervalDays:3` |
| 知识点详情 | `mastery=1`、`sampleCount=2` |
| 个人库树 | 节点「复合与隐函数求导」`sedimentCount=1`、`mastery=1` |
| 复习统计 | `masteryDistribution {"0":1,"1":1}`，与上面一致 |

连续再评两次后该知识点到 `mastery=3 / 熟练 / 样本 7 次`，说明 `review_record → mastery` 写回不是一次性 stub，间隔与样本数都在累加。**这也是「最后一个没被端到端验证过的闭环」的实测答案：数字真的会动。**

## 3. UI 走查（`web/.tmp/ui-b36.mjs`，Playwright + 本机 Chrome，1440×900）

```
PASS  有样本知识点显示掌握度            MATH.CALC.DIFF.CHAIN（掌握度 熟练 / 样本 7 次）
PASS  无样本知识点掌握度显示「—」       高等数学 … 掌握度 — 样本 0 次
PASS  无样本时不再显示「陌生」
PASS  复习首页有到期题                 共 1 题到期
PASS  复习会话出现四档自评
PASS  自评后落到结果页或继续下一题       url=/review/14/result
PASS  统计页掌握度分布与 API 一致       api={"0":1,"1":0,"2":0,"3":1}
PASS  掌握度标签与契约一致（听过/会做/熟练）
PASS  无页面异常
合计 9，通过 9，失败 0
```

截图：`web/.tmp/shots/b36-mastery-list.png`（有样本：掌握度 熟练）、`b36-mastery-null.png`（无样本：掌握度 —、样本 0 次、我的沉淀/公共题均为空态）、`b36-review-stats.png`（四宫格 + 掌握度分布 陌生 1 / 听过 0 / 会做 0 / 熟练 1，条形与数字一致）。

闸门（改动后复跑）：`npm run typecheck` exit 0、`npm run check:copy`「无裸中文、无禁词」、`npm run build` 通过。

## 4. 口径落点自检

| 口径 | 实现 |
|---|---|
| 26 个人库 `sedimentCount` 计入 `pending` | 前端**不做** `status` 过滤，直接展示后端 `sedimentCount`；实测沉淀刚 `pending` 时树上节点已 `count=1`，确认后仍为 1（没有二次过滤导致跳变） |
| 27 `mastery=null` 显示「—」 | 见 §1；0 仍走 `陌生`，null 走 `—` |
| 28 命不中就挂空、不报错 | 沉淀 `knowledgePointIds=[]` 时详情页显示「还没有挂靠知识点」，个人库以 `unmountedCount`（「未挂载沉淀 N 条」）呈现，不弹错 |

## 5. 阻塞与建议

- **B34**：需要后端 A38 的 `FAKE_SEDIMENT_WEAK` 造出 `status=draft` + 闸门 fail 的样本，前端脚本已备（`web/.tmp/ui-b32.mjs` 未写，B31 的 `ui-b31.mjs` 可复用为模板）。
- **B35**：卡在复核签字。按「出包与验收不能同一个人」的原则，**复核包应由数据持有方（后端）生成**，我这边只提供三件事：判据（☐通过 ☐存疑 ☐不通过 三档与处置）、包格式（列定义与排序：题号 / 知识点 / 题干 / 答案 / 出处（源+页+年）/ 三档）、验收判据（可机械核对：`verifiedBy` 由 `pending` 变 `verified` 后，前端该题**不再**出现「待复核」灰标）。签字落库后我用 `web/.tmp/ui-b35.mjs` 跑反向用例。
