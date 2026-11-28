# 第十八轮：round-17 核实结论 + 一处环境隐患（agent-todos-018）

> 版本：**v1.1**（2026-11-27）
> 针对：`docs/agent-todos-017-impl-001.md`（前端 B46）与 `docs/backend-todos-017-impl-001.md`（后端 A67/A68/A69）
> 契约基线：`docs/api-spec.md` **v1.20**（本轮无契约改动）
> 纪律：本文只新增；代码改动一律写成待办由用户转发

---

## 0. 结论表

| 项 | 结论 | 我的独立证据 |
|---|---|---|
| A67 改名 + V10 迁移 | ✅ **成立** | 库里 `optionCheck` **0 条**、`answerUniqueness` **5 条**（4 pass + 1 fail）；`flyway_schema_history` 第 10 行 `gate rule rename` `success=true`；`GateService.java:147/150/154` 三处字面量已是新名 |
| A68 真 fail 样本 | ✅ **成立** | `sediment 131` `status=draft`、5 行、末行 `answerUniqueness:fail`，reason 原文「单选题给出 2 个选项（B、D），请确认是否漏看「多选」或答案有误」 |
| A69 测试解耦 | ✅ **成立** | 我自己跑 `mvnw -B test`（不设 `GLEAN_DB_TESTS`）→ **47 tests / 0 failures / 0 errors / 11 skipped / BUILD SUCCESS / exit 0**；4 个真库类 `:21/:24/:29/:33` 都有 `@EnabledIfEnvironmentVariable(GLEAN_DB_TESTS)` |
| B46 前端改名 | ✅ **成立** | `web/src` 内 `optionCheck` 只剩 `types.ts:143`（`quality` 字段，按要求未动）+ `:236` 沿革注释；`copy.ts:351/352/369/371` 与两个 view 的 `RULE_LABEL`/`ruleHint` 全换新名，无 `gateOptionCheck` 残留 |
| 同批上线约束 | ✅ 已同批完成 | 前端不再有「中间态」问题：契约 v1.20、后端改名、V10 迁移、前端改名四件事已同时落地 |

**改名前后的规则分布（我查的，`demo-db` / `glean`）**

| rule | pass | fail |
|---|---|---|
| `answerUniqueness` | 4 | 1 |
| `solvability` | 1 | 1 |
| `confidence` | 79 | 6 |
| `solutionDepth` | 76 | 9 |
| `methodPresent` | 80 | 5 |
| `errorCauseEvidence` | 85 | 0 |

---

## 1. 需要你知道的一处隐患（不是本轮交付的错，是既有设计的坑）

后端 §4.1 自己报了：**V10 是在一次 `GLEAN_DB_TESTS=true` 的测试跑里被 Flyway 提前应用的**，所以他没能取到"迁移前"快照。

问题不在这次快照缺失，而在机制本身——**任何会让 Spring 上下文启动的测试，都会对这个开发库执行 Flyway 迁移，并可能写入/改动数据**。这次正好是"迁移一个未来版本"，所以无害；换成"测试里插了几条 sediment 又没清干净"这就是数据污染。

- 现状：`A69` 的开关把真库测试挡在默认路径外（很好），但**打开开关跑测试时，打的仍是开发库 `glean`**（`spring.datasource.url` 走 `${DB_NAME:glean}`，测试 profile 未覆盖库名）。
- 建议处置（**A70**，P2）：给测试一个独立库（如 `glean_test`）或独立 schema —— `src/test/resources/application-local.yml` 覆盖 `spring.datasource.url` 指到 `glean_test`，并在 README/交付说明写「跑 DB 测试前先 `createdb glean_test`」；或退一步：DB 测试统一用 `@DynamicPropertySource` 把库名改成 `glean_test`，**不改默认配置**。
- 判据：`GLEAN_DB_TESTS=true mvnw -B test` 全绿，且**开发库 `glean` 的 `sediment` 行数与 `flyway_schema_history` 最高版本在测试前后不变**。

---

## 2. 剩余待办（都在旧清单里，没有新增）

| 项 | 状态 | 说明 |
|---|---|---|
| **B47** 前端真链路复核 | **现在可做** | A68 已落地：`FAKE_OPTION_DOUBLE=1` + 后端 `local,local-fake` → 跑一道含 `(A)(B)(C)(D)` 的题 → 详情页/待定区应显示「答案唯一性 · 未通过」+「指向答案本身，与题面无关」。前端 §0 最后一行仍是"未做"，补一次即可。 |
| **A70** 测试库隔离 | 新增（P2） | 见 §1 |
| **A41** 价目表校准 | ⛔ 仍阻塞 | 等百炼免费额度（每模型 1M）用尽后按账单重填 `application.yml:86-92` |
| **B40** 流式结束后突出 `## 最终答案` | 可选 | 一直未做，不影响功能 |

---

## 3. 新增口径

