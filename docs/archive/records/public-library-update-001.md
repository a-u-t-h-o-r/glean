# public-library-update-001 — A47：自检第 ④ 条改判与 verifiedBy 字面统一

> 版本：v1.0（2026-11-22）｜触发：`docs/agent-todos-009.md` §4.3 **A47**
> 依赖口径：`docs/public-library-spec.md` §5、`docs/public-library-review-workflow.md` §4、agent-todos-009 §5 **冻结口径 35**
> 规则：**本文件只补不改**。`README.md` / `verify.md` / `public-questions-001.md` / `review-packet.md` 正文一律维持原样，凡与本文件不一致处，以本文件为准。

---

## 0. 一句话结论

A47 已完成：`tools/verify.mjs` 第 ④ 条从「verifiedBy 全等于 pending」改为「verifiedBy ∈ {assumed, verified} 且无遗留 pending」；权威源（两份 CSV + 生成器 + V5）的**字面**由 `pending` 统一为 `assumed`，**含义不变**（都是「有出处、未经所有者签字」）。
复跑结果：`结果：9/9 项通过`，`exit=0`，输出中不再出现「全部 pending」。

---

## 1. 改了什么（逐文件逐行）

| 文件 | 位置 | 改前 | 改后 | 为什么 |
|---|---|---|---|---|
| `docs/public-library/tools/verify.mjs` | `:19` | 无 | `const VERIFIED_STATES = new Set(['assumed', 'verified']);` | 判据白名单；`pending` 从此不是合法值 |
| `docs/public-library/tools/verify.mjs` | `:112` | 无 | `const distStr = (provs) => {...}` | 让 ④ 直接打印 `{assumed:40}` / `{assumed:28, verified:12}` |
| `docs/public-library/tools/verify.mjs` | `:130` | `if (p.verifiedBy !== 'pending') bad.push('verifiedBy 不是 pending: …')` | `if (!VERIFIED_STATES.has(p.verifiedBy)) bad.push('verifiedBy 不在 {assumed, verified}: …（实际值）')` | 判据改「无遗留 pending」，不写「全等于某值」（冻结口径 35）；签字后部分变 `verified` 不应判失败 |
| `docs/public-library/tools/verify.mjs` | `:137` | 用例名 `…、verifiedBy 全部 pending` | 用例名 `…、无遗留 pending`；明细改为 `verifiedBy 分布 {assumed:40}，无遗留 pending` | 与 A47 要求的用例名一致 |
| `docs/public-library/tools/verify.mjs` | `:262–263` | `未复核题占比 = 40/40 = 100%（verifiedBy 全部 pending）` | `复核状态 = 推定(assumed) 40/40（100.0%）｜已签字(verified) 0/40` + `未复核占比（assumed / 全部）= 40/40 = 100.0%（无遗留 pending）` | 统计行同步（A47 明确点名 `:246`，目录重构后位置为 `:262–263`） |
| `docs/public-library/tools/data-calc.mjs` | `:10`（`:3` 注释同步） | `verifiedBy: 'pending'` | `verifiedBy: 'assumed'` | 权威源字面统一（见 §2） |
| `docs/public-library/tools/data-linalg.mjs` | `:10`（`:3` 注释同步） | 同上 | 同上 | 同上 |
| `docs/public-library/tools/data-prob.mjs` | `:10`（`:3` 注释同步） | 同上 | 同上 | 同上 |
| `docs/public-library/tools/build.mjs` | `:74` | `-- 生成来源：docs/public-library/draft/tools/build.mjs…` | `-- 生成来源：docs/public-library/tools/build.mjs…` | 旧 `draft/` 路径在目录重构后已失效，属顺手纠错 |
| `docs/public-library/tools/build.mjs` | `:79–80` | `-- 全部题目 provenance.verifiedBy = 'pending'，未复核前不得…` | `-- 全部题目 provenance.verifiedBy = 'assumed'（A47：出处可核、未经所有者签字），` / `-- 未签字前不得当作权威题解对外承诺；签字后由复核回写改为 'verified'。` | 让 V5 头注释与数据一致 |
| `demo/src/main/resources/db/migration/V5__seed_public.sql` | 全文重生成（`demo/src/main/resources/db/migration/V5__seed_public.sql:7-8` 为注释） | 40 处 `"verifiedBy": "pending"` | 40 处 `"verifiedBy": "assumed"` | 由 `build.mjs` 重生成，非手改 |

