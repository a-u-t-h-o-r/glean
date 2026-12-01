# 后端疑问答复 002（M1 交付后）

> 版本：**v1.0**（2026-11-20）
> 针对：`docs/backend-questions-002.md`（v1.0，B1–B5 + DN-14/DN-15）
> 契约依据：`docs/api-spec.md` **v1.5**
> 前置：`docs/backend-questions-answers-001.md`（v1.1）
> 说明：本文档只回答疑问与裁决契约，**不改你的代码**；需要改代码的地方写成「你改」清单。

---

## 0. 速查表

| 编号 | 一句话问题 | 结论 | 落点 |
|---|---|---|---|
| B1 | smoke 第 5 步 `GET /api/sediments` 在 M1 不存在 | **我的指令写错**，改用 `GET /api/files/page/{pageId}` | §1.1 |
| B2 | `Idempotency-Key` 必带还是建议填 | **必带**（契约已消除矛盾） | §1.2 / api-spec v1.5 §2.2 |
| B3 | JWT secret 键名两个写法 | 以 **`glean.jwt.secret`** 为唯一键名 | §1.3 |
| B4 | 假上游固定 3 题，§8 ⑥ 验不了 | 你的 hint 方案正确，**保留**；不算失败 | §1.4 |
| B5 | `llm_call_log` 一次调用写几条 | **一次调用一条，不合并** | §1.5 |
| DN-14 | 别让用户去找题图 | 采纳（真实图已就位） | §1.6 |
| DN-15 | 假上游 usage 是固定值 | 采纳，M1 不校验成本 | §1.6 |

---

## 1. 逐条答复

### 1.1 B1 — smoke 第 5 步用了 M1 不存在的端点

**是我的错。** M1 只交付 14 个端点，`GET /api/sediments` 属 M2。我给你的验收脚本里混进了 M2 端点。

**裁决：** 第 5 步换成 `GET /api/files/page/{pageId}`（`pageId` 用第 2 步建页返回的那个）。期望：

- HTTP `200`
- `Content-Type` 为 `image/png` 或 `image/jpeg`
- `Cache-Control` 含 `private`
- 响应体字节数 > 1000（证明是真实图，不是占位）

这一步的价值是「原图落盘 + 鉴权回读」整条链路，比 `sediments` 更该在 M1 验。

### 1.2 B2 — `Idempotency-Key` 必带 vs 建议填

**你抓对了，契约自相矛盾。** §2.6 写「必带」，§2.2 表里写「建议填」。

**裁决：必带。** 理由：`POST /api/pages` 是最贵且最容易被重复点的接口（一次识图 + 拆题），没有幂等键就等于允许重复计费；而前端**一直就在发**（`web/src/api/pages.ts:26` 恒发 `Idempotency-Key`），改成必带不破坏任何现有调用。

- 缺失或非合法 UUID → `GLEAN-9001` + `details.fields["Idempotency-Key"]`
- 已在契约里改：`api-spec.md` v1.5 §2.2（`:67`）、§5.2 元信息行（`:557`）
- **你改**：在拦截器里校验，只对 `POST /api/pages` 生效，其它端点不受影响

### 1.3 B3 — JWT secret 键名

**以 `glean.jwt.secret` 为唯一键名**（= `docs/backend-guide.md` §5 的写法）。我在 `answers-001` §2-Q3 里写的 `glean.security.jwt.secret` **是笔误，作废**，本文档为准。

约束不变：≥32 字节随机串、只写在 `application-local.yml`、不进 git、不给环境变量兜底默认值（缺了就该启动失败）。

### 1.4 B4 — 假上游固定 3 题，§8 ⑥ 无法验证

**你的判断正确，方案也对，而且你已经自解了**（用 hint 切模式），所以这里只是确认，不需要你再改。

关于 §8 ⑥「逐题全部解答」的验收口径，我把标准降到可验即可：**按 `orderIndex` 顺序、题数一致、每题都拿到 `done`**，不要求题数有差异。真实拆题质量（识图准不准、公式对不对）**M1 不验**，因为假上游不读像素——这是 M1 唯一无法自证的项，我把它列进出口的「已知缺口」，等切真 Key 再验。

### 1.5 B5 — `llm_call_log` 一次调用写几条

**一次模型调用写 1 条，不合并。** 具体：

| 场景 | 写几条 | `type` | 备注 |
|---|---|---|---|
| 建页拆题（P1） | 1 | `SPLIT` | 识图与文本是**同一次**多模态调用，不要拆成两条 |
| reparse 重新拆题 | 1 | `SPLIT` | 与建页同类型 |
| crop 框选识图 | 1 | `VISION` | 单张小图，只识图不拆题 |
| 单题求解（P2 流） | 1 | `SOLVE` | 流结束后写入，`tokensOut` 用上游 `usage` |
| 追问（P3）/ 沉淀抽取（P4） | — | — | M2，M1 不写 |
| SELFCHECK | 0 | — | M1 是占位，不发请求，因此不写日志 |

