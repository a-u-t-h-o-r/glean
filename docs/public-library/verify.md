# B1 公共库导入自检记录（verify.md）

> 对应 `docs/public-library-spec.md` §7 的交付第 4 件与 8 条导入自检。
> 内容可复现：`node docs/public-library/tools/verify.mjs`（结果应完全一致）。
> 文中出现的日期为执行自检的本地时间（Asia/Shanghai）。

## 1. 环境与限制

| 项 | 实际情况 |
| --- | --- |
| 运行环境 | Windows + Node.js v24.22.1（`node --version` 实测） |
| Python | 无（`python`/`python3` 均不存在，故校验脚本用 Node 写） |
| PostgreSQL 客户端 | 无（`psql` 不在 PATH） |
| Docker | `docker.exe` 存在，但 daemon 不可达：`open //./pipe/dockerDesktopLinuxEngine: The system cannot find the file specified` / 在沙箱内被 named-pipe 策略拒绝 |
| 迁移文件执行 | **未在真实 PG 上执行**（见 §5「未做事项」） |

**结论性限制**：本轮**没有**数据库可跑 `flyway migrate` 或 `psql -f`，所以「迁移后 `count(*)` 与 CSV 行数一致」这一条（spec §7⑧）用**CSV ↔ SQL 交叉核对**代替：逐条确认 SQL 里确实有 32 个知识点 code、40 个题元组，且每条题干的原文与 `provenance` JSON 与 CSV 完全一致（§2 第 ⑧ 项）。这不能替代真实迁移，**真库执行仍是待办**（记入 `docs/public-questions-001.md` Q-06）。

### 1.1 改动范围留痕

仓库根目录**不是 git 仓库**（`git status` 返回 `fatal: not a git repository`），所以没法用 `git diff` 证明「没动其它文件」，改用文件清单 + 修改时间核对：

- 本批**写入**的文件只有 8 个：`docs/public-library/{README.md, verify.md, knowledge_points.csv, public_questions.csv}`、`docs/public-library/tools/*.mjs`（6 个）、`docs/public-questions-001.md`、`demo/src/main/resources/db/migration/V5__seed_public.sql`；
- `V1__init_account.sql`(2026-11-20)、`V2__page_question.sql`(2026-11-20)、`V3__sediment_library.sql`(2026-11-21 19:41)、`V4__review_search.sql`(2026-11-21 19:50) 的 mtime 均早于本批开始时间（22:01），**未改动**；
- `docs/api-spec.md`、`docs/backend-guide.md`、`docs/frontend-guide.md`、`docs/public-library-spec.md` 的 mtime 为 21:46–21:52，同样早于本批开始时间，**未改动**；
- `demo/src/**/*.java` 与 `web/**` 在本批期间（22:05–22:08）**确有**新 mtime，但那是**别的对话/端在并发开发**（`FollowupService.java`、`SolveService.java`、`ObservabilityService.java`、`web/.../m2-math-*.png` 等），与本批无关：本批从未对这些路径执行过任何写操作。看到时间戳相近时请以「文件清单」而不是「mtime」判断归属。

## 2. 自检结果（spec §7：①–⑧ + aliases 附加）

命令与实测输出（原样粘贴，未改字）：

