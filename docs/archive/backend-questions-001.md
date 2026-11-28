# M1 后端开工疑问清单（v1）

提问人：后端实现（1 人）｜时间：2026-11-20｜状态：**等你答复后我出 ≤10 行 M1 计划并开工**
依据：docs/api-spec.md（v1.3）、docs/backend-guide.md（v1.3）、docs/agent-todos.md A/C 段、web/scripts/smoke-mock.mjs、demo/pom.xml（行号均为我实测的物理行号）

答复方式：每条只需回 `Q3: a` 这种。若你认可「建议」可直接回「全部按建议」，除 Q1/Q2/Q5 外我都能按建议自行推进。
规模：**20 问**（P0 阻塞 5 + 契约冲突 9 + 工程范围 6）+ **13 条备案**（我不需要你回答，只让你知道我怎么兜的）。

---

## 0. 三条最关键的（不答无法开工）

| # | 一句话 | 我的建议 |
|---|---|---|
| Q1 | 你要的验收 b（smoke-mock.mjs 打真后端）**在现状下必然大面积 FAIL**，且改到能过就等于新增契约外行为 | 换成我写的等价真后端冒烟脚本 |
| Q2 | 本机**现在有没有** `DEEPSEEK_API_KEY` / `BAILIAN_API_KEY`？没有的话替身如何注入（你说不许加 mock 开关） | 只在 `application-local.yml` 覆盖 base-url 指向本地假上游 |
| Q5 | M1 的 `GET /api/jobs/{id}`「一律 done + 空 payload」会**绕过契约的 404/越权**（这条**不是你自创**：backend-guide:464 原文就这么写，但它与同文件 :690/:693 自相矛盾） | 求解结束时插一行真 job 行，GET 按真行查 |

---

## 1. P0 阻塞项

### Q1 验收 b「`MOCK_BASE=http://127.0.0.1:8080 node web/scripts/smoke-mock.mjs`」跑不过真后端

`web/scripts/smoke-mock.mjs` 是 **mock 自证脚本**（文件头注释自己写着「不是业务测试，只证明 mock 自己符合 api-spec」），它依赖 mock 专属能力：

| 行号 | 依赖 | 真后端实况 |
|---|---|---|
| smoke-mock.mjs:74-79 | 用固定账号 `alice` / `glean1234` 登录 | 真库无此用户 → 400 1003，后续 17 条全垮 |
| smoke-mock.mjs:86-89 | `?inject=GLEAN-1002`，且**同一 path 奇数次过期、偶数次放行**（有状态） | 无此逃逸阀 |
| smoke-mock.mjs:96,100 | `?inject=` 的分发层注入 + 「注入归属门」 | 无 |
| smoke-mock.mjs:113-118 | 上传用 `new Uint8Array([137,80,78,71])` 共 **4 字节**的「PNG」 | 真实 `ImageUtil` 解码必失败 → 400 `GLEAN-2001`（上传这条第 4 条就断） |
| smoke-mock.mjs:131-144,173-209 | `?inject=GLEAN-2005 / GLEAN-3003 / stream-abort / GLEAN-3005 / need_clarify` | 无 |
| smoke-mock.mjs:139,151,173,203 | 固定题为 `questionId=31/32/33` | 真库自增 id 不保证是 31/32/33 |
| smoke-mock.mjs:216-229 | `/api/sediments/pending`、`/api/reviews/sessions/99999/records` | **M1 明确不做**（M2/M3） |
| smoke-mock.mjs:237 | 断言响应头 `X-Mock-Trace` | 契约里没有这个头（真后端只有 `X-Trace-Id`） |

