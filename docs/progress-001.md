# progress-001 · 进度快照（2026-11-28 21:35）

> 口径：本文件是**某一时刻的快照**，不是长期规划；规划见 `docs/refactor-consolidated-001.md`，字段权威见 `docs/api-spec.md` v1.28。
> 数据来源：我自己在代码与库里查的（控制器注解、迁移目录、`web/src/views`、`mvnw test`），不是交付方自述。

## 1. 整体坐标

| 维度 | 当前值 | 依据 |
|---|---|---|
| 契约版本 | **v1.28** | `docs/api-spec.md:3` |
| 端点 | **65 个**（17 个控制器，注解计数 65） | `demo/src/main/java/com/glean/controller/*.java` |
| 表 | **22 张** | 契约 §3 |
| 迁移 | **V1–V14**（14 个，无跳号） | `demo/src/main/resources/db/migration/` |
| 错误码 | **42 个** | 契约 §7 |
| SSE 事件 | 6 个 + 1 条心跳注释 | 契约 §6 |
| 后端测试 | **62 通过 / 0 失败 / 11 跳过** | 我跑 `mvnw -B test`（BUILD SUCCESS） |
| 前端视图 | **18 个**（16 主站 + 2 管理台） | `web/src/views/` |
| 前端体积 | 主入口 gzip ≈ **358.5 kB**；ECharts 只在 `/admin` 分片 | 交付实测 + 我核 `dist` |
| 公共库数据 | **32 知识点 / 40 题 / 11 条 PREREQ** | V5 种子 + 库内 `public_question` 40 行 |
| 用户数据 | 开发库 `app_user` 301 行（1 ADMIN） | `docker exec demo-db psql` |

## 2. 按 PRD 模块的完成度

✅ = 已完成并有实测；⚠️ = 可用但缺字段/待验收；❌ = 未实现

| PRD 模块 | 端点 | 前端 | 状态 |
|---|---|---|---|
| 账号与身份（注册/登录/刷新/me/登出） | `/api/auth/*` 5 个 | `LoginView` | ✅ |
| 拍照建页（上传图片 + 学科/提示） | `POST /api/pages` | `WorkbenchView` | ✅ |
| OCR 与拆题（重解析/合并/框选） | `/api/pages/{id}/reparse`、`questions/merge`、`crop` | 同上 | ✅ |
| 逐题解答（SSE，含追问/重试/跳过/作废） | `/api/questions/{id}/solve` 等 8 个 + `/api/sessions/*` 5 个 | `SolveView` | ✅ |
| 闸门检查（8 条规则，四条常驻 + 四条可选） | 随 `sediment.gateReport` | `SedimentDetailView` | ✅ |
| 待定区（列表/详情/确认/驳回/编辑/删除/相似） | `/api/sediments/*` 8 个 | `PendingView` | ✅ |
| 个人库（树 + 知识点页） | `/api/library/*` 2 个 | `LibraryView`、`KnowledgePointView` | ✅ |
| 卡片（增删改查 + 关联沉淀 + 建议） | `/api/cards/*` 8 个 | `Card*View` 3 个 | ⚠️ 缺 `card.origin`（来源）→ v1.30 |
| 复习（到期/会话/记录/统计） | `/api/reviews/*` 5 个 | `Review*View` 4 个 | ✅（漏斗优化按所有者要求暂不动） |
| 公共库（浏览，仅 ADMIN） | `/api/public/*` 3 个 | 管理台页签 | ✅ |
| 管理台 · 流量与计费 | `GET /api/admin/stats` | `AdminDashboardView`（ECharts） | ⚠️ **待所有者验收** |
| 管理台 · 公共题管理 + CSV 导入/回滚 | `/api/admin/public-questions` 2 个 + `/api/admin/import/*` 3 个 | `AdminPublicQuestionsView` | ⚠️ 待验收（B80 已通） |
| 管理台 · 学科词表 | `/api/admin/subjects` 4 个 | 同上 | ⚠️ 种子只有 `MATH`/`NETWORK` 两项（10 项待所有者验收后补） |
| **对话式（粘贴文本建页）** | — | — | ❌ `POST /api/pages` 只有 `file` 必填、无 `text` 入参；`page.source` 无 `TEXT` 值 → **v1.29** |
| **我的一页（个人统计）** | — | `ProfileView` 仅展示 `me` | ❌ 缺 `GET /api/me/stats` → **v1.30** |
| **学科自动识别接线** | — | — | ❌ 缺 `SubjectResolver`、`GET /api/meta/subjects`、`PATCH /api/questions/{id}/subject` → **v1.31** |

