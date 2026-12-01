# B77 真数据复跑记录（用 admin_demo 在真后端复核看板）

- 前置：`docs/agent-todos-023.md` §3.2 要求「用 `admin_demo / admin12345` 在真后端上复跑看板」；本轮在 B71 之后执行（B71 见 `docs/agent-todos-023-impl-001.md`）。
- 环境：`15432`（Postgres）、`8080`（后端 `local,local-fake`）、`5173`（vite dev）均在跑；`admin_demo` 实测可用（uid 312，`displayName=管理员`）。
- 记录时间：2026-11-28

## 0. 结论

| 判据（§3.2） | 结果 |
|---|---|
| 4 个 KPI 有非零真实值，`totalCalls ≥ 千级` | **PASS** —— `1,267` 次调用 |
| 数值与 `GET /api/admin/stats` 逐项一致 | **PASS** —— 调用数 / 输入 token / 输出 token / 成本 4 项全等 |
| 成本角标按后端 `costNote` 显示、不得误判为已校准 | **PASS** —— 显示「估算·价目未校准」 |
| 两个图都画出来、按天趋势与 purpose 分布有真实形态 | **PASS** —— `canvas=2`；`byDay` 8 天；`byPurpose` 7 类 |

## 1. 真实数据（`GET /api/admin/stats`，2026-11-28 20:18）

- 区间：`2026-10-30 → 2026-11-28`
- `totalCalls 1267`、`totalTokensIn 430927`、`totalTokensOut 266223`、`estimatedCostCny 3.1796`、`costNote「估算·价目未校准」`
- `byPurpose`：`SPLIT 702 / SOLVE 224 / SEDIMENT 138 / EMBED 132 / VISION 47 / SELFCHECK 16 / FOLLOWUP 8`（成本合计与上面一致）
- `byDay`：8 个有数据的日期，`2026-11-20 → 2026-11-28`（11-24 为 0，图上是低谷，属真实空窗）

## 2. UI 验收（`web/.tmp/ui-b77-real.mjs`，Playwright + 本机 Chrome，1440×900）

```
PASS  看板渲染 4 个 KPI  [调用次数 1,267 | 输入 token 430,927 | 输出 token 266,223 | 估算成本（元）3.18]
PASS  调用次数与 API 一致且非零          1,267 vs 1,267
PASS  输入 token 与 API 一致            430,927 vs 430,927
PASS  输出 token 与 API 一致            266,223 vs 266,223
PASS  估算成本与 API 一致               3.18 vs 3.18
PASS  调用次数达到千级                  1267
PASS  成本角标显示后端 costNote         估算·价目未校准
PASS  成本角标不含「已校准」误判
PASS  两个图表都画出来了（canvas=2）
PASS  用途分布覆盖多种 purpose（API 数据）SPLIT,SOLVE,SEDIMENT,EMBED,VISION,SELFCHECK,FOLLOWUP
PASS  趋势图有数据点（byDay 条数 > 0）   8 天  2026-11-20 → 2026-11-28
PASS  无 pageerror
合计 12，通过 12，失败 0
```

截图：`web/.tmp/shots/b77-real-dashboard.png`（真实数据：4 KPI、8 天趋势曲线、7 类 purpose 环图，SPLIT 55.41% / SOLVE 17.68% / SEDIMENT 10.42% …）。

## 3. 两点观察

1. **饼图标签在窄卡片里会被截断**（截图里 `SEDIMENT 1…`）：ECharts 默认 label 靠左溢出，1440px 下右列卡片宽度约 480px。属可选的排版打磨，不影响读数（图例完整列出 7 类与颜色），本轮未改。
2. **`GET /api/admin/stats` 的字段仍不在契约里**（`docs/api-spec.md` 无此端点）：本次复跑等于给 `docs/refactor-consolidated-impl-001.md` 里那条 CONTRACT-ISSUE（`ci-admin-stats-shape`）补了一次真实样本，建议 v1.28 正式收编时以本文件 §1 的字段为准。
