# 后端第二轮疑问（backend-questions-002）

> 版本：**v1.0**（2026-11-20）｜提问人：后端实现
> 本文档只新增，**不改动** `docs/backend-questions-001.md` 与 `docs/backend-questions-answers-001.md`
> 依据：`docs/api-spec.md` **v1.4**（1354 行）、`docs/backend-guide.md`（依赖 v1.4）、`docs/backend-questions-answers-001.md`（v1.1）
> 行号均为实测物理行号；答复方式同上一轮：`B2: a` 或「全部按建议」

---

## 0. 速查表

| 编号 | 一句话 | 我的建议 | 谁定 |
|---|---|---|---|
| **B1** | 答复里给我的 smoke-m1 流程第 5 步是 `GET /api/sediments?...`，但 **M1 不做沉淀端点** | 换成 `GET /api/files/page/{pageId}` | 你 |
| **B2** | `Idempotency-Key` 在 v1.4 里 §2.6 说「**必带**」、§2.2 说「**建议填**」 | 缺失 → `9001` + `details.fields["Idempotency-Key"]` | 你 |
| **B3** | `JWT_SECRET` 的配置键名：答复写 `glean.security.jwt.secret`，backend-guide §5 写 `glean.jwt.secret` | 用 backend-guide 的 `glean.jwt.secret` | 你 |
| **B4** | 假上游固定返回 3 题 → §8 验收⑥（0 题/超 10 题 → 页级 crop 补题）**无法验证** | 假上游按 `hint` 文本切模式 | 你 |
| **B5** | 建页写 1 条还是 2 条 `llm_call_log`（`VISION` / `SPLIT`） | 一次调用写 1 条 `SPLIT`；crop 识图写 `VISION` | 你 |
| DN-14 | `smoke-m1` 用的题图 | 我程序化生成有效 PNG，**不要你找截图** | 备案 |
| DN-15 | 假上游的 `usage` 数字 | 固定值，只为让 `cost_cny` 可算可验 | 备案 |

**需要你做的（非提问）**：① 回 B1–B5；② 我写完 `demo/docker-compose.yml` 后批准一次 full access 让我跑 `docker compose up -d db`；③ 现在不需要真实 API Key 与真实题图。

---

## 1. 五条疑问

### B1 smoke-m1 第 5 步打的是一个 M1 不存在的端点

`backend-questions-answers-001.md:86` 给的 6 步流程：

```
login → POST /api/pages → POST /api/questions/{id}/solve（SSE 到 done）→ GET /api/jobs/{id} → GET /api/sediments?... → GET /api/questions/{id}
```

第 5 步 `GET /api/sediments?...` 属于 M2（`api-spec` §5.6 沉淀库），M1 不建 `sediment` 表、不实现该端点，脚本会拿到 404 并误判失败。

- **a（建议）** 第 5 步换成 `GET /api/files/page/{pageId}`：断言 `200` + `Content-Type: image/jpeg` + `Cache-Control` 含 `max-age=86400`。这条在同一职责链上（证明「存盘 → 取回」闭环），且是 M1 端点。
- b 保留但标 `SKIP`（脚本里多一条输出 `SKIP: /api/sediments (M2)`，不计入失败）。

### B2 `Idempotency-Key` 到底必不必带

v1.4 内部两处不一致：

| 位置 | 原文 |
|---|---|
| `api-spec.md:68`（§2.2 请求头表） | `Idempotency-Key` ｜ `POST /api/pages` **建议填** |
| `api-spec.md:107`（§2.6 幂等表） | 客户端带 `Idempotency-Key`（建页时**必带**） |

前端确实恒发（`web/src/api/pages.ts:20` 附近，`headers: { 'Idempotency-Key': idempotencyKey }`）。缺的是「不发时后端怎么办」「发了但是空串怎么办」。

- **a（建议）** 视为必填：缺失或空串 → `GLEAN-9001`（400）+ `details.fields["Idempotency-Key"]`，与 §2.6 措辞一致，也不给「同一请求被重复建页」留口子。
- b 视为可选：不发就退化为「无幂等，直接新建页」，不发不报错。

> 选 a 会新增一个 HTTP 层错误分支（9001 已有码，不新增码），但这是 **v1.4 内部措辞打架**导致的，需要你定，我不擅自选。

### B3 JWT 的配置键名

- `backend-questions-answers-001.md:93`：键名 `glean.security.jwt.secret`
- `backend-guide.md` §5 配置清单：`glean.jwt`（`secret` / `issuer` / `access-ttl` / `refresh-ttl` / `bcrypt-strength`）

两者只能留一个，否则 `@ConfigurationProperties` 前缀与文档对不上。

- **a（建议）** 用 backend-guide 的 `glean.jwt.*`（手册未改过该节，处处引用它；只改手册不如照手册走）。`application-local.yml` 里写 `glean.jwt.secret`，≥32 字节，注释 `# dev only`，长度 <32 启动失败（fail-fast）。
- b 采纳答复里的 `glean.security.jwt.*`，则 backend-guide §5 需要由你改一次（还要连带 `@ConfigurationProperties(prefix=...)`）。

