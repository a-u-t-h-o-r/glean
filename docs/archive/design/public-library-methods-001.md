# public-library-methods-001 — A59 前提检查与 40 题方法摘要补齐

> 版本：**v1.0**（2026-11-25）
> 触发：`docs/next-round-backlog-001.md` §2「公共库维护者」行 + `docs/method-layer-injection-001.md` §3 前提检查
> 任务边界（用户原话）：**若 A59 报出的 `method_md` 覆盖率 < 50%，本轮要做的是给现有 40 题补方法摘要（`method_md` 300 字内、`pitfalls_md` 120 字内），不是继续加题量。补完回写 CSV 并说明覆盖到了哪些 `knowledge_point.code`。**
> 规则：本文只补不改。`README.md` / `verify.md` / `public-library-update-001.md` / `public-questions-001.md` 正文保持原样，差异以本文为准。

---

## 0. 结论速览

| 口径 | 数字 | 判定 |
|---|---|---|
| `method_md` 非空（A59 的 SQL 字面口径） | **40/40 = 100.0%** | ≥ 50%，**「补方法」的字面触发条件未成立** |
| 可注入（`method_md` 非空 **且** `verifiedBy='verified'`，方案 §2.2 的实际取数口径） | **0/40 = 0.0%** | < 50%，但缺口不是「没方法」，是**没签字** |
| `pitfalls_md` 非空 | 40/40 = 100.0% | — |
| `method_md` 长度 | min 42 / median 70 / max 181 字 | 全部 ≤ 300 字 |
| `pitfalls_md` 长度 | min 46 / median 78 / max 118 字 | 全部 ≤ 120 字（改前有 1 条 129 字） |

本轮实际做的：**没有加题**（题数仍 40、知识点仍 32 = 3/9/20），把 6 条「一句话方法」补成含「识别条件 / 步骤 / 边界」三要素的方法摘要，并把唯一一条超限的 `pitfalls_md` 压到 120 字内；CSV 已回写，另生成一份**增量 SQL**（不改已冻结的 V5）。

> ⚠ 一句必须说清的话：即使方法写好了，**当前仍一条都注入不了**——`verifiedBy` 是 `assumed`（0/40 已签字），而方案 §2.2 明确「只取 `verified`，方法错会扩散」。

---

## 1. 前提检查（A59 第一步，原样口径）

`docs/method-layer-injection-001.md:81` 给的检查语句：

```sql
SELECT count(*) FILTER (WHERE method_md IS NOT NULL AND btrim(method_md) <> ''), count(*)
  FROM public_question WHERE is_active;
```

本机无 PostgreSQL（无 `psql`，docker daemon 在沙箱内不可达；同 `docs/public-library/verify.md` §1 已记录的限制），因此用**权威源 CSV 等价计算**（`public_questions.csv` 就是 V5 种子的正文来源，40 行 `is_active` 全 true，与库内应一致）：

| 检查项 | 结果 | 等价 SQL 预期 |
|---|---|---|
| 有方法的题数 / 总题数 | 40 / 40 | `40 | 40` |
| `method_md` 为空字符串或 NULL | 0 条 | — |
| `pitfalls_md` 为空 | 0 条 | — |

**结论**：按 §3 的字面门槛（「方法覆盖率 < 50% 才补」），**40/40 = 100% 不触发**。真正低于 50% 的是「可注入率」——原因见 §7，属签字问题，不是内容问题。

即便如此，本轮仍做了方法质量补强，理由写在本节末尾：现有 6 条方法只有 28–40 字，只回答「怎么做」不回答「什么时候用 / 边界在哪」；而注入段（方案 §2.1）给的是 `method_md` 前 300 字，方法越薄，注入越接近噪声。

---

## 2. 判据（本轮采用）

| 字段 | 上限 | 计数口径 | 备注 |
|---|---|---|---|
| `method_md` | **≤ 300 字** | Unicode 码位（`[...s].length`） | 注入时取前 300 字，故 300 是硬上限 |
| `pitfalls_md` | **≤ 120 字** | 同上 | 注入时取前 120 字 |

内容口径（新增的编辑约定，未改 spec）：一条方法摘要须能独立回答两问——
1. **什么时候用**（识别条件：型别、结构特征）；
2. **怎么做**（关键步骤，2–4 步）；
外加一句**边界**（失效条件 / 常见误用）。这只是写作启发式，**未设为硬校验**；硬校验只有 §2 表的两个长度上限与非空（见 §6 的 ⑨）。

