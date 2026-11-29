# 待办 034 · 033 交付验收结论 + 两个实测缺陷（A131 / A132）

> 本文件记录 `docs/agent-todos-033.md` v1.1（D-1 / D-2′ / D-3 / D-4）的验收结果，以及验收过程中**我自己实测出来**的两个缺陷。
> 契约已同步升 **v1.36**（两处补齐，见 §3）；环境已由我起好（见 §4），所有者可直接点。

## 0. 结论表

| 项 | 归属 | 结论 | 我的取证 |
| --- | --- | --- | --- |
| D-1 个人库去树 | 前端 | ✅ 成立 | 我自跑 `node .tmp/ui-033.mjs` → 29/29；`/library` 首屏 `document.querySelectorAll('.el-tree').length === 0`（admin 亦然，公共库页签 `lazy`）；`LibraryView.vue` 只剩 `mine` 页签用 `SedimentListPanel`，`el-tree` 仅存于 `v-if="isAdmin"` 的公共库页签（`:239 :254`） |
| D-2′ 对话成主入口 | 前端 | ✅ 成立 | 侧栏首项 `{ name: 'chat', path: '/', label: COPY.nav.chat, icon: ChatDotRound }`；`AppSidebar.vue` 的 `Grid`/`Expand`/`Fold` import 与 `.sidebar__toggle` 整块已删；`router/index.ts` `workbench` → `redirect: '/'`；`LoginView.vue` 普通用户落 `/`；`WorkbenchView.vue` 已删除（`git status` 显示 `D`） |
| D-3 两个死控件 | 前端 | ✅ 成立 | `AppLayout.vue` 内 `userCollapsed`/`toggleSidebar`/`closeDrawer` 全删，`collapsed = computed(() => isMedium.value)`；`aside.app-rail`、`.app-rail*` 样式、栅格第三列 `var(--glean-rail-w)` 全部移除；探针断言 `.sidebar__toggle` / `.app-rail` 均 0 |
| D-4 `SedimentService` 占位符 | 后端 | ✅ 成立（**已修**） | `SedimentService.java:90` 改为 `w.apply("knowledge_point_ids @> {0}::jsonb", ...)`；活体 `GET /api/sediments?knowledgePointId=20`（uid 240）→ **200**，`total=14`，与库内 `select count(*) ... @> '[20]'::jsonb` = 14 **逐数相等**；修复前同一请求 500（`X-Trace-Id: c62ae02faa58483f8ba3b2a34d96cb69`） |
| 后端回归 | 后端 | ✅ | 我自跑 `mvnw -B test` → `Tests run: 79, Failures: 0, Errors: 0, Skipped: 12` + BUILD SUCCESS（日志 `demo/.tmp/test-20261129-191212.log`） |
| 前端三闸门 | 前端 | ✅ | `typecheck` exit 0、`check:copy`「无裸中文、无禁词」、`build` exit 0；`index-6VWmCMCg.js` 1,110.17 kB / gzip **368.56 kB**，`AdminDashboardView` 561.90 / gzip 192.62（日志 `web/.tmp/gates-20261129-191220.log`） |
| 真实识图链路 | 后端 | ✅ | 我用 `demo/scripts/fixtures/img_1.png` 打真后端（`local` 档 + 百炼 Key）→ `pageId=813 status=parsed questionCount=5`，5 题 `splitConfidence` 0.93–0.96、`subject=MATH`、`bbox` 齐全 |
| 纯文本提问 | 后端 | ❌ **见 A131** | CHAT 会话里问「求极限 lim_{x→0} sin(3x)/x」→ 收到 `event:need_clarify {"question":"你问的是哪一步？","options":[第1步/第2步/第3步]}`，**没有答案**；同一会话问「你好，你能帮我做什么？」则正常 `delta×26` |
| `split_bbox` 越界 | 后端 | ⚠️ **见 A132** | 上面那次识图的第 5 题 `bbox={x:0.03,y:1.08,w:0.92,h:0.22}` → `y+h=1.30 > 1`；库内 506 条 bbox 中 **6 条** `y+h>1`、0 条 `x+w>1` |

## 1. A131（**必修**）：CHAT 会话把完整提问当「指代不明」，回 `need_clarify` 不给答案

- **现象**：`POST /api/sessions/{id}/messages`，`intent` 报的是 `CHAT`，事件流却是 `meta → status×2 → need_clarify → done`，`question` 是「你问的是哪一步？」，`options` 是模型现编的第 1/2/3 步。
- **根因（三层）**：
  1. `demo/src/main/java/com/glean/service/FollowupService.java:103` `String intent = session.getQuestionId() == null ? "CHAT" : "FOLLOWUP";` —— 只用于报事件，**执行路径不变**：`:121` 无条件走 `orchestrator.stream(...)`，而 `FollowupOrchestrator.java:58 buildPrompt(...)` 用的永远是 `promptRepository.followupPrompt()`。
  2. `demo/src/main/resources/prompts/followup.md` 的角色是「学生正指着解析里的某一步提问，你只解释那一步」，并规定「无法确定问的是哪一步（anchors 为空且追问只写『这一步/这里/这个』）时只输出 `{"clarify":true,...}`」。CHAT 会话 `questionMd`/`solutionMd` 都是 `null`（`FollowupService.java:112-118`），模型拿到空题面 + 一条完整题面提问，判定「指代不明」→ 回 clarify。
  3. 于是主入口（对话页）**打字问一道题永远得不到答案**，只有一个反问 —— 而 D-2′ 刚把打字提问变成唯一入口。这是我判断「这项必须在本轮修掉」的理由。
