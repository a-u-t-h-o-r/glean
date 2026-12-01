# closeout-001 前端实施记录 001（B49 + B50：闸门七/八值）

- 针对文档：`docs/closeout-001.md` §2.2 **B49**、§2.3 **B50**、§4.3（前端第 2 批派发语）
- 契约基线：`docs/api-spec.md` **v1.23**（`gate_report.rule` 八值）
- 只记录本轮新增，不改写 `closeout-001.md`
- 记录时间：2026-11-28

## 0. 结论

| 项 | 状态 | 依据 |
|---|---|---|
| **B49** `answerOptionConsistency`（第七值，答案与选项一致） | **完成** | 代码 + 拦截式 **18/18**（含该规则未通过、提示、`选 C：$M=b,\,m=c$` 渲染） |
| **B50** `noSolutionClaim`（第八值，无解断言） | **完成** | 同上，八行场景里第二条新规则也在 |
| B48（队列按 `solveState` 重建 + 3002/3003 软错误） | **无需改动** | 既有实现已满足（回归通过即可），等 A72 落地后自然生效 |
| B51（`splitConfidence < 0.6` 轻提示） | **未开工** | 依赖后端 A83 落库 `split_confidence`，契约已就位但我没有数据可验 |

## 1. 代码改动（4 个文件，全部为可选规则增量）

| 文件 | 改动 |
|---|---|
| `web/src/api/types.ts` | `GateRule` 补 `'answerOptionConsistency'`、`'noSolutionClaim'`（共 8 值）；两处注释升到 v1.23，写明四条可选规则的**语义三分**：指向答案（`answerUniqueness` / `answerOptionConsistency`）、指向题面（`solvability`）、需人工确认（`noSolutionClaim`） |
| `web/src/utils/copy.ts` | `pending` 段加 `answerOptionConsistency: '答案与选项一致'`、`answerOptionConsistencyHint: '指向答案字母，不是题面'`、`noSolutionClaim: '无解断言'`、`noSolutionClaimHint: '模型声称题目无解，需人工确认'`；`sediment` 段加对应 `gateAnswerOptionConsistency(+Hint)`、`gateNoSolutionClaim(+Hint)`，两条 Hint 写成完整句子：「这类失败指向答案字母，不是题面：改答案里的选项字母，或放弃这一题。」「模型声称题目无解，需人工确认：先确认题面是否真的无解，再决定改题面或放弃。」 |
| `web/src/views/PendingView.vue` | `RULE_LABEL` 补两键；`ruleHint()` 补两个分支（`answerOptionConsistency` → 指向答案字母、`noSolutionClaim` → 需人工确认）；`ruleLabel()` 的 `labelOf(...) ?? RULE_LABEL[rule] ?? rule` 兜底**原样保留**（未知规则仍显示枚举值） |
| `web/src/views/SedimentDetailView.vue` | 同上；注释写清 `noSolutionClaim` 与 `solvability` **语义不同**（前者「模型声称无解」，后者「题面条件不足」），避免后人混写 `reason` |

没有新增接口、没有改 `MarkdownView`、没有动 `types.ts:143` 的 `MessageQuality.optionCheck`（三重自检字段，与闸门规则同名不同义）。

## 2. 验收（`web/.tmp/ui-b49b50b.mjs`，拦截式，18/18 PASS）

```
PASS  详情页：闸门八行                                   rows=8
PASS  详情页：出现「答案与选项一致」
PASS  详情页：出现「无解断言」
PASS  详情页：两条新规则均未通过                          （均带「未通过」标签）
PASS  详情页：答案字母提示                                指向答案字母，不是题面
PASS  详情页：无解需人工确认提示                          需人工确认
PASS  详情页：不残留旧规则名                              （无 optionCheck）
PASS  答案卡里有 KaTeX 节点                              katex=3
PASS  答案卡可见文本不含裸美元符                           选 C：M=b,m=c 已渲染
PASS  详情页：四行场景 4 行                              rows=4
PASS  详情页：四行场景不出现新规则
PASS  未知 rule：仍渲染五行                              rows=5
PASS  未知 rule：原样显示枚举值                            futureRule 原样
PASS  待定区：列表可打开
PASS  待定区：八行                                      rows=8
PASS  待定区：含两条新规则
PASS  待定区：两条提示都在
PASS  无页面异常
```

截图：`web/.tmp/shots/b49-detail-eight-rows.png`（详情页八行；「答案与选项一致 · 未通过」与「无解断言 · 未通过」各带橙色说明；`最终答案` 显示 `选 C：M=b, m=c` 公式）、`b50-pending-eight-rows.png`（待定区八行同样带说明）。

示例文案（与截图一致）：

- 答案与选项一致 · **未通过** · 最终答案写「选 C：m=c」，但选项 C 原文是 M=b、m=c；字母与原文不一致 → （这类失败指向答案字母，不是题面：改答案里的选项字母，或放弃这一题。）
- 无解断言 · **未通过** · 结论段声称「该方程无解」，与题面可解性冲突，需人工确认 → （模型声称题目无解，需人工确认：先确认题面是否真的无解，再决定改题面或放弃。）

## 3. 闸门

- `npm run typecheck` exit 0
- `npm run check:copy`「文案检查通过：无裸中文、无禁词」
- `npm run build` `✓ built in 7.21s`（`index-B815w66U.js` 1,099.24 kB / gzip 364.47 kB）

## 4. 真数据待办（依赖后端）

| 项 | 等什么 | 到时候怎么验 |
|---|---|---|
| B49 真数据 | A76 让模型按「选 X：<选项原文>」写答案、A77 把 `sediment 138` 置 draft | 用 `web/.tmp/ui-b49b50b.mjs` 的指针换成真库 `sediment 138`，看第七行 |
| B50 真数据 | A80 的 `noSolutionClaim` 落库、A79 复核改盲 | `sediment 142`（question 1741）复核后应出现第八行「未通过」 |
| B51 | A83 落 `splitConfidence` | 题目卡出现 `splitConfidence < 0.6` 的题时显示「识别可能有误」 |

## 5. 两条实现观察（不影响本轮判据，供后端参考）

1. **闸门 `reason` 是纯文本**：后端把「最终答案写…」这类含选项原文的话直接塞进 `reason`，前端按纯文本渲染，所以 `reason` 里若带 LaTeX 源串（如 `$m=c$`）会原样显示。若希望它在提示里也成公式，需要后端只给文字，或契约新增「reason 允许 Markdown」——本轮不动，避免越权改契约。
2. **可编辑字段（方法/易错点/错因）里的 `$..$` 保持原文**：这三个是 `textarea`，本来就是给用户改写的原文，不做渲染；只有 `题面` / `最终答案` / `解答` 走 `MarkdownView`。这与 frontend-guide 的「编辑区不做富文本」一致。
