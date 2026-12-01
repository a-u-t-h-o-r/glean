# backend-todos-023-impl-003 — 第 3 批（A83 / A85）

> 版本：v1.0（2026-11-28）｜依赖契约：**api-spec v1.23**｜对应待办：`docs/closeout-001.md` §2.4
> 本文只增不改；第 1 批见 `docs/backend-todos-023-impl-001.md`，第 2 批见 `docs/backend-todos-023-impl-002.md`。

---

## 0. 结论先行

| 项 | 状态 | 一句话 |
|---|---|---|
| **A83** 落库并下发 `split_confidence` / `split_bbox` | ✅ 完成 | V11 加两列；P1 的 confidence 与 bbox 现在都入库，`POST /api/pages` / `GET /api/pages/{id}` / `GET /api/questions` 的 `questions[]` 逐题下发，`null` 表示模型未提供 |
| **A85** 拆题后四条确定性自检 + 一行汇总日志 | ✅ 完成 | 题目数=questionCount、`stemMd` 非空、选项字母连续、页内 `orderIndex` 唯一；只落日志、不改数据、不阻断建页 |
| **B51** 前端低置信度提示 | ⏸ 前端范围 | 后端已通过 `splitConfidence` 提供判据（`< 0.6`） |

---

## 1. 改动文件

| 文件 | 改动 |
|---|---|
| `demo/src/main/resources/db/migration/V11__question_split_meta.sql` | `question` 加 `split_confidence numeric(3,2)`、`split_bbox jsonb` + 两条 `COMMENT`（幂等 `IF NOT EXISTS`） |
| `demo/src/main/java/com/glean/domain/entity/Question.java` | 加 `BigDecimal splitConfidence`、`String splitBbox`（jsonb TypeHandler） |
| `demo/src/main/java/com/glean/ai/SplitOrchestrator.java` | `SplitQuestion` 增 `bboxX/bboxY/bboxW/bboxH`；`parse` 解析 `bbox`（缺任一键为 null，不影响拆题）；新增 `numberOrNull` |
| `demo/src/main/java/com/glean/service/PageService.java` | 建页与 reparse 落库时写两列；`toPageResponse` / `listQuestions` 下发；新增 `bboxJson` / `logSplitQuality`（A85） |
| `demo/src/main/java/com/glean/common/util/SplitQuality.java` | 新增纯函数工具：`scaleConfidence`（clamp 0~1 + 两位小数）、`hasOptionGap`（选项字母从 A 起连续） |
| `demo/src/main/java/com/glean/domain/dto/QuestionSummary.java` | 加 `splitConfidence` / `splitBbox` 两个字段（契约顺序：`stemBlocks` → `splitConfidence` → `splitBbox` → `solveState`） |
| `demo/src/test/java/com/glean/m2/SplitQualityTest.java` | 新增 5 例（归一化 clamp、连续字母、缺字母、`A.` 风格、无选项不算缺陷） |
| `demo/src/test/java/com/glean/ai/SplitOrchestratorTest.java` | 新增 2 例（`confidence`+`bbox` 解析、缺字段保持 null） |
| `demo/.tmp/exp/round023-a83.mjs` | 验收探针（真上游建页 + 页级 crop + 响应字段检查） |

---

## 2. 验收证据

### A83 迁移

```
16:31:56.885  Current version of schema "public": 10
16:31:56.899  Migrating schema "public" to version "11 - question split meta"
16:31:56.925  Successfully applied 1 migration to schema "public", now at version v11

flyway_schema_history: 11 | question split meta | success=t
information_schema：split_bbox jsonb / split_confidence numeric
```

### A83 响应（真上游 `demo/scripts/fixtures/img_1.png`，page 606）

```
splitConfidence: [0.96, 0.94, 0.95, 0.93, 0.94]
splitBbox[0] = {"x":0.03,"y":0.08,"w":0.92,"h":0.2}
手工页级 crop 出来的题（question 1931）：splitConfidence=null、splitBbox=null
```

探针 `demo/.tmp/exp/round023-a83.mjs`：**11 passed, 0 failed**。

### A85 汇总日志

```
16:35:29.855  INFO ... PageService : split_quality pageId=606 count=5 countMatched=true emptyStem=0 optionGap=0 dupOrder=0 lowConfidence=0
```

核对命令（PowerShell 重定向的日志是 UTF-16，用 `Select-String` 读最省事）：

```
Select-String -Path demo\.tmp\app-real4.log -Pattern 'split_quality'
```

### 回归

| 命令 | 结果 |
|---|---|
| `mvnw -B test` | `Tests run: 62, Failures: 0, Errors: 0, Skipped: 11` |
| `node demo/scripts/smoke-m1.mjs` | 通过 **85** 条，失败 **0** 条 |
| `node demo/scripts/smoke-m1-edge.mjs` | 通过 **27** 条，失败 **0** 条 |

（后两条在 `--spring.profiles.active=local,local-fake` + 假上游默认模式下跑，零外部费用。）

---

## 3. 实现侧说明（未改契约）

1. **手工动作题的信号恒为 null**：`crop` / `merge` / `split` 不经过视觉模型，契约定为「`null` = 未提供」，故这些题两个字段都是 `null`，前端不应据此提示「识别可能有误」。
2. **bbox 部分缺失即整条 null**：只写「四项都齐」的情况，避免前端拿到残缺框去初始化裁切对话框。
3. **A85 只记日志、不阻断**：四条自检即使全红也不影响建页结果（契约没有对应的错误码），设计意图是让「模型自陈的不确定」变成可观测数字，而不是新增一种失败。
4. **低置信度阈值取 `0.60`**（与 `backend-guide` §9.1 的 `confidence < 0.6` 口径一致，属日志统计用，不写入契约）。

---

## 4. 运行态

- 8080：`java -jar target/glean.jar --spring.profiles.active=local,local-fake`（回归口径）；切真上游用 `--spring.profiles.active=local` 并注入 `BAILIAN_API_KEY`（**不要**设 `DEEPSEEK_API_KEY`）。
- 8000：`node demo/scripts/fake-upstream.mjs 8000`（默认模式）。
- 15432：`demo-db` healthy，schema version **11**。

---

## 5. 未闭合

1. **B51** 前端低置信度提示（前端范围，后端判据已就位）。
2. 另开一轮再做：A84（crop 用 `bbox` 作初始框）、A86（分栏检测）、A87（低置信度题二次裁切识别）、B52（拍摄引导 + 纠正计数）——见 `docs/closeout-001.md` §2.4 末段。
3. A41 价目校准仍阻塞（等额度用尽，`warn-threshold-cny-per-user-day` 保持 100.00）。