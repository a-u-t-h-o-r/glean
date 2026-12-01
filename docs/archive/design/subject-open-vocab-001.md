# 学科开放化方案（subject 从两值枚举 → 动态词表）

> 版本：**v1.1**（2026-11-28）
> 决策来源：B 档（去手选 + 低置信提示）+ 合并一次做完 + 「先给白名单，需要时新建」+ 「改学科后重算挂载」
> 契约基准：`docs/api-spec.md` v1.24；本方案落地时升 **v1.25**（差异见 §5，含两个新端点全文）

---

## 0. 一句话

**取消「用户选学科」这一步**：识图模型判定学科并给出中文名；服务端用一个词表 `subject` 收口（种子 10 项，模型可新建，未知归 `OTHER`）；用户仍可在结果页一键改正，改正后**重算知识点挂载**。

---

## 1. 为什么现在做不了「随便加学科」（现状证据）

| # | 现状 | 出处 |
|---|---|---|
| 1 | 提示词明确「都不像时按 MATH 输出且 confidence ≤0.5」 | `demo/src/main/resources/prompts/split.md:9` |
| 2 | 模型给的学科被用户手选**无条件覆盖** | `demo/src/main/java/com/glean/ai/SplitOrchestrator.java:181-182` |
| 3 | 模型输出归一成两值（非 NETWORK 即 MATH） | 同文件 `:178-179` |
| 4 | 两处静默 `null → "MATH"` | `MethodRetrievalService.java:61`、`SedimentPipeline.java:309` |
| 5 | 四张表 `subject` 列被 CHECK 锁死两值 | `V2__page_question.sql:30-31`（question）、`V3__sediment_library.sql:8`（sediment）、`:25`（knowledge_point）、`:37`（public_question） |
| 6 | 两处接口校验只认两值，其余 `GLEAN-9001` | `PageService.java:124-125`、`SolveService.java:78-81` |
| 7 | 前端单选默认 `'MATH'` 且**恒定发送** | `web/src/stores/upload.ts:22`、`web/src/api/pages.ts:21` |
| 8 | 库内实际分布：`question` 1940 MATH / 33 NETWORK；`sediment` 119 / 1（共 586 页） | 我查库实测 |

**结论**：手选学科从来没产生信息量（98% 是默认值），却把「非数非网」的题硬压成数学。

---

## 2. 设计

### 2.1 词表（参考数据，不是业务表）

`subject` 表：`code`（PK，`^[A-Z][A-Z0-9_]{0,31}$`）、`label`（中文展示名）、`origin`（`SEED`/`MODEL`/`ADMIN`）、`status`（`ACTIVE`/`PENDING`/`DISABLED`）、`sort_order`、`created_at`。

> `status` 取代原 `is_active`：`ACTIVE` 才进筛选下拉；`PENDING` 是模型新建的待确认项（题目标签照常显示模型给的中文名，但**不进下拉**）；`DISABLED` 为停用（历史数据保留）。

**种子 10 项**：`MATH` 数学、`NETWORK` 计算机网络、`PHYSICS` 物理、`CHEMISTRY` 化学、`BIOLOGY` 生物、`COMPUTER` 程序设计、`ENGLISH` 英语、`POLITICS` 政治、`HISTORY` 历史、`OTHER` 其他。

### 2.2 归一唯一入口（`SubjectResolver`）

1. 模型 `subjectCode` → 大写 + 去空白 → 命中词表（`status='ACTIVE'`）→ 用之；
   - 命中 `PENDING` 的词表项 → 沿用该 code（已是待确认项，不重复通知）；
   - 命中 `DISABLED` → 视为未命中，按第 2 条处理；
2. 未命中但**格式合法** → 自动新建 `origin='MODEL'`、`status='PENDING'`（`label` 取模型给的中文名，缺失则用 code），打日志 `subject pending code=... label=...`，并**产生一条管理员待确认通知**；题目照常使用该 code（标签显示中文名），但**筛选下拉不出现**，直到管理员启用；
3. 格式非法或缺省 → `OTHER`；
4. 用户手改优先于模型（见 §2.4）。

**禁止**任何模块再写 `null → "MATH"`；未知一律 `OTHER` 并留日志。

### 2.3 模型协议（`prompts/split.md`）

- 加白名单段（10 个 code + 中文名）并写明「**优先复用白名单**；只有明显不属于任何一项时才新建 code（大写、`A-Z0-9_`），**必须同时给中文 label**」；
- 输出增 `subjectLabel`（顶层与每题均可）；
- **删掉**「都不像时按 MATH 输出」这条，改成「都不像 → `OTHER`」。

