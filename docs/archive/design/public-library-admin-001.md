# 公共库管理台设计（admin-public-library）

> 版本：**v1.0**（2026-11-28）
> 定位：定义**管理台里"公共库管理"这个页签**的能力边界与接口形态。补齐 `docs/refactor-consolidated-001.md` 包 B 里原 A109 的缺口。
> 权威关系：字段/枚举/端点编号以 `docs/api-spec.md` 为准（本设计对应的契约版本是**待落的 v1.28**）；数据规范以 `docs/public-library-spec.md` 为准；复核口径以 `docs/public-library-review-workflow.md` 为准。
> 前置结论（所有者 2026-11-28 已定）：① 能力**补全**——列表 + 停用/恢复 + CSV 预检 + 导入执行 + 批次回滚；② 「删除」**只做停用，不做物理删除**。

---

## 0. 现状：现在到底靠什么"导入"

不是运行时功能，是**一条离线链路**，三道关卡：

| 步骤 | 具体 | 位置 |
|---|---|---|
| ① 数据源 | 知识点与题目写在 3 个 JS 数据模块里（calc / linalg / prob），导出为两份 CSV | `docs/public-library/tools/data-calc.mjs`、`data-linalg.mjs`、`data-prob.mjs`；产物 `docs/public-library/knowledge_points.csv`、`public_questions.csv` |
| ② 生成 SQL | `build.mjs` 读数据模块 → 生成 SQL（知识点按 `code` upsert、边按 `(from_id,to_id,relation)` DO NOTHING、题按 `(knowledge_point_id, md5(stem_md))` 判重后只插缺失） | `docs/public-library/tools/build.mjs` |
| ③ 落地库 | **初始批次**：写成 Flyway 迁移 `demo/src/main/resources/db/migration/V5__seed_public.sql`，后端启动时自动执行；**增量批次**：写成 `docs/public-library/sql/*.generated.sql`（如 `methods-update-001.generated.sql`），人工 psql 执行；若必须走迁移，则包成新版本号（如 `V8__methods_update_001.sql`） | 迁移目录 / `docs/public-library/sql/` |

**校验关卡**：`tools/verify.mjs`（10 项自检，必须全 PASS）、Flyway checksum（**已应用的 `V*.sql` 永不得改**）、幂等约束（重复执行不增行）。

**现状的四个真实痛点**（决定了这页要做什么）：
1. 必须有人会跑 `node` + `psql`，所有者自己不便操作；
2. **没有预览**：`build.mjs` 生成完才知道会插多少行、改哪些行；
3. **校验失败定位差**：`verify.mjs` 报"第 N 项 FAIL"，但不知道是 CSV 第几行；
4. **没有审计**：谁在什么时候导入了多少、改了哪些行，库里查不到（当前只有 `llm_call_log` 那种调用日志）。

**代码侧现状**：`demo/src/main/java/com/glean/controller/PublicController.java` 只有 3 个只读端点（`GET /knowledge-points`、`GET /knowledge-points/{id}`、`GET /questions/{id}`）；**没有任何写入口**，admin 端点一个都还没落（`/api/admin/**` 首批在 v1.28）。

---

## 1. 能力清单（五项，对应 5 个端点）

| # | 能力 | 端点 | 说明 |
|---|---|---|---|
| 1 | **列表与检索** | `GET /api/admin/public-questions` | 分页；筛选 `subject` / `knowledgePointId` / `q`（题干模糊）/ `isActive` / `verifiedBy`；每行带 **引用计数**（被多少条 `sediment` 挂上）与 `provenance` |
| 2 | **停用 / 恢复** | `PATCH /api/admin/public-questions/{publicQuestionId}` | body `{"isActive": boolean}`；**幂等**（同值重复调用返回 200 与原值）；停用后不进召回、不计入知识点 `publicQuestionCount`、**已引用它的沉淀保持不动**（只是详情里显示「该题已停用」） |
| 3 | **CSV 预检** | `POST /api/admin/public-questions/import/preview` | `multipart/form-data`（`file`，上限 5 MB / 2000 行）→ **只校验不落库**，返回 `batchId` + 汇总（new / update / unchanged / conflict / error 各多少）+ 逐行结果（行号、动作、原因） |
| 4 | **执行导入** | `POST /api/admin/public-questions/import` | body `{"batchId": "..."}`；**只接受预检通过的批次**（`error_count=0`）；在**单个事务**内 upsert，写 `public_import_row` 审计 |
| 5 | **批次回滚** | `POST /api/admin/public-questions/import/{batchId}/rollback` | 仅限 `status=applied` 且 `applied_at` 在 **24 小时内**；逐行回滚：`insert` → 若**未被任何 sediment 引用**则物理删，否则改 `is_active=false` 并标 `partial`；`update` → 按 `before_jsonb` 还原 |

