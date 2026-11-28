# 后端 20 问 + 13 条 DN 答复（backend-questions-answers-001）

> 版本：**v1.0**（2026-11-20）
> 对应输入：`docs/backend-questions-001.md`（185 行，后端在 M1 动工前提出）
> 对应契约：**api-spec v1.4**（本文档落地的同时契约已升版）
> 维护者：契约维护者（非后端实现者）。后端**不要**按本文档再改契约；有异议写 `CONTRACT-ISSUE`。

---

## 0. 速查表（先看这张表）

| 编号 | 主题 | 结论 | 谁改 |
|---|---|---|---|
| Q1 | 验收 b 跑不过 | **你的判断对**：改用后端自己的 `demo/scripts/smoke-m1.mjs`，不再跑 `web/scripts/smoke-mock.mjs` | 后端新增脚本 |
| Q2 | API Key 现状与替身注入 | ⏳ 待用户定（见 §1-Q2） | 用户 |
| Q3 | `JWT_SECRET` 怎么来 | 后端 `application-local.yml` 写 ≥32 字节 dev-only 随机串 | 后端 |
| Q4 | Docker / compose 归属 | ⏳ 待用户定（见 §1-Q4） | 用户 |
| Q5 | `GET /api/jobs/{id}` 三方冲突 | 写一行**真** `async_job`（stub），按真行查；job 不存在用 `GLEAN-2006` | 后端 |
| Q6 | `2003`/`2005` 状态码对立 | **以 api-spec 为准**：建页一律 `201` 软降级；`422` 只属 reparse | 已改 backend-guide §14 |
| Q7 | merge 缺 `confirmDiscard` 字段 | 契约已补：缺省 `false` → `GLEAN-2008`，不静默丢解答 | 已改 api-spec §5.2 |
| Q8 | merge 产物 `MANUAL_SPLIT` 与 split 同值 | 照抄，用 `mergedFrom` 非空区分 | 已写进 api-spec |
| Q9 | `GET /api/files/crop/{id}` 的 id 是什么 | `crop` → `questionId`；`page` → `pageId`；缺失统一 `GLEAN-2001` + `details.expired=true` | 已改 api-spec §5.9/§7.2 |
| Q10 | `question_count` 是否重算 | 三条纠错成功后重算 `count(...) where deleted_at is null` | 已改 api-spec §5.2 |
| Q11 | solve 带 `sessionId` 怎么办 | M1 忽略，每次新建 `mode='SOLVE'` 会话；`GET /api/questions/{id}` 返 `latestSessionId` | 后端 |
| Q12 | 三重自检真跑还是占位 | ⏳ 待用户定（见 §1-Q12） | 用户 |
| Q13 | Boot 版本 | 锁 **4.1.2**（4.1.x 最新 GA） | 确认 |
| Q14 | 坐标/包名/finalName | `com.glean:glean`、`com.glean.*`、`finalName=glean` | 确认 |
| Q15 | M1 只落哪几个迁移 | `V1__init_account.sql` + `V2__page_question.sql`，V3–V5 建空目录 | 确认 |
| Q16 | 限流与幂等是否 M1 全量 | **是**，M1 全量 | 确认 |
| Q17 | 单测范围 | 只写 backend-guide §16.4/16.5/16.6 三组 | 确认 |
| Q18 | 交付说明放哪 | `demo/DELIVERY.md`（含「给前端的 5 条」） | 确认 |
| Q19 | `replayed` 放顶层还是 `details` | **只放顶层**；`details` 只属错误包 | 已改 api-spec §2.6 |
| Q20 | 幂等 30 分钟 vs 记录 30 天 | ≤30 分钟重放；>30 分钟视为新请求（删旧行重建，不报 `GLEAN-2007`） | 已改 api-spec §2.6 |
| DN-1 | 兜底文案不满足自身正则 | 接受：兜底仅在 `{N}` 无法解析时用，**不再二次校验** | 已改 api-spec §7.2.1 |
| DN-2 | `2003` 建页永不吐到 HTTP 层 | 是 | — |
| DN-3 | question-crop 越权/不存在 | 越权 `1006`、不存在 `2006` | — |
| DN-4 | `source` 是否必填 | 必填（前端恒发，已核实 `web/src/api/pages.ts:20`） | — |
| DN-5 | `session.title` 取值 | 题干前 60 字 | — |
| DN-6 | 软删过滤 | 一律 `deleted_at is null` | — |
| DN-7 | `llm_call_log` 无外键 | 是（只记 `user_id`/`message_id` 裸值） | — |
| DN-8 | P2 是否 JSON 重试 | 否，P2 纯 Markdown；失败走流内 `3005/3006/3007` | — |
| DN-9 | M1 的越权码 | 一律 `1006`；`4005` 是 M2 死码 | — |
| DN-10 | Filter 顺序与登录限流 | `TraceIdFilter → RateLimitFilter → JwtAuthFilter`；登录按 IP | — |
| DN-11 | 有 `deleted_at` 的表数 | **3 张**（`page`/`question`/`sediment`），不是 5 张 | 已改 backend-guide §7 |
| DN-12 | `GLEAN-2001` 双义 | 保留双义，靠 `details.expired=true` 区分 | 已改 api-spec §7.2 |
| DN-13 | `style`/`strategy` 不在枚举表 | 已补进 §4.1 并对非法值一律 `9001` + `details.fields` | 已改 api-spec §4.1 |