---

## 3. 改动清单（7 题，逐条）

| 题号 | `knowledge_point.code` | 改的字段 | 改前 → 改后字数 | 为什么改 |
|---|---|---|---|---|
| Q-02 | `MATH.CALC.LIMIT.EQUIV` | `method_md` | 28 → 181 | 原文只有「直接整体替换」，没写型别判断、系数处理、加减项禁区 |
| Q-03 | `MATH.CALC.LIMIT.LHOSPITAL` | `method_md` | 33 → 116 | 缺「先验型别」这一前置，也没给「洛不动就上泰勒」的退路 |
| Q-10 | `MATH.CALC.DIFF.MEAN` | `pitfalls_md` | 129 → 95 | **超出 120 字上限**，会被注入段截断在半句上 |
| Q-15 | `MATH.CALC.INT.DEFBY` | `method_md` | 36 → 126 | 只讲了「上限是函数」，漏了下限含 $x$ 要变号这条 |
| Q-17 | `MATH.CALC.INT.AREA` | `method_md` | 38 → 113 | 缺「交点可能多于两个要分段」与「上下判反只影响符号」 |
| Q-27 | `MATH.LINALG.EIG.QUADFORM` | `method_md` | 33 → 142 | 缺最易错的「交叉项系数除以 2」，也没说只查 $\Delta_n$ 会误判 |
| Q-31 | `MATH.PROB.BASIC.INDP` | `method_md` | 39 → 161 | 缺「独立 ≠ 互斥」这条边界（恰是该题 pitfalls 里考的点） |

**未改动**：其余 33 题的 `method_md`/`pitfalls_md`；全部 40 题的 `stem_md`、`solution_md`、`answer`、`difficulty`、`provenance`（source/url/page/year/verifiedBy）一字未动。

改后长度分布：`method_md` 42–181 字（中位 70），`pitfalls_md` 46–118 字（中位 78）。

---

## 4. 覆盖到了哪些 `knowledge_point.code`

**题级**：40/40 题 `method_md` 非空。
**点级**：20/20 个 level-3 点全覆盖（每个点挂 2 题，两题都有方法）。

本次 7 条改动落在 7 个不同点上：

```
MATH.CALC.LIMIT.EQUIV      MATH.CALC.LIMIT.LHOSPITAL   MATH.CALC.DIFF.MEAN
MATH.CALC.INT.DEFBY        MATH.CALC.INT.AREA          MATH.LINALG.EIG.QUADFORM
MATH.PROB.BASIC.INDP
```

全部 20 个 level-3 点（按 CSV 顺序；`method_md` 覆盖列即下文，全部 ✔）：

| # | code | name | 题 | 方法 |
|---|---|---|---|---|
| 01 | `MATH.CALC.LIMIT.EQUIV` | 等价无穷小替换 | Q-01、Q-02 | ✔（Q-02 本轮补强） |
| 02 | `MATH.CALC.LIMIT.LHOSPITAL` | 洛必达法则 | Q-03、Q-04 | ✔（Q-03 本轮补强） |
| 03 | `MATH.CALC.LIMIT.ONEX` | 幂指型极限 1^∞ | Q-05、Q-06 | ✔ |
| 04 | `MATH.CALC.DIFF.CHAIN` | 复合与隐函数求导 | Q-07、Q-08 | ✔ |
| 05 | `MATH.CALC.DIFF.MEAN` | 中值定理与极值判定 | Q-09、Q-10 | ✔（Q-10 的 pitfalls 本轮压缩） |
| 06 | `MATH.CALC.INT.SUBN` | 换元积分法 | Q-11、Q-12 | ✔ |
| 07 | `MATH.CALC.INT.PARTS` | 分部积分法 | Q-13、Q-14 | ✔ |
| 08 | `MATH.CALC.INT.DEFBY` | 变上限积分求导 | Q-15、Q-16 | ✔（Q-15 本轮补强） |
| 09 | `MATH.CALC.INT.AREA` | 定积分求面积与体积 | Q-17、Q-18 | ✔（Q-17 本轮补强） |
| 10 | `MATH.LINALG.MAT.DETCALC` | 行列式的计算 | Q-19、Q-20 | ✔ |
| 11 | `MATH.LINALG.MAT.INVERSE` | 逆矩阵与伴随矩阵 | Q-21、Q-22 | ✔ |
| 12 | `MATH.LINALG.SYS.SOLVE` | 线性方程组解的结构 | Q-23、Q-24 | ✔ |
| 13 | `MATH.LINALG.EIG.EIGVAL` | 特征值与特征向量 | Q-25、Q-26 | ✔ |
| 14 | `MATH.LINALG.EIG.QUADFORM` | 二次型与正定性 | Q-27、Q-28 | ✔（Q-27 本轮补强） |
| 15 | `MATH.PROB.BASIC.BAYES` | 全概率与贝叶斯公式 | Q-29、Q-30 | ✔ |
| 16 | `MATH.PROB.BASIC.INDP` | 条件概率与独立性 | Q-31、Q-32 | ✔（Q-31 本轮补强） |
| 17 | `MATH.PROB.RV.NORMAL` | 正态分布的标准化 | Q-33、Q-34 | ✔ |
| 18 | `MATH.PROB.RV.FUNC` | 随机变量函数的分布 | Q-35、Q-36 | ✔ |
| 19 | `MATH.PROB.NUM.EXPECT` | 期望与方差 | Q-37、Q-38 | ✔ |
| 20 | `MATH.PROB.NUM.COV` | 协方差与相关系数 | Q-39、Q-40 | ✔ |

