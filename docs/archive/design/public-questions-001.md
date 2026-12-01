# 公共库内容 · 契约缺口与待确认项（001）

> 提出方：B1「公共库内容」批次（20 点 / 40 题，见 [`docs/public-library/README.md`](public-library/README.md)）
> 状态：**全部待所有者/后端确认**。本文件只提出问题与临时处置，**没有修改** `docs/public-library-spec.md`、`docs/api-spec.md`、`PRD-产品功能蓝图.md` 或任何 V1–V4 迁移。
> 规则依据：spec §5（provenance 与签字）、§7⑦/§8（幂等写法与索引备注）、§6（批次口径）、§1.2（边表）。

## 汇总

| 编号 | 一句话 | 影响面 | 建议处理方 | 本批的临时处置 |
| --- | --- | --- | --- | --- |
| Q-01 | `public_question` 缺 `(knowledge_point_id, md5(stem_md))` 唯一索引，spec §7⑦/§8 假定它存在 | 迁移幂等性（并发场景） | 后端（V6 迁移） | 改用 `WHERE NOT EXISTS` 幂等，**未自行加索引** |
| Q-02 | CSV 无自增 id，spec §1 要求「与表字段对齐」但无法对齐 `parent_id`/`knowledge_point_id` | 交付物字段口径 | spec 所有者 | CSV 用 `parent_code`/`knowledge_point_code`，导入时按 code 反查 |
| Q-03 | 教材类出处无法给 URL/页码/（部分）版次，spec §5 的 `owner` 门槛达不到 | 40 题全部无法签字 | spec 所有者 | `url/page/year` 留空，`verifiedBy` 全部 `pending` |
| Q-04 | 任务书与 `api-spec.md` 的端点锚点不一致（§5.7 vs §5.8） | 文档指路 | 文档所有者 | 按实际 §5.8 执行，不改 `api-spec.md` |
| Q-05 | `knowledge_point_edge.from_id/to_id` 缺方向语义定义 | 11 条 PREREQ 边的方向 | 后端 + spec 所有者 | 按 `from`=前置、`to`=后继 写入，并在 V5 注释声明 |
| Q-06 | 本机无 PostgreSQL，未在真库执行 V5 | spec §7⑧ 的「迁移后 count 一致」 | 后端/运维 | 用 CSV↔SQL 交叉核对代替，真库验证列为待办 |

---

## Q-01 `public_question` 缺少题面唯一索引

**现象**：spec §7⑦ 要求「题按 `(knowledge_point_id, md5(stem_md))` 幂等」，§8 的骨架直接写 `ON CONFLICT (knowledge_point_id, md5(stem_md)) DO NOTHING`。但库里没有这个唯一索引：

- `demo/src/main/resources/db/migration/V3__sediment_library.sql` 只建了 `ix_pubq_kp`（普通索引）；
- `demo/src/main/resources/db/migration/V4__review_search.sql` 只建了 `ix_pubq_embedding`（HNSW，部分索引）；
- 全库唯一约束只有 `ux_sediment_user_question`、`ux_card_user_title`，与本表无关。

**后果**：直接照 §8 写会报 `there is no unique or exclusion constraint matching the ON CONFLICT specification`，整段事务回滚。

**临时处置**（本批已做）：题插入改为

```sql
WITH v(kp_code, stem_md, …) AS (VALUES …)
INSERT INTO public_question (knowledge_point_id, subject, stem_md, …)
SELECT k.id, 'MATH', v.stem_md, …
  FROM v JOIN knowledge_point k ON k.code = v.kp_code
 WHERE NOT EXISTS (
   SELECT 1 FROM public_question q
    WHERE q.knowledge_point_id = k.id AND md5(q.stem_md) = md5(v.stem_md)
 );
```

重跑不产生重复行；但两条并发迁移/并发导入之间仍有理论竞态（都通过 `NOT EXISTS` 后各插一行）。

**请求后端**（V6，spec §8 备注明确「不要自己加索引，写缺口文档」）：

```sql
-- 建议：表达式唯一索引，与 spec §7⑦ 的判重键完全一致
CREATE UNIQUE INDEX IF NOT EXISTS ux_pubq_kp_stemmd5
    ON public_question (knowledge_point_id, md5(stem_md))
 WHERE is_active;
```

索引就绪后，建议把 V5 第 5 段改成 `ON CONFLICT (knowledge_point_id, md5(stem_md)) DO NOTHING`（或 `DO UPDATE SET stem_md = EXCLUDED.stem_md`，按产品是否需要「题库内容随批次更新」决定）。**这是需要产品/后端确认的口径问题**：种子题被后续批次修正时，是「保留旧行」还是「覆盖已入库行」？本批按「保留旧行」实现（`DO NOTHING` 语义），因为改内容会牵动用户已产生的错题记录与掌握度统计。

## Q-02 CSV 用 code 而不是自增 id

**现象**：spec §1 要求两份 CSV「字段与表一一对应」，但表主键是 `bigserial`，离线 CSV 里没有 id 可写。若硬写 id，则每次在别的环境重建库时 id 都会变，CSV 与库立刻对不上；父级 `parent_id` 更是无从得知。

**本批做法**：`knowledge_points.csv` 用 `parent_code`（章为空串），`public_questions.csv` 用 `knowledge_point_code`。这样 CSV 可离线自校验（verify ①：`code` 必须以 `parent_code + '.'` 开头，据此反推父级），V5 里也用 `JOIN knowledge_point ON code = 父 code` 取 id。

**请求 spec 所有者**：在 spec §1 里补一句「CSV 允许用 code 代替 id，导入方负责反查」，否则下一批（B2/B3）会再讨论一次。**未做**：没有改 spec 文本。

