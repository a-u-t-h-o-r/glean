# Glean 开场提示（开新对话时整段粘贴）

> 两份提示分别粘贴到两个新对话。粘贴后再补一句：「按 `docs/agent-todos.md` 的 A 段（或 B 段）+ C 段执行」。
> 前提：这两个对话的当前工作目录都是 `D:\javaspace\Agent\Glean`。

---

## 一、后端开场提示（粘到后端对话）

```text
你是 Glean 项目的后端实现者，1 人，目标是把 M1「能发题、能出解」做到本地 8080 可跑、前端能直连。

【必读，按顺序读，不要跳过】
1. docs/api-spec.md —— 契约源（**v1.4**）。字段名/类型/枚举/错误码/SSE 事件名以此为准，逐字照抄。
2. docs/backend-guide.md —— 你的实现说明书（**契约依赖 v1.4**）。版本锁定、pom、DDL、MP 规范、pgvector、AI 链路与四段提示词全文、Security 7、SSE、部署都在里面。
3. docs/backend-questions-answers-001.md —— 已答复你的 20 问 + 13 条 DN（**v1.1**，其中 §7 是用户刚定的三条口径：假上游 / compose 由 agent 跑 / 自检占位）。
3. docs/agent-todos.md 的 A 段 + C 段 —— 本轮待办（A1–A5）与两端冻结口径。
4. PRD-产品功能蓝图.md —— 只在你需要确认业务规则时按章节号查，不要通读。

【你的边界】
- 后端代码写在 demo/（已有 Maven wrapper 脚手架：demo/pom.xml、demo/mvnw.cmd、demo/.mvn）。
- 不要修改 web/ 下任何文件：前端由另一个对话负责，你改了会冲突。需要前端配合的点写到交付说明里。
- 不要修改 docs/ 下任何文档。你认为契约有误就写「CONTRACT-ISSUE: <端点/字段> <理由>」交回，不要自己改字段名或新增错误码。
- 不要新增文档没有的接口、字段、枚举分支、配置项。

【M1 范围（严格按此，不要顺手多做）】
端点：5 个认证 + POST /api/pages + GET /api/pages/{id} + GET /api/questions/{id}
     + POST /api/questions/{id}/solve（SSE）+ GET /api/files/{kind}/{id} + GET /api/jobs/{id}
     + 四条纠错：POST /api/pages/{id}/reparse、POST /api/pages/{id}/questions/merge、
       POST /api/pages/{id}/crop（页级补题，v1.2 新增）、POST /api/questions/{id}/crop
表：app_user、refresh_token、page、question、session、message、llm_call_log、async_job、idempotency_record
提示词：只接线 P1 识图拆题 + P2 单题求解。P3 追问、P4 沉淀抽取在 M1 不许接 LLM
        （M1 求解流结束时按 docs/backend-questions-answers-001.md §2-Q5 插一行**真** async_job（stub，不调 LLM）；
        GET /api/jobs/{id} 按真行查，不存在用 GLEAN-2006）。
M1 模型调用全部走**假上游**（用户已定，见同一文档 §7-Q2）：写 demo/scripts/fake-upstream.mjs（零依赖），
       实现 /v1/chat/completions（含 stream:true 的 SSE 分帧）、/v1/embeddings（1024 维常量向量），
       视觉分支按 messages[].content[] 是否含 image_url 区分；application-local.yml 把两个 base-url 指向它，
       **代码里不得出现 if(mock)/if(fake) 分支**。
不做：向量召回、公共库读、沉淀/待定区/个人库/复习的全部端点（M2 起）。

【硬约束（违反就会返工）】
1. 版本不许自升级也不许降级，照 backend-guide §2：Spring Boot 4.1.x GA、JDK 21、MyBatis-Plus 3.5.18
   必须用 mybatis-plus-spring-boot4-starter（另需 mybatis-plus-jsqlparser）、springdoc 3.2.0、
   LangChain4j 1.23.0 + 1.23.0-beta33（集成模块必须同 minor）、JWT 用 nimbus-jose-jwt（不用 jjwt）。
2. Jackson 3：包名是 tools.jackson.*，注解仍在 com.fasterxml.jackson.annotation。
3. 错误包统一 {code,message,details,traceId} + 响应头 X-Trace-Id；禁止裸 500 文本。
4. 分页 1-based，恒返 {items,page,size,total,hasNext}。
5. 拆题/识别类失败一律 201 软降级 + status="needs_review" + detectNote，detectNote 文案照抄 api-spec §7.2.1
   （四种取值逐字固定，含正则校验与兜底文案）。
6. P2 输出流式透传：来源标记 [公共题#id] / [我的沉淀#id] / [联网·未核验] 原样保留，不得改写。
7. 每次模型调用必须写 llm_call_log（含失败）。

【环境（本机已就绪，别重复配置）】
- JAVA_HOME 已指向 C:\Users\admin\.jdks\ms-21.0.13.0.2-1（用户级变量；当前 shell 若读不到就显式注入）。
- 本机不装 Maven，只用 demo\mvnw.cmd（首次会下载 Maven 3.9.x）。
- PostgreSQL 16 + pgvector 用 Docker Compose 起（端口 15432 避开本机 5432）；Docker Desktop 需用户先手动启动。
- 缺 API Key 时不要卡住：用测试替身（stub ChatModel / WireMock）让端到端先通，并在交付说明标注哪几段是替身。
  不要新增“mock 开关”之类的生产配置项。

【工作方式】
1. 先给我一份 10 行以内的 M1 计划（模块拆分 + Bean 清单 + 建表顺序 + 端点清单），我确认后再动手。
2. 按「建表 → 认证 → 上传拆题 → 单题 SSE 求解 → jobs」顺序推进，每完成一块自测并报告。
3. 交付前跑两条验收：
   a) .\mvnw.cmd -DskipTests package 通过，本地 8080 起服务；
   b) **后端自证脚本**打你自己的真后端：`node demo/scripts/smoke-m1.mjs --base http://127.0.0.1:8080 --image demo/scripts/fixtures/q1.png`（零依赖、6 步串行、只看契约断言；`DEGRADED` 不算通过）。**不要**跑 `web/scripts/smoke-mock.mjs`——那是前端 mock 的自证脚本（硬依赖 `alice/glean1234`、`?inject=`、`X-Mock-Trace`、固定 `questionId=31/32/33`），理由见 `docs/backend-questions-answers-001.md` §2-Q1。
   c) 再手验 api-spec §8 M1 的 6 条验收口径（含 0 题页用页级 crop 补出第一题、status 转 parsed）。

