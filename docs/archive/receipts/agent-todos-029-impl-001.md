# 前端回执 001：包 C 形态降级（B58）+ B89/B90 真链路 + 包 F 收口

> 依据 `docs/agent-todos-029.md`。本文件只记录本轮交付与证据，不改写既有文档。
> 上一轮（包 F 主体）见 `docs/refactor-consolidated-impl-004.md`。

## 0. 结论

| 条目 | 状态 | 证据 |
| --- | --- | --- |
| B58 收束页（**形态降级**，§2 选 1） | ✅ 交付 | `web/.tmp/ui-home.mjs` **10/10** |
| B89 词表自证（临时码三处可见 + 停用后消失） | ✅ 交付 | `web/.tmp/ui-027.mjs` **11/11** + 词表复核脚本 |
| B90 三项换真链路 | ✅ 交付 | `web/.tmp/ui-026-real.mjs` **16/16**（含 `Idempotency-Key`） |
| 包 F 收口补验（折叠 5 图标 / tab 历史语义 / 详情往返） | ✅ 交付 | `web/.tmp/ui-f-tail.mjs` **8/8** |
| B74「系统生成」徽标 | ⏸ **口径已对齐，无新增叫法** | 见 §5 |
| §0 回执两处更正（行号 / B-03） | ✅ 已按你的更正写进本文件 | 见 §0.1、§6 |

### 0.1 关于 B-03（按 `agent-todos-029.md` §0 更正）

我上一轮在清单里写过「契约 `api-spec.md:1168` 的 `skip` 是笔误」——**这句是我读错行**。复核后：v1.28 起契约 `summary` 就是五键 `new/update/unchanged/conflict/error`（`api-spec.md:1215`、`:1236`），`skip` 只出现在 `rows[].action`（`:1238`）与 apply 结果的 `skipped`（`:1223`）；`:1168` 是 `GET /api/admin/public-questions` 的说明。**契约侧没有待更正项**，清单 §B 的 B-03 已改为「前端无待办」。

## 1. B58 收束页（形态降级）

### 1.1 改了什么

| 文件 | 改动 |
| --- | --- |
| `web/src/views/HomeView.vue` | 新建。上半 composer（`TEXT_LIMIT = 4000` 在 `:24`，贴题走 `upload.startText` 在 `:51`），下半「最近记录」（`listQuestions({ page: 1, size: 5, sort: 'createdAt_desc' })` 在 `:82`，空态文案在 `:163`） |
| `web/src/router/index.ts:37-41` | `/` 去掉 `redirect: '/workbench'`，挂 `path: ''`、`name: 'home'`、`meta.title = COPY.titles.home` |
| `web/src/utils/copy.ts` | 新增顶层 `home` 段（13 键，含 `title: '今天要拆的题'`、`textLabel: '题目文字'`、`recentEmpty` 等）与 `titles.home` |

复用而非重写：图片/拖拽/粘贴/拍照直接用现有 `UploadPanel` 组件，文字走 `useUploadStore().startText`——与工作台是同一条链路，所以贴题成功后进 `/workbench` 立刻能看到拆题结果。

### 1.2 三条禁令自查（`agent-todos-029.md` §2）

| 禁令 | 自查结果 |
| --- | --- |
| 不建会话 | `HomeView.vue` 不 import 任何 `sessions` 模块；全文件无 `sessionId`；建页只用 `POST /api/pages`（`source=PASTE`），未发明 `CHAT` 之类新 source |
| 不做假交互 | 无打字机、无假流式、无「正在思考」、无模拟气泡；提交中只有按钮 `loading` |
| 不叫对话 | `copy.ts` 的 `home` 段与 `titles.home` 里没有「对话 / 聊天 / AI 助手 / 小 Glean」；`npm run check:copy` 通过（该脚本同时查禁词） |

### 1.3 验收（`web/.tmp/ui-home.mjs`，10/10）

| # | 断言 | 结果 |
| --- | --- | --- |
| 1 | 未登录访问 `/` → `/login?redirect=/` | PASS |
| 2 | 登录态空账号 → 「最近记录 / 还没有记录，先拆一道题试试。」 | PASS |
| 3 | 有记录 → 渲染 2 条 | PASS |
| 4 | 记录行带学科 label（数学 / 计算机网络） | PASS |
| 5 | 点记录 → `/questions/101` | PASS |
| 6 | 贴题 → `/workbench` | PASS |
| 7 | 请求体是 `text` 建页（含 `PASTE` 与正文） | PASS |
| 8 | 工作台三入口仍在（选择图片 / 手机拍照 / 贴题） | PASS |
| 9 | 工作台仍展示拆题结果 | PASS |
| 10 | 无 pageerror | PASS |

截图：`web/.tmp/shots/home-empty.png`、`home-recent.png`、`home-to-workbench.png`。

