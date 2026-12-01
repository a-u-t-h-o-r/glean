# Glean 待办清单 006（第五轮交付核实后）

> 版本：**v1.0**（2026-11-22）
> 依赖契约：**api-spec v1.10**（2026-11-22）
> 本文针对：`docs/agent-todos-005.md` 的 A/B/C 三段。**新编号从这里续**（A34+ / B31+ / 口径 21+），旧文档原文不改，冲突以本文为准。
> 依据：`docs/backend-todos-005-impl-001.md`、`docs/frontend-todos-005-impl-001.md`、`docs/frontend-todos-005-impl-002.md`，以及我对其代码与数据库的实测。

---

## 0. 一句话总账

| 段 | 上一轮派发 | 实际状态 |
|---|---|---|
| 后端 A31–A33 | 3 项 | A31 **完成**（V5 已入库，32/40/11）、A32 **完成但改道**（独立定时任务）、A33 **未做**（价目，改名 A36） |
| 前端 B28–B30 | 3 项 | B28/B29 **完成**、B30 **完成**（12/12 走查 PASS） |
| 契约 | v1.9 | 已升 **v1.10**（本轮 5 处） |
| 新发现 | — | **1 个 P0 实现缺陷**（知识点挂载匹配，见 §1.1）＋ 1 个待立契约的缺口（§1.2） |

**唯一必须立刻修的是 A34。** 它不是"没做完"，而是做完了但匹配策略与数据形态不匹配——所以任何走查都看不出报错，只表现为"个人库全是陌生、我的沉淀恒为空"。

---

## 1. 本轮核实发现（代码级，非转述）

### 1.1 A34（P0）知识点挂载：只精确匹配 `name`，完全没用 `aliases`

`demo/src/main/java/com/glean/service/SedimentPipeline.java:309-328`：

```java
KnowledgePoint point = knowledgePointMapper.selectOne(
    Wrappers.<KnowledgePoint>lambdaQuery()
        .eq(KnowledgePoint::getName, name.trim())
        .eq(subject != null, KnowledgePoint::getSubject, subject)
        .eq(KnowledgePoint::getIsActive, true)
        .last("limit 1"));
```

问题：V5 里 level-3 的 `name` 是**复合长名**，短名只存在于 `aliases`（列定义 `demo/src/main/resources/db/migration/V3__sediment_library.sql:27` `aliases jsonb`）：

| code | `name`（复合长名） | `aliases`（模型更可能输出的短名） |
|---|---|---|
| `MATH.CALC.DIFF.CHAIN` | 复合与隐函数求导 | 复合函数求导 / 链式法则 / 隐函数求导 / chain rule |
| `MATH.CALC.DIFF.MEAN` | 中值定理与极值判定 | 中值定理 / 拉格朗日中值定理 / 极值判定 / 罗尔定理 |
| `MATH.CALC.LIMIT.ONEX` | 幂指型极限 1^∞ | 1的无穷次方 / 幂指函数极限 / 取对数求极限 / 重要极限 |

P4（沉淀抽取）输出的 `knowledgePointNames` 是**短名**，几乎不可能字面等于长名 → 匹配率≈0 → `sediment.knowledge_point_ids` 恒 `null`。

连锁后果（前端 `frontend-todos-005-impl-002.md` §3.2 观测到的现象全部由它解释）：

- `GET /api/library/tree` 所有节点 `sedimentCount=0`、`mastery=null` → 整棵树显示"陌生"
- 掌握度永不累计（`mastery` 表无写入）
- 复习清单不挂知识点，`GET /api/reviews/due` 的项无法按知识点聚合
- 卡片聚合失据（`knowledgePointId` 为 `null`）

**判定：这不是 A20 没完成，而是匹配策略（精确名）与数据形态（复合名 + aliases）不匹配。改匹配，不改数据。**

### 1.2 A35（M3 再做）公共题向量没有消费端点

A32 已把 40 道公共题向量补齐（`null` 40→0，近邻抽查 id=1 → 34:0.7873 / 23:0.7564 / 15:0.7161），但后端自述且我已确认：**没有任何端点读 `public_question.embedding`**（`GET /api/sediments/{id}/similar` 只查本人沉淀）。要让"相似公共题"对用户可见，需要**新增契约端点**（属 M3 的公共题召回能力），本轮不做，不派发。

