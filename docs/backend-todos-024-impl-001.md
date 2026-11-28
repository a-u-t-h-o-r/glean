# backend-todos-024-impl-001 — A114 + A115 实施记录

> 日期：2026-11-28 ｜ 契约基线：api-spec **v1.27** ｜ 依据：`docs/agent-todos-024.md` §2.1 / §2.2
> 范围：只做 A114（两个新错误码 + 6 处替换）与 A115（清掉 `error_count>0` 的 validated 批次）。
> **本轮不动** 5 MB / 2000 行额度（A116 未做）。

---

## 1. 结论先行

| 项 | 结论 | 证据位置 |
|---|---|---|
| A114 新增两码 | `GLEAN-2010 IMPORT_INVALID`(400)、`GLEAN-2011 IMPORT_STATE_INVALID`(409) | §2 |
| A114 六处替换 | `PublicImportService` 六处全换，该文件已无 `SPLIT_CROP_INVALID` | §2.2 |
| A114 判据① 超限 | 6 MB → `400 GLEAN-2010` + `reason` 含实际字节；2001 行 → `400 GLEAN-2010` + `reason` 含实际行数 | §3 判据① |
| A114 判据② 状态 | `error_count>0` 的批次 apply → `409 GLEAN-2011`；重复回滚 → `409 GLEAN-2011` | §3 判据② |
| A114 判据③ 幂等 | 已 applied 重复 apply **仍 200**，`inserted/updated/skipped/errors` 全 0 | §3 判据③ |
| A114 判据④ 2009 未串 | crop 非法 box、split 只给 1 段，**仍 `400 GLEAN-2009`** | §3 判据④ |
| A115 清理 | 脚本可重复执行，清理后 `validated AND error_count>0 = 0` | §4 |
| 回归 | `mvnw -B test` 62/0/0/11；`smoke-m1` 85/85；`smoke-m1-edge` 27/27 | §5 |

---

## 2. A114 改动

### 2.1 新增错误码（`demo/src/main/java/com/glean/common/error/ErrorCode.java`）

紧跟 `SPLIT_CROP_INVALID` 之后：

```java
IMPORT_INVALID("GLEAN-2010", org.springframework.http.HttpStatus.BAD_REQUEST, "导入文件或内容非法"),
IMPORT_STATE_INVALID("GLEAN-2011", org.springframework.http.HttpStatus.CONFLICT, "批次状态不允许该操作"),
```

### 2.2 六处替换（`demo/src/main/java/com/glean/service/PublicImportService.java`）

| 原行号 | 触发条件 | 新错误码 | `details.reason` 内容 |
|---|---|---|---|
| `:67` | 文件 > 5 MB | `GLEAN-2010` | `文件超过 5 MB（实际 {bytes} 字节）` |
| `:83` | 数据行 > 2000 | `GLEAN-2010` | `行数超过 2000（实际 {n}）` |
| `:119` | 批次非 `validated` 却要 apply | `GLEAN-2011` | 当前状态 + 只允许 validated 的说明 |
| `:123` | 批次 `error_count > 0` 却要 apply | `GLEAN-2011` | 错误行数 + 先修正后重新预检的提示 |
| `:180` | 非 `applied` 却要 rollback | `GLEAN-2011` | 当前状态 + 只允许 applied 的说明 |
| `:185` | 超 24h 未 `force=true` | `GLEAN-2011` | 批次应用时间 + `force=true` 的提示 |

复核命令与结果：`Select-String PublicImportService.java -Pattern 'SPLIT_CROP_INVALID'` → **0 命中**；`IMPORT_INVALID` 2 处、`IMPORT_STATE_INVALID` 4 处。

### 2.3 判据④的代码侧证据（其余 2009 用途一处未动）

`PageService.java:381/425/607/784/791/802`、`ImageUtil.java:78/128`、`AdminSubjectService.java:92` 全部仍是 `SPLIT_CROP_INVALID`。

---

## 3. A114 验收（探针 `demo/.tmp/exp/round028-a114.mjs`，**13 passed / 0 failed**）

