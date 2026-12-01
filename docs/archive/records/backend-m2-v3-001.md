# M2 第 1 步：V3 沉淀与公共库迁移（backend-m2-v3-001）

- 时间：2026-11-21 19:42
- 依据：`docs/m2-real-upstream-backend.md` §5 第 1 步；DDL 来源 `docs/backend-guide.md` §6.4 / §6.5
- 产物：`demo/src/main/resources/db/migration/V3__sediment_library.sql`（4558 B，UTF-8 无 BOM）
- 结果：Flyway `Migrating schema "public" to version "3 - sediment library"` → `Successfully applied 1 migration`，`flyway_schema_history` 中 v1/v2/v3 全 `success=t`；8080 已重启并 `Started GleanApplication in 7.355 seconds`

## 1. 本迁移建了什么

六张表（列定义逐字照抄 guide §6.4）：

| 表 | 关键列与约束 |
|---|---|
| `sediment` | `user_id`→app_user；`question_id`/`session_id`/`message_id` 可空外键；`subject` CHECK(MATH,NETWORK)；`stem_md`/`solution_md` NOT NULL；`final_answer`/`method_md`/`pitfalls_md`/`error_cause_md`；`error_cause_source` DEFAULT 'SYSTEM_GUESS' CHECK(SYSTEM_GUESS,USER_EDIT)；`knowledge_point_ids jsonb`；`gate_report jsonb`；`status` DEFAULT 'draft' CHECK(draft,pending,confirmed)；`confidence numeric(3,2)` CHECK 0..1；`embedding vector(1024)`；`version int DEFAULT 0`；`deleted_at`；`created_at`/`updated_at` |
| `knowledge_point` | `code` UNIQUE；`name`；`subject` CHECK；`parent_id` 自引用；`level` CHECK 1..3；`description_md`；`aliases jsonb`；`is_active` |
| `knowledge_point_edge` | PK(from_id,to_id,relation)；`relation` CHECK(PREREQ,RELATED)；`weight numeric(3,2)` |
| `public_question` | `knowledge_point_id` NOT NULL；`provenance jsonb` NOT NULL；`difficulty` CHECK 1..5；`embedding vector(1024)`；`is_active` |
| `card` | `user_id`；`title varchar(120)`；`sediment_count`；`knowledge_point_id` |
| `card_sediment` | PK(card_id,sediment_id)；`role` CHECK(TYPICAL,DETAIL)；`order_index` |

索引：
- `ux_sediment_user_question (user_id, question_id) WHERE deleted_at IS NULL`
- `ix_sediment_user_status (user_id, status, created_at DESC)`
- `ix_sediment_kp USING gin (knowledge_point_ids jsonb_path_ops)`
- `ix_sediment_embedding USING hnsw (embedding vector_cosine_ops) WITH (m=16, ef_construction=64) WHERE embedding IS NOT NULL`
- `ix_pubq_kp (knowledge_point_id) WHERE is_active`
- `ux_card_user_title (user_id, title)`
- `ix_card_sediment_sed (sediment_id)`

触发器：`trg_sediment_updated_at`、`trg_knowledge_point_updated_at`、`trg_public_question_updated_at`、`trg_card_updated_at`，均 `BEFORE UPDATE ... EXECUTE FUNCTION set_updated_at()`。

## 2. 库内核对结果（docker exec glean-db psql）

- `information_schema.tables`：card / card_sediment / knowledge_point / knowledge_point_edge / public_question / sediment 六表齐备
- `pg_indexes where tablename='sediment'`：`ix_sediment_embedding`、`ix_sediment_kp`、`ix_sediment_user_status`、`sediment_pkey`、`ux_sediment_user_question`
- `ix_sediment_embedding` 的 `indexdef` 实测：`CREATE INDEX ix_sediment_embedding ON public.sediment USING hnsw (embedding vector_cosine_ops) WITH (m='16', ef_construction='64') WHERE (embedding IS NOT NULL)`
- `sediment.embedding` 的 `udt_name = vector`；`confidence` = numeric；`status` = varchar
- `pg_trigger` 非内部触发器共 5 个：`trg_app_user_updated_at`（V1）+ 本迁移 4 个
- 应用侧：`/actuator/health` 200；带业务路径无 token → 401（M1 行为未变）

## 3. 与 guide 的两处偏离（已在 SQL 注释中注明）

1. **HNSW 提前到 V3**：guide §6.5 把 `ix_sediment_embedding` 放在 V4；`docs/m2-real-upstream-backend.md` §5 第 1 步要求 V3 就建。按交接单执行，`public_question` 的 `ix_pubq_embedding` 仍留 V4。
2. **触发器函数名**：guide §6.5 写 `trg_touch()`，而本项目 V1 已建的是 `set_updated_at()`（V1 已合并且禁止回改），故 V3 绑定到 `set_updated_at()`。V4 编写时不应再重复创建 `app_user` 与 V3 四表的触发器。

## 4. 下一步（仍是 M2 第一块）

`VectorTypeHandler` + sediment/知识点的实体与 Mapper → `EmbeddingService`（百炼 `qwen3.7-text-embedding`，批量 ≤20、`dimensions=1024`）→ P4 沉淀抽取 → 求解结束后落 `async_job` 真行 + `SedimentJobWorker` → 沉淀 8 端点与闸门。

## 5. 未闭合

- `ix_pubq_embedding` 与 V4 其余表（`review_item`/`review_session`/`review_record`/`mastery`）尚未建。
- 本步只动库结构，未写任何 Java 代码，M1 的 17 单测 / smoke-m1 85 / smoke-m1-edge 27 未重跑（本轮未改 M1 代码路径）；如需复跑需切到 `local,local-fake` profile。