请选：
- **a（建议）** 我另写 `demo/scripts/smoke-m1.mjs`（Node，零依赖，只打 8080），覆盖 M1 的 9 类端点 + 6 条验收口径；验收 b 改成跑它，原 `smoke-mock.mjs` 继续只在 mock 上跑（不动 web/ 任何文件）。
- b 我在真后端实现 `?inject=` 逃逸阀 + `X-Mock-Trace`（会违反「不新增文档没有的行为」，且生产带调试后门，我不建议）。
- c 验收 b 只在 mock 上跑，真后端纯手验 curl（无回归脚本，后续容易退化）。

### Q2 本机 API Key 现状与替身注入方式

`POST /api/pages` 的第①、②、⑥条验收必须真实调用视觉模型（qwen-vl-max）+ 求解模型（deepseek-chat）。你说「缺 Key 用替身，但不要新增 mock 开关」。

- **若你有 Key**：告诉我 Key 怎么给（环境变量名现有即可：`DEEPSEEK_API_KEY`、`BAILIAN_API_KEY`），我直接真跑。
- **若没有（建议方案 b）**：我不加任何配置项、不改任何默认值——只在 `demo/src/main/resources/application-local.yml` 里把 `glean.ai.deepseek.base-url` / `glean.ai.bailian.base-url` 覆盖成 `http://127.0.0.1:9099/v1`，另外起一个独立进程的假上游（WireMock 或 20 行 Node），返回符合 P1/P2 契约的固定 JSON 与流式分片。生产代码里没有 `if(mock)`、没有开关，只有 local profile 的 URL 指向不同主机——和你说的「不要新增 mock 开关」不冲突。
  请确认：(a) 有 Key 我真跑；(b) 用 local profile 覆盖 base-url 的替身法；(c) 你要别的形式。

### Q3 本地 `JWT_SECRET` 怎么放

backend-guide L130-193 把 `glean.jwt.secret=${JWT_SECRET}` 列为**必填**，缺失启动即失败。本机没有这个变量。
- **a（建议）** 我在 `application-local.yml` 写一个 ≥32B 的 dev-only 随机串，并在交付说明标注「仅本地、生产必须用环境变量」。
- b 每次启动前由我 `$env:JWT_SECRET=...` 注入（临时 shell 变量，服务重启要重设）。

### Q4 Docker / 15432 由谁执行

- 你要求「PostgreSQL 16 + pgvector 用 Docker Compose 起、端口 **15432**」，但 backend-guide §5 默认 `${DB_PORT:5432}`、§17 的 compose 是生产三服务版（db:5432 + app + nginx）。
- 我打算：新增 `demo/docker-compose.yml`（**仅 db 一个服务**，`pgvector/pgvector:pg16`，宿主 15432→容器 5432，`pgdata` 卷），并在 `application-local.yml` 覆盖 `DB_PORT: 15432`。
- 请确认：(a) 这个 compose 文件放 `demo/` 可以吗（不是改 docs）。(b) **Docker Desktop 现在是否已启动**？(c) 允许我在你的机器上直接执行 `docker compose up -d db` 吗（还是你自己起、我只负责验证连接）？

### Q5 M1 的 `GET /api/jobs/{id}` 口径（你的指令 + 两份文档，三方冲突）

- 你的指令：M1 返回 `status="done"` + 空 payload —— **这不是你自创**，backend-guide:464 原文就写着「M1 只需 `done.jobId` 有值、`GET /api/jobs/{id}` 返回 `status=done` 与空 payload，**不调 LLM**」。
- 但同文件 :690 说 `result` **固定** `{sedimentId,status,gatePassed}`（与「空 payload」互斥）；:693 说「job 不存在 → `GLEAN-9002`（**按 404 返回**，api-spec §5.9）」；而 :765 的错误码表把 `GLEAN-9002` 定为 **500** —— 「404 状态 + 9002 这个码」在同文件里根本组不出来。
- 另外 `async_job.type` 的 CHECK 只允许 `SEDIMENT_EXTRACT|EMBED_BACKFILL`（backend-guide:268），M1 想造 job 行只能借这两个值之一。

