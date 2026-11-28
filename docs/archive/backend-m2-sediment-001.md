# M2 第一块：沉淀链路 + 沉淀 8 端点（后端交付说明 001）

> 交付时间：2026-11-21　范围：`docs/m2-real-upstream-backend.md` 的 A/B/C/D 四步 + 沉淀落库与 8 个端点
> 追加式文档：本文件不覆盖任何既有文档；如与本文件冲突，以 `docs/api-spec.md`（v1.5）与 `docs/backend-guide.md`（v1.3）为准。

## 1. 本轮改了什么

| 文件 | 变更 |
|---|---|
| `demo/src/main/resources/db/migration/V3__sediment_library.sql` | 新增（4558 B）：`vector` 扩展 + sediment / knowledge_point / knowledge_point_edge / public_question / card / card_sediment 六表 + 索引 + `ix_sediment_embedding`（HNSW m=16, ef_construction=64）+ 4 个 `updated_at` 触发器 |
| `demo/src/main/resources/db/migration/V4__review_search.sql` | 新增（2267 B）：review_item / review_session / review_record / mastery + `ux_review_item_sediment`、`ix_review_item_due`、`ix_pubq_embedding`（HNSW）+ `trg_mastery_updated_at` |
| `demo/src/main/java/com/glean/common/util/VectorTypeHandler.java` | 新增：`float[]` ↔ pgvector 文本字面量（写 `setObject(..., Types.OTHER)`，不依赖 PGobject） |
| `demo/src/main/java/com/glean/domain/entity/{Sediment,KnowledgePoint,PublicQuestion,Card,CardSediment,ReviewItem,Mastery}.java` | 新增实体 |
| `demo/src/main/java/com/glean/mapper/{Sediment,KnowledgePoint,PublicQuestion,Card,CardSediment,ReviewItem,Mastery}Mapper.java` | 新增 Mapper；`SedimentMapper.similar(...)` 为原生 `<=>` ANN 查询（带 `SimilarRow`） |
| `demo/src/main/java/com/glean/config/MybatisConfig.java` | 新增：分页 + 乐观锁插件 |
| `demo/src/main/java/com/glean/ai/LlmConfig.java` | 新增 `qwenEmbeddingModel` Bean（`OpenAiEmbeddingModel`，dimensions 取配置 1024） |
| `demo/src/main/java/com/glean/ai/SedimentExtractor.java` + `demo/src/main/resources/prompts/sediment.md` | 新增：P4 沉淀抽取（非流式，JSON 契约，失败恰好重试 1 次） |
| `demo/src/main/java/com/glean/service/{EmbeddingService,GateService,SedimentPipeline,SedimentService}.java` | 新增：向量化（20 条/批）、闸门 4 条规则、异步任务执行、沉淀 8 端点 |
| `demo/src/main/java/com/glean/controller/SedimentController.java` | 新增：`/api/sediments` 8 个端点 |
| `demo/src/main/java/com/glean/service/LlmLogService.java` | 新增 `recordEmbedding(...)`（purpose=EMBED，`tokensOut=null`，单价 `glean.cost.price.embedding`） |
| `demo/src/main/java/com/glean/service/SolveService.java` | 成功路径改为「入队真任务 → done 带 jobId → 异步执行沉淀」；删除 M1 的 `insertStubJob` |
| `demo/src/main/java/com/glean/common/error/ErrorCode.java` | 新增 `4001 / 4002 / 4007 / 6001` |
| `demo/src/main/java/com/glean/domain/dto/*` | 新增 `PagedResult`、`SedimentSummary/Response/PendingItem`、`SedimentPatchRequest`、`SedimentConfirmRequest/Response`、`SedimentRejectRequest`、`SimilarResponse` |
| `demo/src/main/resources/application-local-fake.yml` | 新增（A17）：假上游 profile，只覆盖 `glean.ai.*` |
| `demo/src/main/resources/application.yml` | `warn-threshold-cny-per-user-day` 5.00 → **100.00**（临时，A16 后调回） |
| `demo/scripts/fake-upstream.mjs` | 新增 P4 分支：非视觉且提示词含 `stemMd` → 返回固定沉淀 JSON 草稿 |
| `demo/scripts/smoke-m1.mjs` | `GET /api/jobs/{id}` 改为**轮询到终态**（M2 起 job 是真异步任务） |

