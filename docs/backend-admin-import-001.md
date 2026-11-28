# backend · todos-023 交付（A113 + A110–A112）

> 版本：v1.0（2026-11-28）｜来源：`docs/agent-todos-023.md`（§2.1 A113、§2.2 三条核对、§2.3 A110–A112）
> 契约基线：api-spec **v1.26 → v1.27**（导入三端点即本轮的 v1.27 增补，字段名未改动任何既有端点）
> 迁移：**V14**（`public_import_batch` / `public_import_row`），V12/V13 已在上一轮落地，号段连续未跳。

---

## 0. 结论先行

| 编号 | 事项 | 状态 | 关键证据 |
|---|---|---|---|
| **A113** | `GET /api/auth/me` 增 `role`（读库） | ✅ | 普通用户 `USER`、`admin_demo` `ADMIN`、**改库后不重新登录**同一 token 即变 `ADMIN` 且能进 `/api/admin/stats`（200） |
| **A110** | `POST /api/admin/public-questions/import/preview` 预检 | ✅ | 2 行 → `{"new":2,"error":0}`；**预检不写公共库**（同题干查询 total=0）；非 level=3 知识点 → `error=1` 且给出原因 |
| **A111** | `POST /api/admin/public-questions/import` 执行 | ✅ | `inserted=2` → 库内 +2；同 sha256 再预检 `reused=true` 且复用同批次；含 error 的批次 → `400 GLEAN-2009` |
| **A112** | `POST /api/admin/public-questions/import/{batchId}/rollback` 回滚 | ✅ | `deleted=2, partial=false` → 库内清零；重复回滚 → `400 GLEAN-2009`（状态非 applied） |

**总判据**：`mvnw -B test` = `Tests run: 62, Failures: 0, Errors: 0, Skipped: 11`；导入探针 **18/18**；`smoke-m1` **85/85**、`smoke-m1-edge` **27/27**；schema **v14**。

---

## 1. A113 · `me.role`

| 文件 | 改动 |
|---|---|
| `demo/src/main/java/com/glean/domain/dto/MeResponse.java` | 末尾追加 `String role`（`id, username, displayName, profile, profileCompleted, createdAt, role`） |
| `demo/src/main/java/com/glean/service/AuthService.java` | `me(...)` 用 `normalizeRole(user.getRole())`；新增私有 `normalizeRole(String)`：`ADMIN`（忽略大小写）→ `"ADMIN"`，其余/空 → `"USER"` |

口径：**只作前端展示管理入口的依据**，鉴权仍由 `/api/admin/**` 的 `403 GLEAN-1006` 说话（不要在前端用它做安全判断）。

验收（`demo/.tmp/exp/round027-a113.mjs` 6/6 通过）：

| 判据 | 实测 |
|---|---|
| 普通用户登录 → `me.role` | `USER` |
| `admin_demo` 登录 → `me.role` | `ADMIN` |
| 原六键仍在 | `id,username,displayName,profile,profileCompleted,createdAt,role` |
| `UPDATE app_user SET role='ADMIN'` 后**不重新登录** | 同一 token：`USER → ADMIN`，且 `GET /api/admin/stats` 立刻 200；回滚为 `USER` 后同一 token 又变回 `USER` |

---

## 2. §2.2 三条核对结果（逐条回答）

| 问题 | 实测行为 | 建议 |
|---|---|---|
| `merge(MATH → MATH)` 返回什么 | `400 GLEAN-9001`，`details.fields.into="不能并入自身"` | 契约 v1.26 若写「应拒绝」可保留笼统描述；若要写具体码，建议写 `GLEAN-9001 + details.fields.into` |
| `merge` 的 `into` 非 ACTIVE | **本轮已按契约补齐**：`400 GLEAN-2009`，`details.reason="并入目标 NETWORK 当前状态为 DISABLED，仅可并入 ACTIVE 学科"`（改动文件 `demo/src/main/java/com/glean/service/AdminSubjectService.java` 的 `merge(...)`，判据 `!\"ACTIVE\".equals(targetSubject.getStatus())`） | 契约 v1.26 的写法（`GLEAN-2009`）现在成立，无需改措辞 |
| `MODEL_KIN` 残留行 | 已从库内删除（`DELETE FROM subject WHERE code='MODEL_KIN'`）；当前 `subject` 表只有 `MATH`、`NETWORK` 两行且均 `ACTIVE` | 管理台列表已干净 |

---

## 3. A110–A112 · 公共库 CSV 导入

### 3.1 迁移 V14

`demo/src/main/resources/db/migration/V14__public_import.sql`：

- `public_import_batch(id, filename, sha256, total_rows, new_count, update_count, skip_count, error_count, status ∈ validated|applied|rolled_back|failed, created_by → app_user, created_at, applied_at)`
- `public_import_row(id, batch_id → batch ON DELETE CASCADE, line_no, action ∈ insert|update|skip|error, kp_code, question_id, before_jsonb, after_jsonb, message)`
- 索引 `ix_import_row_batch`、`ix_import_batch_sha`。

### 3.2 三个端点

