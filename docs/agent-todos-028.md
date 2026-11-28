# 待办 028 — round-030 三份文档核实（走查修复 ✅ / 验收清单 §B 审计 / A124 裁决待确认）

> 版本：**v1.0**（2026-11-28）
> 针对：`docs/backend-todos-027-impl-001.md`（44 行，A124/A125）、`docs/walkthrough-fixes-001.md`（87 行，7 个 UI 修复）、`docs/acceptance-checklist-001.md`（190 行，A1–A11 共 78 条 + §B 8 条）
> 依赖契约：**api-spec v1.31**（本轮新增四处澄清，见 §4）
> 写法：本文档只写「判据 + 派发」，具体代码由对应对话执行；所有者拍板项集中在本节末尾。

---

## 0. 核实表（我逐条核到代码 / 库 / 自跑命令）

| 项 | 自述 | 我的核实 | 结论 |
|---|---|---|---|
| 走查 2.1 上传行布局 | `UploadPanel` 三个 class + flex 规则 | `UploadPanel.vue:95/99/111` 三个 class 存在、`:240/247/252` 规则存在 | ✅ |
| 走查 2.2 重复按钮 | 删掉工作台的 `.workbench-actions` | `UploadPanel.vue:145 <slot name="actions" />` 已加，`WorkbenchView.vue` 里 `.workbench-actions` **0 命中** | ✅ |
| 走查 2.3/2.4/2.5 「我的」页 | loading / 失败态 / 空态 | `ProfileView.vue:117 v-if="failed"`、`:127` 失败 alert、`:136 statsLoading` | ✅ |
| 走查 2.6 追问禁用态 | 按 `latestSessionId` 二选一 | `SolveView.vue:178/182` + `copy.ts:208/209` | ✅ |
| 走查 2.7 换图/框选 | 只在有图页显示 | `PageResultPanel.vue:19 hasPageImage`、`:347` 页级、`:416` 题级换图 | ✅ |
| 前端静态检查 | typecheck / check:copy 通过 | 我自跑 `npm run typecheck` 无输出、`npm run check:copy` →「文案检查通过：无裸中文、无禁词」 | ✅ |
| 前端构建 | `index` gzip 367.74 kB | 我自跑 `npm run build` → `index-DwR8MG8O.js` 1,108.17 kB / **gzip 367.74 kB**、10.84s | ✅ 一字不差 |
| A124 不落表 | 「所有者 2026-11-28 裁决」 | **我未收到该裁决**（见 §5） | ⚠️ 待确认 |
| A125 不做二次清洗 | 清洗范围与上限 | `ShortAnswerExtractor.java:81-88/92-105`、`MAX_LENGTH=200` | ✅ |
| 测试基线 | 74 / 0 / 11 | 与我 22:14 批 surefire 统计一致；`DebugGateProbe*` 报告源文件已删，属旧残留 | ✅ |
| 环境 | pid 11452 / 22:02:46、classes 22:01:19、jar 50,742,834 B、8000=fake-upstream、schema v15 | `netstat` → pid 11452、`StartTime 22:02:46`；`target\classes` 最新 `22:01:19`；jar 50,742,834 B | ✅ |
| 验收清单 A1-05 | 登录限流 5 次/分钟 | `AuthController.java:37 LOGIN_LIMIT_PER_MINUTE = 5` | ✅ |

---

## 1. 验收清单 §B（8 条「已知未修」）的审计结果

**三条是错的 / 过时的，必须改清单，不是改代码：**

