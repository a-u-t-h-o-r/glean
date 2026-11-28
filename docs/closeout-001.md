# Glean 收尾汇总（closeout-001）

> 版本：**v1.0**（2026-11-27）
> 范围：**从 `docs/agent-todos-019.md` 起**到 v1.23 契约为止的全部交付、未完成项与收尾顺序。
> 定位：**一份可直接照着派活的总账**。不再是"又一份待办"，而是"还剩什么、按什么顺序、怎么算做完"。
> 依赖：`docs/api-spec.md` **v1.23**（2026-11-27，唯一契约源）；`PRD-产品功能蓝图.md`（业务规则源，只引章节号）。
> 前置：`docs/agent-todos-001` … `022`、`docs/vision-quality-001.md`、`docs/method-layer-injection-001.md`。本文**不重复**它们的论证，只给结论与派发口径。

---

## 0. 一页速览

| 维度 | 现状 | 依据 |
|---|---|---|
| 契约 | **v1.23**，19 表 / 55 端点 / 6 SSE 事件 / 40 错误码，闸门规则 **8 值** | `docs/api-spec.md` |
| 后端 | 55 端点全通，单测 47（真库测试默认跳过），smoke 85 + edge 27 全绿 | todos-019 实测 |
| 前端 | 15 个页面全部有内容，闸门 6→7 值渲染已跟上，`MarkdownView` 418 kB | todos-017/019 |
| 公共库 | 32 知识点（3/9/20）+ 40 题 + 11 条 PREREQ，`verifiedBy` 全 `assumed`，方法层 40/40 | methods-001 / M1 |
| 真上游 | 百炼 Key 单 Key 三模型（`qwen3-vl-plus` / `deepseek-v4.1-flash` / `qwen3.7-text-embedding`）已验证可用 | todos-010 |
| **剩余** | **后端 4 组 + 前端 2 组 + 1 阻塞**，共 5 个可派发批次 | §2 / §3 |

**一句话**：功能面已经"能用"，剩下的是**正确性补强**（4 组）与**识图可观测性**（1 组），外加 1 个等账单的阻塞项。没有架构级欠账。

---

## 1. 文档与契约现状

### 1.1 权威关系（三级，不得交叉引用错）

| 层 | 文档 | 管什么 |
|---|---|---|
| 业务 | `PRD-产品功能蓝图.md` | 角色、场景、降级、数据对象语义 |
| 契约 | `docs/api-spec.md` **v1.23** | 字段、类型、枚举、错误码、SSE 事件，**两端逐字为准** |
| 实现 | `docs/backend-guide.md` / `docs/frontend-guide.md`（均标 **v1.23**） | 怎么实现，冲突时以契约为准 |

### 1.2 契约 v1.19 → v1.23 的净变化（都已有实现或待实现指向）

| 版本 | 变化 | 落地状态 |
|---|---|---|
| v1.19 | `gate_report.rule` 增 `solvability` + `optionCheck`（后改名）；规定 `solvability` **只看结论段** | 已实现 |
| v1.20 | `optionCheck` → **`answerUniqueness`**（与 `message.quality.optionCheck` 消歧）+ `V10` 存量改名迁移 | 已实现（库内旧名 0 条） |
| v1.21 | §6.4 补全"首字节前错误"举例（`3002`/`invalid` 等），强调验收要核 status + content-type + body | **契约已定，实现未做 → A72** |
| v1.22 | `final_answer` 增**格式纪律**「选 X：<选项原文逐字抄写>」+ 第七值 `answerOptionConsistency` | **契约已定，实现未做 → A76/A77** |
| v1.23 | 第八值 **`noSolutionClaim`**（无解类结论 → 需人工确认）+ `question.split_confidence` / `split_bbox` 两个只读字段 | **契约已定，实现未做 → A80 / A83** |

### 1.3 本阶段新建的专项文档

