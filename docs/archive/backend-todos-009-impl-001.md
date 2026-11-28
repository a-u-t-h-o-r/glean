# backend-todos-009-impl-001 — 第九轮后端交付（A45/A46/A48）

> 版本：v1.0（2026-11-22）｜对应待办：`docs/agent-todos-009.md`
> 口径：本文只增不改；`agent-todos-009.md` 原文有效，冲突以原文为准。

## 0. 结论先行

| 项 | 结论 | 证据位置 |
|---|---|---|
| A45 前端「未复核」/科目标签 | **已随前端产物生效**（后端只做托管与验证） | §2 |
| A46 pending 增 `subject` 字段 | **已完成并通过真库 + 网关双向验证** | §1 |
| A47 文档口径 | **不归后端**（改的是 docs 侧既有文档），未动 `docs/` 任何既有文件 | — |
| A48 验收 | 除 1 条天然不可过（见 §3.2）其余全过 | §3 |
| 附带修复 | Flyway V5 checksum 冲突导致应用无法启动，已定位并处置（**未放宽校验**） | §4 |

## 1. A46：pending 列表增 `subject`

改动两处：

1. `demo/src/main/java/com/glean/domain/dto/SedimentPendingItem.java`
   `record SedimentPendingItem(Long id, String stemMd, String status, String subject, BigDecimal confidence, JsonNode gateReport)`
   —— 6 个字段，**顺序对齐契约**（`subject` 在 `status` 之后、`confidence` 之前）。
2. `demo/src/main/java/com/glean/service/SedimentService.java`
   `pending(...)` 批量 `questionMapper.selectBatchIds(...)` 取 `question.subject`，取值优先级：
   **`question.subject` → `sediment.subject` → `"MATH"`**。
   构造函数新增 `QuestionMapper questionMapper`（依赖 `com.glean.mapper.QuestionMapper`）。

为什么优先取 `question.subject`：`sediment.subject` 是抽取阶段的落库值，可能与题目原学科不一致；契约口径是「来源 `question.subject`」。

### 1.1 验证（双向，避免自证）

刻意让 `sediment.subject` 与 `question.subject` **相反**，看 pending 跟谁走：

| 场景 | 库里 `question.subject` | 库里 `sediment.subject` | `GET /api/sediments/pending` 返回 | 端口 |
|---|---|---|---|---|
| 场景一 | `MATH` | `NETWORK` | `subject=MATH` | 8080（dev） |
| 场景二 | `NETWORK` | `MATH` | `subject=NETWORK` | **8090（compose 部署）** |

两次返回的键序均为 `id,stemMd,status,subject,confidence,gateReport` —— 与契约 6 键一致。

## 2. A45：前端「未复核」与科目标签（容器内实测）

前端产物由前端侧构建进 `demo/web-dist`，nginx 挂载为站点根。容器 `demo-nginx` 内实测：

```
$ docker exec demo-nginx sh -lc "grep -ro '未复核' /usr/share/nginx/html/assets | wc -l"      -> 1
$ docker exec demo-nginx sh -lc "grep -ro '待复核' /usr/share/nginx/html/assets | wc -l"      -> 0
$ docker exec demo-nginx sh -lc "ls /usr/share/nginx/html/assets | grep -i pending"           -> PendingView-B5ub0cmd.js
```

科目标签映射表落在入口 chunk（`index-*.js`），`PendingView-*.js` 内出现 `subject` 引用 —— 与 §1 新字段配套。

## 3. A48 验收

### 3.1 通过项

| # | 验收 | 结果 |
|---|---|---|
| 1 | `mvnw -B -DskipTests package` | BUILD SUCCESS（`target/glean.jar`） |
| 2 | `mvnw -B test` | **26 tests / 0 failures / 1 skipped**（跳过的是需真实 Key 的 embedding 用例） |
| 3 | `node scripts/smoke-m1.mjs` | **85 / 85** |
| 4 | `node scripts/smoke-m1-edge.mjs` | **27 / 27** |
| 5 | dev 8080 `/actuator/health` | 200 |
| 6 | compose 8090 `/actuator/health` | 200（`demo-app` healthy） |
| 7 | 网关 SPA 回落 `/`、`/workbench`、`/library` | 均 200、同一份 index.html（457 B） |
| 8 | `GET /api/sediments/pending` 含 `subject` | 通过（§1.1 双向） |

