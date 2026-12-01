# 后端第十轮交付（todos-013：A60 / A61 / V8 / A62）

> 版本：v1.0（2026-11-25）｜契约基线：**api-spec v1.16**（A60 的 `sources[].type=method` 已在 v1.15 落地，本文不改契约）
> 本文只增不改；`docs/agent-todos-013.md` 的 D1/D2/D3 裁决已按文中口径执行，未再另行裁决。

## 0. 结论先行

| 项 | 结论 | 关键证据 |
|---|---|---|
| **A60** P2 注入【参考方法】+ `sources[].type="method"` | ✅ 完成 | 同一道题（`questionId=1494`）注入关/开两次：`trace.sources` 由 `[]` → 2 条 `type:"method"`；`tokensIn` 870→1169（Δ299）、`tokensOut` 818→830（Δ12），均在 ≤600 内 |
| **A61** 开关 `glean.ai.method-injection.enabled`（默认 false） | ✅ 完成 | `application.yml` 显式 `false`；关闭时取数不触发、`sources=[]`、提示词无【参考方法】段（与未接线时逐字一致） |
| **V8** 方法摘要补强行 `V8__methods_update_001.sql` | ✅ 完成 | `flyway_schema_history` version 8 `success=t`；`public_question` 有 `method_md` 的 40/40 |
| **A62** D2=B：`solvable=false` → 题目 `invalid` | ✅ 完成 | 假上游确定性验收 `invalid` 组 **13/13**、`gatefail` 组 **11/11** |
| B40 / B42 | — | 前端项，后端未动 |
| A41 价目校准 | ⏸ | 仍等百炼额度用尽后再做；阈值 100.00 未调低 |
| A49 纪律 | ✅ | V8 是新版本迁移，未改写已应用的 V5 |

## 1. 改动文件

| 类别 | 文件 | 说明 |
|---|---|---|
| 提示词 | `demo/src/main/resources/prompts/solve.md` | 末尾追加【参考方法纪律】三条（参考的是方法不是条件 / 本题优先 / 不得因参考资料声称条件不足） |
| 代码 | `demo/src/main/java/com/glean/ai/SolveOrchestrator.java` | `stream(...)` 增 `List<MethodCandidateRow> methods`；`buildPrompt` 第四段【参考方法】（空则整段省略，每条 `[code] method 前 300 字` + `常见错：pitfalls 前 120 字`） |
| 代码 | `demo/src/main/java/com/glean/service/SolveService.java` | 取数 `retrieve(subject, 2)`（开关关时 `List.of()`）；`saveRefs` 写 `[{type:"method",id,title:code,used:false}]`；新增 `METHOD_INJECTION_LIMIT=2`、`refsJson()` |
| 代码 | `demo/src/main/java/com/glean/service/SolvePersistence.java` | `saveQuality`/`saveRefs` 改 `setSql("... = {0}::jsonb", json)`（原来用 `set()` 会绑成 varchar，PG 直接报 `column "refs" is of type jsonb but expression is of type character varying`） |
| 配置 | `demo/src/main/java/com/glean/config/GleanProperties.java` | `Ai` 增 `MethodInjection methodInjection = new MethodInjection()`（`enabled=false`） |
| 配置 | `demo/src/main/resources/application.yml` | `glean.ai.method-injection.enabled: false`（注释标 A61） |
| 迁移 | `demo/src/main/resources/db/migration/V8__methods_update_001.sql` | 8557 B / 82 行，7 条幂等 UPDATE（Q-02/Q-03/Q-10/Q-15/Q-17/Q-27/Q-31），正文逐字取自 `docs/public-library/sql/methods-update-001.generated.sql` |
| 迁移 | `demo/src/main/resources/db/migration/V9__question_invalid_state.sql` | `question.solve_state` 的 CHECK 从五值换成六值（含 `invalid`）——A62 落地必需，否则写入即违反 `question_solve_state_check` |
| 测试资产 | `demo/scripts/fake-upstream.mjs` | 新增 `FAKE_SOLVE_ESCAPE=1`（P2 正文声称条件不足）与 `FAKE_SOLVABLE=true|未设`（复核判定），并识别复核提示词（含「解题复核员」）返回判定 JSON |
| 观测 | `demo/src/main/java/com/glean/service/ObservabilityService.java` | `usage/summary` 默认窗口 `minusDays(6)` → `minusDays(29)`（v1.16 近 30 天，属顺手修偏差） |

## 2. 出口判据（todos-013 §6，含重写后的 §9①）逐条证据

**① 用户那道「条件不足」题（A55+A56+A62 联动）**
- 真上游侧（A55/A56，早前实跑，见 `docs/backend-todos-010-impl-001.md`）：P2 正文给出辅助函数 $F(x)=e^{-x}(f(x)+x+1)$ 与罗尔定理，零逃生舱措辞；对**确实不足**的题面（`f'(\xi)=1` 无附加条件）复核给出 `solvability=pass` 第五行并写明题面问题。
- 确定性侧（本轮）：`FAKE_SOLVE_ESCAPE=1` + 复核判 `solvable=false` → `done.jobId=null`、`solveState=invalid`、`errorMessage="题面疑似不完整（未入库）：可重新框选/重拍，或放弃这题"`、`quality.solvability.solvable=false`、不入沉淀。
- 反向（复核认为题面足够）：`FAKE_SOLVABLE=true` → 题目 `done` + 闸门**五行** `confidence:pass, solutionDepth:pass, methodPresent:pass, errorCauseEvidence:pass, solvability:fail` → 沉淀 `status=draft`，`job.result={"status":"draft","gatePassed":false,"sedimentId":99}`。
- 结论：A55 修好后「真机自然触发五行+draft」概率极低（模型不再轻易声称条件不足），因此该判据用**假上游+单测**双路径固化，已在上一轮报备并被 D3 接受。

