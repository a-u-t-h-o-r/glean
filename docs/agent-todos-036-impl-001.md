# 前端回执 001：A136 自动判定题目 + B98 消息内逐题解答

> 派单：agent-todos-036 §2（A136）+ agent-todos-035 §5（B98）。契约 v1.37（`content` 可为空串，仅 `pageId` 非空时）/ v1.38（未动 `/enums` 的 gateRule）。

## 1. 结论

| 要求 | 状态 | 证据 |
| --- | --- | --- |
| ① `looksLikeProblem(draft)` 像题 → `POST /api/pages(text)` → 用 `{"content":"","pageId":N}` 发送 | 完成 | `ui-a136` 第 3–4 条：`posts=1`、请求体 `{"content":"","pageId":91}` |
| ② 发送闸门放宽为「有挂页即可发」 | 完成 | `canSend = (draft 非空 ‖ attachedPageId ≠ null) && !draftTooLong && !sending` |
| ③ 消息 done 后对该页 pending/failed 的题串行 `streamSolve`（复用 `useSolveQueue`，不显示 delta） | 完成 | `ui-a136` 第 7–9 条：两题各 1 次、`maxInFlight=1`、卡片上出现「答案：3」「答案：1/3」 |
| ④ 卡片 done 行显示 `shortAnswer`，失败行给「重试」 | 完成 | `ui-a136` 第 9 条 + 截图 `a136-card.png` |
| 闲聊不建页 | 完成 | `ui-a136` 第 1–2 条：`posts=0`、请求体无 `pageId` |
| 误判兜底「改成直接聊天回答」 | 完成 | `ui-a136` 第 11–12 条：点击后不再建页，发出的消息是原文、无 `pageId` |

`web/.tmp/ui-a136.mjs` **12/12 PASS**。

## 2. 代码改动

| 文件 | 改动 |
| --- | --- |
| `web/src/utils/problem-detect.ts`（新） | `MIN_LENGTH = 12` + 五类特征：行内 `$…$`、LaTeX 命令（`\lim|\frac|\int|\sum|…`）、明文数学记号（`lim\|sin\|cos\|tan\|log\|ln\|dx\|dy\|dt`）、题干词、选项行 / 行首编号。注释写明误判成本（多一次建页 + 一次文本拆题，不污染沉淀，页可删） |
| `web/src/views/HomeView.vue` | `send()` → `dispatch(text, forceChat)`；像题时 `createPage({ text }, newIdempotencyKey())` 并 `markAutoRouted(pageId, text)`（sessionStorage），消息体改 `{ content: '', pageId }`；`finally` 里 `void autoSolvePage(pageId)`；新增 `autoSolvePage`（`useSolveQueue` 串行、不显示 delta、800ms 轮询 `GET /api/questions?pageId=` 后 `bumpPage` 刷新卡片）、`retryOneQuestion`、`routeAsChat`、`canSend` 放宽 |
| `web/src/components/MessagePageCard.vue` | props 加 `refreshKey`（`watch` 绕缓存重拉）、`defineEmits<{retry}>`；行内新增 `.page-card__answer`（done 且有 `shortAnswer` 时 `答案：…`）与 `.page-card__retry`（failed 时只重跑该题）；网格加一列给答案 |
| `web/src/composables/useSolveQueue.ts` | 新增 `QueueQuestion` 结构并让 `load()` 收它——`GET /api/questions` 的 items 与 `PageQuestion` 形状不同，原来喂不进去（TS2345） |
| `web/src/api/types.ts` | `PageQuestion` / `Question` 各加 `shortAnswer: string \| null`（v1.37/A134） |
| `web/src/utils/copy.ts` | `home` 段加 `autoRoutePrefix/autoRouteSuffix/autoRouteFallback/emptyUserContent/answerPrefix/cardRetry`；`chatImageHint` 改口径（图片现在会拆成题再挂到消息上） |

UI 上的可见性（036 §2 要求「必须可见」）：助手气泡**最上方**一行「已按题目解答 · 第 N 页」+ 次级按钮「改成直接聊天回答」；用户气泡在 `content` 为空时显示本地记下的原文（`sessionStorage`），刷新后没有记档时退到「（这段内容已作为题目建页）」。

