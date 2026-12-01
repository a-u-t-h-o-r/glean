# 重构批次汇总与收尾总表（consolidated-001）

> 版本：**v1.0**（2026-11-28）
> 定位：把 2026-11-28 这一整批对话（对话式改造 / 学科开放 / 个人库重组 / 卡片自动化 / 去访客与 admin / 管理台视觉）**汇总成一张可执行的总表**，并列出全部收尾工作与待决项。
> 权威关系：字段/枚举/端点 → `docs/api-spec.md`（当前 **v1.25**）；业务规则 → `PRD-产品功能蓝图.md`（当前 **v1.1**）；本文只做**排期、编号索引与收尾清单**，不复述字段与规则。
> 读者：所有者（决策）+ 三个实现对话（后端 / 前端 / 公共库维护者）。

---

## 0. 一句话

**这批对话只落地了"决定"与"设计"两层：PRD 升 v1.1、契约升到 v1.25（仅身份模型）**；此外五份设计文档（对话式×2、学科、个人库、卡片）全部定稿待派发，**代码一行未改**。要真正变成产品，还差 **四批契约（v1.26–v1.29）+ 六个工作包**，其中 **admin 是解锁 3 个功能的公共前置**、**git 与文档索引是零收益但零风险的保险**。

---

## 1. 这批对话已落地的东西（可直接用，不需再讨论）

| 层 | 产物 | 状态 | 证据 |
|---|---|---|---|
| 业务规则 | `PRD-产品功能蓝图.md` **v1.1** | ✅ 已改 | 取消访客、新增管理员、公共库对普通用户不可见、答案移到解析末尾；7 处 edit 全部成功 |
| 契约 | `docs/api-spec.md` **v1.25** | ✅ 已改 | §0-2 两类角色、铁律 6 匿名面收缩、§3.1「无匿名写路径」、§10 changelog v1.25 行；顺带修掉 v1.23/v1.24 之间的一处表格断行 |
| 两端手册 | `backend-guide.md` / `frontend-guide.md` | ✅ 已同步 | `:3` 依赖契约版本 → v1.25，业务规则源 → PRD v1.1 |
| 设计·对话式 | `docs/chat-first-001.md`（v1.1）+ `docs/chat-first-002.md`（v1.1） | ✅ 定稿待派发 | 位置即意图（砍掉模式 pill 与 chip）、`page` 复用文字题、`question.short_answer`、答案索引表 |
| 设计·学科 | `docs/subject-open-vocab-001.md`（v1.1） | ✅ 定稿待派发 | 全自动识别 + 白名单 + 模型自造词落 `PENDING` 待管理员确认 |
| 设计·个人库 | `docs/library-rework-001.md`（v1.1） | ✅ 定稿待派发 | 库主视图改为沉淀列表 + 标签做筛选；公共库改 admin-only |
| 设计·卡片 | `docs/cards-auto-001.md`（v1.1） | ✅ 定稿待派发 | 自动生成门槛 pending+confirmed≥3、`card.origin`、侧栏 6→5 项 |
| 设计·收尾 | `docs/closeout-001.md`、`docs/closeout-002-verify-001.md`、`docs/vision-quality-001.md` | ✅ 已交付 | todo019 起的收口判据、五份 round-023 交付核实、识图质量分层 |

**代码侧现状（实测，不是转述）**：后端 `mvnw -B test` = 62 tests / 0 fail / 11 skipped；前端 `typecheck`、`check:copy` 全绿；`sediment 138/142/165` 均为 `draft`（三处实测缺陷已按 v1.22/v1.23 规则被拦下）；库 schema = v11（`V11__question_split_meta.sql`）。

---

## 2. 还没落的四批契约（必须按序，因为端点计数与表数要连带改）

