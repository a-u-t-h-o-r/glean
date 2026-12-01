# 前端回执 002：题号从 #1 显示（B-08 裁决落地）

> 针对 `docs/agent-todos-028-impl-001.md` 的补充；§1（B91）、§4（B88 自证）的结论不变，这里只记 B-08 的处理与一个拦截式脚本。

## 1. 你拍板的事项

「题号从 1 显示」→ 只改**显示层**，契约与库里的 `question.orderIndex` 仍是 0 起（后端 / SQL / 既有脚本断言都不动）。

## 2. 改了哪两处

| 位置 | 改前 | 改后 |
| --- | --- | --- |
| `web/src/components/PageResultPanel.vue:371` | `#{{ question.orderIndex }}` | `#{{ question.orderIndex + 1 }}` |
| `web/src/views/SolveView.vue:336` | `#{{ question.orderIndex }}` | `#{{ question.orderIndex + 1 }}` |

为什么只在模板里 +1，而不在 API 层做映射：`orderIndex` 还被用来排序、合并后重排、以及脚本断言（`web/.tmp/integration-check.mjs:154`、`:234`、`:268` 直接读它），在数据层改会让「契约值」和「我们发的请求体」对不上。模板 +1 是唯一不会污染数据契约的做法，代价是将来若再出现第三处显示位点必须记得 +1（已在下面用脚本兜住）。

搜索确认：全仓 `orderIndex` 的展示位点只有这两处（其余命中是排序比较与测试桩）。

## 3. 验收（拦截式 5/5）

脚本 `web/.tmp/ui-num.mjs`（只桩 `/api/...`，不拦 vite 的 `/src/api/*.ts`）：

| # | 断言 | 结果 |
| --- | --- | --- |
| 1 | 拆题卡片题号从 `#1` 起（两题为 `#1,#2`） | PASS |
| 2 | 列表里不出现 `#0` | PASS |
| 3 | 提交贴题后弹窗自动关闭（等 `el-dialog` 动画结束再判，避免误判） | PASS |
| 4 | 详情页标题 `题目 #2`（`orderIndex=1` + 1） | PASS |
| 5 | 无页面异常 | PASS |

截图：`web/.tmp/shots/num-list.png`（`#1` / `#2`）、`num-solve.png`（`题目 #2`）。

**一次误判记录**：第 3 条最初写成「点击后立刻 `isVisible()`」，结果 FAIL——`el-dialog` 有淡出过渡，元素在过渡期间仍可见。改成 `waitFor({ state: 'hidden', timeout: 5000 })` 后 PASS。产品行为本身没问题，是断言写得太急。

## 4. 三闸门（改动后复跑）

| 闸门 | 结果 |
| --- | --- |
| `npm run typecheck` | exit 0 |
| `npm run check:copy` | 文案检查通过：无裸中文、无禁词 |
| `npm run build` | ✓ built in 7.82s；`index-OR4enOFl.js` 1,108.27 kB / gzip 367.77 kB |

## 5. 走查清单同步

`docs/acceptance-checklist-001.md` §B 的 B-08 已从「待裁决」改为「已改」并写明改动点；A2-07 的 `#序号`、A3-01 的「题目 #n」本来就按 1 起描述，无需再改。

## 6. 复跑

```powershell
cd D:\javaspace\Agent\Glean\web
$env:TEMP='D:\javaspace\Agent\Glean\web\.tmp-browser'; $env:TMP=$env:TEMP
node .tmp\ui-num.mjs   # 5/5
```