**② A62（D2=B）状态机与端点行为**（`demo/.tmp/exp/round013-a62.mjs`，假上游零费用）
```
invalid 组 13/13：crop 201 / 首帧 meta / 正文含条件不足 / done.jobId=null / state=invalid /
                  errorMessage / quality.solvability.solvable=false /
                  retry → 409 GLEAN-3002 / skip → 200 skipped / 第二道题 crop → 201 且 state=pending / 页 parsed
gatefail 组 11/11：done.jobId=128 / state=done / job done / result.sedimentId=99 / sediment draft /
                  gate_report 五行 solvability:fail
```

**③ 普通题不误伤**：`smoke-m1` **85/85**、`smoke-m1-edge` **27/27**（假上游正常模式，零外部费用）；此前真上游 3 道普通题均为 `pending` + 四行闸门（0.90/0.93/0.93）。

**④ A59 覆盖率**：`40/40 = 100.0%`（V8 后复核对齐，`verifiedBy` 全 `assumed`，无遗留 `pending`）。

**⑤ 回归**：`mvnw -B test` **34 tests / 0 failures / 0 errors / 1 skipped**（跳过=真实上游 embedding 用例）。

## 3. A60 判据（注入/无注入差异 + token 增量 ≤600）

同一道题 `questionId=1494`（`求极限 \lim_{x\to 0}\dfrac{\ln(1+x^2)}{1-\cos x}`）：

| 轮次 | 开关 | tokensIn | tokensOut | trace.sources |
|---|---|---|---|---|
| 基线 | `enabled=false` | 870 | 818 | `[]` |
| 注入 | `enabled=true` | 1169 | 830 | `[{"id":1,"type":"method","used":false,"title":"MATH.CALC.LIMIT.EQUIV"},{"id":2,"type":"method","used":false,"title":"MATH.PROB.NUM.EXPECT"}]` |

- Δ in = **299**、Δ out = **12**，均远低于 600 的上限。
- 取数日志：`method retrieval subject=MATH injected=[1:MATH.CALC.LIMIT.EQUIV, 2:MATH.PROB.NUM.EXPECT] pct=100.0%`。
- `used` 恒 `false`（契约允许「由正文判定或恒 false」，本轮取后者，避免再加一轮模型判定）。

## 4. A61 判据（默认关、关闭时逐字一致）

- `application.yml` 显式 `enabled: false`；`GleanProperties.MethodInjection.enabled` 默认 `false`。
- 关闭时：不调用 `MethodRetrievalService`、不写 `message.refs`、`buildPrompt` 不追加第四段（与 A60 前的提示词逐字一致）。
- 打开方式（不改代码）：`--glean.ai.method-injection.enabled=true` 或环境变量。

## 5. 未闭合 / 需注意

1. **A41 价目校准**仍阻塞（要等百炼额度用尽后按真实账单对齐）；`glean.cost.price.deepseek-in/out` 仍是 DeepSeek 官方价，`warn-threshold-cny-per-user-day` 保持 100.00。
2. **B40 / B42 属前端**：B40「流式结束后突出最终答案」（A51 已把 `## 最终答案` 挪到末尾）、B42 trace 面板展示 `type="method"`。
3. `FAKE_SOLVE_ESCAPE` / `FAKE_SOLVABLE` 只是**测试替身开关**（`demo/scripts/`），生产配置里没有任何 mock 分支。
4. 真上游下 A62 的 `invalid` 触发率天然很低（A55 让模型不再轻易声称条件不足），想人工复现一例请用假上游开关，或构造「题面确实缺条件且五种方向均失败」的题面。

## 6. 给前端的话

1. **闸门行数可能变 5 行**：`gate_report` 追加可选第五行 `{rule:"solvability",result:"fail"|"pass",reason:"…"}`；渲染按 `rule` 映射文案，不要写死四行。
2. **新增题面状态 `invalid`**：`GET /api/questions/{id}` 可能出现 `solveState="invalid"` 且带 `errorMessage`；界面按「题面疑似不完整」处理，主操作给「重新框选/重拍」，不要给「重新求解」。
3. **`invalid` 的端点语义**：`crop` 换题面 → 回到 `pending`（可再解）；`skip` → `skipped`（幂等成功）；`retry` → 409 `GLEAN-3002`。
4. **trace 面板**：`GET /api/trace/messages/{messageId}` 的 `sources[]` 现在可能出现 `{type:"method", id, title(知识点 code), used}`，与既有的 `[公共题#id]`/`[我的沉淀#id]`/`[联网·未核验]` 并列展示。
5. **usage/summary 默认窗口改为近 30 天**（此前 7 天），文案请同步。