---

## 1. 需要你（用户）拍板的三项

### Q2：API Key 现状

- **为什么问你**：只有你知道这两个环境变量填没填、百炼是否已开通 `qwen-vl-max` 与 `text-embedding-v3`。
- **影响**：没真 Key 时，后端所有"调模型"的路径都必须走**假上游**（本地 8000 端口的 OpenAI 兼容假服务），否则 M1 连一次都跑不通。

### Q4：Docker 与 compose

- **为什么问你**：① `demo/docker-compose.yml` 放在后端工程目录里是否可接受（有人认为应放仓库根）；② Docker Desktop 现在是否在跑；③ 允不允许执行 `docker compose up -d db`。
- **现状**：我这侧执行 `docker` 命令会被沙箱拦（命名管道），必须单独申请权限；**你手动跑不受影响**。

### Q12：三重自检是否真跑

| 选项 | 做法 | 代价 |
|---|---|---|
| **a（真跑）** | 求解流末尾真调一次 `SELFCHECK`，结果写 `message.quality`，`status(stage="selfcheck")` 不是占位 | 每题多一次模型调用 ≈ **+¥0.01–0.015**、**+3s** |
| **b（占位）** | 只按契约发 `status{stage:"selfcheck"}` 事件，`message.quality` 全 `null` | 零成本；但契约里"三重自检"（PRD §3.4）实际未实现，M2 补 |

> 我的建议：**b**。理由是 M1 的目的是"链路通"，而自检属于"质量"目标，M3 的验收项里才检查正确性；先把钱花在拆题与求解上。

---

## 2. 逐条答复

### Q1 验收 b 跑不过 —— 我错了，改你的方案

`web/scripts/smoke-mock.mjs` 是**前端 mock 的自证脚本**，它硬依赖：固定账号 `alice/glean1234`、`?inject=` 逃逸阀、4 字节假 PNG、固定 `questionId=31/32/33`、`X-Mock-Trace` 响应头、以及 M1 根本不做 `sediments`/`reviews`。拿它验收真后端是**我的指令错误**。

**新验收口径（替换原「验收 b」）**：

```
node demo/scripts/smoke-m1.mjs --base http://127.0.0.1:8080 --image demo/scripts/fixtures/q1.png
```

脚本约定：
- 零依赖（只用 `node:` 内置），串行 6 步：`login → POST /api/pages → POST /api/questions/{id}/solve（读 SSE 到 done）→ GET /api/jobs/{id} → GET /api/sediments?...→ GET /api/questions/{id}`。
- 断言只看**契约**（键存在性、枚举取值、HTTP 码、SSE 事件名），不看文案。
- `--image` 缺省 `demo/scripts/fixtures/q1.png`：**你需要放一张真实数学题截图进去**（空白图会走 201 软降级，拆不出题，后续步骤全部跳过——脚本会把这种情况标成 `DEGRADED`，不算通过）。
- 退出码：全通过 `0`，任一断言失败 `1`，`DEGRADED` 也返回 `1`。

### Q3 `JWT_SECRET`

`application-local.yml`（仅本地，**不进 git 也不必进 git**）写一行 ≥32 字节随机串，键名 `glean.security.jwt.secret`，旁边加注释 `# dev only, never reuse`。生产用环境变量 `JWT_SECRET` 覆盖。启动时若 `secret` 长度 <32 直接**启动失败**（fail-fast，别等签 token 时才炸）。

### Q5 `GET /api/jobs/{id}` 三方冲突 —— 取「写一行真 job」