**过程中修掉的两个自身瑕疵**（不是产品问题，但会影响观感）：① 输入框标签原本复用工作台的「补充说明」，改为新键 `home.textLabel: '题目文字'`；② 输入框下方原本又渲染一行 `/ 4000 字`，与 `el-input` 自带计数重复，改为只在出错/超长时显示文字。

## 2. B89 词表自证

前置：库里 `subject` 表插入临时行（`code` 需匹配 `^[A-Z][A-Z0-9_]{0,31}$`）：

```sql
insert into subject (code, label, origin, status, sort_order)
values ('TESTSUB', '测试学科', 'ADMIN', 'ACTIVE', 99)
on conflict (code) do update set status = 'ACTIVE', label = '测试学科';
```

`web/.tmp/ui-027.mjs`（词表走真接口，只桩 `/api/sediments/pending`）**11/11**：

| # | 断言 | 结果 |
| --- | --- | --- |
| 1 | 进入工作台只请求 1 次词表 | PASS（`calls=1`） |
| 2 | 建页下拉出现「测试学科」 | PASS（`数学 计算机网络 测试学科`） |
| 3 | 点「刷新学科」会重新拉词表 | PASS（`calls=2`） |
| 4 | 待定区徽标显示词表 label | PASS（`badge=测试学科`） |
| 5 | 词表未命中的 code 不显示徽标 | PASS（`tags=0`） |
| 6 | 未命中时不裸出内部 code | PASS |
| 7 | 个人库学科切换出现「测试学科」 | PASS |
| 8 | 改学科下拉出现「测试学科」 | PASS |
| 9 | 详情页学科标签来自词表 | PASS |
| 10 | `PATCH /questions/{id}/subject` 落库为 `TESTSUB` | PASS |
| 11 | 无 pageerror | PASS |

**首跑是 10/11**：第 5 条用 `.pending-item .el-tag` 计数，把「置信度」徽标也算进去了（同页 `PendingView.vue:139` 也是 `el-tag`），未知 code 那一项因此只剩 1 个置信度 tag。产品行为本来是对的（学科徽标确实没渲染）。改法：给学科徽标补类名 `pending-item__subject`（`web/src/views/PendingView.vue:138`），脚本改数这个类 → 11/11。

### 2.1 停用与清理（已执行）

```sql
update subject set status = 'DISABLED' where code = 'TESTSUB';
```

复核（真后端、新注册账号）：`GET /api/meta/subjects` → `[{MATH 数学 40}, {NETWORK 计算机网络 0}]`，**TESTSUB 不在结果里**。脚本：`web/.tmp/check-subjects.mjs`。

## 3. B90 真链路（`web/.tmp/ui-026-real.mjs`，16/16）

不是拦截，全部打真后端（`http://localhost:8080`），账号当场注册（本轮 `userId=397`）。

| # | 断言 | 结果 / 证据 |
| --- | --- | --- |
| 1 | 注册账号 | PASS `userId=397` |
| 2 | 输入框钳制在 4000 字 | PASS `len=4000` |
| 3 | `POST /api/pages` 真后端 201 | PASS |
| 4 | **建页请求带 `Idempotency-Key`** | PASS `keys=1 first=6d2bafa7` |
| 5 | 纯文本页不请求原图 | PASS |
| 6 | 题目列表渲染 | PASS `rows=1` |
| 7 | 八格统计卡 | PASS `cards=8` |
| 8 | `/api/me/stats` 只调 1 次 | PASS `calls=1` |
| 9 | 数值来自真 `/me/stats` | PASS（题目 1 / 已解 0 / … / 连续天数 0） |
| 10 | `/api/me/stats` 200 | PASS |
| 11 | `GET /api/meta/subjects` 200 | PASS |
| 12 | 下拉来自真词表（含「计算机网络」） | PASS |
| 13 | `PATCH /questions/{id}/subject` 200 | PASS `calls=1` |
| 14 | 原地生效（不刷新） | PASS `数学 -> 计算机网络` |
| 15 | 刷新后仍保留 | PASS |
| 16 | 无 pageerror | PASS |

**从 13/15 修到 16/16 的三处**（都是脚本口径，产品没坏）：

1. `六组统计卡` → B72 已改成 **8 格**，断言改 `cards === 8`。
2. `me/stats 只调 1 次` 首跑 `calls=0`：`.stat-card` 先渲染占位、统计响应稍后才到，断言抢跑了。改为等 1500ms 再数。
3. 补上「建页必须带 `Idempotency-Key`」这条（`agent-todos-029.md` §1 点名的），用 `page.on('request')` 抓头部。

## 4. 包 F 收口补验（`web/.tmp/ui-f-tail.mjs`，8/8）

| # | 断言 | 结果 |
| --- | --- | --- |
| 1 | 展开态 5 个导航项 | PASS `links=5` |
| 2 | 折叠态仍有 5 个图标 | PASS `icons=5 links=5` |
| 3 | 折叠态文字标签隐藏（`sr-only` 保留可访问名） | PASS `labels=0` |
| 4 | 切页签不新增历史条目 | PASS `history.length` 3→3 |
| 5 | 切页签后 URL 带 `tab=cards` | PASS |
| 6 | replaceState 语义下后退离开 `/me` | PASS（落到 `/workbench`） |
| 7 | 从卡片详情返回仍在卡片页签 | PASS `/me?tab=cards` |
| 8 | 无 pageerror | PASS |

