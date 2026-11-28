# agent-todos-005 — 第五轮待办（针对 `agent-todos-004.md` 的追加与更正）

> 版本：v1.0（2026-11-21）｜依赖契约：**api-spec v1.9**
> 本文只做三件事：① 记录契约 v1.9 的四条澄清；② 指出当前**最大的未落地项**（公共库 V5 从未执行）；③ 把下一批活分给人。
> **本文只增不改**：`agent-todos-004.md` 原文继续有效，冲突处一律以本文为准。

---

## 0. 本轮核实结论（三份交付，逐条比对）

| 来源 | 结论 |
|---|---|
| `backend-todos-004-impl-001.md` | A26/A27/A28 **全部完成**（纠错 3 + 追问链 5 + 可观测 3 = 11 端点），`test` 23/23、`smoke-m1` 85/85、`edge` 27/27。**契约 55 端点现已全部有实现** |
| `frontend-todos-004-impl-001.md` | B23 **完成**（并修掉一个我们都漏掉的真缺陷：页头「手动框选」永远挂到首题，导致用户无法补新题）；B26 首刀完成（`MarkdownView` chunk 1347.79 kB → **418.21 kB**）；B24/B25 当时阻塞，**B25 的阻塞已随 A26 解除**；B27 未做（可选） |
| `docs/public-library/`（README + verify + 2 CSV + tools） | B1 批次成品：**32 知识点（3 章 / 9 节 / 20 点）+ 40 题 + 11 条 PREREQ + 36 出处**，自检 9/9 PASS，24 个答案数值独立复算全部相符。**但 `verifiedBy` 40/40 全是 `pending`** |

**判定**：这一轮两端交的都是真活，且各自都主动报了自己发现的问题（后端报 4002/4006 是我写错；前端自己纠正了 B21 的误判）。**当前没有任何"实现了但用户会撞到 404"的坏路径**——上一轮的 A26 缺口已闭环。

---

## 1. 契约 v1.9 的四条变更（已落盘）

| # | 变更 | 起因 |
|---|---|---|
| 1 | §3.9 新增 `knowledge_point_edge` **方向语义**：`PREREQ` 的 `from_id` = 前置、`to_id` = 后继；`prereqIds` 由 `to_id = 本点` 反查；`RELATED` 无向 | 公共库按此方向写入 11 条边（`verify.md` D5），但契约原文只列字段未定义方向 → 后端写树、前端展示都可能读反 |
| 2 | §5.2 `skip` 特有错误补 `GLEAN-3002`（题目已 `done`，终态不可跳过，需先 `retry`） | 后端已实现该分支，契约只写了 2006/3003 |
| 3 | §5.3 明确「指代不明**不返回错误包**，改发 `need_clarify` + 正常 `done`」；`GLEAN-3004` 降为**语义占位**，并把 `GLEAN-3003` 补进特有错误 | 后端实测：澄清分支 0 帧 `delta`、HTTP 200、消息 `status='clarify'` → `3004` 从不下发，契约原写法会让前端死等错误码 |
| 4 | §10 changelog 追加 v1.9 行；两份手册「依赖契约版本」行同步 | 版本纪律 |

---

## 2. 当前最大的未落地项：**V5 从未在真实数据库上跑过**

`docs/public-library/` 那一侧的交付物是完整的，但它在报告里明确写了：

- `V5__seed_public.sql`（`demo/src/main/resources/db/migration/`，57 KB / 302 行）**从未执行**——那边没有 psql、docker daemon 不可达；
- 未跑 flyway 校验、未接口联调；
- `public_question.embedding` 全空。

**后果**：现在打开前端「公共库」页签，看到的是那 2 行手插的测试数据（`parentId` 全 null、`publicQuestionCount` 全 0），不是真的 32 点 / 40 题。**前端的 B21/B24 也因此没法真正验收**。

这件事必须在**后端对话**里做（它拥有 `demo/` 与 flyway），不是文档侧能解决的。

---

## 3. 后端下一批（A31–A33）

### A31 执行 V5 并验证入库结果（**最高优先，阻塞前端两个待办**）

1. 启动：`docker compose up -d db` → `java -jar target\glean.jar --spring.profiles.active=local`（flyway 自动应用 V5；若已在跑需先停，见 `m2-real-upstream-backend.md` §7 的 jar 占用坑）。
2. 验证 SQL（三条都要给数字，不要只说"成功"）：

```sql
select count(*) from knowledge_point;                    -- 期望 32
select level, count(*) from knowledge_point group by level order by level;  -- 期望 1:3 / 2:9 / 3:20
select count(*) from public_question;                    -- 期望 40
select count(*) from knowledge_point_edge where relation='PREREQ';          -- 期望 11
select count(*) from public_question where knowledge_point_id is null;      -- 期望 0
select count(*) from public_question pq join knowledge_point kp on kp.id=pq.knowledge_point_id
  where kp.level <> 3;                                   -- 期望 0
select count(*) from public_question where embedding is null; -- 期望 40（回填前）
```

