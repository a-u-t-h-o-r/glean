# agent-todos-042：评测暴露的两条新误伤（LaTeX 别名 / `final_answer` 无前缀）

> 触发：`docs/archive/plans/agent-todos-041.md` 修好后，我用同一份 `subset-30` 真机复跑
> （`data/eval/runs/run-2026-12-03T05-03-07.jsonl`）。结论是 **041 主症状消失**（`short_answer` 被清空 10 → 2），
> 但同时暴露两条**新的确定性误伤**：4 条**正确答案**被判 `fail` 并落 `draft`。
>
> 本单只解决「正确答案被自家闸门误伤」，不涉及模型答错（28/30 里那 2 条错的是模型选错，属能力问题）。

## §0 复跑数字（我自跑，口径与 041 一致）

| 指标 | 修前 12-01 | 041 前 12-03 | **041 后 12-03** |
| --- | --- | --- | --- |
| 判出字母 | 19/30 | 30/30 | **30/30** |
| 答对 | 19/30 | 30/30 | **28/30（93.3%）** |
| 闸门判 `fail` 的题 | — | 10 | **4**（全是正确答案） |
| `short_answer` 被清空 | 3 | 10 | **2** |
| 单题耗时 | ~6 s | ~7 s | 7 s（30 题共 4 分钟） |

统计口径提醒：`run-eval.mjs` 在 `done` 时立刻读 `GET /api/questions/{id}`，此时**沉淀流水线还没跑完**，
所以回执里的 `gateFails` 恒为空、`short_answer` 恒非空。**闸门结论必须等 `sediment` 落库后再查库**，
否则会得到「0 误伤」的假象（041 回执的「0 / 0」就是这么来的）。

## §1 四条证据（全部是正确答案）

| qid | 规则 | `final_answer` | 正文答案段（节选） | 判 fail 的理由 |
| --- | --- | --- | --- | --- |
| 3220 | `answerBodyConsistency` | `选 D（伸缩倍数 $\frac{1}{2}$ 与平移量 $\frac{\pi}{12}$ 数值吻合；标准变换方向为向左平移 $\frac{\pi}{12}$）` | 「正确变换为：把 $C_1$ 上各点横坐标缩短为原来的 $\frac{1}{2}$…」 | 正文段落没有一个与 `final_answer` 的**核心文本**等价（正文是叙述句，`final_answer` 是「选 D（…）」） |
| 3224 | `answerBodyConsistency` | `B（3 盏）` | 「选 B：3 或」 | `answerLetter("B（3 盏）")` 解析不出字母 → 走不到「字母同 + 数值同」这一步 |
| 3230 | `answerOptionConsistency` | `选 C：$\left[\dfrac{27}{4},\ \dfrac{64}{3}\right]$` | — | 选项原文用 `\frac`，答案用 `\dfrac`，归一化没把两者视为同一个 |
| 3232 | `answerOptionConsistency` | `选 A：$\dfrac{1}{9}$` | — | 同上（`\dfrac{1}{9}` vs `\frac{1}{9}`） |

落库后果：4 条 `sediment` 全 `draft`；其中 3220/3224 的 `question.short_answer` 被清成 `NULL`，
**用户在这两题上根本看不到答案**（3230/3232 的 `short_answer` 保留 `C` / `A`，但沉淀进不了个人库）。

## §2 缺陷 E：LaTeX 别名未归一化（`answerOptionConsistency`）

- 位置：`demo/src/main/java/com/glean/service/GateService.java` 的选项原文比对（`answerOptionConsistency` 分支）
  与 `normalizeAnswer(...)`。
- 现象：`\dfrac` 与 `\frac`、`\tfrac`、`\left(`/`\right)`、`\,`、`\;`、`\!`、`\ `、`\quad` 这类**渲染等价**的写法被判成不同内容。
- 建议修法（确定性、零模型成本）：比对前统一替换
  `\dfrac`/`\tfrac`→`\frac`；删除 `\left`、`\right`；删除 `\,` `\;` `\!` `\ ` `\quad` `\qquad`；
  `\cdot`/`\times` 统一成 `*`；`\pi` 保留但去掉前后空格差异；全角/半角逗号与空格统一。
