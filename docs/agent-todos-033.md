# 现场验收返工 033（个人库删树 / 对话入口 / 死控件清理 / 9002）

> 版本：**v1.1**（2026-11-29，§7 追加所有者裁决：工作台并入对话、留白型首页）
> 上一版：v1.0（同日，五个缺陷初稿）
> 依赖契约：api-spec **v1.35**
> 一句话：这一轮**不是新功能**，是四件「已交付但没落成你看到的样子」的返工 + 一个后端真 bug。

---

## 0. 所有者原话（2026-11-29 18:31，m05515）

> 为什么前端主体样式并没有改变？为什么个人库的那棵树还是存在，我不是说把它删掉吗？另外侧边栏左下角的按钮是无效的，把它去掉。以及知识点的搜索功能是无效的，使用直接触发 Glean-002

补充（同一轮追问的回答）：

> 个人库沉淀下拉，点选后，报错 9002。
> 等下，现在运行的 5173 是最新的吗？为什么我这里那个树不是默认折叠的，而是默认显示，列表需要额外切换？
> 对话也没实装，也不支持文字输入题目。我看到的前端主体，等下截图给你
> 收起侧栏：删掉，另外右侧那个上下文似乎也没实际用处？等我给你看截图

---

## 1. 先回答三个反问

### 1.1 「5173 是最新的吗？」——是，热更就是最新源码

`http://localhost:5173/` 返回的是本仓 dev 入口：

```
<script type="module" src="/@vite/client"></script>
<script type="module" src="/src/main.ts?t=1795946836630"></script>
```

vite 直接编译 `web/src/**`，没有 `dist` 中间层，**页面看到的行为就是当前源码的行为**。

### 1.2 「为什么树默认显示、列表要额外切换？」——因为交付把设计做成了「新增视图」，不是「换主视图」

`web/src/views/LibraryView.vue`（543 行）实测：

| 位置 | 现状 |
| --- | --- |
| `:31` | `type LibraryViewName = 'tree' \| 'sediments'` |
| `:34` | `const view = ref(rawView === 'sediments' ? 'sediments' : 'tree')` ← **默认 tree** |
| `:254-255` | 两个 `el-radio-button`（`viewTree`「知识点」/`viewSediments`「沉淀」）用来切换 |
| `:283` | `<template v-if="view === 'tree'">` 渲染整棵 `el-tree`（`:313`） |
| `:294-301` | 窄屏再降级成 `el-select filterable`（选一个知识点直接进详情） |

而 `docs/library-rework-001.md` §2 画的形态是「**进去就是我的题列表**，知识点降级为筛选器」，§B70 原文「`LibraryView` 主体换成 `SedimentList`；知识点树降级为折叠筛选器」。

**我的漏检**：验收时我按「降级 / 新增了列表视图」放过了，没有核「打开个人库第一屏是不是列表」。这一条算我的，不算交付方的。

### 1.3 「对话没实装、不支持文字输入」——两个都是入口问题，功能其实在

| 事实 | 证据 |
| --- | --- |
| 对话页存在且是真会话 | `web/src/views/HomeView.vue`（514 行）：`createSession({mode:'CHAT'})` 懒建、`streamMessage()` 真 SSE、`done` 后 `listMessages()` 回拉、composer 在 `:295-320`（`TEXT_LIMIT = 4000`） |
| 但它挂在 `/`（`name: 'home'`），**侧栏里没有这一项** | `web/src/layouts/AppSidebar.vue:30-34` 五项＝工作台 / 待定区 / 个人库 / 复习 / 我的 |
| 登录后普通用户被送去 `/workbench` | `web/src/views/LoginView.vue:57` `const redirect = explicit ?? (capability === 'admin' ? '/admin/dashboard' : '/workbench')` |
| 文字贴题存在但藏在工作台的小按钮后 | `WorkbenchView.vue:97` `<el-button class="text-entry" text ... @click="openText">` + `:112-133` 弹窗输入 |

所以：**对话页你根本走不到**（登录落到工作台，侧栏没有入口），**文字输入在一个 `text` 样式的小链接里**、还在 `:disabled="!upload.canStart"` 之后。这与 `docs/chat-first-001.md` 写的「侧栏第一项是**对话**、工作台退役」不一致。

---

## 2. 五个缺陷（按优先级）

### D-1（P0，前端，~0.5 人日）个人库彻底去掉树与视图切换

**现象**：进 `/library` 第一屏是知识点树，列表要额外点一下。

**根因**：见 §1.2 表格。

**修法（只动 `web/src/views/LibraryView.vue`）**：

