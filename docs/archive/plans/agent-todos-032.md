# agent-todos-032 — round-033 核实与收口（wave 5 的尾巴）

> 版本：v1.0（2026-11-29）｜依赖契约：**api-spec v1.34（2026-11-29）**
> 对应交付：`docs/agent-todos-031-impl-001.md`（前端，131 行）、`docs/agent-todos-031-impl-002.md`（前端，113 行）、`docs/backend-todos-031-impl-001.md`（后端，78 行）
> 本文件只写「还要做什么」与「我核到了什么」。**不要**把本文件当唯一事实源，字段口径一律看 `docs/api-spec.md`。

---

## §0 核实表（我逐条核到代码 / 库 / 活体 / 自跑测试，不采信自述）

| 条目 | 交付自述 | 我的核法 | 结论 |
|---|---|---|---|
| `A127` `message.page_id` | 新增列 + 双写 | `demo/src/main/resources/db/migration/V16__message_page_id.sql`；`Message.java:25`、`MessageResponse.java:8`、`FollowupRequest.java:9`；`SolvePersistence.beginFollowup(...)` 两行都 `setPageId` | ✅ |
| `A127` 库内落地 | — | `select max(version::int) from flyway_schema_history` = **17**；`message.page_id is not null` = **10** 行 | ✅ |
| `A128` `pageId` 校验 | 2006/2009，且在 SSE 首字节前 | `FollowupService.java:73` + `:200 validatePage`；活体：不存在 → `404 GLEAN-2006`（125 字节 JSON）；非 `parsed` → `400 GLEAN-2009`（`details.reason`）；两者在 `Accept: text/event-stream` 下同样是 JSON（A126 生效） | ✅ |
| `A128` 双写 | 同请求两行同 `page_id` | 我自己的账号跑一次追问：`message` 304(USER)/305(ASSISTANT) 均 `page_id=808`；`GET /api/sessions/277/messages` 两条都带 `"pageId": 808` | ✅ |
| `A129` `/enums` 学科走词表 | 已改为词表生成 | `MetaController.java:68-99` 用 `subjectOptionService.activeSubjects()` + `putIfAbsent`；活体 `subject = MATH,NETWORK`（`labels.subject` 同源） | ✅ |
| `A104` 每日自动建卡 | 04:30、≥3 条沉淀 | `demo/src/main/java/com/glean/task/CardAutoTask.java`（157 行，`@Scheduled(cron="0 30 4 * * *")`、`MIN_SEDIMENTS=3`、按 `Asia/Shanghai` 当日去重、只取 `confirmed` 典型题）；`demo/src/test/java/com/glean/task/CardAutoTaskTest.java` | ✅ |
| `cardOrigin` 四值 | `AUTO` 落库 | `V17__card_origin_auto.sql` 重建 CHECK；库内 `card` = `MANUAL 20 / SEDIMENT 8 / SUGGEST 2`（开发库无 AUTO，AUTO 只在测试库造，属正常） | ✅ |
| 后端回归 | `78/0/0/12` | 我自跑带 `GLEAN_DB_TESTS=true`（日志 `demo/.tmp/test-20261129-175151.log`）：`Tests run: 78, Failures: 0, Errors: 0, Skipped: 1` + **BUILD SUCCESS** | ✅（skip 数差异见 §1-1） |
| 前端 `B92` 消息内题目卡 | 真链路 11/11 | `web/src/components/MessagePageCard.vue`（新，`listQuestions({pageId})` 按页缓存，只有 `HomeView.vue` 用） | ✅ |
| 前端 `B74` 卡片四态 | 5/5 | `web/src/utils/copy.ts:313-316` 含 `originAuto: '系统生成'`，被 `CardListPanel.vue`、`CardDetailView.vue` 使用 | ✅ |
| 前端 `B93/B90/B95/B67–B70` | 均完成 | `SedimentListPanel.vue`（291 行）在；`types.ts:15 SubjectCode = string`（旧联合类型已删）；`upload.ts:23-24` 不再写死 `MATH` | ✅ |
| 前端三闸门 | exit 0 | 我自跑（日志 `web/.tmp/gates-20261129-175236.log`）：`typecheck exit=0`、`check:copy exit=0`、`build exit=0`；`dist/assets/index-_AtN304l.js` **1,110.72 kB / gzip 368.67 kB** | ✅ |

---

## §1 我的三处纠正 / 裁定

1. **skip 数差异不是问题**：交付报 `78/0/0/12`，我跑出 `78/0/0/1`，因为开了 `GLEAN_DB_TESTS=true` 让 11 个依赖真库的用例真正执行。**今后报测试结果必须写清楚是否开了这个开关**，否则两份数字对不上会浪费一轮排查。
2. **前端交付的 `CONTRACT-ISSUE`（沉淀列表无 `mastery`）——裁定：不新增字段**。掌握度是**知识点维度**数据（`mastery` 表 + `LibraryNode.mastery` / `KnowledgePointDetail.mastery`），沉淀本身没有掌握度。前端用已经拉过的 `GET /api/library/tree` 按 `knowledgePointIds` 映射（多知识点取**最大**），查不到显示「—」。已写进契约 §5.5（v1.34）。**注意**：现在的文案「列表接口不含掌握度，进详情查看」是**错的**——进详情也没有，必须一起改（见 §3）。
3. **`/enums` 真实漂移**：活体 `GET /api/meta/enums` 返回 `solveState` 5 值（缺 `invalid`）、`gateRule` 4 值（缺四条可选规则）。后端交付 §4.5 自己也记了这条观察，但**观察不等于处理**。已写进契约 §5.9（v1.34）并派 **A130**。