- 判据：
  1. 3230 / 3232 的 `gate_report` 中 `answerOptionConsistency` 由 `fail` 变 `pass`（可用单测直接固化这两条原文）。
  2. **不能因此放过真不同**：构造「选项 `\frac{1}{2}`、答案 `\frac{1}{3}`」用例必须仍 `fail`。
  3. 大小写与全角括号差异不影响判定。

## §3 缺陷 F：`final_answer` 没有「选 X：」前缀时字母解析失败（`answerBodyConsistency`）

- 位置：`GateService.java` 的 `ANSWER_LETTER` 正则与 `answerLetter(...)`。
- 现象：`final_answer` 写成 `B（3 盏）`、`B．3 盏`、`答案为 B`、`故选 B`、`(B) 3 盏` 时解析不出字母 →
  「字母冲突」分支进不去，后面「字母同 + 数值同」也进不去 → 只要正文用叙述句写答案就 `fail`。
- 建议修法：`ANSWER_LETTER` 增补四种前缀形态：`^\\s*(?:选|故选|应选|答案为|答案)\\s*[:：]?\\s*[(（]?([A-D])`、
  `^\\s*[(（]([A-D])[)）]`、`^\\s*([A-D])\\s*[．.、]`、`^\\s*([A-D])\\s*[（(]`（最后一种覆盖 `B（3 盏）`）。
- 判据：
  1. 3224 的 `answerBodyConsistency` 由 `fail` 变 `pass`（单测固化 `B（3 盏）` / `选 B：3 或` 这一对）。
  2. `B（3 盏）` 与正文 `选 C：3 或` 必须仍 `fail`（字母冲突优先）。
  3. `answerLetter` 不得从推导段里抓变量名（例如正文出现 `A=\left\{…\right\}` 时不能把 `A` 当答案字母）——
     这条已有单测 `answerLetterInsideDerivationDoesNotConflict`，扩充正则后必须仍绿。

## §4 3220 的建议处置（与 E/F 不同，属口径问题）

3220 的正文答案是**叙述句**（「正确变换为：…」），而 `final_answer` 是「选 D（…）」。
两边的核心文本天然不可比。三条路：

- **建议**：给 `answerBodyConsistency` 加一条「**字母同即可 pass**」的降级分支——前提是**题面含选项表**
  且两侧都解析出字母且相同；正文没有字母时仍按核心文本比。理由是这一规则的存在意义是「答案段与最终答案不打架」，
  字母一致已足够承担该职能，再要求文本等价会把「叙述式正确答案」全判死。
- 备选：要求提示词把答案段写成「选 X：<选项原文>」单行（与 `final_answer` 同格式），但这是**约束模型**而不是
  修闸门，会把问题推给提示词稳定性，不推荐。
- 不做：把 3220 这类写成数据集缺陷剔除——它是真实用户会遇到的形态。

## §5 一并要改的评测脚本（我这边，不用你动）

`tools/eval/run-eval.mjs` 现在在 `done` 后立刻读题目详情，拿不到异步闸门结果。我会改成
「`done` 后轮询该题 `sediment` 出现（最多 90 s）再读 `gate_report`」，并把 `gate_fail` 与
`short_answer_empty` 两列直接写进 `run-*.jsonl`，免得下一轮又靠人工查库才发现误伤。

## §6 验收汇总（后端交付时照抄）

1. 单测：E 两条原文 + F 两条原文 + 「真不同仍 fail」三条反例，全绿。
2. `gate_report` 里 E/F 两个用例由 `fail` 变 `pass`。
3. 真机复跑 `subset-30`：`answerBodyConsistency=fail` **0 条**、`answerOptionConsistency=fail` **0 条**、
   `short_answer` 被清空 **0 条**（以**查库**为准，不看脚本回执）。
4. 不许为了过判据放宽到「任何字母相同即 pass」——`B` vs `C` 必须仍 `fail`。

## §7 明确不做

- 不回填 12-01/12-03 两批被清空的 `short_answer`（存量回填要单独裁决）。
- 不改 `noSolutionClaim` 词表（这是另一件事，已在 041 验收里确认命中 3197）。
- 不动 `answerUniqueness`（本轮没有它误伤的样本）。
