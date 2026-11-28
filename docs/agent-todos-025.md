# agent-todos-025 · round-028 收尾与两处「反复劳动」的根治

> 版本：**v1.1**（2026-11-28 21:30）<br>>> v1.0 → v1.1：所有者已拍板（§0），新增 B83（探针收尾自清）
> 上游：`docs/agent-todos-024.md`（A114/A115/B79/B80 的派发）
> 本文件对应的核实对象：`docs/agent-todos-024-impl-001.md`、`docs/backend-todos-024-impl-001.md`
> 契约：`docs/api-spec.md` **v1.28**（本轮已升）
> 纪律：本文件只列「要动代码的事」，文档动作由我完成；代码我不改。

## 0. 所有者已拍板（2026-11-28 21:25）

| 编号 | 决议 | 落实说明 |
|---|---|---|
| **A117** | **批准** | preview 覆盖同 `sha256` 的旧 `validated` 批次；判据见 §3 A117 四条 |
| **A116** | **不放宽** | 5 MB / 2000 行维持现状（数据侧仅 40 题，无需求）；参数留在 `PublicImportService`，不得擅自改 |
| **B81** | **派发** | `summary` 收紧为严格五键 |
| **B82** | **派发** | 409 与 400 分开处置 |
| **环境** | **选 (a)** | 清理责任跟制造污染的一方走 → 新增 **B83**，前端探针收尾自清 |

**反例约束（给两端）**：① 不得放宽导入额度；② 不得再给 `summary` 加任何兼容分支（契约已定死五键）；③ 不得把清理从探针收尾里省掉（省掉即回到「清一次长一次」）。
## 1. 我这一轮核到的（自跑，不是转述）

| 项 | 结论 | 我的验证方式 |
|---|---|---|
| A114 两个新错误码 | ✅ 成立 | `ErrorCode.java:32` `IMPORT_INVALID("GLEAN-2010", BAD_REQUEST)`、`:34` `IMPORT_STATE_INVALID("GLEAN-2011", CONFLICT)`；`PublicImportService.java` 里 `SPLIT_CROP_INVALID` **0 命中**，`IMPORT_INVALID` 2 处、`IMPORT_STATE_INVALID` 4 处 |
| 2009 的其它用途未被误伤 | ✅ | `PageService.java:381/425/607/784/791/802`、`ImageUtil.java:78/128`、`AdminSubjectService.java:92` 原样 |
| A115 清理脚本 | ✅ 存在且按设计保留 | `demo/scripts/cleanup-import-batches.sql` + `.ps1`，保留 `applied` / `rolled_back` / `validated AND error_count=0` |
| B79 普通用户短路 | ✅ 成立 | `web/src/stores/admin.ts:40-41` 按 `role` 直接定 `capability`，不再发请求 |
| B80 导入向导 | ✅ 成立 | `web/src/api/admin.ts:191/201/209` 三接口 + `:224` `importErrorText` 优先 `details.reason`；弹窗在 `AdminPublicQuestionsView.vue` |
| 后端测试 | ✅ 绿 | 我跑 `mvnw -B test` → `Tests run: 62, Failures: 0, Errors: 0, Skipped: 11`，BUILD SUCCESS |
| 库内状态 | ⚠️ 见 §2.2 | `public_import_batch` = `rolled_back` 5 + `validated` 1，其中 **`validated AND error_count>0` = 1** |

## 2. 我自查出的两个问题（一个是我的错，一个是环境的病）

### 2.1 契约里 `summary` 少了一个键（**我的错，已在 v1.28 改正**）

`PublicImportService.java:88-99` 实际统计五类，`:607-613` 的 key 是
`new` / `update` / `unchanged` / `conflict` / `error`。
我 v1.27 写成了四键 `{new, update, skip, error}`（照抄交付文档、没核代码），这是错的。

已在 v1.28 写清三条，前端据此可去掉兼容分支：

1. `summary` 是**五键**，全部必填数字。
2. `summary.error` **不含** `conflict`（`error` 与 `conflict` 分别计数）；但库内 `error_count = error + conflict`。
3. `rows[].action` 只有 `insert` / `update` / `skip` / `error` 四值，`conflict` 行以 `error` 落库、原因在 `message`。

### 2.2 `validated AND error_count>0` 会**反复长回来**（不是 A115 没做对，是它注定要被重做）

A115 的清理由「人工跑一次」实现。前端联调（B80 探针）每跑一次就写回一条 error 批次，
所以**刚清完的同一分钟里就又能查到 1 条**。本轮实测即是此情形。

结论：清理脚本留着做「兜底清扫」，但**根治点必须挪到 preview 写入侧**，见 §3 A117。

## 3. 后端待办

### A117（✅ 已批准，约 0.3 人日）· preview 覆盖同 `sha256` 的旧 `validated` 批次

- **现状**：`PublicImportService.preview` 遇到同 `sha256` 的旧批次时复用（`ix_import_batch_sha`），
  但旧批次是 `validated` 且 `error_count>0` 时也照样复用/累积，于是坏批次越积越多。