| 文档 | 作用 | 状态 |
|---|---|---|
| `docs/agent-todos-019.md` | B47/B40/A70 三项 | **全部实现并核实** |
| `docs/agent-todos-020.md` | 500 空体 + 队列丢失（A72/A73/B48） | **A72/A73 未实现**；B48 基本具备（见 §2.1） |
| `docs/agent-todos-021.md` | 选择题字母标错（A76/A77/B49） | 未实现 |
| `docs/agent-todos-022.md` | 代数错误被复核复述（A79/A80/A81/B50） | 未实现 |
| `docs/vision-quality-001.md` | 识图质量分层方案（L0–L4） | L0/L1 待做 |
| `docs/method-layer-injection-001.md` | 方法层注入设计（A59–A61/B42） | **已实现并验**（开关默认 `false`） |

---

## 2. 未完成项总表

### 2.1 批次一：首字节前错误必须可 JSON 化（**P0，用户已亲见 bug**）

| 编号 | 端 | 内容 | 依赖 |
|---|---|---|---|
| **A72** | 后端 | `POST /api/questions/{id}/solve` 去掉 `produces = TEXT_EVENT_STREAM_VALUE` 与控制器里手工 `response.setContentType("text/event-stream")`，把校验挪到任何响应写入之前；首字节前业务异常 → 普通 4xx + JSON 错误包 | 无 |
| **A73** | 后端 | 同上体检 `POST /api/sessions/{id}/messages`（`SessionController.java:66` 同样是 `produces = TEXT_EVENT_STREAM_VALUE`） | 可与 A72 合并 |
| B48 | 前端 | 队列按 `solveState` 重建 + `3002/3003` 软错误 —— **已基本具备**（`useSolveQueue.ts:82/129-133`、`PageResultPanel.vue:86-90` 的 `isSoftError` 已含 3002/3003/3006） | A72 修好后自然生效 |

**当前代码证据**（我 2026-11-27 20:35 grep）：`demo/src/main/java/com/glean/controller/QuestionController.java:95` 与 `SessionController.java:66` **仍然是** `produces = MediaType.TEXT_EVENT_STREAM_VALUE` → **A72/A73 未做**。

**判据（四条都要）**
1. 对已 `done` 的题 `POST /api/questions/{id}/solve` → **409 + `GLEAN-3002` + JSON body + `content-type: application/json`**（不是 500、不是空体）。
2. 对 `invalid` 题 → 409；他人题目 → 403 `GLEAN-1006`；不存在 → 404 `GLEAN-2006`。
3. 正常题仍拿到 `200 + text/event-stream` 且逐字出帧。
4. `demo/.tmp/app-*.log` 里**不再新增** `Servlet.service() ... threw exception`。

### 2.2 批次二：选择题「算对了但字母标错」（**P1，用户已亲见 bug**）

| 编号 | 端 | 内容 | 依赖 |
|---|---|---|---|
| **A76** | 后端 | ① `prompts/solve.md` 的「## 最终答案」加纪律：选择题必须 `选 X：<该选项原文逐字抄一遍>`，并写"写之前回读选项表，字母与原文不一致时以原文为准重选"；② 新增确定性规则 `answerOptionConsistency`（**读 `final_answer` 列**，不读 `solution_md`）——一致 `pass`、不一致 `fail`（落 `draft`）、模型没抄原文则**整条不出现**并打计数日志；③ 单测三例 | 无 |
| **A77** | 后端 | `sediment 138` 置 `draft` + 追加 `answerOptionConsistency:fail` 行，其余 92 条沉淀不变 | A76 |
| **B49** | 前端 | `types.ts` `GateRule` 补 `'answerOptionConsistency'`；`copy.ts` 文案「答案与选项一致」+ fail 提示「指向答案字母，不是题面」；两处 `RULE_LABEL`/`ruleHint` 同步；确认「选 C：$M=b,m=c$」在 `MarkdownView` 正常渲染 | 契约 v1.22 已就位 |

