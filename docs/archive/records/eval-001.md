# eval-001：独立测试集（subset-30）修复前后的对比

> 对应修复单：`docs/archive/plans/agent-todos-040.md`（缺陷 A/B/C）。
> 本文只记录**可复现的数字与口径**，不重复代码细节。

## 1. 结论先行

| 指标 | 修前（真机 12-01） | 修后（真机 12-03） | 修后（离线重放，参照） |
| --- | --- | --- | --- |
| 判出字母 | 19 / 30（63.3%） | **30 / 30（100%）** | 25 / 30 |
| 答对 | 19 / 30 | **30 / 30** | 23 / 30 |
| 答案文字对但落不到字母 | 10 | **0** | 1（[24]） |
| 短答为空（用户看不到答案） | 3 | **10** ← 见 §9 | 3 |
| 切题（一道题切成两道残题） | 0（脚本临时压空行规避） | **0（脚本已去掉规避，30/30 单题）** | 0 |
| 自称「选项有误」的题 | 未被闸门拦下 | **[14] 由 `noSolutionClaim` 拦下** | 同左 |
| **被自家闸门误伤**（`answerBodyConsistency=fail` → `short_answer` 清空、落 `draft`） | — | **10 / 30** | 未覆盖 |

**读法**：抽取与切题两条缺陷确实修好了（字母 19→30、切题 30/30 单题），但同批真机跑暴露了新问题——`answerBodyConsistency` 把「答案段里写了验算」的题全判成不一致，**10/30 的题用户实际看不到答案**（见 §9 与 `agent-todos-041.md`）。所以**产品口径的可用率是 20/30，不是 30/30**；在 041 修完前，对外不要报 100%。

## 2. 数据集

- 文件：`data/eval/sets/subset-30.jsonl`，30 条，AGIEval `gaokao-mathqa/test` 均匀抽样，30 个不同来源（2008–2022）。
- 每题字段：`i`、`question`、`options`（四项，形如 `(A)$\frac{1}{2}$`）、`label`（正确字母）、`source`、`explanation`（官方解析，未进入模型上下文）。
- 答案分布：A5 / B9 / C8 / D8。
- 基线跑：`data/eval/runs/run-2026-12-01T14-18-57.jsonl`（30 题，约 3 分钟，全程无异常）。

## 3. 污染（contamination）风险

- `gaokao-mathqa` 是**公开高考试题**，模型预训练语料很可能见过原题，因此这里的「答对率」**不能等同于泛化能力**，只能用于**同数据、同模型的前后对比**。
- 本轮的对比对象是**离线重放**：把基线跑里的模型输出（`finalAnswer` / `solutionMd`）套上新的抽取规则，因此**模型输出这一侧完全一致**，差异全部来自抽取与闸门；这也是唯一能把「改抽取」与「模型随机性」分开的做法。
- 真机重跑（新抽取 + 新模型调用）**本轮未完成**，因为上游额度耗尽，见 §6。

## 4. 修后数字的取得方式（离线重放）

`demo/src/test/java/com/glean/m2/ShortAnswerReplayTest.java`：

1. 读 `subset-30.jsonl` 与基线 `run-2026-12-01T14-18-57.jsonl`（任一缺失则 `Assumptions` 跳过，CI 无这两个文件时不算失败）。
2. 用与真实建页一致的文本形态（题干 + 换行 + 每题选项各占一行）喂 `TextQuestionSplitter` 与 `ShortAnswerExtractor`。
3. 评分口径**逐条照抄** `tools/eval/run-eval.mjs` 的 `lettersOf` / `optionLetterOf`，保证两次数字可比。
4. 判据：`graded >= 25`、`correct >= 23`、残留集合为空（白名单 `[24]`）；同时断言「短答为空 ⇒ `finalAnswerWellFormed` fail」「自称选项有误 ⇒ `noSolutionClaim` fail」——用真实 `GateService` 跑，不是纸面声明。

