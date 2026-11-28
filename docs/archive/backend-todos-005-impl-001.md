# backend-todos-005-impl-001 — 第五轮后端交付（A31 公共库入库验证 / A32 公共题向量回填）

> 版本：v1.0（2026-11-22）｜对应待办：`docs/agent-todos-005.md` A31、A32｜依赖契约：api-spec v1.9
> 本文只增不改；`agent-todos-004` 与 `backend-todos-004-impl-001.md` 继续有效。

---

## 1. 本轮做了什么（两件事）

| 项 | 状态 | 结论 |
|---|---|---|
| A31 `V5__seed_public.sql` 落真库并验证 | **完成** | SQL 侧与接口侧数字全部达标，并用「重跑 + 重启」双证据证明幂等 |
| A32 公共题向量回填 | **完成（改道实现）** | 不再走 `EMBED_BACKFILL` job（DDL 物理上不允许），改为独立定时任务；40/40 已回填 |
| A33 价目按百炼现价校准 | **未做（阻塞）** | 等额度账单出来再校准；`warn-threshold-cny-per-user-day` 保持 100.00 未回落 |

---

## 2. A31：公共库入库的数字证据

### 2.1 SQL 侧（`docker exec glean-db psql -U glean -d glean`）

| 指标 | 期望 | 实测 |
|---|---|---|
| `knowledge_point` 总数 | 32 | **32** |
| level 分布（1/2/3） | 3 / 9 / 20 | **3 / 9 / 20** |
| `public_question` 总数 | 40 | **40** |
| `knowledge_point_edge` where relation='PREREQ' | 11 | **11** |
| 同上 relation='RELATED' | 0 | **0** |
| 题挂在非 level-3 知识点下 | 0 | **0** |
| 题挂空知识点（`knowledge_point_id is null`） | 0 | **0** |
| `public_question.embedding is null` | 不要求（本轮由 A32 处理） | 首测 40 → **本轮结束后 0** |
| `provenance->>'verifiedBy'` | 40/40 = `pending` | **40/40 `pending`** |

> 说明：验证前先清掉了我 M1/M2 早期手工插入的两行测试知识点（`MATH.LIMIT`、`MATH.LIMIT.LHOSPITAL`）。因外键引用，清理在一个事务内先 `card.knowledge_point_id=null`（7 行）、`review_item.knowledge_point_id=null`（5 行）、`delete from mastery`（5 行）再删知识点 2 行。故 32 = 30 种子 + 2 残留清空后的净数，与 `docs/public-library/verify.md` 的 30 点口径一致（另 2 点是早期手工数据，已删）。

### 2.2 幂等：两条独立证据

1. **重跑 SQL**：把 V5 拷进容器后 `psql -f V5__seed_public.sql` 直接重放，输出 `INSERT 0 3` / `INSERT 0 9` / `INSERT 0 20` / `INSERT 0 0`（边）/ `INSERT 0 0`（题）—— 后两者均为 `ON CONFLICT DO NOTHING` / `WHERE NOT EXISTS` 命中，count 前后完全不变。
2. **重启应用**：`java -jar target\glean.jar --spring.profiles.active=local` 启动日志只输出 `Current version of schema "public": 5`（不重跑迁移）、`Started GleanApplication in 8.4 seconds`；启动后 count 仍为 32 / 40 / 11。

### 2.3 接口侧（真跑，`demo/.tmp/exp/a31-iface.mjs`）

| 断言 | 结果 |
|---|---|
| `GET /api/public/knowledge-points?page=1&size=100` → `total` | **32** |
| 该响应内 level 计数 | **3 / 9 / 20** |
| level-1 节点 `parentId` 全为 null；level-2/3 非空 | 通过 |
| 20 个 level-3 详情全部 200 且 `publicQuestionCount == 2` | 通过 |
| `prereqIds` 非空的 level-3 节点数 | **11**（与 11 条 PREREQ 边一一对应 → 边方向没读反） |
| 采样 | `MATH.CALC.DIFF.CHAIN`(id=20) → `prereqIds = [19]` |
| `GET /api/public/questions/1` 键集 | `id, knowledgePointId, subject, stemMd, solutionMd, answer, methodMd, pitfallsMd, difficulty, provenance` |
| 同上 `provenance.verifiedBy` | **`pending`** |
| `GET /api/public/questions/999999` | 404 `GLEAN-6001`，`details.publicQuestionId` 有值 |

**方向核对（api-spec v1.9 §3.9）**：`PREREQ` 的 `from_id` = 前置、`to_id` = 后继；后端 `prereqIds` 由 `to_id = 本点` 反查，实测非空节点数 11 = 边数 11，说明写入方向与读取方向一致。（若读反，会出现 11 个节点挂在错误的一侧、且方向相反的节点数量仍可能是 11 —— 因此另用 `CHAIN(20) → [19]` 的语义采样确认：链式法则的前置是导数定义 id=19。）

---

## 3. A32：公共题向量回填（改了实现路径，理由在下面）

### 3.1 问题