**关键事实（勿再重复调研）**：`sediment.solution_md` **不含**最终答案段，答案只在 `final_answer`；全库 93 条中选择题 13 道、答案含单一字母 9 条、按旧格式只能高置信命中 4 条（≈44%），历史带「选 X：原文」格式 **0 条** —— 所以必须先固定格式。

### 2.3 批次三：无解类结论的盲复核（**P1，用户已亲见 bug**）

| 编号 | 端 | 内容 | 依赖 |
|---|---|---|---|
| **A79** | 后端 | 可解性复核**改盲**：`SolvabilityChecker.check` 只传题面（去掉 `solutionMd`）、`prompts/solvability.md` 任务改为「独立求解」、输出增 `answer` 字段；复核结论与解答结论不一致时以复核为准但**不引用原解答的推理** | 无 |
| **A80** | 后端 | 新增第八值 `noSolutionClaim`：结论段落声称「无解/题面自相矛盾/不存在」→ `fail` → 落 `draft`（语义「需人工确认」，只读结论段） | 契约 v1.23 已就位 |
| **A81** | 后端 | `prompts/solve.md` 加「验算不恒等时先重算自己（≤2 轮），不得直接跳到『无解』」 | 可与 A76 合并 |
| **B50** | 前端 | 第八条规则文案「无解断言」+ 提示「模型声称题目无解，需人工确认」；与 `solvability`（题面条件）明确区分 | 契约 v1.23 |

**关键事实**：`sediment 142`（question 1741）把代数化简错误（丢 `−y'` 项、`+2x²` 写成 `−2x²`）推成「无解」；正确答案 `y=(2/3)x³+x²+10/3`、`lim y/x³=2/3`，我用数值积分回代验过（maxErr `5.6e-9`）。**复核之所以同意，是因为它的输入里带着原解答**（`prompts/solvability.md`【输入】含「待复核的解答正文」），复述了同一个错误方程。

### 2.4 批次四：识图可观测性（**P2，最小闭环**）

| 编号 | 端 | 内容 | 依赖 |
|---|---|---|---|
| **A83** | 后端 | 落库 `split_confidence`（P1 已产出但被丢弃：`SplitOrchestrator.java:186-187` 解析了 confidence，`question` 表无列）+ `split_bbox`（`bbox` 从未解析）；迁移 `V11`；响应下发 | 契约 v1.23 已就位 |
| **A85** | 后端 | 拆题后四条确定性自检（题目数与 `questionCount` 一致、每题 `stemMd` 非空、选项字母连续、页内 `orderIndex` 唯一）+ 一行 `split_quality` 汇总日志（含低置信度题数） | A83 |
| **B51** | 前端 | 题目卡对 `splitConfidence < 0.6` 显示「识别可能有误」轻提示（不阻塞、不改状态）；不参与任何自动判定 | A83 |

**另开一轮（现在不做）**：A84（crop 用 `bbox` 作初始框）、A86（分栏检测）、A87（低置信度题二次裁切识别，P2）、B52（拍摄引导 + 纠正计数）。

### 2.5 阻塞与登记不做

| 项 | 状态 | 说明 |
|---|---|---|
| **A41** 价目表校准 | **阻塞** | 现价仍是 DeepSeek 官方价（`deepseek-in 2.00 / out 8.00`），实际走百炼计费。等百炼免费额度（每模型 1M）用尽、拿到真实账单再填。**额度期内 `cost_cny` 只作参考**，建议把 `warn-threshold-cny-per-user-day` 放大或关闭以免天天误报 |
| A54 / A58 | 登记不做 | 数值题回代验算（属确定性代码，已被 A65/A76 的确定性规则部分替代）；三重自检完整实现 |
| A63 | 登记不做 | `/api/meta/enums` 暴露注入开关（摊薄后 <1% 请求量，且会把"枚举字典"变成"配置快照"） |
| A78 / A82 | 登记不做 | C 方案（长解答后置答案）与另一条已被 A 方案取代 |

