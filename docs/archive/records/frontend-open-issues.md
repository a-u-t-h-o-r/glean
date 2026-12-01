# 前端待决与契约问题清单（frontend-open-issues）

> 版本：v1.1（2026-11-20：负责人回填 D-01..D-05、CI-01..CI-02、CI-09..CI-11 结论；逐条答复见 `docs/frontend-open-issues-answers.md`）｜维护人：前端实现者（唯一前端）｜面向读者：项目负责人
> 上游：`docs/api-spec.md`（契约源）、`docs/frontend-guide.md`（实现手册）、`PRD-产品功能蓝图.md`（业务规则）

## 0. 这份文件怎么用

- 我每发现一个「需要你拍板」或「契约本身有矛盾」的点，就往这里**追加一行**，附出处行号、影响、我的建议、以及「你若不管我会怎么做」。
- 状态四档：`待定`（等你）｜`已定`（你已拍板，写明结论）｜`已规避`（我按默认行动做完且不阻塞）｜`已关闭`（问题消失/被上游修正）。
- 你只需要在「你的结论」列写一句话（或直接改状态为 `已定`），不必等我问。
- 编号不复用：`D-xx` 决策项，`CI-xx` 契约问题；M2 交付说明里的 `CONTRACT-ISSUE` 直接引用这里的 `CI-xx`。
- 「默认行动」一列是本文件的关键：**没有你的回复时，我按它继续推进**，不会因为待定项停摆。

---

## 1. 需要你拍板的决策（D）

| ID | 决策点 | 出处 / 现状 | 我的建议 | 默认行动（无回复时） | 状态 | 你的结论 |
|---|---|---|---|---|---|---|
| D-01 | 前端工程放哪：`Glean/web/` 还是仓库根 | `frontend-guide.md` §2 第 37 行给出的命令是 `pnpm create vite web --template vue-ts`，即建在子目录 `web/`；根目录当前只有 `docs/`、`demo/`、PRD、`wish.MD`，**没有** `package.json`/`src/`/`vite.config.ts`/`mock/`/`.env.local` | 建 `web/`，与 `docs/`、`demo/`（Maven 脚手架，不碰）并列 | 按 `web/` 建 | 已定 | 建 `web/`，`demo/` 不动（answers D-01） |
| D-02 | 「M2 做完停下」的准确边界 | 文档 `api-spec.md` §8（1234–1289 行）与 `frontend-guide.md` §17 里的 M1/M2/M3 是**联调里程碑**：M1=能发题能出解、M2=能沉淀能维护、M3=能复习能追溯。你的 M0–M3 是另一套切法，**你的 M2 ≈ 文档 M1，你的 M3 合并了文档 M2+M3** | 你的 M2 = 登录/注册 + 工作台三入口 + 上传压缩 + 拆题结果 + 三个纠错动作（merge/reparse/crop）+ 逐题 SSE 串行队列 + 待定区**角标占位**；沉淀正文/待定区列表/个人库/卡片/复习全部留到 M3 | 按建议执行，M2 完成后停手交自查清单 | 已定 | 采纳：你的 M2 ≈ 文档 M1（answers D-02） |
| D-03 | 「拆题结果页」是否独立路由 | `frontend-guide.md` §4（60–88 行）路由表**没有**拆题结果页；§5.1（89–109 行，工作台行在 96 行）把上传四段进度 + 拆题题目列表放在 `/workbench` 同页，纠错端点也挂在工作台那一行 | 放在工作台同页（上传区 → 拆题结果区，靠状态机 `idle→compressing→uploading→parsing→ready` 切换），不新增路由 | 不新增路由，同页分区 | 已定 | 不新增路由（answers D-03） |
| D-04 | 我怎么自验「8 秒等待时界面是否可用」「拆错纠错要点几下」 | 本机无浏览器自动化工具；`frontend-guide.md` §16.1（545–584 行）要求 `slow` 档必须实机走一遍 | 允许装 `playwright`（devDependency，仅本地）做无头截图 + 点击脚本，产出可复现的点击次数与可点性证据 | 不加 Playwright：用 mock 脚本验证 SSE 时序/注入/队列状态机，界面可用性改为给你一份手点清单 | 已定 | 装 `@playwright/test`（已在 devDependencies）；脚本待你说要时再写（answers D-04） |
| D-05 | 是否补 `@element-plus/icons-vue` | `frontend-guide.md` §2（24–45 行）的安装命令只列了 element-plus，未提图标包；但 §14 要求折叠侧栏「只显示图标 + `title`」、纯图标按钮必须有 `aria-label` | 补 `@element-plus/icons-vue`（同源官方包，非新框架） | 补上 | 已定 | 已补（guide §2 第 39/44 行，answers D-05） |