「任意 id 都返 done」= 任何登录用户拿任意 id 都能换到 200 假 done，等于 M1 自己踩掉 404/越权两条铁律。请选：
- **a（建议）** 求解 SSE 的 `done` 事件返回**真实** `jobId`：我在流结束（含失败）时插一行 `async_job(type='SEDIMENT_EXTRACT', status='done', result='{"sedimentId":null,"status":"done","gatePassed":false}', payload='{"questionId":N,"stub":true}')`，**不跑 worker、不调 LLM**；`GET /api/jobs/{id}` 按真行查 —— 404/1006 自然成立，前端轮询逻辑全通，M2 接上 worker 后前端零改动。
- b 严格按指令字面：任意 id 返假 done（省 10 分钟，但绕过 404/1006；前端拿到的 jobId 与库里的行对不上）。
- c M1 就按契约返 404（前端轮询一直 404，「前端能直连」跑不通）。

> 附带小决定（选 a/b 都要定）：job 不存在吐哪个码 —— 9002 的 httpStatus 是 500，没法既 404 又 9002。我在 M1 用 **`GLEAN-2006`（404，`ResourceNotFoundException`）** 并记 `CONTRACT-ISSUE: GET /api/jobs/{id} job 不存在 9002=500 与「按 404 返回」互斥`。若你要死守 9002，就得在 M1 把 9002 特例成 404。

---

## 2. 契约冲突（CONTRACT-ISSUE 候选，我不擅自改）

### Q6 `GLEAN-2003` / `GLEAN-2005` 的状态码在两份文档里**直接对立**

| 错误码 | api-spec（你指定的契约源） | backend-guide §14 实现映射（:754–:757） |
|---|---|---|
| `GLEAN-2003` 未识别 | :1183 **201（软降级）**；:582 明说「不使用错误码，因为页面已创建」 | **422** `NoQuestionDetectedException`（reparse） |
| `GLEAN-2005` 超 10 题 | :1185 **201（软降级）** | **422** `TooManyQuestionsException`／`QuestionAlreadyDoneException` |
| `GLEAN-2004` | :1184 422，仅 reparse/evaluate | 422 `SplitFailedException`（reparse） |

按你「错误码以 api-spec 为准」的规则，我打算这样落地，请确认：
- **建页**：2003/2005 一律**不吐码**，201 + `needs_review` + `detectNote`（api-spec:582/585，§8 验收第⑥条）。
- **reparse**：仍识别不到 → **422 `GLEAN-2004`**（页面已存在、无法「201 软降级」；错误表 :760 里 2004 就是 reparse 专用），**不吐 2003**；api-spec:600 列出的 2003 视为「建页语义在此复用」的记录项。
- 2005 的 `QuestionAlreadyDoneException` 归 M1 之外（skip/retry 不在 M1）。
- 记为 `CONTRACT-ISSUE: GLEAN-2003/2005 在 backend-guide §14 是 422、在 api-spec 是 201 软降级`。
- **b** 若你要守 backend-guide 的 422：建页一旦识别不到就直接报错 —— 等于违反 api-spec §0 铁律「降级不报错」与 §8 验收第⑥条，我不建议。

### Q7 `merge` 的 `confirmDiscard=true` 字段不存在
api-spec:615 的「说明」要求「若任一原题已 `done`，合并会丢弃其解答，需 `confirmDiscard=true` 否则报 `GLEAN-2008`」，但 api-spec:613 的请求示例只有 `{questionIds, strategy, keepOrder}`，全文也没有该字段的任何定义。
- **a（建议）** M1 不实现该字段：含任一 `solveState="done"` 的原题 → 直接 409 `GLEAN-2008`（安全侧，不静默丢解答）。记 `CONTRACT-ISSUE`。
- b 加字段（我不擅自加，需你先改 api-spec 再告诉我）。