---

## 3. 执行序列（三批，批内可并行）

```
第 1 批（P0，约 0.5 天）   A72 + A73                ← 用户已亲见的 500/9002
                          ↓（修完 B48 自然生效，只需回归）
第 2 批（P1，约 1 天）     A76 + A81（同一份提示词一起改）+ A77
                          A79 + A80                  ← 复核改盲 + 第八值
                          B49 + B50（前端文案一起改，避免两次动 copy.ts）
                          ↓
第 3 批（P2，约 0.5 天）   A83 + A85 → B51
                          ↓
等额度                      A41
```

**为什么这个顺序**：第 1 批修的是"用户点了就报错"，会让所有后续验证失去可信度；第 2 批三条都是"答案对错被判错"（假阳性 + 假阴性），直接影响能否信任沉淀；第 3 批只影响"错在哪一步可解释"，不阻塞使用。

**每批都必须带回归**：`mvnw -B test`（默认跳过真库测试）、`smoke-m1.mjs` 85/85、`smoke-m1-edge.mjs` 27/27；前端 `typecheck` + `check:copy` + `build`。

---

## 4. 三段可粘贴派发语

### 4.1 后端（第 1 批）

```
读 docs/closeout-001.md §2.1，做 A72 + A73（契约 v1.21 已定，见 docs/api-spec.md §6.4）：
① POST /api/questions/{id}/solve 与 POST /api/sessions/{id}/messages：
   去掉 produces=TEXT_EVENT_STREAM_VALUE、去掉控制器里手工 response.setContentType("text/event-stream")，
   改为由 SseEmitter 启动时设置；所有校验（题目状态、归属、存在性）挪到任何响应写入之前；
② 首字节前的业务异常必须走 GlobalExceptionHandler → 普通 4xx + JSON 错误包：
   done→409 GLEAN-3002、invalid→409、他人→403 GLEAN-1006、不存在→404 GLEAN-2006；
③ 判据四条见 closeout §2.1，其中第 4 条是日志不得再出现 Servlet.service() ... threw exception；
④ 回归 mvnw -B test / smoke-m1 / smoke-m1-edge 全绿。
产出：docs/backend-todos-023-impl-001.md，附四条判据的真机输出（status + content-type + body）。
```

### 4.2 后端（第 2 批）

```
读 docs/closeout-001.md §2.2 + §2.3，做 A76 + A81 + A77 + A79 + A80（契约已到 v1.23）：
① prompts/solve.md：最终答案段加「选 X：<该选项原文逐字抄写>」纪律 + 「验算不恒等先重算自己（≤2 轮）」；
② 新规则 answerOptionConsistency（第 7 值）：读 final_answer 列比对选项原文，一致 pass / 不一致 fail / 未抄原文整条不出现并打计数；
③ 新规则 noSolutionClaim（第 8 值）：结论段声称无解/矛盾/不存在 → fail → draft；注意它与 solvability 语义不同；
④ 可解性复核改盲：SolvabilityChecker 只传题面、prompt 改为「独立求解」、输出增 answer 字段；
⑤ A77：sediment 138 置 draft + 追加 fail 行，其余 92 条不变；
⑥ 单测覆盖：一致/不一致/未抄原文/无解断言/盲复核五例。
产出：docs/backend-todos-023-impl-002.md，附 138 前后对比与规则命中计数日志。
```

### 4.3 前端（第 2 批）

