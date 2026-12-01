# 第十轮实施核实与剩余收尾（todos-014）

> 版本：**v1.2**（2026-11-26）
> 针对：`docs/agent-todos-013.md`（v1.2）§4 剩余待办
> 契约基线：**api-spec v1.17**（2026-11-25）
> 依据：`docs/backend-todos-013-impl-001.md`、`docs/agent-todos-013-impl-001.md` + 我本轮代码级核实（不采信自述）
> 规则：本文只增不改；口径冲突以本文为新。

---

## 0. 一句话结论

**A60 / A61 / V8 / A62 / B43 五项全部成立**，且我逐条在代码里找到了对应实现。`invalid` 的全链路语义（solve 拦截、skip 幂等、retry 3002、crop 回 pending + 清 `errorMessage`）四条**全部与契约 v1.16 一致**。剩下的是 1 条维护者报表口径、1 条真链路补跑、1 条可选 UI、1 条等额度。

---

## 1. 代码级核实（我逐条查的，不是转述）

### 1.1 A60 方法注入（P2 注入【参考方法】+ `sources[].type="method"`）✅

| 核实点 | 证据 |
|---|---|
| 注入开关有默认值且默认关 | `demo/src/main/java/com/glean/config/GleanProperties.java` 的 `Ai` 内 `MethodInjection methodInjection = new MethodInjection()`，`enabled=false` |
| yml 显式声明 | `demo/src/main/resources/application.yml` 的 `glean.ai.method-injection.enabled: false` |
| 注入条数上限 2 | `demo/src/main/java/com/glean/service/SolveService.java:41` `METHOD_INJECTION_LIMIT = 2` |
| 开关关时不取数 | 同文件 `:143` 三元表达式，关时 `List.of()` |
| 提示词第四段可省略 | `SolveOrchestrator.buildPrompt` 增【参考方法】段，空列表整段省略 |
| 取数只认 assumed + verified | `demo/src/main/java/com/glean/mapper/PublicQuestionMapper.java:25` `coalesce(pq.provenance->>'verifiedBy','assumed') IN ('assumed','verified')`、`:26` `verified` 优先排序 |
| 写 `sources` | `SolveService.saveRefs` 写 `[{type:"method",id,title:code,used:false}]` |

**A59 的取数口径与设计文档的冲突已按 D1 收敛**：`docs/method-layer-injection-001.md` §2.2 写的「只取 verified」已被实现推翻（40 题全 `assumed` 时等于永远 0 条）。**以 D1 为准：`assumed + verified`，`verified` 优先。**

### 1.2 jsonb 写入必须显式转型 ✅（踩过坑，已修）

`demo/src/main/java/com/glean/service/SolvePersistence.java:237` 注释即「必须用 setSql 显式 ::jsonb 转型」，`:243` `setSql("quality = {0}::jsonb", qualityJson)`、`:251` `setSql("refs = {0}::jsonb", refsJson)`。

教训（已入项目记忆）：Wrapper 的 `.set()` 会把 jsonb 参数绑成 `varchar` → PG 直接 500；`updateById` 走 TypeHandler 才安全。

### 1.3 A61 开关 ✅

见 1.1。判据成立：关闭时 `sources=[]`、提示词无【参考方法】段、取数不触发——与未接线时逐字一致。

### 1.4 V8 / V9 迁移 ✅（V9 是关键补充）

| 迁移 | 内容 | 为什么必须有 |
|---|---|---|
| `V8__methods_update_001.sql`（8557B） | 7 条幂等 UPDATE（Q-02/03/10/15/17/27/31），正文取自 `docs/public-library/sql/methods-update-001.generated.sql` | 方法摘要补强；用新版本号而非改写已应用的 V5（口径 36） |
| `V9__question_invalid_state.sql`（688B） | `DROP CONSTRAINT IF EXISTS question_solve_state_check` → 重建为六值 `('pending','running','done','skipped','failed','invalid')` + `COMMENT ON COLUMN` | **V2 里 `solve_state` 有 CHECK 约束，只改 Java 枚举与契约会导致真机写入即 500。这条不修，A62 全盘失效** |

> 这正是我记过的教训：**枚举加值必须同时新增一条「DROP CONSTRAINT + ADD CONSTRAINT」迁移**。后端这次做对了。

### 1.5 A62：`solvable=false` → 题目 `invalid` ✅（五处语义逐条对上）