### Q8 `merge` 产出的 `createSource` 语义冲突
api-spec:615 规定合并出的新题 `createSource="MANUAL_SPLIT"`，但 `MANUAL_SPLIT` 同时是 `/questions/{id}/split` 的产出值，两者在数据上不可区分。
- **a（建议）** 逐字照抄 `MANUAL_SPLIT`（契约优先，靠 `mergedFrom` 非空区分），不改枚举。仅记录，不阻塞。

### Q9 `GET /api/files/crop/{id}` 的 `{id}` 是什么
api-spec:969 只说「`id` 为对应业务对象 id」。页级 crop 与题级 crop 产出的新图都挂在题上。
- **a（建议）** `kind=crop` 的 id = `questionId`，落盘 `{yyyyMM}/crop/{questionId}.jpg`；文件不存在/已过期 → `GLEAN-2001`（不带 `expired` 那个仅用于 `page`？—— 建议 `expired=true` 只在 `kind=page` 时置，`crop` 取不到直接 2001）。
- 请顺手确认「crop 取不到时是 2001 还是 2006」。

### Q10 `page.question_count` 在 crop/merge/split 后是否重算
建页时写 `question_count`（backend-guide L223-228），但三条纠错动作契约都没写要不要同步。
- **a（建议）** 三条纠错成功后**重算**该页 `question_count = count(question where deleted_at is null)`，保证 `GET /api/pages/{id}` 的 `questionCount` 恒等于 `questions.length`。crop 首题成功后 `status: needs_review → parsed`（api-spec:608 已明确）。

### Q11 `solve` 带 `sessionId` 的 M1 语义
api-spec:682 的首字节前错误只列 `3003 / 2006 / 3002`，没列 `3001`（会话不存在）。M1 只有 SOLVE 一种会话，且 `POST /api/sessions/{id}/messages` 不在 M1。
- **a（建议）** M1 **忽略**请求里的 `sessionId`（每次都新建 `mode='SOLVE'` 会话），传了不报错；随后 `GET /api/questions/{id}.latestSessionId` 返回最近一次会话 id，前端刷新能对上。
- b 传了且不是本人/不存在 → 3001/1006（更严，但与 M1 端点清单里没有会话读接口的事实不匹配）。

### Q12 三重自检在 M1 是否真跑
api-spec §5.3 的流序含 `status(selfcheck)`，backend-guide §9.5/§16.1 要求 `quality.passed = 符号验算 and 选项回代 and 多解一致`。
- **a（建议）** M1 真跑**一次** `SELFCHECK` 调用（`llm_call_log.purpose='SELFCHECK'`），结果写 `message.quality`，`status(selfcheck)` 事件是真实阶段而非占位。多解一致性在 M1 用同一提示词一次拿到。
- b M1 只发 `status(selfcheck)` 事件、不做真实自检（省一次调用、省 ~3s，但 `quality` 全 null，M2 沉淀闸门要改）。

---

### Q19 `replayed` 到底放顶层还是 `details` 里
- api-spec:107（§2.6）写「同 key 返回首次结果 + `details.replayed=true`」；
- 但 api-spec:576/589（§5.2）的成功响应里 `replayed` 是**顶层字段**，而 `details` 按 §2.4 只属于错误包。
- **a（建议）** 只放顶层（`{"...","replayed":true}`），`details` 永不出现在 2xx；记 `CONTRACT-ISSUE: §2.6 details.replayed 与 §5.2 顶层 replayed 冲突`。
- b 两处都塞（前端要兼容两种键，且污染错误包语义）。

### Q20 幂等键「30 分钟有效期」与「记录保留 30 天」之间怎么处理
- api-spec:67 说「30 分钟内同 key 返回首次结果」；api-spec:424 + backend-guide:179 说 `idempotency_record` 记录**保留 30 天**再由 CleanupJob 删。中间那 29.5 天里同 key 再来，契约没写；而 `key` 是**主键**，直接插会撞 `GLEAN-2007`。
- **a（建议）** 命中行且 `now - created_at ≤ 30 分钟` → 重放（顶层 `replayed:true`，`status_code` 仍 201）；超过 30 分钟 → 先删该 key 的旧行、正常建页、再写新行（对用户表现为「新请求」）。
- b 30 分钟后同 key 一律 409 `GLEAN-2007`（用户 30 分钟后重试同一 key 会莫名失败）。