---

## 2. 契约问题（CI）——发现即登记，不改契约

| ID | 问题 | 出处（逐字） | 影响 | 我的处理（不改 api-spec） | 状态 |
|---|---|---|---|---|---|
| CI-01 | `GLEAN-2003` / `GLEAN-2005` 同时被定义成「201 软降级」和「422 错误」 | `api-spec.md` 第 582 行：「`GLEAN-2003` 未识别到题目 → **仍返回 201**，但 `status="needs_review"`、`questionCount=0`（不使用错误码，因为页面已创建）」；第 583 行：「`GLEAN-2005` 题目数超上限（>10）→ 返回 201 + `status="needs_review"` + `detectNote`」。而 §7.2 第 1174 行：「`GLEAN-2003` \| 422 \| 未识别到题目」，第 1176 行：「`GLEAN-2005` \| 422 \| 题目数超上限（>10）」 | 同一码两形态；若按 422 分支整页报错，就违反 `frontend-guide.md` §5.1 第 109 行「`status="needs_review"` **不报错**」 | 双路容错：201 走软提示 + 保留已识别列表；422 也保留列表、只提示不整页报错。mock 以 §5.2 的 201 为主场景，另留 422 变体 | 已定：201 为唯一形态（api-spec v1.1 §5.2/§7.2），422 变体作废 |
| CI-02 | `GLEAN-3003` 的 `details.retryAfter` 在契约里没有定义 | `frontend-guide.md` §16.1 第 580 行要求「按 `details.retryAfter`（无则 5s）倒计时」；但 `api-spec.md` §7.3 第 1188 行只写「`GLEAN-3003` \| 429 \| 已有求解在进行 \| 禁用按钮，等当前流结束」，`Retry-After` 头只在 §7.7 第 1229 行 `GLEAN-9004` 出现 | 前端读不到该字段时倒计时无依据 | 按 guide 读 `details.retryAfter`，缺失即 5s 兜底；mock 两种形态都下发以验证兜底 | 已定：契约已补 `details.retryAfter` + `Retry-After` 头（api-spec v1.1 §7.3） |
| CI-03 | `details` 的键名不可假设 | `api-spec.md` §2.4 第 90 行：「`details`：可为 `null`；键名由各错误码约定」；但 §7 全表只给语义，仅少数（2004 `details.suggest`、9004、9001 `details.fields`、2004 `pageId`）能对上键名 | 页面若硬解 `details.xxx` 会拿 `undefined` 崩样式 | 一律可选链读取 + 缺省兜底；组件只吃已归一化的展示模型 | 已规避 |
| CI-04 | 幂等重放的语义易被当成失败 | `api-spec.md` §2.6 第 107 行：「`POST /api/pages` \| 客户端带 `Idempotency-Key`；服务端 30 分钟内同 key 返回首次结果，`details.replayed=true`」 | 若按错误处理，用户重传会看到红色报错，实际应直接进结果 | 按成功处理：`replayed=true` 时直接渲染首次结果，附一行「已恢复上次上传」提示 | 已规避 |
| CI-05 | 「7 个 SSE 事件」与事件表实际内容不符（文档计数问题） | `api-spec.md` §0 第 11 行与 §6.2 第 1032 行均称「7 个」；但 §6.2 表内 `: ping` 一行自己写明「无（注释行，不是事件）」，真实事件只有 `meta/status/delta/need_clarify/done/error` 六个 | 严格按「事件名白名单 = 7」实现会把心跳当事件解析 | 白名单只收 6 个真事件；`:` 开头一律当注释丢弃（§6.7 第 3 条同义） | 已规避 |

