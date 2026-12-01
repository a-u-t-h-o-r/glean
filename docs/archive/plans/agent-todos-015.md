# 第十一轮核实：B42 / B44 / M1 收尾（todos-015）

> 版本：**v1.0**（2026-11-26）
> 针对：`docs/agent-todos-014.md`（v1.2）§5.1 B42、§5.2 B44、§5.3 M1
> 契约基线：**api-spec v1.18**（2026-11-26）
> 依据：`docs/agent-todos-013-impl-002.md`、`docs/public-library-update-002.md` + 我本轮的代码级核实
> 规则：本文只增不改；与此前文档冲突以本文为准。

---

## 0. 结论表

| 项 | 结论 | 依据 |
|---|---|---|
| **B42** 参考方法行 | **完成**（拦截式 17/17 + 真链路 5/5） | `agent-todos-013-impl-002.md` §3.1/§3.2 + 我核实 `trace.ts`/`useMethodRefs.ts`/`MethodRefsLine.vue` 三个新文件存在 |
| **B44** invalid 真链路 | **完成**（接口四条 + UI 11/11） | 同文 §3.3 + 我核实 `SolveService.java:168-181` 的作废分支 |
| **M1** 可注入口径 | **完成**（10/10 PASS、可注入 40/40） | `public-library-update-002.md` §1 + 我核实 `verify.mjs:283-286` 已改 |
| 我这轮的判据 | **有一处错**（§5.2 断言 1、2），已升契约 v1.18 修正 | 见 §2 |

**一句话**：三项全部交付且经我核实成立；唯一需要修正的是**我自己写的验收判据**（把 `done.jobId` 判反了），已通过契约 v1.18 把语义写死。

---

## 1. 我核实的代码事实

### 1.1 invalid 判定发生在求解流内，不建 job

`demo/src/main/java/com/glean/service/SolveService.java:168-195`：

```java
} else {
    // A62（api-spec v1.16）：先做可解性复核——逃生舱措辞一旦命中就复核；
    // 若复核确认「题面确实不足」，本题作废（solveState=invalid），
    // 跳过 P4 沉淀抽取、不建 async_job（done.jobId=null）。
    SolvabilityChecker.SolvabilityResult review = reviewIfSuspected(userId, question, subject,
            message, content.toString());
    if (review != null && !review.solvable()) {
        persistence.finishInvalid(question, message);
        jobId = null;
        succeeded = true;
        send(emitter, "done", mapOf("messageId", …, "jobId", null));
    } else {
        persistence.finishSuccess(question, message);
        jobId = sedimentPipeline.enqueue(…);
        …
    }
}
```

- 触发条件在 `:235-240`：`SolvabilityChecker.mentionsEscapeHatch(solutionMd)` 为真才调 `solvabilityChecker.check(...)`（**不是每题都复核**，省一次调用）。
- 第二条路径：`demo/src/main/java/com/glean/service/SedimentPipeline.java:165-176` 在**抽取阶段**复用已完成答案里的 `quality.solvability`（`existingSolvability`）再判一次——这是给「解答已存在但没有 job」的历史路径用的，**与前端拿到的 `done` 帧无关**。

### 1.2 前端 B42 的三个新文件确实存在

`web/src/api/trace.ts`、`web/src/composables/useMethodRefs.ts`、`web/src/components/MethodRefsLine.vue`；`web/src/composables/useSolveQueue.ts` 里 `QueueItem.messageId`、`onDone` 记 `payload.messageId`。它自述的「两条消息并发探测会各探一次 → 加 `enqueue()` 串行化」是**真缺陷修复**，不是过度设计。

### 1.3 M1 已落，行号整体下移 1 行

`docs/public-library/tools/verify.mjs`：

- `:283` 新增注释「M1（D1 口径）：注入取数 = assumed + verified，与后端 PublicQuestionMapper.java:25 一致」
- `:284-285` `injectableN` 改为 `['assumed','verified'].includes(...)`
- `:286` 汇总行文案改「可注入（方法非空且 assumed/verified）」

**注意行号漂移**：本文件后续引用一律按 `:284-286`，不要再写 `:283/:284`（那是我在 todos-013/014 里的旧定位）。

---

## 2. 我的判据勘误（本文最重要的一条）

我在 `agent-todos-014.md` §5.2.3 写的断言是错的：

| 我原来写的 | 实际 |
|---|---|
| ①「断言 `done.jobId` **非空**（invalid 在抽取阶段判定，求解流本身仍会 done）」 | ❌ 反了。invalid 在**求解流内**判定，**不入队**，所以 `done.jobId` 是 **`null`** |
| ②「轮询 `GET /api/jobs/{jobId}` → `result.status="invalid"`」 | ❌ 不可达。没有 job 可轮询，`result.status` 这条断言永远拿不到 |