### 2.4 用户改学科

`PATCH /api/questions/{questionId}/subject`（body `{subject}`）：
① 更新 `question.subject`；② **用已存的 `knowledge_point_names` 重算 `knowledge_point_ids`**（不调模型）；③ 同步该题下 `sediment.subject`（快照保持一致，便于筛选）；④ 返回更新后的 `question` 与 `sedimentRecalculated` 条数。

### 2.5 前端

- 上传面板**去掉学科单选**，只留一句「学科将自动识别」；
- 题目卡/结果页显示 `subjectLabel`，**可点改**（低置信度或 `OTHER` 时高亮提示「识别可能有误，点此改正」）；
- 筛选（个人库/沉淀列表/复习/导出）从单选改**下拉**，数据来自 `GET /api/meta/subjects`（只列 `isActive=true`）。

---

## 3. 可接受的产品后果（必须先认）

公共库只有 `MATH.*` 与 `NETWORK.*`（32 点 / 40 题）。开放后物理、英语等题**能解题、能沉淀**，但会长期「挂不上知识点 → 个人库树空、复习无点」；这是 PRD §3.4 的无库退化矩阵（挂载退化 → 即时归纳）。要真正有骨架，需要后续按学科补公共点。

---

## 4. 待办

### 4.1 后端

| 编号 | 内容 | 判据 |
|---|---|---|
| **A88** | `V12__subject_vocab.sql`：① 建 `subject` 表 + 种子 10 行（`ON CONFLICT (code) DO NOTHING`）；② 四表 `subject` 列改 `varchar(32)`；③ `DROP CONSTRAINT ... CHECK (subject IN ('MATH','NETWORK'))` 后重建为格式约束 `subject ~ '^[A-Z][A-Z0-9_]{0,31}$'` | 迁移可重跑（`flyway` 幂等）；`\d question` 显示新约束；库内 33 条 NETWORK 仍合法 |
| **A89** | `SubjectResolver` 落地 + 删三处硬编码（`SplitOrchestrator:178-179`、`MethodRetrievalService:61`、`SedimentPipeline:309`）+ 两处接口校验改格式校验（`PageService:124`、`SolveService:78`） | 传 `PHYSICS` 不再 9001；传 `math`/`Math` 归一为 `MATH`；传 `数学` → `OTHER` 且不 500 |
| **A90** | 改 `prompts/split.md`（§2.3） | 一张物理题真图 → `subject=PHYSICS`、`subjectLabel=物理`、词表自动新增一行 `origin=MODEL` |
| **A91** | `GET /api/meta/subjects` → `{items:[{code,label,origin}]}`（公开） | 返回 10 条种子 + 自动新建项；停用项不出现 |
| **A92** | `PATCH /api/questions/{questionId}/subject`（§2.4） | 把一条 `MATH` 题改成 `NETWORK` → 挂载重算（`knowledge_point_ids` 按网络权重算）、其 `sediment.subject` 同步、库树计数随之变化 |
| **A93** | `MetaController` 的 `subject` 枚举从常量改读词表（`ENUMS`/`LABELS` 同步） | `GET /api/meta/enums` 的 `subject` 与词表一致 |
| **A94** | 测试：`SubjectResolverTest`（命中/新建/非法/大小写）、`V12` 重跑幂等、`PATCH` 端点的三断言 | `mvnw -B test` 全绿且新增用例覆盖四分支 |
| **A96** | 待确认队列的后端支撑：`GET /api/admin/subjects?status=PENDING`、`POST /api/admin/subjects/{code}/activate`、`POST /api/admin/subjects/{code}/disable`、`POST /api/admin/subjects/{code}/merge`（body `{into}`，把待确认项并入已有 code 并改写历史 `question/sediment.subject`） | 依赖「admin 角色」（重构范围）；四个动作都有 200 响应与库内可见效果 |

### 4.2 前端

| 编号 | 内容 | 判据 |
|---|---|---|
| **B53** | 上传面板去掉学科单选，改「学科将自动识别」提示 | UI 无单选；请求体不再需要 `subject` |
| **B54** | 题目卡/详情显示学科 label，可点改（调 `PATCH`），成功后刷新挂载与库树角标 | 改完立即显示新 label，无需刷新整页 |
| **B55** | 四处筛选（个人库/沉淀/复习/导出）改下拉，数据来自 `GET /api/meta/subjects` | 下拉含种子 10 项；选 `OTHER` 能筛出对应数据 |
| **B56** | `Subject` 类型从联合字面量改 `string`（保留 `KNOWN_SUBJECTS` 常量与 `subjectLabel()` 兜底） | `npm run typecheck` 通过；未知 code 显示 code 本身而不是空白 |
| **B57** | 新增「学科管理」页（仅 admin）：列表（code / 中文名 / origin / status / 题目数 / 沉淀数）、启用、停用、合并到另一 code、改中文名 | 待确认项一键启用后出现在所有筛选项；合并后原 code 的题目与沉淀被改写 |

