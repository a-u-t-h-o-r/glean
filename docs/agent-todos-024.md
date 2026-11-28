# 待办 024 —— round-027 三份交付核实结论 + 下一轮派发

- 版本：v1.0（2026-11-28 20:45）
- 核实对象：`docs/backend-admin-import-001.md`（A113 / A110–A112）、`docs/agent-todos-023-impl-001.md`（B71）、`docs/agent-todos-023-impl-002.md`（B77 真数据）
- 契约现状：**`docs/api-spec.md` v1.27**（导入三端点 + 两张审计表已收编，见 §4）
- 核实方式：读代码行 + 查库 + **自己跑测试**；三份文档的自述均不采信

---

## 0. 核实结论（先看这张表）

| 交付项 | 自述 | 我的实测 | 判定 |
|---|---|---|---|
| A113 `me.role` | 完成 | `demo/src/main/java/com/glean/domain/dto/MeResponse.java` 第七键 `String role`；`demo/src/main/java/com/glean/service/AuthService.java:137` 传 `normalizeRole(...)`、`:143` 定义该私有方法 | ✅ 成立 |
| A110 `import/preview` | 完成 | `demo/src/main/java/com/glean/controller/AdminPublicImportController.java:33` `@PostMapping("/preview")` + `multipart/form-data`；预检只写审计表 | ✅ 成立 |
| A111 `import`（执行） | 完成 | `:46` `@PostMapping`；`PublicImportService.apply` 单事务、已 applied 时返回全零计数（`:114-117`）、同 sha256 复用旧批次（`:126-130`） | ✅ 成立 |
| A112 `.../rollback` | 完成 | `:55` `@PostMapping("/{batchId}/rollback")` + `force` 参数；`PublicImportService:184-187` 超 24 小时需 `force=true` | ✅ 成立 |
| V14 迁移 | 完成 | `demo/src/main/resources/db/migration/V14__public_import.sql` 建 `public_import_batch`/`public_import_row` + 2 个索引；库内 `installed_rank=14` | ✅ 成立 |
| 后端测试 | 62/0/0/11 | 我自跑 `mvnw -B test` → `Tests run: 62, Failures: 0, Errors: 0, Skipped: 11`、BUILD SUCCESS | ✅ 成立 |
| B71 页签收口 | 完成、16/16 | `web/src/views/LibraryView.vue` 四处：`:80` `if (!admin.isAdmin) return`、`:124-131` `onMounted` 里 `ensure()` + 回 `'mine'`、`:133-140` `watch(tab)` 守卫、`:193` `v-if="isAdmin"`；`git diff` 只该文件 27+/4-，`web/src/api/public.ts` 未改 | ✅ 成立 |
| B77 真数据 | 12/12 | 库内 `llm_call_log` 1295 行（其 1267 是「近 30 天」窗口，口径一致）；`costNote` 同屏、`canvas=2` 有据 | ✅ 成立 |

---

## 1. 四处需要纠正交付方的地方（都不影响代码可用，但会影响下一轮判断）

### 1.1 「A113 落地后那 1 次 403 自动消失」——**只对管理员成立**

`docs/agent-todos-023-impl-001.md` §3 说「A113 落地后 `stores/admin.ts` 会短路，这 1 次 403 自动消失」。实测 `web/src/stores/admin.ts:36-40` 只判了 `role === 'ADMIN'`：

```
const role = auth.me?.role ?? null
if (role === 'ADMIN') { capability.value = 'admin'; return capability.value }
```

普通用户 `role === 'USER'` 时**继续往下走**到 `getAdminStats()` → 仍然每次硬刷新 1 次 403。**修法（B79）**：把 `unknown` 只留给「还没拿到 `me`」这一种情况——

```
if (role) { capability.value = role === 'ADMIN' ? 'admin' : 'denied'; return capability.value }
```

顺带：`web/src/stores/admin.ts` 顶部注释还写着「`app_user.role` 落在 api-spec v1.28」——**已过时**（v1.26 就落了），改成 v1.26/v1.27 口径。

### 1.2 「`GET /api/admin/stats` 字段仍不在契约」——**已过时**

`docs/agent-todos-023-impl-002.md` §3.2 的建议前提不成立：v1.26 已把该端点写进 §5.10；v1.27 又把导入三端点写进同一节，**管理台现在是 10 个端点**。下次引用契约前请 `grep '### 5.10' docs/api-spec.md` 看一眼版本。

### 1.3 「`public_import_batch` 已清空（探针自清）」——**不成立**

`docs/backend-admin-import-001.md` §6 如此写，库内实测 **3 行残留**：

| id | filename | status | total_rows | error_count |
|---|---|---|---|---|
| 9 | import-a.csv | rolled_back | 2 | 0 |
| 10 | import-bad.csv | **validated** | 1 | 1 |
| 11 | import-c.csv | rolled_back | 1 | 0 |

`rolled_back` 留作审计是对的；但 **id=10 那条 `validated`（error_count=1）永远执行不了**，留着只会让人误判「导入功能有半途批次」。→ **A115**。

### 1.4 设计文档的「422」作废，以契约为准（400）