## 3. 判定口径的两处调整（读条文后发现原样实现会漏判）

派单给的特征里「求…」我最初写成 `求[解证值出]`，实测「求极限 lim_{x->0} sin(3x)/x」被判成闲聊（`posts=0`）。原因是：

1. **「求」后面不一定是「解/证/值/出」**——「求极限」「求导」「求面积」都会漏。改成「求」出现在分句开头（前一字符是标点/空白/行首）即算命中；
2. **用户手打常常不写 TeX**——`lim_{x->0}` 没有反斜杠，`\lim` 那条正则抓不到。补一条明文记号特征 `\b(lim|sin|cos|tan|log|ln|dx|dy|dt)\b`。

同时避免反向误伤：`求`、`设` 要求出现在分句开头，所以「请求」「需求」「设计」不会误判。这两条都写在 `problem-detect.ts` 的注释里，属于**加严了特征面、同时收紧了词的位置**，不是放宽阈值。

## 4. 三闸门

| 闸门 | 结果 |
| --- | --- |
| `npm run typecheck` | exit 0 |
| `npm run check:copy` | 文案检查通过：无裸中文、无禁词（`problem-detect.ts` 的判定关键词三行标了 `copy-ignore` 并写明「不是界面文案」） |
| `npm run build` | ✓ 7.09s；`index-DEFin6Sm.js` **1,110.39 kB / gzip 368.63 kB**、`index-BfFNc1MA.css` 397.29 kB / gzip 58.40 kB、`HomeView-BfOxSFZp.js` 24.08 kB / gzip 8.67 kB |

## 5. 真后端补验：被环境挡住（未完成，如实记）

`web/.tmp/ui-a136-real.mjs` 已写好（真登录 → 真发一句「计算 1+1 的值等于多少」→ 等自动建页与自动解答 → 用 `GET /api/questions?pageId=` 校验 `solveState=done` 与 `shortAnswer` 非空 → 刷新再验一次），但本机后端此刻不可用：

- `GET http://localhost:8080/actuator/health` 与 `POST /api/auth/login` 都是 **500**、响应体为空；
- `8080` 的 java 进程 pid **20148** 启动于 **20:12:17**，而 `demo/target/glean.jar` 的 mtime 是 **20:51:02** 且只有 **561 KB**（正常 fat jar 是几十 MB）——jar 在运行期间被重新打包且没打完，正是「运行中实例懒加载类失败」的形态；
- 21:07–21:12 连探 6 次仍是 500，`docker ps` 只有 `demo-db`（healthy）。

这不是前端缺陷，也不该由我在别的会话正在打包时抢 `demo/target` 重新出包。后端恢复后的复跑命令：

```powershell
cd D:\javaspace\Agent\Glean\web
$env:TEMP='D:\javaspace\Agent\Glean\web\.tmp-browser'; $env:TMP=$env:TEMP
node .tmp\ui-a136-real.mjs   # 期望全 PASS，并打印 pageId 与每题 shortAnswer
```

## 6. 复跑命令（拦截式，12/12）

```powershell
cd D:\javaspace\Agent\Glean\web
$env:TEMP='D:\javaspace\Agent\Glean\web\.tmp-browser'; $env:TMP=$env:TEMP
node .tmp\ui-a136.mjs
```

脚本桩要点（供以后改）：`GET /api/sessions/700/messages` 必须是**有状态**的——`POST` 之后要把 USER/ASSISTANT 两行（同样 `pageId`）写进桩数组，否则 done 后回拉会把带 `pageId` 的气泡覆盖掉，提示与题目卡一起消失（第一次跑就是这么挂的）。

## 7. 没做的事

- `GLEAN-2009`（页存在但非 `parsed`）在 A136 路径上的前端表现没有单独用例：`POST /api/pages` 刚建成就是 `parsed`，要造这个错误得先让拆题失败，成本高于收益；前端走的是与 `GLEAN-2006` 同一条 `catch`，已有一行文案兜底。
- 自动解答期间卡片是轮询刷新（800ms），没有做逐题进度条；`useSolveQueue` 里的 stage 文案目前只在详情页用。