```
读 docs/closeout-001.md §2.2 + §2.3 的 B49 + B50，契约已到 v1.23（gate_report.rule 共 8 值）：
① types.ts GateRule 补 'answerOptionConsistency' | 'noSolutionClaim'；
② copy.ts 补两组文案：「答案与选项一致」（fail 提示指向答案字母）、「无解断言」（提示需人工确认）；
③ PendingView / SedimentDetailView 的 RULE_LABEL 与 ruleHint 同步，未知 rule 仍原样显示；
④ 确认「选 C：$M=b,m=c$」在 MarkdownView 正常渲染；
⑤ 回归 typecheck / check:copy / build + 拦截式脚本验 8 值渲染。
产出：docs/agent-todos-023-impl-001.md。
```

### 4.4 后端（第 3 批）

```
读 docs/closeout-001.md §2.4，做 A83 + A85（契约 v1.23 已加 question.split_confidence / split_bbox）：
① V11 迁移加两列（split_confidence numeric(3,2)、split_bbox jsonb）；② SplitOrchestrator 把已有的 confidence 写入该列，
   并把从未解析的 bbox 一并解析落库；③ 页面响应下发两个字段（null 也下发）；
④ 四条确定性自检 + 一行 split_quality 汇总日志（含低置信度题数）；
⑤ 单测：拆题结果→列值落库、缺字段为 null。
产出：docs/backend-todos-023-impl-003.md，附一次真图的列值抽样。
```

---

## 5. 收口验收（全部满足才算这一阶段结束）

| # | 判据 | 怎么验 |
|---|---|---|
| 1 | 已 `done` 的题再点「全部解答」不再出现 `GLEAN-9002`，而是明确提示"题目已解答，可重做" | 真链路手点 + 查日志无 `Servlet.service()` |
| 2 | 选择题若字母与选项原文不符 → 该沉淀落 `draft` 且闸门第五/七行显示不一致 | `sediment 138` 前后对比 |
| 3 | 解答结论声称"无解" → 落 `draft` + 第八行「无解断言」，且复核结论与解答独立 | A80 单测 + 一条真题 |
| 4 | 拆题结果里每题都有 `splitConfidence`（有则落库），低置信度题在界面上有轻提示 | 真图上传 + 接口抽样 |
| 5 | `mvnw -B test` / `smoke-m1` 85 / `edge` 27 全绿；前端 `typecheck` + `check:copy` + `build` 全绿 | 三条命令 |
| 6 | 库内无遗留 `pending`（`verifiedBy`）、闸门规则名无旧值 `optionCheck` | 两条 SQL |

---

## 6. 口径速查（本阶段新增，编号延续 todos 系列）

| # | 口径 |
|---|---|
| 63 | 契约写 4xx ≠ 实现真 4xx；SSE 端点必须真机核对 status + content-type + body |
| 64 | 前端队列不得以内存为事实源，必须能从服务端 `solveState` 重建 |
| 65 | 「求解失败」只给 5xx / 网络 / 无 JSON；400 类一律走软提示 |
| 66 | 算对了 ≠ 选对了：选择题要分"结论"与"字母映射"两段验 |
| 67 | 答案类规则必须读 `final_answer`，不能只读 `solution_md` |
| 68 | 规则必须打命中计数，否则无法判断覆盖率 |
| 69 | 复核必须盲（不给原解答），否则只是复述 |
| 70 | `fail` 的 `reason` 必须与规则语义一致（题面问题 vs 答案问题不能混写） |
| 71 | 「无解」类结论不可自证，须双确认 + 人工 |
| 72 | 模型自陈的不确定（confidence/bbox）必须落库并展示 |
| 73 | 识别质量要能自己度量（自检 + 汇总日志），否则只能靠用户抱怨发现 |
| 74 | 识图错误只能转移成本，不能消除；优先"让用户更快纠正" |
| 75 | 预处理要保守：不做纠偏/去噪/二值化，避免把可读图搞坏 |

---

## 7. 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-11-27 | 首版：汇总 todo019 起全部收尾工作（4 组后端 + 2 组前端 + 1 阻塞），给出三批执行序列、三段派发语、6 条收口判据与 13 条口径 |
