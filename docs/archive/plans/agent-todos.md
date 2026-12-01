# Glean 待办清单（agent 转交用）

> 维护者：文档维护对话。**实现者只读本清单，不要改 `docs/api-spec.md`**；认为契约有误写 `CONTRACT-ISSUE: <端点/字段> <理由>` 交回，由维护者升版。
> 契约版本：**api-spec v1.4（2026-11-20）**。本版新增口径：`§7.2.1 detectNote 固定文案`、`§6.7 规则 6 来源标记原样透传`、`§4.1 solveStyle/mergeStrategy`、`§5.2 merge.confirmDiscard 与计数重算`、`§2.6 幂等窗口与顶层 replayed`、`§5.9+§7.2 文件 id 映射与 2001 双义`。
> 使用方式：A 段整段粘给后端对话，B 段整段粘给前端对话，C 段两端都粘。

---

## A. 后端（当前里程碑 = M1）

- [ ] **A1｜照抄 `detectNote` 固定文案**
  位置：`docs/api-spec.md` §7.2.1（v1.3 新增，唯一来源）+ `docs/backend-guide.md` §9.1 P1 第 5) 条（已更新）。
  内容：超 10 题 → `已识别 {N} 题，超过 10 题上限，请框选前 10 题`；识别不到 → `未识别到题目`；模型调用失败 → `解析服务暂不可用，请手动框选或重新拆题`；正常 → `null`。
  落库前用正则 `^已识别 \d+ 题，超过 10 题上限，请框选前 10 题$` 校验，不符则回落为 `已识别 10 题以上，超过 10 题上限，请框选前 10 题`。
  验收：这三种 `detectNote` 在 `GET /api/pages/{id}` 里**逐字**可复现；不得出现「约 12 题」「十余题」等变体。

