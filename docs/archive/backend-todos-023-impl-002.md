# backend-todos-023-impl-002 — 第 2 批（A76 / A77 / A79 / A80 / A81）

> 版本：v1.0（2026-11-28）｜依赖契约：**api-spec v1.23**｜对应待办：`docs/closeout-001.md` §2.2 / §2.3
> 本文只增不改；前序 `docs/backend-todos-023-impl-001.md`（第 1 批 A72/A73）保持原样。

---

## 0. 结论先行

| 项 | 状态 | 一句话 |
|---|---|---|
| **A76** 选择题答案必须抄选项原文 + 新规则 `answerOptionConsistency` | ✅ 完成 | 提示词加纪律；规则只读 `final_answer`，一致 `pass`、不一致 `fail`（落 `draft`）、无法核对则整条不出现并打计数日志 |
| **A77** `sediment 138` 置 `draft` + 追加 fail 行 | ✅ 完成 | 138 由 `pending`(4 行) → `draft`(5 行)，其余行 md5 完全未变 |
| **A79** 复核改盲（只传题面、独立求解、输出 `answer`） | ✅ 完成 | `check(...)` 去掉 `solutionMd` 形参；提示词角色改「独立解题员」 |
| **A80** 新增第八值 `noSolutionClaim` | ✅ 完成 | 只读结论段；命中「无解/自相矛盾/…」→ `fail` → `draft` |
| **A81** 验算不恒等先重算自己（≤2 轮） | ✅ 完成 | 提示词纪律；真上游 5 次求解未出现提前「无解」 |
| 第 3 批 A83 / A85（识图可观测性） | ⏸ 未做 | 按 closeout-001 §3 留给第 3 批 |

---

## 1. 改动文件

| 文件 | 改动 |
|---|---|
| `demo/src/main/resources/prompts/solve.md` | ①「## 最终答案」选择题纪律：`选 X：<该选项原文逐字抄一遍>` + 抄写前回读选项表；②A81：验算不恒等先重算自己（≤2 轮）再考虑「无解」举证 |
| `demo/src/main/resources/prompts/solvability.md` | 整篇改「独立解题员（看不到任何已有解答）」；输出 JSON 增 `"answer"` |
| `demo/src/main/java/com/glean/ai/SolvabilityChecker.java` | `SolvabilityResult` 增 `answer`；`check(...)` 去掉 `solutionMd`；`buildPrompt` 删「待复核的解答正文」段 |
| `demo/src/main/java/com/glean/service/GateService.java` | 新增 `appendAnswerOptionConsistency`（A76）、`appendNoSolutionClaim`（A80）、`ruleEnabled`（口径 69）+ 计数日志 |
| `demo/src/main/java/com/glean/config/GleanProperties.java` | `Gate` 增 `Map<String,Boolean> rules`（缺省空表=全启用） |
| `demo/src/main/java/com/glean/service/SolveService.java` / `SedimentPipeline.java` | 复核调用改盲；`quality.solvability` 增 `answer` 读写 |
| `demo/src/test/java/com/glean/m2/AnswerOptionConsistencyTest.java` | 新增 3 例 |
| `demo/src/test/java/com/glean/m2/NoSolutionClaimTest.java` | 新增 3 例 |
| `demo/src/test/java/com/glean/m2/SolvabilityBlindPromptTest.java` | 新增 2 例 |
| `demo/src/test/java/com/glean/m2/SolvabilityGateTest.java` | 构造实参补 `answer` |
| `demo/scripts/fake-upstream.mjs` | 新增 `FAKE_ANSWER_MISMATCH=1`、`FAKE_NO_SOLUTION_CLAIM=1` 两个确定性开关 |
| `demo/.tmp/exp/round023-a76a80.mjs` | 假上游验收探针（mismatch / nosolution 两种模式） |
| `demo/.tmp/exp/round023-a76real.mjs` | 真上游验收探针（选择题「选 X：原文」+ 未提前「无解」） |

---

## 2. 判据逐条证据（closeout-001 §5）

### ② `sediment 138` 前后对比

- 补丁前：`status=pending`、`gate_report` 4 行（confidence/solutionDepth/methodPresent/errorCauseEvidence 全 pass）。
- 补丁后：`status=draft`、5 行，末行
  `{"rule":"answerOptionConsistency","reason":"答案内容对应选项 B「$M = b, m = c$」，但字母写的是 C「$M = b, m = d$」，字母与原文不一致","result":"fail"}`
