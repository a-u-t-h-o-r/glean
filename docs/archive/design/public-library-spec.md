# Glean 公共库数据规范（public-library-spec）

> 版本 **v1.1（2026-11-25）**｜读者：**新开的「公共库内容」对话**（不是前后端实现对话）
> 权威源：字段/枚举/错误码 → `docs/api-spec.md` **v1.7** §3.8–§3.10、§5.7；业务约束 → `PRD-产品功能蓝图.md` §1.5、§3.5、§7.3
> 现状：`knowledge_point` / `public_question` / `knowledge_point_edge` **三表为空**，迁移只到 `V4__review_search.sql`，**V5 不存在**
> 一句话：你负责**起草骨架并把数据写成可执行的 V5 迁移**；「哪些点、哪些题是对的」由项目所有者签字认定。

---

## 0 你能做什么、绝对不能做什么

**能**

1. 检索公开资料（考研数学大纲、408 计算机网络考点、公开的「知识框架 / 干货目录」笔记），提炼成知识点树。
2. 产出 `knowledge_points.csv`、`public_questions.csv`（字段见 §1），以及 `V5__seed_public.sql`。
3. 写导入自检脚本（第 §7 节清单的可执行版）。
4. 起草标杆题的**候选**题解，但必须带 `provenance`（出处），且标注 `verifiedBy: "pending"`。

**绝对不能**

| 禁止 | 原因 |
|---|---|
| 凭空生成题解并标 `verifiedBy` 为已核实 | PRD §1.5「引用不复制」+ §7.3「权威题解」；错误题解会通过相似题召回扩散到所有沉淀 |
| 改 `V1`–`V4` 迁移 | 已执行过的文件回改会让已有库与服务端 schema 分叉 |
| 改 `docs/api-spec.md` 或任何 `docs/*.md` | 契约修订由维护者统一做；有异议写 `docs/public-questions-001.md` |
| 动 `web/`、`demo/src/` 任何代码 | 你不是实现对话；需要后端配合写进交付说明的「需求」一节 |
| 写个人表（`sediment` / `card` / `review_*` / `mastery`） | 公共与个人对象严格分离（api-spec 铁律 5） |
| 造枚举值 | `subject` 只有 `MATH`、`NETWORK`；`relation` 只有 `PREREQ`、`RELATED` |

## 1 三张表的字段口径

以 `docs/api-spec.md` §3.8 / §3.9 / §3.10 为准，这里只列**你填什么**。

### 1.1 `knowledge_point`（§3.8）

| 字段 | 必填 | 你填什么 |
|---|---|---|
| `code` | ✓ | 见 §2 命名规则，**全库唯一、永不改** |
| `name` | ✓ | 展示名，中文，≤20 字 |
| `subject` | ✓ | `MATH` 或 `NETWORK`（本批只做这两个） |
| `parent_id` | | 章/节的父 id；`level=1` 时为空 |
| `level` | ✓ | 1=章、2=节、3=点（见 §3） |
| `description_md` | | 3–5 行说明，能讲清「这个点解决什么问题」 |
| `aliases` | | jsonb 数组，召回匹配用（见 §4） |
| `sediment_count` | | **不要填**，运行时按个人视角算 |
| `is_active` | ✓ | 一律 `true`；下架由维护者后置处理 |

### 1.2 `knowledge_point_edge`（§3.9）

`from_id` / `to_id` / `relation`(`PREREQ`|`RELATED`) / `weight`(0–1 默认 1.00)，主键 `(from_id,to_id,relation)`。
首批**可选**：每章给 3–5 条 `PREREQ`（学 B 先学 A）即可，不必画全图。

### 1.3 `public_question`（§3.10）

| 字段 | 必填 | 你填什么 |
|---|---|---|
| `knowledge_point_id` | ✓ | **必须是 `level=3` 的点**，不能挂到章/节 |
| `subject` | ✓ | 与该点 `subject` 一致 |
| `stem_md` | ✓ | 题干，公式沿用项目口径：行内 `$...$`、独立 `$$...$$`（`\(...\)` 前端也认，但入库统一用 `$`） |
| `solution_md` | ✓ | 权威题解（分步），**不得是模型一次生成后直接入库** |
| `answer` | | 最终答案（一句话） |
| `method_md` | | 方法/套路 |
| `pitfalls_md` | | 易错点 |
| `difficulty` | | 1–5 |
| `provenance` | ✓ | **`{source, url, page, year, verifiedBy}`**——这是「权威」的唯一凭据，见 §5 |
| `embedding` | | 留空；由后端 `EMBED_BACKFILL` 补 |
| `is_active` | ✓ | 一律 `true` |