**不做**：物理删除列表里的单条（见 §5 口径 96）、在线编辑题干、在线新增单题（新增一律走 CSV，保证与离线链路同一套校验）。

---

## 2. 数据结构（两张新表，V16 或 V17，取决于卡片批次是否先落）

```sql
-- public_import_batch：一次导入 = 一个可追溯的批次
CREATE TABLE public_import_batch (
  id            bigserial PRIMARY KEY,
  filename      varchar(200) NOT NULL,
  sha256        char(64)     NOT NULL,          -- 同文件重复提交可直接复用上次结果
  total_rows    int          NOT NULL,
  new_count     int          NOT NULL DEFAULT 0,
  update_count  int          NOT NULL DEFAULT 0,
  skip_count    int          NOT NULL DEFAULT 0,
  error_count   int          NOT NULL DEFAULT 0,
  status        varchar(16)  NOT NULL,          -- validated | applied | rolled_back | failed
  created_by    bigint       NOT NULL REFERENCES app_user(id),
  created_at    timestamptz  NOT NULL DEFAULT now(),
  applied_at    timestamptz
);

-- public_import_row：逐行留痕（before/after 是整行快照，便于回滚与审计）
CREATE TABLE public_import_row (
  id           bigserial PRIMARY KEY,
  batch_id     bigint NOT NULL REFERENCES public_import_batch(id) ON DELETE CASCADE,
  line_no      int    NOT NULL,                 -- CSV 行号（含表头，从 1 起）
  action       varchar(12) NOT NULL,            -- insert | update | skip | error
  kp_code      varchar(64),
  question_id  bigint,                          -- 命中或新建的 public_question.id
  before_jsonb jsonb,
  after_jsonb  jsonb,
  message      text
);
CREATE INDEX ix_import_row_batch ON public_import_row(batch_id);
```

**引用计数**不做列，实时算：
```sql
SELECT count(*) FROM sediment WHERE knowledge_point_ids @> to_jsonb(ARRAY[pq.knowledge_point_id]);
```
（列表分页时按 `public_question.id` 批量查一次，别 N+1。）

---

## 3. CSV 契约（管理台上传的那份，必须与 `docs/public-library/public_questions.csv` 同构）

| 列 | 必填 | 校验 |
|---|---|---|
| `knowledge_point_code` | ✅ | 必须存在且 `level=3`、`subject` 与题一致 |
| `stem_md` | ✅ | 长度 10–2000；**禁止 `\(...\)` / `\[...\]`**（统一 `$...$` / `$$...$$`） |
| `options_md`（可选） | — | 有则必须是 `A.`/`B.`/… 连续字母；**单选题不得只给 1 个选项** |
| `solution_md` | ✅ | 长度 ≥ 40 |
| `final_answer` | ✅ | 选择题必须 `选 X：<选项原文>`（api-spec §3.7 格式纪律） |
| `method_md` | ✅ | ≤300 字 |
| `pitfalls_md` | ✅ | ≤120 字 |
| `difficulty` | ✅ | 1–5 |
| `provenance` | ✅ | JSON，五键 `source/url/page/year/verifiedBy`；`verifiedBy ∈ {pending, assumed, verified}`；**`url`/`page`/`year` 可 null**（口径 47） |

**冲突与动作判定**（服务端，与 `build.mjs` 完全一致）：
- 按 `(knowledge_point_id, md5(stem_md))` 判重：不存在 → `insert`；存在且字段有差异 → `update`；存在且完全相同 → `skip`（幂等）；
- 同一 `knowledge_point_code` 下出现**完全相同两题** → `error`；
- `provenance.verifiedBy` 一旦是 `verified`，**导入不得降级**回 `assumed`/`pending`（只能由复核流程改）。

**幂等**：同一 `sha256` 且已 `applied` 的批次，再次提交预检直接返回该批次结果并提示「已导入过」，不重复执行（口径 100）。

---

## 4. 权限、限制与审计

