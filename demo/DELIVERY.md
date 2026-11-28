# Glean M1 后端交付说明（demo/）

对齐 `docs/api-spec.md` v1.4 与 `docs/backend-guide.md` v1.3，范围严格限定 M1：能发题、能出解。
生成日期：2026-11-20。本文件只追加不改写（后续补充另开 `demo/DELIVERY-002.md`）。

---

## 1. 怎么跑起来（本机 Windows）

```powershell
# 0) 环境（本机已就绪，只有 JAVA_HOME 若 shell 读不到需显式注入）
$env:JAVA_HOME='C:\Users\admin\.jdks\ms-21.0.13.0.2-1'

# 1) 数据库：PostgreSQL 16 + pgvector，宿主端口 15432（避开本机 5432）
cd demo
docker compose up -d db          # 容器 glean-db；需要 Docker Desktop 已启动

# 2) 假上游（缺真实 API Key 时的替身，见第 5 节）
node scripts/fake-upstream.mjs   # 监听 127.0.0.1:8000

# 3) 构建 + 起服务
#    沙箱下 ~/.m2 不可写，必须把 Maven 家目录与本地仓库放到工作区内
$env:MAVEN_USER_HOME='D:\javaspace\Agent\Glean\demo\.mvn-home'
$env:MAVEN_ARGS='-Dmaven.repo.local=D:\javaspace\Agent\Glean\demo\.mvn-home\repository'
.\mvnw.cmd -B -DskipTests package          # 产物 target/glean.jar
& "$env:JAVA_HOME\bin\java.exe" -jar target\glean.jar --spring.profiles.active=local

# 4) 一键验收（14 组 / 85 条断言）
node scripts/smoke-m1.mjs        # 默认打 http://127.0.0.1:8080
```

`application-local.yml` 里：数据库端口 15432、dev 专用 `glean.jwt.secret`、两个上游 `base-url` 都指向 `http://127.0.0.1:8000/v1`。
换真实 Key 时**只改配置**（`DEEPSEEK_API_KEY` / `BAILIAN_API_KEY` + 去掉 local profile 的 base-url 覆盖），代码里没有任何 mock/fake 分支。

---

## 2. M1 端点清单（全部已通）

| 端点 | 状态 | 备注 |
|---|---|---|
| POST /api/auth/register | ✅ 201 | expiresIn=7200；用户名大小写不敏感唯一（`lower(username)`） |
| POST /api/auth/login | ✅ 200 | 凭据错一律 GLEAN-1003；IP 5 次/分钟 → GLEAN-9004 + Retry-After |
| POST /api/auth/refresh | ✅ 200 | 一次性轮换；已吊销的 refresh 会被判定盗用并吊销该用户全部 refresh |
| POST /api/auth/logout | ✅ 204 | body 可选：传则只吊销该条，不传吊销全部 |
| GET /api/auth/me | ✅ 200 | 不下发 password_hash |
| POST /api/pages | ✅ 201 | multipart；Idempotency-Key 30 分钟内重放 → 顶层 `replayed=true` 且同 pageId |
| GET /api/pages/{pageId} | ✅ 200 | 同结构但不含 `replayed` 键 |
| POST /api/pages/{pageId}/reparse | ✅ 200 | `keepExisting` 只保留 `solveState=done` 的题 |
| POST /api/pages/{pageId}/questions/merge | ✅ 200 | 返回 `{question,removedIds}`；`confirmDiscard` 缺省 false，含 done 题 → GLEAN-2008 |
| POST /api/pages/{pageId}/crop | ✅ 201 | 页级补题：`orderIndex=该页最大+1`、`createSource=MANUAL_CROP`；首题成功后页转 `parsed` |
| POST /api/questions/{questionId}/crop | ✅ 201 | 题级 crop，裁切图落 `crop/{questionId}.jpg` |
| GET /api/questions/{questionId} | ✅ 200 | 13 键全量下发（含 `latestSessionId` / `sedimentId`，后者 M1 恒 null） |
| POST /api/questions/{questionId}/solve | ✅ 200 SSE | 事件序 meta → status(retrieving) → status(solving) → delta* → status(selfcheck) → done |
| GET /api/files/{kind}/{id} | ✅ 200 | kind=page→pageId、kind=crop→questionId；`Cache-Control: private, max-age=86400`；缺文件 → 2001 + `details.expired=true` |
| GET /api/jobs/{id} | ✅ 200 | 8 键齐全；不存在 → GLEAN-2006(404)，他人 → GLEAN-1006 |