**检查项数量未减少**：仍是 9 项（①–⑧ + 附加 aliases），未删任何判据。

---

## 2. 为什么 CSV 也必须改（不是「顺手一并改」）

1. **A43 直接改了库**：agent-todos-009 §0 记录 `UPDATE 40` → 库内 40 行全为 `assumed`；而 `docs/public-library-review-workflow.md` §4 的硬规则是「**先改 CSV 再生成 SQL，不允许只改库**」。库改了、源没改，就留下源/库字面漂移——下一次任何人跑 `build.mjs + verify.mjs`，或重放 V5 种子，都会把库拉回 `pending`。
2. **A47 的验收就是 `verify` 退出码 0**，而 `verify.mjs` 的唯一输入是 CSV。不改 CSV，④ 必然 FAIL。
3. **这是字面统一，不是数据状态迁移**：`pending` 与 `assumed` 在本库里同义（有出处、未经所有者签字），本批**没有产生任何一次签字**，`verified` 仍为 0/40。
4. 冻结口径 35：`assumed` 是**有意的数据状态**，自检判据写「无遗留 `pending`」、不写「全等于某值」——新判据即照此落地。

---

## 3. 复跑证据（2026-11-22，本机，原样摘录）

```
node docs/public-library/tools/build.mjs
[build] knowledge_points.csv 行数 = 32
[build] public_questions.csv 行数 = 40
[build] 边数 = 11
[build] SQL 写入 = D:\javaspace\Agent\Glean\demo\src\main\resources\db\migration\V5__seed_public.sql
```

```
node docs/public-library/tools/verify.mjs
PASS  [①] code 全库唯一、命名规则合规、父前缀链成立
PASS  [②] level=3 点 100% 至少 1 题、level 1/2 点 0 题、单点 ≤2 题
PASS  [③] 判断题与知识点的 subject 相同且只挂 level=3
PASS  [④] provenance 五键齐全、source/verifiedBy 必填、无遗留 pending
      40 题 provenance 齐全，verifiedBy 分布 {assumed:40}，无遗留 pending，涉及 36 个不同出处
PASS  [⑤] stem/solution 无 \(...\)/\[...\]，$$ 不跨行断开，行内 $ 成对
PASS  [⑥] is_active 全 true、无 DELETE/DROP、事务成对
PASS  [⑦] SQL 可重复执行（点 code upsert；边 PK DO NOTHING；题 md5(stem_md) 判重）
PASS  [⑧] CSV ↔ SQL 交叉核对：知识点/题干/出处一致（本机无 PG，未做真实迁移执行）
PASS  [附加] level-3 点 aliases ≥2 条、名词性短语 ≤8 字

知识点 32 行（章 3 / 节 9 / 点 20），题 40 道，边 11 条，出处 36 处
成熟度（≥1 道可迁移标杆题的 level-3 点占比）= 20/20 = 100.0%
复核状态 = 推定(assumed) 40/40（100.0%）｜已签字(verified) 0/40
未复核占比（assumed / 全部）= 40/40 = 100.0%（无遗留 pending）
结果：9/9 项通过
exit=0
```

补充核对：

| 项 | 值 |
|---|---|
| V5 中 `assumed` 出现次数 | 41（40 条 provenance + 1 行注释） |
| V5 / 两份 CSV 中 `pending` 出现次数 | 0 |
| 文件大小 | `knowledge_points.csv` 10397 B、`public_questions.csv` 40200 B、`V5__seed_public.sql` 57152 B（`pending`→`assumed` 同为 7 字符，字节数不变） |

---

## 4. 本文件取代的旧表述（旧文不改，按此读）

| 旧文档位置 | 旧写法 | 现读法 |
|---|---|---|
| `docs/public-library/README.md:15` | 「未复核题 40/40 = 100%｜`provenance.verifiedBy` 全为 `pending`」 | 全为 `assumed`（同义：未签字） |
| `docs/public-library/README.md:18` | 「40 题全部处于 `verifiedBy='pending'`」 | `verifiedBy='assumed'` |
| `docs/public-library/README.md:134` | 「`verifiedBy='pending'` = 尚无人工逐题对照教材确认」 | 状态名为 `assumed`，语义不变 |
| `docs/public-library/README.md:137` 及 §4 表 40 行的状态列 | `pending` | `assumed`（表内题号、出处、难度均不变） |
| `docs/public-library/verify.md:41` | ④ 用例名「…、verifiedBy 全部 pending」 | 「…、无遗留 pending」 |
| `docs/public-library/verify.md:56` | 「未复核题占比 = 40/40 = 100%（verifiedBy 全部 pending）」 | 见 §1 的 `:262–263` 两行新输出 |