```
$ node docs/public-library/tools/verify.mjs
=== B1 公共库导入自检（docs/public-library-spec.md §7）===
PASS  [①] code 全库唯一、命名规则合规、父前缀链成立
      共 32 行（章 3 / 节 9 / 点 20）全部通过
PASS  [②] level=3 点 100% 至少 1 题、level 1/2 点 0 题、单点 ≤2 题
      20 个 level-3 点共 40 题（每点 2–2 题）
PASS  [③] 判断题与知识点的 subject 相同且只挂 level=3
      40 题全部 MATH 且挂 level=3
PASS  [④] provenance 五键齐全、source/verifiedBy 必填、verifiedBy 全部 pending
      40 题 provenance 齐全，verifiedBy 全为 pending，涉及 36 个不同出处
PASS  [⑤] stem/solution 无 \(...\)/\[...\]，$$ 不跨行断开，行内 $ 成对
      40 题的 4 个 markdown 字段全部通过
PASS  [⑥] is_active 全 true、无 DELETE/DROP、事务成对
      知识 32 行 + 题 40 行 is_active 全为 true；SQL 无 DELETE/DROP，BEGIN/COMMIT 成对
PASS  [⑦] SQL 可重复执行（点 code upsert；边 PK DO NOTHING；题 md5(stem_md) 判重）
      点用 ON CONFLICT (code) DO UPDATE（3 条语句）；边用 PK DO NOTHING；题用 WHERE NOT EXISTS + md5(stem_md)
PASS  [⑧] CSV ↔ SQL 交叉核对：知识点/题干/出处一致（本机无 PG，未做真实迁移执行）
      SQL 覆盖 32 个知识点 code、40 个题元组，题干与 provenance 与 CSV 逐条一致
PASS  [附加] level-3 点 aliases ≥2 条、名词性短语 ≤8 字
      20 个 level-3 点的 aliases 全部 ≥2 条且 ≤8 字（含英文/缩写）

知识点 32 行（章 3 / 节 9 / 点 20），题 40 道，边 11 条，出处 36 处
成熟度（≥1 道可迁移标杆题的 level-3 点占比）= 20/20 = 100.0%
未复核题占比 = 40/40 = 100%（verifiedBy 全部 pending）
结果：9/9 项通过
```

### 2.1 每条自检具体查了什么

| 项 | 判据（代码里的实际规则） |
| --- | --- |
| ① | `code` 在全表内唯一；正则 `^[A-Z0-9._]+$`；长度 ≤60；`subject == 'MATH'`；`code` 的点分段数 == `level + 1`；`level>1` 时 `parent_code` 必须存在、`code` 必须以 `parent_code + '.'` 开头、父子 level 必须相差 1；`name` ≤20 字 |
| ② | 每个 `level=3` 点在题表里至少 1 行；`level ∈ {1,2}` 的点 1 行都不能有；单点 ≤2 题（本批恰好每点 2 题） |
| ③ | 题的 `knowledge_point_code` 必须存在、`subject` 与该点相同、且该点 `level == 3` |
| ④ | `provenance` 可 `JSON.parse`；`source/url/page/year/verifiedBy` 五键齐全；`source` 非空；`verifiedBy === 'pending'`；`difficulty ∈ 1..5`；`solution_md`、`answer` 非空 |
| ⑤ | `stem_md/solution_md/method_md/pitfalls_md` 无 `\(`、`\)`、`\[`、`\]`；无「`$$` 开一行、`$$` 闭另一行」的跨行公式；`stem_md` 与 `solution_md` 的每一行 `$` 数量为偶数（保证行内公式成对） |
| ⑥ | 两份 CSV 的 `is_active` 全为 `true`；SQL 中无 `DELETE`、无 `DROP`；有独立的 `BEGIN;` 与 `COMMIT;` |
| ⑦ | `ON CONFLICT (code) DO UPDATE` 恰好 3 处（章/节/点）；边是 `ON CONFLICT (from_id, to_id, relation) DO NOTHING`；题是 `WHERE NOT EXISTS` + `md5(q.stem_md) = md5(v.stem_md)`；题的知识点 id 来自 `JOIN knowledge_point k ON k.code = v.kp_code` |
| ⑧ | SQL 里能抓到 32 个 `$md$MATH.…$md$` 的 code；题 CTE 里的元组数 == 40；每个元组首字段是存在的 `level=3` code；每条题干原文与 provenance JSON 都能在 SQL 中逐字找到 |
| 附加 | 每个 `level=3` 点 `aliases` 是 JSON 数组且 ≥2 条；中文别名 ≤8 字、英文/缩写 ≤24 字符（spec §4 的「英文/缩写」口径）、不含问号感叹号等整句标点 |

## 3. 答案数值抽查（24 项，独立复算）

