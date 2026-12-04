# 文档索引（INDEX）

> 版本：**v2.1**（2026-12-04）
> 结构：`docs/` 顶层只有 **4 份生效文档**，其余 **155 份**全部在 `docs/archive/`（判据见 `archive/README.md`）。
> 用途：**这是唯一入口**。接手本仓库的人或 AI，先看这里。
> 维护规则：**只有本文 §1 列出的文档是生效文档**；`docs/archive/` 下的一律为历史记录，不得作为实现依据。

---

## 0. 三十秒定位

| 你想做什么 | 读什么 |
| --- | --- |
| 这个项目是什么、能不能跑 | `../README.md`（GitHub 首页，含界面截图与快速开始） |
| 产品要做什么、不做什么 | `../PRD-产品功能蓝图.md`（业务权威，当前 v1.1） |
| 写接口 / 调接口 / 对字段名 | `api-spec.md`（**唯一契约源**，当前 v1.41 收尾冻结） |
| 知道后端怎么实现 | `backend-guide.md`（依赖 api-spec v1.41） |
| 知道前端怎么实现 | `frontend-guide.md`（依赖 api-spec v1.41） |
| 公共库数据从哪来、怎么改 | `public-library/README.md`（CSV 权威源 + 生成工具） |
| 看界面长什么样 | `assets/screenshots/`（4 张真机截图） |
| 找历史决策、取证过程、某轮派了什么单 | `archive/`（先看 `archive/README.md` 的分类） |
| 最早的原始诉求 | `../wish.MD`（历史材料，留档用） |

---

## 1. 生效文档（只有这 4 份）

| 文档 | 作用 | 变更纪律 |
| --- | --- | --- |
| `api-spec.md` | 字段名 / 枚举 / 错误码 / SSE 事件名的**唯一权威**；68 端点 / 22 表 / 42 错误码 | 改一次 = 版本号 +0.1 + §10 changelog + 两份手册第 3 行的「依赖契约版本」三处同步；实现与契约冲突时**改实现**，不改断言 |
| `backend-guide.md` | 后端实现手册：DDL、分层、提示词全文、四段 P1–P4 提示词 | 只随契约版本更新第 3 行；实现细节以代码为准 |
| `frontend-guide.md` | 前端实现手册：路由、状态、mock 约定、组件边界 | 同上 |
| `INDEX.md` | 本文：入口与权威优先级 | 目录结构变化时更新 |

**权威优先级**：`api-spec.md` > `PRD-产品功能蓝图.md` > 两份 guide。三者冲突时按此顺序裁决，并在下一次契约修订里写清。

---

## 2. 仓库级与数据目录

| 路径 | 叫什么 | 说明 |
| --- | --- | --- |
| `../README.md` | 项目首页 | 定位、能力、架构、技术栈、快速开始、质量门槛、已知边界、数据规模 |
| `../PRD-产品功能蓝图.md` | 业务蓝图 v1.1 | 模块划分与验收口径的来源 |
| `../wish.MD` | 原始诉求 | 项目最早的需求草稿，只作历史材料 |
| `public-library/` | 公共库**数据权威源** | `knowledge_points.csv` / `public_questions.csv` / `tools/*.mjs` 生成 SQL；改数据必须回写 CSV 再产增量 SQL |
| `assets/screenshots/` | 界面截图 | 4 张真机图（对话页 / 题目详情 / 沉淀闸门 / 管理台），README 引用 |

---

## 3. 归档（`docs/archive/`，155 份）

归档的判据只有一条：**它的结论是否已被生效文档或代码取代**。被取代即归档，归档不再更新。分类与检索方式见 `archive/README.md`，速览：

| 目录 | 份数 | 里面是什么 |
| --- | --- | --- |
| `archive/plans/` | 48 | 派单与交接：`agent-todos-NNN`、`backend-todos-*` / `frontend-todos-*`、`next-round-backlog-*`、`kickoff-prompts`、`m2-kickoff-*`、`m2-real-upstream-*` |
| `archive/receipts/` | 73 | 回执与报告：`*-impl-NNN`、`closeout-*`、`m1-integration-report-*`、`refactor-consolidated-delivery-*`、`backend-a126-*`、`backend-admin-import-*` |
| `archive/design/` | 13 | 一次性的方案与规格：`chat-first-00x`、`library-rework-001`、`cards-auto-001`、`subject-open-vocab-001`、`vision-quality-001`、`public-library-*`、`refactor-consolidated-001`、`public-questions-001`、`method-layer-injection-001` |
| `archive/records/` | 21 | 清单与记录：`acceptance-checklist-001`、`walkthrough-fixes-001`、`progress-001`、`frontend-open-issues*`、`public-library-update-00x`、`m1-integration-checklist` |

---

## 4. 新文档往哪写

| 你写的是 | 放哪 |
| --- | --- |
| 改了接口字段 / 枚举 / 错误码 | 改 `api-spec.md`（升版本，三处同步）——**不要新开同名文档** |
| 改了实现做法、需要长期对齐 | 改对应 guide |
| 又一轮派单（给两端做） | `archive/plans/` |
| 交付回执、核实报告 | `archive/receipts/` |
| 新方案 / 设计稿（尚未实现） | `archive/design/`；实现后结论进契约或 guide |
| 验收清单、走查记录、进度快照 | `archive/records/` |
| 公共库数据 | 回写 `public-library/*.csv`，再跑 `tools/build.mjs` 产增量 SQL |

**两条硬纪律**：① 过程记录一律不要堆回 `docs/` 顶层；② 归档文档不得被引用为「契约」或「现状」，需要复活某条结论时，在新文档里重述并引用归档文件名。

---

## 5. 当前冻结状态（2026-12-04）

- 契约 **v1.41 收尾冻结**：68 端点 / 22 表 / 42 错误码；冻结声明在 `api-spec.md` §8 末尾。
- 后端测试 **139 例通过 / 12 跳过**（跳过的是需要真实数据库或模型 key 的用例，口径见 `archive/records/eval-001.md` §12）；前端 `typecheck` / `check:copy` / `build` 三闸门全绿；CI 在 GitHub Actions 跑同一套（模型用例无 key 自动 skip）。
- 仍需解冻才能做的事：任何字段增删、`/enums` 词表变化、SSE 语义变化——先开 v1.42，再改实现。