## 3. 按工作包的人日口径

蓝图 `docs/refactor-consolidated-001.md` 六包合计 **19.3 人日**：

| 包 | 内容 | 人日 | 状态 |
|---|---|---|---|
| A | 地基（角色、鉴权、`me.role`） | 0.5 | ✅ 已落地（v1.26/v1.27） |
| B | 管理台（看板 + 公共题 + 学科 + 导入） | 6.3 | ✅ 已落地（v1.26–v1.28） |
| C | 对话式（文本建页） | 5 | ❌ 未开始（v1.29） |
| D | 个人库增量 | 1.2 | ❌ 未开始 |
| E | 学科接线 | 5 | ❌ 未开始（v1.31） |
| F | 卡片增量 | 1.3 | ❌ 未开始（v1.30） |

**进度**：约 **6.8 / 19.3 人日（35%）** 的重构工作量已落地；剩余 **12.5 人日**。
注意：这是**重构包**口径，不含此前 M1/M2（拍照建页 → 拆题 → 解答 → 沉淀 → 个人库 → 卡片 → 复习）那段早已完成的主体功能。

## 4. 下一步（已派发/待派发）

| 批次 | 内容 | 状态 |
|---|---|---|
| 待办 025 | A117（preview 覆盖同 sha 旧批次）、B81（`summary` 五键）、B82（409/400 分开）、B83（探针收尾自清） | ✅ 已派发 |
| v1.29 | 对话式：`page.source=TEXT`、`POST /api/pages` 的 `text` 入参与 `file` 二选一、`question.short_answer` | 待上 |
| v1.30 | 卡片 + 我的：`card.origin`、`GET /api/me/stats` | 待上 |
| v1.31 | 学科：`SubjectResolver`、`GET /api/meta/subjects`、`PATCH /api/questions/{id}/subject`、学科种子补到 10 项 | 待上 |

## 5. 环境与运维现状

- 8080：**别人的实例**（pid 13772，健康 UP）——我不重启、不动。
- 15432：`demo-db`（pgvector pg16）在跑。
- 5173：**未起**（所有者明确「现在不需要起」）。

## 6. 已知欠账（不影响验收，但要记着）

1. 管理台**尚未被所有者验收**（验收后才谈学科种子补 10 项）。
2. 复习漏斗优化按所有者要求**暂不做**，等卡片与「我的」页完成。
3. `validated AND error_count>0` 的坏批次在 B83 落地前仍会反复出现（清理脚本兜底）。
4. 学科自动识别未接线 → 学科目前靠建页时手选 + 公共库种子，未从题面推断。

## 7. 更新（2026-11-28 21:55，统一派发批次之后）

- 契约已升 **v1.29**：端点 65 → **68**（新增 `PATCH /api/questions/{id}/subject`、`GET /api/meta/subjects`、`GET /api/me/stats`），`short_answer`/`card.origin` 入表（22 张不变）。
- 版本路线合并：**对话式 + 卡片来源 + 我的统计全部并入 v1.29**（统一派发批次 `docs/agent-todos-026.md`），只剩 **学科自动识别接线落 v1.30**。
- 因此 §4 里「v1.29 对话式 / v1.30 卡片+我的 / v1.31 学科」的排期**作废**，以本段为准。
## 8. 更新（2026-11-28 22:20，round-029 核实之后）

