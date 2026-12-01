# 待办 039 —— 评测集与压测（给「作品集数字」用的可执行版）

> 版本：**v1.0**（2026-12-01）
> 目的：产出 4 个可以写进 README 与简历的**可核对数字**，而不是形容词。
> 结论去向：`docs/eval-001.md`（新建）→ 回填 `README.md` §7 与简历。
> 纪律：**不换模型、不改提示词**（否则数字不可比）；每次跑必记 `commit`、模型版本、日期。

---

## 0. 产出清单（做完这一份就够，不要扩项）

| 产出 | 位置 | 判据 |
|---|---|---|
| 4 个数字 | `docs/eval-001.md` | 答案正确率 / 三次一致率 / 闸门漏检率 / 闸门误拦率 |
| 1 条失败样例 | 同上 | 完整证据：题面 + 解答正文 + `final_answer` + `gate_report` 逐条 |
| 压测结论 | 同上 | 单实例 SSE 并发上限 + 首字节 P95 + 整段完成 P95（**不报 QPS**） |
| 成本口径 | 同上 | 每题平均 token 与估算成本（从 `llm_call_log` 聚合） |

---

## 1. 选题（30 道，一次定死）

选题池就是公共库，**40 道里抽 30 道**，按学科/难度分层，避免全是简单题：

```sql
-- 分层抽样：先看分布
select subject, difficulty, count(*) from public_question where is_active group by 1,2 order by 1,2;

-- 固定抽样（不要每次换题，否则前后不可比）：按 id 排序取前 30，记录 id 清单进 eval-001.md
select id, subject, difficulty, left(stem_md, 40) as stem
from public_question where is_active
order by id limit 30;
```

把这份 id 清单写进 `docs/eval-001.md`（**这是评测集的定义**，以后换题等于换考卷）。

---

## 2. 人工核题（这一步不能省，否则分母是错的）

现状：40 道公共题的 `verifiedBy` 全是 **`assumed`**（当初一次性改的，没有真核过）。拿它当 ground truth 等于用没核过的答案评判模型。

规则（顺序不能反）：

1. 逐题人工核 `answer` 对不对（自己算一遍，或在可信资料上对一遍）；
2. 核完**对**的 → 标 `verified`；
3. 核不实 / 题干有歧义 / 答案有多个等价写法的 → **剔除**（`is_active = false`），不进评测集；
4. 30 道里若剔除超过 5 道，说明题库质量问题，先把 `docs/public-library/` 里对应的 CSV 修好再产增量 SQL（回写权威源，别只改库）。

标记与剔除（`verifiedBy` 存在 `provenance` jsonb 里，**没有独立列**）：

```sql
-- 标记已核（幂等）
update public_question
   set provenance = jsonb_set(provenance, '{verifiedBy}', '"verified"'::jsonb, true)
 where id = :id;

-- 剔除（不进评测集，也不出现在公共库列表）
update public_question set is_active = false where id = :id;

-- 核对进度
select coalesce(provenance->>'verifiedBy','assumed') as state, count(*)
from public_question where is_active group by 1;
```

---

## 3. 跑法（固定流程，三次一轮）

对每道题、每轮（共 3 轮）：

1. `POST /api/pages`（multipart，`text=<题面>`、`source=PASTE`，**必须带 `Idempotency-Key`**）→ 拿到 `pageId` 与 `questions[0].id`；
2. `POST /api/questions/{questionId}/solve`（SSE）→ 等到 `done`；
3. 记录：`question.final_answer`、`question.short_answer`、`question.solve_state`、`sediment.status`、`sediment.gate_report`（逐条 `rule/result`）；
4. 三次跑完，把结果落成 CSV（每题 3 行），交给人工判对错（**人判，不是模型判**）。

采集 SQL（跑完一轮后取数）：

```sql
select q.id, q.solve_state, q.short_answer, s.final_answer, s.status, s.gate_report
from question q left join sediment s on s.question_id = q.id
where q.id = any(:ids);
```

