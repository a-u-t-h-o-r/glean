# 公共库复核流程（review workflow）

> 版本：**v1.1**（2026-11-22）
> 定位：**流程与判据**文档。谁出包、谁勾、谁回写、怎么验收，全在这里定死。
> 依赖：`docs/public-library/knowledge_points.csv`、`docs/public-library/public_questions.csv`（**CSV 是权威源**）、`demo/src/main/resources/db/migration/V5__seed_public.sql`。

---

## 0. 一句话

**复核包由公共库维护者生成，不由我生成。** 我负责的只有四件：判据、包格式、验收、以及回写后用 SQL 的正确性。

你上一条判断是对的。我给的理由不是客气话，是三条硬的：

1. **数据在它手上**：`tools/*.mjs` 就是它写的，从 CSV 生成包是它的既有能力；我再去读 40 KB CSV 等于重做一遍它的工作。
2. **上下文在它手上**：每条 `provenance` 是教材条目还是网上整理、`url/page/year` 哪些是 null、24 道题它自己独立复算过——这些细节它不用重新考据。
3. **我不能既出包又验收**：同一个人生成、同一个人核对，等于没有检验。我站到验收位才有意义。

---

## 1. 分工

| 角色 | 做什么 | 不做什么 |
|---|---|---|
| **公共库维护者**（另一对话） | 从 CSV 生成复核包；按你的勾选回写 CSV 的 `verifiedBy` / `is_active`；生成增量 SQL；附一份回写自检 | 不判断“该不该通过”（那是你）；不改题干/答案 |
| **你** | 逐条勾三档；签字 | 不做工程、不改库 |
| **我** | 定判据与包格式、验收产出、抽查一致性、把回写 SQL 定位到正确字段（`provenance.verifiedBy` / `is_active`） | 不生成包、不代判对错 |
| **后端** | 执行增量 SQL（一次性，非迁移）并回报影响行数 | 不让它自己决定改哪些行 |

---

## 2. 三档判据（勾选时只看这两件事）

| 档 | 判据 | 处置 |
|---|---|---|
| **☑ 通过** | ①答案正确 ②出处撑得住（有可核的 `url` 或教材「书名+页」） | `provenance.verifiedBy` → `"verified"` |
| **△ 存疑** | 答案对，但出处撑不住（如 `url=null` 且 `page=null`） | **保持 `pending`**，并把原因写进包的备注列；不标 verified |
| **✗ 不通过** | 答案错 / 与知识点不匹配 | **`public_question.is_active = false`**（下架，不进召回、不在详情计数里），原因写进备注；**不删行** |

三条纪律：

1. **数值不用重算**——24 道已独立复算过（见 `docs/public-library/verify.md`）。你判断的是“能不能拿它当标杆”和“出处敢不敢署名”。
2. **不在本轮改内容**。发现答案要改，记进备注，走下一批 B2 重做该题；本轮只允许改 `verifiedBy` 与 `is_active` 两个字段。
3. **不做批量乐观通过**。“反正看着差不多”一律记存疑——`pending` 是诚实的默认值，`verified` 是你的署名。

`public_question.is_active boolean NOT NULL DEFAULT true` 确实存在（`demo/src/main/resources/db/migration/V3__sediment_library.sql:40`），并且召回索引已经是 `WHERE is_active`（`:42`），所以下架是即时生效的。

---

## 3. 复核包格式（维护者照此生成）

单文件 `docs/public-library/review-packet.md`，每题一个块，按 `knowledge_point.code` 分组、组内按 `stem_md` 顺序：

```
### Q-07 ｜ MATH.CALC.DIFF.CHAIN ｜ 复合与隐函数求导
- 题干：<stem_md 原文，公式保留 $...$>
- 答案：<answer>
- 出处：<provenance.source>｜页 <page 或 —>｜年 <year 或 —>｜<url 或 无>
- 勾选：☐ 通过　☐ 存疑　☐ 不通过
- 备注：____（存疑/不通过必填一句）
```

包首部必须有：总题数、按出处类型分类的计数（教材 / 网上 / 无出处）、以及「本轮只需勾 40 行，预计 20–30 分钟」。

---

## 4. 回写规则（维护者执行）

1. **先改 CSV**（权威源），再生成 SQL——不允许只改库。
2. 增量 SQL 只做两件事，且逐行带 `WHERE id = ...`（不用 `UPDATE ... WHERE code LIKE`，避免误伤）：
   ```sql
   UPDATE public_question
      SET provenance = jsonb_set(provenance, '{verifiedBy}', '"verified"'),
          updated_at = now()
    WHERE id = 12 AND is_active;          -- 通过

   UPDATE public_question
      SET is_active = false, updated_at = now()
    WHERE id = 37 AND is_active;          -- 不通过（下架）
   ```
3. **不用 Flyway 迁移**（这是数据修正，不是结构变更；V5 幂等逻辑不受影响）。
4. 回写后附自检：`SELECT count(*) FROM public_question WHERE provenance->>'verifiedBy' = 'verified'` 必须等于你勾“通过”的条数；`is_active = false` 条数等于勾“不通过”的条数。

---

## 5. 验收（我这边核，四条）

1. 包内 40 条与 `public_questions.csv` 逐条对应，**题号、知识点、答案、出处零漂移**（抽查 5 条）。
2. 包的勾选结果与回写后的 CSV、SQL 三者一致（同一条不能“包上通过、SQL 里没有”）。
3. 执行后 `verified` 计数 = 通过数，`is_active=false` 计数 = 不通过数，其余仍是 `pending`。
4. 前端 `KnowledgePointView` 上：通过的题**不再显示待复核灰标**（这就是 B33 反向用例的自然验收，不需要再造样本）。