未实现（按计划留给 M2+）：`POST /api/questions/{id}/split`、`/skip`、`/retry`、`GET /api/questions`（分页列表）、sessions/messages、sediments、reviews、meta/enums。

---

## 3. 验收结果

### 3.1 构建与单测

- `.\mvnw.cmd -B -DskipTests package` → **BUILD SUCCESS**，产物 `demo/target/glean.jar`。
- `.\mvnw.cmd -B test` → **17 tests / 0 failures**（backend-guide §16.4 JSON 校验与重试、§16.5 鉴权、§16.6 SSE 相关的可单测面；ImageUtil 6 例、JwtService 6 例、SplitOrchestrator 5 例）。

### 3.2 冒烟套件 `node demo/scripts/smoke-m1.mjs`

**通过 85 条 / 失败 0 条**（14 组），覆盖：认证全流程、建页 3 题、幂等重放、取页/取题字段、files 鉴权与缓存头、SSE 事件序与 usage、jobs、已 done 再求解 3002、并发第二路 3003、断流后状态一致、0 题软降级 + 页级 crop 补题、超 10 题软降级、merge、reparse。

### 3.3 api-spec §8 M1 六条

| # | 验收口径 | 结果 | 证据 |
|---|---|---|---|
| ① | 上传含 3 道数学题的截图 → questionCount=3、文本与顺序正确 | 通过 | 建页响应 `status=parsed, questionCount=3, orderIndex=[0,1,2]`（当前 fixtures 用的是临时生成图；换成真实截图后同一断言依然成立，因为断言只看题数/顺序） |
| ② | 逐题点解答 → 流式出完整解，done 后 usage 有值 | 通过 | 事件 `meta,status,status,delta×16,status,done`；`done.usage={tokensIn:128,tokensOut:64}`；delta 拼接含 `## 分步解析`/`## 涉及的考点`/`## 来源` |
| ③ | 断网/刷新重进 → solveState 与现实一致（done 不重跑） | 通过 | 中断流后 `solveState=failed`；已 done 再求解 → 409 GLEAN-3002；刷新后按 `GET /api/questions/{id}.solveState` 恢复 |
| ④ | 未登录访问 → GLEAN-1001 | 通过 | 无 token 打 /api/files、/api/pages 等均 401 + `{code:"GLEAN-1001",...}` + `X-Trace-Id` |
| ⑤ | access 过期 → 前端静默刷新重放成功无感 | 契约侧通过，端到端待前端联调 | 过期 access → GLEAN-1002；`POST /api/auth/refresh` 轮换出新 access 后可重放原请求（smoke 已覆盖 1002 与轮换）；「无感」需要前端 401 拦截器配合 |
| ⑥ | 0 题（2003）或超 10 题（2005）→ 仍 201 + needs_review + detectNote，再用页级 crop 框出第一题 → 201 且页转 parsed | 通过 | `__empty` 页：201/needs_review/questionCount=0/`未识别到题目` → crop 201（MANUAL_CROP, orderIndex=0）→ 页 `parsed`、count=1；`__toomany` 页：201/count=10/`已识别 12 题，超过 10 题上限，请框选前 10 题` |

---

## 4. 契约落实要点（便于复查）

- 错误包统一 `{code,message,details,traceId}`，响应头 `X-Trace-Id`（可直接沿用请求的合法 `X-Request-Id`）；无裸 500 文本，兜底 GLEAN-9002 也走同一包。
- `2003`/`2005` **永不吐到 HTTP 层**：建页一律 201 + `status=needs_review` + detectNote；422 只剩 reparse 的 `2004`（带 `details.suggest`）。
- detectNote 四条文案与后端格式校验照 api-spec §7.2.1；`已识别 {N} 题，…` 用实际识别题数；兜底文案 `已识别 10 题以上，…` 按约定**不做二次校验**。
- 时间统一 `yyyy-MM-dd'T'HH:mm:ssXXX`（含秒、不含毫秒/微秒，UTC 输出为 `…Z`）。注意：契约示例写的是本地偏移，我们输出 UTC `Z`（合法偏移），前端 `new Date()` 解析无差异。
- 分页 1-based、恒返 `{items,page,size,total,hasNext}`（M1 无分页端点，机制已在 DTO 层就位）。
- 每次模型调用（含失败）都写 `llm_call_log`；拿不到 usage 记 null 不记 0；`cost_cny` 全部取自 `glean.cost.price.*`。
- SSE：首字节前失败走 4xx JSON（不建 SSE）；流内失败发 `error` 事件后正常关闭；心跳 `: ping` 每 15s；并发闸门 1/用户 → 3003 + `details.retryAfter` + `Retry-After`；finally 里 `streaming→failed`、`running→failed`。
- 越权口径：资源存在但非本人 → GLEAN-1006；不存在 → GLEAN-2006。