### 1.3 三处文档级勘误（不影响代码，别再引用错）

| # | 位置 | 错在哪 | 正确口径 |
|---|---|---|---|
| 1 | `backend-todos-005-impl-001.md` §2.1 | 写「32 = 30 种子 + 2 残留清空后的净数，与 verify.md 的 30 点口径一致」 | **不存在"30 点口径"**。`docs/public-library/knowledge_points.csv` 恰 32 行（level 3/9/20），README:11 与 verify.md:36/:54 也都写 32。真相：种子 32 行无误，另有 2 条早期手工数据（`MATH.LIMIT`、`MATH.LIMIT.LHOSPITAL`）被删 |
| 2 | `frontend-todos-005-impl-002.md` 头部 | 写「契约：api-spec v1.8」 | 当时已是 v1.9；本文交付后是 v1.10 |
| 3 | `docs/public-library/` 内 `V5` 头部注释 | 生成来源写 `docs/public-library/draft/tools/build.mjs` | 实际是 `docs/public-library/tools/`；且 V5 真身在 `demo/src/main/resources/db/migration/V5__seed_public.sql`（不在 docs 下） |

---

## 2. 契约 v1.10 变更（已完成，前端/后端照此对齐）

| # | 位置 | 变更 |
|---|---|---|
| 1 | 头部 | 版本行 → `v1.10（2026-11-22）` |
| 2 | §5.5 `GET /api/sediments` | 新增说明：列表摘要**不含 `version`**（也不含 `gateReport`）；`PATCH`/`confirm` 前必须 `GET /api/sediments/{id}` 取 `version` |
| 3 | §5.5 `confirm` | 新增：`version` **必须**取自详情；猜测值稳定得 `GLEAN-9003`，`details.version` 是服务端当前版本 |
| 4 | §10 | 追加 v1.10 changelog 行 |
| 5 | B/C 两份手册 | 「依赖契约版本」行 → `v1.10` |

`docs/backend-guide.md:3`、`docs/frontend-guide.md:3` 已同步。

---

## 3. 后端下一批（A34–A36）

### A34（P0，立刻做）挂载匹配改为 `name` 或 `aliases` 命中

**要改的只有一处**：`SedimentPipeline.matchKnowledgePoints`（`demo/src/main/java/com/glean/service/SedimentPipeline.java:309-328`）。

判据（三条同时满足才算"改完"）：

1. 匹配条件从「`name` 精确等于」扩为「`name` 精确等于 **或** `aliases` 数组里有元素精确等于」；
2. 归一化：`trim` + 全角/半角与大小写统一（`LOWER()`），不做模糊/包含匹配（避免把"极限"挂到全部极限点）；
3. 有效点判定沿用 `is_active = true`（**不要写 `deleted_at`**，`knowledge_point` 没有该列）。

参考 SQL（`@Select` 原生，别用 Wrapper 拼 jsonb）：

```sql
SELECT id FROM knowledge_point
WHERE is_active = true
  AND (subject = #{subject} OR #{subject} IS NULL)
  AND (
        lower(name) = lower(#{term})
     OR EXISTS (
          SELECT 1 FROM jsonb_array_elements_text(aliases) AS a
          WHERE lower(a) = lower(#{term})
        )
      )
LIMIT 1
```

**另加一条可观测**（否则下次还是看不见）：每次 P4 抽取后，若 `knowledgePointNames` 非空而命中数 / 总数 < 0.5，打一行 `WARN`：`kp match rate low: questionId=..., asked=[...], matched=[...]`。这行日志是本条的验收证据。

**回归**：用真实 P4 输出（短名）跑一遍，要求新抽取的沉淀 `knowledge_point_ids` 非空；随后 `GET /api/library/tree` 对应节点 `sedimentCount > 0`、`mastery` 不再全 `null`。**历史沉淀**的 `knowledge_point_ids` 是否回填，由你说一句（代价：一次批量重算，几十行数据，可放在 A34 同批做完）。

