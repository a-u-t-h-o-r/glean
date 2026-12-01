# A135 落地与自证（todos-036 §1）

日期：2026-11-29　执行：后端　契约：api-spec **v1.39**（本次由 A135 从 v1.38 升）

---

## 1. 结论先行

| 项 | 状态 | 证据位置 |
| --- | --- | --- |
| 规则 `finalAnswerWellFormed` | 已落地 | `GateService.appendFinalAnswerWellFormed` §2.1 |
| 规则 `answerBodyConsistency` | 已落地 | `GateService.appendAnswerBodyConsistency` §2.1 |
| 任一 fail → 沉淀落 `draft` | 已落地 | 现有 `gate.passed()` 分支（`SedimentPipeline:186`） |
| 任一 fail → `question.short_answer` 置 `null` | 已落地 | `SedimentPipeline:190-196` + 真机 §3.3 |
| `MetaController.gateRule` 十值 | 已落地 | `MetaController:52-55` + `/api/meta/enums` 实测 |
| 契约 §5.9「八个取值」→「十个取值」 | 已改 | `docs/api-spec.md:1131`（版本行 :3 同步 v1.39，changelog :1635） |
| `EnumContractTest.parseGateRules` 八 → 十 | 已改 | `EnumContractTest:121-142` |
| 判据「正确答案 3 或落 draft + 可见 fail」 | 两条分支都拿到真机证据 | §3.2（分支 A）/ §3.3（分支 B） |

三处（`/enums`、契约、测试解析）**同一次提交**完成，没有「先改测试等契约」的中间态。

---

## 2. 改动清单

### 2.1 闸门（不含模型的确定性判定）

- `demo/src/main/java/com/glean/service/GateService.java`
  - `:103` `appendFinalAnswerWellFormed(report, draft)`；`:104` `appendAnswerBodyConsistency(report, draft)`（接在 `noSolutionClaim` 之后，常驻四行位置不变）。
  - `:402` `finalAnswerWellFormed`：`final_answer` 去空白后为空 → fail；`$` 计数为奇数 → fail；去掉 `$` / 反引号 / 空白后无可读字符 → fail；否则 pass 并回显答案原文。
  - `:430` `answerBodyConsistency`：`:465` 用 `lastIndexOf("## 最终答案")` 取**末段**，`:469` 之后遇 `\n## ` 截断；该段归一化文本与 `final_answer` 归一化文本不等 → fail，reason 里同时回显两段原文便于事后核对。
  - `:483` `normalizeAnswer`：去首部「最终答案：/答案：/答：」→ 去行首 `# > * -` → 删 `$` 与反斜杠 → 全角数字转半角 → 压空白 → 去句末标点（`。．.；;，,、：:`）。**`1/2` 与 `\frac{1}{2}` 不视为等价**（按 todos-036 口径，不做数学等价判断）。
  - 两条规则条件不成立时**整条不出现**（与既有可选规则一致），跳过时打计数日志 `gate rule skipped: answerBodyConsistency reason=… skippedTotal=N`。
- `demo/src/main/java/com/glean/service/SedimentPipeline.java`
  - `:190` 闸门结果算出 `status` 后：若 `answerGateFailed(gate)`（`:528`，**只认这两条**规则的 fail），执行 `:191-195` `setSql("short_answer = null")`（MyBatis-Plus `updateById` 会跳过 null 字段，清列必须显式 `setSql`）+ 内存态同步 + INFO 日志 `short_answer cleared: questionId=… reason=answer gate failed`。

### 2.2 契约与枚举口径（同一次提交）

- `demo/src/main/java/com/glean/controller/MetaController.java:52-55`：`gateRule` 追加 `finalAnswerWellFormed`、`answerBodyConsistency`，注释改「4 条常驻 + 6 条可选」。
- `demo/src/test/java/com/glean/m2/EnumContractTest.java:121-142`：`parseGateRules` 由「八个取值」改「十个取值」，`values.size() < 10` / `== 10`，异常文案与类注释同步。
- `docs/api-spec.md`：版本行 `:3` v1.38→v1.39；§5.9 `:1131` 由「**八个**取值」改「**十个**取值」并列出两个新名，注明「A135（v1.39）再把 gateRule 补到十值（实测 6 值 / 10 值）」；§3.7 过渡说明改「v1.38 → v1.39 已完成」；changelog `:1635` 新增 v1.39 行。

