# frontend-todos-003 实施记录 001

> 针对 `docs/agent-todos-003.md` 中与前端有关的 B16–B22 与 C 段口径，逐项记录实施状态与证据。
> 本文件只记录前端侧，不涉及后端 A20–A25；也不改动 `agent-todos-003.md` 本身。
> 版本：v1.0（2026-11-21）

## 0. 结论速览

| 项 | 状态 | 说明 |
| --- | --- | --- |
| 框选几何 bug（用户报） | 已修 | 误差从 dy≈12.8px 到 dx/dy/dw/dh 全 0 |
| 「查看详情」点不到（用户报） | 已修 | 链接高度 0px → 19.19px |
| B16 jobs failed 语义 | 已做 | 注释 + 红色标签 + 「整理失败，可重试」 |
| B17 待定区 | 已做 | 只列 draft，展开看四条闸门与 reason |
| B18 个人库 / 知识点 | 待做 | 依赖 A20 + A23，后端 `GET /library/tree` 已 200 |
| B19 卡片四页 | 待做 | 依赖 A23，后端 `GET /cards` 已 200 |
| B20 复习三页 | 待做 | 依赖 A22，后端 `GET /reviews/due`、`/reviews/stats` 已 200 |
| B21 公共库只读 | 阻塞 | `GET /api/public/library/tree` 仍 404 `GLEAN-2006`（A24 未落） |
| B22 相似沉淀 | 待做 | 依赖 A21 |

## 1. 用户报的两个 bug

### 1.1 手动框选的框与鼠标轨迹不符

**根因两层**

1. `web/src/components/CropDialog.vue` 里图片与选框都放在 `.crop-stage`（`max-height:60vh; overflow:auto`）中，图片 `width:100%` 会被手机长图撑出可视区，百分比按 stage 高度算，垂直方向整体错位。
2. el-dialog 入场动画期间坐标系仍在移动（实测 stage 的 y 从 207.4 变到 220.2，差 12.8px），用户在动画未结束时起框必然偏移。

**改法**

- 新增 `.crop-canvas`（`position:relative`）包住图片与选框，stage 改 flex 居中 + `height:60vh; overflow:hidden`，图片 `max-width/max-height` 双约束。
- 新增 `settled` 门：`@opened` 之后才允许拖框，`@closed` 复位；同时 `imageReady` 在 `@load` 之后才为真。
- `onPointerDown` 先判断落点是否在图片内，落在留白直接返回。

**证据**：`web/.tmp/crop-geom-check.mjs` 断言 25%/20% → 75%/60% 拖动后，选框与鼠标坐标
`误差 dx=0.0 dy=0.0 dw=0.0 dh=0.0`（1440×2560 长图，显示 304×540）。

### 1.2 已完成的题目无法重复查看

**归前端负责**：`web/src/views/SolveView.vue` 当时只是占位页。

**改法**：重写为真实详情页 —— `getQuestion` + `GET /api/sessions/{sessionId}/messages`，渲染题干与每条助手消息；`solveState=done` 时点「开始解答」先 `retryQuestion` 换新会话再开流（`GLEAN-3002` 口径）；断流落 `GLEAN-3008`。

**附带修掉的第二个真 bug**：`.question-list` 是 `el-checkbox-group`，Element Plus 注入
`.el-checkbox-group { font-size:0; line-height:0 }`，导致「查看详情」链接继承 `line-height:0`、
高度 0px，Playwright 判定不可见、真人也几乎点不到。修法：`.question-list` 显式恢复
`font-size: var(--el-font-size-base, 14px); line-height: 1.6;`，`.question-item__link` 加 `display: inline-block`。

**证据**：`.question-item__link` 高度 19.1875px；详情页题干、答案渲染正常；`page.reload()` 后仍可查看；无 pageerror。

### 1.3 框里认不出字时要能手输题面（后端契约内置兜底）

后端对空页 `POST /api/pages/{pageId}/crop` 只带 box 时返回 `400 GLEAN-2009`，`details.reason = "无法识别框选区域，请手动输入题面"`；带 `stemMd` 立刻 201。

前端在 `web/src/components/PageResultPanel.vue` 加兜底弹窗：命中 `GLEAN-2009` 且本次没带 `stemMd` 时，把后端 `reason` 原文与一个 textarea 一起弹出，用户输入后再带 `stemMd` 重发。文案键 `COPY.workbench.stemFallbackTitle / stemFallbackHint / stemFallbackPlaceholder / stemFallbackConfirm / cropNoNew`。

另：后端题级 `POST /api/questions/{id}/crop` 目前是空实现（返回原题、`questionCount` 不变），前端识别「返回的题 id 已存在」时提示「这个框没生成新题，换个位置再框一次」，不往列表里塞重复行（属后端范围，已记入遗留）。

## 2. B16：jobs 真任务语义

- `web/src/api/jobs.ts` 顶部注释按 C-16/C-17 改写：`queued → running → done | failed`，`result.sedimentId === null` 只代表 `failed`，必须提示「整理失败，可重试」。
- `web/src/components/PageResultPanel.vue` 新增 `jobTagOf(questionId)`：`failed` 红、`done` 绿、其余黄；`failed` 时 `title` 给出可重试文案。
- 文案键：`COPY.solve.jobQueued / jobRunning / jobDone / jobFailed / jobFailedRetry / jobUnknown`。

## 3. B17：待定区

- `web/src/views/PendingView.vue`：`listPendingSediments({ page, size })`，列表只展示 `status=draft` 的条目。
- 每条可展开闸门明细：`gateReport[].rule` 只有 `confidence | solutionDepth | methodPresent | errorCauseEvidence` 四值（C-18），中文标签由 `RULE_LABEL` 映射；`result=pass/fail` 显示为标签；`reason` 原文直出。
- 无记录时显示「这一条没有闸门记录」，不伪造成功。
- 侧栏角标仍取 `GET /api/sediments/pending` 的 `total`。

## 4. 待做项的状态（B18–B22）

本版本落盘时，`web/src/views/{LibraryView,KnowledgePointView,CardListView,CardEditView,CardDetailView,ReviewHomeView,ReviewSessionView,ReviewResultView,ReviewStatsView}.vue` 仍是占位页；后续实施记录见 `frontend-todos-003-impl-002.md`。
