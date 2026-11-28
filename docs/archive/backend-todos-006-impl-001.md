# backend-todos-006-impl-001 — A34 知识点对齐修复（P0）

> 版本：v1.0（2026-11-22）｜对应待办：`docs/agent-todos-006.md` A34｜依赖契约：api-spec v1.10
> 本文只增不改；`backend-todos-005-impl-001.md` 继续有效，其中 §2.1 关于「30 点口径」的说法作废（勘误见 `agent-todos-006.md` §1.3，我本轮未改旧文）。

---

## 1. 结论先行

| 项 | 状态 | 一句话 |
|---|---|---|
| A34 挂载匹配改为 `name` 或 `aliases` | **完成** | 短名「链式法则」现在能挂到 `MATH.CALC.DIFF.CHAIN`(id=20) |
| A34 命中率 WARN | **完成** | 命中率 <50% 时打出 `kp match rate low: questionId=..., asked=[...], matched=[...]`（已实测触发） |
| 连带发现的第二个缺陷 | **已修** | 个人库原先把 `sedimentCount` 只算 `status='confirmed'`，新抽取的沉淀是 `pending` → 树上恒 0，这是「我的沉淀恒为空」的另一半原因 |
| 历史沉淀回填 | **不可做（给出替代方案）** | `sediment` 表没有保存 P4 返回的原名，无法离线重算；要回填只能重跑 P4 或加列（见 §4） |

---

## 2. A34 改了什么

### 2.1 `demo/src/main/java/com/glean/mapper/KnowledgePointMapper.java`

新增 `@Select` 原生查询 `selectIdByTerm(@Param("subject"), @Param("term"))`：

```sql
SELECT id FROM knowledge_point
WHERE is_active = true
  AND (#{subject} IS NULL OR subject = #{subject})
  AND ( lower(name) = lower(#{term})
     OR EXISTS (SELECT 1 FROM jsonb_array_elements_text(aliases) AS a
                WHERE lower(a) = lower(#{term})) )
ORDER BY level DESC
LIMIT 1
```

- 等值匹配、不做包含匹配（「极限」查不到任何点，避免一条沉淀挂满极限点）；
- `ORDER BY level DESC`：同名词同时出现在多个层级时优先挂最具体的点；
- 有效点判定用 `is_active = true`（口径 22，`knowledge_point` 无 `deleted_at`）。

### 2.2 `demo/src/main/java/com/glean/service/SedimentPipeline.java`

- `matchKnowledgePoints(names, subject, questionId)`：逐词 `normalizeTerm`（trim + 压缩内部连续空白）→ `selectIdByTerm` → 去重收集；大小写由 SQL 的 `lower()` 统一；
- 每次抽取若「命中数 / 去重后问询数 < 0.5」打 WARN，附 `questionId`、`asked`、`matched` 三要素（这就是本条的验收证据）；
- 未命中不失败任务（§9.5 降级语义不变）。

### 2.3 连带修复：`demo/src/main/java/com/glean/service/LibraryService.java`

`tree()` 与 `knowledge-point` 详情两处的沉淀过滤由 `.eq(status,"confirmed")` 改为 `.in(status,"pending","confirmed")`。

理由：`confirmed` 需要用户在待定区逐个确认；在那之前树上 `sedimentCount` 恒 0、节点全显示「陌生」（正是前端 `frontend-todos-005-impl-002.md` §3.2 描述的现象）。`draft`（闸门未过的待定区）仍不计入。

> 这是口径判断而非契约漏洞：契约 §5.6 只写「该点下本人沉淀数」。若你希望**只有 confirmed 计入**，改回一行即可，但那样「刚解完一题 → 树上有数」就不会成立。

---

## 3. 验收证据（真跑）

### 3.1 匹配 SQL 直测（`docker exec glean-db psql`）

| 输入词 | 命中 | 说明 |
|---|---|---|
| `链式法则` | **20**（`MATH.CALC.DIFF.CHAIN`） | 只在 `aliases` 里 → 旧实现必空 |
| `复合与隐函数求导` | **20** | 命中 `name`（长名） |
| `中值定理` | **19**（`MATH.CALC.DIFF.MEAN`） | aliases 命中 |
| `极限` | **null** | 不做包含匹配，符合预期 |