- 统一批次 026 的 A117–A123 / B81–B87 **全部落地并被我逐条核实**（活体探针 + 库内数据 + 22:14 测试 74/0/11），契约升 **v1.30**（追认 + 三处过时表述纠正）。
- **功能侧四个目标全部完成**：文本建页（对话式入口）、卡片来源、个人统计（我的页六组）、学科词表与改学科；学科自动识别（\SubjectResolver\）随批落地，不再单占版本。
- 因此 **§4 排期只剩「验收与数据」**：① 管理页验收（等所有者）；② 学科种子补到 10 项（等验收后所有者发起）；③ 个人库掌握度与卡片复习漏斗。
- 唯一在网缺陷：**B88**（\web/src/views/PendingView.vue:74-75\ 待定区学科徽标硬编码 \MATH\/\NETWORK\，绕过词表）。派单与纪律见 \docs/agent-todos-027.md\。

## 9. 更新（2026-11-29 15:45，剩余任务一次派发）

- 契约再升两版：**v1.32**（A126 错误响应固化 + `message.pageId` 解阻 B59）、**v1.33**（`pageId` 双写、`cardOrigin` 增 `AUTO`、`/enums` 的 subject 必须来自词表）。端点 **68** / 表 **22** 未变。
- 按「六个包」重算的真实完成度：**≈16.4 / 19.3 人日（85%）**。A 地基、B admin+公共库管理 **整包完成**；C/D/E/F 各自只剩最后一两块。

| 包 | 剩余 | 事项 |
|---|---|---|
| C 对话式 | 0.7 | A127/A128 → B92（消息内题目卡） |
| D 个人库重组 | 1.2 | B67/B68/B69/B70（一行一条沉淀、筛选、URL 同步、按角色显隐） |
| E 学科开放化 | 0.2 | A129（`/enums` 读词表）+ B95（前端去硬编码）；B57 学科管理页等验收后再做 |
| F 卡片自动化 | 1.3 | A104（`origin=AUTO` 自动建卡，每日 04:30）→ B74（系统生成徽标） |
| 审计 | 0.1 | B93 补 B89/B90 回执（至今无证据） |

- 五波派发与逐条判据见 **`docs/agent-todos-031.md`**（波 0 B93 → 波 1 A127/A128+B92 → 波 2 A129+B95 → 波 3 B67–B70 → 波 4 A104+B74 → 波 5 清账）。
- 我核到的两套真相（本轮重点）：`MetaController` 的 `/api/meta/enums` 仍硬编码 `subject:[MATH, NETWORK]`；前端仍有 `types.ts` 的 `'MATH'|'NETWORK'` 与 `upload.ts` 的 `ref('MATH')`。已由 A129/B95 收口。
- **`CardAutoTask` 类不存在** → A104 未做，B74 徽标因此一直没有数据源（此前判「不落」是基于「没有自动建卡」这个事实，本轮随 A104 一起解禁）。

## 10. 更新（2026-11-29 17:56，round-033 核实之后）

**人日**：≈ **18.4 / 19.3（95%）**，工作树干净，提交 `3355eb6`。

- **五波全部交付完毕并被核实**：wave0 B93、wave1 A127/A128+B92、wave2 A129+B95、wave3 B67–B70、wave4 A104+B74。核实依据见 `docs/agent-todos-032.md §0`（代码行 + 库内 `flyway=17` / `message.page_id is not null=10` / `card` 三来源计数 + 我自跑 `78/0/0/1（GLEAN_DB_TESTS=true）` + 三闸门 `index-_AtN304l.js` gzip 368.67 kB）。
- **剩余 0.9 人日**：`A130`（`/api/meta/enums` 的 `solveState` 缺 `invalid`、`gateRule` 缺四条可选规则，属真实漂移）+ `B96`（沉淀列表掌握度改成「按知识点掌握度映射」，并改掉那句错文案「进详情查看」）+ `B97`（两处过时注释，随 B96 一起交）。派发见 `docs/agent-todos-032.md`。
- **B89/B90 至今没有回执**：库内 `TESTSUB` 曾 ACTIVE 现已删/禁用，说明有人跑过收尾但没交证据；`docs/agent-todos-031.md §2` 波 0 的这条仍算欠账。
- **环境**：8080 = pid 7404（另一侧实例，含 V17 代码）、5173 = pid 9008、`demo-db` 在跑；我本轮探针造的数据已清（`page` 762 行回到原值、`message.page_id` 非空 10 行、会话 277 已删）。

