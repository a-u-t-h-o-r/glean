# 待办 041：`answerBodyConsistency` 误伤 1/3 的题（真机 30 题实证）

> 给**后端对话**。这条比 040 的三条更影响「用户能不能看到答案」——它不是抽取问题，是**闸门自己把好答案打回 draft**。

## 1. 现象（真机复跑 subset-30 得到）

2026-12-03 额度恢复后真机重跑 `subset-30`（`data/eval/runs/run-2026-12-03T04-20-04.jsonl`）：

| 指标 | 修前（12-01） | 修后（12-03 真机） |
| --- | --- | --- |
| 判出字母 | 19/30 | **30/30** |
| 答案正确 | 19/30 | **30/30** |
| 短答为空（用户看不到答案） | 3 | **10** ← 变多了 |

10 条被判 `answerBodyConsistency=fail` 的题：`3058 3059 3060 3062 3065 3067 3071 3072 3075 3086`，全部 `status=draft`，`question.short_answer` 被清成 NULL。

## 2. 抽查一条，答案是**完全一致**的，却判 fail

`question 3059`（正确选项 C）：

- `sediment.final_answer`：`选 C：$[-1,+\infty)$`
- `solution_md` 的 `## 最终答案` 段：

```text
选 C：$[-1,+\infty)$

验算：$a=-1$ 时 $g(0)=e^0+0-1=0$，且右段另有唯一零点，共 2 个；$a=0$ 时……
```

两者第一行逐字相同，仍判 fail。

## 3. 根因（代码行）

`demo/src/main/java/com/glean/service/GateService.java`：

- `appendAnswerBodyConsistency(...)`（`:433`）：`String section = answerSection(draft.solutionMd());` → `normalizeAnswer(section).equals(normalizeAnswer(draft.finalAnswer()))`。
- `answerSection(...)`：从**最后一个** `## 最终答案` 之后一直截到下一个 `\n## ` 或文末 —— **把「验算」「补充说明」「来源」这些段落全算进了答案段**。
- 而提示词要求在答案段里写验算（P1 的「验算不恒等先怀疑自己」），于是**凡是在答案段写了验算的解答，必然判 fail**。

也就是说：这条规则的实际语义是「答案段里除答案外不许有任何别的内容」，与提示词要求直接冲突。

## 4. 修法（两种，建议 A）

**A. 只取答案段的「首个非空段落」**：`answerSection` 之后按空行切段，取第一段非空文本；再过滤以 `验算` / `检验` / `说明` / `注` / `来源` 开头的行。

**B. 语义比较代替字面比较**：把两侧都归一化到「字母 + 数值/区间」，只比这些。

建议 A（改动小、可解释、不引入新判据）。同时保留 `finalAnswerWellFormed` 的形态检查（那条是对的）。

## 5. 判据

1. 单测：正文答案段写成
   ```text
   ## 最终答案
   选 C：$[-1,+\infty)$

   验算：……
   ```
   且 `final_answer` = `选 C：$[-1,+\infty)$` → 规则必须 **pass**。
2. 单测：答案段写 `选 B：$x=2$` 而 `final_answer` = `选 C：$x=3$` → 必须 **fail**（不能为了让 ① 过而把规则废掉）。
3. 真机复跑 subset-30：`answerBodyConsistency=fail` 从 10 条降到 ≤1 条，`short_answer` 为空从 10 条降到 ≤1 条。
4. 存量数据：`sediment` 里因这条规则被清空 `short_answer` 的行，不需要回填（原图/正文还在，用户重新确认即可）。

## 6. 顺带记录：离线重放不能替代真机

`docs/archive/records/eval-001.md` 早前写的「修后 25/30」是**离线重放**（把旧模型输出套新抽取规则），它的判据是 `graded>=25 && correct>=23`，**不经过 `GateService` 的最终裁决**，所以看不到这 10 条被闸门清空的事实。以后凡是评测，必须走真机 `POST /api/pages → solve → GET question`。

## 7. 一句话

> 抽取缺陷修好了（字母 19→30），但新加的 `answerBodyConsistency` 把「写了验算的正确答案」全判成不一致，**10/30 的题用户看不到答案**。这条不改，作品集里不能报 30/30。