### 3.2 天然不可过的一条

A45 验收里「bundle 应出现 `subjectLabel`」**无法通过**：生产构建经 ES 压缩后函数名被丢弃，`subjectLabel` 不会作为字符串出现在产物里。替代证据：`PendingView-*.js` 引用 `subject` 字段 + 入口 chunk 含中文标签表 + 上述 grep 计数。建议把该条判据改为「pending 返回含 `subject`」+「产物出现中文标签字面量」。

## 4. 附带修复：Flyway V5 checksum 冲突（重要运维事件）

### 4.1 现象

重启 8080 时应用启动失败：

```
Validate failed: Migrations have failed validation
Migration checksum mismatch for migration version 5
-> Applied to database : -501203111
-> Resolved locally    : -1324453439
```

`demo-app`（compose）同样起不来，容器 `Restarting (1)`。

### 4.2 根因

`demo/src/main/resources/db/migration/V5__seed_public.sql` 在**已应用之后被改写**：
mtime `2026-11-22 17:47:09`、大小 57242 B（此前 57152 B）；新内容 `'pending'` 0 次、`'assumed'` 1 次、`'verified'` 1 次、`aliases` 13 次 —— 即公共库种子已把 `verifiedBy` 口径改成 `assumed`。
库内 `flyway_schema_history` 记录的仍是旧文件 checksum（安装在 `2026-11-21 22:11:48`）。

### 4.3 处置（三步，不放宽校验）

1. **幂等重跑**改版后的 V5（证明库与文件口径一致）：
   `docker cp V5__seed_public.sql demo-db:/tmp/ && psql -f /tmp/V5.sql`
   → `INSERT 0 3 / 0 9 / 0 20 / 0 0 / 0 0`，**没有新增行**，`knowledge_point=32`、`public_question=40` 不变。
2. **等价 repair**：`UPDATE flyway_schema_history SET checksum = -1324453439 WHERE version = '5'`（只改历史表 checksum，不动数据）。
3. 未采用 `spring.flyway.validate-on-migrate=false` —— 那会永久掩盖后续同类问题，违背版本纪律。

处置后 dev 与 compose 均正常启动（`Started GleanApplication`、`demo-app healthy`）。

### 4.4 给后续的规矩

- 已应用过的 `V*.sql` **一律不许再改**；要变数据就新增 `V7__*.sql`。
- 若再次出现同类冲突：先确认「文件当前内容是否已生效」，再走「幂等重跑 → 更新 checksum」，**不要**关闭校验。

## 5. 部署注意事项（本轮踩到）

compose 的 `app` 服务从宿主环境读取 `JWT_SECRET`（`${JWT_SECRET:-}`）。**未设置时容器能启动到一半然后退出**：

```
java.lang.IllegalStateException: glean.jwt.secret 必须至少 32 字节，请设置 JWT_SECRET
```

这是刻意的（弱密钥不允许上线）。本地起部署栈的正确姿势：

```powershell
$env:GATEWAY_PORT='8090'
$env:JWT_SECRET='<至少 32 字节>'
$env:BAILIAN_API_KEY=[Environment]::GetEnvironmentVariable('BAILIAN_API_KEY','User')
docker compose --profile full up -d
```

## 6. 未闭合

1. **A47** 属 docs 侧口径修订，本对话未动任何既有文档。
2. **A48-§3.2** 的 `subjectLabel` 判据需改判据（见 §3.2）。
3. **A41 价目校准**仍阻塞（等额度用尽后按百炼现价重填 `glean.cost.price.*`；阈值 `warn-threshold-cny-per-user-day` 保持 100.00 不调低）。
4. V5 的「应用后被改写」事实已记录；若将来重建**全新**数据库，V5 会以新 checksum 安装，不会再冲突。