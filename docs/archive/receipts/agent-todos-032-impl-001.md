# 前端回执：B96 沉淀列表掌握度映射 + B97 过时注释清理

日期：2026-11-29
对应派单：`docs/agent-todos-032.md` §3（B96）、§4（B97）；契约 v1.34 §5.5

## 结论

| 项 | 状态 | 证据 |
| --- | --- | --- |
| B96 掌握度按 `knowledgePointIds` 取最大值 | 完成 | `web/.tmp/ui-b96.mjs` **13/13**（含树 500 降级场景） |
| 树只拉一次 | 完成 | 「树只请求 1 次 calls=1」；失败场景同样 `calls=1` |
| 失败降级「—」且不整页报错 | 完成 | 树 500：4 行全「—」、`alerts=0`、列表照常 4 行、无未捕获异常 |
| 文案改成真话 | 完成 | `masteryUnavailable: '该题尚未关联知识点，暂无掌握度'` |
| B97 两处过时注释 | 完成 | `HomeView.vue` 不再出现 `v1.31`；`copy.ts` 不再出现「进详情查看」 |
| 三闸门 | 通过 | typecheck 0 / check:copy 通过 / build ✓ 7.45s |

## 1. B96 改了什么

| 文件 | 内容 |
| --- | --- |
| `web/src/composables/useLibraryTree.ts`（新） | 知识点树索引：`loadLibraryTreeIndex(force?)` 做**模块级缓存 + inflight 单飞**，同一次页面生命周期只发一次 `GET /api/library/tree`；产出 `names`（id→名称）、`mastery`（id→`Mastery \| null`）、`items`（扁平列表）；`masteryOf(index, ids)` 取**最大值**；失败时缓存**空索引**并停止重试（不逐行重发） |
| `web/src/components/SedimentListPanel.vue` | 引入索引：`onMounted` 里 `loadLibraryTreeIndex()` 一次；行内 `masteryLabelOf()` 用 `mastery0..3`（陌生/听过/会做/熟练），映射不到才 `masteryNone`（「—」）；`masteryTitleOf()` 只对「—」挂 title，有掌握度的行不再挂误导性 title |
| `web/src/views/LibraryView.vue` | `loadAllKnowledgePoints()` 改为复用同一索引（`kpOptions ← index.items`、`kpNames ← index.names`），删掉本地 `flatten()`；`onMounted` 里**只有 `view === 'tree'` 才 `load()`**——否则知识点视图与沉淀视图会各拉一次树（首跑实测 `calls=2`） |
| `web/src/utils/copy.ts` | `masteryUnavailable` 由「列表接口不含掌握度，进详情查看」（**假话**：详情也没有）改为「该题尚未关联知识点，暂无掌握度」；注释同步 |

### 为什么掌握度取最大值

沉淀挂在多个知识点上时，掌握度是**知识点维度**的数据，沉淀本身没有掌握度（`GET /api/sediments` 的 DTO 里没有这个字段，契约 §5.5 v1.34）。取最大值等于「这道题至少会被你已掌握到的最好水平代表」，比取平均不会因为一个新挂的低掌握度知识点把整行拉低。

### 为什么树失败要缓存空索引

不缓存的话，`masteryOf()` 每行都会触发一次 `loadLibraryTreeIndex()`；虽然 inflight 会合并，但失败后缓存为空，下次渲染又会重试，容易变成「每行一次 500」。缓存空索引后整列降级为「—」，用户点「刷新学科」或重新进页面才重试。

## 2. B96 验收（`web/.tmp/ui-b96.mjs`，13/13）

拦截式：桩 `GET /api/library/tree`（`11 极限 mastery=3`、`12 重要极限 mastery=null`、`21 概率 mastery=1`）与 `GET /api/sediments` 四行（`[11]`、`[21,11]`、`[]`、`[999]`）。

| # | 断言 | 实测 |
| --- | --- | --- |
| 1 | 树只请求 1 次 | `calls=1` |
| 2 | 单知识点（mastery=3）→ 熟练 | `熟练` |
| 3 | 多知识点取最大值（1 与 3 → 3） | `熟练` |
| 4 | 无知识点 → 「—」 | `—` |
| 5 | 树里查不到的 id → 「—」 | `—` |
| 6 | 「—」的 title 是真话 | `该题尚未关联知识点，暂无掌握度` |
| 7 | 有掌握度的行不挂 title | 空 |
| 8 | 正常场景无页面异常 | `0` |
| 9 | 树 500 时也只请求 1 次 | `calls=1` |
| 10 | 树 500 整列降级「—」 | `—,—,—,—` |
| 11 | 树 500 不弹红条 | `alerts=0` |
| 12 | 树 500 列表照常 4 行 | `rows=4` |
| 13 | 失败场景无未捕获异常 | `0` |