## Q-03 教材类出处无法满足 `verifiedBy='owner'` 门槛

**现象**：spec §5 规定三条路——

1. 公开真题/教材且**有 URL 或页码** → `verifiedBy` 可写 `owner`（可上生产）；
2. 从公开资料整理但所有者未看 → `pending`；
3. 自推题解 → **禁止入库**。

本批 40 题全部属于第 1 类来源（同济《高等数学》第七版上册、同济《工程数学·线性代数》、盛骤等《概率论与数理统计》），但：

- 本机网络 `zh.wikipedia.org`、`baike.baidu.com` 不可达（403/超时），无法核对页码；
- 三本书的**具体版次与印次**无法确认，编造 `year` 会直接违反「不得凭空」的硬规则；
- 题面是**按章节标准题型重写**（换数/换场景），不是教材原题原文，按字面比页码也对不上。

**本批做法**：`source` 写到「书名 + 出版社 + 章节节号」（如「同济大学数学系《高等数学》第七版 上册（高等教育出版社）第三章 §3.2 洛必达法则」），`url=null`、`page=null`，`year`：高数 2014 有把握，线代与概率留 `null`；`verifiedBy='pending'` 全员。

**请求所有者**（三选一，需您拍板）：

1. **认可「章节级溯源 + 人工签字」**：您对照章节确认题型与解法无误后，把该题 `verifiedBy` 改成 `owner`；此时 `page` 仍可留空——但这与 spec §5「有 URL 或页码」的字面要求冲突，需要在 spec 里明确「章节级出处是否足够」。
2. **补页码**：您提供三本书的具体版次与对应页，我按页补 `page`，再走签字。
3. **换公开可核源的题源**（如公开考研真题 PDF，带 URL）→ 本批题面需要重做，成本最高，但 `owner` 门槛最容易满足。

在您拍板前，40 题保持 `pending`，README §4 已列出逐题待复核表。

## Q-04 端点锚点：任务书 §5.7 vs 实际 §5.8

**现象**：任务书写「`docs/api-spec.md` §3.8–§3.10、§5.7 ← 三张表的字段与三个只读端点」。实际 `api-spec.md` 里：

- §5.7 = 「复习（5 个）」；
- §5.8 = 「公共库（3 个，只读）」。

**处置**：按 §5.8 理解并执行，引用时写实际锚点。**未改** `api-spec.md`（除本文件外没有动任何既有文档）。若您认为需要修正任务书/文档的指路，请转给文档所有者；本批次不代改。

## Q-05 边表方向语义未定义

**现象**：spec §1.2 只规定 `knowledge_point_edge(from_id, to_id, relation, weight)` 的字段与主键，V3 的列注释也只说明类型；**没有任何地方写 `from`/`to` 谁是前置**。而「PREREQ」天然有方向：语义错向会让复习路径算反。

**本批做法**：`from_id` = 前置（先学），`to_id` = 后继（后学）。例如 `MATH.CALC.LIMIT.EQUIV → MATH.CALC.LIMIT.LHOSPITAL` 表示等价无穷小替换是洛必达法则的先修。该约定已写入 `V5__seed_public.sql` 的边段注释。

**请求后端 + spec 所有者**：确认方向是否与「复习路径/推荐先修」的算法一致。若后端约定相反，修正只需一条：

```sql
-- 若后端约定 from=后继：把 11 条边整体换向（需先确认无重复与自环）
UPDATE knowledge_point_edge SET from_id = to_id, to_id = from_id WHERE relation = 'PREREQ';
```

（实际执行前请以 code 重建，避免 PK 冲突。）建议在 spec §1.2 补一行方向定义。

## Q-06 未在真实 PostgreSQL 上执行 V5

**现象**：本机无 `psql`，`docker.exe` 存在但 daemon 不可达（`//./pipe/dockerDesktopLinuxEngine` 在沙箱内被拒），因此 spec §7⑧ 的「迁移后 `knowledge_point` count 与 CSV 行数一致」无法用真库证明。

**本批做法**：`docs/public-library/tools/verify.mjs` 第 ⑧ 项退化为**CSV ↔ SQL 文本交叉核对**：确认 SQL 含 32 个知识点 code、40 个题元组、每条题干原文与 `provenance` JSON 与 CSV 逐字一致，并在 [`verify.md`](public-library/verify.md) §1、§5 明确标注「未做真实迁移执行」。

**请求后端/运维**：在有 PG 的环境跑一次

```bash
psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f demo/src/main/resources/db/migration/V5__seed_public.sql
psql "$DATABASE_URL" -c "SELECT level, count(*) FROM knowledge_point WHERE subject='MATH' GROUP BY level ORDER BY level;"
-- 期望：1 | 3 ；2 | 9 ；3 | 20
psql "$DATABASE_URL" -c "SELECT count(*) FROM public_question WHERE subject='MATH';"   -- 期望 40
```

并把结果回填到 `verify.md` §5 第 1 条。若跑不通（例如 `md5()` 在目标扩展缺失、或 `$md$` 标签与既有 SQL 冲突），请把报错原文贴回来，我改 SQL，不改契约。

---

## 附：本文件的边界

- 本文件**新增**，不是对任何既有文档的修改；`docs/public-library-spec.md`、`docs/api-spec.md`、`PRD-产品功能蓝图.md` 一字未动。
- 每个问题都同时给了「临时处置」与「请求谁处理」，避免契约缺口被当成实现自由。
- 若某条被您判定为「不算缺口」，请直接在本文件对应段落标 `已确认无需处理` 并注明理由，后续批次据此执行。