| 条 | 清单说法 | 实际（我的核实） |
|---|---|---|
| **B-02** | 卡片采纳建议「来源看不到、后端无落库路径」 | **错**。前端两处都渲染：`CardListView.vue:21-28` + `:85`、`CardDetailView.vue:30-37` + `:145`；文案 `copy.ts:264 originManual 手动创建` / `:265 originSediment 来自沉淀` / `:266 originSuggest 采纳建议`。库内 `card` 23 张，`SUGGEST` 2 / `MANUAL` 14 / `SEDIMENT` 7，**来源是服务端写入的**（`CardService.java:95`、`:232-236`） |
| **B-03** | 「契约写 `skip`、实测 `unchanged`」 | **过时**。契约 v1.28 起 `summary` 就是五键 `{new, update, unchanged, conflict, error}`（`api-spec.md:1215`、`:1236`）；`skip` 是**行层** `rows[].action` 四值之一（`:1238`）。两层不同字段，**不是同一件事**（v1.31 已补「两层别混」注） |
| **B-07** | 「`GET /auth/me` 无注册时间/角色」 | **错**。`MeResponse.java:11-18` 七键含 `createdAt` 与 `role`；活体 `GET /api/auth/me` 返回 `{"id":312,…,"createdAt":"2026-11-28T11:18:12Z","role":"ADMIN"}`。**真问题是前端没展示**（`ProfileView.vue` 全文件 `createdAt|role|注册|角色` 0 命中）→ 转成前端待办 **B91**（见 §2） |

**一条是口径问题，不是缺陷：**

- **B-04**（`reason` 里出现 `$…$`）：`GateService.java:35 record GateRule(rule, result, reason)` 的 `reason` 是**纯文本**，`solvability.reason`（`:112-114` 拼接模型原文）与 `answerOptionConsistency` 的选项原文都可能含 LaTeX。**裁定：按纯文本原样展示属预期**，不得当公式渲染、不得据此反推答案（已写入契约 §3.7）。

**三条成立、按原计划排队：** B-01（对话式追问，等 v1.31 之后的对话式批次）、B-05（契约确无单题 CRUD）、B-06（有 `admin/subjects` API 无管理页面）。

**一条待所有者拍板：** **B-08 题号 `#0` 起**。我的建议：**只在显示层 `orderIndex + 1`**，契约与库不动（`order_index` 是 0 基，改成 1 基要动 `V15` 之后的所有题目排序假设，成本远大于收益）。

---

## 2. 前端待办（派给前端对话）

**B91（必做，约 0.3 人日）——「我的」页展示注册时间与角色**

- 位置：`web/src/views/ProfileView.vue` 账号区（现有 `<el-descriptions>` 区块）。
- 数据源：`GET /api/auth/me` 已返回 `createdAt`（ISO 8601）与 `role`（`USER`/`ADMIN`），**不需要新端点、不需要新字段**。
- 判据：
  1. 账号区新增一行「注册时间」，按浏览器本地时区渲染（例：`2026-11-28 19:18`），**不得**直接显示 UTC 原文。
  2. 「角色」：`role === 'ADMIN'` 时显示徽标「管理员」，`USER` 时**不显示该行**（不要让普通用户看到「普通用户」这种无信息量的标签）。
  3. 文案进 `web/src/utils/copy.ts` 的 `me` 段（`npm run check:copy` 必须仍通过，不许出现裸中文）。
  4. `role` 只用于展示，**不得**用它替代 `/api/admin/**` 的 403 判定。
- 反例约束：**不要**为此改 `MeResponse`（后端已返回）、**不要**新增 `/api/me/profile` 之类端点。

**从待办 027 继承、本轮未做的三条**（若已做，请在下一份 impl 里自证到代码行）：

- **B88**：`PendingView.vue:74-75` 的学科徽标仍硬编码 `MATH`/`NETWORK` → 改用 `useSubjects().labelOf`（词表新加一项时必须自动显示）。
- **B89**：词表自证——只在 `subject` 表加一项 `is_active=true`，界面上所有学科下拉/徽标都能看到它，**不改前端代码**。
- **B90**：B84/B86/B87 的真链路复跑（当时后端实例是旧进程，`/api/me/stats`、`/api/meta/subjects` 报 404 属环境问题，不是后端未落）。

**顺手要交付方改文档**（不是我改）：`docs/acceptance-checklist-001.md` 的 §B 按 §1 的审计结果改写——B-02/B-03/B-07 删除或标注「已确认非缺陷（复核实证见 agent-todos-028 §1）」，B-04 改成「口径说明」，B-08 标「待裁决」。

