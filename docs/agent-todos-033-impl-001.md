# 前端回执 001：033 · D-1 / D-2′ / D-3

> 对应 `docs/agent-todos-033.md`（v1.1）§2 D-1、§7 D-2′、§7 D-3（D-5 已并入 D-2′，本回执不含）。D-4 是后端缺陷，归属见 §6。

## 1. 一句话结论

| 项 | 结论 |
| --- | --- |
| D-1 个人库去树 | 已改：`/library` 首屏就是沉淀列表，知识点降级为筛选器 + 「查看该知识点」链接 |
| D-2′ 对话成主入口 | 已改：侧栏五项、首项「对话」；登录落 `/`；`/workbench` → `/`；图片/拍照/贴题都搬进 composer |
| D-3 两个死控件 | 已删：`.sidebar__toggle` 与 `aside.app-rail` 都不在 DOM，`--glean-rail-w` 栅格列一并移除 |
| 验收 | 拦截式 **29/29**，真后端粘图补验 1 次（`POST /api/pages` → `pageId=810`） |

## 2. 改了什么

### 2.1 `web/src/views/LibraryView.vue`（D-1，只动这一个文件）

删掉：`type LibraryViewName`、`rawView`、`view`、`setView()`、`tree`/`LibraryTree`/`LibraryNode`/`nodes`/`unmountedCount`/`hasNodes`/`padded`/`treeProps`/`isStrange`/`load()`、`getLibraryTree` import、`BREAKPOINTS`/`useMediaQuery`/`isNarrow`/`openKnowledgePoint()`、整块 `<el-tree>` 模板、`el-radio-group` 视图切换、窄屏 `el-select` 降级分支。

留下/新增：

- 主体 = 筛选条（状态 / 知识点 / 清空筛选）+ `<SedimentListPanel>`（`mine` 页签内）。
- 知识点筛选下拉的数据仍来自 `useLibraryTree()` 的 `index.items`（与 B96 的掌握度映射共用同一份缓存，树只拉一次）。
- 选中知识点后，下拉右侧出现「查看该知识点」链接（`COPY.library.openKp`，类名 `.library-kp-link`）→ `/library/{id}`，返回后筛选条件仍在（URL 里有 `kp`）。
- 刷新按钮改绑 `refreshLibrary()`：`Promise.all([panel.value?.reload(), loadAllKnowledgePoints()])`，`loading` 改名 `refreshing`。
- 公共库页签加 `lazy`——不加的话 admin 首屏 DOM 里也挂着 `public-tree`，`.el-tree` 计数会是 1，D-1 判据过不去。**公共库的树按 033 要求保留。**

### 2.2 对话成主入口（D-2′）

| 文件 | 改动 |
| --- | --- |
| `web/src/layouts/AppSidebar.vue` | 导航首项换成 `{ name: 'chat', path: '/', label: COPY.nav.chat, icon: ChatDotRound }`；删掉底部 `.sidebar__toggle` 整块（含 `defineEmits` 与 `emit('toggle')`） |
| `web/src/layouts/AppLayout.vue` | `collapsed = computed(() => isMedium.value)`（删 `userCollapsed`/`toggleSidebar`/`closeDrawer`）；删 `aside.app-rail`、`.app-rail*` 样式、`--glean-rail-w` 栅格列（桌面与 1024–1439 断点都变两列） |
| `web/src/router/index.ts` | `{ path: 'workbench', redirect: '/' }`；管理台守卫回退也改 `/` |
| `web/src/views/LoginView.vue` | 普通用户落地 `/`（管理员仍 `/admin/dashboard`） |
| `web/src/views/HomeView.vue` | 整页重写成「留白型」：居中标题 + 居中 composer + 下方「之前的对话」；删 `WorkbenchView.vue` |
| `web/src/utils/copy.ts` | `nav.chat: '对话'`、`home.attachImage/attachCamera/attachText/attachUploading/attachReady/attachFailed/attachTextTitle/attachTextHint/attachTextPlaceholder/attachSubmit`、`library.openKp` |

composer 现在自带三种投喂方式（工作台的能力，不是新后端能力）：

- **选择图片** → `upload.start(file, 'UPLOAD')`
- **手机拍照** → `upload.start(file, 'CAPTURE')`（`<input capture="environment">`）
- **贴题** → 弹窗 `upload.startText(text)`，4000 字上限
- 另外还接了 **Ctrl+V 粘图**（`window` 的 `paste` 监听，`item.kind === 'file' && type.startsWith('image/')`）与 **拖入**（composer 卡片上的 `drop`/`dragover`）

任一方式成功都会把 `upload.page.pageId` 写进 `attachedPageId`，composer 上方显示「这页会挂在这条消息上 #id」，发送时带 `pageId`；发完自动摘页。**纯聊天不带 `pageId`，全程 0 次 `POST /api/pages`。**

### 2.3 一处超出字面要求、但为满足判据 7 必须做的改动

判据 ⑦ 要求「点卡里的题 → `/questions/{id}`，返回后对话仍在」。原来 `HomeView` 在 `onMounted` 里「自动打开最近一条会话」，返回/刷新都会重新挂载，会话被清空 → 判据过不去。

改法：把会话 id 写进 URL（`?session=123`），`router.replace` 只动这一个键。

- `syncSessionQuery(id | null)`：`openSession()` 开头、`createSession` 成功后、`startNewSession()` 清空时各调一次。
- `onMounted` 读 `route.query.session`，有值就 `await openSession(fromQuery)`。
- 顺带修掉「刷新华页丢对话」这个老问题；同时不再自动打开最近会话，首屏才是真正的留白。