### 2.3 测试替身（不增生产配置项）

- `demo/scripts/fake-upstream.mjs:73-75`：新增 `FAKE_ANSWER_SECTION_MISMATCH=1`——让 P4 替身的 `solutionMd` 追加 `## 最终答案 / 极限值为 \$。`，而 `finalAnswer` 仍为 `1`，**逐字复现实测缺陷**。默认关闭，既有回归行为不变。

---

## 3. 验收证据

### 3.1 单测与回归

| 项 | 结果 |
| --- | --- |
| `mvnw -B test` | **86 tests / 0 failures / 0 errors / 12 skipped**（`GLEAN_DB_TESTS` 未开） |
| 新增 `FinalAnswerGateTest` | 4 例全绿：畸形 `final_answer` → wellFormed fail；正文答案段与 `final_answer` 不一致 → consistency fail；一致 → 两条都 pass；无答案段 → 该规则不出现 |
| `EnumContractTest` | 1/0/0/0（真解析 `docs/api-spec.md`，Skipped=0 → 十值口径确实被比对） |
| `smoke-m1.mjs` | **85 / 85**（新代码，`local,local-fake` + 默认假上游） |
| `smoke-m1-edge.mjs` | **27 / 27** |

既有用例的期望行数按新口径更新（四常驻不变，追加可选行）：`SolvabilityGateTest`（4→5、5→6）、`OptionCheckTest`（4→5，且改为按规则名取行而非「最后一行」）、`AnswerOptionConsistencyTest`（4→5）、`NoSolutionClaimTest`（4→6，并把该用例的 `final_answer` 改成与答案段一致，否则它会被新规则正当地拦下）。

### 3.2 判据分支 A：真上游重跑同一道题 → **正确答案 3**

探针 `demo/.tmp/exp/round036-a135.mjs`（`BASE=http://127.0.0.1:8081`，`--spring.profiles.active=local` 真上游）：**15 passed / 0 failed**。

- 建页（文本）→ `questionId=2623`，求解 SSE 200 + `done`，`jobId=211`，`job.result = {"status":"pending","gatePassed":true,"sedimentId":196}`。
- 库内核对（`sediment id=196`）：`final_answer = $$\lim_{x\to 0}\frac{\sin 3x}{x}=3$$`，`gate_report` 五条全 pass，其中
  `{"rule":"finalAnswerWellFormed","reason":"最终答案格式正常：$$\\lim_{x\\to 0}\\frac{\\sin 3x}{x}=3$$","result":"pass"}`。
- `question 2623`：`solve_state=done`、`short_answer=$$\lim_{x\to 0}\frac{\sin 3x}{x}=3$$`（正确答案，不再畸形）。

### 3.3 判据分支 B：复现实测缺陷 → **落 draft + 新规则可见 fail + short_answer 清空**

探针同脚本（`--spring.profiles.active=local,local-fake`，假上游 8001 带 `FAKE_ANSWER_SECTION_MISMATCH=1`）：**15 passed / 0 failed**。

- `questionId=2565`，`jobId=209`，`job.result = {"status":"draft","gatePassed":false,"sedimentId":194}`。
- 库内核对（`sediment id=194`）：`final_answer = 1`、`status = draft`，
  `{"rule":"answerBodyConsistency","reason":"正文答案段写「极限值为 \\$。」，而 final_answer 是「1」，两者不一致","result":"fail"}`。
- `question 2565`：`short_answer` 已被置空（`psql` 显示空列，探针读到的 `shortAnswer` 为 `null`）。

### 3.4 `/api/meta/enums` 十值

```
gateRule = ["confidence","solutionDepth","methodPresent","errorCauseEvidence","solvability",
            "answerUniqueness","answerOptionConsistency","noSolutionClaim",
            "finalAnswerWellFormed","answerBodyConsistency"]   // 长度 10
```

---

## 4. 实现侧的口径说明（留给复核）