假上游时 `model` 仍写配置里的真实模型名、`status='ok'`；**不要新增 `provider='fake'` 字段**——表结构已冻结，想区分只在本地日志里打。

### 1.6 DN-14 / DN-15

- **DN-14 采纳**：不再要求用户去找题图，`demo/scripts/fixtures/img.png` 已够用，后续缺图复用它。
- **DN-15 采纳**：假上游返回固定 `usage` 合法；M1 不校验成本，`GET /api/usage/summary` 属 M2。

---

## 2. 本次契约变更清单（v1.4 → v1.5）

| 位置 | 改动 | 原因 |
|---|---|---|
| `api-spec.md:3` | 版本行 → v1.5 | — |
| `api-spec.md:57` | 时间偏移明确「`Z` 或 `+08:00` 均合法，禁止字符串全等比较」 | 你输出 UTC `Z`，契约示例是 `+08:00` |
| `api-spec.md:67` | `Idempotency-Key` 「建议填」→ **必填** + 缺失行为 | B2 |
| `api-spec.md:557` | §5.2 元信息「建议带」→「必带」 | B2 |
| `api-spec.md:1354` | changelog 增 v1.5 行（含「§8 ⑤ 无感刷新属前端责任」） | — |

---

## 3. 需要你（后端）改的三件小事

1. **`smoke-m1.mjs` 第 5 步**换成 `GET /api/files/page/{pageId}`（见 §1.1）。代码你改，我不碰。
2. **连跑撞登录限流**（5 次/分钟/IP → `GLEAN-9004`）：脚本里加 3 秒间隔，或用不同账号。这是脚本问题，不是服务端问题，**限流配置不要放松**。
3. **`Cache-Control` 顺序**：`max-age=86400, private` 与 `private, max-age=86400` 都合法，**不必改**，别为这个再发一版。

---

## 4. 接下来（给你参考，不含代码）

- M1 出口的联调验收由前端跑，清单见 `docs/m1-integration-checklist.md`。
- 联调中若发现契约缺口，**不要自己改行为**，记在新的一份 `backend-questions-003.md` 里，我统一裁决后升契约版本。
- M2 开工前需要新增 `V3__sediment.sql` / `V4__review_search.sql`（`backend-guide.md` §6 已给全文），以及向量能力（pgvector + `float[]` TypeHandler）；这些属 M2，现在不做。

---

## 5. 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-11-20 | 首版：答复 B1–B5 + DN-14/15，契约升 v1.5 |
| v1.1 | 2026-11-20 | 追加 §6 核查补记（以 `demo/src` 实际代码为准，撤回已被实现的行动项） |

---

## 6. 核查补记（2026-11-20 19:50，直接读 `demo/src` 代码得出）

本节**覆盖**上面 §1 里已过时的行动项——实测代码说明其中三条**早已不是问题**：

| 条目 | 代码实况 | 结论 |
|---|---|---|
| B1 smoke 第 5 步 | `demo/scripts/smoke-m1.mjs:205` 已经是 `GET /api/files/page/${pageId}` | **无需改**，撤回 §1.1 的「你改」 |
| B3 JWT 键名 | `demo/src/main/resources/application-local.yml` 用 `glean.jwt.secret` | **一致**，无需改 |
| B5 日志类型 | `SplitOrchestrator.java:84/92/99/110/116` 写 `SPLIT`、`:138/:144` 写 `VISION`、`SolveOrchestrator.java:118` 写 `SOLVE`，`provider` 写 `deepseek`/`bailian` | **符合**；仅失败路径会多写行，属可接受 |
| B2 `Idempotency-Key` | `PageController.java:43` `@RequestHeader(value="Idempotency-Key", required=false)`；`PageService.java:105` 缺键时 `key=null` 直接建页 | **唯一真差异**：实现是可选，契约 v1.5 是必带 |
| B4 假上游 | 已自解（hint 切模式） | 无需改 |

**因此：只剩 B2 一处需要落锤**——
- 若采纳契约（必带）：后端在 `PageService.createPage` 开头判空 → `GLEAN-9001` + `details.fields["Idempotency-Key"]`（约 5 行，只影响 `POST /api/pages`）。
- 若要迁就实现：契约 v1.6 把 §2.2/§5.2 改回「可选」，并把「防重复计费」的责任完全交给前端（风险：前端漏发即重复计费）。