## 2 `code` 命名规则

```
{SUBJECT}.{章缩写}.{点缩写}          全大写、点分隔、≤60 字符、只用 A-Z0-9._
```

| 示例 | 含义 |
|---|---|
| `MATH.PROB.BAYES` | 数学 · 概率论 · 贝叶斯公式 |
| `MATH.CALC.LIMIT.EPSILON` | 数学 · 微积分 · 极限 · ε-δ 定义（更深点用四段） |
| `NET.CALC.CIDR` | 计算机网络 · 计算类 · 子网划分 CIDR |
| `NET.TRANS.TCP.CWND` | 计网 · 传输层 · TCP · 拥塞窗口 |

**硬规则**

1. 章/节/点的 `code` 用**同一前缀链**（子级 `code` 以父级 `code + '.'` 开头），校验脚本可据此自动推 `parent_id`。
2. 一旦入库不得修改 —— 个人沉淀用 `id` 引用，但文档、种子脚本、题解复核都以 `code` 为锚。
3. 缩写用**行业公认**的（PROB / CALC / TRANS / NET / OSI），不要自造中文拼音。

## 3 `level` 划分标准（必须严格）

| level | 是什么 | 能不能挂题 | 判据 |
|---|---|---|---|
| 1 | 章 | ❌ | 一句话能概括「这一章学什么」，如「概率论基础」 |
| 2 | 节 | ❌ | 章下面 3–8 个并列子话题，如「条件概率与贝叶斯」 |
| 3 | **点** | ✅ | **能出至少 1 道可迁移的题**：换个数/换场景解法不变 |

> 判定口诀：**「能出题」就是 level 3，不能出题就往上收。** 把「会做题」的粒度当 level 3，把「知道有这回事」的粒度当 level 2。

## 4 `aliases` 填法（决定召回能不能命中）

真实用户提问用的是大白话，`aliases` 是让「他说的词」能对上「我们定义的点」。

- 每个 `level=3` 点 **至少 2 条** alias；无同义词则填空数组 `[]`（不要瞎编）。
- 必含：口语说法（"贝叶斯公式怎么用"）、英文/缩写（`Bayes`、`CIDR`）、常见错写（"贝叶斯" / "贝叶思"）。
- 不填整句问句；填**名词性短语**，2–8 字。

## 5 `provenance` 与「权威」的实操口径

`provenance` 必填 `{source, url, page, year, verifiedBy}`：

| 场景 | `verifiedBy` 填什么 | 能不能直接上生产 |
|---|---|---|
| 公开真题/教材，有 URL 或页码 | `"owner"`（所有者签过字） | ✅ |
| 你从公开资料的题解整理、但所有者还没看 | `"pending"` | ⚠️ 可以入库，但**必须**在交付说明里单列待复核清单 |
| 你自己推出来的题解 | 不允许入库 | ❌ |

**所有权链条**：你 → 起草与出处；所有者 → 签字；两者缺一，`is_active` 都不该是 `true`。
本批交付时请给一张「`verifiedBy='pending'` 的清单」（`code` + 题号 + 出处），所有者逐条过。

## 6 首批规模（分批走，别一次上千）

| 批次 | 知识点（level 3） | 标杆题 | 目的 |
|---|---|---|---|
| **B1（先做这个）** | 20 个，数学 | 40 道 | 跑通 V5 与前端公共库页 |
| B2 | 50 个，数学 | 100 道 | 覆盖一轮复习主干 |
| B3 | 再 50（数学 30 + 计网 20） | 100–200 道 | 满足 PRD §7.3 T1「50–100 点 / 100–300 题」 |

成熟度口径（PRD §7.3）＝**「有至少 1 道可迁移标杆题的知识点占比」**，V5 后可一条 SQL 算出，你交货时附上这个数。