### B4 假上游固定 3 题会让验收⑥无法验证

`api-spec` §8 M1 验收第 6 条要求：一页 0 题（`2003`）或超 10 题（`2005`）**仍 201 + `needs_review` + `detectNote`**，随后用 `POST /api/pages/{pageId}/crop` 框出第一题使该页转 `parsed`。假上游（`demo/scripts/fake-upstream.mjs`）若恒返回 3 题，这条路径永远走不到，「软降级 + 补题」就只存在于我自己的单测里。

- **a（建议）** 假上游**按 `hint` 关键词切模式**，三种：
  - `hint` 含 `__empty` → 返回 `{"subject":"MATH","detectNote":"未识别到题目","questions":[]}`
  - `hint` 含 `__toomany` → 返回 12 题 + `detectNote":"已识别 12 题，超过 10 题上限，请框选前 10 题"`
  - 其他 → 返回 3 题正常结果

  约束：只存在于 `demo/scripts/`（开发期假服务），生产代码无 `if`、无配置项、契约无新增字段；`hint` 本来就是契约里的可选字段，不新增参数。
- b 假上游只返回 3 题；验收⑥ 由我手写单测 + 手工 curl 假上游改造版验证（不能进 smoke）。

### B5 建页写 1 条还是 2 条 `llm_call_log`

`backend-guide` §9.6 的写入点表把 `VISION` 与 `SPLIT` 都列进去了（「建页与 crop 后单独识图」），但 P1 只发**一次**视觉调用（同一次调用既识图又拆题，提示词见 §9.1），token 无法干净地拆给两行。

- **a（建议）** 一次调用写 1 条：
  - 建页 / reparse / 页级 crop（含题级 crop 的识图）→ `purpose=SPLIT`
  - 若某天出现「纯 OCR 不带拆题」的调用 → `purpose=VISION`（M1 不会触发）
  - `purpose=VISION` 在 M1 是死码（允许存在，不写行）
- b 写 2 条，token 按 5:5 拆分（`VISION` + `SPLIT`），日志里能看到两条但都是估算值。

---

## 2. 两条备案（不用你回答）

- **DN-14** `smoke-m1` 的 `--image` 缺省 `demo/scripts/fixtures/q1.png` 我**程序化生成**（zlib 写一张 1200×1600 的合法 PNG）。理由：M1 走假上游，像素内容不影响结果；真实数学题截图只在切真 Key 之后才有意义，那时你再给。若坚持现在就要真图，我这条改成「等你放图」。
- **DN-15** 假上游返回的 `usage` 用固定值（`prompt_tokens` 按提示词字符数估、`completion_tokens` 固定 512）。目的：让 `llm_call_log.tokens_in/out` 与 `cost_cny` 在假上游下也能算出非零值，验证计价链路。这些数字不是真实成本。

---

## 3. M1 计划（10 行，等你一句「开工」）

1. 骨架：`pom.xml`（Boot **4.1.2**、`com.glean:glean`、`finalName=glean`、MP 3.5.18 的 boot4-starter + jsqlparser、springdoc 3.2.0、LC4j 1.23.0 + beta33、nimbus-jose-jwt、flyway）+ 包结构 + `GleanProperties` + `TraceIdFilter` + `ErrorCode`/`ApiError` + Jackson/OpenApi/Async 配置。
2. 建表：`V1__init_account.sql`（app_user / refresh_token / idempotency_record）+ `V2__page_question.sql`（page / question / session / message / llm_call_log / async_job）+ `demo/docker-compose.yml`（仅 db，宿主 15432）。
3. 认证 5 端点：register / login / refresh（轮换 + 盗用检测）/ logout / me；登录限流 5 次/分/IP。
4. 上传拆题：`ImageUtil`（魔数→体积→EXIF→长边 4000→JPEG q85→sha256）+ 假上游 + P1 `prompts/split.md` + 建页（201 软降级、幂等重放、`llm_call_log`）。
5. 读取：`GET /api/pages/{id}`、`GET /api/questions/{id}`（含 `latestSessionId`/`sedimentId`）、`GET /api/files/{kind}/{id}`。
6. SSE 求解：P2 `prompts/solve.md` + 事件序 meta→status→delta*→status(selfcheck)→done + 并发闸门（第二个 → `3003`）+ 自检占位（quality 全 null）+ 结束时插真 `async_job` 行。
7. 四条纠错：reparse / merge（含 `confirmDiscard`）/ 页级 crop / 题级 crop + 每次成功后重算 `questionCount`。
8. `GET /api/jobs/{id}`（真行查询，不存在 → `2006`，他人 → `1006`）。
9. 脚本：`demo/scripts/fake-upstream.mjs`、`demo/scripts/smoke-m1.mjs`、`demo/scripts/fixtures/q1.png`。
10. 验收：`.\mvnw.cmd -DskipTests package` → 8080 起服务 → `node demo/scripts/smoke-m1.mjs` 全绿 → 手验 §8 六条 → 写 `demo/DELIVERY.md`（含「给前端的 5 条」）。

---

## 4. 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-11-20 | 首版：B1–B5 + DN-14/15 + M1 计划 |