截图：`web/.tmp/shots/b96-mastery.png`（熟练 / 熟练 / — / —）、`web/.tmp/shots/b96-tree-failed.png`（整列「—」）。

回归：`web/.tmp/ui-b67.mjs` 仍 **22/22**（沉淀列表、筛选、URL 同步、窄屏都没被这次改动破坏）。

### 2.1 真链路（`web/.tmp/ui-b96-real.mjs`，5/5）

开发库里没有现成的「有沉淀且有 mastery」的账号（`admin_demo` 沉淀 0 条、树里 mastery 全为 null），所以我自建了一份：

1. `web/.tmp/prep-b96-real.mjs` 注册 `b9647087898` → 文本建页（pageId 809）→ 解题（SSE 出现 `done`）→ 轮询拿到真沉淀 `#187`（`kpIds [20,19]`）；
2. `psql` 给该账号的 kp 20 插一行 `mastery=3`（只影响我这个测试账号，跑完已删）；
3. `B96_USER=b9647087898 node .tmp/ui-b96-real.mjs`。

| # | 断言 | 实测 |
| --- | --- | --- |
| 1 | 真库有沉淀行 | `rows=1` |
| 2 | `GET /api/library/tree` 只 1 次 | `calls=1` |
| 3 | 挂 mastery=3 知识点的行显示「熟练」 | `熟练 / kp=复合与隐函数求导 · 中值定理与极值判定` |
| 4 | 不残留旧文案 | 0 处 |
| 5 | 无页面异常 | 0 |

截图 `web/.tmp/shots/b96-real.png`。清理：`delete from mastery where user_id=427` → `DELETE 1`，复查 `count=0`。

## 3. B97 清理

| 位置 | 改前 | 改后 |
| --- | --- | --- |
| `web/src/views/HomeView.vue` 文件头 | 「契约 v1.31 的 message 还没有 `pageId`，拆题结果无法挂到某条消息上」 | 说明 `message.pageId`（§5.3 v1.33 已下发）、「就这页提问」带 `?pageId=`、由 `MessagePageCard` 渲染；不带时不假装 |
| `web/src/utils/copy.ts` 的 `masteryUnavailable` 注释 | 「列表接口不下发 mastery，只能进详情看」 | 「掌握度是知识点维度的数据，列表里按 knowledgePointIds 映射；映射不到时用这句说明」 |

## 4. 三闸门（改动后复跑）

| 闸门 | 结果 |
| --- | --- |
| `npm run typecheck` | exit 0 |
| `npm run check:copy` | 文案检查通过：无裸中文、无禁词 |
| `npm run build` | ✓ built in 7.45s；**`dist/assets/index-DiyOx5fG.js` 1,110.72 kB / gzip 368.66 kB**；`LibraryView-DyoSaVcY.js` 14.80 kB / gzip 4.83 kB；`LibraryView-3esNrCdu.css` 3.94 kB / gzip 1.03 kB |

（上一版主入口是 `index-_AtN304l.js` 1,110.72 kB / gzip 368.67 kB —— 体积持平，索引逻辑被 tree-shake 进了 LibraryView chunk。）

## 5. 复跑

```powershell
cd D:\javaspace\Agent\Glean\web
$env:TEMP='D:\javaspace\Agent\Glean\web\.tmp-browser'; $env:TMP=$env:TEMP
node .tmp\ui-b96.mjs   # 13/13
node .tmp\ui-b67.mjs   # 22/22 回归
```

## 6. 遗留

- 契约 §5.5 已写明「掌握度由前端按 `knowledgePointIds` 映射」，所以本轮**没有**再向后端要 `mastery` 字段——之前 `agent-todos-031-impl-001.md` 里那条 CONTRACT-ISSUE 按 §1-2 的裁定关闭（结论由数据持有方给出，不是新增字段）。
- 「刷新学科」按钮目前只刷新词表，不会重置树索引；要重试掌握度需要刷新页面 —— 如果希望按钮顺带 `resetLibraryTreeIndex()`，说一声即可（一行改动）。