| 版本 | 主题 | 结构变更 | 端点 | 依赖文档 |
|---|---|---|---|---|
| **v1.26** | 对话式 | `page.source` 增 `TEXT`；`page.image_*` 四列改可空；`question.short_answer varchar(80) null`；`POST /api/pages` 的 `file` 改可选并新增 `text` | 55 → 55（改造现端点，无新增） | `chat-first-001.md` §3、`chat-first-002.md` §2 |
| **v1.27** | 卡片 + 我的 | `card.origin`（`MANUAL`/`AUTO`）；新增 `GET /api/me/stats` | 55 → **56** | `cards-auto-001.md` §3 |
| **v1.28** | admin 骨架 + 公共库管理 | `app_user.role`（`USER`/`ADMIN`）；`/api/public/**` 移出匿名白名单；新增 `GET /api/admin/stats`、`GET /api/admin/public-questions`、`PATCH /api/admin/public-questions/{id}`、`POST /api/admin/public-questions/import/preview`、`POST /api/admin/public-questions/import`、`POST /api/admin/public-questions/import/{batchId}/rollback`；新增两张审计表 `public_import_batch` / `public_import_row`（19 → **21 表**） | 56 → **62** | 本文 §3、`docs/public-library-admin-001.md` |
| **v1.29** | 学科词表 | 新表 `subject`（21 → **22 表**）；新增 `GET /api/meta/subjects`、`PATCH /api/questions/{questionId}/subject`、admin 四个（`GET /api/admin/subjects`、`activate`、`disable`、`merge`） | 62 → **68** | `subject-open-vocab-001.md` §2 |

**落地顺序的理由**：v1.26 只动两张表、无新端点，风险最低；v1.27 是纯增量；v1.28 动鉴权（所有既有端点的可见面都可能受影响，必须在 v1.26/v1.27 稳定后做）；v1.29 要新建表并改四处 `subject` 列的 CHECK，放最后，避免与其他批次的迁移号打架（当前已用到 V11，本批预计 **V12–V16**）。

---

## 3. 六个工作包与依赖（全部编号已分配，无需再设计）

### 包 A · 地基保险（0.5 人日，建议**立刻做**，与重构并行）
| 编号 | 事项 | 判据 |
|---|---|---|
| — | `git init` + 首次提交（当前仓库**无 .git**） | `git log` 有 1 个 commit，`git status` 干净 |
| — | `docs/INDEX.md`（110 个文件 / 1268 KB 目前无索引） | 每份文档一行：编号 / 标题 / 版本 / 状态（生效 / 已替代 / 历史） |
| — | 契约 v1.26–v1.29 连续落版 | 每版 `:3` + changelog + 两份 guide `:3` 三处同步 |

### 包 B · admin 纵切 + 公共库管理（≈6.3 人日，**解锁包 C/D/E 的公共前置**）
| 编号 | 事项 | 阻塞谁 |
|---|---|---|
| **A106** | `V12__user_role.sql`：`app_user.role varchar(16) not null default 'USER'` + CHECK；`JwtAuthenticationFilter.java:53` 改为读库里角色，不再写死 `ROLE_USER` | 全部 admin 功能 |
| **A107** | `GET /api/admin/stats`（跨用户聚合：调用数 / token / 估算成本 / 按 purpose 与按天；含 **「价目未校准」标记**，因为 `cost_cny` 仍按 DeepSeek 官方价，A41 未做） | 管理台看板 |
| **A108** | `/api/public/**` 移出 `SecurityConfig.java:51` 白名单；公共库三个只读端点改 `hasRole('ADMIN')` | 包 D 的「公共库对普通用户不可见」 |
| **A96** | 学科词表 admin 四端点（`activate`/`disable`/`merge`/列表） | 包 E 的"待确认"闭环 |
| **A109** | 公共库管理：列表 + 停用/恢复（`GET /api/admin/public-questions`、`PATCH .../{id}`，含引用计数批量查询；**只改 `is_active`，不做物理删除**） | 管理台第二页 |
| **A110** | 公共库 CSV **预检**（`POST /api/admin/public-questions/import/preview`）：解析九列、冲突判定、写 `public_import_batch`/`public_import_row`（`status=validated`），**不落库** | A109 |
| **A111** | 公共库**导入执行**（`POST /api/admin/public-questions/import`）：单事务 upsert、写 `after_jsonb`、`status=applied`、同 `sha256` 幂等短路 | A110 |
| **A112** | 公共库**批次回滚**（`POST .../import/{batchId}/rollback`）：24h 内、逐行判引用；未被引用才物理删，被引用则停用并标 `partial` | A111 |
| **B76** | `/admin` 独立 layout + 路由守卫（`meta.requiresAdmin`）+ 与主应用的**双入口分流**（admin 登录直达 `/admin`） | 全部管理台页面 |
| **B77** | 管理台看板：KPI 卡 4 个 + 调用趋势 + 按 purpose 分布 + 成本角标 | A107 |
| **B78** | 管理台「公共库」页签：列表（筛选/分页/引用计数徽标）+ 停用开关 + 导入向导弹窗（选文件 → 预检结果 → 确认执行 → 批次历史与回滚） | A112 |