- [ ] **A2｜P2 提示词两句硬约束**
  位置：`docs/backend-guide.md` §9.2【硬约束】（已更新）+ `docs/api-spec.md` §6.7 规则 6。
  内容：① 不许用 ``` 代码围栏包裹整段回答（前端 Markdown+KaTeX 渲染，整段围栏会让公式全失效）；② 来源标记 `[公共题#id]` / `[我的沉淀#id]` / `[联网·未核验]` 原样透传，不得改写、不得加空格、不得换括号。
  验收：把一次真实求解的 `delta` 全文拼起来，粘贴进前端 `MarkdownView` → 公式渲染成 KaTeX 而不是代码块；`[公共题#3]` 原样出现在输出里。

- [ ] **A3｜M1 只接线 P1 + P2**
  位置：`docs/backend-guide.md` §9 开头的里程碑表。
  内容：P4 沉淀抽取、P3 追问**在 M1 不许接 LLM**。M1 的 `GET /api/jobs/{id}` 仍需可用：求解流结束时按 `docs/backend-questions-answers-001.md` §2-Q5 插一行**真** `async_job`（stub，不调 LLM），`GET` 按真行查，不存在 → `GLEAN-2006`。
  理由：前端对应 UI（`web/src/views/SolveView.vue`、`PendingView.vue`、`LibraryView.vue`）目前仍是 0KB 占位，接了也没人验证。

- [ ] **A4｜M1 必须交页级补题端点**
  位置：`docs/api-spec.md` §5.2 `POST /api/pages/{pageId}/crop`（v1.2 新增）、§8 M1 后端交付与验收第 6 条。
  内容：0 题/超 10 题软降级页没有任何 `questionId`，只能靠页级 `crop` 补出第一题；成功后该页 `status` 由 `needs_review` 转 `parsed`，`createSource="MANUAL_CROP"`，`orderIndex` = 该页最大值 + 1。
  验收：`POST /api/pages` 造一张 0 题页（`GLEAN-2003` 软降级，仍 201）→ 调页级 `crop` → 201 返回 `question` → 再 `GET /api/pages/{id}` 得到 `status="parsed"`、`questionCount=1`。

- [ ] **A5｜开工前重读契约增量**
  v1.2/v1.3/v1.4 相对 v1.1 的全部改动：新增页级 `crop`、`detectNote` 文案表、来源标记透传规则。

---

## B. 前端（M1 收尾）

- [ ] **B1｜核验 mock 文案已与契约一致（无需改）**
  `web/mock/server.mjs:665` 已经是 `已识别 ${count} 题，超过 10 题上限，请框选前 10 题`，与 api-spec §7.2.1 逐字相同。**这一项只做核对，不改代码**；若将来契约改文案，mock 与 P1 提示词必须同时跟。

- [ ] **B2｜`MarkdownView` 渲染来源标记（新增，约 15 行）**
  现状：`web/src` 全文 grep `公共题|我的沉淀|未核验` **零命中** → 现在 `[公共题#3]` 会原样显示方括号。
  要做：在 `web/src/components/MarkdownView.vue` 渲染后加一条后处理，把
  `[公共题#{id}]` → 可点角标「公共题 3」，`[我的沉淀#{id}]` → 「我的沉淀 3」，`[联网·未核验]` → 「未核验」警示标。
  约束（api-spec §6.7 规则 6）：匹配失败或渲染异常时**退化为原样文本，不得吞掉标记**；标记只在正文出现，不得在 `code`/`pre` 内替换。
  验收：mock 一次求解 → 正文出现三个角标，点击 `[公共题#3]` 跳到公共题详情（M1 可先只做 tooltip）。

- [ ] **B3｜确认 renderer 不会把整段回答吞成代码块**
  P2 已加「不要用 ``` 包裹整段」约束，但前端仍要兜底：`MarkdownView` 若收到整段围栏，至少不要白屏。用 mock 手造一段 ` ```text ` 开头的 `delta` 验证一次。

- [ ] **B4｜Playwright 脚本暂缓**
  `@playwright/test` 已在 `web/package.json` devDependencies；脚本**先不写**，等确认要验证哪几条断言（预计：8 秒等待可用性、纠错 2 次点击、刷新恢复）后统一写。

- [ ] **B5｜merge 请求补 `confirmDiscard`**（api-spec v1.4）
  `POST /api/pages/{pageId}/questions/merge` 的请求体现在多一个可选字段 `confirmDiscard`。当前 `web/src/api/pages.ts` 只发 `{questionIds, strategy, keepOrder}`——若合并目标题含已 `done` 的题，后端会回 `GLEAN-2008`（409）。前端需：弹二次确认「合并将丢弃第 N 题的已有解答」，用户确认后重发 `confirmDiscard: true`。未接之前不算缺陷（默认行为是安全拒绝）。

---

## C. 两端都要读的已冻结口径

| # | 口径 | 出处 |
|---|---|---|
| 1 | 请求体合法则 `POST /api/pages` **一律 201**，识别结果是状态不是错误；0 题/超 10 题/模型失败都是 201 + `needs_review` + `detectNote` | api-spec §5.2、§7.2、§7.2.1 |
| 2 | `details` 只有 6 个键有约定：`replayed` / `expired` / `suggest` / `retryAfter` / `reason` / `fields`，其余一律不假设 | api-spec §2.4 |
| 3 | `GLEAN-3003`（已有求解在进行）→ 按 `details.retryAfter` 倒计时，**不整体禁用界面** | api-spec §7.3 |
| 4 | 来源标记 `[公共题#id]` / `[我的沉淀#id]` / `[联网·未核验]`：后端原样透传，前端负责渲染 | api-spec §6.7 规则 6 |
| 5 | 批量解题由**前端**串行驱动，后端不维护跨请求队列；刷新后依 `question.solveState` 恢复 | api-spec §0-10、§8 |
| 6 | 建页**必带** `Idempotency-Key`；同 key ≤30 分钟重放 → 响应顶层 `replayed: true`（成功包，不属 `details`），此时必须复用响应里的 `pageId`；>30 分钟视为新请求 | api-spec §2.6 |
| 7 | `GET /api/files/{kind}/{id}`：`kind=page` → `pageId`，`kind=crop` → `questionId`；文件不在（含过了 10 天保留期）→ `GLEAN-2001` + `details.expired=true`，改用快照显示 | api-spec §5.9、§7.2 |
| 8 | 三条纠错（reparse/merge/crop）成功后后端**重算** `page.questionCount`，前端不要自己猜数 | api-spec §5.2 |

---

## D. 变更记录

| 日期 | 变更 |
|---|---|
| 2026-11-20 | 首版：A1–A5（后端）、B1–B4（前端）、C 段口径表；对照 api-spec v1.3 |
| 2026-11-20 | 参 api-spec 升 v1.4：新增 **B5**（merge 的 `confirmDiscard`）；C 段补口径 6–8（幂等/文件 id 映射/计数重算）；验收 b 改为 `demo/scripts/smoke-m1.mjs` |