## 7 交付物清单（4 件，缺一不算交）

1. `docs/public-library/draft/knowledge_points.csv`、`public_questions.csv`（UTF-8，表头与 §1 字段同名）
2. `demo/src/main/resources/db/migration/V5__seed_public.sql`
3. `docs/public-library/verify.md`：自检清单逐条结果（下面 8 条）
4. `docs/public-library/README.md`：出处清单 + `verifiedBy='pending'` 待复核表 + 成熟度数字

**导入自检 8 条**

- [ ] `code` 全库唯一且父前缀链成立（子 `code` 以父 `code+'.'` 开头）
- [ ] `level=3` 的点 **100%** 至少 1 道题；`level=1/2` 的点 **0** 道题
- [ ] 每题 `knowledge_point_id` 指向的点 `subject` 与题 `subject` 相同
- [ ] 每题 `provenance` 四键齐全（`source`/`url`/`page` 可空但 `source` 与 `verifiedBy` 必填）
- [ ] `stem_md` 里没有 `\(...\)`/`\[...\]`（统一 `$`/`$$`），`$$` 不跨行断开
- [ ] `is_active` 全为 `true`，无删行、无 `DELETE` 语句
- [ ] SQL 可重复执行：`INSERT ... ON CONFLICT (code) DO UPDATE`（题按 `(knowledge_point_id, md5(stem_md))` 幂等）
- [ ] 迁移后 `SELECT count(*) FROM knowledge_point` 与 CSV 行数一致

## 8 V5 迁移写法（照这个骨架，别自创）

```sql
-- V5: 公共库种子（批次 B1）
-- 幂等：重复执行不产生重复行；只 upsert，不删除
BEGIN;

-- 1) 先 upsert 章与节（level 1/2，顺序按树的先序遍历）
INSERT INTO knowledge_point (code, name, subject, parent_id, level, description_md, aliases, is_active)
VALUES ('MATH.PROB', '概率论基础', 'MATH', NULL, 1, '……', '[]'::jsonb, true)
ON CONFLICT (code) DO UPDATE SET name = EXCLUDED.name, description_md = EXCLUDED.description_md;

-- 2) 再 upsert 点（level 3），parent_id 用子查询按 code 取
INSERT INTO knowledge_point (code, name, subject, parent_id, level, description_md, aliases, is_active)
VALUES ('MATH.PROB.BAYES', '贝叶斯公式', 'MATH',
        (SELECT id FROM knowledge_point WHERE code = 'MATH.PROB'), 3, '……',
        '["贝叶斯","Bayes","条件概率反推"]'::jsonb, true)
ON CONFLICT (code) DO UPDATE SET name = EXCLUDED.name, aliases = EXCLUDED.aliases;

-- 3) 最后 upsert 题（knowledge_point_id 用 code 子查询；幂等键 = 点 + 题干 hash）
INSERT INTO public_question (knowledge_point_id, subject, stem_md, solution_md, answer,
                             method_md, pitfalls_md, difficulty, provenance, is_active)
SELECT kp.id, 'MATH', '……题干 $P(B|A)$ ……', '……题解……', '……',
       '……方法……', '……易错……', 3,
       '{"source":"某公开资料","url":"https://…","page":null,"year":2024,"verifiedBy":"pending"}'::jsonb,
       true
FROM knowledge_point kp WHERE kp.code = 'MATH.PROB.BAYES'
ON CONFLICT (knowledge_point_id, md5(stem_md)) DO NOTHING;

COMMIT;
```

> 若 `(knowledge_point_id, md5(stem_md))` 的唯一索引不存在，**不要自己加索引**——写进 `docs/public-questions-001.md` 请后端在 V6 补，你这一批改用 `WHERE NOT EXISTS (...)` 实现幂等。

## 9 给这个对话的开场提示（直接粘贴）

