# agent-todos-026 · 统一派发批次（对话式 + 卡片来源 + 我的统计 + 学科）

> 版本：**v1.0**（2026-11-28 21:55）
> 契约：`docs/api-spec.md` **v1.29**（本文件所有字段名/端点/错误码均依据它，不得各自发明）
> 取代关系：本文件**取代 `docs/agent-todos-025.md` §3、§4 的派发**（025 保留作取证材料，内容已被吸收到本文件 §2/§3）
> 所有者裁定（2026-11-28 21:25 / 21:40）：A117 批准｜B81/B82 派发｜A116 **不放宽**｜环境选 **(a) 探针收尾自清**｜「这些一口气统一派发下去」
> 纪律：代码我不改；本文件只写「要做什么 + 怎么算做完」。两端请先读契约 v1.29 对应章节再动手。

## 0. 这一批是什么

一条线上有四个独立目标，一次性派完，两边并行：

| 目标 | 后端编号 | 前端编号 | 依赖 |
|---|---|---|---|
| 对话式（贴文本就能解题） | A118–A119、A123 | B84 | 无（可立即开工） |
| 卡片来源 + 我的统计 | A120–A121 | B85–B86 | 无 |
| 学科手改与词表只读 | A122 | B87 | 无 |
| 收口（导入批次自愈、五键、错误分流、探针自清） | A117 | B81–B83 | 无 |

**迁移序号统一用 `V15`**（V14 已被导入占用），一个迁移文件装三件事：`page.image_path` 放宽为可空、`question.short_answer`、`card.origin`。
顺序建议：**A118+A119+A120+A121+A122+V15 → 前端 B81/B82/B83 → B84/B85/B86/B87 → A117 → A123（最后做，独立性强）**。

## 1. 后端待办

### A117 · preview 覆盖同 `sha256` 的旧 `validated` 批次（✅ 所有者已批准，约 0.3 人日）

**问题**：清理脚本 A115 只能「跑一次清一次」，前端探针每跑一次就写回一条 `validated AND error_count>0`，实测刚清完同一分钟又出现 1 条。

**改法**：`PublicImportService.preview` 落库前，若存在 `sha256` 相同且 `status='validated'` 的旧批次，**先删该批次与其 `public_import_row`，再插新批次**（同一文件只保留最新一次校验审计）。`applied` / `rolled_back` 历史**不得删**。

**判据**
1. 同一个坏 CSV 连续 preview 3 次 → `select count(*) from public_import_batch where sha=… and status='validated'` **= 1**。
2. `public_import_row` 行数不随 preview 次数线性增长。
3. `rolled_back` 批次回归：`apply`→`rollback` 历史一条不少。
4. 补一条测试（不依赖外部环境，口径同 A70 `TestDatabaseSupport`）。

### A118 · `POST /api/pages` 支持纯文本建页（约 1.5 人日）

**目标**：粘贴题面就能建页、拆题、进入求解，**不需要图片**。

**改法**
1. 入参：`multipart/form-data`，`file` 与 `text` **二选一**；`text` ≤4000 字；有 `text` 时 `source` 必须 `PASTE`。
2. 校验（违反即 `GLEAN-2009`，`details.reason` 给可操作文案）：两者都缺 / 两者都传 / `text` 超长 / `source` 与形态不符。
3. 文本路径**不走识图模型**：按「空行分块 + 行首编号（`1.` `2、` `(1)` `一、`）」切题，每块一条 `question`（`createSource=MANUAL_SPLIT`），`page.status=parsed`。
4. `page` 落库时 `image_path`/`image_width`/`image_height`/`image_bytes` 全为 `NULL`（V15 已放宽约束）。
5. `Idempotency-Key` 语义不变（命中 `replayed=true`）。

**判据**
1. `curl -F 'text=...' -F 'source=PASTE'` 返回 `201`，`questionCount` 等于 `text` 里切出的题数。
2. `select image_path, image_width from page where id=<新页>` 三列为 `NULL`。
3. `GET /api/files/page/{id}` 对该页返回 `GLEAN-2001` 且 `details.expired=true`（无图可给）。
4. `file`+`text` 同时传 → `400 GLEAN-2009`，且**不创建** page 行。

### A119 · `question.short_answer` 落库（约 0.5 人日）

**改法**：V15 加列 `short_answer varchar(200)`；`solveState=done` 且生成 `final_answer` 时，从 `final_answer` **取首句**写入（选择题去掉「选 X：」前缀、保留选项原文，整句 ≤200 字）；抽不出（空/超长/纯公式无法截取）→ `NULL`，**不猜、不额外调模型**。

**判据**
1. 新解一题后 `select short_answer from question where id=…` 非空且 ≤200 字。
2. 历史题不回填（保持 `NULL`），不得为此重跑模型。
3. 解答失败/作废（`failed`/`invalid`）的题 `short_answer` 恒 `NULL`。

### A120 · `card.origin`（约 0.4 人日）

