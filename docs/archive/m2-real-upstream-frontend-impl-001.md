# 切真上游 · 前端落地记录（M2 / 对 `m2-real-upstream-frontend.md` 的补充）

> 版本：**v1.0**（2026-11-21）
> 针对文档：`docs/m2-real-upstream-frontend.md`（v1.0）的 **§2 任务 F1**、**§3 任务 F2**、**§4 任务 F3**、**§6 验收**。
> 按「文档只增不改」的约定：本文是新建文件，未改写原交接文档，也未改 `docs/` 下其它文件与 `demo/`。
> 改动范围：仅 `web/`。

---

## 0. 一句话

F1、F2、F3 三项全部完成；四种定界符同页渲染 + 流式半截补全的验收 5/5 通过；`typecheck` 与 `check:copy` 均 exit 0。真上游只改后端配置，接口形状无变化，前端只动了渲染层与等待文案。

---

## 1. F1 · 补 `\[...\]`（`web/src/utils/markdown.ts`）

正则从 3 个分支扩到 4 个，块级优先：

```ts
// 改前
const MATH = /\$\$([\s\S]+?)\$\$|\\\(([\s\S]+?)\\\)|\$([^$\n]+?)\$/g
// 改后
const MATH = /\$\$([\s\S]+?)\$\$|\\\[([\s\S]+?)\\\]|\\\(([\s\S]+?)\\\)|\$([^$\n]+?)\$/g
```

回调随之改成 5 个参数，并按「捕获组第几组命中」决定 `displayMode`：

```ts
const protectedSrc = closeOpenMarks(src).replace(MATH, (raw, block, bracket, paren, inline) => {
  // 捕获组顺序与 MATH 一致：$$..$$ 与 \[..\] 是块级（displayMode），\(..\) 与 $..$ 是行内
  const tex = block ?? bracket ?? paren ?? inline
  const display = Boolean(block ?? bracket)
  ...
  rendered = katex.renderToString(tex, { displayMode: display, throwOnError: false })
})
```

两个约束都守住了：

1. 传给 KaTeX 的是**去掉定界符的裸 tex**（靠捕获组天然成立）；
2. 「抽取 → `md.render` → 回填」三段式没动，`html: false` 仍然拦裸 HTML。

## 2. F2 · 流式补全 `\(` / `\[`（同文件 `closeOpenMarks`）

在既有的 `$` / `**` / 反引号逻辑**之后**追加两行，且仍在公式占位之前：

```ts
if (result.split('\\(').length !== result.split('\\)').length) result += '\\)'
if (result.split('\\[').length !== result.split('\\]').length) result += '\\]'
```

- 用「开符号出现次数 ≠ 闭符号出现次数」判奇偶，而不是简单 `% 2`：真上游正文里偶尔会先出现 `\]` 再出现 `\[`，这种写法不会把计数算歪。
- `$` 那一支的先后关系（先算 `$$`，再从剩余里算单个 `$`）原样保留。

## 3. F3 · 等待文案按 20–30s 口径

新增 3 个 COPY 键（`web/src/utils/copy.ts`），组件里不写裸中文：

| 键 | 文案 | 出现在 |
|---|---|---|
| `workbench.stageUploadingHint` | 网络慢的时候上传会久一点，中途不用重复点 | 上传阶段进度条下方 |
| `workbench.stageParsingHint` | 真图识别通常要 20–30 秒，这段时间你可以切到别的页面，回来进度还在 | 识别阶段进度条下方 |
| `solve.solvingHint` | 解答是逐字生成的，完整写下来通常要 20–30 秒 | 题行「解题中」之后 |

改动点：