自检脚本只验格式与结构，不验数学。为降低「题解算错却入库」的风险，另用一段一次性 Node 脚本对 24 个答案做了独立复算（数值极限、数值积分、矩阵乘法、贝叶斯浮点复算），结果如下（全部相符）：

| # | 被验对象 | 数值复算 | 判据值 | 结论 |
| --- | --- | --- | --- | --- |
| 1 | $\lim_{x\to0}\frac{\tan x-\sin x}{x^{3}}$ | 0.50000016 | $1/2$ | 相符 |
| 2 | $\lim_{x\to0}\frac{\ln(1+x^{2})}{1-\cos x}$ | 1.9999999999 | $2$ | 相符 |
| 3 | $\lim_{x\to0}\frac{e^{x}-1-x}{x^{2}}$ | 0.5000006964 | $1/2$ | 相符 |
| 4 | $\lim_{x\to0}\frac{x-\sin x}{x^{3}}$ | 0.16666728 | $1/6$ | 相符 |
| 5 | $\lim_{x\to\infty}\left(1+\frac{2}{x}\right)^{x}$ | 7.38904132 | $e^{2}$ | 相符 |
| 6 | $\lim_{x\to0}\left(\frac{\sin x}{x}\right)^{1/x^{2}}$ | 0.84648172 | $e^{-1/6}$ | 相符 |
| 7 | $\int_{0}^{\pi/2}\sin^{3}x\,dx$ | 0.66666667 | $2/3$ | 相符 |
| 8 | $\int_{0}^{1}x\ln x\,dx$ | −0.25000000 | $-1/4$ | 相符 |
| 9 | $y=x^{2}$ 与 $y=x$ 所围面积 | 0.16666667 | $1/6$ | 相符 |
| 10 | $y=\sqrt{x}$ 绕 $x$ 轴体积 | 1.57079633 | $\pi/2$ | 相符 |
| 11 | $\det\begin{pmatrix}2&1&0\\1&2&1\\0&1&2\end{pmatrix}$ | 4 | $4$ | 相符 |
| 12 | 范德蒙德行列式（$a,b,c=1,2,3$） | 2 | $(b-a)(c-a)(c-b)=2$ | 相符 |
| 13 | $\begin{pmatrix}1&2\\3&4\end{pmatrix}$ 与其逆的乘积 | $[[1,0],[0,1]]$ | $E$ | 相符 |
| 14 | $\begin{pmatrix}1&2\\2&1\end{pmatrix}(1,1)^T$ | $(3,3)^T$ | $3(1,1)^T$ | 相符 |
| 15 | 同上 $\cdot(1,-1)^T$ | $(-1,1)^T$ | $-1\cdot(1,-1)^T$ | 相符 |
| 16 | 贝叶斯：患病率 1%、灵敏度 99%、假阳 5% | 0.16666667 | $1/6$ | 相符 |
| 17 | 三厂废品（$0.45/0.35/0.20$，$0.04/0.02/0.05$） | 0.28571429 | $2/7$ | 相符 |
| 18 | 三次独立命中 0.6，「至少一次」 | 0.936 | $0.936$ | 相符 |
| 19 | $2\Phi(1)-1$ | 0.6826 | $0.6826$ | 相符 |
| 20 | $1-2\times0.1587$ | 0.6826 | $0.6826$ | 相符 |
| 21 | 离散型 $D(X)$（$-1,0,1$；$0.2,0.5,0.3$） | 0.49 | $0.49$ | 相符 |
| 22 | 连续型 $D(X)$（$f=2x$） | 0.05555556 | $1/18$ | 相符 |
| 23 | $\mathrm{Cov}=3\Rightarrow D(X\pm Y)$ | 19 / 7 | $19$ / $7$ | 相符 |
| 24 | $X\sim U(0,1),Y=X^{2}$ 的 $\rho$ | 0.96824584 | $\sqrt{15}/4$ | 相符 |

**这 24 项只能证明「算得对」，不能证明「出处对」**。`verifiedBy` 仍然是 `pending`：出处需要人对照教材确认，机器复算不能代替签字（spec §5）。

## 4. 已知偏差与替代做法（逐条可追溯）