3. 接口侧验证：`GET /api/public/knowledge-points?page=1&size=100` → `total=32`；`GET /api/public/knowledge-points/{level3Id}` → `publicQuestionCount>0` 且 `prereqIds` 非空（**这条同时验证 v1.9 的方向语义有没有读反**）；`GET /api/public/questions/{id}` → 三个答案字段齐全。
4. **重复执行一次启动**（V5 幂等性实测）：第二次启动不应重复插入，count 保持不变。这是 `verify.md` 的 ⑦ 项在真实库上的唯一证明。

### A32 公共题向量回填

`public_question.embedding` 建表时是 `vector(1024)` 且 V4 才建 HNSW 索引。**先确认 `EmbeddingBackfillTask`（A21）是否覆盖公共表**——若只扫 `sediment`，需要补一条 `EMBED_BACKFILL` 分支覆盖 `public_question`，否则「相似题召回」对公共库永远为空，PRD §3.4 的降级路径会一直生效。

### A33 价目校准（A25/A30 合并，仍阻塞）

等百炼账单出来再填。**在填之前不要动 `cost.warn-threshold-cny-per-user-day=100.00`**（免费额度期它是唯一护栏）。

---

## 4. 前端下一批（B28–B30）

| 编号 | 事项 | 依赖 |
|---|---|---|
| **B28** | 重跑 retry/skip（B25 解阻）：`POST /api/questions/{id}/retry` 返回 `{questionId, solveState:"running", sessionId}` → **必须用返回的新 `sessionId`**，不要复用旧会话 id；对 `done` 题点跳过应得 `GLEAN-3002`，提示「该题已解答，如需重做请先重试」 | A26 已落，现在就能验 |
| **B29** | 公共库页签真实数据验收（B21 的补完）：V5 入库后 `parentId` 才有值 → 客户端组树才有层级；对 `verifiedBy !== 'verified'` 的题加「待复核」灰色小标（口径 20，已定） | A31 |
| **B30** | 待定区/个人库/卡片/复习的真实数据走查（B24 解阻）：用真上游跑一页 → 确认闸门 → 看列表、卡片引用、复习到期 | A31 + 真上游 |

`meta/enums` 的 `labels` 实测只有 `subject`/`mastery`/`sedimentStatus`，**没有 `gateRule`**——前端已回退本地映射，这就够了，不建议为此改后端（写死映射不影响契约一致性）。

---

## 5. C 段口径（16–20，冻结）

16. **`GLEAN-3004` 永远不会出现**。指代不明一律表现为 `need_clarify` 事件 + 正常 `done`。前端若写了 `if (code === 'GLEAN-3004')` 分支，那是死代码。
17. **`retry` 一定新建会话**。旧会话与其消息保留（可回看），题目回到 `running`。前端持有旧 `sessionId` 继续发追问会打到"上一轮"的会话上。
18. **`skip` 对 `done` 题返回 `GLEAN-3002`**，对 `running` 题返回 `GLEAN-3003`。两者都不是"失败"，是状态不允许，不要弹红色错误框。
19. **公共库无 tree 端点**（v1.8 已定）。取全量（`size≤100`）后客户端按 `parentId` 组树；若返回空列表，UI 显示「公共库暂无内容」空态，**不得报错**（新用户库天然是"零沉淀"，PRD §2.3）。
20. **公共题复核状态已定（2026-11-21 用户裁决）：先入库、`verifiedBy` 保持 `pending`、逐条后签**。前端在公共题详情里对 `verifiedBy !== 'verified'` 的题显示「待复核」小标（灰色，不阻断阅读、不阻断引用）；用户签字改状态属内容侧动作，不需要新端点（公共表只读，改状态走 SQL 或内容侧脚本）。

---

## 6. 我自己的两处笔误（记录，不影响两端实现）

1. `docs/public-library-spec.md` §1 把公共库端点写成 **§5.7**，契约里实际是 **§5.8**（那份 spec 的内容没错，只是章节号引错）。
2. `V5__seed_public.sql` 头部注释写的生成源路径是 `docs/public-library/draft/tools/build.mjs`，实际是 `docs/public-library/tools/`（路径多了一层 `draft`）。**不影响执行**，但如果将来要重跑生成脚本，按注释里的路径会找不到文件。

---

## 7. 风险

| 风险 | 影响 | 处置 |
|---|---|---|
| V5 在真库上因编码/事务问题失败 | flyway 迁移中断，启动失败 | 先 `flyway repair` 或手工回滚事务；V5 全文成对事务、无 DELETE/DROP（verify ⑥ 已查） |
| 32 点/40 题对真实自学者偏少 | 公共骨架参照价值低，PRD §7.3 T1 未达标 | 属内容问题，不是工程问题；按 B2/B3 批次继续补（spec §6） |
| 40 题全 `pending` 就上线 | 错误题解会污染个人沉淀的相似题召回 | **已定（口径 20）**：先入库 + UI 标「待复核」+ 逐条后签 |
| `public_question.embedding` 未回填 | 相似题召回恒空，降级到题型级方法模板 | A32 |

---

## 8. 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-11-21 | 首版：核实三份交付、契约 v1.9 四条、指出 V5 未落地、A31–A33 / B28–B30、口径 16–20（20 = 用户裁决：先入库保持 pending + UI 标「待复核」） |