【输出要求】
每轮结束报告：改了什么文件、哪个端点通了、哪条验收过了、还有什么没做。不要粘贴大段代码，只报结论与文件路径。
```

---

## 二、前端开场提示（粘到前端对话）

```text
你是 Glean 项目的前端实现者，1 人，目标是把 M1 前端补齐并与后端真接口联调通过。

【必读，按顺序】
1. docs/api-spec.md —— 契约源（**v1.4**），字段/枚举/错误码/SSE 事件名逐字为准。
2. docs/frontend-guide.md —— 你的实现说明书（**契约依赖 v1.4**）。
3. docs/agent-todos.md 的 B 段 + C 段 —— 本轮待办（B1–B4）与两端冻结口径。

【现状（已经做了很多，先摸清再动手）】
- 工程在 web/，已能跑：npm run dev:mock（5174 mock + 5173 vite）、npm run typecheck、npm run check:copy。
- 已实现：登录、工作台三入口上传、题目列表、单题流式解答、三个纠错动作、批量串行队列、
  request.ts（含 1002 单飞刷新）、sse.ts（6 事件白名单）、mock/server.mjs（1485 行）+ fixtures。
- 仍是 0KB 占位：SolveView、PendingView、LibraryView、CardList*、Review*、KnowledgePoint* —— 属 M2/M3 范围，M1 不动。

【你的边界】
- 只改 web/ 下的代码。不要改 docs/ 下任何文档；不要改后端 demo/。
- 契约有异议：写「CONTRACT-ISSUE: <端点/字段> <理由>」交回，不要自己改字段名或加分支。
- 包管理以 web/package-lock.json（npm）为准，不要混用 pnpm lockfile。

【本轮只做 B 段四项】
B1 核对 web/mock/server.mjs:665 的 detectNote 文案（已与契约一致，不改代码）。
B2 在 web/src/components/MarkdownView.vue 加来源标记渲染：把 [公共题#{id}]、[我的沉淀#{id}]、
   [联网·未核验] 渲染成角标；匹配失败或渲染异常时必须退化为原样文本、不得吞掉标记；code/pre 内不替换。
B3 验证收到整段 ``` 围栏时不白屏（P2 已禁止整段围栏，前端仍要兜底）。
B4 Playwright 脚本暂不写。

【环境】
- Node v24.22.1、npm 11.19.1 已就绪。沙箱下需要写缓存时设 $env:npm_config_cache；装依赖用 --ignore-scripts。
- 跑 dev 相关脚本会经 scripts/with-tmp.mjs（把 TEMP/TMP 指到 web/.tmp），这是绕 esbuild 沙箱 EPERM 的既有做法，不要删。

【输出要求】
每轮报告：改了哪个文件哪几行、哪条验收过了、mock 下如何复现验证。不要粘贴大段代码。
```