1. **清空 `short_answer` 只看这两条规则**：`confidence` 低、`solutionDepth` 不足只说明「解法沉淀不够好」，不代表答案本身错；答案段与 `final_answer` 打架或 `final_answer` 本身畸形才是「答案不可信」，此时卡片正面/复习不应展示它。
2. **`answerBodyConsistency` 取末段**：真实解答常有多级小节，只有最后一个「## 最终答案」是结论；`lastIndexOf` 且遇下一个 `## ` 截断，避免把「涉及的考点」等内容混入比对。
3. **不做数学等价**：`1/2` vs `\frac{1}{2}`、`3` vs `x=3` 都会判不一致。这条是 todos-036 明确的口径（宁可少拦，不做符号计算），代价是模型改写成等价形式时会误拦到 draft —— 误拦可人工确认，漏拦会让错答案进卡片。
4. **`answerBodyConsistency` 在真上游当前很少出现**：本轮两次真跑，P4 的 `solutionMd` 都不含「## 最终答案」段（`finalAnswerWellFormed` 有出现、`answerBodyConsistency` 整条跳过），所以「真机可见 fail」只能靠假上游开关复现。这是 P4 提示词只产 `finalAnswer` 的现状，若要提高覆盖率，需要另开一条（让 P4 保留答案段），属新需求，未擅自改。
5. **历史数据不回填**：`sediment 191` 等既有 draft/confirmed 行与 `question.short_answer` 保持原样，没有批量重算或清空。

---

## 5. 未闭合与阻塞

1. **`mvnw -DskipTests package` 当前跑不通**：`target\glean.jar` 被另一方在 8080 的实例（`pid 20148`，非本机可读所有权）占用，repackage 报
   `Unable to rename 'D:\javaspace\Agent\Glean\demo\target\glean.jar' to '…glean.jar.original'`。为不影响对方，本轮验证改用 `spring-boot:run` 在 **8081** 跑 `target/classes`（与 jar 同一份源码）。
2. **8080 上的实例仍是旧代码**：A135 生效需要对方实例重启（或由 owner 统一重启）；重启前请按 todos-036 的提醒先 `netstat -ano | findstr :8080` 确认归属。
3. **前端可观测点（属 B 段，未改 `web/`）**：沉淀详情里的 `gateReport` 现在会出现两个新规则名；前端若对规则名做白名单/中文映射，需要补这两项，否则会显示原始 key。

---

## 6. 次日复验（2026-11-30，改用打包产物 + 自起服务）

前一天 §5.1/§5.2 的阻塞已消失：8080 上另一方的实例不再运行，`target\glean.jar` 未被占用，本轮全部用**打包产物**复验。

| 项 | 结果 |
| --- | --- |
| `mvnw -B test` | 86 / 0 / 0 / 12 skipped（`GLEAN_DB_TESTS` 未开） |
| `mvnw -B -DskipTests package` | BUILD SUCCESS，`target\glean.jar` = **50,755,624 B**（repackage 成功，不再是 561 KB 的 plain jar） |
| 依赖 | 期间 `demo-db` 容器是 Exited 状态，第一次起应用报 `PSQLException: Connection to 127.0.0.1:15432 refused`；`docker start demo-db` 后正常（healthy，15432） |
| `smoke-m1.mjs` | **85 / 85**（8080，jar，`local,local-fake`，假上游 8000 默认模式） |
| `smoke-m1-edge.mjs` | **27 / 27** |
| 判据分支 B（假上游 8001 + `FAKE_ANSWER_SECTION_MISMATCH=1`） | 探针 **15 / 15**；`sediment 198` = `draft`、`final_answer=1`、`answerBodyConsistency` fail（reason 同 §3.3）；`question.short_answer = null` |
| 判据分支 A（真上游） | 探针 **15 / 15**；`sediment 199` = `pending`、`final_answer = $\lim_{x\to0}\dfrac{\sin 3x}{x}=3$`、全 pass；`short_answer` 同值为正确答案 |

注意：分支 A 的 `gate_report` 里**依然没有** `answerBodyConsistency` 这一行（库内 `gate_report like '%answerBodyConsistency%'` 计数为 0）—— 与 §4.4 的判断一致：真上游 P4 的输出不含「## 最终答案」段，该规则按「条件不成立整条不出现」处置，不是漏判。