## 2. 沉淀 8 端点（对齐 api-spec §5.5）

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/sediments` | 分页 + `subject`/`status`/`knowledgePointId`（jsonb @>）/`q`（stem·method·pitfalls 模糊）/`sort` |
| GET | `/api/sediments/{id}` | 完整对象，`embedding` 不下发；不存在 4001、他人 1006 |
| PATCH | `/api/sediments/{id}` | 部分更新；改 `errorCauseMd` 强制 `errorCauseSource=USER_EDIT`；`version` 不符 9003；知识点须存在 6001 |
| POST | `/api/sediments/{id}/confirm` | 闸门未过且无人工修正 → 4007；成功后建 review_item（日更起点）并 `mastery.sample_count+1`，返回 `reviewItemId` |
| POST | `/api/sediments/{id}/reject` | 204，软删 |
| DELETE | `/api/sediments/{id}` | 204，软删 + 移除 `card_sediment` 成员 + 删除 `review_item` |
| GET | `/api/sediments/pending` | 待定区（`status='draft'`），items 带 `gateReport` |
| GET | `/api/sediments/{id}/similar` | `embedding <=> $1::vector` ANN，默认 5 上限 10；无向量返回空数组（非错误） |

## 3. 验证记录（同一份 `demo/target/glean.jar`）

1. `.\mvnw.cmd -B test` → **23/23**（原 17 + VectorRoundTripTest 2 + SedimentExtractorTest 4）。
2. 迁移：启动日志 `Migrating schema "public" to version "4 - review search"` → `Successfully applied 1 migration`，`Started GleanApplication`。
3. 沉淀链路探针 `demo/.tmp/exp/m2-chain.mjs`（真上游）→ **28/28**：register → 建页 → solve（SSE `done.jobId`）→ 轮询 job `done` 且 `result.sedimentId` → 列表（摘要无 `solutionMd`）→ 详情（有 `solutionMd`、无 `embedding`）→ pending（含 `gateReport`）→ similar 数组 → PATCH（USER_EDIT、version+1）→ 旧 version 409/9003 → confirm 409/9003 → confirm 200（`reviewItemId`）→ 重复 confirm 409/4002 → 无 token 401/1001 → DELETE 204 → 再取 404/4001。
4. 回归：`node demo/scripts/smoke-m1.mjs` **85/85**、`node demo/scripts/smoke-m1-edge.mjs` **27/27**（均走 `local,local-fake`）。
5. 真上游成本行（样例）：`SPLIT qwen3-vl-plus 1414/1058 ¥0.0138 22868ms`；`SOLVE deepseek-v4.1-flash 569/1166 ¥0.0105 4806ms`；`SEDIMENT deepseek-*` 与 `EMBED text-embedding` 每任务各 1 条。

## 4. 需要知道的三件事（环境/行为变化）

1. **DeepSeek 走百炼后不要再设 `DEEPSEEK_API_KEY`**：`application.yml` 里 `glean.ai.deepseek.api-key` 默认取 `${DEEPSEEK_API_KEY:${BAILIAN_API_KEY:}}`，若把 DeepSeek 官方 Key 注入 `DEEPSEEK_API_KEY`，请求会拿错 Key 打百炼端点 → 求解流直接 `GLEAN-3005`。启动只设 `BAILIAN_API_KEY` 即可。
2. **`GET /api/jobs/{id}` 不再恒为 done**：M1 的占位 done 行已删除，现在是真任务（`queued→running→done|failed`）。前端按契约轮询；任务失败不影响解答的 `done` 事件。
3. **成本单价仍是 DeepSeek 官方价**：`glean.cost.price.deepseek-in/out = 2.00/8.00`，模型改走百炼计费后会偏离账单，建议下一轮按百炼价重填（待办）。

## 5. 未做（按交接单留给后续）

- 复习 5 端点（`/api/reviews/*`，表已在 V4 落库）。
- 个人库/卡片 10 端点（`/api/library/*`、`/api/cards/*`，表已在 V3 落库）。
- 公共库读（`/api/public/*`、`/api/meta/enums` 语义化枚举下发）。
- 知识点自动挂载（P4 只回 `knowledgePointNames`，尚未匹配 `knowledge_point` 表并写 `knowledge_point_ids`）。
- 沉淀向量回填任务（`EMBED_BACKFILL`）与 `glean.cost.price` 的百炼价校正。