| 契约 §4.3 / §5.2 要求 | 实现证据 |
|---|---|
| `running→invalid`，不经 `done` | `demo/src/main/java/com/glean/service/SolvePersistence.java:214-225`（注释明写「不经过 done」，`message` 仍照常 `done`，`question.setSolveState("invalid")`） |
| 置 `solveState` + 可展示 `errorMessage` | `demo/src/main/java/com/glean/service/SedimentPipeline.java:459-468` `markInvalid`：`set(SolveState,"invalid")` + `set(ErrorMessage,"题面疑似不完整（未入库）：可重新框选/重拍，或放弃这题")` |
| 不写 `sediment`、job 结果标 `invalid` | `SedimentPipeline.java:175-182`：`markInvalid(question)` → `finish(job,"done", {"sedimentId":null,"status":"invalid","gatePassed":false}, null)` → `return`（后面闸门与落库全部跳过） |
| `solve` 对 `invalid` 拒绝 | `demo/src/main/java/com/glean/service/SolveService.java:87-88` 显式判 `"invalid".equals(getSolveState())` |
| `retry` 对 `invalid` 返 3002 | `demo/src/main/java/com/glean/service/PageService.java:663-664` |
| `skip` 对 `invalid` 幂等成功 | `PageService.java:643` 注释「invalid 题『放弃』是幂等成功（继续走下面的置 skipped）」 |
| `crop` 把 `invalid` 拉回 `pending` | `PageService.java:409-413`：置回 `"pending"` **并 `setErrorMessage(null)`** |

`errorMessage` 在 crop 时被清空这条是**我特意查的**：否则换完题面还会挂着一句「题面疑似不完整」，属典型残留 bug。实现正确。

### 1.6 B43 前端 `invalid` 态 ✅（但验收方式是拦截式）

`agent-todos-013-impl-001.md` 记录：`types.ts:12` `SolveState` 加 `'invalid'`；`useSolveQueue.ts` 新增 `solvableCount`（进度分母排除 invalid）、`run()` 跳过三类终态、`retryOne()` 对 invalid 本地拦下不发请求；`PageResultPanel.vue` 增「题面作废」标签 + 说明块 + 按钮改「换题面 / 放弃这题」；`SolveView.vue` 增作废提示卡且不显示「开始解答」。`web/.tmp/ui-b43.mjs` 12/12 PASS。

**但它是 `page.route` 拦截式验收**——文档自己写明了原因：当时 `15432` 未起、`docker` API 拒连，后端起不来。**这个前提现在不成立了**（见 §2.3）。

---

## 2. 三处你需要知道的事

### 2.1 `usage/summary` 的默认窗口是「代码向契约靠拢」，不是新偏差

后端顺手把 `ObservabilityService` 的默认窗口从「近 7 天」改成 `minusDays(29)`（近 30 天）。契约 `docs/api-spec.md:1008` 一直写的就是「默认近 30 天」——**原实现才是偏差，这次是修好**。无需改契约，历史报表口径以契约 :1008 为准。

### 2.2 `errorMessage` 被复用于 `invalid` 的可操作提示，与前端本地文案是同义两处

- 后端：`SedimentPipeline.java:464` 写入「题面疑似不完整（未入库）：可重新框选/重拍，或放弃这题」
- 前端：`web/src/utils/copy.ts` 的 `invalidNote` 写的是自己的中文说明，**并没有用服务端 `errorMessage`**

两处都是确定文案、目前不会漂移，但**两个来源迟早会不一致**。定一条口径（见 §4 口径 49）：invalid 的说明文案**以 `copy.ts` 为准**，服务端 `errorMessage` 只作兜底（万一前端拿不到 copy 时展示）。

### 2.3 真链路环境现在可用，B43 的「拦截式」可以升级为真跑

本轮实测：`127.0.0.1:15432`（Postgres）**True**、`:8080`（后端）**True**、`:8000`（假上游）**True**。

所以「只能用 `page.route` 造样本」已经不成立。真链路补跑需要的东西也都齐了：`demo/scripts/fake-upstream.mjs` 已加 `FAKE_SOLVE_ESCAPE=1`（P2 正文声称条件不足）与 `FAKE_SOLVABLE`（复核判定），前端也备了 `web/.tmp/fake-solvable.mjs`。→ 新待办 **B44**。

---

## 3. 剩余待办（四项，全部不阻塞彼此）

