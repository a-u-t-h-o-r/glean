# backend · refactor-consolidated-001 包 B 交付（A106 / A107 / A108 / A96 / A109）

> 版本：v1.0（2026-11-28）｜来源：`docs/refactor-consolidated-001.md` §3 包 A/B（契约 v1.26–v1.29 路线）
> 范围：本轮按 **A106 → A107 → A108 → A96 → A109** 顺序落地；A110–A112 与前端 B76–B78 不在本轮。
> 纪律：迁移号自 V12 起连续（V12、V13），未跳号；`/api/admin/**` 全部 `hasRole('ADMIN')`；`cost_cny` 类输出带「估算·价目未校准」。

---

## 0. 结论先行

| 编号 | 事项 | 状态 | 关键证据 |
|---|---|---|---|
| **A106** | `V12__user_role.sql` + JWT 过滤器读库角色 | ✅ | `app_user.role` 列 + CHECK 约束；`admin_demo` 改成 ADMIN 后**无需重新登录**即可访问管理端 |
| **A107** | `GET /api/admin/stats` | ✅ | `totalCalls=1235`、`byPurpose=7` 类、`byDay=8` 天、`costNote="估算·价目未校准"` |
| **A108** | `/api/public/**` 移出匿名白名单，改 `hasRole('ADMIN')` | ✅ | 匿名 401、普通用户 403、admin 200 |
| **A96** | 学科词表四个管理端点 | ✅ | 列表/启用/停用/合并；合并实测改写 1 道历史题并把源 code 标 DISABLED |
| **A109** | 公共库列表 + 停用/恢复 | ✅ | `total=40`、行带 `knowledgePointCode`/`verifiedBy`/`sedimentRefCount`；PATCH 幂等 |

**总判据**：`mvnw -B test` = `Tests run: 62, Failures: 0, Errors: 0, Skipped: 11`；非 admin 访问三个 `/api/admin/**` 端点均 `403 GLEAN-1006`（探针 23/23 通过）。

---

## 1. A106 角色

| 文件 | 改动 |
|---|---|
| `demo/src/main/resources/db/migration/V12__user_role.sql` | `app_user.role varchar(16) NOT NULL DEFAULT 'USER'` + `app_user_role_check CHECK (role IN ('USER','ADMIN'))` + COMMENT（幂等：`IF NOT EXISTS` / `DO $$`） |
| `demo/src/main/java/com/glean/domain/entity/AppUser.java` | 加 `String role` |
| `demo/src/main/java/com/glean/config/JwtAuthenticationFilter.java` | 注入 `AppUserMapper`，按 `user.role` 生成 `ROLE_ADMIN` / `ROLE_USER`；用户不存在 → `GLEAN-1001` |
| `demo/src/main/java/com/glean/config/SecurityConfig.java` | `.requestMatchers("/api/admin", "/api/admin/**").hasRole("ADMIN")` |

要点：角色**读库**而不是写进 token，改角色即时生效（改完不用重新登录）。

---

## 2. A107 管理台看板数据

`GET /api/admin/stats?from=&to=`（默认近 30 天，按 Asia/Shanghai 切天）。

```json
{
  "range": {"from": "2026-10-30", "to": "2026-11-28"},
  "totalCalls": 1235, "totalTokensIn": 812345, "totalTokensOut": 456789,
  "estimatedCostCny": 2.3456,
  "costNote": "估算·价目未校准",
  "byPurpose": [{"purpose":"SOLVE","calls":420,"tokensIn":…,"tokensOut":…,"estimatedCostCny":…}],
  "byDay": [{"date":"2026-11-28","calls":37,"tokensIn":…,"tokensOut":…,"estimatedCostCny":…}],
  "users": {"total": 41, "activeLast7d": 3}
}
```

口径说明：`estimatedCostCny` 直接聚合 `llm_call_log.cost_cny`，而单价仍是 DeepSeek 官方价、实际走百炼（A41 未做）→ 所有成本字段必须与 `costNote` 同屏展示，禁止单独展示金额。

---

## 3. A108 公共库可见性

- 删除 `SecurityConfig` 里的 `/api/public/**` 匿名白名单；
- 新增 `.requestMatchers("/api/public", "/api/public/**").hasRole("ADMIN")`；
- 三个只读端点（`GET /api/public/knowledge-points`、`.../{id}`、`/api/public/questions/{id}`）本身不变，权限由链上统一收紧。

实测：匿名 401 `GLEAN-1001`｜普通用户 403 `GLEAN-1006`｜admin 200。

> 前端影响：普通用户的「公共库」页签必须去掉或降级为「无权限」，否则会看到 403 —— B78 管理台页面接手该能力。

---

## 4. A96 学科词表