实测输出：

```text
split: 30/30 单题 []
重放: 判出字母 25/30，答对 23（修复前 19/30、答对 19）；
答案为空的题 [25, 27, 29]（由 finalAnswerWellFormed 拦下）、
自称选项有误的题 [14]（由 noSolutionClaim 拦下）、
真实残留 [24]
```

## 5. 逐条判据

### 5.1 缺陷 A（选项行正则不认 `(A)`）

- 单测：`demo/src/test/java/com/glean/m2/ShortAnswerExtractorTest.java` 覆盖 `(A)$x$` / `（A）x` / `A.x` / `A、x` / 四个选项挤一行。
- 重放：判出字母 19 → **25**（`optionTable` 现在能解析 AGIEval 版式）。
- 真机抽查（假上游，零费用）：文本页 `1. 求 $\lim_{x\to 0}\frac{\sin 3x}{x}$ 的值，则结果为 (A)$1$ (B)$2$ (C)$3$ (D)$4$` → `GET /api/questions/3057` 的 `shortAnswer` 为 **`"A"`**（单个字母）。
- 未达标说明：目标 ≥28/30 没到，缺口 5 条 = [25]/[27]/[29] 解答本身没有答案段（由 `finalAnswerWellFormed` 拦下）+ [14] 模型自陈「选项有误」（由 `noSolutionClaim` 拦下）+ [24] 模型把解答写断（无结论，抽取侧无解，白名单保留）。

### 5.2 缺陷 B（空行把选项块切成第 2 题）

- 单测：`demo/src/test/java/com/glean/m2/TextQuestionSplitterTest.java` 五例（`A.` 与全角 `（A）` 都并回上一题、两道完整题仍是两题、行首编号逻辑不变、空正文返回空）。
- 重放：`split: 30/30 单题 []`——30 条题面全部切成 1 题（修前脚本必须压空行才成立）。
- 脚本侧规避已删：`tools/eval/run-eval.mjs` 不再 `replace(/\n\s*\n+/g,'\n')`。

### 5.3 缺陷 C（`noSolutionClaim` 漏「选项设置有误」）

- 词表扩充 9 条：`无正确选项` / `没有正确选项` / `选项设置有误` / `选项有误` / `四个选项均不成立` / `选项均不成立` / `题目有误` / `题干有误` / `题目条件有误`。
- 单测：`NoSolutionClaimTest#optionSetIsWrongClaimFails`。
- 真数据：[14]（基线里闸门无该规则）在重放中由 `noSolutionClaim` fail 拦下。

### 5.4 两条附带发现的处置

- **[16]**（选项本身是抽取错字 `(D) 3 或`，模型答 `a_1=3`）：现在靠「纯数值候选 + 选项形态前缀匹配」落到 D。这依赖 OCR 错字兜底，属**猜测性**规则，代码里加了「后缀不含数字」的守卫避免 `1` 误命中 `12`；若产品不接受这类猜测，需改回 null 并放宽判据。
- **[24]**：模型把解答写断（无结论）。抽取侧无解，只能靠 `finalAnswerWellFormed`/`noSolutionClaim` 兜住，本轮以白名单保留。

## 6. 真机重跑已完成（2026-12-03，额度恢复后）

- 12-02 那次真机重跑被上游额度耗尽挡住，30 题全部 `no_letter`、`llm_call_log` 记 `GLEAN-3005`，上游原文：
  `HTTP 403 insufficient_quota / Free quota exhausted`。**这不是代码缺陷**（403 被 `mapUpstreamError` 归到默认「超时」文案，属文案粗糙）。
- 12-03 额度恢复后按 §7 第 2 条重跑，**真机结果已进 §1 第二列**（`data/eval/runs/run-2026-12-03T04-20-04.jsonl`，30 题约 4 分钟，无异常，模型确认为 `deepseek-v4.1-flash`，每题 `tokens_in≈1100`）。