| 端点 | 行为 |
|---|---|
| `POST /api/admin/public-questions/import/preview`（multipart `file`） | 解析 + 逐行判定 → 写审计批次（`status=validated`）→ 返回 `{batchId, filename, sha256, totalRows, summary:{new,update,unchanged,conflict,error}, rows:[{lineNo,action,kpCode,questionId,message}], status, reused}`。**不写公共库**。限 5 MB / 2000 行，超限 `422→400 GLEAN-2009`（见 §5 偏差 ①）。 |
| `POST /api/admin/public-questions/import`（`{batchId}`） | 只接受 `validated` 且 `error_count=0`；单事务 upsert；`insert`→新增、`update`→按 `(knowledge_point_id, md5(stem_md))` 命中改写、`skip`→跳过；完成置 `applied` 并写 `applied_at`。同 `sha256` 已有 `applied` 批次时直接返回旧批次（幂等）。 |
| `POST /api/admin/public-questions/import/{batchId}/rollback?force=false` | 只对 `applied` 生效；`insert` 行**未被引用**（沉淀正文 `[公共题#id]` 标记）→ 物理删除，被引用 → `is_active=false` 并 `partial=true`；`update` 行按 `before_jsonb` 还原；置 `rolled_back`。超 24h 需 `force=true`。 |

### 3.3 校验规则（`docs/public-library/tools/verify.mjs` 的子集，口径 98）

| 规则 | 违规结果 |
|---|---|
| `knowledge_point_code` 存在、`is_active=true`、`level=3` | `error`：「知识点 X 不是 level=3（实际 2）」 |
| `subject` 与知识点一致（CSV 有 `subject` 列时） | `error` |
| `stem_md` 长度 10–2000，且**禁止** `\(` `\)` `\[` `\]` | `error` |
| `solution_md` 长度 ≥40 | `error` |
| `answer` 必填；若题面含 ≥2 个选项字母 → 必须是 `选 X：<选项原文>` 且 X 在选项内 | `error` |
| `method_md` ≤300、`pitfalls_md` ≤120、`difficulty` ∈ 1–5 | `error` |
| `provenance` 五键齐全（`url/page/year` 可 null）、`source` 与 `verifiedBy` 必填、`verifiedBy ∈ {pending, assumed, verified}` | `error` |
| 库内该题已是 `verified` 而 CSV 降级为 assumed/pending | `conflict`（计入 `error_count`，拒绝执行） |
| 同一知识点下题干完全重复（同 `md5(stem_md)`） | `error` |

CSV 列以**真实文件为准**：`knowledge_point_code, subject, stem_md, solution_md, answer, method_md, pitfalls_md, difficulty, provenance, is_active`（`final_answer` 作为 `answer` 的别名接受，兼容 admin 文档旧写法）。

### 3.4 验收（`demo/.tmp/exp/round027-import.mjs`，18/18）

```
匿名 preview → 401                       普通用户 preview → 403 GLEAN-1006
preview 200 summary={new:2,error:0}       逐行 insert ×2
预检不写入公共库 total=0                  非 level=3 → error=1（含原因）
含 error 批次 apply → 400 GLEAN-2009      apply → inserted=2 且库内 +2
同 sha256 再预检 reused=true 同批次       rollback → deleted=2 partial=false，库内清零
重复回滚 → 400 GLEAN-2009                 第二批 preview new=1 → apply inserted=1 → rollback deleted=1
```

---

## 4. 实现侧四点须知

1. **单事务执行**：`apply` 任一行失败即整批回滚，批次保持 `validated`（可修 CSV 后重试）；因此没有「部分成功」的 `failed` 状态——`failed` 仅保留给未来需要分批执行的场景。
2. **更新按题干定位**：`update` 行用 `(knowledge_point_id, md5(stem_md))` 二次定位，预检与执行间若有人改了题干不会误改别的题（会退化为插入）。
3. **回滚判引用**：公共题与 `sediment` **没有外键**，判据是沉淀正文里的 `[公共题#id]` 标记（与 §6.7 规则 6、A109 的计数口径一致）。
4. **`role` 不进 token**：`me.role` 与 JWT 过滤器都读库，因此改角色即时生效、无需重登（判据 3 的关键）。

---

## 5. 两处与设计文档的偏差（需知晓）

1. `docs/public-library-admin-001.md` 写「超过 5 MB/2000 行 → `422 GLEAN-2009`」，而 api-spec §7 里 `GLEAN-2009` 的 HTTP 状态是 **400**。本轮按契约取 **400**（码不变），若契约要改 422 需同步 §7。
2. 设计文档的 CSV 列里有 `options_md`（可选），真实 `docs/public-library/public_questions.csv` 无该列。本轮以真实文件为准（无 `options_md`），选择题校验改为「从 `stem_md` 提取选项字母 + 校验 `answer` 抄原文」。

---

## 6. 回归与运行态

| 命令 | 结果 |
|---|---|
| `mvnw -B test` | `Tests run: 62, Failures: 0, Errors: 0, Skipped: 11` |
| `node demo/.tmp/exp/round027-a113.mjs` | 6/6 |
| `node demo/.tmp/exp/round027-import.mjs` | 18/18 |
| `node demo/scripts/smoke-m1.mjs` | 85/85 |
| `node demo/scripts/smoke-m1-edge.mjs` | 27/27 |

运行态：8080 = `--spring.profiles.active=local,local-fake`（job `pwsh-b2d9cc4a683745f0`），8000 假上游默认模式；`demo-db` 15432 healthy；schema **v14**；`public_import_batch` 已清空（探针自清）。

> 踩坑记录：`JdbcTemplate.queryForList` 对 `timestamptz` 返回 `java.sql.Timestamp`，直接 `(OffsetDateTime)` 强转会 `ClassCastException` → 统一走 `ts(Object)` 转换（`PublicImportService`）。

---

## 7. 未闭合

1. 前端 **B71**（隐藏公共库页签 + 请求数 0）由前端侧执行；导入向导 `AdminPublicQuestionsView.vue` 的按钮解除禁用即可接本轮三端点（preview → apply → rollback）。
2. `subject` 自动识别（模型造词落 `PENDING`）与 `GET /api/meta/subjects` 仍未接线（属包 E）。
3. A41 价目校准仍阻塞（`costNote` 继续标注「估算·价目未校准」）。