| 编号 | 归属 | 事项 | 判据 |
|---|---|---|---|
| **M1** | 公共库维护者 | `docs/public-library/tools/verify.mjs:283` 的「可注入条数」仍按 `verifiedBy === 'verified'` 计数，D1 后口径是 `assumed + verified` → 常年显示 0% | 跑一次脚本，**汇总行 `:284`** 打印「可注入」= **40/40** 而非 0/40，10 项检查仍全 PASS。**判定在 `:283-284` 的汇总行，不在检查 ⑨**（⑨ 只管长度，见 §5.3） |
| **B44** | 前端 | `invalid` 全链路真跑（替换 B43 的拦截式验收）——**执行清单见 §5.2** | ① 假上游 `FAKE_SOLVE_ESCAPE=1` 且**不设** `FAKE_SOLVABLE` → `GET /api/questions/{id}` 得 `solveState=invalid`、`errorMessage` 非空、`job.result.status=invalid`、`sedimentId=null`；② 详情页显示作废卡、无「开始解答」；③ 题级 crop 后回 `pending` 且 `errorMessage` 变 `null`（再解应成功）；④ `skip` 得 200；⑤ `retry` 得 409 `GLEAN-3002`；⑥ 批量解答不调作废题、进度分母不含它 |
| **B42** | 前端（**待你裁决**，见 §5） | 前端目前**完全没有消费 `sources`**（`web/src` 里 `sources` 零命中）→ A60 注入的方法用户看不见 | 取决于裁决 |
| **A41** | 后端 | 价目表按百炼真实账单校准 | 仍等免费额度用尽；期间 `warn-threshold-cny-per-user-day` 保持 100.00 不调低 |

另：**B40**（流式结束后突出 `## 最终答案`）仍是可选未做项，不列入本轮出口判据。

---

## 4. 本轮新增口径

| 编号 | 口径 |
|---|---|
| **48** | **代码向契约靠拢不算变更**：发现实现与契约不一致时，先判「谁错」。契约对 → 改代码，不升契约版本；契约错（如 v1.10 的 `version` 来源、v1.13 的待定区形状）→ 改契约并升版本。`usage/summary` 窗口属前者 |
| **49** | **`invalid` 的说明文案以 `copy.ts` 为准**，服务端 `errorMessage` 只作兜底；后端必须保证 crop 成功后 `errorMessage` 置 `null`（`PageService.java:412` 已实现，属回归判据） |
| **50** | **`invalid` 不是失败态**：不写沉淀、不产生可复习条目、不进 `sedimentCount`；仍计入页面 `questionCount`，但不计入「待解答题数」（前端分母用 `solvableCount`） |

---

## 5. 需要你裁决的一件事（B42）

现状：A60 已经把公共库的方法注入进 P2，`sources` 落在消息上（`type="method"`），但**前端没有任何地方展示 `sources`**。也就是说：注入有没有生效，用户完全看不到（只有日志和 trace 接口能查）。

PRD §4-M15 要求「来源可查」，所以「完全不展示」严格说是个缺口；但做一个完整 trace 面板又明显超出一期范围（PRD 同时明确不做成本/额度面板）。

三选一（我建议 B）：

- **A：不做展示**。方法注入当作隐式增强，`sources` 只供 trace 接口与日志排查。代价最小，但「来源可查」只对开发者可查。
- **B（推荐）：在解题结果下方加一行极简来源**，形如「参考方法：链式法则、中值定理（未复核）」+ 可点展开；数据取 `GET /api/trace/messages/{id}` 的 `sources`（**契约已有，无需升版本**），无 `sources` 时整行不渲染。
- **C：只在内测页展示**（新开 `/debug/trace` 之类），正式界面不出现。适合「先验证效果、暂不对外」。

---

## 5.1 B42 已定（v1.1 追加，不改写上文）

**裁决：B** —— 解题结果下方加一行极简来源。（你 2026-11-25 选定）

### 5.1.1 先补的契约（已完成，api-spec v1.17）

原契约有两个真实缺口，A60 落地后暴露出来：

| 缺口 | 修法 |
|---|---|
| §3.7 `refs.type` 枚举只写 `publicQuestion`/`knowledgePoint`/`sediment`，**没有 `method`** | 补 `method`，并明确 `title` 用知识点 `code`、补 `used` 键 |
| §5.9 `GET /api/trace/messages/{id}` 的 `sources[]` 示例无 `method`，且 `quality` 示例还写着四项 `true`（实际恒 `null`） | 补 `method` 示例与语义；示例改为当前真实取值 |

→ `docs/api-spec.md` 已升 **v1.17**，B/C 两份手册版本行同步。**B42 不需要再改契约。**

### 5.1.2 B42 具体化（可直接派给前端）

**取数**：`messageId` 来自 SSE `done.messageId` → 调 `GET /api/trace/messages/{messageId}` → 取 `sources` 里 `type === 'method'` 的项。

**渲染**：解题正文下方一行，形如

> 参考方法：链式法则、中值定理（未复核）