冲突来源：指令说「M1 一律 `done` + 空 payload」，backend-guide §690 说 `result` 固定 `{sedimentId,status,gatePassed}`，§693 说 404 用 `GLEAN-9002`，§765 又把 9002 定为 500。

**裁定**：不做"查不到就伪造"的魔法，改为**求解流结束时（含失败）插一行真记录**：

```sql
INSERT INTO async_job (user_id, type, status, payload, result, attempts, finished_at)
VALUES (#{userId}, 'SEDIMENT_EXTRACT', 'done',
        '{"questionId":N,"stub":true}'::jsonb,
        '{"sedimentId":null,"status":"done","gatePassed":false}'::jsonb,
        0, now());
```

- 不跑 worker、不调 LLM，`done.jobId` 指向这行。
- `GET /api/jobs/{id}` **按真行查**：存在且本人 → `200`；不存在 → `GLEAN-2006`（404）；他人 → `GLEAN-1006`。
- `GLEAN-9002` 恢复为纯 500（`InternalException`），不再兼职 404。**已改 backend-guide §14 与 §693。**

### Q6 `2003`/`2005` 状态码对立

**api-spec 是契约源，以它为准**：`POST /api/pages` 只要请求体合法就返回 `201`，识别结果是**状态**不是错误——`status="needs_review"` + `detectNote`，`questionCount` 可能是 0 或截断到 10。

- `GLEAN-2003`/`GLEAN-2005` 在 HTTP 层**永不出现**（DN-2 成立）。
- `422` 只剩一条路径：**reparse 已存在的页仍失败** → `GLEAN-2004`。
- `QuestionAlreadyDoneException` 归 M2（届时 `GLEAN-3002`）。
- **已改 backend-guide §14 三行**。

### Q7 merge 的 `confirmDiscard`

你说"契约里没这个字段"，对。**补齐契约**而不是删掉那句：

```json
{ "questionIds": [32, 33], "strategy": "concat", "keepOrder": true, "confirmDiscard": false }
```

规则：任一原题已 `done` → 必须显式 `confirmDiscard=true`；缺省或 `false` → `GLEAN-2008`（409）。**已改 api-spec §5.2。**

### Q8 merge 产物的 `createSource`

照抄 `MANUAL_SPLIT`。区分手段：merge 产物 `mergedFrom` 非空，split 产物 `mergedFrom` 为空。**不新增枚举值**（铁律 1）。

### Q9 `GET /api/files/{kind}/{id}`

| `kind` | `id` 含义 |
|---|---|
| `page` | `pageId` |
| `crop` | **`questionId`** |

文件不存在（含原图已被 10 天清理）→ `GLEAN-2001`（400）+ `details.expired = true`。**已改 api-spec §5.9 与 §7.2。**

### Q10 `question_count` 重算

`crop`（页级/题级）、`merge`、`split` 成功后都重算：

```sql
UPDATE page SET question_count = (SELECT count(*) FROM question WHERE page_id = #{pageId} AND deleted_at IS NULL) WHERE id = #{pageId};
```

理由：软删 + 合并 + 补题三条路径都会让计数漂移，与其追增量不如直接重算（单页题目数 ≤10 量级，成本可忽略）。**已写进 api-spec §5.2。**

### Q11 solve 带 `sessionId`

M1 忽略该参数，每次求解新建 `mode='SOLVE'` 会话。同时 `GET /api/questions/{id}` 的响应必须带 `latestSessionId`（无则 `null`），供前端"点历史题回看"用。

### Q13–Q18 工程项

| 项 | 结论 |
|---|---|
| Boot 版本 | **4.1.2**（判定口径：`repo1.maven.org` 上 `spring-boot-starter-parent` 的最高非 `-RC`/`-M` 版本；**不许**因为"想要更新的"上 4.2 RC） |
| 坐标 | `groupId=com.glean`、`artifactId=glean`、`<finalName>glean</finalName>`、根包 `com.glean` |
| M1 迁移 | 只落 `V1__init_account.sql`（`app_user`/`refresh_token`/`idempotency_record`）+ `V2__page_question.sql`（`page`/`question`/`session`/`message`/`llm_call_log`/`async_job`）；V3–V5 建空目录留占位 |
| 限流/幂等 | M1 **全量**（`RateLimitFilter` + `idempotency_record` 表） |
| 单测 | 只写 backend-guide §16.4（错误包与 traceId）/§16.5（幂等重放）/§16.6（越权 1006）三组；其余靠 smoke |
| 交付说明 | `demo/DELIVERY.md`，其中「给前端的 5 条」由你填写实际差异 |

