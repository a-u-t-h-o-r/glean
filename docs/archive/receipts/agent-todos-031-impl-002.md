# 前端回执：031 波 1（B92）与波 4（B74）

日期：2026-11-29
对应派单：`docs/agent-todos-031.md` §4 / §7；契约 v1.33
本轮回执补充 `docs/agent-todos-031-impl-001.md`（波 0/2/3），不改写那份。

## 结论表

| 项 | 状态 | 证据 |
| --- | --- | --- |
| B92 消息内题目卡（含挂页入口） | 完成 | 拦截式 10/10 + 入口 5/5 + 真链路 11/11；DB `page_id` 双写 `805 → 2 行` |
| B74 「系统生成」徽标（`AUTO` 第四态） | 完成 | 拦截式 5/5；四态文案 `手动创建/来自沉淀/采纳建议/系统生成` |
| 波 0 / 波 2 / 波 3 | 见 impl-001 | `ui-b93` 6/6、`ui-026-real` 18/18、`ui-b67` 22/22 |

后端前置已落地（本轮实测）：migration 到 **V17**（`V16__message_page_id.sql`、`V17__card_origin_auto.sql`）、`Message.java:25 private Long pageId`、`CardAutoTask.java` 存在、契约 `cardOrigin` 已含 `AUTO`。

## 1. B92 消息内题目卡

### 1.1 改了什么

| 文件 | 内容 |
| --- | --- |
| `web/src/api/types.ts:180-200` | `SessionMessage` 增 `pageId?: number | null`（注释写明「USER/ASSISTANT 双写同值，前端不配对」「闲聊与老消息为 null」） |
| `web/src/api/questions.ts:86-104` | 抽出 `StreamMessageInput` 并加可选 `pageId`，`streamMessage` 用它（此前匿名内联类型，加字段会被 TS 拦） |
| `web/src/components/MessagePageCard.vue`（新） | props `pageId`；数据 `GET /api/questions?pageId=&size=20`（031 指定口径，不拿 pageId 猜题号）；行内 `#序号(1起)` + 学科词表徽标 + 题面摘要 + 求解状态 + 「打开」；按页缓存避免切会话重复请求；403/404 显示一行文案而非破图 |
| `web/src/views/HomeView.vue` | 助手气泡内 `v-if="item.pageId"` 渲染 `<MessagePageCard>`（无 `pageId` 完全不占位）；`attachedPageId` 取自 `?pageId=`；发送时 `{content, pageId}`；发完自动摘除并 `router.replace` 清 query；新增「不挂这页」 |
| `web/src/views/WorkbenchView.vue` | 拆题结果上方加「就这页提问」→ `router.push({ path: '/', query: { pageId } })`（否则 `?pageId=` 只能手输） |
| `web/src/utils/copy.ts` | `home` 段加 `chatPageTitle/chatPageEmpty/chatPageFailed/chatPageAttach/chatPageDetach`；`workbench` 段加 `askWithPage: '就这页提问'` |
| `web/src/utils/plain-math.ts`（新） | 把 `plainMath()/summaryOf()` 抽成公共工具（题目卡与沉淀列表共用），列表里不再出现裸 LaTeX |

### 1.2 验收 A：拦截式（`web/.tmp/ui-b92.mjs`）**10/10**

| # | 断言 | 结果 |
| --- | --- | --- |
| 1 | 挂页消息下方渲染题目卡 `cards=1` | PASS |
| 2 | 卡片按 `GET /api/questions?pageId` 出题 `rows=2` | PASS |
| 3 | 请求带 `pageId=12` | PASS |
| 4 | 行内是 1 起序号 + 题面 + 状态 | PASS |
| 5 | 「打开」指向 `/questions/501` | PASS |
| 6 | 未挂页的会话没有任何卡片位 `cards=0` | PASS |
| 7 | 带 `?pageId=12` 进入显示挂页提示 | PASS |
| 8 | 发送请求体带 `pageId` `{"content":"…","pageId":12}` | PASS |
| 9 | 发送后挂页提示消失 | PASS |
| 10 | 无页面异常 | PASS |

### 1.3 验收 B：入口（`web/.tmp/ui-b92-attach.mjs`，真源码 + 桩）**5/5**

工作台贴题 → `.ask-page` 可见 → 点击跳 `/?pageId=77` → 首页显示「这页会挂在这条消息上 #77」→ 点「不挂这页」后提示消失 → 无异常。

### 1.4 验收 C：真链路（`web/.tmp/ui-b92-real.mjs`，无桩）**11/11**