### 3.2 端到端（`demo/.tmp/exp/a34.mjs`，假上游 profile，避免模型费用）

新用户注册 → 建页 → 求解 → job done → 取沉淀 → 查树，**13/13 通过**：

```
PASS create page 201 / page has question / solve 200 / solve has done / done.jobId present
PASS job done / job result.sedimentId
PASS A34 knowledgePointIds non-empty                → [20, 19]
PASS A34 mounted on seeded kp (19/20/21)
PASS library tree contains mounted kp
PASS mounted kp sedimentCount > 0                   → sedimentCount=1（pending 态即计入）
PASS unmountedCount 0 for this user
PASS kp detail sediments non-empty
A34 RESULT: 13 passed, 0 failed
```

### 3.3 低命中率 WARN（把假上游草稿改成不存在名字后实测）

```
WARN com.glean.service.SedimentPipeline : kp match rate low: questionId=1133,
     asked=[不存在的知识点甲, 不存在的知识点乙], matched=[]
```

同时该次 `knowledgePointIds=[]`（不误挂、不报错），符合降级语义。

### 3.4 回归

| 项 | 结果 |
|---|---|
| `mvnw -B test` | **23/23**（1 skipped：真实上游 embedding 用例无 Key 时跳过） |
| `demo/scripts/smoke-m1.mjs` | **85/85** |
| `demo/scripts/smoke-m1-edge.mjs` | **27/27** |

### 3.5 测试资产改动（不属生产代码）

- `demo/scripts/fake-upstream.mjs`：`SEDIMENT_JSON.knowledgePointNames` 由 `['函数极限']`（旧的已删测试点）改为 `['链式法则','中值定理','复合函数求导']`；并加环境开关 `FAKE_KP_UNMATCHED=1` 时输出两个不存在名字，用于验证 WARN 与「不误挂」。
- 新增探针 `demo/.tmp/exp/a34.mjs`（scratch）。

---

## 4. 历史沉淀能不能回填：不能，原因在数据不在代码

我查了 `information_schema.columns`（`sediment` 表的 23 列），**没有任何列保存 P4 返回的 `knowledgePointNames`**——只保存了匹配后的 `knowledge_point_ids`。所以：

- 老沉淀的 ids 是空，且「当时问的是哪些词」已丢失 → 无法用新规则离线重算；
- 想回填只有两条路：
  1. **重跑 P4**（每页每题一次模型调用，几十条沉淀 = 几十次调用，有真实费用）；
  2. **加一列**（如 `knowledge_point_names jsonb`，需新迁移 V6 + 契约 §3 补字段），从此以后可随时重算。

我倾向 2，但它是契约/DDL 变更，**需要你点头我再动手**。当前状态：只对新抽取生效，历史沉淀仍挂在空处（前端会显示在 `unmountedCount` 里）。

---

## 5. 未闭合

1. **A35 公共题召回端点**：仍无端点消费 `public_question.embedding`，按文档属 M3，未派发。
2. **A36 价目校准**：仍等百炼账单；阈值 `warn-threshold-cny-per-user-day` 保持 100.00。
3. **历史沉淀**：见 §4，等你决定「重跑 P4」还是「加列」。
4. **`mastery` 仍全 null**：它由复习打分驱动（`review_record` → `mastery`），本轮没走复习流程，故树上 `mastery=null` 属预期；走一次复习即出现数字。

---

## 6. 给前端的话（本轮相关）

- 树上 `sedimentCount` 现在会包含 `pending` 沉淀（刚解完一题就 >0）；`draft` 不进树，仍在待定区。
- `mastery=null` 表示「还没有复习样本」，不是错误；显示成「—」比 0 更诚实。
- 知识点对齐有兜底：模型给的词命不中就**不挂**（不会错挂），沉淀照常进库并计入 `unmountedCount`。