---

## 3. 后端待办

- **A124 不落表**：判据与后果我都认（`SUGGEST` 是 `CardSuggestionMemory` 进程内指纹，TTL 30 分钟、命中即消费、最多 8 条/用户，重启降级 `MANUAL`/`SEDIMENT`），**唯一问题**是「所有者 2026-11-28 裁决」这句我这边查不到出处（见 §5）。若所有者确认，**本轮后端零改动**收工。
- **A125 不做二次清洗**：认可。`ShortAnswerExtractor` 只做「去行首 Markdown 标记 + 去『选 X：』前缀 + trim + 200 字截断」，**问题在源正文**（`local-fake` 输出的 `极限值为 \$` 是坏 LaTeX，抽取忠实、不是抽取 bug）。
- **本轮不需要做的三件**（避免重复劳动）：再次改 `V15`、给 `short_answer` 加索引、给 `POST /api/pages` 的 `text` 分支加新错误码（`GLEAN-2009` 已覆盖三类校验）。

---

## 4. 我已做的文档动作（契约 v1.31，2026-11-28）

| # | 位置 | 改动 |
|---|---|---|
| 1 | `:3` 版本行 | v1.30 → **v1.31** |
| 2 | §5.1 `GET /api/auth/me` 说明 | 补「`createdAt` 与 `role` **都已下发**，前端可直接展示」+ 注明 B-07 属误报 |
| 3 | §3.7 `gate_report` | 补「`reason` 是**纯文本**，可能夹带选项原文或畸形 LaTeX（实测 `极限值为 \$`），按原文展示、不当公式渲染、不据此反推答案」 |
| 4 | §5.10 `summary` 语义块 | 新增「**两层别混**（v1.31）」：`summary.unchanged`（汇总层五键）≠ `rows[].action='skip'`（行层四值） |
| 5 | §10 changelog | 追加 v1.31 行（三处澄清 + 对应三条误报 + 本版不含四项） |
| 6 | 两份手册 `:3` | `docs/backend-guide.md`、`docs/frontend-guide.md` → **api-spec v1.31** |

自检：`grep` 确认 `:3 v1.31`、`:264` 含「`reason` 是纯文本」、`:612` 含「`createdAt`（注册时间）同在响应里」、`:1240` 含「两层别混」、`:1609` 为 v1.31 changelog 行、两份手册 `:3` 均为 v1.31。

**观察项（不是缺陷，不派活）**：主入口 `index` gzip **358.50 → 367.74 kB**（+9.24 kB / +2.6%），来源是文本建页/我的统计/学科/走查修复四处新增。若将来逼近 400 kB，优先把 `MarkdownView`（419 kB 独立 chunk）与 admin 的 ECharts 之外的公共依赖再拆——本轮不动。

---

## 5. 需要所有者拍板 / 确认的两件

1. **A124**：交付文档写「所有者 2026-11-28 裁决：不为 `card.origin=SUGGEST` 建表」。**我这边没有这条口头裁决的记录**。请确认：是你说的 → 我按「不落表」定稿；不是 → 说明是交付方自己拍的，需要你重新裁决（我的建议仍是**不落表**，理由：跨重启采纳率这个指标现在没有任何页面要展示，建表等于给无人读的数据加维护成本）。
2. **B-08 题号从 0 起**：建议**只在显示层 +1**，契约与库不动。你同意就说「按 1 起显示」，我写进下一批前端待办。

---

## 6. 给两端各一句话

- **后端**：A124 等所有者确认后即可收工，本轮**不要再改代码**；`debug` 探针留下的 `surefire-reports` 旧 XML 顺手删掉（不影响判据）。
- **前端**：只需做 **B91**（我的页显示注册时间 + 管理员徽标），并把 `docs/acceptance-checklist-001.md` §B 按 §1 改写；B88/B89/B90 若上一轮已做，请在下一份 impl 里贴代码行自证。
