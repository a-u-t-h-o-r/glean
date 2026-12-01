# 包 F 前端回执（B72 / B73 / B75 已完成，B74 卡契约）

> 承接 `docs/refactor-consolidated-001.md` §3 与 `docs/refactor-consolidated-impl-003.md`（包 B）。
> 本轮内容：包 F 四条里能做的三条已落盘并验收；B74 因契约没有数据源，按纪律不上假徽标。

## 1. 结论表

| 项 | 内容 | 状态 | 证据 |
| --- | --- | --- | --- |
| B72 | 「我的」页改版：账号区 + 8 个统计数字 + 卡片页签 | 完成 | 拦截式 16/16；截图 `web/.tmp/shots/f-stats-tab.png` |
| B73 | 侧栏 6 项 → 5 项；`/cards` 重定向 `/me?tab=cards` | 完成 | 侧栏 5 项、重定向断言通过；截图 `f-cards-tab.png` |
| B75 | 统计取不到只显示「—」 | 完成 | 8 个值全「—」、不出现 `0` 冒充；截图 `f-stats-failed.png` |
| B74 | 卡片「系统生成」徽标 | **阻塞（契约/后端缺口）** | `cardOrigin` 只有 `MANUAL \| SEDIMENT \| SUGGEST`（`docs/api-spec.md:327`、`:509`），后端 `CardService` 只写这三值 |

## 2. 代码改动

| 文件 | 改动 |
| --- | --- |
| `web/src/components/CardListPanel.vue` | **新建**：把原卡片列表页整体搬成组件（`listCards`、来源徽标、空态、错误、分页、`router.push('/cards/:id')`），供「我的」页签复用 |
| `web/src/views/CardListView.vue` | **删除**（全仓无引用；`/cards` 已重定向，列表不再是独立页面） |
| `web/src/router/index.ts` | `path: 'cards'` 改为 `redirect: { path: '/me', query: { tab: 'cards' } }`；`cards/new`、`cards/:cardId` 保持不动 |
| `web/src/layouts/AppSidebar.vue` | 导航数组删掉「卡片」一项（6 → 5），并删除不再使用的 `Collection` 图标导入 |
| `web/src/views/ProfileView.vue` | 整文件重写：B91 账号区保留；新增 `el-tabs`（统计/卡片），页签与 `?tab=` 双向同步；统计卡从 6 组改 8 个数字；失败统一「—」 |
| `web/src/utils/copy.ts` | `me` 段新增 17 键：`tabStats/tabCards/statsUnavailable/solvedLabel/pendingLabel/dueLabel/masteredLabel/streakLabel/cardsTabNew/cardsTabEmptyHint/totalQuestionsHint/solvedHint/totalSedimentsHint/pendingHint/dueHint/masteredHint/streakHint` |

**为什么页签与 URL 双向同步**：`/cards` 重定向进来必须落在卡片页签；用户手点切页签后再刷新，也应该回到同一页签。只用 `watch(tab)` 单向写会在浏览器前进/后退时失步，所以另加 `watch(() => route.query.tab)` 反向同步。

**为什么失败显示「—」而不是 0**（B75）：0 是**真实可能值**（新账号确实 0 题），拿它当失败占位会让用户以为自己的库空了。`—` 只表达「这一格现在没有数据」。

## 3. 验收证据（`web/.tmp/ui-f.mjs`，拦截式 16/16）

只桩 `/api/**`（按 `pathname` 前缀，避免把 vite 的 `/src/api/*.ts` 模块请求也打成 JSON）。

| # | 断言 | 结果 |
| --- | --- | --- |
| 1 | 侧栏只剩 5 项 | PASS（工作台/待定区/个人库/复习/我的） |
| 2 | 侧栏无「卡片」入口 | PASS |
| 3 | `/cards` 重定向带 `tab=cards` | PASS |
| 4 | 卡片页签被选中 | PASS |
| 5 | 卡片页签渲染列表 | PASS（2 张） |
| 6 | 切到统计页签后 URL 去掉 `tab` | PASS |
| 7 | 统计卡 8 个 | PASS |
| 8 | 数值来自 `/api/me/stats` | PASS（12,7,9,3,2,4,5,6） |
| 9 | 一次挂载只请求 1 次统计 | PASS |
| 10 | 失败时 8 个值全是「—」 | PASS |
| 11 | 失败时不出现 `0` 冒充 | PASS |
| 12 | 失败时出现重试按钮 | PASS |
| 13 | 重试后数字恢复 | PASS |
| 14 | 重试确实重新请求 | PASS |
| 15 | `/cards/new` 仍可直达 | PASS |
| 16 | 无页面异常 | PASS |

**两处自摆的误判**（都记下来免得重犯）：
1. 最初把「统计只请求 1 次」的计数器放在整段流程开头，`/me` 首次挂载 + `/cards` 重定向后的再挂载各算一次 → 断言 `calls=2`。产品行为正常，是计数窗口没对齐；改为在重定向那一步归零后 `calls=1`。
2. `console.error` 全量收集会把**故意造的 500** 算成页面异常（浏览器会打一条 `Failed to load resource`）。改为只收 `pageerror` + 过滤该字样。

## 4. 视觉自检

| 截图 | 看什么 |
| --- | --- |
| `web/.tmp/shots/f-stats-tab.png` | 8 个数字 4 列排布、hint 与 label 不重复、页签在账号卡下方 |
| `web/.tmp/shots/f-cards-tab.png` | 卡片页签里有「新建卡片」与列表，侧栏只剩 5 项 |
| `web/.tmp/shots/f-stats-failed.png` | 8 个「—」+「暂时取不到统计」提示条 + 重试按钮 |

发现并修掉的一处文案冗余：`已解` 与 `待确认` 两张卡的 hint 原本复用了组级 hint，显示成「已解 / 解过的题」和「待确认 / 待确认」；现改为 8 个各自独立的 hint 键。

## 5. 三闸门

| 闸门 | 结果 |
| --- | --- |
| `npm run typecheck` | exit 0 |
| `npm run check:copy` | 文案检查通过：无裸中文、无禁词 |
| `npm run build` | ✓ built in 10.83s；`index-BEWOiBed.js` 1,108.04 kB / gzip 367.66 kB；`ProfileView-DwSaatkn.js` 6.99 kB；`ProfileView-CBK0bqXd.css` 3.39 kB |

## 6. B74 为什么没做（需要契约/后端补语义）

- 契约 `cardOrigin` 只有三个值：`MANUAL | SEDIMENT | SUGGEST`（`docs/api-spec.md:327`、`:509`）。
- 后端 `CardService.resolveOrigin(...)` 也只写这三个值，全库没有 `CardAutoTask` 之类的自动建卡任务（`grep` 零命中）。
- 结论：**「系统生成」没有数据源**。硬造一个 `AUTO` 字面量会违反「字段名/枚举值逐字照抄 api-spec」的硬约束，所以不上假徽标，等契约加值（建议 `AUTO`）+ 后端落定时任务后再补一行映射即可。

## 7. 复跑

```powershell
cd D:\javaspace\Agent\Glean\web
$env:TEMP='D:\javaspace\Agent\Glean\web\.tmp-browser'; $env:TMP=$env:TEMP
node .tmp\ui-f.mjs    # 16/16
```

（脚本里的截图路径已改为相对 `web/` 的 `.tmp/shots/*.png`，之前写成 `web/.tmp/...` 会在 `web/web/.tmp` 下多建一层。）