正确判据（已写进契约 v1.18）：

1. `done` 帧的 `jobId` 为 **`null`**；
2. 不产生 `async_job` 行（不轮询）；
3. 之后 `GET /api/questions/{id}` 得 `solveState="invalid"` + `errorMessage` 非空；
4. 待定区/个人库无该题沉淀。

**为什么会写错**：v1.16 的契约只写了「不产生 `jobId`」，没写它在 `done` 帧里表现为 `null`——我按「不产生 job」想象成了「job 存在但结果为空」，于是把断言写反。这类错误只能靠真链路跑一次才发现，**拦截式验收永远造不出来**（mock 里我自己写 `jobId: 999` 就自洽了）。

---

## 3. 契约 v1.18 改动（4 处 + 2 处手册版本行）

| 位置 | 改动 |
|---|---|
| `docs/api-spec.md:3` | 版本行 → **v1.18（2026-11-26）** |
| §5.3 `POST /api/questions/{id}/solve` 说明（`:700` 后） | 服务端流程补例外：「命中「条件不足」措辞并复核确认题面不足 → 置 `invalid`，**不入队**沉淀抽取，`done.jobId` 为 `null`」 |
| §6.2 `done`（`:1116`） | 明确 `jobId=null` **只有两种成因**：① `CHAT`；② `SOLVE` 且本题 `invalid`。并写明「`null` 既不代表抽取失败、也不代表正在抽取」；`SOLVE` 收到 `null` 时前端须 `GET /api/questions/{id}` 读 `solveState`/`errorMessage`；轮询前置条件改为「`jobId` **非 `null`**」 |
| §10 changelog | 追加 v1.18 行（含背景：v1.16 只写「不产生 `jobId`」未写 `done` 帧表现，导致验收判据写反） |
| `docs/backend-guide.md:3`、`docs/frontend-guide.md:3` | 依赖契约版本 → v1.18 |

**前端需不需要改？** 不需要。它现在的实现（`jobId` 为 `null` 时不轮询、去读 question）已经是正确行为，契约只是把这个正确行为写成明文。

---

## 4. 剩余待办

| 编号 | 内容 | 负责 | 状态 |
|---|---|---|---|
| **A41** | 价目表按百炼账单校准（`application.yml:86-92` 仍是 DeepSeek 官方价） | 后端 | **阻塞**：等免费额度（每模型 1M）用尽，届时按真实账单重填 |
| **B40** | 流式结束后突出 `## 最终答案`（可选 P1） | 前端 | 未派发，可随时做 |
| **A63**（建议，默认不做） | `/api/meta/enums` 增 `features.methodInjection`，把「注入开关」变成可探测 | 后端 + 契约 | 见 §5 |

---

## 5. 关于「每会话多探 1 次 trace」

前端自述的已知约束：注入开关关闭时，前端无法零请求得知，所以**每个会话第一次**解题后会探一次 `GET /api/trace/messages/{id}`，探空即记住「本会话已关」。

我的判断：**接受现状，不做 A63**。理由——

- 成本是每会话 1 次 GET，一次会话通常解多题，摊薄后 <1% 请求量；
- 换来的契约复杂度不划算：`meta/enums` 目前只回静态枚举，加「运行时特性开关」会把「枚举字典」变成「配置快照」，语义混了；
- 真要做，更干净的位置是 `done` 帧带 `methodCount`（0 或 N）——但那要改 SSE 载荷，属破坏性演进（§10 铁律 8 只追加不修改）。

若将来注入默认打开，这条成本归零（有 refs 就零请求），所以不急。

---

## 6. 口径（51–52）

**51**：`done.jobId = null` 是「本题不产生沉淀」的**唯一信号**，两种成因（`CHAT`、`SOLVE+invalid`）都属正常，**不是错误**。任何验收脚本看到 `null` 都不许判失败；要判对错必须再看 `mode` 或 `GET /api/questions/{id}`。

**52**：**mock 造不出的状态，必须用真开关跑一次**。本轮 B44 的价値就在这：拦截式 12/12 全绿，真链路一次就暴露了我把 `jobId` 判反。凡涉及「服务端在流程中途改变去向」的行为（作废、降级、跳过任务），验收一律以真链路为准。

---

## 7. 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-11-26 | 首版：核实 B42/B44/M1 三项完成；记我的判据勘误（`done.jobId` 判反）与契约 v1.18 修正；剩余收敛为 A41（等额度）+ B40（可选）；口径 51–52 |