## 3. 验收（拦截式 29/29）

脚本 `web/.tmp/ui-033.mjs`：只桩 `pathname.startsWith('/api/')`（不拦 vite 的 `/src/api/*.ts`），桩了 login / me / meta-subjects / me-stats / sessions（GET·POST）/ sessions/{id}/messages（GET·POST）/ pages（POST 每次返回新 pageId，从 77 起）/ questions（按 pageId 返两题）/ library-tree / sediments；`POST messages` 用 `text/event-stream` 回 `meta → delta → done` 三帧。

| 判据 | 断言 | 结果 |
| --- | --- | --- |
| ① | 登录落 `/`；`.home__title` 与 `.home__composer` 都在 | PASS ×3 |
| ② | 侧栏首项文字是「对话」；全页不含「工作台」 | PASS ×2 |
| D-3 | `.sidebar__toggle` 计数 0；`.app-rail` 计数 0 | PASS ×2 |
| ③ | 访问 `/workbench` 落到 `http://localhost:5173/` | PASS |
| ⑥ | 纯聊天 `POST /api/pages` = **0**；发 1 次消息；请求体 `{"content":"…"}` 无 `pageId`；助手气泡渲染出「思路 / 步骤」 | PASS ×4 |
| ④ | 粘图触发 1 次 `POST /api/pages`；`.home__attach` 出现且带 `#77`；发消息体 `{"content":"…","pageId":77}`；`.page-card` 出现且列出 `#1`/`#2` | PASS ×6 |
| ⑤ | 贴题触发 1 次建页并显示挂页提示；输入被 `maxlength` 钳到 `len=4000`；计数器显示 `/ 4000 字` | PASS ×4 |
| ⑦ | 点卡进 `/questions/501`；返回后对话仍在 | PASS ×2 |
| D-1 | `/library` 的 `.el-tree` = 0；无 `.library-view__switch`；`.library-filters` = 1；知识点下拉 6 个选项 | PASS ×4 |
| — | 无 pageerror | PASS |

截图：`web/.tmp/shots/w033-home.png`（留白型首页）、`w033-library.png`（首屏即沉淀列表）。

### 3.1 修断言时踩到的三个坑（都不是产品缺陷）

1. **助手气泡空白**：桩里消息字段写成 `content`，真实字段是 `SessionMessage.contentMd`（`web/src/api/types.ts`）——done 之后会回拉 `GET /messages`，字段名不对就渲染不出内容。
2. **「>4000 字禁用提交」不成立**：`el-input` 的 `maxlength` 会把输入直接钳到 4000，用户根本造不出超长输入。断言改成「输入被钳到 4000」+「计数器显示 4000」。要测真禁用，得把 `maxlength` 去掉——那是改产品，不做。
3. **粘贴要用真图**：前端粘图会先走 canvas 压缩（`upload.start` → `prepareImage`），随手编 8 字节假 PNG 在解码阶段就失败，`POST /api/pages` 压根不发。换成真实 1×1 PNG 的 base64 后正常。

### 3.2 真后端补验

`web/.tmp/ui-033-real-attach.mjs`：登录 `admin_demo` → 首页粘真实 PNG → `.home__attach` 出现 `#810` → `GET /api/questions?pageId=810` 返回 `total=3`（三道真题，题面分别是三角、数列、极限）。截图 `web/.tmp/shots/w033-attach-real.png`。

## 4. 三闸门

| 闸门 | 结果 |
| --- | --- |
| `npm run typecheck` | exit 0 |
| `npm run check:copy` | 文案检查通过：无裸中文、无禁词 |
| `npm run build` | ✓ 6.97s；`dist/assets/index-6VWmCMCg.js` **1,110.17 kB / gzip 368.56 kB**；`index-BfFNc1MA.css` 397.29 kB / gzip 58.40 kB；`HomeView-CUsCwXDU.js` 16.75 kB / gzip 5.94 kB；`HomeView-D9XFpEI4.css` 4.92 kB / gzip 1.17 kB |

主包比上一轮（1,110.17 kB）持平：工作台的代码搬进 `HomeView`，但 `WorkbenchView` 那个 chunk 没了，总量没涨。

## 5. DOM 断言与请求次数（直接回答派单要求）

- `/library`：`document.querySelectorAll('.el-tree').length === 0`（admin 账号实测也是 0，因为公共库页签改成 lazy 了）。
- `.sidebar__toggle` 与 `.app-rail`：两侧都 0。
- 纯聊天：`POST /api/pages` 计数 0，`POST /api/sessions/{id}/messages` 1 次。
- 粘图/贴题：`POST /api/pages` 各 1 次，随后消息体带 `pageId`。

## 6. D-4（后端，不归前端）

`GET /api/sediments?knowledgePointId=20` 稳定 500（`X-Trace-Id: c62ae02faa58483f8ba3b2a34d96cb69`），根因在 `SedimentService.java:90` 的 `?`→`{0}`。前端现在的行为是弹 `GLEAN-9002`（错误提示），**不会**白屏或假成功；等后端修完，「查看该知识点/知识点筛选」这两条路自然通。因为这条 500，D-1 判据里「选中知识点后列表刷新」只能用桩数据验证。

## 7. 复跑

```powershell
cd D:\javaspace\Agent\Glean\web
$env:TEMP='D:\javaspace\Agent\Glean\web\.tmp-browser'; $env:TMP=$env:TEMP
node .tmp\ui-033.mjs            # 29/29
node .tmp\ui-033-real-attach.mjs # 真后端：粘图 → #pageId + 3 道题
```