## 7. 复现命令

```powershell
# 1. 单测 / 重放（离线，无需额度）
cd D:\javaspace\Agent\Glean\demo
$env:JAVA_HOME='C:\Users\admin\.jdks\ms-21.0.13.0.2-1'
.\mvnw.cmd -B test -Dtest=ShortAnswerReplayTest     # 重放数字
.\mvnw.cmd -B test                                   # 全量 108 例（GLEAN_DB_TESTS 未开时 12 例跳过）

# 2. 真机重跑（需可用额度）
cd D:\javaspace\Agent\Glean
node tools\eval\run-eval.mjs --file data\eval\sets\subset-30.jsonl --limit 30

# 3. 真机抽查短答形态（假上游，零费用）
node demo\.tmp\exp\round040-live2.mjs
```

## 8. 回归

| 项目 | 结果 |
| --- | --- |
| `mvnw -B test` | **108 / 0 / 0 / 12 skipped**（`GLEAN_DB_TESTS` 未开） |
| `smoke-m1.mjs` | **85 / 85** |
| `smoke-m1-edge.mjs` | **27 / 27** |
| jar | `demo/target/glean.jar` 50,766,065 B |

`smoke-m1` / `smoke-m1-edge` 在 8080 的**新 jar** 上跑（`--spring.profiles.active=local,local-fake`）。

## 9. 真机跑暴露的第四个缺陷：`answerBodyConsistency` 误伤 10/30（待办 041）

真机 30 题里有 **10 条**被判 `answerBodyConsistency=fail`，随后 `question.short_answer` 被清成 NULL、`sediment` 落 `draft`：

```text
3058 3059 3060 3062 3065 3067 3071 3072 3075 3086
```

抽查 `question 3059`（正确选项 C），**两边逐字相同却被判不一致**：

- `sediment.final_answer` = `选 C：$[-1,+\infty)$`
- `solution_md` 的 `## 最终答案` 段第一行 = `选 C：$[-1,+\infty)$`，紧接着是 `验算：……`

根因在 `demo/src/main/java/com/glean/service/GateService.java`：

- `answerSection(...)` 从 `## 最终答案` 一直截到下一个 `\n## ` 或文末 → **把「验算」段落也算进答案段**；
- `appendAnswerBodyConsistency(...)`（`:433`）用整段归一化文本与 `final_answer` 做**等值**比较。

而提示词本身要求「验算」写进答案段（P1 的「验算不恒等先怀疑自己」）→ **凡是按提示词写了验算的题，必然 fail**。这不是个案，是规则与提示词互相打架。

修法与判据见 `docs/archive/plans/agent-todos-041.md`（建议：只取答案段首个非空段落，并过滤 `验算/检验/说明/注/来源` 开头行）。

**对作品集的影响**：在 041 修完并复跑之前，能对外报的数字是「**30/30 判出字母、20/30 用户可见且正确**」，不是 100%。

## 10. 041 修复后的复跑（2026-12-03 13:05，本节为追加记录）

`agent-todos-041`（`answerBodyConsistency` 按段落扫描 + 过滤验算/说明等噪音行 + 字母冲突优先）修完后，用同一份 `subset-30` 复跑：

| 指标 | 041 前（12-03 04:20） | **041 后（12-03 05:03）** |
| --- | --- | --- |
| 判出字母 | 30 / 30 | **30 / 30** |
| 答对 | 30 / 30 | **28 / 30（93.3%）** |
| 被闸门判 `fail` 的题（查库） | 10 | **4（全部是正确答案）** |
| `short_answer` 被清空（查库） | 10 | **2** |
| 总耗时 | 4 分钟 | 4 分钟（7 s/题） |

跑批文件：`data/eval/runs/run-2026-12-03T05-03-07.jsonl`（30 条）。

**仍存在的 4 条误伤（均为正确答案，已开 `agent-todos-042`）**：