- 其余行未受影响：`md5(string_agg(id||':'||status||':'||md5(gate_report::text)))` 补丁前后均为 `04a76ff2b490169f558c422fb62fcf2a`（103 行）。

### ③ 无解断言（A80）

- 假上游确定性样本：`sediment 152` → `draft`，5 行，末行
  `{"rule":"noSolutionClaim","reason":"结论段声称「无解」，需人工确认：## 最终答案 在给定条件下本题无解，题面条件自相矛盾。","result":"fail"}`
- 全库 `noSolutionClaim=fail` 计数 **1**（只有这一条），`pass` 不落行（设计见 §3.1）。

### ⑤ 回归三条

| 命令 | 结果 |
|---|---|
| `mvnw -B test` | `Tests run: 53, Failures: 0, Errors: 0, Skipped: 11` |
| `node demo/scripts/smoke-m1.mjs` | 通过 **85** 条，失败 **0** 条 |
| `node demo/scripts/smoke-m1-edge.mjs` | 通过 **27** 条，失败 **0** 条 |

（前两条在 `--spring.profiles.active=local,local-fake` + 假上游默认模式下跑，零外部费用。）

### ⑥ 库内无遗留

```
status 分布：confirmed 14 / draft 24 / pending 77
旧规则名 optionCheck 残留计数：0
```

### A76 真上游证据（`round023-a76real.mjs`，11/11）

- 题面：`已知函数 $f(x)=x^2$ 在 $x=2$ 处的切线与两坐标轴围成的三角形面积为 $S$，则 $S=$ (A) $1$ (B) $2$ (C) $4$ (D) $8$`
- 求解正文结论段：「…故 $S=\frac12\times1\times4=2$。**选 B：$2$**」——字母与选项原文同时出现。
- 沉淀 `160`：`gate_report` 5 行，末行 `{"rule":"answerOptionConsistency","reason":"选 B 与选项原文一致（$2$）","result":"pass"}`，`final_answer` = `选 B：$2$`。
- 跳过分支（相邻几次真跑）：`final_answer` 被 P4 压缩成 `$S=2$，选 B`（无选项原文）→ 该行不出现，日志
  `gate rule skipped: answerOptionConsistency reason=答案里没有可核对的选项内容（只有字母） skippedTotal=…`
  `gate rule skipped: answerOptionConsistency reason=答案没有写「选 X」 skippedTotal=…`

---

## 3. 与契约的两点说明（未改契约，实现侧取舍）

### 3.1 `noSolutionClaim` 只在 fail 时落行

契约要求「结论段声称无解 → fail → draft」。实现里**未命中不追加行**，理由：闸门只承担「发现问题」，普通题保持 4 行不动，避免污染既有断言与前端表格；`pass` 行会给出「没问题」的假信号。

### 3.2 `answerOptionConsistency` 的真实覆盖率偏低（需后续裁决）

规则按要求只读 `final_answer` 列，而 P4（`sediment.md`）的 `finalAnswer` 常常是**压缩表述**（`$S=2$，选 B`），把「选 X：原文」格式吃掉 → 规则只能跳过。真上游连续 4 次建页求解中：1 次落 `pass`（P4 保留原文）、3 次跳过。

两条可选增强（都要用户点头，属契约/提示词变更，本轮未做）：
1. 给 `docs/backend-guide.md` §9.3 的 P4 提示词加一句「选择题 finalAnswer 必须保留 `选 X：<选项原文>`」；
2. 规则同时看 `solution_md` 的「## 最终答案」小节（P2 侧已被 A76 纪律覆盖，命中率会高得多），但会与「只读 final_answer」的派发原文冲突。

---

## 4. 运行态

- 8080：`java -jar target/glean.jar --spring.profiles.active=local`（真上游，仅注入用户级 `BAILIAN_API_KEY`；**不要**设 `DEEPSEEK_API_KEY`），jar 50,642,146 B。
- 8000：`node demo/scripts/fake-upstream.mjs 8000`（默认模式，回归用）。
- 15432：`demo-db` healthy，schema version 10。

---

## 5. 未闭合

1. 第 3 批 **A83 / A85**（拆题可观测性，含 `splitConfidence`）未做——按 closeout-001 §3 顺序留给第 3 批。
2. §3.2 的覆盖率问题待裁决。
3. A41 价目校准仍阻塞（等额度用尽，阈值 100.00 未动）。