`public_question.embedding` 40 条全空；此时任何「公共库相似题」召回都恒为空。原 `EmbeddingBackfillTask` 只扫 `sediment`，完全不看 `public_question`。

### 3.2 先试的方案与失败原因（保留作为教训）

把 public 题塞进 `EMBED_BACKFILL` job 的 payload（`{"publicQuestionIds":[...]}`）后运行直接失败：

```
org.postgresql.util.PSQLException:
ERROR: null value in column "user_id" of relation "async_job" violates not-null constraint
```

`async_job.user_id` 是 **NOT NULL**（V2 DDL），而公共题没有 owner。

### 3.3 决策：不给 `async_job` 松绑，改独立定时任务

| 方案 | 否决/采纳理由 |
|---|---|
| 把 `async_job.user_id` 改成可空 | 需新迁移改既有表；更严重的是「系统任务」会出现在某个真实用户的 `GET /api/jobs` 列表里，还会把费用算到该用户头上 |
| 挂到「第一个用户」名下 | 同上，污染用户可见数据与成本口径 |
| **独立定时任务（采纳）** | 公共题是全局数据、无 owner；回填不产生用户可见 job，`llm_call_log.user_id` 允许 null，费用仍完整入账 |

### 3.4 落地

- 新增 `demo/src/main/java/com/glean/job/PublicEmbeddingBackfillTask.java`：`@Scheduled(initialDelay=45s, fixedDelay=600s)`，每次取 `embedding is null and is_active = true order by id limit 20`，`embeddingService.embedAll(texts, null)` → 逐条 `updateById` 回写；失败只 `log.warn`，不打断应用。
- `EmbeddingBackfillTask` 回退为**只扫 sediment**（保住个人沉淀的可观测性：job 仍按用户归属、`GET /api/jobs` 可见）。
- `SedimentPipeline.runBackfill` 里保留 `publicQuestionIds` 分支（未来若有带 owner 的场景可直接复用，当前无调用方）。

### 3.5 验证

| 指标 | 结果 |
|---|---|
| 第一批（首次启动 45 s 后） | `公共题向量回填 updated=20` |
| 第二批（重启应用再 45 s 后） | `公共题向量回填 updated=20` |
| `public_question.embedding is null` | **0 / 40** |
| 近邻可用性抽查（id=1 的最近三条） | `34 → 0.7873`、`23 → 0.7564`、`15 → 0.7161`（非全 0、非全 1，向量有效） |
| 成本留痕 | `llm_call_log` 有 `purpose='EMBED'`、`user_id=null`、`ok=true` 的行（2 条批次记录） |

> 诚实说明：**目前没有任何端点消费 `public_question.embedding`** —— `GET /api/sediments/{id}/similar` 只查本人沉淀。本轮回填的价值是「为 M3 的公共库召回铺好数据」，从接口层暂时观测不到；要看效果只能查库（如上面的近邻 SQL）。若你希望本轮就能从接口看到公共题召回，需要新增一个召回端点，那属于契约新增，我没有自行加。

---

## 4. 契约 v1.9 四条变更与实现的对齐核对

| v1.9 变更 | 后端现状 |
|---|---|
| §3.9 PREREQ 方向语义 | 已按 `to_id = 本点` 反查 `prereqIds`，见 §2.3 |
| §5.2 `skip` 补 `GLEAN-3002` | 已实现：`solveState=done` → 3002；`running` → 3003；其余置 `skipped` 返 200 |
| §5.3 指代不明改发 `need_clarify` + 正常 `done`，`GLEAN-3004` 降为语义占位 | 已实现：澄清分支 HTTP 200、0 帧 `delta`、`message.status='clarify'`、末帧 `done{jobId:null}`；`3004` 永不下发 |
| §10 changelog / 版本行 | 后端仅记录在本文与 `backend-todos-004-impl-001.md`，未改 `docs/` 既有文件 |

---

## 5. 未闭合项

1. **A33 价目校准**：`glean.cost.price.*` 仍是 DeepSeek 官方价（deepseek-in 2.00 / out 8.00），而实际调用已全部走百炼计费 → 成本数字会偏离真实账单。等额度账单出来再校准；`warn-threshold-cny-per-user-day` 目前 100.00（临时抬高，勿回落）。
2. **`verifiedBy` 40/40 仍是 `pending`**：公共题按口径 20「先入库、UI 标待复核」，复核是内容侧动作。
3. **公共题向量暂无可消费端点**（见 §3.5 说明）。
4. **`V5` 的两处文档笔误**（spec §1 把公共库端点写成 §5.7、V5 头部注释路径多 `draft`）属文档侧，我不改 `docs/`。

---

## 6. 给下一轮的话

- 若要验证公共库召回效果，最省事的做法是给我一个 `POST /api/public/questions/search`（或复用 `similar`）的契约条目，我按契约实现；否则数据只能查库看。
- 起服务与验证的命令：`taskkill /PID <pid> /F` 先停旧实例 → `.\mvnw.cmd -B -DskipTests package` → `java -jar target\glean.jar --spring.profiles.active=local`（后台 job 方式，日志重定向到 `demo/.tmp/app-*.log`）。