---

## §2 后端 `A130` — `/api/meta/enums` 与 §4.1 逐字对齐

**目标**：`GET /api/meta/enums` 返回的每个枚举数组，必须与 `docs/api-spec.md` §4.1 全表**逐字一致**（不含 `labels` 亦可，含则同源）。

**必做**
1. `solveState` 补 **`invalid`** → `["pending","running","done","skipped","failed","invalid"]`。
2. `gateRule` 补全八字：`confidence`、`solutionDepth`、`methodPresent`、`errorCauseEvidence`、`solvability`、`answerUniqueness`、`answerOptionConsistency`、`noSolutionClaim`。
3. 顺手把 `MetaController` 静态枚举表里那行留着但已被 `putIfAbsent` 覆盖的 `subject` 死代码删掉（`A129` 之后它是陷阱）。

**判据（全部要有证据）**
- `curl -s localhost:8080/api/meta/enums` 输出里 `solveState` 长度 = 6、`gateRule` 长度 = 8。
- 写一个用例（放 `demo/src/test/java/com/glean/m2/`）：从 `api-spec.md` 读 §4.1 表格解析出的期望集合与接口返回逐一比对；**读不到契约文件时跳过而不是失败**（避免 CI 没有 `docs/`）。
- `mvnw -B test` 通过，并在回执里写清是否开 `GLEAN_DB_TESTS`。

**不要做**：不要为了「一致」去改 §4.1；不要给 `/enums` 加别的新枚举。

---

## §3 前端 `B96` — 沉淀列表的掌握度改用知识点掌握度

**现状**：`web/src/components/SedimentListPanel.vue:160` 恒显示「—」，`:17` 注释与 `web/src/utils/copy.ts:393 masteryUnavailable`（「列表接口不含掌握度，进详情查看」）都在陈述一个**不成立**的理由。

**必做**
1. `SedimentListPanel` 拿当前学科（页面已有 `subject` 筛选）的 `GET /api/library/tree` 结果，建 `knowledgePointId → mastery` 映射；行内按 `item.knowledgePointIds` 取**最大值**渲染现有四档文案（`COPY.library.mastery0..3`）。
2. 无法映射（无知识点 / 树里没有 / 掌握度为 `null`）才显示「—」，`title` 改成**真话**：`COPY.library.masteryUnavailable = '该题尚未关联知识点，暂无掌握度'`（或同等措辞，中文可用，不要裸中文写死在模板里，走 `copy.ts`）。
3. 树请求失败时**降级**：整列显示「—」，不得让整页报错、不得每个行各发一次请求（树只拉一次，`useSubjects` 那种一次加载模式）。

**判据**
- 用一个有 `mastery=3` 知识点的账号进个人库列表：对应行显示「熟练」，`Network` 里 `GET /api/library/tree` **只 1 次**。
- 断网/500 注入：整列「—」、无红色报错弹窗、无未捕获异常。
- `npm run typecheck`、`npm run check:copy`、`npm run build` 三闸门 exit 0，回执写 `index-*.js` 的 kB 与 gzip。

---

## §4 前端 `B97`（可选，低优先）— 注释与死文案清理

- `web/src/views/HomeView.vue:23` 还留着「契约 v1.31 的 message 还没有 pageId」——v1.32 已下发，`MessagePageCard` 就是靠它工作的。改成事实描述或删掉。
- `copy.ts:392` 的注释同样过时（与 §3 一起改）。
- **不要**为了这两行单独跑一轮；跟 `B96` 一起交。

---

## §5 我的文档动作（本轮已完成）

| 动作 | 文件 | 结果 |
|---|---|---|
| 契约升 **v1.34** | `docs/api-spec.md` | `:3` 版本行；`:837` §5.5 掌握度口径；`:1124` §5.9 `/enums` 与 §4.1 对齐要求；`:1623` changelog v1.34 |
| 两份手册依赖版本 | `docs/backend-guide.md:3`、`docs/frontend-guide.md:3` | 均 → `api-spec v1.34（2026-11-29）` |
| 本文件 | `docs/agent-todos-032.md` | 新建 |

---

## §6 给两端的原话（可直接转贴）

**后端**：`/api/meta/enums` 现在 `solveState` 只有 5 个值、`gateRule` 只有 4 个，与契约 §4.1 不符（少 `invalid` 和四条可选规则）。请按 `docs/agent-todos-032.md §2` 补齐 `A130`，并加一个「从 `docs/api-spec.md` §4.1 解析期望集合并比对」的用例；回执里写清是否开了 `GLEAN_DB_TESTS`。

**前端**：沉淀列表的「掌握度」现在是恒「—」+ 一句错文案（进详情也没有）。请按 `docs/agent-todos-032.md §3` 做 `B96`：用 `GET /api/library/tree` 的 `mastery` 按 `knowledgePointIds` 取最大值映射，树只拉一次，失败降级「—」，文案改成真话；顺手清 `HomeView.vue:23` 与 `copy.ts:392` 的过时注释（`B97`）。三闸门要过，回执带 `index-*.js` 的 kB 与 gzip。