- **修法（后端，约 0.4 人日）**：
  - 新增 `demo/src/main/resources/prompts/chat.md`：角色＝「学生向你提问（可能带题面，也可能只是闲聊）。直接给答案与必要推导，不超过 500 字；**永不输出 `clarify` JSON**」；
  - `PromptRepository` 加 `chatPrompt()`；`FollowupService` 在 `session.getQuestionId() == null` 时走 chat 提示词分支（`FollowupOrchestrator` 增一个 `streamChat(...)` 或给 `stream(...)` 加 `boolean chatMode`）；
  - `clarify` 判定在 chat 分支直接短路（`outcome.clarify()` 恒 false）。
- **判据（四条，缺一不可）**：
  1. CHAT 会话问「求极限 lim_{x→0} sin(3x)/x」→ 事件序列里 **没有 `need_clarify`**，且有 ≥5 个 `delta`，末帧含 `done {jobId:null}`；
  2. CHAT 会话问「你好」→ 仍正常 `delta`（回归）；
  3. FOLLOWUP 会话（有 `questionId`）问「这一步为什么能这样代换」→ 行为不变（该走 clarify 的仍走）；
  4. 回执贴出上面三条的**真实事件计数**（`event:` 分组统计），不许只写「已修复」。

## 2. A132（**必修，一行 clamp**）：`split_bbox` 会越界

- **现象**：真实识图返回的第 5 题 `bbox` 为 `{y:1.08,h:0.22}`，`y+h=1.30`。契约 §3.6 定义是「0~1 比例」，前端拿它做框选初始区域会出现超出图片的框。
- **修法**：`demo/src/main/java/com/glean/service/SplitOrchestrator.java`（或写 bbox 的地方）在落库前 `clamp`：`x/y` 截到 `[0,1]`、`w/h` 截到 `[0, 1-x]` / `[0, 1-y]`；越界时打一条 WARN 带 pageId/orderIndex 便于观察模型质量。
- **判据**：① 修后重新识图同一张 `img_1.png`，`select count(*) from question where (split_bbox->>'y')::float + (split_bbox->>'h')::float > 1.0` 不再新增；② 给一条 `y=1.08` 的入库单测，断言落库值 `y+h <= 1`。

## 3. 我改的契约（v1.36）

| 位置 | 改动 |
| --- | --- |
| 版本行 | v1.35 → **v1.36**（2026-11-29） |
| §5.3 说明 | 新增「**`intent=CHAT` 不得发 `need_clarify`（v1.36）**」：CHAT 是没有题面的独立提问，「你问的是哪一步」在这条路径上没有意义，实现必须给 `delta` 答案；前端收到 CHAT 的 `need_clarify` 按实现缺陷记入问题清单 |
| §3.6 `split_bbox` 行 | 补「**必须已被裁剪到 `0~1`**（v1.36）」：越界值须 clamp，前端不得收到越界坐标 |
| §10 changelog | 追加 v1.36 行（含两个缺陷的实测证据与「本版不含任何字段/枚举/错误码新增」） |
| 两份手册 `:3` | `docs/backend-guide.md` → `**api-spec v1.36（2026-11-29）**`；`docs/frontend-guide.md` → `**api-spec v1.36**（2026-11-29）` |

## 4. 环境现状（我已起好，所有者可直接点）

| 项 | 值 |
| --- | --- |
| 后端 | `http://localhost:8080`，pid **5124**，`local` 档（**真模型，不是假上游**），健康 `{"groups":["liveness","readiness"],"status":"UP"}`，日志 `demo/.tmp/app-run-20261129-191320.log` |
| 前端 | `http://localhost:5173`（**必须用 `localhost`**，vite 只监听 `[::1]`），pid 9008，dev 直编 `web/src/**`，已是最新代码 |
| 数据库 | `localhost:15432`，容器 `demo-db`，`flyway max(version)=17` |
| 管理员 | `admin_demo / admin12345`（uid 312，`role=ADMIN`） |
| 普通用户 | `demo_accept / glean1234`（uid 240，31 条沉淀、21 条已挂知识点，适合点个人库；`b30128889 / glean1234` 是另一份） |

## 5. 下一步

1. 后端先做 **A131**（0.4 人日，阻断主入口）→ 再做 **A132**（0.1 人日）。
2. 做完把三条 CHAT 判据的真实事件计数贴在回执里。
3. 我这边不再动代码；收到回执后我会复跑一次 `ui-033.mjs` + 三条 CHAT 探针，再更新 `docs/progress-001.md`。
