# backend-todos-007-impl-001 — 第七轮交付（A37/A38/A39/A40）

> 版本：v1.0（2026-11-22）｜对应 `docs/agent-todos-007.md`｜依赖契约：api-spec v1.10
> 本文只增不改；`backend-todos-006-impl-001.md` 及其之前的所有文档均未回改。

---

## 1. 结论先行

| 项 | 状态 | 证据 |
|---|---|---|
| **A37** `sediment.knowledge_point_names` 加列（V6） | ✅ 完成 | `flyway` 到 version 6；库里 `knowledge_point_names=jsonb`；新沉淀落 `["链式法则","中值定理","复合函数求导"]` |
| **A38** 假上游低质量开关 `FAKE_SEDIMENT_WEAK=1` | ✅ 完成 | 造出 `status=draft`、`confidence=0.30`、`method_md IS NULL`，`gate_report` 中 `confidence`/`methodPresent` 两条 fail |
| **A39** 生命周期清理（原图 10 天 / 软删 7 天） | ✅ 完成 | `RetentionTaskTest` **3/3 通过**（超期删文件留行、confirmed 钉住不删、软删 8 天后行物理消失） |
| **A40** 部署补齐（app + Nginx + 备份） | ✅ 完成 | 三容器 healthy；经 Nginx `:8090` 跑完整链路 **16/16 通过**，SSE 首帧 delta **388 ms**（未被缓冲） |
| A41 价目按百炼现价校准 | ⛔ 阻塞 | 等额度/账单口径，`warn-threshold-cny-per-user-day=100.00` 未动 |

回归：`mvnw -B test` **26 tests / 0 failures / 1 skipped**、`smoke-m1` **85/85**、`smoke-m1-edge` **27/27**。

---

## 2. A37：`sediment.knowledge_point_names`（V6）

### 2.1 改动

| 文件 | 改动 |
|---|---|
| `demo/src/main/resources/db/migration/V6__sediment_kp_names.sql` | `ALTER TABLE sediment ADD COLUMN IF NOT EXISTS knowledge_point_names jsonb` + `COMMENT`（写明「P4 原始名，未归一未去重」）+ 部分索引 `ix_sediment_unmatched_kp` |
| `demo/src/main/java/com/glean/domain/entity/Sediment.java` | 新增 `@TableField(typeHandler = JsonbTypeHandler.class) private String knowledgePointNames;` |
| `demo/src/main/java/com/glean/service/SedimentPipeline.java` | `upsertSediment` 写 `sediment.setKnowledgePointNames(writeJson(draft.knowledgePointNames()))` —— 存**原样**，便于事后重算 |
| `demo/scripts/recompute-kp.sql` | 运维重算脚本：第 1 段 SELECT 试算、第 2 段 UPDATE 默认注释掉；口径与 `KnowledgePointMapper.selectIdByTerm` 完全一致（`is_active` + `subject` + `name`/`aliases` 等值 + `ORDER BY level DESC`） |

### 2.2 验证

```
sqlite> select id, knowledge_point_ids, knowledge_point_names from sediment where knowledge_point_names is not null;
48 | [20, 19] | ["链式法则", "中值定理", "复合函数求导"]
47 | [20, 19] | ["链式法则", "中值定理", "复合函数求导"]
```

`复合函数求导` 命不中（V5 里没有这条别名）→ 该词只留在 `knowledge_point_names`、不进 `knowledge_point_ids`，符合 §5 口径 28「命不中不挂不报错」。

历史沉淀仍然 `knowledge_point_ids IS NULL`：用 `demo/scripts/recompute-kp.sql` 就地重算，或重跑 P4。二者都不改旧文档，脚本头部写了用法。

---

## 3. A38：假上游低质量开关

`demo/scripts/fake-upstream.mjs` 的 `SEDIMENT_JSON` 两处改为读环境变量：

```js
methodMd: process.env.FAKE_SEDIMENT_WEAK === '1' ? null : '…',
confidence: process.env.FAKE_SEDIMENT_WEAK === '1' ? 0.3 : 0.88,
```