### Q19 `replayed` 的位置

**顶层**。`details` 是错误包专属字段，成功响应不带 `details`。**已改 api-spec §2.6。**

### Q20 幂等窗口

- 同 `Idempotency-Key`、同用户、**≤30 分钟**：返回首次响应体 + 顶层 `replayed: true`。
- **>30 分钟**再来同一个 key：删旧记录、当新请求处理，**不报 `GLEAN-2007`**（2007 只用于"同 key 不同 user"）。
- 表内记录保留 30 天是清理策略，不参与判定。**已改 api-spec §2.6。**

---

## 3. DN 备案裁定

| 编号 | 裁定 |
|---|---|
| **DN-1** | 接受你的观察。兜底文案 `已识别 10 题以上，超过 10 题上限，请框选前 10 题` 确实不满足自身正则 `^已识别 \d+ 题，…$`——**属预期例外**：只在 `{N}` 无法解析时使用，且对兜底文案**不再二次校验**。已写进 api-spec §7.2.1。 |
| **DN-2** | 成立。`2003` 建页永不吐到 HTTP 层。 |
| **DN-3** | `POST /api/questions/{id}/crop`：越权 `1006`、题目不存在 `2006`、框选非法 `2009`。 |
| **DN-4** | `source` **必填**。已核实前端恒发（`web/src/api/pages.ts:20`），枚举 `PASTE|UPLOAD|CAPTURE` 与契约 §4.1 逐字一致；缺省 → `9001` + `details.fields.source`。 |
| **DN-5** | `session.title` = 题干去首尾空白后**前 60 字**（超长加 `…`）；空题干 → `"未命名会话"`。 |
| **DN-6** | 所有读写一律追加 `deleted_at is null`（3 张表）。 |
| **DN-7** | `llm_call_log` **无外键**，`user_id`/`message_id` 记裸值。理由：日志表要能记"会话中途失败"这种孤儿行。 |
| **DN-8** | P2 输出纯 Markdown，**不做 JSON 重试**。失败按"已出帧/未出帧"分别发 `3005`/`3006`/`3007`；`3008` 只写日志。 |
| **DN-9** | M1 越权一律 `1006`；`4005` 在 M1 是死码（M2 起用于 `confirm` 的闸门拒绝）。 |
| **DN-10** | Filter 顺序 `TraceIdFilter` → `RateLimitFilter` → `JwtAuthFilter`；`/api/auth/login` 限流键 = 客户端 IP（`X-Forwarded-For` 首个可信值，缺省 `remoteAddr`）。 |
| **DN-11** | 你说得对，**是 3 张**（`page:228`、`question:238`、`sediment:291`）。已改 backend-guide §7。 |
| **DN-12** | `GLEAN-2001` 保留双义（格式不支持 / 原图已清理），用 `details.expired` 区分。M1 只实现"格式不支持"分支，`expired` 分支 M3 才可能触发。 |
| **DN-13** | `style` 与 `strategy` 已补进 api-spec §4.1（`solveStyle`=仅 `step_by_step`；`mergeStrategy`=仅 `concat`）。**按白名单校验**，非法值 → `9001` + `details.fields`。已核实前端恒发这两个值（`web/src/api/questions.ts:49`、`useSolveQueue.ts:123`、`web/src/api/pages.ts:50`）。 |

---

## 4. 本轮契约/手册改动清单（已落盘）

`docs/api-spec.md` → **v1.4**

| 位置 | 改动 |
|---|---|
| `:3` | 版本行 v1.3 → v1.4 |
| `:107` | §2.6 幂等行重写：30 分钟窗口、**顶层** `replayed`、超时视为新请求、记录 30 天仅清理策略 |
| `:450` | `fileKind` 枚举行补 id 映射（`page`→`pageId`，`crop`→`questionId`） |
| `:452-453` | §4.1 新增 `solveStyle`（`step_by_step`）与 `mergeStrategy`（`concat`）两行 |
| `:608` | `POST /api/pages/{id}/crop` 说明补「重算 `questionCount`」 |
| `:612` | merge 请求示例补 `"confirmDiscard": false` |
| `:615` | merge 说明重写：`mergedFrom` 非空区分于 split、缺省 false → `GLEAN-2008`、重算 `questionCount` |
| `:969` | `GET /api/files/{kind}/{id}` 参数说明补 id 映射 |
| `:982` | 该端点特有错误 `GLEAN-9002` → `GLEAN-2006`(404) + `GLEAN-1006` |
| `:1181` | `GLEAN-2001` 补双义与 `details.expired` |
| `:1202` | §7.2.1 兜底文案豁免正则 |
| `:1347` | §10 变更记录新增 v1.4 行 |