## 11. 更新（2026-11-29 18:20，round-034 复核之后 — 重构收口）

**结论：六个工作包全部完成，无「必做」项。** 人日口径 **19.3 / 19.3**。

- **`A130`（enums 对齐）我复核通过**：活体 `GET /api/meta/enums` → `solveState` **6** 值（含 `invalid`）、`gateRule` **8** 值；`MetaController.java:39` / `:52-53` 与 §4.1 逐字一致；新增 `demo/src/test/java/com/glean/m2/EnumContractTest.java` 从契约 §4.1 解析期望集合比对，我这轮跑出来 `Tests run: 1, Skipped: 0`（0.119 s，说明真的解析了契约而不是走「文件缺失即跳过」）。
- **`B96`（掌握度映射）我复核通过**：新增 `web/src/composables/useLibraryTree.ts`（模块级 `cached` + `inflight` 单飞，`masteryOf()` 按 `knowledgePointIds` 取最大值），`SedimentListPanel.vue:87-95` 用它渲染四档、无值时「—」；文案改为真话 `masteryUnavailable: '该题尚未关联知识点，暂无掌握度'`（`copy.ts:393`）。`B97` 过时注释已清（`HomeView.vue:23` 现写 v1.33 `message.pageId`）。
- **我自跑的回归**：后端 `mvnw -B test`（**未开** `GLEAN_DB_TESTS`）→ **79 / 0 / 0 / 12 skipped** + BUILD SUCCESS；前端 `typecheck 0` / `check:copy 0` / `build ✓ 10.54s`，`dist/assets/index-DiyOx5fG.js` **1,110.72 kB / gzip 368.66 kB**（`AdminDashboardView` 561.90/192.62 仍在 admin 分片）。
- **契约升 v1.35**：只改一句——§5.9 原来写着「实测当前实现漏了…已派 A130」，现改为「A130 已补齐（v1.35 复核：6 值 / 8 值）」并指向 `EnumContractTest`。**契约不许留过时断言**，这条本身也是纪律。

### 剩下的都不是「必做」（要么已裁定不做，要么等所有者验收后再定）

| 项 | 状态 |
|---|---|
| `B89`/`B90` 回执 | **唯一真欠账**：库内 `TESTSUB` 曾被跑过又撤掉，但没有回执证据；不影响功能 |
| `B57` 学科管理页 | 已裁定不做（所有者验收管理台后再定） |
| 学科种子扩到 10 项 | 所有者明确「不用补」 |
| 单题 CRUD（`B-05`） | 契约不做 |
| 复习漏斗改版 | 所有者定「先不动」 |
| `card.origin=SUGGEST` 落表（`A124`） | 判不落（`AUTO` 已覆盖「系统生成」需求） |
| 主入口 gzip 358→368 kB | 观察项，非缺陷 |

---

## §12 更新（2026-11-30 21:00）：round-036 交付核实通过，答案闸门落地

**结论**：`A135`（答案闸门两值 + `/enums` 十值）与前端 `A136`+`B98`（自动判定题目、消息内逐题解答、卡片显示答案/重试）**全部核实通过**，契约由后端随实现升到 **v1.39**（我审过并补了两份手册的版本行）。六个工作包仍是 19.3/19.3，但「对话即入口」这条主线现在才真正跑通：贴图/贴题 → 建页拆题 → 可直接发送 → 自动逐题解答 → 卡片直接显示最终答案。