验证（`FAKE_SEDIMENT_WEAK=1 node scripts/fake-upstream.mjs 8000` + 正常跑一条解题目）：

```
id=49 status=draft confidence=0.30 method_md is null=t
gate_report=[{"rule":"confidence","result":"fail","reason":"置信度 0.30 低于阈值 0.55"},
             {"rule":"solutionDepth","result":"pass","reason":"解析正文 292 字"},
             {"rule":"methodPresent","result":"fail","reason":"缺少可迁移的方法/套路描述"},
             {"rule":"errorCauseEvidence","result":"pass","reason":"错因依据合规"}]
```

注意：弱模式下 `a34.mjs` 有 2 条断言会「FAIL」——`draft` 不计入 `sedimentCount`、也不进 kp 详情的 `sediments[]`，这是 §5 口径 26 的预期行为，不是缺陷。

---

## 4. A39：生命周期清理

新增 `demo/src/main/java/com/glean/job/RetentionTask.java`（`JdbcTemplate` 直写 SQL，避免为清理再造一堆 Mapper）：

| 任务 | 触发 | 行为 |
|---|---|---|
| `purgeExpiredImages()` | `@Scheduled(cron="0 10 3 * * *")` | 取 `page.deleted_at IS NULL AND created_at < now() - interval '10 days'` **且该页没有任何 confirmed 沉淀**的页 → 删原图文件 + 该页各题的 `crop/{questionId}.jpg`；**page 行与 `image_path` 保留** |
| `purgeSoftDeleted()` | `@Scheduled(cron="0 20 3 * * *")` `@Transactional` | `deleted_at < now() - interval '7 days'` 的 sediment / question / page 行，按外键从子到父删：`review_record → card_sediment → review_item → sediment → message → session → question → page` |

「原图过期」不加列：文件被删后 `GET /api/files/{kind}/{id}` 仍然走 `GLEAN-2001 + details.expired=true`，复习清单的 `imageAvailable=false` 也由此推出（`Files.exists` 判定）。

### 4.1 验收（`demo/src/test/java/com/glean/job/RetentionTaskTest.java`，真库 + 真文件）

| 用例 | 断言 |
|---|---|
| `expiredPageImageIsDeletedButPageRowStays` | 文件 `exists=false`；`page` 行仍存在（契约靠 `image_path` 判过期） |
| `confirmedSedimentPinsImage` | 有 confirmed 沉淀的页 → 文件保留 |
| `softDeletedRowsArePurgedAfterRetention` | `deleted_at=now()-8d` 的 page/question/sediment 行 → count 全 0 |

`Tests run: 3, Failures: 0, Errors: 0`。

---

## 5. A40：部署补齐

| 文件 | 说明 |
|---|---|
| `demo/Dockerfile` | `eclipse-temurin:21-jre`；`JAVA_TOOL_OPTIONS="-Xmx512m -XX:MaxMetaspaceSize=192m -XX:ActiveProcessorCount=2 -XX:+ExitOnOutOfMemoryError"`；`ENTRYPOINT java -jar /app/glean.jar --spring.profiles.active=compose` |
| `demo/src/main/resources/application-compose.yml` | 容器内 `db:5432`、Hikari 4/1、swagger 关、上传目录 `/data/upload` |
| `demo/nginx/glean.conf` | `/api/` 反代 `app:8080`；**`proxy_buffering off`**、`proxy_read_timeout 600s`、`client_max_body_size 12m`、`gzip off` |
| `demo/docker-compose.yml` | `db` + `app`（profile `full`）+ `nginx`（profile `full`）；命名卷 `demo_glean_pgdata` / `demo_glean_upload` |
| `demo/.dockerignore` | 构建上下文瘦身（排除 `.mvn-home/`、`.tmp/`、`target/classes` 等；保留 `target/glean.jar`） |
| `demo/scripts/backup-db.sh` / `backup-db.ps1` | `pg_dump -Fc` → `demo/backup/glean-<stamp>.dump`，保留 7 份，<1KB 视为失败并删除；ps1 是 Windows 版（`cmd /c` 落盘二进制） |

起法：