### 包 C · 对话式改造（≈5 人日）
后端 **A97**（`V13__page_text_input.sql`）/ **A98**（`POST /api/pages` 支持 `text`，二者至少其一，纯文本不调识图）/ **A99**（`prompts/split-text.md`）/ **A101**（`V14__question_short_answer.sql` + 提示词 + 解析落库）；
前端 **B58**（`ChatHomeView` + composer）/ **B59**（`PageResultPanel` 改消息内卡片）/ **B60**（`SolveView` 补追问 composer）/ **B63**（`AnswerIndexCard.vue`）/ **B64**（视觉骨架）/ **B65**（就地展开流式）/ **B66**（解答下方就地追问）。**B61（chip）已取消**。

### 包 D · 个人库重组（≈1.2 人日 + 0.5 依赖包 B）
**B67**（`SedimentList.vue`，一行一条沉淀）/ **B68**（标签映射与筛选）/ **B69**（筛选条 + URL 同步）/ **B70**（按角色显隐 + 树降级为折叠筛选器 + 空态）/ **B71**（公共库只读双视图，**依赖 A108 + B76**）。**A102**（标签筛选改单选，多值移除）。

### 包 E · 学科开放化（≈5 人日，其中 1 人日依赖包 B）
后端 **A88**（`V15__subject_vocab.sql`：词表 + 10 条种子 + 四表 `varchar(32)` + CHECK 改格式约束）/ **A89**（`SubjectResolver` 单一入口 + 删三处 `null → MATH` 硬编码 + 两处校验）/ **A90**（`prompts/split.md` 白名单 + `subjectLabel`）/ **A91**（`GET /api/meta/subjects`）/ **A92**（`PATCH /api/questions/{id}/subject` + 重算挂载 + 同步 `sediment.subject`）/ **A93**（`meta/enums` 读词表）/ **A94**（测试）；
前端 **B53**（去掉学科单选）/ **B54**（列表与筛选用 `label`）/ **B55**（筛选改下拉）/ **B56**（`Subject` 类型改 `string` + `KNOWN` 常量）/ **B57**（学科管理页，**依赖 A96 + B76**）。

### 包 F · 卡片自动化与「我的」页（≈1.3 人日）
后端 **A103**（`GET /api/me/stats`，一条聚合 SQL）/ **A104**（`V16__card_origin.sql` + `CardAutoTask`，门槛 `pending+confirmed≥3`、每日 04:30）/ **A105**（P1：confirm 后异步触发 + flash 润色，本期不做）；
前端 **B72**（我的页改版：账号区 + 8 个统计数字 + 卡片 tab）/ **B73**（侧栏 6→5 项，`/cards` 重定向 `/me?tab=cards`）/ **B74**（「系统生成」徽标）/ **B75**（统计失败只显示「—」）。

**总工作量**：A 0.5 + B 6.3 + C 5 + D 1.2 + E 5 + F 1.3 ≈ **19.3 人日**（不含 A41 价目校准与移动端专项）。其中公共库管理台（列表/预检/导入/回滚，A109–A112 + B78）单独占 **3.3 人日**。

---

## 4. 收尾清单（这批对话暴露但**还没人认领**的）