---

## 4. 四个数字的定义（口径写死，避免各说各话）

| 指标 | 定义 | 分母 |
|---|---|---|
| **答案正确率** | 三次中至少一次 `final_answer` 与人工核定答案一致（同一题算对）的题数 ÷ 30 | 30 道 |
| **三次一致率** | 三次 `final_answer` 归一化后完全相同的题数 ÷ 30 | 30 道 |
| **闸门漏检率** | 闸门全部 `pass`（或只有可选规则缺失）**但答案错**的题数 ÷ 答案错的题数 | 答案错的题 |
| **闸门误拦率** | 有闸门 `fail` 但答案**对**的题数 ÷ 闸门 `fail` 的题数 | 闸门拦下的题 |

归一化口径（比较前统一做）：去空白、去 `$`、`\frac{a}{b}` → `a/b`、全角转半角、字母统一大写。

**强调**：漏检率是这套系统最该被追问的数字（闸门绿了但答案是错的），它证明闸门不是摆设。

---

## 5. `docs/eval-001.md` 模板

```markdown
# 评测 001（2026-MM-DD）

- 代码版本：`<commit>`
- 模型：求解/复核 `deepseek-v4.1-flash`（thinking disabled）；识图 `qwen3-vl-plus`
- 提示词：`demo/src/main/resources/prompts/*.md`（未修改）
- 评测集：公共库 30 道（id 清单见附录，verifiedBy 全部 `verified`）
- 每题跑 3 次，共 90 次求解

## 结果

| 指标 | 数值 | 口径 |
|---|---|---|
| 答案正确率 | X% (n/30) | 见待办 039 §4 |
| 三次一致率 | Y% (n/30) | 同上 |
| 闸门漏检率 | Z% (n/m) | m = 答案错的题数 |
| 闸门误拦率 | W% (n/k) | k = 闸门拦下的题数 |

## 一条失败样例（完整证据）

题面 / 解答正文（节选）/ `final_answer` / `gate_report` 逐条 / 人工判定的正确答案 / 错在哪一步。

## 成本

每题平均 tokens（输入/输出）与估算成本，取自 `llm_call_log`。

## 已知局限

模型版本漂移、题库规模 30 道偏小、只覆盖数学与计算机网络。
```

---

## 6. 压测（0.5 人日，可与 §1–§5 并行）

- **必须用假上游**：`node demo/scripts/fake-upstream.mjs`（起在 8000，后端用 `local,local-fake` 指向它），否则测的是模型延迟不是你的服务；
- 指标：**单实例**（2C4G、`-Xmx512m`）的 ① SSE 并发连接上限 ② 首字节 P95 ③ 整段完成 P95 ④ 失败率；
- 方法：并发 5 → 10 → 20 → 30 递增，每档 30 次请求，记录四项；
- **不报 QPS**：SSE 是长连接，QPS 没有意义，报并发数与延迟；
- 结论写成一句可核对的话，例如「单实例 2C4G 在并发 20 时首字节 P95 = 180 ms、失败率 0；并发 30 起失败率上升」。

---

## 7. 做完之后的动作

1. 4 个数字回填 `README.md` §7「质量与验收」与简历那一行「评测（待填）」；
2. 数字若难看（很可能）——**照实写**。写「正确率 78%、漏检率 12%」比不写强得多，因为下一句可以接「所以我加了 `answerBodyConsistency` 这条确定性规则把漏检率从 X 降到 Y」，这才是工程能力；
3. 失败样例进技术文，它是最值钱的一节。

---

## 8. 明确不做

- 不做多模型对比（换模型要换提示词，工作量翻倍且与简历无关）；
- 不做自动化判题（人工核 30×3=90 条足够，自动化判数学题本身就是个课题）；
- 不用 Pro 模型（所有者已裁决：正确性靠复核，不靠提档）。