```powershell
cd demo
.\mvnw.cmd -B -DskipTests package                 # 先出 jar
docker compose --profile full up -d               # db + app + nginx
# 本地 dev 后端占着 8080 时：$env:GATEWAY_PORT='8090'; docker compose --profile full up -d
```

### 5.1 验收（`demo/.tmp/exp/a40-nginx.mjs`，经 Nginx `:8090` 全链路）

```
PASS register 201 / expiresIn=7200
PASS create page 201 / page has questions        （真上游拆题 20648 ms，5 题）
PASS solve 200 / content-type sse
PASS done has usage / done has jobId
PASS events order meta first / has deltas / answer has markdown
INFO 首帧 delta 388 ms，总耗时 3804 ms，帧数 287
PASS SSE not buffered by nginx (first delta < 3000ms)
PASS file 200 via nginx / content-type image / bytes > 0
PASS solveState done
A40 RESULT: 16 passed, 0 failed
```

备份：`scripts/backup-db.ps1` 实跑产出 `backup/glean-20261122-151449.dump (467736 bytes)`。

### 5.2 两个环境坑（写下来省下一次的时间）

1. **Docker Hub 拉取卡死**：`eclipse-temurin:21-jre` 通过配置的镜像站在 `39.85MB / 53.23MB` 卡了 28 分钟。改用 `docker pull docker.m.daocloud.io/library/eclipse-temurin:21-jre` 后 45 秒完成，再 `docker tag` 成本地名即可复用 `FROM eclipse-temurin:21-jre`。
2. **compose 项目名会决定卷名**：旧 db 容器挂在 `demo_glean_pgdata`。若 compose 里写 `name: glean`，会新建空卷 `glean_glean_pgdata` 并跑一遍空库迁移。已改回 `name: demo`，容器名 `demo-db` / `demo-app` / `demo-nginx`。

---

## 6. 回归总表（同一份 `demo/target/glean.jar`）

| 项 | 结果 |
|---|---|
| `.\mvnw.cmd -B test` | **26 tests / 0 failures / 1 skipped**（跳过的是需要真实 Key 的 embedding 用例） |
| `node demo/scripts/smoke-m1.mjs` | **85/85** |
| `node demo/scripts/smoke-m1-edge.mjs` | **27/27** |
| `node demo/.tmp/exp/a34.mjs`（A20/A34 知识点挂载） | **13/13**（正常模式） |
| `node demo/.tmp/exp/a40-nginx.mjs`（A40 反代全链路） | **16/16** |
| `RetentionTaskTest` | **3/3** |

---

## 7. 未闭合

1. **A41 价目校准**：`glean.cost.price.*` 仍是 DeepSeek 官方价（输入 2.00 / 输出 8.00 元每百万 token），而实际两个模型都走百炼计费 → `llm_call_log.cost_cny` 只能当相对量。等百炼账单口径（todos 说等额度用尽）。
2. **历史沉淀的 `knowledge_point_ids`**：V6 只解决「以后」，历史行要么跑 `demo/scripts/recompute-kp.sql`，要么重跑 P4。
3. **`mastery` 仍全 null**：要有一次复习记录才有样本，属预期。
4. **清理任务没在真时钟上等过**：用 `RetentionTaskTest` 直接调用方法验证，避免了「等 03:10」；cron 表达式本身未做时间旅行验证。
5. **Nginx 只做 `/api/` 与健康检查**，静态前端产物不在本仓（前端由另一对话构建）。

---

## 8. 给前端的话

1. `POST /api/pages` 的 `Idempotency-Key` **必带**（缺 → `GLEAN-9001` + `details.fields`）。
2. 沉淀 `status=draft` 的样本用于走查「闸门未过」界面：假上游加 `FAKE_SEDIMENT_WEAK=1` 起，解任意一题即可产出；`draft` **不计入** `sedimentCount`，也不进知识点详情。
3. 公共库 40 题全部 `provenance.verifiedBy="pending"` → UI 需标「待复核」（§5 口径 20）。
4. `mastery=null` 显示「—」，不是 0。
5. 经 Nginx 部署时前端要打 `http://<host>:<GATEWAY_PORT>/api`，SSE 那条请求不要自己加 `compression`/buffer 层。
