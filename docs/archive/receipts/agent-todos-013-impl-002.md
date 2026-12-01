# todos-013 前端实施记录 002（B42 参考方法行 + B44 真链路）

- 针对：用户 2026-11-25 派发的 **B42**（参考方法行）与 **B44**（invalid 态真链路复核）
- 只新增，不改写 `docs/agent-todos-013*.md` 与 `frontend-todos-*`
- 契约基线：api-spec **v1.16**

## 0. 结论表

| 项 | 状态 | 依据 |
|---|---|---|
| **B42** 参考方法行 | **完成** | 拦截式 17/17 + **真链路 5/5** |
| **B44** invalid 真链路 | **完成** | API 四条契约行为 + UI 11/11，全部真实后端 |
| B40（最终答案突出） | 未做 | 文档列为可选 P1，未派发 |

## 1. 契约与后端事实（决定了实现形态）

| 事实 | 出处 |
|---|---|
| `GET /api/trace/messages/{id}` → `{messageId, model, tokensIn, tokensOut, latencyMs, sources, quality}` | `demo/src/main/java/com/glean/domain/dto/TraceMessageResponse.java` |
| `sources[]` 里方法层的形状是 `{type:"method", id, title(知识点 code), used:false}` | `SolveService.java:268` 注释 |
| 注入开关关闭时后端 `methods = List.of()`，`sources` 里就没有 method 项 | `SolveService.java:142` |
| 同一份 refs **也写入 assistant 消息的 `refs`** | `SolveService.java:268` + `SessionMessage.refs` |
| `done` 帧只带 `messageId/usage/jobId`，**不带方法条数** | `SolveService.java:178` 之后 |
| `/api/meta/enums` 只回枚举与 labels，**没有注入开关字段** | `ObservabilityController` |

结论：前端无法在零请求的前提下知道开关状态 → 采用「有 refs 就走 refs（零请求）；没 refs 才探一次 trace，第一次探空即认为开关关闭，本次会话不再探」。

## 2. B42 代码清单

| 文件 | 改动 |
|---|---|
| `web/src/api/trace.ts`（新） | `TraceSource{type,id?,title?,used?}`、`MessageTrace{...sources:TraceSource[]|null...}`、`getMessageTrace(id)` |
| `web/src/composables/useMethodRefs.ts`（新） | `methodRefsFromMessageRefs(refs)`（只取 `type==='method'`，零请求）、`loadMethodRefs(messageId)`（模块级 cache + `injectionSeenOff` + **`enqueue()` 串行化**）、`clearMethodRefsCache()`、`MAX_ITEMS=2` |
| `web/src/components/MethodRefsLine.vue`（新） | props `{messageId, refs?}`；`refs !== undefined` 时只信 refs（空数组=不请求）；渲染「参考方法： A、B（未复核）」，完整 code 放 `title` |
| `web/src/composables/useSolveQueue.ts` | `QueueItem.messageId`，`onDone` 里记下 `payload.messageId` |
| `web/src/components/PageResultPanel.vue` | 答案块尾部插 `<MethodRefsLine :message-id="..." />`（仅 `state==='done'`） |
| `web/src/views/SolveView.vue` | 每条答案后插 `<MethodRefsLine :message-id="item.id" :refs="item.refs" />`（走 refs，零请求） |
| `web/src/utils/copy.ts` | `methodRefsPrefix/Sep/Suffix`（「参考方法：」「、」「（未复核）」） |

**串行化那一步是必须的**：两条消息几乎同时完成时，第二条的探测会抢在第一条结论之前发出，导致注入关闭时每会话探 2 次而不是 1 次（拦截用例第一次就是这条挂了，加 `enqueue()` 后转绿）。

## 3. 验收

### 3.1 B42 拦截式（`web/.tmp/ui-b42b.mjs`，17/17 PASS）