---

## 5. 交付物与回写路径

| 交付 | 路径 | 说明 |
|---|---|---|
| 权威源回写 | `docs/public-library/public_questions.csv` | 由 `build.mjs` 从 `data-calc/linalg/prob.mjs` 重新生成（正文改在数据模块里，不手改 CSV） |
| 生成命令 | `node docs/public-library/tools/build.mjs --csv-only` | **新增 `--csv-only`**：只回写两份 CSV，**不写 V5**；该选项是为 A49（V5 已应用、冻结）加的保护 |
| 增量 SQL（给后端） | `docs/public-library/sql/methods-update-001.generated.sql` | 7 条 `UPDATE`，`BEGIN;`/`COMMIT;` 成对，无 `DELETE`/`DROP` |
| 增量 SQL 生成器 | `docs/public-library/tools/build-methods-sql.mjs` | 正文从 CSV 取，不手抄；写盘前断言语句数 = 改动题数 |
| 自检 | `docs/public-library/tools/verify.mjs` | 新增第 ⑨ 条（见 §6） |

### 5.1 为什么不动 V5

`demo/src/main/resources/db/migration/V5__seed_public.sql` **已应用**（`docs/agent-todos-010.md:73`、`docs/next-round-backlog-001.md:53` 的 A49 记录：V5 应用后被改写会导致 Flyway `Migration checksum mismatch`）。因此本次：

- 未写 V5（`--csv-only` 明确跳过），V5 的 **mtime 停在 `2026-11-22 17:47:09`**、**MD5 = `58208E4F8D455303A1B71F72A388A39F`**（与本批改动前一致，即本轮未触碰）。
- 增量内容单独成文件，请**后端**包成新的版本号迁移（如 `V7__methods_update_001.sql`）后执行——这一步属后端/迁移纪律，不属本对话。

### 5.2 增量 SQL 的幂等性

每条都按「`knowledge_point.code` + `md5(stem_md)`」定位，并带 `IS DISTINCT FROM` 守卫：

```sql
UPDATE public_question q
   SET method_md = $md$…$md$,
       updated_at = now()
  FROM knowledge_point k
 WHERE k.id = q.knowledge_point_id
   AND k.code = $md$MATH.CALC.LIMIT.EQUIV$md$
   AND md5(q.stem_md) = md5($md$求极限 …$md$)
   AND q.method_md IS DISTINCT FROM $md$…$md$;
```

重复执行 → `UPDATE 0`；只匹配到目标那一行（同点另一题题干不同，`md5` 不同）。

---

## 6. 自检输出（原样，`node docs/public-library/tools/verify.mjs`）