`docs/backend-guide.md` → 依赖契约 v1.4

| 位置 | 改动 |
|---|---|
| `:3` | `api-spec v1.3` → `v1.4` |
| `:378` | 有 `deleted_at` 的表数 5 张 → **3 张**（点名 `page`/`question`/`sediment`） |
| `:693` | `GET /api/jobs/{id}` 不存在 → `GLEAN-2006`（原 `GLEAN-9002`） |
| `:755` | `GLEAN-2003` 422 → **201（软降级）**，`NoQuestionDetectedException` 移出 |
| `:756` | `GLEAN-2004` 补 `NoQuestionDetectedException`，限定 reparse/evaluate |
| `:757` | `GLEAN-2005` 422 → **201（软降级）**，`QuestionAlreadyDoneException` 标 M2 |
| `:765` | `GLEAN-9002` 去掉「job 不存在」 |

`docs/frontend-guide.md` → 依赖契约 v1.4（仅版本行）

---

## 5. 给后端的 5 条可执行口径（照做即可，不必再问）

1. **建页永远 201**：请求体合法 → `201`；识别结果只体现在 `status`/`detectNote`/`questionCount`。`2003`/`2005` 只存在于码表与日志里。
2. **job 表要么没有、要么是真的**：`done.jobId` 指向的行必须能在 `async_job` 里查到；不伪造、不懒建。
3. **错误包三键必在**：`code`/`message`/`traceId` 恒有，`details` 可为 `null`；`X-Trace-Id` 与包内 `traceId` 必须相等。
4. **枚举白名单校验**：`style`/`strategy`/`source`/`mastery`/`reviewResult` 非法值一律 `9001` + `details.fields`，不许"静默取默认值"。
5. **契约有疑问不改契约**：写 `CONTRACT-ISSUE: <端点/字段> <理由>` 到 `demo/DELIVERY.md`，由维护者升版。

---

## 7. 用户批复（2026-11-20，三项待定已定）

| 项 | 用户答复 | 落地口径 |
|---|---|---|
| **Q2 API Key** | 原话：「都有，但从成本考虑初期先都用假上游，基本功能实现后，再进行配置。」 | **M1 全程走假上游**：`application-local.yml` 里把 `glean.ai.deepseek.base-url` 与 `glean.ai.bailian.base-url` 指向本地假 OpenAI 兼容服务（默认 `http://127.0.0.1:8000/v1`），Key 填任意占位串。**代码中不得出现 `if (mock)`/`if (fake)` 分支**，切换真 Key 只改配置。假上游由后端自己写（`demo/scripts/fake-upstream.mjs`，零依赖，实现 `POST /v1/chat/completions`（含 `stream:true` 的 SSE 分帧）、`POST /v1/embeddings`（返回 1024 维常量向量）、以及 P1 用的 `/v1/chat/completions` 视觉分支（按 `messages[].content[]` 是否含 `image_url` 区分，返回固定 JSON 拆题结果）。**验收口径不变**：smoke-m1 在假上游下必须通过，`DEGRADED` 才算失败。 |
| **Q4 Docker** | 选「已开着；你自己（agent）执行 compose」 | 后端写好 `demo/docker-compose.yml` 后**告知我**，我单独申请一次 full access 执行 `docker compose up -d db` 并跑 `docker compose ps` + `pg_isready` 自检（我这侧 docker 受沙箱命名管道限制，必须单独提权）。compose 放 `demo/` 予以确认。 |
| **Q12 三重自检** | 选「b 占位：只发 status 事件，quality 全 null」 | 求解流**仍按契约发** `status{stage:"selfcheck"}`（前端 loading 文案依赖它），但 `message.quality` 三个字段一律 `null`，**不调 SELFCHECK 模型**、不写该 purpose 的 `llm_call_log`。`GLEAN-2005`… 与自检无关。PRD §3.4 的三重自检整体后移到 M3 验收前补齐，届时只改 `SolveService` 一处。 |

> 三条均已写入本节为**唯一口径**；上面 §0/§1 中的 ⏳ 标记以本节为准。

---

## 8. 变更记录（续）

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.1 | 2026-11-20 | 追加 §7：用户批复 Q2（M1 走假上游、后端自写 `demo/scripts/fake-upstream.mjs`）、Q4（agent 执行 compose）、Q12（自检占位） |