第 4 条顺带解决 B33：**一旦有第一条 verified，B33 就从“缺样本阻塞”变成“已有样本、走一遍即验收”。**

---

## 6. 给公共库维护者的开场提示（可直接粘贴）

> 你是 Glean 公共库维护者。请先读 `docs/public-library-review-workflow.md`（本文）与 `docs/public-library/README.md`、`verify.md`，再动笔。
>
> 任务：从 `docs/public-library/public_questions.csv` 生成 `docs/public-library/review-packet.md`，严格按本文 §3 的块格式与排序，每组带上该知识点的 `code` 与 `name`；包首部给出总题数与「教材 / 网上 / 无出处」三类计数。
>
> 边界（违反即返工）：
> - 只读 CSV，**不改任何题干、答案、出处**；
> - 不替我判断哪条该通过，**不加建议、不加预勾**；
> - 不写 SQL、不动数据库（等勾选完成后再按 §4 回写）；
> - 公式原样保留 `$...$` 与 `$$...$$`，不做「美化」；
> - 40 条一条不能少、不能合并，题号顺序与 CSV 一致。
>
> 交付即止：给出包路径、题数、三类出处计数，以及你觉得「最可能需要被标存疑」的 3 条（只列题号与一句理由，不作结论）。

---

## 7. 事后抽查（v1.1 —— 本节取代 §1–§6 的「逐条勾选」流程）

所有者 2026-11-22 裁定：**不做入库前逐条复核**，改为「默认采信 + 事后抽查」。§1–§6 保留作历史方案，不再执行。

### 7.1 为什么可以这样

40 道题**已经在库里**、已经在被检索与引用——不存在「执行入库」这一步。`verifiedBy=pending` 只影响知识点页的一个灰标，不挡任何功能。逐条勾选的成本（读 40 道题）远高于它挡住的损失（一道错题且被发现）。

### 7.2 三态语义（契约 v1.11 §3.10）

| 值 | 含义 | 由谁产生 |
|---|---|---|
| `pending` | 从未复核、也没被采信（**新题入库的初始态**） | 入库脚本 |
| `assumed` | **未复核，默认采信**——不声称正确，只是不阻塞使用 | 所有者一次批量裁定 |
| `verified` | 已人工核对 | 只有所有者签字产生 |

关键纪律：`assumed` **不是** `verified`，前端灰标必须区分这两者；发现错题时**下架**（`is_active=false`）而**不改** `verifiedBy`，保留它当初被采信的事实。

### 7.3 一次性回写（当前 40 条）

维护者侧（回写权威源 CSV，`provenance` 列内的 `verifiedBy` 全部 `pending` → `assumed`），并产一份增量 SQL：

```sql
-- docs/public-library/incremental-003-assumed.sql
-- 依据：public-library-review-workflow.md §7.2 / api-spec v1.11 §3.10
BEGIN;
UPDATE public_question
   SET provenance = jsonb_set(provenance, '{verifiedBy}', '"assumed"'::jsonb, true),
       updated_at = now()
 WHERE is_active = true
   AND provenance->>'verifiedBy' = 'pending';
-- 期望：UPDATE 40
COMMIT;
```

后端执行后回报：`UPDATE n` 行数、`SELECT provenance->>'verifiedBy', count(*) FROM public_question GROUP BY 1` 应得 `assumed=40`、另跑一次 `GET /api/public/questions/{id}` 确认下发的是 `assumed`。

### 7.4 事后抽查（发现问题才动手）

- **入口**：任何人在使用中觉得某题答案可疑 → 记到 `docs/public-library/issues.md`（一行一条：`题号 | 知识点 code | 现象 | 记录人 | 日期`）。**不需要举证、不需要复核格式**，随手记即可。
- **处置**：所有者看到 issue 后三选一 —— ① 确认有错 → 下架 `is_active=false`（不删行）；② 核对无误 → 该题 `verifiedBy='verified'`；③ 暂时不管 → 保持 `assumed`，issue 留在文件里。
- **触发阈值**：某个知识点累计 ≥2 条 issue，或同一题 ≥1 条 → 才值得人工重算。低于阈值不做任何事。

### 7.5 这套流程下谁做什么

| 角色 | 做什么 |
|---|---|
| 公共库维护者 | 回写 CSV 的 `verifiedBy`、产 §7.3 的增量 SQL、维护 `issues.md` 的行 |
| 所有者（你） | 一次性裁定「全标 `assumed`」；只在看到 issue 时做 7.4 的三选一 |
| 我 | 定 `assumed` 语义与灰标文案、验收 SQL 行数与接口下发值；不出包、不代勾 |
| 后端 | 执行 §7.3 SQL 并回报行数；以后入库脚本默认写 `pending` |

### 7.6 前端（一条改动）

`web/src/views/KnowledgePointView.vue` 的灰标：目前文案「待复核」→ 改为按值区分 —— `pending` / `assumed` 显示「未复核」，`verified` 不显示。判据保持 `provenance.verifiedBy !== 'verified'`。

## 8. 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-11-22 | 首版：角色分工（维护者出包 / 你勾 / 我验收 / 后端执行）、三档判据与处置、包格式、CSV 权威源回写规则、四条验收判据、可直接粘贴的开场提示 |
| v1.1 | 2026-11-22 | **§7 取代 §1–§6 的逐条勾选**：所有者裁定不做入库前逐条复核，改为「默认采信 + 事后抽查」。契约 v1.11 新增第三态 `assumed`（未复核·默认采信）；40 条一次性 `pending`→`assumed`（§7.3 增量 SQL）；问题走 `docs/public-library/issues.md` 随手记，达阈值才动手（§7.4）；前端灰标文案「待复核」→「未复核」 |