### A35（不做，仅登记）公共题召回端点

现无端点消费 `public_question.embedding`。若要"相似公共题"，须先由我新增契约（`GET /api/public/questions/similar?sedimentId=` 之类），属 **M3**。本轮**不派发**。

### A36（原 A33，等账单）价目表校准

`demo/src/main/resources/application.yml:86-92` 仍是 DeepSeek 官方价（`deepseek-in 2.00 / out 8.00`）+ 旧视觉价（`vision-in 3.00 / out 9.00`），与实际（百炼计费）偏离。免费额度期内 `cost_cny` 只作参考，**等免费额度用尽、拿到百炼账单后再一次校准**。不阻塞任何功能。

---

## 4. 前端下一批（B31–B33）

### B31 沉淀详情页 + 确认/修正入口（最该做的一个）

`web/src/views/PendingView.vue` 等 11 个 view 仍是 0KB 占位。B31 要做的：

- 路由进入后**先 `GET /api/sediments/{id}` 取 `version` 与 `gateReport`**，再允许 `PATCH` / `confirm`（口径 21）；
- 展示 `gateReport` 4 条规则的结果，任一条 `fail` 且用户没修正时，`确认` 按钮禁用并说明原因（`GLEAN-4007`）；
- 改 `errorCauseMd` 保存后，`errorCauseSource` 应显示为「我的错因」（后端强制 `USER_EDIT`），刷新不回退。

### B32 draft 态样本走查

`frontend-todos-005-impl-002.md` §3.1 已确认「待定区为空是正确行为」（状态机 `draft ──gate pass──> pending ──confirm──> confirmed`，`└─ gate fail ──> draft`），但**没有 draft 样本可走查**。需要一条能稳定产出 `draft` 的路径（例如置信度低的题），把待定区页面走一遍。

### B33 待复核灰标的反向用例

`isUnverified()` 目前只有 `verifiedBy=pending` 的正向样本（40/40 全是 pending）。缺一个 `verified` 样本证明灰标**会消失**。数据侧补 1 条 `verified` 的公共题即可，不需要改代码。

---

## 5. C 段口径（新增 21–25，前端/后端都按这个判）

| # | 口径 |
|---|---|
| 21 | **列表摘要不含 `version`**。任何 `PATCH`/`confirm` 前必须 `GET /api/sediments/{id}` 取 `version`；`version` 猜 0/1 → 稳定 `GLEAN-9003`（`details.version` 是服务端当前值，可直接用于重试）。 |
| 22 | **`knowledge_point` 的有效性判据是 `is_active = true`**，该表没有 `deleted_at`。个人库、挂载、复习一律用 `is_active`。 |
| 23 | **知识点名称匹配必须同时看 `name` 与 `aliases`**。`name` 是复合长名（给人看），`aliases` 才是口语短名（给模型对齐）。只匹配 `name` 会导致"看起来全空、其实没报错"。 |
| 24 | **公共题向量暂不外露**。`public_question.embedding` 已填但无端点消费，前端不得自行假设存在"相似公共题"能力。 |
| 25 | **`skip` 的 3002 是软错误**：用 `ElMessage.warning`（浅黄）。4007（闸门未过）、6001（引用已下架）同理不弹红。 |

---

## 6. 风险

| 风险 | 影响 | 处置 |
|---|---|---|
| A34 只改匹配、不回填历史 | 老沉淀仍显示"未挂载"，易被误判成没修好 | 验收时明确区分「新抽取的非空」与「历史可回填」；回填由你一句话决定 |
| 别名表若写得太宽（如"极限"） | 一条沉淀挂到一堆点上，库树噪声大 | 只做等值匹配，不做包含匹配 |
| 公共题库 40 题全 `pending` | 前端一直显示待复核灰标 | 保持现状（口径 20），签字权在你 |
| `similar` 无公共题来源 | 用户看不到"公共库里的相似题" | 记在 A35，M3 再开契约 |

---

## 7. 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-11-22 | 首版：第五轮三份交付核实结论、P0 挂载缺陷（A34）、公共题召回缺口（A35）、价目（A36）、前端 B31–B33、口径 21–25、三处勘误 |
