# agent-todos-043：`noSolutionClaim` 扫到正文里的「无解」，把正确答案判成 `draft`

> 针对：`api-spec v1.40` §3.7（`noSolutionClaim` 的触发范围纪律）+ 实测评测数据 `data/eval/runs/run-2026-12-03T13-17-11.jsonl`。
> 前序：`docs/archive/plans/agent-todos-042.md`（已落地并复核通过）。

## 0. 现象（042 修完后第一次真机复跑，30 题）

`subset-30` 跑批 `run-2026-12-03T13-17-11.jsonl`：判出字母 **29/30**、答对 **29/30**；查库只有 **2 条 `draft`**，但这 2 条性质完全不同：

| 题目 | 期望 | 模型答 | 查库状态 | fail 的规则 | 性质 |
| --- | --- | --- | --- | --- | --- |
| `3349` | C | **C（对）** | `draft` | `noSolutionClaim` | **误伤** |
| `3360` | D | 无字母（结论：选项均不成立） | `draft` | `noSolutionClaim` / `answerUniqueness` / `answerBodyConsistency` | 真错，拦截正确 |

`3349` 的 `gate_report` 原文（`reason`）：

> 结论段声称「无解」，需人工确认： 2. 只盯右段值域为全体实数就认为"总有一个解"，忘记左段在 `$-a>1$` 时无解，导致把零点个数恒当作 2。 3. 把 `$h(0)=1$` 与 `$-a$` 的比…

而被引用的那句话，在 `solution_md` 里的真实位置是**正文的分段讨论**：

> - 若 `$-a>1$`：左段无解（超出其值域 `$(-\infty,1]$`），右段恰有一解，共 1 个零点。

结论段（`## 最终答案`）里并没有写「无解」，答案 `C` 与 `final_answer` 也一致。

## 1. 契约怎么写的（这是实现偏离契约，不是规则设计问题）

`docs/api-spec.md` §3.7 对 `noSolutionClaim` 写的是：

> 该规则命中时**无论定向复核结果如何都落 `draft`**；判定**只读结论段**（同 `solvability` 的触发范围纪律）。

`solvability` 的触发范围纪律（v1.19）更明确：只看解答的**结论段**（`## 最终答案` 起；无该段则取全文末尾 200 字），**不得**对整篇正文做关键词包含匹配。

而 042 之后 `noSolutionClaim` 仍然在看整篇 `solution_md` → 正文里任何一处「无解 / 无正确选项」都会触发，正确率越高的解答越容易命中（它越会分情况讨论）。

## 2. 修法

1. 抽一个共用的「结论段提取」函数 `conclusionSection(String solutionMd)`：从 `## 最终答案` 起，截到下一个 `## ` 或文末；**没有该段时**退化为正文末尾 300 字（比 `solvability` 的 200 字略宽，因为结论段缺失时末尾常带一段收尾语）。
2. `appendNoSolutionClaim` 只在这段文本里匹配关键词表（`无解` / `无正确选项` / `条件彼此不相容` / `不存在这样的` / `题目有误` …），`reason` 里引用命中的**结论段片段**（不再引用正文段落）。
3. 顺手确认 `appendSolvability` 与它共用同一函数（现在两者若各写一份，下次还会漂移）。
4. `answerUniqueness` **不动**：`3360` 的「单选题给出 4 个选项」来自 `final_answer` 的叙述（「(A)(B)(C)(D) 均不能得到…」），按口径 67（答案类规则读 `final_answer`）这个行为是对的，不要去扫正文。

## 3. 判据（四条，缺一不算完成）

1. **单测（正例）**：`3349` 的真实 `solution_md` 作夹具 —— 正文含「左段无解」、结论段干净 → 闸门里**不出现** `noSolutionClaim`（既不是 `pass` 也不是 `fail`，条件不成立整条不出现）。
2. **单测（反例）**：结论段写「本题无正确选项」→ 必须 `fail`；结论段写「不存在这样的函数」→ 必须 `fail`。
3. **真机单题**：`POST /api/questions/3349/retry` + `solve` 之后，该题 `sediment.status` 应为 `pending`（不是 `draft`），且 `gate_report` 里没有 `noSolutionClaim`。
4. **真机跑批**：`node tools/eval/run-eval.mjs --file data/eval/sets/subset-30.jsonl --limit 30` 后，用 `tools/eval/check-gate.ps1` 查库：`draft` 条数 ≤ 1（只剩 `3360` 这类真错），且 `3349` 不再出现在 fail 明细里。

## 4. 不要做的事

- **不要删词表**。「左段无解」这类表述在正文里合法且常见，删词表会把 `3360` 那种真错也放过去。
- **不要把 `noSolutionClaim` 降级成警告**：它拦的是「不可自证的结论」，降级等于放弃这层保护。
- **不要用「答案对就整条规则 pass」绕过**：规则的本意是拦「解析自己说无解」，与答案对错无关；正确做法是收窄**读哪段文本**，不是放宽判定。