1. 删除 `view` / `rawView` 与 `:254-255` 的 `el-radio-group`、`:283` 起的 `<template v-if="view === 'tree'">` 整块、`:294-301` 窄屏降级分支；
2. 页面主体只剩筛选条 + `SedimentListPanel`（`mine` 页签内）；
3. 知识点从「导航」变「筛选」：保留筛选条里的知识点下拉（数据来自 `useLibraryTree` 的 `index.items`），**选中后在下拉右侧出现一个「查看该知识点」链接** → `/library/{id}`（`KnowledgePointView` 的入口不丢）；
4. URL 查询参数保留 `status` / `kp` / `page`，刷新后筛选不丢。

**判据**：
- 打开 `/library`，**首屏没有一个 `el-tree`**（`document.querySelectorAll('.el-tree').length === 0`）；
- 首屏能直接看到沉淀条目（≥1 条有数据时）；
- 页面内不再出现「知识点 / 沉淀」这组切换控件；
- 选中知识点后 `GET /api/sediments?...&knowledgePointId=` 的请求**恰好 1 次**且列表刷新；
- 「查看该知识点」点进去是 `KnowledgePointView`，返回不丢筛选。

**注意**：公共库页签（`v-if="isAdmin"`，`:345` 的那棵 `public-tree`）**不在本次范围**，保留。

---

### D-2（P0，前端，~0.5 人日）让「对话」成为真正的主入口

**现象**：登录后看到的是工作台，侧栏没有对话；用起来像「没有对话功能」。

**修法**：

1. `web/src/layouts/AppSidebar.vue:30-34` 五项改六项，**第一项是「对话」**（`/`，`COPY.nav.chat` 新键）；工作台保留但排在后面（本轮不退役，避免同时动上传链路）；
2. `web/src/views/LoginView.vue:57` 非管理员落地页由 `/workbench` 改为 `/`；
3. 首页空态文案保留现有「有什么我能帮你的吗」+ composer，不新增话术。

**判据**：
- 登录成功（普通用户）后地址栏是 `/`，页面是对话 composer；
- 侧栏第一项文字是「对话」，点它回 `/`；
- 直链 `/workbench` 仍然可用（不 404、不重定向）。

---

### D-3（P1，前端，~0.2 人日）删掉两个没用的控件

**① 侧栏左下「收起侧栏」按钮点了没反应**

- 位置：`web/src/layouts/AppSidebar.vue:68-77`（`.sidebar__toggle`，只 `emit('toggle')`）；
- 真因：`web/src/layouts/AppLayout.vue:19` `const collapsed = computed(() => (isMedium.value ? true : userCollapsed.value))`——**窗口 1024–1439px 时 `isMedium` 恒真**，`:21-24` 的 `toggleSidebar` 改的是 `userCollapsed`，被上式覆盖，所以按钮看起来永久失效；
- 修法：**按所有者要求直接删**——移除 `:68-77` 的按钮与 `COPY.shell.collapseSidebar/expandSidebar` 的引用（文案键可保留，不删 `copy.ts` 里的键，避免 `check:copy` 空引用检查失败）；`AppLayout` 的 `collapsed` 逻辑保持现状（宽屏折叠、窄屏抽屉）。

**② 右侧「上下文」栏永远空白**

- 位置：`AppLayout.vue:79-82`（`<aside class="app-rail">` + `<div id="glean-rail" />` + `COPY.shell.railTitle: '上下文'`）；
- 真因：全仓**没有任何代码往 `#glean-rail` 挂东西**（`grep -r "glean-rail" web/src` 只有这一处定义）；
- 修法：删掉整个 `aside.app-rail`、`--glean-rail-w` 栅格列、`.app-rail*` 样式与 `COPY.shell.railTitle` 引用（`copy.ts` 的键保留）。

**判据**：
- `.sidebar__toggle` 与 `.app-rail` 在 DOM 中都不存在；
- 主内容区宽度变大（栅格由三列变两列），页面无横向滚动条；
- `npm run check:copy` 通过（不许留裸中文）。

---

### D-4（P0，后端，~0.1 人日）`GET /api/sediments?knowledgePointId=` 稳定 500

**现象**：个人库沉淀列表里点选知识点 → 前端弹 `GLEAN-9002`（服务器内部错误）。

**我的复现（8080 = pid 22512，admin_demo 的 token）**：

```
GET /api/sediments?page=1&size=5&knowledgePointId=20        → 500  Content-Type: application/json;charset=UTF-8  X-Trace-Id: c62ae02faa58483f8ba3b2a34d96cb69
GET /api/sediments?page=1&size=5&status=draft               → 200
GET /api/sediments?page=1&size=5&subject=&status=           → 200
```

**根因**：`demo/src/main/java/com/glean/service/SedimentService.java:90`

```java
w.apply("knowledge_point_ids @> ?::jsonb", "[" + knowledgePointId + "]");
```

