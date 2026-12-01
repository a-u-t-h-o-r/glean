# 前端 todos-005 实施记录 002（B30 真实数据走查）

> 本文件针对 **`docs/agent-todos-005.md` §4 的 B30**（真实数据路径 UI 走查），承接 `docs/frontend-todos-005-impl-001.md`（B28/B29）。按约定只新增、不改写旧文档。
>
> 版本：v1.0 ｜ 日期：2026-11-22 ｜ 契约：api-spec v1.8

## 0. 结论

| 项 | 结果 |
|---|---|
| B30「待定区/个人库/卡片/复习真实数据走查」 | **12/12 通过**（真后端 8080 + 真上游模型输出 + 真实沉淀/卡片/复习项） |
| 本轮是否改动产品代码 | **否**（只加了 `web/.tmp/` 下的备料与走查脚本，`src/` 未变） |
| 未覆盖到的真实路径 | ① 待定区「有 draft 数据」态（当前库里没有闸门失败样本）② 个人库「我的沉淀」非空态（沉淀未挂知识点，见 §3.2） |

## 1. 环境与备料

- 后端 `127.0.0.1:8080`（Spring Boot local profile，真上游模型），前端 vite `5173`（`VITE_USE_MOCK=false`，`/api` 代理到 8080），DB 15432 在线。假上游 8000 未起，不影响 local profile 的解题链路。
- 备料脚本 `web/.tmp/prepare-b30.mjs`（登录 → 列沉淀 → 列待定区 → 确认一条 → 建卡 → 查复习）与 `web/.tmp/seed-review-b30.mjs`（再确认一条 pending 沉淀，制造到期复习项）。
- 实测数据（账号 `b30128889` / `glean1234`）：

| 对象 | 实测 |
|---|---|
| 沉淀 | 3 条，#35/#34/#33，确认前全部 `status=pending` |
| 确认 | `POST /api/sediments/35/confirm` → 200 `{"id":35,"status":"confirmed","version":1,"reviewItemId":7}` |
| 卡片 | `POST /api/cards` → 201 `{"id":8,"title":"三角函数极限与定积分","sedimentCount":1}` |
| 复习 | `GET /api/reviews/due` → `totalDue=1`；统计 `{"dueToday":1,"learnedTotal":1,"streakDays":0,"nextDueAt":"2026-11-22T04:52:52Z"}` |

## 2. 走查结果（`web/.tmp/ui-b30.mjs`，Playwright + 本机 Chrome，1440×900）

| # | 用例 | 结果 | 实测证据 |
|---|---|---|---|
| 1 | 登录落地工作台 | PASS | `http://localhost:5173/workbench` |
| 2 | 待定区可打开（当前无 draft，走空态） | PASS | `items=0`，空态文案「待定区还是空的」 |
| 3 | 个人库树渲染真实节点 | PASS | `nodes=64`（含公共同步下来的节点），文本「高等数学 / 导数与微分 / …」 |
| 4 | 知识点详情页可打开 | PASS | `/library/3`，标题「高等数学」，含「我的沉淀」区块 |
| 5 | 卡片列表有真实卡片 | PASS | 1 张「三角函数极限与定积分 · 1 道题」 |
| 6 | 卡片详情打开 | PASS | `/cards/8`：卡片里的题（细节题 #35）+ 候选沉淀（#34「计算定积分」） |
| 7 | 复习首页显示到期清单 | PASS | 「共 1 题到期」+ `1d / 2026-11-22` + 题干（KaTeX 正常渲染） |
| 8 | 复习会话可打开并显示题 | PASS | 「第 1 题 / 共 1 题 用时 00:01」+ 题干 |
| 9 | 自评后跳转结果页 | PASS | 点「顺利」→ `/review/9/result` |
| 10 | 复习统计渲染数字 | PASS | 今天到期 0、已学沉淀 2、连续复习天数 1、下次到期 `2026-11-25 04:53` |
| 11 | 全程无 pageerror | PASS | — |
| 12 | 全程没有请求打到 mock 5174 | PASS | `/api` 请求 71 次，全部走 5173 → 8080 |

截图（`web/.tmp/shots/`）：`b30-pending.png`、`b30-library.png`、`b30-knowledge-point.png`、`b30-cards.png`、`b30-card-detail.png`、`b30-review-home.png`、`b30-review-after.png`、`b30-review-stats.png`。

## 3. 三条值得记录的实测结论

### 3.1 待定区为空是**正确行为**，不是缺陷

`docs/api-spec.md:489-494` 的状态机：`draft ──gate pass──> pending ──confirm──> confirmed`，`└── gate fail ──> draft（留在待定区）`。
本次 3 条沉淀闸门全部通过 → `status=pending` → 不进待定区。`GET /api/sediments/pending` 返回 `total=0` 与沉淀列表里 3 条 `pending` 完全自洽，`web/src/views/PendingView.vue` 不需要加 `status` 过滤。
**要验「有 draft 数据」的待定区，需要一条闸门失败的沉淀**（抽取质量差才会出现），当前库里没有样本，等真实跑题撞上再补走查。

### 3.2 个人库「我的沉淀」为空，因为沉淀还没挂知识点

`GET /api/sediments` 的 3 条沉淀 `knowledgePointId` 与 `mastery` 均为 `undefined`，`GET /api/library/tree` 里所有节点 `sedimentCount=0`、`mastery=null` → 树上是「陌生」，知识点详情里「我的沉淀」为空态。
前端逻辑正确（`sedimentCount===0` 才显示「陌生」），**这是后端知识点挂载（A20 一类）尚未把沉淀落位**。等挂载落地后用同一账号复验即可，前端无需改动。

### 3.3 确认沉淀时必须带**详情里的** version（列表里是 0）

第一次确认用了 `version: s.version ?? 1` → `409 GLEAN-9003 {"details":{"version":0}}`；改成 `?? 0` 后 200 成功。
含义：`GET /api/sediments` 列表项不带可用 version，确认前必须先 `GET /api/sediments/{id}` 取 `version`（缺失按 0）。当前前端还没有「确认沉淀」按钮（待定区只读、沉淀详情页未开工），后续做 B17 的「确认/修正」入口时**必须走「先取详情再确认」**，否则会稳定踩 9003。

## 4. 闸门

本轮无产品代码变更，`npm run typecheck` / `check:copy` / `build` 沿用 B29 收尾时的绿灯结果：typecheck exit 0、文案检查通过、`✓ built in 7.46s`。

## 5. 遗留

1. 待定区 draft 态走查（缺闸门失败样本）。
2. 个人库「我的沉淀」非空态走查（等后端挂载沉淀到知识点）。
3. 确认/修正沉淀的 UI（沉淀详情页）尚未开工，动手时按 §3.3 的 version 规则实现。