| 项 | 规则 |
|---|---|
| 鉴权 | 全部 `hasRole('ADMIN')`；非 admin 一律 403 `GLEAN-1006` |
| 并发 | 同一时刻只允许一个 `applied` 批次在执行（行级锁或单例锁）；预检可并发 |
| 体积 | 文件 ≤5 MB、行数 ≤2000（超过 → 422 `GLEAN-2009` 并给 `details.reason`） |
| 审计 | 每次 apply/rollback 都写 `public_import_batch` 与 `public_import_row`；同时在 `llm_call_log` 之外单独留痕，**不依赖日志文件** |
| 不可逆动作 | 回滚超过 24h 需显式 `?force=true`（并在批次表记 `rolled_back(force)`） |

---

## 5. 口径（新增 96–100）

- **96** 公共库「删除」一律实现为**停用**（`is_active=false`）；物理删除**仅**允许出现在导入回滚里，且**仅限未被任何 `sediment` 引用的行**。理由：`sediment.knowledge_point_ids`、`card_sediment` 都是引用方，真删会让历史沉淀的挂载指向空 id、界面显示成"未挂载"而非"已删除"，语义混乱且不可恢复。
- **97** 管理台任何写操作必须留**批次级审计**（谁、何时、文件名 + sha256、改了哪些行、before/after）；只写应用日志不算审计。
- **98** 线上导入必须复用离线校验的**规则子集**，不得出现"管理台能进、`verify.mjs` 进不去"或反之的旁路。凡服务端做不了的统计类规则（如长度分布）不阻断，只记录。
- **99** 回滚只对**最近一次已应用批次**生效，且逐行判定引用：能被回滚的只有"未被业务引用"的行。
- **100** 批量导入必须幂等：同文件（同 `sha256`）重复提交返回上次结果，不重复写库。

---

## 6. 待办编号（接 `refactor-consolidated-001.md` 包 B）

| 编号 | 事项 | 人日 |
|---|---|---|
| **A109** | 列表 + 停用/恢复（`GET /api/admin/public-questions`、`PATCH .../{id}`），含引用计数批量查询 | 0.5 |
| **A110** | CSV 预检（`POST /api/admin/public-questions/import/preview`）：解析、九列校验、冲突判定、写 `public_import_batch`+`public_import_row`（`status=validated`） | 0.8 |
| **A111** | 导入执行（`POST /api/admin/public-questions/import`）：事务内 upsert、写 `after_jsonb`、`status=applied`、同 sha256 幂等短路 | 0.5 |
| **A112** | 批次回滚（`POST .../import/{batchId}/rollback`）：逐行按 §1 第 5 条执行；被引用则停用并标 `partial` | 0.5 |
| **B78** | 管理台「公共库」页签：列表（筛选/分页/引用计数徽标）+ 停用开关 + 导入向导弹窗（选文件 → 预检结果表 → 确认执行 → 批次历史与回滚） | 1.0 |

**合计 +3.3 人日**；契约端点 **+3**（列表、预检、执行、回滚是 4 个新端点，但 `PATCH` 与列表算一处 → 明确：**+4 个端点**）。

> 端点计数修正：v1.28 原计划 56 → 59（`admin/stats`、`admin/public-questions` 列表、`PATCH`），加预检、执行、回滚三个 → **62**。全链终点 65 → **69**。

---

## 7. 验收判据（六条，必须真链路可复现）

1. 非 admin 账号访问 5 个端点中任意一个 → **403 `GLEAN-1006`**，且不落库。
2. 上传一份含 2 行必填缺失、1 行 `knowledge_point_code` 不存在、1 行公式用 `\(...\)` 的 CSV → 预检返回 `error_count=4`，逐行 `line_no` 精确到 CSV 行号并给原因；**库内零变化**。
3. 修正后预检 → `error_count=0`、`new_count=n`；执行 → `status=applied`；再执行同一 `batchId` → 拒绝（409）；再上传同文件 → 直接返回上次结果（幂等）。
4. 导入后 `GET /api/public/knowledge-points` 的 `publicQuestionCount` 立即增加；`GET /api/public/questions/{id}` 能取到新题。
5. 停用一道题 → 公共库列表不再返回它、知识点计数减 1；**已引用它的沉淀详情仍可打开**，只多一行「该题已停用」。
6. 回滚刚才的批次 → 新增行被删（无引用时）/ 被停用（有引用时），`public_import_batch.status=rolled_back`，审计表可查到每行动作。

---

## 8. 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-11-28 | 首版：查清现状（离线 `tools/*.mjs` + Flyway/生成的 SQL，代码侧无写端点）；按所有者裁决定「补全五项能力 + 删除只做停用」；给出 2 张审计表、CSV 九列契约、4 个新端点、回滚语义、6 条验收与 5 条口径（96–100） |