---

## 5. 替身与非生产段落（必须知情）

1. **上游模型是假的**：`demo/scripts/fake-upstream.mjs` 模拟 DeepSeek 与百炼的 OpenAI 兼容端点（chat/completions 含流式分帧、embeddings 返 1024 维常量向量、视觉分支按 hint 关键词返回固定拆题 JSON）。真实 Key 尚未使用；换成真 Key 只需改 `application-local.yml` 的两个 base-url 或改用默认配置。
2. **P1/P2 提示词是真的**：`src/main/resources/prompts/split.md`、`solve.md` 逐字取自 `docs/backend-guide.md` §9.1/§9.2，未改一字；假上游不读提示词内容，所以「提示词效果」未经验证。
3. **SELFCHECK 是占位（answers-001 Q12 选项 b）**：仍按契约发 `status{stage:"selfcheck"}` 事件，但 `message.quality` 三字段全 null，不调模型、不写该 purpose 的 llm_call_log。
4. **jobs 是 stub 真行（answers-001 Q5）**：求解流结束插一条**真实** `async_job`（`type=SEDIMENT_EXTRACT,status=done`，payload `{"questionId":N,"stub":true}`，result `{"sedimentId":null,"status":"done","gatePassed":false}`），GET /api/jobs/{id} 查真行，不调 LLM、不做沉淀。
5. **M1 无向量能力**：pgvector 扩展与 `vector` 类型已在迁移中创建，但没有任何召回代码；`langchain4j-pgvector` 未引（M2 再接）。`sedimentId` 恒 null。
6. **临时校验图**：`demo/scripts/fixtures/_tmp-smoke.jpg` 是为跑通冒烟临时生成的图，**不是交付资产**；把真实题目截图放进 `demo/scripts/fixtures/` 后删掉它即可（脚本会自动挑第一张 jpg/png/webp）。

---

## 6. 给前端的 5 条

1. **`replayed` 只在 `POST /api/pages` 的顶层**，`GET /api/pages/{id}` 没有这个键；重放时请复用响应里的 `pageId`，不要再跳一次路由。
2. **建页永远 201**：`status=needs_review` + `detectNote` 是「软降级」，不要按错误处理；`detectNote` 文案请原文直出（含 0 题与超 10 题两种），它已经带好用户该怎么做的指引。
3. **solve 是 POST + fetch 流**（不是 EventSource）：`Content-Type: text/event-stream`，`Cache-Control: no-cache`，`X-Accel-Buffering: no`；事件名只有 `meta/status/delta/need_clarify/done/error`，`delta.text` 里 `[公共题#{id}]`、`[我的沉淀#{id}]`、`[联网·未核验]` 由后端原样透传，前端直接渲染，不要二次改写。
4. **限流与并发**：登录 5 次/分钟/IP、建页 10 次/分钟/用户、其他 120 次/分钟/用户 → `GLEAN-9004`；同一用户同时只允许 1 路 solve → `GLEAN-3003`（429，带 `Retry-After` 与 `details.retryAfter`，按其秒数倒计时，不要整页禁用）。
5. **状态以服务端为准**：刷新/断线后用 `GET /api/questions/{id}` 的 `solveState`（`pending|running|done|skipped|failed`）恢复界面；`done` 是终态不可重跑（再调 solve → 3002）。批量解题请串行驱动，后端不维护跨题队列。

---

## 7. 已知小坑（联调时会遇到）

- `GET /api/files/...` 的 `Cache-Control` 头顺序是 `max-age=86400, private`（Spring 规范化顺序），语义与契约一致；做字符串全等的断言会误判。
- 连续多次跑 `smoke-m1.mjs` 会撞登录 5 次/分钟/IP 的限流（这是契约行为）；隔一分钟再跑。
- 沙箱里 `.\mvnw.cmd` 默认去 `~/.m2` 建目录会被拒；按第 1 节的 `MAVEN_USER_HOME` / `MAVEN_ARGS` 设置即可。
- 上传图片会被统一转正 + 重编码为 JPEG（q85），所以 `GET /api/files/page/{id}` 拿到的不一定是原始字节；去重请用响应里的 `details.hash`（sha256，仅在需要时下发）。
