# 文档索引（INDEX）

> 版本：**v1.0**（2026-11-28）
> 用途：**这是唯一入口**。任何人（或任何 AI 对话）接手本仓库，先看这里，再按"必读顺序"读。
> 维护规则：**只有本文列出的文档是生效文档**；`docs/archive/` 下的一律为历史记录，不得作为实现依据。

---

## 0. 三十秒定位

| 你想做什么 | 读什么 |
|---|---|
| 知道产品要做什么、不做什么 | `PRD-产品功能蓝图.md`（当前 **v1.1**） |
| 写接口 / 调接口 | `docs/api-spec.md`（当前 **v1.40** 收尾冻结版，唯一契约源） |
| 知道后端怎么实现 | `docs/backend-guide.md`（依赖 api-spec v1.40） |
| 知道前端怎么实现 | `docs/frontend-guide.md`（依赖 api-spec v1.40） |
| 知道下一步做什么、谁做 | `docs/refactor-consolidated-001.md`（本批总表） |
| 找历史决策/取证过程 | `docs/archive/`（见 `archive/README.md`） |
| 看逐轮派单与验收回执 | `docs/agent-todos-*.md` / `docs/backend-todos-*.md` / `docs/*-impl-*.md` —— **过程记录**，只反映当时状态，不作现状依据 |

---

## 1. 必读顺序（新对话进场按此顺序，不跳读）

1. **本文件**（划定权威边界）
2. `PRD-产品功能蓝图.md` —— 业务规则源（只引章节号，不复述）
3. `docs/api-spec.md` §0 必读摘要 + 十条铁律 —— 字段/枚举/错误码/SSE 的**唯一来源**
4. `docs/refactor-consolidated-001.md` —— 当前批次的范围、编号、依赖顺序
5. 对应端的实现手册（`backend-guide.md` / `frontend-guide.md`）

冲突时优先级：**api-spec（字段层）> PRD（业务层）> 实现手册**。三者都不许"就地改"，改动走"改契约 → 升版本 → 同步三处"。

---

## 2. 生效文档清单（13 份 + 1 个数据目录）

### 2.1 规范层（四份，改这里要升版本号）

| 文档 | 版本 | 定位 | 谁是读者 |
|---|---|---|---|
| `PRD-产品功能蓝图.md` | v1.1 | 业务规则、角色、场景、降级策略 | 所有者 + 两端 |
| `docs/api-spec.md` | **v1.25** | 19 张表 / 55 端点 / 6 SSE 事件 / 40 错误码 | 两端 + 公共库维护者 |
| `docs/backend-guide.md` | 依赖 api-spec v1.25 | 后端实现约束（DDL、提示词、LangChain4j、Security 7） | 后端 |
| `docs/frontend-guide.md` | 依赖 api-spec v1.25 | 前端实现约束（SSE 解析、队列、blob 图片、文案） | 前端 |

### 2.2 排期层（一份）

| 文档 | 版本 | 定位 |
|---|---|---|
| `docs/refactor-consolidated-001.md` | v1.0 | 六个工作包（A/B/C/D/E/F）、契约 v1.26–v1.29 路线、收尾缺口 S1–S10、三段派发语 |

### 2.3 待派发的设计（五份，已定稿，代码未动）

| 文档 | 主题 | 覆盖工作项 |
|---|---|---|
| `docs/chat-first-001.md` | 主界面改为对话框（位置即意图、文字题、`page` 复用） | A97–A99、B58–B60 |
| `docs/chat-first-002.md` | 多题答案索引表 + `question.short_answer` + 就地展开 | A101、B63–B66 |
| `docs/subject-open-vocab-001.md` | 学科全自动识别 + 白名单 + 词表 `PENDING` 待确认 | A88–A96、B53–B57 |
| `docs/library-rework-001.md` | 个人库改为沉淀列表 + 标签做筛选；公共库 admin-only | A102、B67–B71 |
| `docs/cards-auto-001.md` | 卡片自动生成 + 归位「我的」页 + `me/stats` | A103–A105、B72–B75 |

### 2.4 收尾与专项（三份）

| 文档 | 定位 |
|---|---|
| `docs/closeout-001.md` | todo019 起的收口判据与未完成项总账（六条判据） |
| `docs/vision-quality-001.md` | 识图质量分层（L0–L4）、`split_confidence`/`bbox` 落库与展示、五个待办 |
| `docs/public-library-spec.md` | 公共库数据规范（三表字段、code 命名、level 判定、出处纪律、批次 B1–B3） |
| `docs/public-library-review-workflow.md` | 公共库复核流程（**当前状态：默认采信 + 事后抽查**，逐条勾选已作废） |

### 2.5 数据与工具目录（不是文档，勿当历史归档）

`docs/public-library/` —— **公共库权威数据源**：

| 文件 | 说明 |
|---|---|
| `knowledge_points.csv` | 32 个知识点（章 3 / 节 9 / 点 20），`code` 永不改 |
| `public_questions.csv` | 40 道标杆题（含 `provenance`，当前全部 `assumed`） |
| `README.md` / `verify.md` | 生成规则与 10 项自检 |
| `tools/*.mjs` | 生成器与校验器（`verify.mjs` 10 项检查必须全 PASS） |

**纪律**：CSV 是权威源；改数据必须先改 CSV 再产增量 SQL；**已应用的 `V*.sql` 永不改**（会被 Flyway checksum 拒绝）。

---

## 3. 当前真实状态（2026-11-28，实测）

| 维度 | 状态 |
|---|---|
| 后端 | `mvnw -B test` = 62 tests / 0 fail / 11 skipped；jar 可跑真上游；schema = v11 |
| 前端 | `typecheck` / `check:copy` / `build` 全绿；`MarkdownView` chunk 418 KB（gzip 141） |
| 契约 | api-spec **v1.25**；待落 v1.26（对话式）→ v1.27（卡片+me/stats）→ v1.28（admin）→ v1.29（学科词表），终点 **65 端点 / 20 表** |
| 数据 | 32 知识点 / 40 公共题（`assumed=40`）/ 沉淀若干（含 3 条被新规则拦下的 `draft`） |
| 阻塞 | **A41 价目表校准**（等百炼免费额度用尽）——在此之前所有成本数字都必须标「估算」 |
| 未认领 | S1 git（本轮已解决）、S3 离线评测集、S4 提示词版本号、S7「这题错了」反馈通道等，见 `refactor-consolidated-001.md` §4 |

---

## 4. 归档说明

`docs/archive/` 下 **84 份**历史文档（`agent-todos-*`、`*-impl-*`、`backend-*`、`frontend-*`、`m1/m2-*`、`closeout-*`、`public-*`、`next-round-*` 等），保留目的只有一个：**追溯"某个决定为什么这么做"**。

- 找到某条决定的取证过程：在 `archive/` 里按编号搜（例：`agent-todos-022.md` 是 D-4 代数错的完整取证）。
- **不得**把归档文档里的字段名、端点、判据当现状——它们多数已被 api-spec 后续版本取代。
- 归档不再更新。若某条历史结论需要复活，走"在新文档里重新陈述 + 引用归档编号"。

---

## 5. 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-11-28 | 首版：建立索引；84 份历史文档归档到 `docs/archive/`；确认生效文档 13 份 + `docs/public-library/` 数据目录 |