`docs/public-library/public-questions-001.md`（Q-01…Q-06）与 `docs/public-library/review-packet.md`（40 块）**不受影响**，无需重读：前者是契约缺口，后者不含 `verifiedBy` 字段。

---

## 5. 明确没有动的东西

- **题目内容零改动**：`stem_md` / `solution_md` / `answer` / `method_md` / `pitfalls_md` / `difficulty` / `provenance.source、url、page、year` 一字未改；`review-packet.md` 与本批 CSV 的题干答案仍逐条一致（`build-review-packet.mjs` 的三重断言在任何一次重跑中都会再验一遍）。
- **规模不变**：知识点 32 行（章 3 / 节 9 / 点 20）、题 40 道、PREREQ 边 11 条、`is_active` 全 `true`、成熟度 20/20 = 100.0%。
- **未改既有文档**：`docs/public-library-spec.md`、`docs/api-spec.md`、`PRD-产品功能蓝图.md`、`docs/public-library-review-workflow.md`、`README.md`、`verify.md`、`public-questions-001.md`、`review-packet.md` 均未编辑。
- **未改迁移与代码**：V1–V4 未动；`web/` 与 `demo/src/` 下的 Java 未动；本批唯一重写的 SQL 是 V5（本对话自己产出的种子文件），且由 `build.mjs` 生成、非手改。
- **未连接数据库**：库侧 `assumed` 由 A43 完成；本批只保证权威源与之字面一致（本机无 psql、docker daemon 在沙箱内不可达，无法真库复核）。

---

## 6. 仍然待拍板（口径未变，只是重申）

| 编号 | 事 | 谁拍 |
|---|---|---|
| Q-01 | `public_question` 缺 `(knowledge_point_id, md5(stem_md))` 唯一索引（V6 建议已写在 `docs/public-questions-001.md`） | 后端/产品 |
| Q-03 | 教材类出处能否只凭「书名+章节号」记「通过」（`url`、`page` 目前 40/40 为 null） | 所有者 |
| Q-05 | 边方向 `from=前置、to=后继` 未写入 V3 与 spec | 产品 |
| 9 组 | `review-packet.md` 的「组内按 stem_md」与「题号顺 CSV」冲突（LIMIT.EQUIV、LIMIT.ONEX、DIFF.CHAIN、INT.AREA、LINALG.SYS.SOLVE、PROB.BASIC.BAYES、RV.NORMAL、RV.FUNC、NUM.EXPECT） | 复核方/流程所有者 |
| 回写 | 所有者勾完后仍按 `docs/public-library-review-workflow.md` §4 走（先 CSV、再逐行 `WHERE id=…` 增量 SQL），届时 `assumed → verified` | 维护者执行 |

---

## 7. 复查入口

```powershell
cd D:\javaspace\Agent\Glean
node docs/public-library/tools/build.mjs
node docs/public-library/tools/verify.mjs      # 末行应为「结果：9/9 项通过」，$LASTEXITCODE = 0
```

人工抽查建议（各 10 秒）：

1. `grep -c pending docs/public-library/*.csv demo/src/main/resources/db/migration/V5__seed_public.sql` → 全为 0。
2. `Select-String -Path docs/public-library/tools/verify.mjs -Pattern "⑤|无遗留 pending|VERIFIED_STATES"` → 确认判据与用例名。
3. 打开 `review-packet.md` 任取一块，把「题干/答案/出处」与 `public_questions.csv` 同题号行比对，应逐字一致（本批未动内容，这一条应恒成立）。

---

## 8. 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-11-22 | 首版：A47 落地（verify ④ 判据 + 用例名 + 统计行）、`verifiedBy` 字面 `pending → assumed` 的源侧同步与理由、复跑证据、被取代的旧表述清单、待拍板事项重申 |