### 4.1 ⚠️ 需要你裁决：B-09

`agent-todos-029.md` §1 的 B72 判据里有两条**互斥**要求：

- ②「切 tab URL 跟着变，且**用 replaceState 不新增历史条目**」
- ③「浏览器**后退能回到上一个 tab**」

`replaceState` 不产生历史条目，所以后退一定离开 `/me`（实测 `history.length` 完全相同，后退落到 `/workbench`）。二者只能选一个：

| 选项 | 行为 | 代价 |
| --- | --- | --- |
| **A（当前实现）** | `router.replace`，URL 反映页签，后退直接离开 `/me` | 满足 ②，不满足 ③ |
| B | `router.push`，后退能回上一个页签 | 满足 ③，但每切一次页签多一条历史，长按后退会很啰嗦 |

我按 ② 实现了 A（因为「不新增历史条目」写得更具体，且和 `/cards` → `/me?tab=cards` 的重定向配合更顺）。清单 §B 新增 **B-09** 记录这条待裁决，你确认后我改。

## 5. B74「系统生成」徽标：口径对齐，不做

现有三态徽标已经在：`MANUAL`=手动创建、`SEDIMENT`=来自沉淀、`SUGGEST`=采纳建议。按你 §1 的指示「若『系统生成』指 `SUGGEST` 就是『采纳建议』，不许新增第二套叫法」——**它就是 `SUGGEST`**，所以不新增「系统生成」标签。数据侧也确认过：契约 `api-spec.md:327`、`:509` 的 `cardOrigin` 只有三值，后端 `CardService.resolveOrigin` 只写三值，没有自动建卡的来源。此事到此收口。

## 6. 三闸门与包体

| 闸门 | 结果 |
| --- | --- |
| `npm run typecheck` | exit 0 |
| `npm run check:copy` | 文案检查通过：无裸中文、无禁词 |
| `npm run build` | ✓ built in 7.74s；`index-Bq3cOekv.js` 1,108.93 kB / gzip 367.97 kB；`HomeView-DS25lArO.js` 3.81 kB / gzip 1.73 kB（独立 chunk，未进主入口） |

## 7. 行号实测（按要求用**改后**行号）

| 位置 | 行号 | 内容 |
| --- | --- | --- |
| `web/src/views/ProfileView.vue:23` | 23 | `type TabName = 'stats' \| 'cards'` |
| `web/src/views/ProfileView.vue:24` | 24 | `tab` 初值来自 `route.query.tab === 'cards'` |
| `web/src/views/ProfileView.vue:26-31` | 26–31 | `watch(tab)` → `router.replace({ query: { tab } })` |
| `web/src/views/ProfileView.vue:45` | 45 | `createdAtText`（本地时区 + 未知兜底） |
| `web/src/views/ProfileView.vue:148` | 148 | 账号区标题 `profile-card__title` |
| `web/src/views/ProfileView.vue:164` | 164 | 注册时间行 `profile-row__created` |
| `web/src/views/ProfileView.vue:189-192` | 189–192 | 8 格统计卡 `stat-card` 结构 |
| `web/src/router/index.ts:37-41` | 37–41 | `/` → `HomeView`（`name: 'home'`） |
| `web/src/router/index.ts:85` | 85 | `/cards` → `/me?tab=cards` 重定向 |
| `web/src/views/HomeView.vue:24` | 24 | `TEXT_LIMIT = 4000` |
| `web/src/views/HomeView.vue:51` | 51 | `upload.startText(...)` |
| `web/src/views/HomeView.vue:82` | 82 | 最近记录 `listQuestions({ page: 1, size: 5, sort: 'createdAt_desc' })` |
| `web/src/views/HomeView.vue:163` | 163 | 最近记录空态 |
| `web/src/views/PendingView.vue:138` | 138 | 学科徽标（新增 `pending-item__subject` 类） |

上一轮 `agent-todos-028-impl-001.md` §2.2 里写的 `ProfileView.vue:100-105` / `:112-115` 是改前估算，**以本节为准**。

## 8. 复跑命令

```powershell
cd D:\javaspace\Agent\Glean\web
$env:TEMP='D:\javaspace\Agent\Glean\web\.tmp-browser'; $env:TMP=$env:TEMP

node .tmp\ui-home.mjs        # B58 收束页 10/10
node .tmp\ui-027.mjs         # B89 词表自证 11/11（需 TESTSUB 为 ACTIVE）
node .tmp\ui-026-real.mjs    # B90 真链路 16/16（需后端 8080 + 新账号）
node .tmp\ui-f-tail.mjs      # 包 F 收口 8/8
node .tmp\check-subjects.mjs # 词表复核（停用后不应出现 TESTSUB）
```