| 判据 | 请求 | 实测 |
|---|---|---|
| ① 超大文件 | `preview` + 6 MB CSV | `400 GLEAN-2010`，`details={"reason":"文件超过 5 MB（实际 6291456 字节）"}` |
| ① 超行数 | `preview` + 2001 行 | `400 GLEAN-2010`，`details={"reason":"行数超过 2000（实际 2001）"}` |
| ② 含 error apply | `apply` 预检 `error=1` 的批次 | `409 GLEAN-2011` |
| ③ 首次 apply | 干净批次 | `200 {"status":"applied","inserted":1,...}` |
| ③ 重复 apply | 同一 `batchId` 再 apply | `200 {"status":"applied","inserted":0,"updated":0,"skipped":0,"errors":0}` —— **幂等未退化** |
| ② 重复 rollback | 同一 `batchId` 再 rollback | `409 GLEAN-2011` |
| ④ crop 非法 box | `POST /api/questions/{id}/crop` + 越界 box | `400 GLEAN-2009`（非 2010） |
| ④ split 只有 1 段 | `POST /api/questions/{id}/split` | `400 GLEAN-2009`（非 2010） |

---

## 4. A115 清理

新增两个文件：

- `demo/scripts/cleanup-import-batches.sql` —— 一个事务内先删 `public_import_row` 再删批次，只打 `status='validated' AND error_count>0`。
- `demo/scripts/cleanup-import-batches.ps1` —— 打印清理前后分布，`docker cp` 进容器执行（默认容器 `demo-db`、库 `glean`）。

保留口径（按 todos-024 §2.2）：`applied` / `rolled_back` **永久保留**；`validated` 且 `error_count=0` 保留。

两次实跑：

| 时点 | 清理前分布 | 删除 | 清理后 | 残留 `validated+error` |
|---|---|---|---|---|
| 第一次 | `rolled_back=3, validated=6` | `DELETE 6` | `rolled_back=3` | `0` |
| 第二次（期间被并发联调又写入 10 条） | `rolled_back=4, validated=10` | `DELETE 10` | `rolled_back=4` | `0` |

`public_import_row` 保留 6 行 —— 全部属于 `rolled_back` 批次，按口径属永久审计记录。

### 4.1 一处需要知会的情况：批次会「长回来」

清理后短时间内又出现 6–10 条 `validated AND error_count>0` 批次（`filename` 为 `smoke-good.csv` / `smoke-bad.csv`，`created_by=312 admin_demo`，时间戳与我跑的测试/回归错开而连续）。核查结论：

- 本仓 `demo/.tmp/exp/**`、`demo/scripts/**`、`demo/src/test/**` 全文 grep `smoke-good` **零命中**，不是我的探针或单测写的；
- 写入者是**通过 HTTP 调 `/api/admin/public-questions/import/preview` 的另一个进程**（`created_by` 是 `admin_demo`，同一账号）；
- 期间 `web` 的 Vite dev server 在跑，前端联调共用同一个 8080。

→ 所以 A115 的正确用法是「**跑一次清一次**」，脚本幂等可重复执行；这类批次不影响功能（apply 本来就 409）。若希望彻底隔离，应给前端联调单独一套库/端口（属环境编排，不在本轮范围）。

---

## 5. 回归

| 命令 | 结果 |
|---|---|
| `mvnw -B test` | **62 tests / 0 failures / 0 errors / 11 skipped** |
| `node demo/scripts/smoke-m1.mjs` | **85 / 85** |
| `node demo/scripts/smoke-m1-edge.mjs` | **27 / 27** |

两次 smoke 之间隔 62 s，避免撞登录 `5 次/分钟/IP` 限流。

---

## 6. 运行态

- 8080：`java -jar target\glean.jar --spring.profiles.active=local,local-fake`（后台 job `pwsh-0e11f29f7cec409e`，日志 `demo/.tmp/app-a114.log`）
- 8000：`node scripts/fake-upstream.mjs 8000`（pid 18892）
- `demo-db`：15432，schema **v14**
- 打包产物：`target\glean.jar` 50,708,979 B

---

## 7. 未做 / 待裁决

1. **A116**（5 MB / 2000 行额度放宽）：按 todos-024 §2.3 本轮不动。
2. 上一轮遗留的两处偏差仍在等裁决：设计文档写「超限 → 422」而契约 §7 是 400（本轮按 400，与 A114 一致）；设计文档 CSV 有 `options_md` 但真实文件没有。
3. 包 E（CSV `subject` 缺失时的自动识别 + `GET /api/meta/subjects`）仍未接线。
