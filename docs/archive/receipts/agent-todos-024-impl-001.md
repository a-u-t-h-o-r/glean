# todos-024 前端实施记录 001（B79 短路 + B80 导入向导）

- 针对文档：`docs/agent-todos-024.md`（v1.x）§1.1 B79、§3.2 B80
- 契约依据：`docs/api-spec.md` §5.10（`:1098` 起；preview `:1160`、apply `:1171-1177`、rollback `:1181-1189`）
- 只记录本轮新增，不改写 `agent-todos-024.md` 与既有 impl 文档
- 环境：真后端 8080、前端 5173、`admin_demo / admin12345`（uid 312，`role=ADMIN`）

## 0. 结论

| 项 | 状态 | 证据 |
|---|---|---|
| **B79** `role` 短路，消掉普通用户的 1 次 403 | **完成** | 普通用户登录后 `/api/admin/*` 请求 **0**；硬刷新后仍 **0** |
| **B80** 导入向导（预检 → 执行 → 回滚） | **完成** | `web/.tmp/ui-b80.mjs` **9/9 PASS**（真后端 8080） |

## 1. B79

| 文件 | 改动 |
|---|---|
| `web/src/stores/admin.ts` | 顶部注释改 v1.26/v1.27 口径（`role` 在 v1.26 就落了、`/admin/stats` 已进 §5.10）；`ensure()` 在拿到 `me` 后先短路：`if (role) { capability.value = role === 'ADMIN' ? 'admin' : 'denied'; return capability.value }`，`unknown` 只剩「还没拿到 me」这一种含义 |

证据（`ui-b80.mjs` 第 1 段）：

```
PASS  B79 普通用户登录后未探测 admin 接口  calls=0
PASS  B79 普通用户硬刷新后仍未探测 admin 接口  calls=0
PASS  B79 普通用户无页面异常
```

> 登录后 `LoginView` 会 `await admin.ensure()`，此时已能从 `me.role` 得结论；硬刷新走的 `router.beforeEach` 同理。所以第 2 条 `calls=0` 是真正的回归点——修之前这里是 1 次 403。

## 2. B80

### 2.1 接线（三个端点都照契约）

| 文件 | 改动 |
|---|---|
| `web/src/api/admin.ts` | 新增 `AdminImportSummary / AdminImportRow / AdminImportPreview / AdminImportApply / AdminImportRollback`；`previewAdminImport(file)`（multipart，字段固定 `file`）、`applyAdminImport(batchId)`、`rollbackAdminImport(batchId, force=false)`（`?force=true`）、`importErrorText(cause)`（**优先 `details.reason`**，回退 `message`） |
| `web/src/views/admin/AdminPublicQuestionsView.vue` | 「导入 CSV」从 disabled 改成可点 → 弹窗：选文件即预检 → 摘要（新增/更新/跳过/错误，有冲突再补一个「冲突」）→ 逐行明细表 → 执行 → 结果计数 → 回滚（部分停用时 warning 提示，失败时露出「超过 24 小时，强制回滚」） |
| `web/src/utils/copy.ts` | `admin` 段新增 30 个键（导入标题/说明/摘要/明细列名/执行/回滚/复用提示/失败文案） |

两个刻意的实现细节：

1. **执行用响应里的 `batchId`**：契约说同 sha256 会复用旧批次，请求值可能与响应不同，`runImport()` 用的是 `preview.batchId`。
2. **弹窗要单独上深色**：`el-dialog` 是 `append-to-body`，挂到 `body` 上，拿不到 `.admin-shell` 的令牌；用 `:global(.admin-dialog)` 覆盖 `--el-bg-color` 等一组变量（截图里已经是深色）。

### 2.2 验收（`web/.tmp/ui-b80.mjs`，真后端，9/9）

```
PASS  B79 普通用户登录后未探测 admin 接口  calls=0
PASS  B79 普通用户硬刷新后仍未探测 admin 接口  calls=0
PASS  B79 普通用户无页面异常
PASS  B80 坏文件预检出现错误计数  新增 0 更新 0 跳过 0 错误 1
PASS  B80 有错误行时执行按钮禁用
PASS  B80 好文件预检为 0 错误  新增 2 更新 0 跳过 0 错误 0
PASS  B80 执行后展示结果计数  已新增 2 · 已更新 0 · 跳过 0 · 错误 0
PASS  B80 回滚后展示结果计数  已删除 2 · 已停用 0 · 已恢复 0
PASS  B80 无页面异常
合计 9，通过 9，失败 0
```

截图 `web/.tmp/shots/b80-import-rollback.png`（预检 新增 2 / 逐行 insert / 执行结果 / 回滚结果 已删除 2，全深色）。

> 脚本自造两个小 CSV 写在 `web/.tmp/`：`smoke-good.csv`（2 行合法）、`smoke-bad.csv`（知识点不存在）。执行后立刻回滚，**没有在库里留下测试题**（回滚结果 `已删除 2`）。

## 3. 两处后端与文档不一致（CONTRACT-ISSUE，已在前端做兼容）

1. **`summary` 键名对不上**：契约（`api-spec.md:1168`）写 `{new, update, skip, error}`，实测后端返回 `{new, update, unchanged, conflict, error}`（没有 `skip`，多出 `unchanged`/`conflict`）；`:453` 又说「`error_count` 含 `conflict` 行」。前端按「都可选」读取：跳过 = `skip ?? unchanged ?? 0`，错误 = `error`，`conflict > 0` 时额外显示「冲突」并同样禁用执行。
2. **单元格校验比文档细**：实测 `stem_md` 10–2000 字、`solution_md` ≥40 字、`provenance` 必须是 JSON 且**必须带** `url/page/year/source/verifiedBy` 五个键、`verifiedBy ∈ {pending, assumed, verified}`。这些是后端规则，前端不复制校验，只把 `rows[].message` 原样显示——所以这两件只需在契约里补齐（建议后端在 `:1160` 的示例里把 summary 键与校验项写全）。

## 4. 闸门与体积

| 项 | 结果 |
|---|---|
| `npm run typecheck` | exit 0 |
| `npm run check:copy` | 文案检查通过：无裸中文、无禁词 |
| `npm run build` | `✓ built in 11.49s` |
| 主入口 | `index-CCTJFFgM.js` 1080.50 kB / **gzip 358.50 kB**（B78 时 1078.63 / 357.88，+0.6 kB gzip） |
| admin 分片 | `AdminDashboardView-B5bqQyMF.js` 548.73 kB / gzip 188.11 kB；`AdminPublicQuestionsView-DtAXt_W7.js` 11.10 kB / gzip 3.52 kB |
| 主入口是否含 ECharts | `echarts|zrender` 命中 **0** |

## 5. 没做 / 待办

- **B58–B66（对话式首页、消息内卡片、答案索引卡、就地追问等）与 B72–B75** 仍阻塞在契约 v1.26/v1.27 字段（`page.source=TEXT`、`question.short_answer`、`card.origin`、`GET /api/me/stats`）与后端 A97–A101/A103/A104——本轮未动，避免自造字段。
- 导入失败文案依赖 A114：现在能读 `details.reason`，但 A114 之前后端复用的是 `GLEAN-2009`，`message` 是「拆分或框选参数非法」，所以**优先读 `details.reason`** 这条实现是必须的，不是可选。