| # | spec 要求 | 本批实际做法 | 原因 | 影响 |
| --- | --- | --- | --- | --- |
| D1 | §7⑦ 题按 `(knowledge_point_id, md5(stem_md))` 唯一后 `ON CONFLICT DO NOTHING` | 用 `WHERE NOT EXISTS` 达到同样的幂等效果 | 库里没有这个唯一索引（V3 只有 `ix_pubq_kp`，V4 只有 HNSW 索引）；spec §8 备注明确「不要自己加索引，写缺口文档」 | 重复执行仍然不产生重复行；但并发插入理论上有竞态窗口，补索引后应改回 `ON CONFLICT`（Q-01） |
| D2 | §1 要求 CSV 与表字段对齐 | CSV 用 `parent_code` / `knowledge_point_code` 代替 `parent_id` / `knowledge_point_id` | CSV 是离线交付物，没有自增 id 可写；用 code 反而可离线校验父级链 | 导入脚本需按 code 反查 id；本批的 V5 已演示该反查写法（Q-02） |
| D3 | §5 要求「有 URL 或页码」才能给 `owner` | 教材条目 `url=null`、`page=null`，概率/线代两本 `year=null` | 本机无法访问 wikipedia/百度百科核实版次与页码，也不允许编造；只能确认书名与出版社 | 40 题全部 `pending`，需所有者提供版本信息后逐条签字（Q-03） |
| D4 | 任务书指向 `api-spec.md` §5.7 | 实际按 §5.8 的「公共库（3 个，只读）」端点口径理解 | §5.7 是「复习（5 个）」，明显是笔误 | 不影响本批数据；差异记入 Q-04，不改 `api-spec.md` |
| D5 | §1.2 只规定边表结构，未写方向语义 | 按「`from_id` = 前置，`to_id` = 后继」写入并在 V5 注释声明 | 无其他可依据口径 | 若后端约定相反，一条 `UPDATE` 即可换向（Q-05） |
| D6 | §7⑤ 要求公式用 `$...$` / `$$...$$` | 全部使用行内 `$...$`，未使用跨行 `$$` 块 | 40 题的题解都是分步小算式，行内即可排版；避免 `$$` 跨行断开的排版风险 | 排版风格差异，不影响渲染 |

## 5. 未做事项（明确不算完成）

1. **未在真实 PostgreSQL 上执行 V5**：没有可用的 PG 实例（无 psql、docker daemon 不可达）。因此「迁移后 `knowledge_point` 行数 == CSV 行数」只在 CSV↔SQL 文本层面核对，真库核对待有环境时补（Q-06）。
2. **未做 Flyway 版本校验**：`V5__seed_public.sql` 的命名遵循 `V{n}__{name}.sql`，但没跑过 `flyway info` 确认 checksum 与 V1–V4 的兼容性。
3. **未做接口联调**：`GET /public/knowledge-points`、`/public/questions` 等只读端点的返回是否与本批数据字段一一对应，未起服务验证（本对话不负责后端实现）。
4. **未做 embedding**：`public_question.embedding` 全部留空（V3 该列可空，HNSW 索引 `WHERE embedding IS NOT NULL`）。向量化属于后端流水线，不在内容批次范围内。
5. **未签字**：40 题 `verifiedBy='pending'`，本文件不构成任何「已核实」的声明。

## 6. 复跑方法

```bash
# 1) 重新生成（改内容后必须跑）
node docs/public-library/tools/build.mjs
#   [build] knowledge_points.csv 行数 = 32
#   [build] public_questions.csv 行数 = 40
#   [build] 边数 = 11

# 2) 自检（末行必须是「结果：9/9 项通过」，退出码 0）
node docs/public-library/tools/verify.mjs
```

若把 `verifiedBy` 改成签字值后跑步骤 2，第 ④ 项会 `FAIL`——这是**有意为之**的护栏：本脚本校验的是「本批交付时全员 pending」这一状态；签字后请同步修改 `tools/verify.mjs` 第 ④ 项的断言，或把该断言改成白名单，不要直接删检查。