| 文件 | 改动 |
|---|---|
| `demo/src/main/resources/db/migration/V13__subject_vocab.sql` | 新表 `subject(code PK ~ ^[A-Z][A-Z0-9_]{0,31}$, label, origin∈SEED/MODEL/ADMIN, status∈ACTIVE/PENDING/DISABLED, sort_order, created_at)`；seed `MATH/数学`、`NETWORK/计算机网络`（`SEED`+`ACTIVE`，`ON CONFLICT DO NOTHING`）；把 `question`/`sediment`/`knowledge_point`/`public_question` 四处 `subject` CHECK 放宽为同款 code 形态（合并与模型造词所需） |
| `domain/entity/Subject.java`、`mapper/SubjectMapper.java` | 词表实体与 Mapper |
| `service/AdminSubjectService.java`、`controller/AdminSubjectController.java` | 四个端点 |

端点与实测：

| 端点 | 结果 |
|---|---|
| `GET /api/admin/subjects`（`?status=PENDING` 可用） | 200，`total=2`（MATH/NETWORK），每行带 `questionCount`/`sedimentCount` |
| `POST /api/admin/subjects/{code}/activate` | 200，`status=ACTIVE` |
| `POST /api/admin/subjects/{code}/disable` | 200，`status=DISABLED` |
| `POST /api/admin/subjects/{code}/merge` body `{"into":"MATH"}` | 200 `{"code":"MODEL_KIN","status":"DISABLED","into":"MATH","questionsRewritten":1,"sedimentsRewritten":0}`；库内 `question.subject` 已改写、源 code 保留为 DISABLED |

未知 code → `404 GLEAN-2006`：
**说明**：`GLEAN-6001` 的契约定义只覆盖「知识点/公共题不存在」，学科词表项不属于该范围，故按通用 `2006` 返回（如需统一为 6001，改一处枚举即可）。

---

## 5. A109 公共库管理

| 端点 | 说明 |
|---|---|
| `GET /api/admin/public-questions` | 分页 + 筛选 `subject` / `knowledgePointId` / `q`（题干 ILIKE）/ `isActive` / `verifiedBy`；行含 `id, knowledgePointId, knowledgePointCode, subject, stemMd, finalAnswer, difficulty, isActive, verifiedBy, provenance, sedimentRefCount, updatedAt` |
| `PATCH /api/admin/public-questions/{id}` | body `{"isActive": boolean}`；**幂等**（同值重复调用 200 原值）；只改 `is_active`，不做物理删除（口径 96） |

实测：`total=40`；首行 `knowledgePointCode=MATH.CALC.LIMIT.EQUIV`、`verifiedBy=assumed`、`sedimentRefCount=1`；停用后 `?isActive=false` 能筛到、恢复后回到 `true`；PATCH 不存在 → `404 GLEAN-6001`。

**引用计数口径**：`sediment` 表没有指向 `public_question` 的外键，故按「沉淀正文里的引用标记 `[公共题#id]`」统计（与 api-spec §6.7 规则 6 的标记同一口径）。若后续给沉淀加显式引用列，这里的 SQL 换成 join 即可。

---

## 6. 迁移与运行态

```
19:17:38  Migrating schema "public" to version "12 - user role"
19:17:38  Migrating schema "public" to version "13 - subject vocab"
19:17:38  Successfully applied 2 migrations ... now at version v13
19:17:39  Started GleanApplication in 8.135 seconds
```

- schema version **13**；`flyway_schema_history` V12/V13 均 `success=t`。
- 8080 跑 `--spring.profiles.active=local,local-fake`（回归口径，零外部费用）；8000 假上游默认模式。
- 管理账号：`admin_demo` / `admin12345`（uid 312，`role=ADMIN`，仅本地）。

---

## 7. 回归与验收

| 命令 / 探针 | 结果 |
|---|---|
| `mvnw -B test` | `Tests run: 62, Failures: 0, Errors: 0, Skipped: 11` |
| `node demo/.tmp/exp/round026-admin.mjs` | **23 passed, 0 failed**（含 3 条非 admin 403 判据） |
| `node demo/scripts/smoke-m1.mjs` | 通过 85 条，失败 0 条 |
| `node demo/scripts/smoke-m1-edge.mjs` | 通过 27 条，失败 0 条 |

> 注意：`smoke-m1` 一次跑会连打多次登录，撞「5 次/分钟/IP」限流 → 前一次 `429 GLEAN-9004` 属预期；间隔 60 s 重跑即 85/85。

---

## 8. 未闭合（按 §3 包 B 剩余）

1. **A110/A111/A112**（CSV 预检 / 执行 / 批次回滚）与两张审计表 `public_import_batch` / `public_import_row` 未做 → 迁移号将从 **V14** 起。
2. **学科自动识别接线**（模型造词落 `PENDING`）与 `GET /api/meta/subjects`、`PATCH /api/questions/{id}/subject` 属包 E / v1.29 剩余部分，本轮只落了词表与管理端。
3. 前端 **B76/B77/B78**（`/admin` 独立 layout、看板、公共库页签）未做；当前公共库对普通用户 403，需 B78 接手。
4. 包 A 的 `git init` 与 `docs/INDEX.md` 未做（不在本轮编号内）。