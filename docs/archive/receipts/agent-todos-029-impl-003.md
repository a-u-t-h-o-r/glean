# 前端回执 003：答案索引卡（B63）

> 承接 `docs/agent-todos-029-impl-002.md`（B58 真会话首页）。本篇只讲 B63：答案太长时给一个「跳到小节」的索引，并说清它为什么不违反「前端不解析正文」。

## 1. 做了什么

答案右侧的助手气泡 / 题目详情页的解答卡，当正文里**至少有 2 个二级标题**且原文 ≥200 字时，正文上方出现一行小圆角按钮（`跳到小节 · 思路 · 步骤 · 结论`），点一下滚到对应小节，并把该标题闪一下（1.2s）。

两个新东西：

| 文件 | 作用 |
| --- | --- |
| `web/src/components/AnswerIndexCard.vue` | 从 `source` 里扫出二级标题列表，渲染索引与跳转 |
| `web/src/components/MarkdownView.vue` | 新增 `sectionKey` prop：扫描时给 `h1/h2/h3` 挂 `id="md-section-{key}-{i}"` |

接线两处，两边传**同一个 key**（id 才能对上）：

- `web/src/views/HomeView.vue:220-231` —— 助手气泡用 `item.id`，流式中的气泡不显示索引。
- `web/src/views/SolveView.vue:402-405` —— 解答卡用 `item.id`。

## 2. 为什么这不算「前端解析正文」（口径 40）

索引只做两件事：**切标题**、**滚动**。

- 只用 `/^(#{1,3})\s+(.+?)\s*#*\s*$/gm` 找标题行，不读正文语义、不判断对错、不抽「答案」；
- 不改变渲染结果：`MarkdownView` 只往标题上加 `id` 和一个 `scroll-margin-top`，正文一个字都不动；
- 标题不够（<2 个二级标题）或正文太短（<200 字）时**整块不渲染**，不会出现空壳索引。

## 3. 一个 UX 细节：索引吸顶

第一版索引跟着正文一起滚走，点完就找不到了。改成 `position: sticky; top: 0`，并把标题的 `scroll-margin-top` 提到 `46px`，跳转后标题不会被索引条盖住。截图 `web/.tmp/shots/index-long.png` 是跳转后的样子：索引条钉在气泡顶部，正文滚到「结论」。

## 4. 验收（拦截式 8/8）

脚本 `web/.tmp/ui-index.mjs`（只桩 `/api/`，其余走真 vite），构造一条长答案（3 个二级标题 + 大段正文）：

| # | 断言 | 结果 |
| --- | --- | --- |
| 1 | 长答案出现索引卡（3 个） | PASS |
| 2 | 索引只列二级标题（思路/步骤/结论） | PASS |
| 3 | 正文标题挂上稳定 id（`md-section-12-0/1/2`） | PASS |
| 4 | 点击「结论」后滚动容器 `scrollTop=664`（之前 0） | PASS |
| 5 | 被跳转的小节短暂高亮（`flash=1`） | PASS |
| 6 | 短答案（<200 字）不出现索引 | PASS |
| 7 | 只有 1 个二级标题的长答案不出现索引 | PASS |
| 8 | 无页面异常 | PASS |

另外把上一轮的解题链路脚本 `web/.tmp/ui-b60.mjs` 在真后端上重跑了一遍，**12/12** 仍全过，解答卡的实际渲染里能看到索引条（`跳到小节 分步解析 涉及的考点 最终答案 来源`），说明接线没破坏原有追问流程。

**一次断言写错**：第 4 条最初用「标题的 `getBoundingClientRect().top` 落在上半屏」判断，结果 FAIL——正文不满一屏时根本没有可滚动量，`scrollIntoView` 是空操作。改成「找最近的滚动祖先，断言 `scrollTop > 0`」并让测试答案足够长（填到超过 `max-height: 60vh`）后才成立。产品没问题，是判据不对。

## 5. 三闸门

| 闸门 | 结果 |
| --- | --- |
| `npm run typecheck` | exit 0 |
| `npm run check:copy` | 文案检查通过：无裸中文、无禁词 |
| `npm run build` | ✓ built in 6.50s；`index-DuIWjPO1.js` 1,109.65 kB / gzip 368.28 kB；`HomeView-tpW5k_qP.js` 6.04 kB；`SolveView-OEUrGLLN.js` 10.20 kB |

新增文案键：`COPY.solve.indexTitle`（`web/src/utils/copy.ts:241` 附近，值「跳到小节」）。

## 6. 包 C 的其余三条（B64/B65/B66）现在的实际状态

按 `docs/refactor-consolidated-001.md:72` 的定义逐条对，这三条在「真会话首页」落地时**大部分已经自然满足**，本轮没有额外加花活：

| 条目 | 定义 | 现状 | 证据 |
| --- | --- | --- | --- |
| B65 就地展开流式 | 回答在气泡里逐帧出现，不跳页 | 已满足：`streamMessage` 的 `onDelta` 直接拼进当前气泡，`done` 后回拉服务端消息替换 | `ui-chat.mjs` 的「两帧 delta 拼一条气泡」「done 后回拉服务端消息」两条断言；截图 `web/.tmp/shots/chat-stream.png` |
| B66 解答下方就地追问 | 不用另开页面就能接着问 | 已满足：composer 固定在会话底部，同一 `sessionId` 继续发 | `ui-chat-real.mjs` 7/7（含「刷新后用户/助手消息仍在」） |
| B64 视觉骨架 | 标题区 / 消息流 / composer / 会话列表 四块 | 已满足：`home__layout` 两栏（消息 + 侧栏会话列表），`@media (max-width: 1023px)` 收成单栏且侧栏提到上面 | 截图 `chat-empty.png`、`chat-real.png` |

所以包 C 现在只剩 **B59** 一条真缺口（等 `message.pageId`）。

## 7. 还没做的

- **B59**（拆题结果进消息内卡片）仍卡在契约：`message` 没有 `pageId`，拆题结果挂不到某条消息上。等 v1.32。
- **B74**（「系统生成」徽标）：契约 `cardOrigin` 只有 `MANUAL|SEDIMENT|SUGGEST` 三值，后端也只写这三值，没有数据源。`SUGGEST` 的文案是「采纳建议」，按口径不新增第二套叫法。

## 8. 复跑

```powershell
cd D:\javaspace\Agent\Glean\web
$env:TEMP='D:\javaspace\Agent\Glean\web\.tmp-browser'; $env:TMP=$env:TEMP
node .tmp\ui-index.mjs    # 8/8
node .tmp\ui-b60.mjs      # 12/12（需要 8080 后端 + 15432 数据库）
```