**改法**：V15 加列 `origin varchar(16) NOT NULL DEFAULT 'MANUAL'` + CHECK(`MANUAL`/`SEDIMENT`/`SUGGEST`)。写入点：`POST /api/cards` 手动建 → `MANUAL`；从沉淀创建入口 → `SEDIMENT`；采纳聚合建议 → `SUGGEST`。**服务端写，前端只读**。

**判据**
1. 三条创建路径各建一张卡，`origin` 依次为 `MANUAL`/`SEDIMENT`/`SUGGEST`。
2. `GET /api/cards` 列表项返回 `origin`（契约 §5.6 已在 v1.29 锁字段）。
3. 存量 12 张卡迁移后全为 `MANUAL`（默认值），不得写 `NULL`。

### A121 · `GET /api/me/stats`（约 0.8 人日）

**改法**：新控制器方法，按当前用户一次聚合出契约 §5.9 的六组：`questions{total,solved}`、`sediments{total,pending,confirmed}`、`cards{total}`、`reviews{dueToday,completed7d}`、`mastery{touched,mastered}`、`active{streakDays,days7d}`。**不建缓存表**；空账号返回全零对象。

**判据**
1. 空账号返回全零对象，HTTP `200`（**不是 404、不是 null**）。
2. 造 3 题解答 2 题 → `questions.total=3, solved=2`。
3. `streakDays` 口径写进代码注释：连续有「解答/复习/沉淀」任一日活动的天数，断一天归零。
4. 响应耗时在 300ms 内（开发库 300 用户量级），若超则在 `docs/` 记原因而不是先加缓存。

### A122 · `PATCH /api/questions/{questionId}/subject` + `GET /api/meta/subjects`（约 0.8 人日）

**改法**
1. `PATCH`：body `{subject}`；校验词表存在且 `status='ACTIVE'`，否则 `GLEAN-2009`；只改本人题目（越权 `GLEAN-1006`）；同值重复提交返回 `200`（幂等）。**不重算已完成的解答**。
2. `GET /api/meta/subjects`：**普通用户可访问**（不要挂到 `/api/admin/**`），只返回 `ACTIVE`，按 `sortOrder` 升序，字段 `code/label/questionCount/sortOrder`。

**判据**
1. 普通用户 token 调 `GET /api/meta/subjects` → `200`（**不得 403**）。
2. 把 `subject` 改成 `MODEL_KIN`（`DISABLED`）→ `400 GLEAN-2009`。
3. 改别人的题 → `403 GLEAN-1006`。
4. 同一值连发两次 → 两次都 `200`，`updatedAt` 第二次可不变。

### A123 · 学科自动识别接线（`SubjectResolver`，约 1.0 人日）

**改法**：建页/拆题时按题面关键词推断学科（关键词表走配置 `glean.ai.subject-keywords`，不硬编码）。规则：命中唯一学科且该学科在词表 `ACTIVE` → 写入 `question.subject`；**未命中或命中多学科 → 保持原值不动**并打 WARN；每次命中打计数日志（口径 68：规则要能算覆盖率）。

**判据**
1. 三类样板题各 3 道（高数/线代/计网）→ 命中率 ≥ 0.8，且未命中的 3 道题 `subject` 保持建页时的原值。
2. 用 `grep` 能查到命中/未命中计数日志各一行（覆盖率可算）。
3. 不可出现「命中但写入一个词表里没有的学科」。

## 2. 前端待办

### B81 · `summary` 收紧为严格五键（约 0.2 人日）

`web/src/api/admin.ts:138-150`：`AdminImportSummary` 改为 `new/update/unchanged/conflict/error` **五个必填** `number`，删 `skip?` 与 `ci-import-summary-keys` 注释；`web/src/views/admin/AdminPublicQuestionsView.vue:159` 的 `summary.skip ?? summary.unchanged ?? 0` 改为 `summary.unchanged`；`:143` 的 `busyRows` 保持 `summary.error + summary.conflict`（与库内 `error_count` 一致）。
**判据**：mock 五键响应时弹窗显示「新增/更新/未变/冲突/错误」五项；全仓搜 `ci-import-summary-keys` **0 命中**。

### B82 · 409 与 400 的处置分开（约 0.1 人日）

`GLEAN-2010`（文件非法）：保留弹窗、只清空选中文件；`GLEAN-2011`（状态不允许）：**关闭弹窗并重新 preview**，提示「该批次有错误行，已重新预检」，**不给重试按钮**。
**判据**：构造 `error_count>0` 批次后点执行 → 只有一个按钮，点击后落到新的 preview 结果。

### B83 · 探针收尾自清（约 0.1 人日）

所有写库探针（`web/.tmp/ui-*.mjs`）最外层 `finally` 里跑：
`Get-Content demo\scripts\cleanup-import-batches.sql -Raw | docker exec -i demo-db psql -U glean -d glean`（`docker` 需 danger-full-access；不要改 SQL 保留规则）。
**判据**：连跑 3 次 `ui-b80.mjs` 后 `validated AND error_count>0` **= 0**，且 `public_question` 仍 **= 40**。只在成功分支清理不算完成。

### B84 · 对话式入口（约 1.5 人日）