| # | 断言 | 实测 |
| --- | --- | --- |
| 1 | 注册账号 | 201 |
| 2 | 文本建页 → `parsed` | 201 / parsed |
| 3 | 建 CHAT 会话 | 201 |
| 4 | 挂页追问返回 SSE | 200 `text/event-stream` |
| 5 | SSE 有 `done` 帧 | 有 |
| 6 | `GET /messages` 每条都带 `pageId` 键 | items=2 |
| 7 | USER 与 ASSISTANT 两行同 pageId | rows=2 |
| 8 | `pageId` 不存在 → `GLEAN-2006` 且 JSON | 404 `GLEAN-2006` |
| 9 | 刷新后卡片仍在，行数=题目数 | rows=1 questionCount=1 |
| 10 | 卡片里没有裸 LaTeX | 通过 |
| 11 | 无页面异常 | 通过 |

DB 侧复核：`select page_id, count(*) from message where page_id is not null group by page_id` → `805 | 2`、`804 | 2`（加上 A127 自己的 `781 | 2`）——双写落实。

**观察**：这次文本页里写了两道题，后端 `questionCount=1`（文本建页把两行并成了一题）——是后端的拆题口径，不是前端问题；断言按「行数=questionCount」写，所以两种口径都成立。

### 1.5 `GLEAN-2009`（页不是 `parsed`）没有前端用例

要造「页存在但不是 parsed」需要一张 `needs_review` 的真实页；本轮没造（文本页必然 parsed、图片页拆不出来时才会 needs_review，代价高且不确定）。这类校验后端有单测，前端只走同一条错误分支（`ApiError.code` 展示），不做假数据。

## 2. B74 「系统生成」徽标

| 文件 | 改动 |
| --- | --- |
| `web/src/api/types.ts:414-418` | `CardOrigin = 'MANUAL' \| 'SEDIMENT' \| 'SUGGEST' \| 'AUTO'`（注释区分「落库持久」与 `SUGGEST` 的内存指纹） |
| `web/src/utils/copy.ts:315` | `originAuto: '系统生成'`（其余三态文案一字未改） |
| `web/src/components/CardListPanel.vue` | `originLabelOf` 增 `case 'AUTO'` |
| `web/src/views/CardDetailView.vue` | `originLabel` 增 `case 'AUTO'` |

验收（`web/.tmp/ui-b74.mjs`）**5/5**：列表四条徽标 `手动创建|来自沉淀|采纳建议|系统生成`、详情页显示「系统生成」、页面不出现英文枚举 `AUTO`、无页面异常。截图 `web/.tmp/shots/b74-card-auto.png`。

## 3. 三闸门

| 闸门 | 结果 |
| --- | --- |
| `npm run typecheck` | exit 0 |
| `npm run check:copy` | 文案检查通过：无裸中文、无禁词 |
| `npm run build` | ✓ 7.23s；`index-_AtN304l.js` 1,110.72 kB / gzip 368.67 kB；`HomeView-DMykBxO2.js` 8.92 kB、`CardDetailView-Cq-dpk4L.js` 7.02 kB 各自独立 chunk |

## 4. 踩的坑（都是脚本侧）

- 真后端的 SSE 帧是 `event:done`（冒号后**没有空格**），我第一版断言写 `'event: done'` → 误报 FAIL。改成 `/event:\s*done/`。
- 会话列表项是 `.session-list__item`（按钮），不是 `.session-item`。
- `el-radio-button` 的真实 `input` 被 `<span class="el-radio-button__inner">` 盖住，只能点 span。
- 连续改多个文件后立刻跑 Playwright，偶发 `vite-error-overlay intercepts pointer events`（HMR 还没消化），重跑即好——不是产品缺陷。

## 5. 复跑

```powershell
cd D:\javaspace\Agent\Glean\web
$env:TEMP='D:\javaspace\Agent\Glean\web\.tmp-browser'; $env:TMP=$env:TEMP
node .tmp\ui-b92.mjs           # 10/10 拦截式
node .tmp\ui-b92-attach.mjs    # 5/5 入口
node .tmp\ui-b92-real.mjs      # 11/11 真链路（需要 8080 在跑）
node .tmp\ui-b74.mjs           # 5/5
```

## 6. 剩余

031 的五波前端侧至此全部落地。清单里与 A127 相关的 **B-01（主页非会话）已在 impl-002 关闭**，本轮无新增缺口；`GLEAN-2009` 前端用例待有 `needs_review` 真实页时补。
