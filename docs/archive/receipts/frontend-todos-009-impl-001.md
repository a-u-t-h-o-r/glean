# todos-009 前端实施记录 001（B38 前置：契约 v1.13 收窄 + 部署包取证）

- 针对文档：`docs/agent-todos-009.md`（v1.0，依赖契约 api-spec v1.13）§4.2 前端 B38 / B35、§4.1 A45 判据
- 只记录本轮，不改写 `agent-todos-009.md` 与既有 `frontend-todos-00x-impl-*`
- 日期：2026-11-22

## 0. 结论表

| 项 | 状态 | 说明 |
|---|---|---|
| **B38** 部署包复核 | **未开工（等 A45）** | 8090 现役产物仍是旧包，实测定量证据见 §2；A45 重建后我按 §3 的判据复核 |
| 契约 v1.13 前端落地 | **完成** | `PendingSediment` 由「继承 `SedimentSummary`」改为**六字段精简 DTO**，`subject` 必填 |
| **B35** 反向用例 | 延后 | 40 条公共题仍是 `assumed`，无 `verified` 样本 |
| A45 判据可行性 | **发现两条不可达判据** | 见 §4，建议改成可机械核对的字符串 |

## 1. 契约 v1.13 的前端改动（CI-13 收窄后）

`web/src/api/sediments.ts`：`PendingSediment` 原来写成 `extends SedimentSummary`（含 `subject/errorCauseSource/knowledgePointIds/updatedAt` 等），与后端 `SedimentPendingItem` 不符。v1.13 把待定区 items 裁定为精简 DTO 后改成：

```ts
export interface PendingSediment {
  id: number
  stemMd: string
  status: SedimentStatus
  subject: Subject        // v1.13 起必填
  confidence: number | null
  gateReport: GateReportEntry[] | null
}
```

- 注释里写明「`version`/`errorCauseSource`/`knowledgePointIds`/`updatedAt`/`embedding` 一律不下发，要用按 `id` 取详情」。
- `PendingView.vue` 的 `subjectLabel(item)` 保持原样：`MATH`→「数学」、`NETWORK`→「网络」、其余或缺失→整块不渲染。**A46 落地后科目标签自动出现，前端无需再改**（这也是 todos-009 §4.1 A46 的判据）。

## 2. B38 前置取证：8090 现役产物确实落后（我这边独立复核）

`web/.tmp/probe-8090.mjs` 直接读容器发放的静态产物：

```
index.html assets ["/assets/index-B1KpkPmt.js"]
/assets/index-B1KpkPmt.js {"len":1092579,"待复核":1,"未复核":0,"subjectLabel":0,"kp-mastery":0}
/workbench 200 text/html html=true
/library   200 text/html html=true
/pending   200 text/html html=true
```

对照我刚从 `web/src` 构建出的产物（`web/dist/assets/index-BnS1iCBn.js`，1,097.74 kB / gzip 363.99 kB）：

| 字符串 | 8090 现役（旧） | 当前源码构建（新） |
|---|---|---|
| `待复核` | **1** | **0** |
| `未复核` | 0 | **1** |
| `掌握度` | —（未测） | **2** |
| `subjectLabel` | 0 | **0**（见 §4） |

结论与 todos-009 §3.2 一致：**部署包落后，SPA 回落机制本身是好的**（三条路由都 200 + 含 `<div id="app">`）。

## 3. A45 完成后我要复核的清单（B38 执行内容）

1. `docker exec demo-nginx` 里 `assets/index-*.js` 含 `未复核` ≥1、`待复核` = 0；
2. `assets/KnowledgePointView-*.css` 含 `kp-unverified` 与 `kp-mastery` 各 1（见 §4 的路径修正）；
3. `assets/index-*.js` 的 hash 与 `web/dist` 一致（口径 33：能证明「这份 bundle 是这次构建出来的」）；
4. 浏览器 8090 走一遍：待定区 → 打开详情 → 填错因 → 保存（来源变「我的错因」）→ 确认入库；知识点弹窗灰标显示「未复核」；`/workbench` 刷新不 404；
5. A46 到位后再看一条：待定区条目的科目标签显示「数学/网络」。

## 4. 两条 A45 判据不可达（建议改写）

todos-009 §4.1 A45 的判据里有 `grep -c subjectLabel ≥1`，实测**做不到**：

- `subjectLabel` 是 `<script setup>` 里的局部函数，生产构建（esbuild minify）会把它改名，当前源码构建的产物里该字符串计数就是 **0**。用它可以证明「源码里有」，不能证明「产物里有」。
- `kp-mastery` / `kp-unverified` 是**路由级 CSS chunk**里的类名（实测在 `assets/KnowledgePointView-BOPcekJn.css`，`index-*.css` 里没有），所以在 `index-*.js` 里 grep 它们同样是 0。

建议把 A45 判据改成三条可直接核对的：

```bash
# 1) 文案：新包有「未复核」，没有「待复核」
docker exec demo-nginx sh -c "grep -c 未复核 /usr/share/nginx/html/assets/index-*.js"   # 期望 ≥1
docker exec demo-nginx sh -c "grep -c 待复核 /usr/share/nginx/html/assets/index-*.js"   # 期望 0

# 2) 样式：知识点页的 CSS chunk 里有未复核灰标与掌握度样式
docker exec demo-nginx sh -c "grep -lc kp-unverified /usr/share/nginx/html/assets/KnowledgePointView-*.css"  # 期望命中
docker exec demo-nginx sh -c "grep -c kp-mastery /usr/share/nginx/html/assets/KnowledgePointView-*.css"     # 期望 1

# 3) 产物同步：容器里的 JS 文件名 == web/dist 里的文件名（hash 对得上）
```

第 3 条才是口径 33 要求的「证明这份 bundle 是这次构建出来的」；前两条只证明「内容对」。

## 5. 闸门与遗留

- `npm run typecheck` exit 0、`npm run check:copy`「无裸中文、无禁词」、`npm run build` 通过（`✓ built in 5.24s`）。
- 这次构建产出的 `web/dist` 保持原样未拷进 `demo/web-dist`（口径 34：`demo/web-dist` 是产物、由 A45 的 `build-web-dist.ps1` 同步，前端不越界）。
- 遗留：B38 等 A45；B35 等 `verified` 样本。
