# refactor-consolidated 实施记录 003（B78 管理台「公共库」页签：列表 + 停用开关）

- 针对文档：`docs/refactor-consolidated-001.md` §3 包 B 的 **B78**、`docs/public-library-admin-001.md`
- 只新增，不改写 `refactor-consolidated-impl-001.md`（B76/B77）与 `-002.md`（B60 + 包 C/F 阻塞）
- 记录时间：2026-11-28

## 0. 结论

| 子项 | 状态 | 依据 |
|---|---|---|
| 公共题列表（筛选 / 分页 / 引用计数徽标） | ✅ 完成 | A109 `GET /api/admin/public-questions` 已落地，已按后端 DTO 绑定 |
| 停用 / 恢复开关 | ✅ 完成 | A109 `PATCH .../{id}`，只改 `is_active`，后端不做物理删除 |
| 导入向导（选文件 → 预检 → 执行 → 批次历史与回滚） | ⛔ 阻塞 | 后端 A110/A111/A112 零命中（全库 grep `import/preview`、`public_import_batch`、`rollback` 均 0 条） |

停用入口保留、按钮禁用并带 tooltip 说明依赖未落地——**没有自造端点**。

## 1. 后端事实（决定我怎么写）

- `AdminPublicQuestionController.java`：`GET /api/admin/public-questions`（`page/size/subject/knowledgePointId/q/isActive/verifiedBy` 七个查询参数）+ `PATCH /api/admin/public-questions/{id}`（body `{isActive}`）。
- `AdminPublicQuestionRow.java` 字段：`id / knowledgePointId / knowledgePointCode / subject / stemMd / finalAnswer / difficulty / isActive / verifiedBy / provenance / sedimentRefCount / updatedAt`。
- `PagedResult<T>` 恒为 `{items,page,size,total,hasNext}`（与前端 `Paged<T>` 一致）。
- `A110–A112`（预检 / 导入执行 / 批次回滚）**尚未实现**，所以向导段没有可调的东西。

## 2. 代码改动

| 文件 | 改动 |
|---|---|
| `web/src/api/admin.ts` | 新增 `AdminPublicQuestionRow`、`AdminPublicQuestionQuery`、`listAdminPublicQuestions(query)`（空串与 `undefined` 不下发，`isActive` 传 boolean 而非 `''`）、`patchAdminPublicQuestion(id, isActive)`；`import type { Paged } from './types'` |
| `web/src/views/admin/AdminPublicQuestionsView.vue`（新建） | 筛选条（学科 / 校验状态 / 状态 / 关键词 + 查询 + 重置）、`el-table` 列表（编号 / 知识点 code / 题面截断 / 难度 / 校验 / 被引用 / 状态）、状态列 = 灰绿标签 + 开关、分页、空态、错误 alert、`v-loading` |
| `web/src/router/index.ts` | `/admin/public-questions`（`name: 'admin-public-questions'`、`meta.requiresAdmin` 与 B76 同一守卫） |
| `web/src/layouts/AdminLayout.vue` | 侧导航第二项；**深色表格变量**：`--el-table-bg-color/tr-bg/header-bg/header-text/text/border/row-hover-bg`、`--el-fill-color-lighter`、`--el-bg-color-page`、`--el-mask-color` |
| `web/src/utils/copy.ts` | `admin` 段新增 40 个键（`publicTitle`/`publicIntro`/`publicEmpty`/`publicLoadFailed`/三个筛选占位与选项/7 个列名/`importButton`/`importDisabledHint`/`statusEnabled(Done)`/`statusDisabled(Done)`/`statusUpdateFailed`/`totalPrefix`/`totalSuffix` 等） |

两条实现细节值得记：

1. **筛选改动即查询**：三个 `el-select` 都加了 `@change="search"`。验收脚本先按「选了就重新拉」写的断言，实测发现原实现必须点「查询」才生效——对管理台筛选来说多一步没意义，直接改成即选即查。
2. **深色表格不是加一个 `color` 就完事**：Element Plus 的表格与加载遮罩各有一套变量，默认值会把行底和 `v-loading` 蒙层刷成白色（截图里第二行整条发白、文字看不清）。逐项覆盖后恢复正常。

## 3. 验收（`web/.tmp/ui-b78.mjs`，拦截式，10/10）

```
PASS  管理台导航有「看板」「公共库」两项   ["看板","公共库"]
PASS  列表渲染两行                        count=2
PASS  第一行显示知识点 code 与被引用次数   MATH.CALC.DIFF.CHAIN … 被引 3
PASS  未引用题显示「未引用」
PASS  停用行显示「停用」文案
PASS  导入按钮存在且禁用（A110–A112 未落）  {"text":"导入 CSV","disabled":true}
PASS  停用开关调用 PATCH 且 isActive=false  [{"id":26,"isActive":false}]
PASS  切换成功有提示「已停用」              已停用
PASS  校验筛选带入 verifiedBy               GET …?page=1&size=20&verifiedBy=assumed
PASS  无页面异常
```

截图：`web/.tmp/shots/b78-admin-public.png`（深色表格：两条公共题、`assumed/pending` 校验标签、`被引 3 / 未引用`、状态标签 + 开关）。

**为什么用拦截式**：`/api/admin/**` 现在只有 `hasRole('ADMIN')` 能进，而开发库里没有 ADMIN 账号（`V12` 只加了列，我没权限连库改数据）。B76/B77 那轮我已经用真链路验过「非管理员被 403 打回」，所以这里的重点是列表绑定与交互，拦截式足够；等哪天真库有了 ADMIN，用同一脚本把 `page.route` 改成直连即可复跑。

## 4. 闸门

- `npm run typecheck` exit 0
- `npm run check:copy`「文案检查通过：无裸中文、无禁词」
- `npm run build` 成功；主入口 `index-oX4BNfM6.js` **1078.63 kB / gzip 357.88**（B77 时 1076.29 / 357.03，+2.3 kB / +0.85 kB gzip，来自新路由与 copy 文案）；`echarts|zrender` 在主入口仍是 **0 命中**；新页面单独成 chunk `AdminPublicQuestionsView-*.js` 6.54 kB / gzip 2.32 kB。

## 5. 待接（A110–A112 落地后）

1. `POST /api/admin/public-questions/import/preview`：拿预检结果（九列解析、冲突判定、`status=validated`），界面展示「有效 / 冲突 / 报错」三档计数 + 明细表。
2. `POST /api/admin/public-questions/import`：确认执行，返回批次 id 与 `applied` 行数；同 `sha256` 幂等短路要能提示「已导入过」。
3. 批次历史与 `POST .../import/{batchId}/rollback`：24h 内可回滚，被引用的行只能停用并标 `partial`——界面要如实显示「部分回滚」。

这三步都要先有契约里的端点与 DTO 形状（目前 api-spec 未收录 admin 章节），我按 A110–A112 的实现反推即可，但**不会先造字段**。