**改法**：工作台新增「贴题」入口（与「上传图片」并列），弹窗内 `textarea`（≤4000 字、实时字数）→ `POST /api/pages`（`text` + `source=PASTE` + 沿用现有 `Idempotency-Key` 生成规则）→ 成功后按 `pageId` 进工作台/`SolveView`，与图片路径**完全同一条后续流程**（不新造页面、不复用图片预览组件）。
**判据**
1. 贴一道选择题文本 → 建页成功 → 能逐题解答 → 沉淀落待定区（全链路走通）。
2. 超 4000 字时提交按钮禁用并显示中文提示，**不发请求**。
3. 该页详情/工作台对 `imagePath` 为空的情况**不显示破图**、不请求 `/api/files/page/{id}`。
4. `file`+`text` 冲突（若做同时上传）→ 前端就不允许，不能靠后端兜底。

### B85 · 卡片来源徽标（约 0.4 人日）

`card.origin` 三种来源在卡片列表/详情以中性徽标展示（文案：手动创建 / 来自沉淀 / 采纳建议），不参与筛选排序以外的逻辑。
**判据**：三种来源各一张卡，徽标文案正确；`origin` 缺省时显示「手动创建」而不报错。

### B86 · 「我的」页接 `GET /api/me/stats`（约 0.8 人日）

`ProfileView` 增加六组统计卡（题量/沉淀/卡片/复习/掌握度/活跃天数），数据全部来自该端点；空账号显示全零与引导文案，**不得在前端自行拼算**（不额外发 5 个列表请求凑数）。
**判据**
1. 新账号进入「我的」→ 六组全 0、无报错、无 404。
2. Network 里 `/api/me/stats` **只有 1 个**请求，不含其它列表接口。
3. 断网/500 时显示「暂时取不到统计」占位，不显示假数据。

### B87 · 改学科 + 学科下拉不得写死（约 0.6 人日）

**改法**：建页下拉与「改学科」下拉的数据源改为 `GET /api/meta/subjects`（缓存于会话内，可手刷）；题目详情/工作台提供「改学科」操作，调 `PATCH /api/questions/{id}/subject`，成功后原地更新本地状态。
**判据**
1. 全仓搜学科硬编码：`web/src` 里除 `copy.ts` 的**文案映射**外，不得出现 `['MATH','NETWORK']` 这类字面量数组。
2. 改学科成功后**不刷新页面**即显示新学科；刷新后仍是新值。
3. 学科词表新增一项（管理员侧加词）→ 前端手刷后下拉出现该项，无需改代码。

## 3. 明确不做（别顺手做）

- ❌ 放宽导入额度（5 MB / 2000 行）：所有者已裁决**不放宽**。
- ❌ 补学科种子到 10 项：等所有者验收管理页后再补，不得擅自加。
- ❌ 复习漏斗优化：所有者要求等卡片与「我的」页完成后再动。
- ❌ 公共库对普通用户可见：保持隐藏（B71 已落），`/api/public/**` 仍是 ADMIN-only。
- ❌ 为 `short_answer` 回填历史题、为改学科重算已完成的解答。

## 4. 一句话验收（所有者可直接念）

1. 贴一段题面文本 → 出解答 → 进待定区（不需要拍照）。【B84 + A118】
2. 「我的」页显示六组真实数字，新账号全 0。【B86 + A121】
3. 卡片上能看出是「手动/来自沉淀/采纳建议」。【B85 + A120】
4. 题面学科识别错了，能一手改掉，下拉里是新词表。【B87 + A122 + A123】
5. 连续跑 3 次前端探针，库里不留坏批次。【B83 + A117】
6. 导入弹窗对「文件非法」和「批次状态不对」给出不同处置。【B82 + B81】

## 5. 我这一轮的文档动作（已完成，不需两端再做）

1. `docs/api-spec.md` → **v1.29**：`text` 建页入参（`page.image_path` 可空、`source=PASTE`、冲突/超长 `GLEAN-2009`）、`question.short_answer`、`card.origin` + `cardOrigin` 枚举、`PATCH /api/questions/{id}/subject`、`GET /api/meta/subjects`、`GET /api/me/stats`；端点 65 → **68**；§7 标题漏改的「40 个」纠正为 **42**。
2. **纠正 v1.27 的措辞**：文本建页用**已有的 `PASTE`**，不引入 `TEXT` 值、**不需要迁移枚举**。
3. `docs/backend-guide.md:3`、`docs/frontend-guide.md:3` → v1.29。
4. 版本路线再顺延：本批把「对话式 + 卡片来源 + 我的统计」合并进 **v1.29**，学科自动识别接线落 **v1.30**（`docs/refactor-consolidated-001.md` 附录已记录）。
5. `docs/agent-todos-025.md` 仍有效（取证与 B71 细则），但其 §3/§4 的派发已被本文件取代。

## 6. 给两端的话

- **后端**：先做 V15 + A118/A119/A120/A121/A122（一条线，互不阻塞），再 A117，最后 A123。`GET /api/meta/subjects` **千万别挂 admin**。
- **前端**：先 B81/B82/B83（小、清债），再 B84（大件），然后 B85/B86/B87。学科下拉一律走 `GET /api/meta/subjects`。