- `web/src/components/UploadPanel.vue`：新增 `const waitingHint = computed(...)`（只在 `uploading` / `parsing` 有值），模板加 `<p v-if="waitingHint" class="upload-progress__hint">`，样式 `.upload-progress__hint { margin: 6px 0 0; font-size: 12px; color: var(--glean-text-muted) }`。
- `web/src/components/PageResultPanel.vue`：题行状态行加 `<span v-if="...state === 'running'" class="question-item__stage-hint">{{ COPY.solve.solvingHint }}</span>`，样式 `.question-item__stage-hint { margin-left: 8px; color: var(--glean-text-muted) }`。

原文案（「正在识别题目」「解题中」等）一个都没改，仍是 `store.stepLabel` 与 `solveStageLabel()` 的确定值输出；进度条的四段映射（0–40 / 40–70 / 70–95 / 100）也没动。**全站没有出现「预计 3–5 秒」这类秒级承诺**，禁词检查同时通过。

## 4. 验收结果（`web/.tmp/math-check.mjs`，Playwright 驱动本机 Chrome）

脚本不复制实现，直接 `await import('/src/utils/markdown.ts')` 调真实模块（Vite dev 转译），逐条断言「KaTeX 节点数」与「残留定界符」。

| # | 用例 | 输入 | 结果 |
|---|---|---|---|
| 1 | 四种定界符同页 | `行内 $x^2$ 与 \(y^2\)，块级 $$a+b$$ 与 \[c+d\]` | PASS `katex=4`，无残留 |
| 2 | 流式半截 `\(` | `先写一半 \(x^2` | PASS `katex=1` |
| 3 | 流式半截 `\[` | `先写一半 \[\int_0^1 x\,dx` | PASS `katex=1` |
| 4 | 流式半截 `$` | `先写一半 $a+b` | PASS `katex=1` |
| 5 | KaTeX 报错降级 | `坏公式 $\frac{1}{$ 不中断` | PASS `katex=0`，无异常、无 `\u0001` 残留 |

`total 5, pass 5, fail 0`。视觉留证：`web/.tmp/shots/m2-math-four-delims.png`（行内 x²、y² 与块级 a+b、c+d 同时成公式）、`web/.tmp/shots/m2-math-streaming.png`（两个半截输入都直接出公式，没有裸 `\(`）。

对应 `m2-real-upstream-frontend.md` §6 四条：

1. 四种定界符都渲染成公式 —— ✅ 用例 1。
2. 流式过程中不出现半截 `\(` 裸文本 —— ✅ 用例 2/3/4（在 `renderMarkdown` 入口层验证，正是每帧实际调用的函数）。
3. KaTeX 报错不抛异常、不中断流、降级原文 —— ✅ 用例 5（`throwOnError: false` 未动）。
4. 等待文案不含秒数承诺、按 20–30s 体感设计 —— ✅ §3。

## 5. 质量闸门

| 检查 | 结果 |
|---|---|
| `npm run typecheck`（`vue-tsc --noEmit`） | exit 0 |
| `npm run check:copy` | 「文案检查通过：无裸中文、无禁词」 exit 0 |
| 组件内裸中文 | 0（新增文案全部走 `COPY`） |
| 禁词（保证/一定/必考…） | 0 |

## 6. 没做的事 / 留给下一轮

1. **真上游慢速时段的端到端闪烁复看**：本轮在渲染层用「半截输入」直接验证，没有连真上游跑一次 20–30s 的慢流。等后端把真上游配置上线、`qwen3-vl-plus` 真跑起来，用一次真实求解肉眼确认即可（无需改代码）。
2. **打包体积**：`WorkbenchView` chunk 仍 1.37MB（katex + highlight.js 全量），与本次改动无关，未处理。
3. **`detectNote` 三成因**：仍以服务端 `status` 为准、原文直出（`PageResultPanel` 未拼文案）；真上游「已识别 12 题，超过 10 题上限」这条文案的可见性要等真图超限才能看到，代码侧无需改动。
4. 原交接文档 §7「不要做的事」逐条遵守：未改 `docs/` 其它文件、未改 `demo/`、未改 `web/mock/server.mjs` 的返回形状、未引 axios、未在组件写裸中文。