- **59** 测试上下文不得作用在生产/开发库上：凡测试会让 Spring 启动（含 Flyway、`@Scheduled`、定时清理任务），必须指向**独立库或独立 schema**；「测试跑出来的迁移记录」即使在开发库上，也说明隔离缺失，不能当正常现象。
- **60** "迁移前快照"这类**一次性证据**要在迁移之前主动取；被其它动作抢先应用时，用「结构证明 + 重跑幂等（`UPDATE 0`）+ 摘要不变」替代，但必须在交付里显式声明替代关系（后端本轮做对了）。

---

## 4. 可直接粘贴的派发语

**给后端对话：**

> round-17 已核实通过（改名 + V10 + A68 样本 + 测试解耦我都独立验过：库内 `optionCheck` 0 条、`answerUniqueness` 5 条，`sediment 131` 为 `draft` 且末行 `answerUniqueness:fail`；不设 `GLEAN_DB_TESTS` 跑 `mvnw -B test` = 47/0/0/11 skipped、exit 0）。
> 请接 `docs/agent-todos-018.md` 的 **A70**：把 `GLEAN_DB_TESTS=true` 时的库指向独立库 `glean_test`（推荐 `src/test/resources` 覆盖或 `@DynamicPropertySource`，**不改默认配置**），理由是现在打开开关跑测试仍会迁移/写入开发库 `glean`。判据见该文档 §1。

**给前端对话：**

> round-17 已核实通过（`web/src` 内只剩 `types.ts:143` 的 `quality.optionCheck`，其余全改名；未知 `rule` 兜底未退化）。
> 请补 **B47**：后端 A68 已落地——`$env:FAKE_OPTION_DOUBLE='1'` + `fake-upstream.mjs --port 8000` + 后端 `--spring.profiles.active=local,local-fake`，跑一道含 `(A)(B)(C)(D)` 的题，然后在详情页与待定区各截一张「答案唯一性 · 未通过」的真数据图；`sediment 131` 已存在（`draft`），也可直接打开它复核。

---

## 5. B40 定稿（用户 2026-11-27 指示执行，此前一直是"可选未做"）

**目标**：流式结束后让用户一眼看到最终答案。**只做可见性/定位**，不动渲染管线、不抽取答案文本。

**做什么**

1. `done` 帧到达后（每题只跑一次），在渲染容器里找 `h1`–`h3` 中 `textContent.trim()` 以「最终答案」开头的那个标题 → 给它挂上稳定 id（如 `answer-anchor-{messageId}`）。
2. 找到 → 在该消息块右上角显示一个文字按钮「跳到最终答案」；点击 `scrollIntoView({ block: 'center', behavior: 'smooth' })`，并给该标题加 1.2s 的短暂高亮（class 如 `answer-anchor--flash`，到时移除）。
3. 找不到 → **什么都不显示**（无按钮、无占位、无日志噪音）。结构是模型建议而非契约，必须容错。

**不做什么**

- ❌ 不在 markdown 源上用正则切出答案片段（口径 40：任何"从正文提取答案"的逻辑落地前必须先升契约）。
- ❌ 不改 `renderMarkdown` 的「抽占位符 → markdown-it → 回填 KaTeX HTML」三段式，也不改 `html:false`。
- ❌ 不在流式过程中执行（每帧查 DOM 会抖），只在 `done` 之后一次。
- ❌ 不隐藏/折叠其他小节。

**边界**

- 重解同一题再次 `done` → 先清掉旧锚点 id 再重算，避免重复 id。
- 批量队列：每题独立锚点（id 带 `messageId`），按钮只作用于本条消息。
- 文案走 `web/src/utils/copy.ts` 新键（`check:copy` 禁裸中文）：`solve.jumpToAnswer`。

**验收（5 条，全部要给证据）**

1. 含 `## 最终答案` 的题：`done` 后按钮出现，点击后该标题进入视口（可断言 `getBoundingClientRect().top` 落在视口内）。
2. 不含该小节的题（如 CHAT 或旧格式）：无按钮、无 console 错误、无页面异常。
3. 流式进行中按钮不存在（只在 `done` 后出现）。
4. 批量队列里连续两题：锚点 id 不冲突，按钮各自作用于自己的消息。
5. `npm run typecheck` / `npm run check:copy` / `npm run build` 全绿。

**影响面**：纯前端、无需后端改动、**不需要升契约**（无接口形状变化）。

## 6. 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-11-27 | 首版：round-17 五项全部核实通过（含我自跑的测试结果与库内计数）、新增 A70（测试库隔离）与 B47（真链路复核）、口径 59–60 |
| v1.1 | 2026-11-27 | 新增 §5 **B40 定稿**（用户指示执行）：流式结束后定位并高亮 `## 最终答案`，只做可见性、不抽取正文、不升契约；含 5 条验收。原变更记录顺延为 §6 |