| # | 缺口 | 现状（实测） | 建议处置 | 优先级 |
|---|---|---|---|---|
| S1 | **无版本管理** | `D:\javaspace\Agent\Glean\.git` 不存在 | `git init` + 首次提交；之后每批合并前提交 | **P0** |
| S2 | **文档无索引** | `docs/` 110 个文件 / 1268 KB，`agent-todos-001..022` 与 `*-impl-*` 混放 | 建 `docs/INDEX.md`；`agent-todos-*` 超 3 代的标「历史」 | P1 |
| S3 | **无离线评测集** | 已连续暴露 5 类错题缺陷（自我纠错、误判无解、单选双答案、字母标错、代数错），每次靠用户手测发现 | 20 道金标题（含 10 道"人为删条件"反例题），每次改提示词后跑一次，成本 ≈¥0.3 | **P0** |
| S4 | **提示词无版本号** | `prompts/*.md` 改过 6 轮，`llm_call_log` 无 `prompt_version` 列 | 加 `prompt_version`（V17），每次改提示词 +1；否则质量回溯无据 | P1 |
| S5 | **成本价目未校准** | `application.yml` 仍写 DeepSeek 官方价，实际走百炼（A41） | 等价目数字可信后再上管理台「真实成本」；此前一律标「估算」 | P1（阻塞管理台口径） |
| S6 | **`llm_call_log` 无保留策略** | 已 1235 行 | 定时任务保留 90 天，或按月分区 | P2 |
| S7 | **无「这题错了」反馈通道** | 用户发现错解只能口头告知 | 沉淀详情页加一个「这题答案有问题」按钮 → 落 `sediment_feedback` 或直接置 `draft` + 打标 | P1 |
| S8 | **账号级删除/导出** | 只有沉淀级删除 | PRD §4-M14 有要求，实现只有部分 | P2 |
| S9 | **无 HTTPS / 日志轮转 / CI** | 均为空 | 上云前必须补；CI 至少跑 `mvnw test` + `typecheck` + `check:copy` | P2 |
| S10 | **移动端与 Safari/Firefox 未验** | 只在一台 Chrome 1440×900 上验过 | 重构后做一轮 PoW 截图（1024/1440 + 移动 390） | P2 |

---

## 5. 待你决策的四项（已用提问发出，此处留档）

| 编号 | 问题 | 我的建议 | 影响面 |
|---|---|---|---|
| D1 | 六个包的**执行顺序** | 地基(A) → admin(B) → 对话式(C) → 卡片(F) → 个人库(D) → 学科(E) | 决定先解锁哪些功能；admin 前置最卡人 |
| D2 | 管理台**视觉档位** | 深色数据看板 + ECharts 按需 + 克制动效（150–250ms） | 只影响 B77，不影响契约 |
| D3 | `git init` **何时做** | 现在（零风险，且能立刻锁定当前 v1.25 快照） | S1 |
| D4 | **复习漏斗**（`review_item` 13 行全过期、只有 confirmed 才建项） | 先做「空态一键确认 + 超时提醒」，不扩大覆盖 | 影响 D/F 包排序，不影响契约 |

---

## 6. 三段可直接粘贴的派发语