```
PASS  [④] provenance 五键齐全、source/verifiedBy 必填、无遗留 pending
      40 题 provenance 齐全，verifiedBy 分布 {assumed:40}，无遗留 pending，涉及 36 个不同出处
PASS  [附加] level-3 点 aliases ≥2 条、名词性短语 ≤8 字
PASS  [⑨] method_md 非空且 ≤300 字、pitfalls_md ≤120 字（方法层可注入性）
      40/40 题 method_md 非空且 ≤300 字，覆盖 20/20 个 level-3 点；pitfalls_md 全部非空且 ≤120 字

知识点 32 行（章 3 / 节 9 / 点 20），题 40 道，边 11 条，出处 36 处
成熟度（≥1 道可迁移标杆题的 level-3 点占比）= 20/20 = 100.0%
复核状态 = 推定(assumed) 40/40（100.0%）｜已签字(verified) 0/40
未复核占比（assumed / 全部）= 40/40 = 100.0%（无遗留 pending）
方法层：method_md 非空 40/40（100.0%），覆盖 20/20 个 level-3 点｜可注入（方法非空且 verified）0/40
结果：10/10 项通过
exit=0
```

**检查项 9 → 10**：新增 ⑨「`method_md` 非空且 ≤300 字、`pitfalls_md` ≤120 字」。⑨ 只加不减，①–⑧ 与「附加」判据未变；`docs/public-library-update-001.md` 里的「9/9」按本文读作「10/10」。

⑧ 的注意点：它比对的是「知识点 code / 题干 / provenance」，**不含 `method_md`/`pitfalls_md` 正文**，所以本次 CSV 方法正文变化不会让 ⑧ 失败——库里这两列要等 §5.1 的增量迁移执行后才会变。

---

## 7. 方法写好了，为什么还不能注入

`docs/method-layer-injection-001.md` §2.2 写死了取数条件：**只取 `verified`**（`assumed` 不注入，方法错会扩散）。当前 40 题全是 `assumed`，故：

```
method_md 非空             40/40  ✔
可用作注入（verified）       0/40  ✘   ← 真正的闸门
```

签字不是我能做的事（`docs/public-library-review-workflow.md` §1 分工：维护者不判断该不该通过）。签字口径上仍卡在 **Q-03**：教材类出处目前 `url`、`page` 全为 null，只能凭「书名 + 章节号」判定，能不能记「通过」需所有者定。因此：

- 若走「认书名+章节号」→ 复核包勾完后可批量 `assumed → verified`，注入随即有料；
- 若走「必须可核 URL / 页码」→ 需要换带 URL 的公开真题源，或补页码，本批方法仍只是「备料」。

两种都成立，选哪条不影响本轮交付（方法摘要已按 300/120 口径写好，签字后即可用）。

---

## 8. 本轮明确没做

| 没做 | 原因 |
|---|---|
| 加题、加知识点 | 用户明确「不是继续加题量」；题数仍 40、点数仍 20 |
| 改 `stem/solution/answer/difficulty/provenance` | 与本次「补方法层」无关，动它有内容风险 |
| 改 V5 迁移 | 已应用、冻结（A49）；改了就是 checksum 事故 |
| 改既有文档 | 按约定只新增文档（本文）；旧文差异见文首「规则」与 `public-library-update-001.md` §4 |
| 碰 `web/`、`demo/src/` 的 Java | 非本对话职责范围 |
| 连接数据库验证 | 本机无 `psql`；docker daemon 在沙箱内不可达（见 `verify.md` §1） |
| 调整 `verify.mjs` ①–⑧ 或「附加」 | 只新增 ⑨，不削弱既有判据 |

---

## 9. 需要所有者/后端确认的两件小事

1. **Q-03 未决**（沿用 `docs/public-library-questions-001.md` / `update-001.md` §6）：教材类出处凭「书名+章节号」能否判「通过」。这直接决定 §7 的 0/40 何时变成可注入。
2. **增量 SQL 的版本号**：`docs/public-library/sql/methods-update-001.generated.sql` 需由后端包成新迁移（如 `V7__methods_update_001.sql`）执行；执行后建议在 `public_question` 上跑一次
   `SELECT count(*) FILTER (WHERE method_md IS NOT NULL AND btrim(method_md) <> ''), count(*) FROM public_question WHERE is_active;`
   期望仍是 `40 | 40`，并确认 7 行 `updated_at` 变化、其余 33 行未动。

---

## 10. 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-11-25 | 首版：A59 前提检查数据（40/40 = 100%，可注入 0/40）、7 题方法/常见错补强清单、20 个 level-3 点覆盖表、`--csv-only` 保护与增量 SQL 交付、自检 9 → 10 项 |