| 用例 | 断言 |
|---|---|
| 注入开 | 出现「参考方法： CHAIN、MEAN（未复核）」；只含 method（publicQuestion 项被过滤）；完整 code 在 `title`；`trace=2 solve=2`（每题 1 次） |
| trace 500 | 不渲染空白行、不弹错误、正文正常 |
| 注入关 | 整行不渲染；**两题只探 1 次**（`trace=1 solve=2`） |
| 详情页 | 用 `message.refs` 渲染 `LHOSPITAL`，`trace=0` |

截图：`web/.tmp/shots/b42-method-refs.png`、`b42-inject-off.png`。

### 3.2 B42 真链路（后端 `--glean.ai.method-injection.enabled=true`）

| 检查 | 实测 |
|---|---|
| trace 原始响应 | `sources=[{"id":1,"type":"method","used":false,"title":"MATH.CALC.LIMIT.EQUIV"},{"id":2,"type":"method","used":false,"title":"MATH.CALC.LIMIT.EX..."}]` |
| 工作台 UI（`web/.tmp/ui-b42-real.mjs`，5/5） | 3 道题各自一行「参考方法： EQUIV、EXPECT（未复核）」；带「未复核」；每行 ≤2 条；无 pageerror；`trace=3`（每题 1 次，符合预期） |

截图：`web/.tmp/shots/b42-real-workbench.png`。

### 3.3 B44 真链路（`web/.tmp/probe-b44.mjs` + `ui-b44.mjs`）

| 契约行为 | 实测 |
|---|---|
| 复核判定题面不足 → `invalid` | `question after solveState= invalid` |
| `done.jobId` 为 `null`（不产 job） | `done {"messageId":171,...,"jobId":null}` |
| 不产生沉淀 | 待定区 `total 0` |
| crop 换题面 → 回 `pending` | `crop 201 … "solveState":"pending"` |
| UI | 11/11：橙标「题面作废」、说明块、无「开始解答」、「换题面 / 放弃这题」、放弃后 `skipped` |

截图：`web/.tmp/shots/b44-real-workbench.png`、`b44-real-invalid-detail.png`。

## 4. 闸门

`npm run typecheck` exit 0 · `npm run check:copy`「无裸中文、无禁词」exit 0 · `npm run build` `✓ built in 5.56s`
（`index-Bn-Ea6rv.js` 1,098.26 kB / gzip 364.20 kB；`MarkdownView` 418.21 kB；`WorkbenchView` 31.30 kB）

## 5. 已知约束（建议转后端/契约）

1. **开关不可探测**：注入关时前台仍会发 **1 次** trace（每会话）。彻底做到 0 次需要后端在 `/api/meta/enums` 暴露 `features.methodInjection`，或在 `done` 帧带方法条数。现状已把成本压到「每会话 1 次」。
2. **`sources[].title` 是知识点 code**（如 `MATH.CALC.LIMIT.EQUIV`），前端只显示末段（`EQUIV`），完整值在 `title` 悬浮里。
3. `MAX_ITEMS=2` 与后端 `METHOD_INJECTION_LIMIT` 对齐；若后端调大，前端需同步。

## 6. 复跑命令

```powershell
# 1) 假上游（普通模式，允许正常解题）
node demo/scripts/fake-upstream.mjs --port 8000
# 2) 后端：必须 local,local-fake（只 local 会打真 dashscope 超时）
java -jar target/glean.jar --spring.profiles.active=local,local-fake --server.port=8080 --glean.ai.method-injection.enabled=true
# 3) 前端
cd web; $env:VITE_USE_MOCK='false'; npm run dev
# 4) 验收
node web/.tmp/ui-b42b.mjs        # 拦截式 17 条
node web/.tmp/ui-b42-real.mjs    # 真链路 5 条（需前三条命令）
node web/.tmp/ui-b44.mjs         # invalid 真链路 11 条（假上游需 FAKE_SOLVE_ESCAPE=1 FAKE_SOLVABLE=false）
```
