# M2 后端第二轮：会话回看修复 + 复习 / 个人库 / 卡片 / 公共库 / 元数据 / 向量回填

- 版本：v1.0（2026-11-21）
- 上游材料：`docs/agent-todos-003.md`（A20–A25）、`docs/api-spec.md` v1.7（§5.6 §5.7 §5.8 §5.9）、`docs/backend-guide.md` v1.3
- 说明：本文档为**追加式**记录，不修改任何既有文档；结论以本文为准。

## 1. 结论摘要

1. **已答题无法回看（用户报告的 bug）——确定为后端缺陷，已修**：`GET /api/sessions/{sessionId}/messages` 与 `GET /api/sessions/{sessionId}` 两个端点此前从未实现，前端拿到 `latestSessionId` 也读不到消息。现已按契约补齐。
2. A20 知识点自动挂载、A21 `EMBED_BACKFILL` 回填、A22 复习 5 端点、A23 个人库 + 卡片、A24 公共库只读 + `GET /api/meta/enums` 全部实现并跑通。
3. A25（价目按百炼现价校准）**未做**：按 todos-003 口径等额度用尽后再做；`glean.cost.warn-threshold-cny-per-user-day` 暂保持 100.00，勿调低。

## 2. Bug 修复：会话回看

| 端点 | 契约 | 实现要点 |
| --- | --- | --- |
| `GET /api/sessions/{sessionId}/messages` | api-spec §5.5 | 分页 1-based（`page` 默认 1、`size` 默认 50、上限 100），`afterMessageId` 走 id 升序增量；items 键：id/sessionId/parentMessageId/role/contentMd/anchors/quality/refs/tokensIn/tokensOut/model/status/createdAt；`anchors`/`refs` 空值回 `[]`、`quality` 空值回 `null` |
| `GET /api/sessions/{sessionId}` | api-spec §5.5 | `{id,mode,title,questionId,lastActiveAt,archivedAt,messageCount}`；不存在 → `GLEAN-3001`(404) + `details.sessionId`，他人 → `GLEAN-1006`(403) |

注：求解会话按契约与 mock 口径**只有 ASSISTANT 消息**（题面通过 `session.questionId` 关联 `GET /api/questions/{id}` 获取），不额外造 USER 消息。

## 3. 本轮改动文件

新增（`demo/src/main/java/com/glean/`）

- 会话：`service/SessionService.java`、`controller/SessionController.java`、`domain/dto/MessageResponse.java`、`domain/dto/SessionResponse.java`
- 复习：`service/ReviewService.java`、`controller/ReviewController.java`、`domain/dto/ReviewDueResponse.java`、`ReviewDueItem.java`、`ReviewSessionCreateRequest.java`、`ReviewSessionStartResponse.java`、`ReviewRecordRequest.java`、`ReviewRecordResponse.java`、`ReviewSessionDetailResponse.java`、`ReviewStatsResponse.java`、`mapper/ReviewSessionMapper.java`、`ReviewRecordMapper.java`
- 卡片与个人库：`service/CardService.java`、`controller/CardController.java`、9 个卡片 DTO、`service/LibraryService.java`、`controller/LibraryController.java`、`domain/dto/LibraryNode.java`、`LibraryTreeResponse.java`、`KnowledgePointDetailResponse.java`
- 公共库与元数据：`service/PublicService.java`、`controller/PublicController.java`、`domain/dto/PublicQuestionDetail.java`、`mapper/KnowledgePointEdgeMapper.java`、`controller/MetaController.java`
- 向量回填：`job/EmbeddingBackfillTask.java`

修改

- `service/SedimentPipeline.java`：新增 `matchKnowledgePoints(names, subject)`（精确匹配 `knowledge_point.name` + 同 subject + `is_active=true`，去重后写 `sediment.knowledge_point_ids`，未命中不报错）；`run(jobId)` 按 job.type 分流 `runBackfill(job)`（`payload.sedimentIds` ≤20 条，逐条 embed 回写，result `{updated:N}`）
- `common/error/ErrorCode.java`：新增 `CARD_TITLE_DUPLICATED`(4003)、`CARD_NOT_FOUND`(4004)、`FOREIGN_SEDIMENT`(4005)、`CARD_TYPICAL_FULL`(4006)、`REVIEW_ITEM_NOT_FOUND`(5001)、`REVIEW_RESULT_INVALID`(5002)、`REVIEW_SESSION_CLOSED`(5003)
- `common/error/GlobalExceptionHandler.java`：`MethodArgumentTypeMismatchException` → `GLEAN-9001` + `details.fields`（此前 `/api/cards/undefined` 这类请求会落到 9002）
- `demo/scripts/fake-upstream.mjs`：沉淀草稿的 `solutionMd` 加长到 80 字以上，使闸门 `solutionDepth` 规则在假上游下也能通过（真实上游不受影响）

