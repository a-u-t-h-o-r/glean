# next-round backlog · B41 前端实施记录 001（闸门可选第五行「可解性」）

- 针对：`docs/next-round-backlog-001.md` §3 **B41**（契约 api-spec v1.14 §3.7 / §5.5）
- 只记录本轮；不改写 `next-round-backlog-001.md` 与本仓库既有 `*-impl-*.md`
- 日期：2026-11-25

## 0. 结论

| 项 | 状态 |
|---|---|
| **B41** 闸门第五行「可解性」（有就渲染、没有就四行） | ✅ 代码落地，离线验证 9/9 |
| B41 的真数据复核（A56 落地后看到「可解性 · 不通过」） | ⏸ 等 A56 —— 后端尚**未**实现 `solvability`：`demo/src/main/**/*.java` 全库搜不到该标识符，`prompts/` 下也没有 `solvability.md` |
| B40（流式结束后突出最终答案）/ B42（trace 展示 method） | 未开工（文档标注可选，等后端对应项） |
| B39（draft 样本后验科目标签） | 需 `FAKE_SEDIMENT_WEAK=1` 造样本；本轮顺带用拦截验证了渲染路径，真样本仍缺 |

## 1. 代码改动

| 文件 | 改动 |
|---|---|
| `web/src/api/types.ts` | `GateRule` 增第五值 `'solvability'`；`GateReportEntry.rule` 改为引用 `GateRule`；注释写明「前四条恒有，`solvability` 可选，不出现＝未触发，前端不得补空行」 |
| `web/src/utils/copy.ts` | 新增 `sediment.gateSolvability: '可解性'`、`pending.solvability: '可解性'`；`sediment.gateSummaryPass` 由「**四条规则**全部通过…」改为「闸门全部通过…」（有第五行时原文案会说错）；`sediment.gateSummaryFail` 由「先改方法或错因，再确认入库」改为「按下面的原因处理后再确认入库」（`solvability` 失败不是靠改方法能解决的，原文案会误导） |
| `web/src/views/SedimentDetailView.vue` | `RULE_LABEL` 补 `solvability`；行标签渲染加未知值兜底 `RULE_LABEL[entry.rule] ?? entry.rule` |
| `web/src/views/PendingView.vue` | `RULE_LABEL` 补 `solvability`（该页本来就有 `?? rule` 兜底） |

渲染本身没改结构：闸门区块一直是 `v-for` 遍历 `gateReport`，所以「第五行」是数据驱动的，不需要分支。

## 2. 验证方式与证据

本轮开始时本机所有服务都停着（`15432`/`8080`/`8090`/`5173` 全 False，`docker` API 也不可达），跑不了真链路。所以用**网络层拦截**验证渲染逻辑：只起 vite，`page.route` 拦 `/api/**` 塞假响应，业务代码一行没动、也没加 `if (mock)`。

`web/.tmp/ui-b41.mjs`（Playwright + 本机 Chrome，1440×900）：

```
PASS  四行闸门：渲染 4 行                          rows=4
PASS  四行闸门：不出现「可解性」                    置信度/解答完整度/方法描述/错因依据
PASS  五行闸门：渲染 5 行                          rows=5
PASS  第五行标签为「可解性」                        可解性
PASS  第五行为「未通过」且红色                      el-tag--danger
PASS  第五行原因可读                             题面条件充分（solvable=true），但解答结论为「条件不足」
PASS  待定区：科目标签显示「数学」                   ["数学","置信度 0.30",…]
PASS  待定区：闸门明细含「可解性」                  ["置信度","解答完整度","方法描述","错因依据","可解性"]
PASS  无页面异常
合计 9，通过 9，失败 0
```

截图：`web/.tmp/shots/b41-five-rows.png`（五行，第五行红标「未通过」+ 原因）、`b41-four-rows.png`（四行，无空行）、`b41-pending-five.png`（待定区：料目标签 + 五行明细）。

> 注意：拦截只证明**前端渲染**正确；B41 的判据「A56 落地后该题详情页能看到『可解性 · 不通过』」要等后端 A56 上线后跑一次真数据。

## 3. 顺带说明：B39 的渲染路径已可用

同一个脚本里待定区那条样本只有 6 个键（`id/stemMd/status/subject/confidence/gateReport`），页面正确显示「数学」标签与闸门明细——即 v1.13 的精简 DTO 已被前端正确消费。**但 B39 的判据要的是真 draft 样本**（`FAKE_SEDIMENT_WEAK=1` 造），这条仍未完成，等能在隔离环境起 8001/8081 时补。

## 4. 闸门

`npm run typecheck` exit 0；`npm run check:copy`「无裸中文、无禁词」；`npm run build` 通过（`✓ built in 7.98s`，`SedimentDetailView` 8.46 kB / gzip 2.74 kB）。

## 5. 待办

1. A56 上线后：跑真数据一次，截图「可解性 · 不通过」，把 `web/.tmp/ui-b41.mjs` 的拦截段换成真实接口即可复用。
2. B39：等能起 `FAKE_SEDIMENT_WEAK=1` 隔离环境时造 draft，验科目标签与六字段。
3. B40 / B42：等后端 A53（调用记录）/ A60（方法层注入）落地。