---

## 3. 未来追加的模板

```markdown
| D-06 | <一句话决策点> | <出处章节+行号 / 现状事实> | <建议> | <无回复时我怎么做> | 待定 | |
| CI-06 | <一句话问题> | <api-spec 第 N 行逐字 / guide 第 N 行逐字> | <不修会怎样> | <前端如何规避> | 待定 |
```

写入纪律：
1. 每条必须带**出处行号**与**逐字引文**，不接受「文档里好像说过」。
2. 每条必须有**默认行动**，保证不阻塞 M0–M2。
3. 契约问题只登记与规避，**不许自行改 api-spec**；需要上游改的，在「状态」写 `待定` 并在 M2 交付说明引用 `CI-xx`。

---

## 4. v1.1 落地后复查（2026-11-20，M1 施工中新增）

§1 的 D-01–D-05、§2 的 CI-01–CI-08 均已关闭；以下两条是写 mock 时新发现的，编号续排。

| ID | 问题 | 出处（逐字） | 影响 | 我的处理（不改 api-spec） | 状态 |
|---|---|---|---|---|---|
| CI-09 | `inject=slow-then-error` 应该吐哪个错误码 | `frontend-guide.md` 第 580 行：「`inject=slow-then-error`：先 8s 再吐错（验错误态与重试）」，未指定码；而 `api-spec.md` §7.3 里 `GLEAN-3004` 是「指代不明」，按 §6.2/§6.6 它走 `need_clarify` 而不是 `error` 帧 | 若照字面发 `event: error` + `GLEAN-3004`，前端会把「追问」当成「求解失败」 | mock 改发 `GLEAN-3005`（上游超时），前端按 `error` 帧统一渲染 | 已定：正是 3005；guide §16.1 行 581 已改（answers §7） |
| CI-10 | `GLEAN-4002` 注入后的 UI 期望与码表语义冲突 | `frontend-guide.md` 第 581 行：「`inject=GLEAN-4002`：该沉淀显示待定、不弹红色错误」，含义是「闸门未过 → 落待定区」；`api-spec.md` §7.4 第 1196 行：「`GLEAN-4002` \| 409 \| 沉淀状态不允许该操作」，含义是「非法状态迁移」 | 同一个码两种语义，前端无法同时满足 | mock 按码表返回 409；前端把它渲染成「局部提示 + 不可操作」，不进全局错误页 | 已定：4002 仅「非法状态迁移」；闸门未过=201+pending（guide 行 582 已改） |

**默认行动（不回复也不阻塞）**：CI-09 前端对所有 `error` 帧一视同仁（错误态卡片 + 重试按钮），不按码分裂文案；CI-10 按 409 局部提示处理，不做整页错误。等你拍板再细化，改动只落在文案层与 `errors.ts` 的映射表。

### 4.1 mock 层自证结果（`web/scripts/smoke-mock.mjs`）

`MOCK_DELAY=fast` 下 18 条断言全绿，覆盖：登录/me、`GLEAN-1002` 奇偶计数式过期（单飞刷新 + 重放）、按 path 隔离、任意 GET 注入、无 token→1001、上传 201、Idempotency-Key 重放（`replayed=true` 且 pageId 相同）、`GLEAN-2005` 201 软降级、`GLEAN-3003` 429 + `Retry-After` + `details.retryAfter`、正常 SSE 帧序（meta→status×2→delta…→status→done）、`stream-abort` 断流无 done/error、`need_clarify` 关流、流内 `error` 帧（HTTP 200）、待定区 `total`、复习会话不存在→`GLEAN-5003`、`X-Mock-Trace` 回显。