## 4. 新增端点一览（共 20 个）

| 分组 | 端点 |
| --- | --- |
| 会话（修 bug） | `GET /api/sessions/{sessionId}/messages`、`GET /api/sessions/{sessionId}` |
| 复习 | `GET /api/reviews/due`、`POST /api/reviews/sessions`、`POST /api/reviews/sessions/{sessionId}/records`、`GET /api/reviews/sessions/{sessionId}`、`GET /api/reviews/stats` |
| 个人库 | `GET /api/library/tree`、`GET /api/library/knowledge-points/{knowledgePointId}` |
| 卡片 | `GET /api/cards`、`POST /api/cards`、`GET /api/cards/{cardId}`、`PATCH /api/cards/{cardId}`、`DELETE /api/cards/{cardId}`、`POST /api/cards/{cardId}/sediments`、`DELETE /api/cards/{cardId}/sediments/{sedimentId}`、`POST /api/cards/suggest` |
| 公共库 | `GET /api/public/knowledge-points`、`GET /api/public/knowledge-points/{id}`、`GET /api/public/questions/{publicQuestionId}` |
| 元数据 | `GET /api/meta/enums`（公开；19 个枚举键的字面量数组 + `labels` 中文标签） |

复习算法：`AGAIN/HARD/GOOD/EASY` → mastery 0–3 与 `intervalDays` 调整后回写 `mastery` 表并重算 `review_item.dueAt`；`POST /api/reviews/sessions` 开始即快照（`review_record` 落 `pending` 行），`session.doneCount` 由记录统计。

## 5. 验证记录（本地 8080，`--spring.profiles.active=local,local-fake`）

| 项 | 结果 |
| --- | --- |
| `mvnw -B test` | 23/23（`VectorRoundTripTest` 真实向量用例因未注入 Key 跳过 1 条） |
| `node demo/scripts/smoke-m1.mjs` | 85/85 |
| `node demo/scripts/smoke-m1-edge.mjs` | 27/27 |
| 本轮综合探针（61 条断言） | 61/61 —— 覆盖会话回看、A20 挂载、沉淀 PATCH/confirm、复习 5 端点、个人库、卡片 CRUD/4003/4006、公共库、401 |
| A21 回填 | 手工将 `sediment.id=15` 的 `embedding` 置 NULL → 定时任务插入 `EMBED_BACKFILL` job → `result={"updated":1}`，回查 `embedding IS NULL` 为 `f` |
| 类型错误 | `GET /api/cards/undefined` → 400 `GLEAN-9001` + `details.fields.cardId`（此前 9002） |

## 6. 契约冲突（按契约实现，请文档侧确认）

- todos-003 A23 写「第 4 个 `TYPICAL` → 409 `GLEAN-4002`」，但 api-spec v1.7（§3 `card_sediment` 约束、§7 错误表）明确是 `GLEAN-4006`（典型题已有 3 个，`details.reason`）。**实现按 api-spec 用 4006**，前端请按 4006 处理。

## 7. 未完成 / 待办

1. **A25 价目校准**：`glean.cost.price.deepseek-in/out` 仍是 DeepSeek 官方价（2.00 / 8.00），而当前求解已走百炼计费，成本核算会偏离；等额度用尽、拿到百炼账单后校准（阈值 100.00 届时同步调低）。
2. **公共库/知识点种子数据为空**：`knowledge_point`、`public_question`、`knowledge_point_edge` 无正式种子（V5__seed_public.sql 属 M3 后的人工入库），因此个人库树、公共库列表在真实数据下均为空结构；本轮验证用的 2 行知识点（`MATH.LIMIT`、`MATH.LIMIT.LHOSPITAL`）是本地手工插入的验证数据，不是迁移脚本内容。
3. 复习到期重算（`00:10`）/ 连续天数 `streakDays` 目前是查询期现算，未接独立定时任务（todos-003 未要求）。

## 8. 给前端的要点

1. **已答题回看**：`GET /api/sessions/{latestSessionId}/messages` 即可拿到完整解答正文（`contentMd`），无需重新求解；`afterMessageId` 可用于增量拉取。
2. `GET /api/reviews/sessions/{id}/records` 返回的 `session.doneCount / itemCount` 可直接驱动进度条。
3. `POST /api/cards/suggest` **不落库**，只给建议草稿；要保存需再调 `POST /api/cards`。
4. `GLEAN-4006` 表示典型题已满 3 个（`details.reason` 说明），不是权限问题。
5. `GET /api/meta/enums` 返回字面量数组（契约形状）+ 额外 `labels` 对象（中文标签，可选使用），前端做下拉时优先用 `labels`。