- `3224` `answerBodyConsistency=fail`：`final_answer` 写成 `B（3 盏）`，`answerLetter` 解析不出字母；
- `3220` `answerBodyConsistency=fail`：正文答案段是叙述句（「正确变换为：…」），与「选 D（…）」核心文本天然不可比；
- `3230` / `3232` `answerOptionConsistency=fail`：选项原文用 `\frac`、答案用 `\dfrac`，归一化未把两者视为同一。

**口径提醒（本轮踩到的测量陷阱）**：`run-eval.mjs` 原本在 `done` 就立刻读题目详情，而沉淀流水线是异步的，此时 `gateReport` 还是空的 → 脚本会报「闸门 0 误伤、短答非空」，与查库结果（4 条 fail / 2 条空）矛盾。评测脚本已改为「等 `gateReport` 落库（≤90 s）再读」，并新增 `gateWaitMs` 字段；**今后一切闸门数字以查库为准，不以脚本回执为准。**

**作品集口径（当前可用）**：判出字母 30/30、答对 28/30、用户能看到答案 28/30、能进个人库 24/30。

## 11. 042 复核（12-03 21:17 跑批）与 §10 的一处更正

042 修完后同一份 `subset-30` 再跑一次（`data/eval/runs/run-2026-12-03T13-17-11.jsonl`，30 条，3 分钟、6 s/题）：

| 指标 | 041 后（12-03 05:03） | **042 后（12-03 21:17）** |
| --- | --- | --- |
| 判出字母 | 30 / 30 | **29 / 30** |
| 答对 | 28 / 30（93.3%） | **29 / 30（96.7%）** |
| 查库：被闸门判 `fail` 的题 | 4（全部是正确答案） | **2（1 条真错 + 1 条误伤）** |
| 查库：`short_answer` 为空 | 0 | **1（真错那条）** |
| 查库：`sediment.status` 分布 | — | `pending` 28 / `draft` 2 |
| 总耗时 | 4 分钟 | 3 分钟 |

**042 修掉的三类误伤已确认消失**：`3220`（叙述式答案）、`3224`（`B（3 盏）` 前缀）、`3230`/`3232`（`\dfrac` 与 `\frac` 等价）在 13:17 这批里都没再出现。

**新的 2 条（性质不同，别混为一谈）**：

- `3360` **真错**：结论写「(A)(B)(C)(D) 均不能得到 `$C_2$`，本题按题面选项**无正确选项**」，期望 D。三条规则同时 fail、落 `draft` —— **这是闸门该做的事**，不是缺陷。
- `3349` **误伤**：答案是 C 且判对，但 `noSolutionClaim` 命中了正文分段讨论里的「若 `$-a>1$`：左段无解」→ 落 `draft`。契约 §3.7 写明该规则「只读结论段」，实测读的是全文 → 已开 `docs/archive/plans/agent-todos-043.md`。

**§10 的测量说明更正（我上一版写错了）**：上一节说「评测脚本已改为等 `gateReport` 落库（≤90 s）再读」——**这个做法是错的**。`GET /api/questions/{id}` 的响应里**根本没有** `gateReport` 字段（实测字段只有 `id/pageId/orderIndex/subject/stemMd/stemBlocks/solveState/errorMessage/createSource/mergedFrom/latestSessionId/sedimentId/createdAt/shortAnswer`），闸门明细挂在 `sediment` 上。该补丁只会让每题空等 90 s（实测 96 s/题），已回滚。