修过的 mock 自身缺陷（供后端对照）：①SSE 响应头需 `flushHeaders()`，否则首字节要等到第一帧；②判断客户端断开不能用 `req.destroyed`（请求体读完后 IncomingMessage 会自动 destroy），要判 `res`；③`stream-abort` 要 `res.destroy()` 才能让浏览器侧看到断流；④上传的 2003/2005/parse-fail 必须走 201 正常体，不能进通用错误包。

---

## 5. M2 施工中新增（2026-11-20）

| ID | 问题 | 出处（逐字） | 影响 | 我的处理（不改 api-spec） | 状态 |
|---|---|---|---|---|---|
| CI-11 | 空页场景没有「手动框选」可用的端点 | `docs/api-spec.md` 第 617–624 行：`POST /api/questions/{questionId}/crop`，body `{box:{x,y,w,h}, stemMd?}`，201 返回 `{question}`；而 §5.2 的 2003 软降级页 `questionCount=0`、§7.2 第 1175 行 `GLEAN-2003` 直接落 `needs_review` | 页面 0 题时没有任何 `questionId`，用户最需要的「手动框选」反而不可用 | 空页时禁用「手动框选」按钮并提示「请先重新拆题」；代码内以注释标注 CI-11 | 已定：不必禁用，改用 api-spec v1.2 新增的 `POST /api/pages/{pageId}/crop` |
| CI-12 | `?inject=` 在浏览器里是「整页透传」，与手册的「单端点注入」不同 | `docs/frontend-guide.md` 第 578–583 行按 curl 口径描述 `inject=GLEAN-xxxx`（一次打一个端点）；但页面级 `?inject=` 会随该页所有请求发出 | 直接透传会让 `inject=GLEAN-3003` 把登录、角标也打成 429，UI 走查走不下去 | mock 侧加「注入归属门」：`1xx→/auth`、`2xx→POST /pages、/questions`、`3xx→solve、messages、retry、skip`、`4xx→/sediments`、`5xx→/reviews`、`6xx→/cards`、`9xx→任意`；不归属则忽略注入 | 已规避 |

**默认行动（不回复也不阻塞）**：CI-11 的禁用提示先保留，等后端补「页面级 crop」端点（例如 `POST /api/pages/{pageId}/crop`）再切换为可用；CI-12 只影响 mock，不改生产代码，若后端希望保留「任意端点注入」的 curl 语义，可在 mock 里另加 `X-Mock-Error` 头直连（已支持）。

---

## 6. M2 自走查实测（2026-11-20，fast / slow 两档，Playwright 驱动本机 Chrome 157）

脚本：`web/.tmp/walkthrough.mjs`（一次性，不进 package.json）；截图：`web/.tmp/shots/`。
环境：mock 5174（`MOCK_DELAY=fast|slow`）、vite 5173、视口 1440×900。

### 6.1 主链路 A（fast：首帧 0.5s、帧间 120ms）

| 观察点 | 实测 |
|---|---|
| 登录 → 工作台 | 0.5s |
| 拆题四段进度 | 5ms「正在压缩图片」→ 113ms「正在上传」→ 658ms「识别完成」；3 题 |
| 逐题队列阶段 | 检索中 → 解题中 → 自检中（三题都有） |
| 三题首字时间 | 1.9s / 4.1s / 6.1s（串行，前题 done 才开下一题） |
| 全部落定 | 6.6s |
| 渲染 | KaTeX 正常；三题答案各自不同（mock 按题干选模板） |

### 6.2 8 秒等待（slow：首帧 8s、帧间 600ms）

| 观察点 | 实测 |
|---|---|
| 1s 时进度文案 | 「正在识别题目」，进度条走 70–95% 条纹段 |
| 等待中切「待定区」 | 46ms 完成跳转，页面可正常渲染 |
| 切回工作台 | 进度仍在、状态未丢（store 层持有请求，组件卸载不影响） |
| 选图 → 出题 | 8237ms |
| 逐题 SSE | 首字 14.2s；三题 14.2s / 30.0s / 46.0s；整队 48.4s |