`docs/public-library-admin-001.md` 写「超过 5 MB/2000 行 → `422 GLEAN-2009`」，而契约 §7 里 `GLEAN-2009` 的 HTTP 状态是 **400**。后端按 400 实现（正确）。以契约 §7 为准，设计文档那句 422 **作废**。

---

## 2. 后端待办

### 2.1 A114（推荐做，约 0.2 人日）：导入错误码语义

现状：导入的「文件 >5 MB / 行数 >2000 / 批次状态不对 / 超 24h 需 force」全部复用 `GLEAN-2009 SPLIT_CROP_INVALID`，其 message 是「拆分或框选参数非法」——管理台用户看不懂。

要改的 6 处（`demo/src/main/java/com/glean/service/PublicImportService.java`）：`:67`、`:83`、`:119`、`:123`、`:180`、`:185`。

新增两个码（契约 v1.28 收编，我这边会同步写）：

| 码 | HTTP | 语义 |
|---|---|---|
| `GLEAN-2010` `IMPORT_INVALID` | 400 | 导入文件或行内容非法（超过 5 MB / 超过 2000 行 / CSV 结构不可解析） |
| `GLEAN-2011` `IMPORT_STATE_INVALID` | 409 | 批次状态不允许该操作（含 error 不能 apply、非 applied 不能 rollback、超 24h 未 force） |

判据：① 上传 6 MB 文件返回 `400 GLEAN-2010` 且 `details.reason` 含实际大小；② 对 `error_count>0` 的批次 apply 返回 `409 GLEAN-2011`；③ 已 applied 批次重复 apply **仍返回 200**（幂等不能退化成错误）；④ 既有 2009 的其余用途（crop/split）**一个都不能动**。

### 2.2 A115（约 0.1 人日）：探针善后

① 删掉 `public_import_batch` 里 `status='validated' AND error_count>0` 的行（级联删 `public_import_row`）——这类批次永远不能执行；② 探针脚本收尾加上这一步；③ 写清保留口径：`applied`/`rolled_back` **永久保留**（审计），`validated` 且 `error_count=0` 的可以保留（等人执行）。

### 2.3 A116（可选，等所有者发话）：额度是否放宽

现在 5 MB / 2000 行。公共库现有 40 题，短期够用；若以后要整本导入再说，**本轮不动**。

---

## 3. 前端待办

### 3.1 B79（小，优先做）：消掉普通用户每次刷新那 1 次 403

见 §1.1。改 `web/src/stores/admin.ts` 的 `ensure()` 一处判定 + 顶部注释。

判据：① 普通用户登录后**硬刷新** `/workbench` → Network 面板里 `/api/admin/stats` 请求数 **0**；② `admin_demo` 仍能进 `/admin/dashboard`；③ 令牌过期/网络错误时 `capability` 保持 `unknown`（不缓存错误结论）；④ 退出登录后 `reset()` 仍清空。

### 3.2 B80：导入向导接线（原来 B78 的阻塞已解除）

三端点已在契约 v1.27 §5.10。UI 流程：

1. 选 CSV → `POST /api/admin/public-questions/import/preview`（`multipart/form-data`，字段名 `file`）；
2. 展示 `summary{new,update,skip,error}` + 逐行表（`rows[].lineNo/action/kpCode/message`）；`error>0` 时**禁用**「执行」按钮；
3. 执行 → `POST /api/admin/public-questions/import`，body `{batchId}`；**以响应里的 `batchId` 为准**（同 sha256 会复用旧批次，可能不等于请求值）；
4. 回滚 → `POST /api/admin/public-questions/import/{batchId}/rollback`；`partial=true` 要提示「有沉淀引用，已改为停用而非删除」。

**错误展示纪律**：A114 未落前，导入相关错误请显示 `details.reason`，**不要**显示 `message`（`message` 是「拆分或框选参数非法」）。

### 3.3 B71 已闭环，无后续动作

---

## 4. 我这边已做的文档动作

| 动作 | 结果 |
|---|---|
| `docs/api-spec.md` → **v1.27** | 新增 §3.21 `public_import_batch`、§3.22 `public_import_row`；§5.10 增导入三端点（管理台 10 个）；表数 20 → **22**、端点 62 → **65**；§5.1 `role` 改为「已返回」；§10 增 v1.27 行（含 2009 语义告示） |
| `docs/backend-guide.md:3`、`docs/frontend-guide.md:3` | 「依赖契约版本」同步 v1.27（两份格式各自保留） |
| `docs/refactor-consolidated-001.md` | 末尾追加「版本路线修订」：admin=v1.26、导入=v1.27 已落地；对话式顺延 **v1.28**、卡片 **v1.29**、学科 **v1.30**（范围没变，只是顺序换了） |

---

## 5. 一句话给两端

- **后端**：只做 A114（两个新错误码，6 处替换）+ A115（清掉 error_count>0 的 validated 批次）；先别动 5 MB / 2000 行额度。
- **前端**：B79（`stores/admin.ts` 一处短路，消掉普通用户的 1 次 403）→ B80（导入向导接线，三个端点已在 v1.27，**用响应里的 `batchId`**，错误显示 `details.reason`）。