替代方案：新增 **`tools/eval/check-gate.ps1`** —— 按跑批文件里的 `questionId` 直接查库，输出「短答空数 / sediment 状态分布 / 规则 fail 汇总 / 逐题明细」。用法：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File tools/eval/check-gate.ps1 -Run data/eval/runs/run-2026-12-03T13-17-11.jsonl
```

（脚本必须存成 **UTF-8 with BOM**，否则 PowerShell 5.1 按 ANSI 读中文，here-string 解析会碎。）

**作品集口径（042 后，当前可用）**：判出字母 **29/30**、答对 **29/30（96.7%）**、用户能看到答案 29/30、能进个人库（`pending` 及以上）**28/30**。043 修完后 `3349` 应回到 `pending`，届时口径为 29/29 可用。

## 12. 043 + 044 复核（12-03 22:21 跑批）：闸门误伤清零

043（`noSolutionClaim` 收窄到结论段）与 044（`answerOptionConsistency` 的归一化补全 + 抄完选项后补话的护栏）落地后，后端给了一次真机跑批；**我不重复跑，只按「查库为准」核对那份跑批**。

| 指标 | 043 后（12-03 13:41） | **044 后（12-03 14:21，`run-2026-12-03T14-21-49.jsonl`）** |
| --- | --- | --- |
| 判出字母 | 30 / 30 | **30 / 30** |
| 答对 | 29 / 30 | **29 / 30（96.7%）** |
| `short_answer` 为空 | 0 | **0** |
| 查库 `sediment.status` | `pending` 28 / `draft` 2 | **`pending` 29 / `draft` 1** |
| `noSolutionClaim=fail` | 0 | **0** |
| `answerOptionConsistency=fail` | 2（3378 / 3390） | **0** |
| `answerBodyConsistency=fail` | 0 | **0** |

**我核到的证据（`docker exec demo-db psql`，不是转述）**：

- 跑批文件 `data/eval/runs/run-2026-12-03T14-21-49.jsonl` 30 行、`question 3525–3554`；查库该 30 题：`pending 29 / draft 1`、`short_answer` 为空 **0**；规则 fail 只有 `confidence` ×1 与 `solvability` ×1。
- 唯一 `draft` 是 `3537`：`confidence 0.55 < 0.65` + `solvability` 复核认为题面条件足够而解析声称不足 —— **内容判定，不是归一化误伤**。
- 唯一错答 `3554`（期望 B、模型给 A）：沉淀仍是 `pending`，因为闸门不判对错（口径写在 `api-spec` §3.7 与 README）。
- `3378` 复解 → `sediment 602` = `pending`、`answerOptionConsistency` fail **0**；`3390` 复解 → `sediment 615` = `draft`，但它的 fail 是 `confidence`/`solvability`/`answerUniqueness`（内容），`answerOptionConsistency` fail **0** —— 与 043 回执 §5.1 的两条误伤一一对应。

**043 的口径改法值得记一笔**：`conclusionSection` 不是简单「取全文末 300 字」。`3349` 的结构是 `无标题引言 → ## 分步解析 → ## 涉及的考点 → ## 易错点`，**没有「最终答案」段**，而「左段无解」恰好出现在「易错点」；所以顺序是：① 有 `## 最终答案` 就截到下一个 `## `；② 没有则**先切掉末尾辅助小节**（考点/易错/误区/来源/备注/补充说明/延伸/复习提），③ 再取**最后一个非空段落**，④ 超过 300 字才截尾。`solvability` 与 `noSolutionClaim` 现在共用这一个函数，不再各写一份。

**044 的护栏（我最看重的一条）**：抄完选项再补一句话的放宽，必须同时满足「较短一侧 ≥12 字」且「前缀之后第一个字符不是 ASCII 字母/数字/小数点」；反例是 OCR 错字 `3 或` vs `3 盏`，短选项一律不豁免。

**仍未闭合**：① 题面选项本身是 OCR 错字（`3 或`）时仍判 fail 落 `draft`，属「无法核对」而非「不一致」，是否改 `skip` 需裁决；② 历史 `gate_report` / `short_answer` 一律不回填；③ 契约升到 **v1.41**，把两条一致性规则的归一口径与 `noSolutionClaim` 的结论段口径写进 §3.7（只补语义，不动端点/表/错误码）。