- **改法**：`preview` 落库前，若存在 `sha256` 相同且 `status='validated'` 的旧批次，
  **先删该批次与其 `public_import_row`，再插新批次**（同一文件只保留**最新一次**的校验审计）。
  `applied` / `rolled_back` 的历史批次**不得删**（那是真实导入记录）。
- **判据**：
  1. 同一个坏 CSV 连续 preview 3 次后，`select count(*) from public_import_batch where sha=… and status='validated'` **= 1**。
  2. `public_import_row` 行数不随 preview 次数线性增长。
  3. `apply` / `rollback` 的历史记录一条不少（用 `rolled_back` 批次回归验证）。
  4. 测试补一条「同 sha 重复 preview 只留一条审计」，且不依赖外部环境（`@Tag`/profile 同 A70 口径）。

### A116（❌ 已裁决：不放宽，不必做）

导入额度 `5 MB / 2000 行` 是否放宽。数据侧目前只有 40 题，放宽没有紧迫性；
若要做，必须同步：契约 §5.10 的 `GLEAN-2010` 文案、`PublicImportService` 两个常量、前端提示文案。

### 不需要做的（我已核过，避免重复劳动）

- `apply` 一个 `error_count>0` 的批次：**已被拦**（`PublicImportService.java:119/123` → `GLEAN-2011`）。
- `rollback` 非 `applied` 批次：**已被拦**（`:180/185` → `GLEAN-2011`）。
- 超 24 小时回滚要 `force=true`：**已实现**。

## 4. 前端待办

### B81（✅ 已派发，约 0.2 人日）· `summary` 收紧为严格五键

契约 v1.28 已把形状写死，前端不必再兼容：

- `web/src/api/admin.ts:138-150`：`AdminImportSummary` 改为 `new/update/unchanged/conflict/error` **五个必填** `number`，
  删掉 `skip?` 与 `:142-143` 那段「契约写的是 `skip`…见 CONTRACT-ISSUE ci-import-summary-keys」注释。
- `web/src/views/admin/AdminPublicQuestionsView.vue:159`：`summary.skip ?? summary.unchanged ?? 0` → `summary.unchanged`。
- `:143` 的 `busyRows` 保持 `summary.error + summary.conflict`（与库内 `error_count` 口径一致），不要改。
- **验收**：mock 一个五键响应，弹窗必须显示「新增 / 更新 / 未变 / 冲突 / 错误」五项；
  且代码里搜 `ci-import-summary-keys` **0 命中**。

### B82（✅ 已派发，约 0.1 人日）· 409 与 400 的处置分开

- `GLEAN-2010`（文件非法）：可原地改文件重传 → 保留弹窗、只清空选中文件。
- `GLEAN-2011`（状态不允许，如 `error_count>0` 就想执行）：**关闭弹窗并重新 preview**，
  提示「该批次有错误行，已重新预检」；不要给「重试」按钮（重试必然再失败）。
- **验收**：人为构造 `error_count>0` 批次后点执行 → 只有一个按钮，且点击后落到新的 preview 结果。

### B83（✅ 已派发，约 0.1 人日）· 探针收尾自清（对应 §5 选 (a)）

所有会写库的探针脚本（`web/.tmp/ui-*.mjs`，尤其 `ui-b80.mjs`）在最外层 `finally` 里跑一次清理：

```powershell
Get-Content demo\scripts\cleanup-import-batches.sql -Raw | docker exec -i demo-db psql -U glean -d glean
```

（`docker` 需要 danger-full-access；不要改 SQL 的保留规则。）

- **判据**：连续跑 3 次 `web/.tmp/ui-b80.mjs` 后
  `select count(*) from public_import_batch where status='validated' and error_count>0` **= 0**，
  且 `select count(*) from public_question` 仍 **= 40**。
- **反例**：只在脚本「成功」分支清理、异常分支跳过 → 不算完成（异常恰恰是留下坏批次的主因）。
## 5. 环境建议（✅ 已选 (a)）

前端联调与后端探针共用同一个 8080 与同一个库，是 §2.2 的污染源。
所有者已选 **（a）**：前端探针跑完自清（见 B83）。备选 **（b）**（验收前必跑一次清理脚本）**不启用**，但验收时若发现坏批次仍应手动跑一次兜底。

## 6. 我这一轮的文档动作（已完成）

1. `docs/api-spec.md` → **v1.28**：版本行、错误码 40→42、`summary` 五键、CSV 单元校验清单、三处「特有错误」改 2010/2011、§7 表加两行、§10 changelog v1.28、撤销 v1.27 的「语义告示」段。
2. `docs/backend-guide.md:3`、`docs/frontend-guide.md:3` → v1.28。
3. `docs/refactor-consolidated-001.md` 附录追加「再更新（21:15）」：对话式 **v1.29**、卡片+我的 **v1.30**、学科接线 **v1.31**。
4. 本文件。

## 7. 给两端的一句话

- **后端**：做 A117（已批准）（preview 覆盖同 sha 的旧 `validated` 批次）；A116 等所有者裁决；其余我核过都是对的，别再返工。
- **前端**：做 B81（`summary` 严格五键，删掉 `skip` 兼容与 CONTRACT-ISSUE 注释）+ B82（409 与 400 分开处置）+ B83（探针收尾自清）。