- 列表项文案用 `title`（即知识点 `code`，如 `MATH.CALC.DIFF.CHAIN`）；若能解析出末段更友好的名字可展示末段，但**必须保留 `code` 可查**（`el-tooltip` 或展开区）；
- 结尾固定标「未复核」（口径 43：方法层按默认采信入库）；
- 条数 1–2 条，超过不折叠（后端上限 2）。

**边界（缺一不算过）**：

1. `sources` 为空数组 / 无 `method` 项 → **整行不渲染**（不显示「无参考方法」）；
2. 接口失败（4xx/5xx/网络）→ **静默不渲染**，不弹错、不阻塞正文；
3. **异步加载、不得阻塞**：正文流结束后才发请求，不进入 SSE 帧处理路径；
4. **按 `messageId` 缓存**，重复进入同一消息不重复请求；
5. 忽略其余 `type`（`publicQuestion`/`sediment`/`knowledgePoint`）——本行只展示方法层，避免一期做全量来源面板。

**验收判据**：

- 注入开（`glean.ai.method-injection.enabled=true`）→ 一行出现且含 2 条 `code` +「未复核」；
- 注入关（默认）→ 整行不出现、**不发那次请求**（可在 Network 里确认）；
- 断网/接口 500 → 正文正常、无错误提示、无一行空白；
- `npm run typecheck` / `check:copy` / `build` 全绿。

> 注：`sources` 目前**没有任何前端消费者**（`web/src` 里零命中），所以这是首个消费点；不要顺手把它做成 trace 面板（PRD §4-M15 明确不做成本/额度面板，完整 trace 留到二期）。

---

## 5.2 B44 具体执行清单（v1.2 追加，可直接派给前端）

目标：把 B43 的**拦截式**验收换成**真链路**——让后端自己把题置 `invalid`，前端照真实状态渲染。

### 5.2.1 环境（已实测可用，不必再造）

| 组件 | 状态 | 说明 |
|---|---|---|
| Postgres | `127.0.0.1:15432` **在跑** | schema 已到 9（`question_solve_state_check` 已是六值） |
| 后端 | `127.0.0.1:8080` **在跑** | 必须是 `local` profile（`application-local.yml` 把两家 base-url 都指到 `http://127.0.0.1:8000/v1`） |
| 假上游 | `127.0.0.1:8000` **在跑** | 需要按 5.2.2 换参数**重启** |
| 前端 | 5173 | `web/.env.local` 必须 `VITE_USE_MOCK=false`（走 8080 代理） |

### 5.2.2 造 `invalid` 的唯一正确开关组合

```powershell
# 先停掉现有 8000 上的假上游，再这样重启：
$env:FAKE_SOLVE_ESCAPE='1'     # P2 正文声称「条件不足」→ 触发可解性复核
# 不要设 FAKE_SOLVABLE（默认非 'true' → 复核判 solvable=false → 本题 invalid）
node demo/scripts/fake-upstream.mjs --port 8000
```

三个开关的确切位置与语义（`demo/scripts/fake-upstream.mjs`）：

- `:228` `content = process.env.FAKE_SOLVE_ESCAPE === '1' ? SOLVE_ANSWER_ESCAPE : SOLVE_ANSWER` —— 决定 P2 正文是否出现逃生舱措辞；
- `:30` `solvable: process.env.FAKE_SOLVABLE === 'true'` —— **默认 false**，所以只要触发复核就判「题面不足」；
- 反例（要走「五行 + 落 draft」那条路）：`FAKE_SOLVE_ESCAPE=1` **且** `FAKE_SOLVABLE=true`。

> 端口只能靠 `--port` 或 `FAKE_UPSTREAM_PORT`；写 `node ...mjs 8000` 这种位置参数会被忽略、去抢默认 8000 并报 `EADDRINUSE`。

### 5.2.3 接口侧 5 步断言

1. **建页 + 求解**：正常上传题图 → 逐题解题 → SSE 跑完。断言 `done.jobId` **非空**（`invalid` 在抽取阶段判定，求解流本身仍会 `done`）。
2. **轮询 job**：`GET /api/jobs/{jobId}` 到终态。断言 `status=done`、`result.status="invalid"`、`result.sedimentId=null`、`result.gatePassed=false`。
3. **查题目**：`GET /api/questions/{questionId}`。断言 `solveState="invalid"`、`errorMessage` 非空（后端原句「题面疑似不完整（未入库）：可重新框选/重拍，或放弃这题」）。
4. **确认没落沉淀**：`GET /api/sediments?page=1&size=20` 里没有该题的沉淀；`GET /api/library/tree` 相关知识点 `sedimentCount` 不变。
5. **两条出路都验**：
   - **换题面**：`POST /api/questions/{id}/crop`（真框一块可识别区域）→ 断言 `solveState` 回 `pending`、`errorMessage` 变 `null`；把假上游恢复成**不带** `FAKE_SOLVE_ESCAPE` 重启后重解 → 断言跑到 `done` 且这次**有**沉淀。
   - **放弃这题**：对另一道 `invalid` 题 `POST /api/questions/{id}/skip` → 200 → `solveState="skipped"`；再 `POST /api/questions/{id}/retry` → **409 `GLEAN-3002`**。