**给后端对话**
```
读 docs/refactor-consolidated-001.md §3 的包 A/B（契约 v1.26–v1.29 与 admin 纵切），
按 A106 → A107 → A108 → A96 → A109 → A110 → A111 → A112 顺序做；每完成一条，在回执里逐条对应编号。
纪律：迁移号从 V12 起连续，不得跳号；`/api/admin/**` 全部 `hasRole('ADMIN')`；
`cost_cny` 相关输出必须带「估算·价目未校准」标记（A41 未做）。
判据：`mvnw -B test` 全绿 + 用非 admin 账号访问任一 /api/admin/** 得 403。
```

**给前端对话**
```
读 docs/refactor-consolidated-001.md §3 的包 B/C/F（B76/B77/B78 → B58–B66 → B72–B75），
按此顺序做，每完成一条对应回执编号。管理台走独立 layout + 懒加载，
ECharts 只进 /admin chunk（主 bundle 不得增长）；深色只作用于管理台（data-theme="dark"）。
纪律：不引入 axios、不改字段名、文案全部进 copy.ts；既有 8 条闸门规则渲染不得假定行数。
```

**给公共库维护者**
```
当前优先级只有一条：`tools/verify.mjs` 的 ⑨ 报表口径已改过（可注入 = assumed+verified），
请确认 40/40 且 10 项全 PASS；其余（抽检、下架、合并）等 S7 反馈通道建好后再启动。
```

---

## 7. 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-11-28 | 首版：汇总本批五份设计文档 + PRD v1.1 + 契约 v1.25 的真实状态；给出 v1.26–v1.29 契约路线（55→65 端点、19→20 表）、六个工作包（A88–A109 / B53–B77）与依赖顺序、10 条收尾缺口（S1–S10）、4 项待决策、三段派发语 |
| v1.1 | 2026-11-28 | 按所有者裁决**补全公共库管理能力**（`docs/public-library-admin-001.md`）：包 B 增 A110 预检 / A111 导入执行 / A112 批次回滚 + B78 管理台页签；v1.28 端点 59→**62**、并增两张审计表（19→21），v1.29 端点 65→**68**、表 21→**22**（终态 **68 端点 / 22 表**）；包 B 工作量 3.5→**6.3 人日**、总工作量 16.5→**19.3**；派发语加入 A110–A112 与 B78 |

---

## 附：版本路线修订（2026-11-28 20:40，只增不改，不覆写上文 §3 的表格）

上文 §3 的路线表是 2026-11-28 早些时候定的（v1.26 对话式 / v1.27 卡片 / v1.28 admin / v1.29 学科）。**实际推进顺序与它不一致**，以本节为准：

| 批次 | 实际落地内容 | 端点/表数 | 契约 |
|---|---|---|---|
| admin 骨架 + subject 词表 | `app_user.role`、`/api/admin/stats`、公共题列表与停用、学科词表四端点、**`/api/public/**` 收紧为仅 ADMIN** | 55 → 62 端点；19 → **20 表** | **v1.26** ✅ 已落地 |
| 公共库 CSV 导入 | `import/preview`、`import`、`import/{batchId}/rollback`、`public_import_batch`、`public_import_row`、`me.role`（A113） | 62 → **65 端点**；20 → **22 表** | **v1.27** ✅ 已落地 |
| 对话式（文本建页） | `page.source=TEXT`、`POST /api/pages` 的 `text` 入参与 `file` 二选一、`question.short_answer` | 65 → 67 | v1.28（顺延） |
| 卡片 + 我的 | `card.origin`、`GET /api/me/stats` | 67 → 69 | v1.29（顺延） |
| 学科接线 | `SubjectResolver`、`GET /api/meta/subjects`、`PATCH /api/questions/{id}/subject` | 69 → 71 | v1.30（顺延） |

**原因**：admin 与学科词表是「解锁公共库管理」的公共前置，先做了；导入三端点又必须紧跟 admin（否则管理台只有列表、不能导入）。代价是对话式与卡片各顺延一个版本号——**功能范围没变，只是顺序换了**。

**再更新（2026-11-28 21:15）**：导入错误码与 `summary` 校正占了 **v1.28**（见 `docs/api-spec.md` §10 v1.28 行），因此上表的「顺延」再各让一位，**现行编号为**：对话式 **v1.29**、卡片+我的 **v1.30**、学科接线 **v1.31**。表内 v1.28/v1.29/v1.30 这一列已过期，以本行为准。
**再更新（2026-11-28 21:55）**：所有者要求「汇总成一批，一口气统一派发」，故 **v1.29 一次性收编**：对话式（`text` 建页 + `short_answer`）、卡片 `origin`、`GET /api/me/stats`、`GET /api/meta/subjects`、`PATCH /api/questions/{id}/subject`（端点 65 → 68）。**只剩学科自动识别接线落 v1.30**（`SubjectResolver` + 关键词覆盖率日志），学科种子补到 10 项仍等管理页验收后由所有者发起。派单见 `docs/agent-todos-026.md`。**注**：上方表中「67 → 69」是早期估算，实际终值为 **68 个端点**（§5.11 已锁），以本段为准。
**再更新（2026-11-28 22:20）**：A117–A123 与 B81–B87 已落地并逐条核实，契约 **v1.30** 追认；**「学科接线 v1.31」不再单占一版**——`SubjectResolver` 已随本批落地（关键词表走 `glean.ai.subject-keywords`，唯一命中且 `ACTIVE` 才改写）。功能侧四个目标（对话式 / 卡片来源 / 我的统计 / 学科元数据与改学科）**全部完成**，剩下的都是**验收与数据工作量**：① 管理页验收（等所有者）；② 学科种子补到 10 项（等验收后由所有者发起）；③ 个人库掌握度与卡片复习漏斗（等「我的」页验收）。已知欠账与派单见 `docs/agent-todos-027.md`。
**再更新（2026-11-29 15:45）**：v1.31（走查清单三处澄清）、v1.32（A126 错误响应固化 + `message.pageId`）、v1.33（`pageId` 双写 / `cardOrigin` 增 `AUTO` / `/enums` 的 subject 必须来自词表）已连续落版，端点与表数稳定在 **68 / 22**。六个包按人日重算 **≈16.4 / 19.3（85%）**：**A 地基、B admin+公共库管理整包完成**；剩余 **C 0.7（A127/A128+B92）、D 1.2（B67–B70）、E 0.2（A129+B95，B57 等验收）、F 1.3（A104+B74）** 与审计欠账 **B93 0.1**，合计 ≈2.9 人日，已按五波一次派发（`docs/agent-todos-031.md`）。