---

## 3. 工程与范围（一句确认即可）

| # | 事项 | 现状 | 我的建议 |
|---|---|---|---|
| Q13 | Spring Boot 版本 | 文档写「4.1.x 最新 GA（**基线 4.1.0**）」（backend-guide L7）；脚手架 `demo/pom.xml` 已是 **4.1.2** | 保留 **4.1.2**（= 4.1.x 最新 GA），不改版本号；若你要严格 4.1.0 我下调 |
| Q14 | pom 坐标与包名 | 脚手架 `com.day1:demo`；文档目录树是 `com.glean.*`、`finalName=glean` | 改为 `com.glean:glean`，包 `com.glean.*`，`finalName=glean` |
| Q15 | Flyway 范围 | 19 表分 V1–V5；**M1 的 9 张表全在 V1+V2**（V1=app_user/refresh_token/idempotency_record，V2=page/question/session/message/llm_call_log/async_job，含触发器等） | M1 只落 `V1__init_account.sql` + `V2__page_question.sql`；V3–V5 建空目录留待 M2/M3（缺文件 Flyway 不报错）。`GET /api/questions/{id}` 的 `sedimentId` M1 恒 `null` |
| Q16 | 限流与幂等 | api-spec §2.8 / backend-guide §10 | M1 **全量实现**（登录 5/min/IP、建页 10/min/user、SSE 并发 1→3003、其他 120/min/user、`POST /api/pages` 幂等 30min），因为 §8 验收就含 3003 |
| Q17 | 单测范围 | backend-guide §16 列 6 条 | M1 写 §16.4（JSON 重试/围栏剥离/恰好 1 次）、§16.5（鉴权与越权）、§16.6（SSE 帧格式）三条；16.1–16.3 属 M2/M3 不写。仍以 `-DskipTests package` 作为交付门槛 |
| Q18 | 交付物位置 | docs/ 禁改 | 疑问清单=本文件 `M1-backend-questions.md`（仓库根）；交付说明=`demo/DELIVERY.md`；前端配合点写进 DELIVERY.md 的「给前端的 5 条」一节。请确认路径 |

---

## 4. 不阻塞的契约小瑕疵（我按括号内处理，仅备案）