**我自跑的证据**：`mvnw -B test` **86 / 0 / 0 / 12 skipped**；`typecheck` / `check:copy` / `build` 三闸门 exit 0，`index-B21sNVn2.js` 1,110.39 kB / gzip **368.63 kB**；`ui-a136.mjs` 12/12；`ui-a136-real.mjs` 我重跑 **8/8**（他们首跑 7/8 是第 7 条定长等待抖动）；库内 `sediment 194` = `draft` + `answerBodyConsistency=fail` + `question 2565.short_answer=NULL`，`sediment 196` = 正确答案 3 且规则全 pass。

**新登记的边界（不是缺陷，是覆盖率事实）**：
- `answerBodyConsistency` 只在正文含「## 最终答案」段时触发，而真上游 P4 通常不产该段 → **真实流量里这条规则基本不触发**（待办 037 提 **A137** 让 P4 始终保留答案段，0.2 人日）。
- 十条规则仍不测「`final_answer` 格式正常但内容错」——按口径 55 归触发式复核与人看，闸门不得暗示内容正确（界面文案已按 v1.31 只声明形式维度）。
- 探针数据（`page 877/881/882`、`question 2685/2687/2688`、`sediment 194/196`）留在 `demo_accept` 当证据。
---

## 13. 收尾结论（2026-11-30 22:05）

**结论：重构的六个工作包全部完成，功能面可以收尾。** 契约升 **v1.40（收尾冻结版）**，冻结声明写在 `docs/api-spec.md` §8 末尾。

本轮（round-038）我自己跑出来的证据：

| 项 | 证据 |
| --- | --- |
| P1 提示词去废话/去虚假承诺 | `prompts/chat.md:6` 篇幅 120 字/3 句、`:14` 禁承诺硬约束、`:20` 反例行；实现方真上游三次 60/61/74 字、禁用字样 0 命中 |
| P2 开场白不调模型 | 我活体：文本页 2 题 → `POST /api/sessions/{id}/messages {"content":"","pageId":910}` → 事件恰 `meta → delta → done`，delta 文案「这一页共 2 题，答案显示在下方题目卡片。」，落库 `model=PAGE_ACK, tokens_in=0, tokens_out=0, status=done` |
| P3 短答按题型 | `ShortAnswerExtractor.java:29 enum Kind` / `:80 extract(stemMd, solutionMd)` / `:107 kindOf`；调用方 `SolveService.java:187` 已传题面；实现方 `question 2700→"C"`、`2701→"B"`、`2702→"9"`，单测 14/14 |
| P4 对话区宽度 | `HomeView.vue:710 max-width: 1200px`、`:921 @media (max-width: 1279px)`、`:926 max-width: none` |
| 后端回归 | 我自跑 `mvnw -B test` = **94 / 0 / 0 / 12 skipped** + BUILD SUCCESS |
| 前端三闸门 | 我自跑 `typecheck EXIT=0`、`check:copy EXIT=0`、`build EXIT=0`，`index-BNKLMbuz.js` 1,110.39 kB / gzip **368.64 kB**，主入口无 echarts |

**仍不覆盖的东西（已知边界，不是缺陷）**：闸门只做形式检查、不声明答案正确；历史 `short_answer` 不回填；`card.origin=SUGGEST` 不落表；学科种子只有 `MATH`/`NETWORK`；复习漏斗未改造；单题 CRUD 与学科管理页不做；`B89/B90` 的探针回执**不再要求**（关账理由：B89 要证的是「词表加一项能不能出现在 `/enums` 与下拉里」，我 2026-11-29 14:35 实测 `TESTSUB` 在词表时 `/api/meta/subjects` 返回 3 项、置 `DISABLED` 后消失；B90 要证的三条真链路我同期活体验过 `POST /api/pages`(text)=201、`GET /api/me/stats`=200 六组键、`GET /api/meta/subjects`=200——回执只是把已验的事再写一遍，不值一次探针）。