### 4.3 数据侧（可选）

| 编号 | 内容 |
|---|---|
| **A95** | 出一份抽检 SQL：列出 `subject='MATH'` 但题干含「物理/化学/英语/电路/细胞」等关键词的题（top 50），供人工判断历史误标规模；**不做自动改写** |

---

## 5. 契约 v1.25 待落条目（我下一步落，实现前必须先落）

| # | 位置 | 改动 |
|---|---|---|
| 1 | `api-spec.md:3` | 版本行 → `v1.25（2026-11-28）` |
| 2 | `:11` / `:140` | 「19 张表」→ 20 张表（新增 §3.20 `subject`） |
| 3 | §3.4/3.7/3.8/3.10 的 `subject` 行 | `varchar(20)` + `MATH\|NETWORK` → `varchar(32)` + 格式约束 + 指向 §3.20 |
| 4 | 新增 §3.20 `subject` — 学科词表 | 列定义 + 种子 10 项 + 四条归一规则 |
| 5 | §4.1 `subject` 行 | 由固定枚举改「动态词表 + 格式」，并注明四张表共用 |
| 6 | §5.2 新增 `PATCH /api/questions/{questionId}/subject` | 请求 `{subject}`、响应 `{question, sedimentRecalculated}`、错误 2006/9001 |
| 7 | §5.9 新增 `GET /api/meta/subjects` | 公开；`{items:[{code,label,origin,status}]}`，默认只返 `ACTIVE`，`?status=all` 返全部（供管理页） |
| 7.1 | §5.11（新）管理端点 4 个 | 见 A96；`admin` 角色校验，非管理员 `GLEAN-1003` |
| 8 | `:1050` | 端点总数 55 → **57**（其他 6 → 8） |
| 9 | §10 changelog | v1.25 行 |
| 10 | `backend-guide.md:3` / `frontend-guide.md:3` | → v1.25 |

---

## 6. 口径（新增）

| # | 口径 |
|---|---|
| 79 | `subject` 不是标签而是**分发键**（决定挂载/方法召回/筛选/导出/复习），任何赋值都必须走 `SubjectResolver` 单一入口 |
| 80 | 动态词表必须带 `origin`：区分种子/模型新建/人工新建，否则模型造词无法治理 |
| 81 | 禁止任何模块写 `null → 默认学科`；未知一律 `OTHER` 并打日志 |
| 82 | 放开枚举列的次序必须是「先落库约束迁移 → 再改代码」，否则真机写入即 500 |
| 83 | 模型可以造词，但**不能自己决定词表口径**：新建一律 `PENDING`，只有管理员能 `ACTIVE`/合并/停用；筛选下拉只列 `ACTIVE` |

---

## 7. 工作量与验收顺序

| 阶段 | 内容 | 估算 |
|---|---|---|
| 1 | 契约 v1.25 + 迁移 V12 | 0.5 人日 |
| 2 | 后端 A89–A94 | 2 人日 |
| 3 | 前端 B53–B56 | 1.5 人日 |
| 4 | 真图三科联调（数学/物理/英语） | 0.5 人日 |

**出口判据**：① 上传一张物理题 → `PHYSICS`/物理，词表自动新增且 `origin=MODEL`；② 上传一张数学题仍为 `MATH`；③ 上传一张无法判定的图 → `OTHER` 且界面提示可改；④ 手改学科后挂载与库树计数立即变化；⑤ `mvnw -B test` 与前端 `typecheck/build` 全绿。

---

## 8. 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-11-28 | 首版：现状证据、词表与归一设计、模型协议、改学科重算、前后端待办 A88–A95 / B53–B56、契约 v1.25 条目、口径 79–82 |
| v1.1 | 2026-11-28 | 按裁决改为「新建待确认」：`status` 取代 `is_active`（`ACTIVE`/`PENDING`/`DISABLED`）；模型新建进 `PENDING` + 管理员通知，不进筛选下拉；新增 A96（待确认队列 4 个管理端点）与 B57（学科管理页，属 admin 可视化范围）；新增口径 83 |