### 5.2.4 UI 断言（真链路版）

- 工作台题目卡：`题面作废` 标签（warning 色）+ 说明块 + 按钮「换题面 / 放弃这题」，**无「拆分」**；
- 进度分母**不含**作废题（1 题作废 + 2 题正常 → 显示 `0/2`）；
- 批量「全部解答」**不调**作废题的 `solve`（Network 里没有该 id 的 POST）；
- 解题详情页：橙底作废卡、**无「开始解答」**；「换题面」回工作台并打开框选；「放弃这题」调 `skip` 后变「已跳过」；
- **换题面成功后 `errorMessage` 必须消失**（最容易漏的一条断言；后端 `PageService.java:412` 已清，属回归项）；
- 无 pageerror。

### 5.2.5 收尾

测试会留下 `invalid` 题。结束时用 `POST .../skip` 置 `skipped`（**不要 DELETE**，避免动 `question_count`）。截图存 `web/.tmp/shots/b44-*.png`。

---

## 5.3 M1 具体改什么（v1.2 追加，可直接派给公共库维护者）

一个文件、两行、纯报表口径，**不动任何检查逻辑**。文件：`docs/public-library/tools/verify.mjs`（286 行）。

**第 283 行**（现状）：
```js
const injectableN = qs.filter((q) => q.method_md && q.method_md.trim() && JSON.parse(q.provenance).verifiedBy === 'verified').length;
```
**改为**（与后端 `PublicQuestionMapper.java:25` 口径一致：`assumed` 与 `verified` 都可注入）：
```js
const injectableN = qs.filter((q) => q.method_md && q.method_md.trim()
  && ['assumed', 'verified'].includes(JSON.parse(q.provenance).verifiedBy)).length;
```

**第 284 行**（文案也要改，否则数字对了说明还是错的）：把「可注入（方法非空且 verified）」改成「可注入（方法非空且 assumed/verified）」。

**判据**：`node docs/public-library/tools/verify.mjs` → 汇总行打印「可注入（方法非空且 assumed/verified）**40/40**」，10 项检查仍全 PASS，退出码 0。

**两处明确不要动**：
1. **检查 ⑨**（`:250-264`）判的是「`method_md` 非空且 ≤300 字、`pitfalls_md` ≤120 字」——与 `verifiedBy` 无关，改了就改坏判据；
2. **检查 ④**（`:118-130`）判 `provenance` 五键齐全且 `verifiedBy ∈ {assumed, verified}`——已经正确。

> 为什么必须改：D1 已裁定注入取数为 `assumed + verified`（40 题全是 `assumed`），报表却仍按 `verified` 统计 → 会持续输出 0%，下一个人看到会误判「方法层一条都注入不了」而去白补数据。

---

## 6. 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-11-25 | 首版：核实 A60/A61/V8/A62/B43 五项（带代码行号）、记三处需知（usage 窗口属代码对齐、`errorMessage` 双来源、真链路已可用）、剩余四项（M1/B44/B42 待裁决/A41）、口径 48–50 |
| v1.1 | 2026-11-25 | 追加 §5.1：B42 裁决为 **B**（解题结果下方一行极简来源）。前置契约升 **v1.17**（`refs.type` 补 `method`、trace 的 `sources` 补 `method` 语义与示例、`quality` 示例改为真实取值）；§5.1.2 给可直接派发的实现要件与 4 条验收判据。剩余待办随之收敛为 M1 / B42 / B44 / A41 |
| v1.2 | 2026-11-26 | 追加 §5.2 **B44 执行清单**（环境实况、`FAKE_SOLVE_ESCAPE`/`FAKE_SOLVABLE` 唯一正确组合、5 步接口断言、5 条 UI 断言、收尾方式）与 §5.3 **M1 精确改法**（`verify.mjs:283`/`:284` 前后对照 + 两处不要动）。**勘误**：v1.0/v1.1 说「⑨ 报可注入条数」有误——⑨ 只管长度，可注入条数打印在 `:284` 汇总行 |