### 6.3 拆错纠错 C（`?inject=GLEAN-2005`，超 10 题软降级）

| 观察点 | 实测 |
|---|---|
| 上传结果 | 201 + `needs_review`，横幅「需要你确认一下 · 已识别 12 题，超过 10 题上限，请框选前 10 题」，12 题全部渲染 |
| 手动框选 | 可用（有空题时 CI-11 才禁用） |
| 修好所需点击 | **2 次**：①「重新拆题」②弹窗内「重新拆题」确认 |
| 纠错后 | 横幅消失、仍 12 题（mock 未裁到前 10，见 §6.4） |

### 6.4 求解 429 恢复 D（`?inject=GLEAN-3003`）

| 观察点 | 实测 |
|---|---|
| 点「全部解答」 | 第 1 题错误块「已有求解在进行 · GLEAN-3003 · 重试」，其余两题不启动（整队暂停） |
| 去掉注入后重跑 | 点一次「全部解答」即恢复，三题 6.6s 全部落定 |

### 6.5 走查中修掉的缺陷（均已复测）

1. **KaTeX 被转义**：`renderMarkdown` 先把公式渲成 HTML 再交给 `html:false` 的 markdown-it，导致界面显示 `class="katex"` 原文。改为「抽占位符 → 渲染 → 回填」。
2. **`props.page.questions` 崩页**：注入 2005 时通用错误包打在 reparse 上（返回体没有 `questions`），组件 `[...undefined]` 直接白屏。两层修复：mock 侧软降级码只归上传端点（`SOFT_DEGRADE` 集合），组件侧对 `questions` 兜底。
3. **同页三题答案一模一样**：mock 只有一套 `SOLVE_CHUNKS`。改为按题干识别（极限 / 定积分 / 数列）选模板，`methodMd` 同步。
4. **dev server 被 EBUSY 打断**：chokidar 撞上 `.tmp` 下的浏览器 profile 与编辑器原子写临时目录。`vite.config.ts` 的 `server.watch.ignored` 补 `**/.tmp/**`、`**/*.tmpdir/**`、`**/*.tmp` 等。

**默认行动**：以上 4 条已修，不需要你决策；§6.1–6.4 的「是否要改交互」由你拍板，改之前我按现状继续（M3 开工前不动这些）。

### 6.6 mock 已知不保真（不影响前端契约）

| 现象 | 影响 | 默认行动 |
|---|---|---|
| `GLEAN-2005` 软降级返回 12 题，文案却说「框选前 10 题」 | 走查时看不到「只剩 10 题」的效果 | 等你要演示效果时改成裁到前 10；不影响前端代码 |
| 重拆后仍返回同一页（同 12 题） | 只能验证「点击次数」，验证不了「拆得更准」 | 若需要，可让 reparse 按 hint 换一套 fixture |


### 6.7 补做：待定区角标（M2 清单第 6 条）

走查回看时发现「待定区角标占位」只做了 `useLibraryStore.pendingCount`，侧栏从未渲染它 —— 属于漏项，已补：

| 位置 | 改动 | 复验 |
|---|---|---|
| `web/src/layouts/AppSidebar.vue` | 挂载时 `void library.refreshPendingCount()`；「待定区」链接内渲染 `span.sidebar__badge`，`pendingCount > 0` 才显示，`aria-label="待定区 N"`；折叠态绝对定位到图标右上角 | Playwright 实测：展开态文本 `2`、`aria-label=待定区 2`；折叠态宽 16px、位于图标右侧 |
| `web/src/views/WorkbenchView.vue` | 去掉重复的 `refreshPendingCount()`（角标改为全局一次，避免首屏两次请求） | `npm run typecheck` / `npm run build` 均通过 |

数据来源仍是 `GET /api/sediments/pending` 的 `total`（`web/src/api/sediments.ts:getPendingCount`），失败静默保留旧值，不弹错。