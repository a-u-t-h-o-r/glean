# 待办 037：round-036 交付核实（A135 答案闸门 / A136 自动判定题目 / B98 消息内解答）

日期：2026-11-30　契约：api-spec **v1.39**（由本轮 A135 落地时从 v1.38 升）　派单来源：`docs/agent-todos-036.md`

---

## 0. 我的核实（全部自己跑，不采信自述）

### 0.1 后端 A135

| 判据 | 证据 | 结论 |
| --- | --- | --- |
| 两条新规则存在 | `demo/src/main/java/com/glean/service/GateService.java:103-104` 接入，`:402 appendFinalAnswerWellFormed`、`:430 appendAnswerBodyConsistency`、`:483 normalizeAnswer` | ✅ |
| 只认这两条规则清空 | `demo/src/main/java/com/glean/service/SedimentPipeline.java:190` `if (answerGateFailed(gate))` → `:193 setSql("short_answer = null")`、`:528 answerGateFailed` | ✅ |
| `/enums` 十值 | 活体 `GET /api/meta/enums`：`gateRule` **10 值**（含 `finalAnswerWellFormed`/`answerBodyConsistency`）、`solveState` **6 值** | ✅ |
| 契约与测试同口径 | `MetaController.java:52-54`、`EnumContractTest.java:124` 「十个取值」/`:131 values.size() < 10`/`:137 == 10`、`docs/api-spec.md:266`（§3.7 十值行）、`:1635`（changelog v1.39） | ✅ |
| 单测 | 新增 `demo/src/test/java/com/glean/m2/FinalAnswerGateTest.java`（101 行）；**我自跑** `mvnw -B test` = **86 / 0 / 0 / 12 skipped**、BUILD SUCCESS | ✅ |
| 分支 A（答案正确） | `sediment 196` `final_answer = $$\lim_{x\to 0}\frac{\sin 3x}{x}=3$$`、`status=pending`、5 条规则全 pass；`question 2623.short_answer` 同值 | ✅ |
| 分支 B（缺陷复现被拦） | `sediment 194` `final_answer=1`、`status=draft`、6 条规则、`answerBodyConsistency=fail`；`question 2565.short_answer = NULL` | ✅ |
| 历史不回填（声明与库一致） | `sediment 191` 仍 `pending`/4 条规则/`final_answer=1`；`question 2562.short_answer` 仍是 `极限值为 \$` | 一致，符合声明 |

### 0.2 前端 A136 + B98

| 判据 | 证据 | 结论 |
| --- | --- | --- |
| 像题判定 | `web/src/utils/problem-detect.ts`（32 行，`MIN_LENGTH=12` + 行内 `$…$` / LaTeX 命令 / 明文记号 / 题干词 / 选项与编号） | ✅ |
| 发送闸门放宽 | `web/src/views/HomeView.vue:72 canSend`（有挂页即可发） | ✅ |
| 像题走建页 | `HomeView.vue:382-386` `looksLikeProblem` → `createPage({text})` → `markAutoRouted(pageId, text)` | ✅ |
| 消息体 | `{"content":"","pageId":N}`（v1.37 §5.3） | ✅ |
| 自动逐题解答 | `HomeView.vue:298 autoSolvePage`（`useSolveQueue` 串行、不显示 delta、800ms 轮询） | ✅ |
| 卡片显示答案 + 重试 | `web/src/components/MessagePageCard.vue:63 renderMarkdown(item.shortAnswer)`、`:123-126 .page-card__answer`（KaTeX 渲染、前缀纯文本）、`:133-136 retry`、`:22 refreshKey` | ✅ |
| 类型 | `web/src/api/types.ts:135`/`:169` 两处 `shortAnswer: string \| null` | ✅ |
| 文案 | `web/src/utils/copy.ts:100-106`（`autoRoutePrefix/autoRouteSuffix/autoRouteFallback/emptyUserContent/answerPrefix/cardRetry`） | ✅ |
| 三闸门（我自跑） | `typecheck EXIT=0`、`check:copy EXIT=0`（无裸中文无禁词）、`build EXIT=0` → `dist/assets/index-B21sNVn2.js` 1,110.39 kB / gzip **368.63 kB** | ✅ |
| 拦截式探针 | `node .tmp/ui-a136.mjs` **12/12 PASS** | ✅ |
| 真链路探针 | 他们首跑 7/8（第 7 条「刷新后答案仍在」红）；**我重跑 `ui-a136-real.mjs` 8/8 PASS**（pageId=882、`#2688` 答案非空、刷新后仍在） | ✅（见 §1.2） |

