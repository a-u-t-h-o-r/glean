# 前端实施记录 004-001：B23 全部落地 + B26 包体首刀（`docs/agent-todos-004.md` §5）

> 针对 `docs/agent-todos-004.md`（契约 api-spec v1.8）§5 的前端任务 B23–B27。只新增，不改写原文档。
> 记录时间 2026-11-21。

## 0 结论表

| 任务 | 状态 | 证据 |
|---|---|---|
| B23 题级 crop 语义 + `meta/enums.labels` 可选使用 | **完成** | `web/.tmp/ui-crop-b23.mjs` 7/7 PASS；`typecheck`/`check:copy` exit 0 |
| B24 真实数据路径走查 | **阻塞（无数据）** | 卡片无 4 个 TYPICAL、无到期复习项、公共题 `publicQuestionCount=0` |
| B25 retry/skip 接线 | **阻塞（等 A26）** | 真实 id `1019` 调 `POST /questions/1019/retry`、`/skip` 均 404 `GLEAN-2006` |
| B26 包体优化 | **完成（首刀）** | `MarkdownView` chunk 1,347.79 kB → **418.21 kB**（gzip 439.72 → 141.38 kB） |
| B27 公共库组树 | 未做（可选） | 契约无 tree 端点；当前 `size=100` 平铺 + 分页可用 |

## 1 B23-①：题级 crop 的语义修正

问题比文档写的更深一层：原实现里 `cropAnchor = questions[0]?.id`，**页头的「手动框选」按钮实际挂到首题**，
用户想「补一道新题」永远补不了，只会替换第 1 题的图。实测 `POST /pages/{pageId}/crop` 在已 `parsed` 的页上
也完全可用（pageId 297 → 201 新题 `id=1011`、`orderIndex=3`、`createSource=MANUAL_CROP`、`questionCount` 3→4），
所以两条路都要留。

改法：

- `web/src/components/PageResultPanel.vue`：`cropTarget = ref<number | null>(null)`（`null`=页级补题、给 id=题级换图）；
  `doCrop()` 按 target 分流 `cropPage` / `cropQuestion`；结果 id 命中已有题目就原地替换并提示「已更新这道题的图片」，
  否则追加并提示「已补上一道题」；页头按钮 `openCrop(null)`，题行新增「换这张图」按钮 `openCrop(question.id)`。
- `web/src/components/CropDialog.vue`：props 注释写明两种语义，`targetHint` 让弹窗提示语随目标切换
  （补题：在图片上按住拖出一个矩形 / 换图：框出这道题的完整区域，只替换这道题的图片，题目数量不变）。
- `web/src/utils/copy.ts`：删 `cropNoNew`，加 `cropUpdated`、`cropAdded`、`cropQuestion`、`cropReplaceHint`。

## 2 B23-②：`meta/enums.labels` 可选使用

- 新建 `web/src/api/meta.ts`：`getMetaEnums()`（模块级单飞缓存，失败清缓存以便重试）、`labelOf(labels, key, value)`。
- `web/src/views/PendingView.vue` 闸门规则标签改为 `labelOf(labels, 'gateRule', rule) ?? RULE_LABEL[rule] ?? rule`。
- 实测 `/api/meta/enums` 返回 200，但 `labels` 目前只有 `subject` / `mastery` / `sedimentStatus`，**没有 `gateRule`**，
  所以现在实际生效的仍是本地映射；服务端补上后无需改前端。

## 3 B23 验收（`web/.tmp/ui-crop-b23.mjs`，7/7 PASS）

脚本自造 1200×800 纯灰 PNG（手写 IHDR/IDAT/IEND + `deflateSync`），画面无字 → 必然触发 `GLEAN-2009` 手输题面兜底，
因此两条分支都被覆盖：

| 检查 | 实测 |
|---|---|
| 初始 | 3 题 |
| 页级框选新增一题 | 3→4，提示「已补上一道题」 |
| 题级框选题数不变 | 4→4，提示「已更新这道题的图片」 |
| 框选提示语区分补题/换图 | add=`在图片上按住拖出一个矩形`；replace=`框出这道题的完整区域，只替换…` |
| 待定区标签不裸出英文键 | PASS（`errorCauseEvidence` 未出现） |
| 无页面异常 | PASS |

截图：`web/.tmp/shots/b23-crop-added.png`、`b23-crop-replaced.png`。

## 4 B26：highlight.js 按需注册

`web/src/utils/markdown.ts` 把 `import hljs from 'highlight.js'`（全量语言包）换成：

```ts
import hljs from 'highlight.js/lib/core'
import bash from 'highlight.js/lib/languages/bash'
import json from 'highlight.js/lib/languages/json'
import javascript from 'highlight.js/lib/languages/javascript'
import typescript from 'highlight.js/lib/languages/typescript'
import python from 'highlight.js/lib/languages/python'
import sql from 'highlight.js/lib/languages/sql'
```

注册 `bash/shell/json/javascript/js/typescript/ts/python/sql`；未注册语言走 `hljs.getLanguage(lang)` 判断后原文输出，不报错。

构建结果（`npm run build`，需 danger-full-access + `TEMP=web/.tmp`）：

| chunk | 改前 | 改后 |
|---|---|---|
| `MarkdownView` | 1,347.79 kB / gzip 439.72 kB | **418.21 kB / gzip 141.38 kB** |
| `index`（Element Plus 全量 + Vue） | 1,094.19 kB / gzip 363.07 kB | 未变（`docs/frontend-guide.md:30` 写明一期全量引入） |
| 构建 | 6.46s | 6.44s |

仍剩 `MarkdownView` 418 kB，主要是 KaTeX（同步渲染，改异步会破坏流式首帧，按 B26 的「M3 前」再评估）。

回归：`web/.tmp/math-check.mjs` 5/5 PASS（四种定界符同页 4 个公式、半截 `\(`/`\[`/`$` 各 1、坏公式降级不抛错）。

## 5 B25 实测（阻塞证据）

用真实题目 id（页级 crop 产出 `1019`，`GET /api/pages/{pageId}` 能看到它）调用：

```
POST /api/questions/1019/retry -> 404 {"code":"GLEAN-2006","message":"资源不存在"}
POST /api/questions/1019/skip  -> 404 {"code":"GLEAN-2006","message":"资源不存在"}
POST /api/questions/999999/split -> 404 {"code":"GLEAN-2006","message":"资源不存在"}
```

不是前端调用路径的问题（`web/src/api/questions.ts:32` skip、`:41` retry），A26 落地后即可联调。

## 6 闸门

`npm run typecheck` exit 0；`npm run check:copy`「文案检查通过：无裸中文、无禁词」exit 0；`npm run build` `✓ built in 6.44s`。