```text
你在 D:\javaspace\Agent\Glean 这个项目里负责「公共库内容」这一块，不是前端也不是后端实现。

必读，按顺序：
1. docs/public-library-spec.md          ← 你的作业说明书，一切以它为准
2. docs/api-spec.md §3.8–§3.10、§5.7     ← 三张表的字段与三个只读端点
3. PRD-产品功能蓝图.md §1.5、§3.5、§7.3 ← 公共库的边界与冷启动口径

你的任务（本批 B1）：
- 检索公开的数学知识框架/干货目录（考研数学大纲、公开笔记、GitHub 上的数学复习大纲等），
  不拘泥某一本教材，提炼出 20 个 level=3 知识点（含其 level 1/2 父级），subject 全部 MATH。
- 为这 20 个点各配 1–2 道标杆题（共 40 道），题解呈分步，公式用 $...$ / $$...$$。
- 按 docs/public-library-spec.md §7 交付 4 件东西：两个 CSV、V5__seed_public.sql、verify.md、README.md。

硬规则（违反即返工）：
- 不得凭空生成题解后标成已核实；自己推的题解一律不入库。
- 每题必须有 provenance，其中 verifiedBy 一律先填 "pending"，由所有者签字后才改。
- 不改 V1–V4、不改 docs/*.md、不动 web/ 与 demo/src/ 里的 Java 代码。
- code 命名、level 划分、aliases 规则严格照 spec §2–§4，不许自创。
- 契约有缺口 → 写 docs/public-questions-001.md，不要自己改契约、也不要绕过去。

交付时在 README.md 里给出：出处清单、verifiedBy='pending' 待复核表、成熟度数字
（= 有至少 1 道可迁移标杆题的 level-3 点占比）。
```

## 9.5 追补（v1.1）：**出处缺失不阻塞**

> 所有者裁定（2026-11-25 原话）：「如果有权威出处就标出，如果没有也不应当阻塞。」

**规则**

1. `url` / `page` / `year` **允许为 `null`**——教材条目查不到页码、网上资料已下线、自己整理没有单一出处，都是正常情况。
2. `source` 必填（至少写清「哪里来的」，如「《概率论与数理统计》浙大四版 第七章」或「某公开资料（已下线）」）；`verifiedBy` 必填。
3. **出处不全不降级、不阻塞**：不存在「因为缺页码所以只能算 `pending`」这回事。三态（api-spec v1.11 起）语义照旧：`pending` = 新入库尚未裁定；`assumed` = 未人工复核、默认采信（当前 40 题全部）；`verified` = 所有者签过字。
4. `verified` 的判据是「**答案正确 +（拿得出出处就署名）**」，**不是**「出处必须完整可核」。
5. 前端展示：`url` 为 `null` 时只显示 `source` 文本，**不渲染链接、不示警、不标「出处不全」**。

**这条不放松的是什么**：仍然禁止「凭空生成题解并声称有出处」（§0 第 3 条与 §5 所有权链条）。判据不是「有没有链接」，而是「愿不愿意为这句话署名」。

**顺带纠正 §5 的一处过时**：§5 表格里的 `verifiedBy: "owner"` 是 v1.0 的旧写法，现行取值只有 `pending` / `assumed` / `verified`（api-spec §3.10，v1.11 起）；`"owner"` 对应今天的 `verified`。§5 其余内容仍有效。

**对维护者的连带影响**（细节见 `docs/agent-todos-013.md` §6.6）：`tools/verify.mjs` 的 ⑨「方法层可注入性」仍按 `verifiedBy === 'verified'` 计数（`:283`），而 D1 裁决后注入口径已是 `assumed + verified` → 该统计会常年显示 0%，须改为按 D1 计数；⑧/④ 的「`source`/`verifiedBy` 必填、`url`/`page` 可空」本来就符合本裁定，**无需改**。

---

## 10 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-11-21 | 首版：三表字段口径、code/level/aliases 规则、provenance 权威链条、B1/B2/B3 批次、4 件交付物、V5 幂等骨架、开场提示 |
| v1.1 | 2026-11-25 | 新增 §9.5：所有者裁定「有权威出处就标出，没有出处也不阻塞」——`url`/`page`/`year` 可 `null`、缺出处不降级不阻塞、`verified` 判据改为「答案正确 +（拿得出出处就署名）」；纠正 §5 旧写法 `verifiedBy:"owner"` → `verified`；指出 `tools/verify.mjs:283` 可注入统计需按 D1 改为 `assumed+verified` |