MyBatis-Plus 的 `apply(String, Object...)` **只认 `{0}` / `{1}` 形式的占位符**，`?` 不会被替换也不会被绑定——SQL 原样带着一个裸 `?` 发给 PG。库内直接验证：

```
psql> select count(*) from sediment where knowledge_point_ids @> ?::jsonb;
ERROR: syntax error at or near ":"      ← 裸 ? 后面紧跟 :: 直接语法错
psql> select count(*) from sediment where knowledge_point_ids @> '[20]'::jsonb;
 68                                      ← 正确写法命中 68 行
```

同一工程的正确写法就在隔壁：`demo/src/main/java/com/glean/service/AuthService.java:150` `.apply("lower(username) = {0}", lowered)`。

**修法**：

```java
w.apply("knowledge_point_ids @> {0}::jsonb", "[" + knowledgePointId + "]");
```

（`{0}` 会被替换成 `?` 并由 wrapper 绑定参数；`::jsonb` 保留在 SQL 文本里。）

**判据**：
- `GET /api/sediments?page=1&size=5&knowledgePointId=20` → **200**，且 `total` > 0（开发库该知识点下 68 条沉淀）；
- `knowledgePointId=<不存在的 id>` → 200 且 `items: []`（不是 500）；
- 个人库选中知识点时前端**不再出现 `GLEAN-9002`**；
- `mvnw -B test` 不回归（基线 79 通过 / 12 跳过）。

---

### D-5（P1，前端，~0.2 人日）文字贴题要显眼，别再是隐藏链接

**现象**：「不支持文字输入题目」——实际支持，但入口是 `UploadPanel` 里一行 `text` 样式的「贴题」小按钮。

**修法**：工作台把「贴题」从 `UploadPanel` 的 `#actions` 槽里提出来，变成上传区下方**独立的输入区**（一行说明 + 多行输入框 + 「拆题」按钮），不弹窗、不再 `:disabled="!upload.canStart"` 之外额外隐藏；对话页 composer 已是输入框，不动。

**判据**：
- `/workbench` 首屏**直接可见**一个多行输入框（不用点任何按钮）；
- 粘贴一段文字点「拆题」→ 201 → 出现题目卡；
- 超过 4000 字时提交按钮禁用并显示计数。

---

## 3. 明确不做（本轮）

1. 不动公共库页签的树（管理员专属，`library-rework-001.md` v1.1 明确保留两形态）；
2. 不做 `/workbench` 退役（对话入口补上即可，两条路并存一轮）；
3. 不新增后端端点、不改契约（D-4 是实现 bug，契约 §5.5 本来就写着支持 `knowledgePointId`）；
4. 不动复习漏斗、不动卡片。

---

## 4. 「主体样式没变」这一条：等所有者截图

所有者已说明「等下截图给你」。截图到手前**不动手**，避免又按我的猜测改一版样式。
若截图确认只是「个人库还是树」导致观感未变，则 D-1 做完即闭环；若截图指整站视觉，需要先定参照（截图/站点/三个关键词），单独开一轮方案文档。

---

## 5. 我的文档动作（本轮已完成）

| 动作 | 内容 |
| --- | --- |
| 新建本文档 | 五个缺陷 + 判据 + 归属 |
| 不改契约 | D-4 是代码 bug，契约 §5.5 无需改 |
| 报告 | 已向所有者列出 §1 三个反问的结论与证据 |

---

## 6. 给两端的一句话

**前端**：按 D-1（删树、个人库首屏就是列表）、D-2（侧栏第一项「对话」、登录落 `/`）、D-3（删 `.sidebar__toggle` 与 `.app-rail`）、D-5（工作台文字输入不再藏在小按钮里）四条改；判据见各节，回执里逐条贴证据（含 DOM 断言与请求次数）。

**后端**：D-4 一行改动——`SedimentService.java:90` 的 `?` 换成 `{0}`；改完请贴「修复前 500 / 修复后 200 且 total>0」两条实测。

---

## 7. 所有者裁决（2026-11-29 18:50，本节优先于 §2 的 D-2 与 D-5）

> 工作台处置：**「工作台并入对话（对话式改造的真正形态）」**
> 首页视觉：**「留白型（居中大标题 + 输入框），先 1 吧，如果不行再返工」**

### 7.1 D-2 改为：工作台**并入**对话，`/workbench` 退役

最终形态（唯一主界面）：

