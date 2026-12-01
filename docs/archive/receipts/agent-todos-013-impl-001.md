# todos-013 前端实施记录 001（B43：`solveState=invalid` 作废态）

- 针对文档：`docs/agent-todos-013.md`（v1.2）§4 剩余待办 + §7 变更记录 v1.1 的「B43 前端 `invalid` 态」
- 契约基线：api-spec **v1.16**（§3.4 `solve_state`、§4.1 枚举、§4.3 状态机、§5.2 skip/crop/retry 语义）
- 只记录本轮新增，不改写 `agent-todos-013.md` 与既有的 `frontend-todos-*` 文档

## 0. 开工条件判定

| 条件 | 实测 | 结论 |
|---|---|---|
| 契约 v1.16 已含 `invalid` | `docs/api-spec.md:201`、`:440`、`:477-485`、`:671`、`:677-678`、`:698` | ✅ 具备 |
| 后端 A62 已实现 `running→invalid` | `SedimentPipeline.java:175-181`（`markInvalid` + job `result.status="invalid"`）、`:458-467` `markInvalid(Question)`、`PageService.java:409-410`（crop 把 `invalid` 拉回 `pending`） | ✅ 具备 |
| 真链路可跑 | `15432`（Postgres）**未起**、`docker` API 拒连 → 后端起不来 | ❌ 不具备 → 改用拦截式渲染验收 |

> 因此本轮**没有**用真库造 `invalid` 样本；渲染与交互用 `page.route` 拦截 `/api/**` 验证（业务代码零改动、无 `if (mock)`）。真链路样本待数据库可用时补跑，脚本已备（见 §4）。

## 1. 契约要求（逐条转写）

- `solveState` 取值集合加 `invalid`；语义=**题面经可解性复核确认不足，本题作废**（截图没框全/题干缺条件），不是解答失败。
- **不生成沉淀、不产生 `jobId`**（个人库不会出现「这题缺条件」这类不可复习条目）。
- 批量队列**跳过** `invalid` 题（不调 `POST .../solve`），**进度按非 `invalid` 题数计算**。
- `invalid` 仍计入页面 `questionCount`，但不计入「待解答题数」。
- 两条出路：`POST /api/questions/{id}/crop` 替换题面 → 回 `pending`；`POST .../skip` → `skipped`（幂等成功）。
- `POST .../retry` 对 `invalid` 返回 `GLEAN-3002`（重跑同一残题无意义）。

## 2. 代码改动

| 文件 | 改动 |
|---|---|
| `web/src/api/types.ts:12` | `SolveState` 增加 `'invalid'`，注释标注 api-spec v1.16 与语义 |
| `web/src/composables/useSolveQueue.ts` | `QuestionQueueState` 增加 `'invalid'`；`load()` 把 `solveState==='invalid'` 映射成该态；`run()` 跳过（`done`/`skipped`/`invalid` 三类都不求解）；新增 `solvableCount` computed（分母排除 `invalid`）；`retryOne()` 对 `invalid` 直接返回软错误提示，不发 `retry` 请求 |
| `web/src/components/PageResultPanel.vue` | `STATE_LABEL` 增加「题面作废」；该态标签用 `warning` 色；题行新增 `.question-item__invalid` 说明块；题行按钮在 `invalid` 时改为「换题面」（`openCrop(id)`，走题级换图）/「放弃这题」（`skip`），并隐藏「拆分」；标题区新增 `.result-head__progress` 显示 `完成/待解`（分母=`solvableCount`） |
| `web/src/views/SolveView.vue` | `stateLabel`/`stateTagType` 支持 `invalid`；新增 `isInvalid`；`canSolve` 排除 `invalid`（不出现「开始解答」）；详情页新增 `.solve-invalid` 提示卡 + 「换题面」（回工作台）/「放弃这题」（`skipQuestion` → 重新加载）；`giveUp()` 的错误落 `solveError` |
| `web/src/utils/copy.ts` | `workbench.stateInvalid: '题面作废'`、`invalidNote`、`invalidRetryHint`、`replaceStem: '换题面'`、`giveUp: '放弃这题'` |

设计取舍：

1. **「换题面」复用现有 crop 通道**，没有新端点心智：`POST /questions/{id}/crop` 替换成功即回 `pending`（契约 §5.2 明写），所以按钮只需要打开既有框选弹窗。
2. **进度分母**用 `solvableCount` 而不是 `questions.length`：契约要求「进度按非 invalid 题数计算」，否则作废题会让进度永远差 1。
3. **retry 不发给后端**：契约说会返 3002，本地拦下更省一次往返，也避免用户在作废题上反复点重试。

## 3. 验收（`web/.tmp/ui-b43.mjs`，12/12 PASS）

拦截式（`page.route(pathname.startsWith('/api/'))`），造一页两题：`#0 pending`、`#1 invalid`。

```
PASS  工作台：作废题显示「题面作废」标签        [["MATH","排队中"],["MATH","题面作废"]]
PASS  工作台：作废题给出说明                    这道题的题面经复核确认不足，本题作废，不生成沉淀。…
PASS  工作台：作废题按钮为「换题面 / 放弃这题」  ["换题面","放弃这题"]
PASS  工作台：进度分母不含作废题（0/1）          0/1
PASS  批量解答跳过作废题                        solve 调用只有 [11]
PASS  正常题解完显示已完成                       ["MATH","已完成"]
PASS  详情页：作废提示卡出现                     …换一张题面，或直接放弃。换题面放弃这题
PASS  详情页：不出现「开始解答」                 count=0
PASS  详情页：出现「换题面」「放弃这题」
PASS  放弃这题调用 skip                          ["POST /api/questions/22/skip"]
PASS  放弃后状态变「已跳过」                     已跳过
PASS  无页面异常
合计 12，通过 12，失败 0
```

截图：`web/.tmp/shots/b43-invalid-detail.png`（详情页：`题面作废` 标签 + 橙底说明卡 + 「换题面」「放弃这题」，且无「开始解答」）、`b43-invalid-solve.png`（放弃后回到「已跳过」）。

闸门：`npm run typecheck` exit 0、`npm run check:copy`「无裸中文、无禁词」、`npm run build` `✓ built in 6.72s`。

## 4. 未验证项与补跑方式

1. **真链路（后端真的把题置 `invalid`）**：需要 `15432` 数据库在线。补跑步骤：启动库与后端 → 用假模型（`web/.tmp/fake-solvable.mjs --port 8001 --solvable=0`，`solvable:false` 分支本轮新加）→ 建页解题 → `GET /api/questions/{id}` 应得 `solveState=invalid`、job `result.status=invalid` → 再跑 UI 用例。
2. **crop 把 `invalid` 拉回 `pending`**：契约与后端代码都在（`PageService.java:409-410`），但真链路未跑；拦截式已覆盖按钮入口，未覆盖真实状态回转。
3. **`skip` 对 `invalid` 的幂等成功**：拦截式按契约桩实现了 200；真链路待补。