- **DN-1** `detectNote` 的兜底文案 `已识别 10 题以上，超过 10 题上限，请框选前 10 题`（api-spec:1198 正则 + §7.2.1 兜底）**不满足它自己的正则** `^已识别 \d+ 题，…$`。我按「只在模型返回的 N 无法解析时使用兜底，兜底不再二次校验」实现。
- **DN-2** api-spec:582 说 2003「不使用错误码，因为页面已创建」，但 api-spec:1183 仍给 2003 定了 201 状态。我按「建页路径永不返回 2003 到 HTTP 层，只在内部日志与 detectNote 体现」实现。
- **DN-3** `POST /api/questions/{questionId}/crop` 的特有错误只列 2009，未列 1006/2006。我按越权 1006、不存在 2006 实现（与其他端点一致）。
- **DN-4** `POST /api/pages` 的 `source` 未标「可选」（`subject` 标了）→ 我按 `source` 必填、缺失报 `GLEAN-9001` + `details.fields=["source"]`。
- **DN-5** `session.title`（varchar 120）在 SOLVE 场景填什么没写，契约也不返回 title → 我填题干前 60 字（去换行）。
- **DN-6** `GET /api/pages/{id}` 的 `questions[]` 是否含被 merge 软删的题 → 我按 `deleted_at is null` 过滤。
- **DN-7** `llm_call_log.session_id/message_id` 无外键（backend-guide:260-267）、`async_job.user_id` 有外键 → 日志先于 message 落库不会失败，我按此写。
- **DN-8** P2 是**纯 Markdown** 输出，而 §9.5 的「剥 json 围栏 + 失败重试 1 次」只对结构化输出（P1/P4）成立 → SOLVE 不做 JSON 重试，失败走流内 `error`（3005/3006/3007）；只有自检（Q12 选 a 时）才用 JSON 契约。
- **DN-9** 403 双码：backend-guide:757 存在 `GLEAN-4005 ForeignSedimentException(403)`，与铁律②（:24）和 §10（:643）「越权一律 `GLEAN-1006`」冲突。M1 无 sediment 概念 → 一律 1006，4005 视为 M2 死码。
- **DN-10** Filter 顺序两份文档都没定 → 我按 `TraceIdFilter(HIGHEST_PRECEDENCE)` → `RateLimitFilter` → `JwtAuthFilter` → Authorization；登录限流按 IP 在 `RateLimitFilter` 内特判（此刻无 userId），其余按 userId。
- **DN-11** backend-guide:378 称 19 张表里「5 张有 `deleted_at`」，实际 DDL 只有 3 张（page:228 / question:238 / sediment:291）。M1 只有 `page`/`question` 两张按 `deleted_at is null` 过滤，与我 DN-6 一致。
- **DN-12** `GLEAN-2001` 双义：api-spec:971（§5.9 `GET /api/files`）用它表示「原图已被 10 天清理」，`details.expired=true`；api-spec §7.2 表里它是 400「图片格式不支持」。我按「同一个码、靠 `details.expired` 区分，页面/前端以 `expired` 为准」，不新增码。
- **DN-13** `solve` 的 `style:"step_by_step"`（api-spec:678）与 `merge` 的 `strategy:"concat"`（api-spec:612）都不在 §4.1 枚举表里。我按「字符串常量白名单校验，非法值 → `GLEAN-9001` + `details.fields`」，**不新增枚举分支**。

---

## 5. 我按文档执行、不问你（开工前的既定假设）

- 模块：`com.glean.{controller,service,domain,mapper,ai,config,common,job}`（backend-guide §4），分层禁令照 §4 执行。
- Bean：4 个模型 Bean（deepSeekChatModel / deepSeekStreamingModel / qwenVisionModel / qwenEmbeddingModel）+ `GleanProperties` + `SecurityFilterChain` + `TraceIdFilter` + `sseExecutor` / `jobExecutor` + `Caffeine` 限流器 + `SseEmitter` 注册表；**禁 @Primary**，按参数名/`@Qualifier` 注入。
- 建表顺序：V1 → V2；随后 V3–V5 不建。
- 端点：严格你列的 9 类（5 认证 + pages 建/查 + questions 查 + solve SSE + files + jobs + 四条纠错），不多不少。
- 提示词：只接线 P1（split.md）+ P2（solve.md）；P3/P4 不接 LLM。
- 图片：ImageUtil 唯一实现（魔数→体积→EXIF 转正→长边 4000→JPEG q85→sha256→`{yyyyMM}/{pageId}.jpg`），落盘成功才建 page 行。
- 错误包 `{code,message,details,traceId}` + `X-Trace-Id` 全链路；`default-property-inclusion=always`。
- SSE 用 `SseEmitter(600_000L)`，15s `: ping`，首帧 `meta`，`delta` 原样透传来源标记，`AsyncRequestNotUsableException` 吞掉。

---

## 6. 你答复之后我立刻做什么

1. 出 ≤10 行 M1 计划（模块拆分 + Bean 清单 + 建表顺序 + 端点清单），等你一句「开工」。
2. 按「建表 → 认证 → 上传拆题 → 单题 SSE 求解 → jobs」推进，每块自测报一次。