```
┌────────────┬──────────────────────────────────────────────────────────┐
│ 对话        │                                                          │
│ 待定区 ②    │                  有什么我能帮你的吗？                     │
│ 个人库      │                                                          │
│ 复习        │              [ 对话 ]  [ 工作 ]  ← 形态切换（已存在）       │
│ 我的        │                                                          │
│            │  ┌────────────────────────────────────────────────────┐  │
│            │  │ 发消息，或粘贴截图 / 拖入图片 / 按住空格说话…          │  │
│            │  │  ＋   [选择图片] [手机拍照] [贴题]        ⏎ 发送      │  │
│            │  └────────────────────────────────────────────────────┘  │
└────────────┴──────────────────────────────────────────────────────────┘
```

**要做的事**：

1. **侧栏去掉「工作台」**：`web/src/layouts/AppSidebar.vue:30-34` 五项 → 四项（对话 `/`、待定区、个人库、复习、我的＝仍五项，只是把「工作台」换成「对话」并放第一）；新增文案键 `COPY.nav.chat`。
2. **登录落地页**：`web/src/views/LoginView.vue:57` 非管理员由 `/workbench` 改为 `/`。
3. **`/workbench` 退役**：路由 `web/src/router/index.ts:43-45` 改为 `redirect: '/'`（保留路径避免旧书签 404）；`web/src/views/WorkbenchView.vue` 删除。
4. **把工作台的能力搬进对话的 composer**（`web/src/views/HomeView.vue`）：
   - 附件三个动作：`选择图片`（`<input type=file>`，复用现 `UploadPanel` 里的读取逻辑）、`手机拍照`（`capture` 属性）、`贴题`（切到文字输入，等价现 `startText`）；
   - 保留现成能力：粘贴图片（`WorkbenchView.vue:78-89` 的 `onPaste` 监听）、拖入图片；
   - 上传/贴题成功后按 `pageId` 挂到本次提问：`POST /api/sessions/{id}/messages` 带 `pageId`（契约 v1.33 已支持双写），消息里用现成组件 `web/src/components/MessagePageCard.vue` 渲染题目卡；
   - 没有 `pageId` 时（纯聊天）不发任何页面请求。
5. **视觉按留白型**：`HomeView.vue` 保持「居中大标题 + 居中 composer + 下方最近会话」；工作台搬过来的三个动作以**次级按钮**样式挂在 composer 左下角，不要抢主按钮。

**判据（可点）**：

| # | 操作 | 期望 |
| --- | --- | --- |
| 1 | 普通账号登录 | 地址栏是 `/`，看到对话页（标题 + 输入框） |
| 2 | 侧栏 | 第一项是「对话」；**不存在「工作台」这一项** |
| 3 | 访问 `/workbench` | 自动跳 `/`，不 404 |
| 4 | 在 composer 粘贴一张题图 | 走 `POST /api/pages`（multipart），成功后对话里出现题目卡；`Network` 里 `page_id` 非空 |
| 5 | 点「贴题」输文字 | 同样出现题目卡；>`4000` 字时发送禁用并显示计数 |
| 6 | 纯文字闲聊（不贴题） | 只有 SSE 流，**不产生** `POST /api/pages` 请求 |
| 7 | 点题目卡里的题 | 进入 `/questions/{id}` 解答页，返回后对话仍在 |

### 7.2 D-5 作废（并入 7.1 第 4 条）

工作台既然退役，就不存在「工作台的文字输入不显眼」这条——文字输入就是对话 composer 本身。

### 7.3 D-3 的措辞更正

`web/src/layouts/AppLayout.vue:19` 的强制折叠只在 **1024–1439px** 生效；截图里右侧「上下文」栏还在，说明你的有效 CSS 宽度 ≥1440，此时按钮**在代码路径上是可用的**。无论是否可用，按所有者要求**直接删**：

- 删 `AppSidebar.vue:68-77` 整个 `.sidebar__toggle`（连 `Expand`/`Fold` 图标 import）；
- `AppLayout.vue:19` 的 `collapsed` 简化为 `computed(() => isMedium.value)`，`userCollapsed` / `toggleSidebar` / `storage.setSidebarCollapsed` 一并删（`storage.ts` 里的键保留，不删函数）；
- 删 `AppLayout.vue:79-82` 整栏 `aside.app-rail` 与相关样式、`COPY.shell.railTitle` 引用。

### 7.4 顺序与归属

| 序 | 编号 | 内容 | 归属 | 估时 |
| --- | --- | --- | --- | --- |
| 1 | D-4 | `SedimentService.java:90` `?`→`{0}` | 后端 | 0.1 |
| 2 | D-1 | 个人库删树、首屏即列表 | 前端 | 0.5 |
| 3 | D-3 | 删侧栏 toggle + 右侧上下文栏 | 前端 | 0.2 |
| 4 | D-2′ | 工作台并入对话 + `/workbench` 退役 + 侧栏改造 + 登录落地 | 前端 | 1.2 |
| 5 | — | 回执逐条贴证据（DOM 断言、请求次数、截图） | 两端 | — |