### 0.3 我对契约 v1.39 的审阅

后端直接改了 `docs/api-spec.md`（版本行、§3.7 十值行、§5.9「十个」措辞、changelog）。我逐处看过：措辞与实现一致（`gateRule` 十值、`solveState` 六值、`EnumContractTest` 由契约 §4.1 解析），**没有**擅自放宽任何字段或错误码。唯一漏项：两份手册 `:3` 的「依赖契约版本」没跟着升，我已补成 v1.39。

---

## 1. 三处要提请注意（都不是功能缺陷）

### 1.1 手册版本行漏同步（我补了）

`docs/backend-guide.md:3`、`docs/frontend-guide.md:3` 原为 v1.38，我已改 v1.39。以后改契约的人请顺手改这两行（格式各自不同：后端 `**api-spec vX（日期）**`、前端 `**api-spec vX**（日期）`）。

### 1.2 真链路探针第 7 条断言是「定长等待」，会抖

`web/.tmp/ui-a136-real.mjs:79-85` 在刷新后直接 `afterText.includes('答案：')` 判定。首次跑红、我重跑绿，差异在「自动解答恰好跑完没」。**建议（B99，0.1 人日）**：改成与第 3 条一样的轮询（每 300ms 重试、上限 60s），并把断言文本从固定「答案：1+1 的值为 2」改成正则 `/答案：\s*\S/`——模型每次给的中文表述不同，写死会偶发红。

### 1.3 `answerBodyConsistency` 在真上游覆盖率≈0（要你裁决）

后端自己在 `docs/backend-todos-036-impl-001.md` §4.4 写了：真上游 P4 的 `solutionMd` **通常不含「## 最终答案」段**，所以该规则**整条跳过**，只能靠假上游的 `FAKE_ANSWER_SECTION_MISMATCH=1` 复现。也就是说：这条规则目前在真实流量里几乎不工作，防的是「模型恰好写了答案段且与 `final_answer` 打架」的少数情况。

这暴露一个更本质的边界：**`final_answer` 本身错但格式正常（例如写 `2`）时，十条规则没有一条能拦**——那是内容正确性问题，按口径 55 只能靠触发式复核覆盖，闸门不测。

---

## 2. 待你裁决 / 可派

| 编号 | 内容 | 成本 | 我的建议 |
| --- | --- | --- | --- |
| **A137** | 改 P4 提示词让 `solutionMd` **始终**保留末尾「## 最终答案」段，使 `answerBodyConsistency` 在真实流量里可达 | 0.2 人日 | **做**——否则 v1.39 这条规则只是纸面存在 |
| **B99** | `ui-a136-real.mjs` 第 7 条改轮询 + 正则断言，去掉模型文案依赖 | 0.1 人日 | 做（只在测试侧，不动产品） |
| **B100** | 详情页/卡片展示 `shortAnswer` 与 `final_answer` 时统一走 Markdown 渲染（现在卡片已走，详情页面答区未核） | 0.2 人日 | 可选，等你看了详情页再定 |

**不做**：历史数据回填（`sediment 191` / `question 2562` 保持原样，符合「不回填」声明）；`GLEAN-2009`（页非 `parsed`）前端单独用例（成本高于收益，已有同一条 `catch` 兜底）。

---

## 3. 环境与遗留

- 8080 = pid **6436**（20:42 起，含新代码：`/enums` 十值实测通过）；5173 = pid **13368**；`demo-db` Up(healthy)。
- 探针造的数据留在 `demo_accept` 账号：`page 877/881/882`、`question 2685/2687/2688`、`sediment 194/196`。你要看证据就留着，要清我随时清（不要手工删卡片，有复习关联）。

---

## 4. 我的文档动作（已做）

1. 两份手册 `:3` → v1.39。
2. 本待办。
3. `docs/progress-001.md` 追加 §12（本轮结论 + 覆盖率边界）。
4. 提交（含三份回执与前后端实现）。

---

## 5. 给两端的一句话

- **后端（A137，若批准）**：改 `demo/src/main/resources/prompts/` 里 P4 那段的输出纪律——`solutionMd` 末尾必须有一段 `## 最终答案`，内容与结构化 `finalAnswer` **逐字一致**；改完用真上游重跑 `极限 sin(3x)/x` 一题，判据是 `sediment.gate_report` 里出现 `answerBodyConsistency=pass`（而不是整条缺失）。
- **前端（B99）**：见 §1.2，只改 `web/.tmp/ui-a136-real.mjs`，产品代码不动。
