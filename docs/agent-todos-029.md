# 待办 029 — 包 F 收口判据 + 包 C 定稿「选 1（形态降级）」+ B58 仍挂契约

> 版本：**v1.0**（2026-11-29）
> 针对：`docs/agent-todos-028-impl-001.md`（159 行）、`docs/agent-todos-028-impl-002.md`（54 行）
> 回答前端在回执里那两个问题：**包 C 走 1 还是 2 → 选 1**；包 F 还差什么 → §1。
> 依赖契约：**api-spec v1.31**（本轮不改契约；真版会话语义留给 v1.32，见 §3）

---

## 0. 回执核实（我逐条核到代码行 + 自跑三闸门）

| 项 | 回执自述 | 我的核实 | 结论 |
|---|---|---|---|
| B91 注册时间 + 管理员徽标 | 完成 | `web/src/utils/datetime.ts` 存在；`ProfileView.vue:45` `createdAtText`、`:46` `isAdmin`、`:149-150` `el-tag roleBadgeAdmin`、`:163-164` 注册时间行；文案 `copy.ts:472 cardsHint` / `:484 createdAtLabel` / `:485 createdAtUnknown` / `:486 roleBadgeAdmin` | ✅ |
| B88 待定区走词表 | 完成 | `useSubjects.ts:61 labelOrNull`、`PendingView.vue:78 return labelOrNull(item.subject)` | ✅（且 `labelOrNull` 比 `labelOf` 更对，理由见下） |
| B-08 题号从 1 | 完成 | `PageResultPanel.vue:371`、`SolveView.vue:336` 各自 `orderIndex + 1`；其余 `orderIndex` 命中都是排序比较 | ✅ |
| 三闸门 | typecheck / check:copy / build 367.7x kB | 我自跑：typecheck exit 0、check:copy「无裸中文、无禁词」、build ✓ 8.40s、`index-qXb8UaV9.js` 1,107.82 kB / **gzip 367.59 kB** | ✅ |

**两处回执不准，请改：**

1. **impl-001 §2.2 的行号是改前估算**：写 `ProfileView.vue:100-105`（标题+徽标）与 `:112-115`（注册时间行），实测是 `:149-150` 与 `:163-164`。回执里的行号必须是**改后实测**行号——这是我核你交付的唯一抓手，写偏了我就要多花一轮去找。
2. **清单 §B 的 B-03 结论写错了**：「契约 `api-spec.md:1168` 的 `skip` 仍是笔误，待契约侧更正」——**不成立**。v1.28 起契约 `summary` 就是五键含 `unchanged`（`api-spec.md:1215` 示例、`:1236` 语义块），`:1168` 是 `GET /api/admin/public-questions` 的响应说明；`skip` 只以两种身份存在：`rows[].action='skip'`（`:1238`）和 apply 响应的 `skipped` 计数（`:1223`）。**契约侧没有待更正的东西**，请把清单里那句删掉，别留悬空任务。

**关于 `labelOrNull` vs `labelOf`**：你选 `labelOrNull` 是对的——`labelOf` 里 `MATH→数学 / NETWORK→网络` 的兜底是**第二套真相**，词表挂了它会替你撒谎；`labelOrNull` 未命中就不渲染，等于「不知道就不说」（口径 62）。唯一保留 `MATH` 字面量的地方允许是 `defaultSubject`（`useSubjects.ts:49-50`：词表空时没法提交，必须有兜底），这一处别再扩散。

---

## 1. 包 F 还差什么（我看了当前工作树，四条里三条已动）

| 条 | 当前状态 | 收口判据 |
|---|---|---|
| **B73** 侧栏 6 → 5 + `/cards` 重定向 | 已改：`AppSidebar.vue:30-34` 只剩 workbench / pending / library / review / me；`router/index.ts:74-77` `/cards` → `/me?tab=cards` | ① 侧栏无「卡片」项且**不塌陷**（折叠态仍有 5 个图标）；② `/cards` 落到 `/me?tab=cards`；③ **`/cards/new` 与 `/cards/:cardId` 必须仍可直达**（新建/详情还要用，不许一并重定向成列表）；④ 旧书签 `/cards` 不 404 |
| **B72** 我的页加卡片 tab | 已改：`ProfileView.vue:23-36`（`tab` 与 `query.tab` 双向同步）、`CardListView.vue` 已删→`components/CardListPanel.vue` | ① 刷新 `/me?tab=cards` 停在卡片 tab；② 切 tab 时 URL 跟着变（`history.replaceState`，不要新增历史条目）；③ 浏览器后退能回到上一个 tab；④ 卡片 tab 里点卡片进详情、返回仍在卡片 tab |
| **B75** 统计失败统一显示「—」 | 未见（`createdAtUnknown: '—'` 只是注册时间用） | 「我的」页六组统计**任一失败**时，该卡数值位一律显示 `—`（不是提示条、不是 `0`、不是空白），且**不整页报错**；网络恢复后重新进页能刷新 |
| **B74** 卡片「系统生成」徽标 | **未动** | ⚠️ 先对齐口径：现在卡片上已有三态徽标「手动创建 / 来自沉淀 / 采纳建议」（`copy.ts:264-266`，`origin` 由服务端写入）。你说的「系统生成」如果指的是 `origin=SUGGEST`，**那就是「采纳建议」，不要新增第二套叫法**；如果指的是别的语义（比如「由沉淀自动生成」= `SEDIMENT`），说清楚再动手。**别做两套并存的标签。** |

---

## 2. 包 C：**选 1（形态降级）**，但按下面的边界做

**理由**（一句话）：真会话语义还没进契约，而「贴题 + 最近记录」这层壳在真版里**原样复用**（真版只是把「最近记录」换成消息流、把题卡塞进消息），先把入口立起来，等契约再换数据源——不算白做。但必须钉住边界，否则它会变成「假装有会话」，后面拆起来更贵。

### 2.1 三条禁令（违反任一条就是做错）

1. **不建会话**：不新增 `session` 记录、不发明 `page.source='CHAT'`/`'CONVERSATION'`、不在前端伪造 `sessionId`。
2. **不做假交互**：不做打字机 / 假流式 / 假「正在思考」，不模拟 AI 回复气泡。
3. **不叫对话**：文案里不出现「对话」「聊天」「AI 助手」「小 Glean」——就叫「今天要拆的题」这类中性说法。**形态降级不是话术降级**，别让用户以为能聊。

### 2.2 形态与复用（省工，别重写组件）

- 根路径 `/` 现在是重定向到 `/workbench`（`router/index.ts:29-33`）→ 改成**收束页**：上半 composer、下半「最近记录」。
- composer **复用 `WorkbenchView.vue:85-91` 那套 `UploadPanel`** + `startText`（`WorkbenchView.vue:37`）+ `TEXT_LIMIT = 4000`（`:11`）。**不许**新写一个上传组件、不许把上传逻辑抄一份。
- 「最近记录」**只用已有端点**，二选一：`GET /api/questions?page=1&size=5`（按 `updatedAt` 倒序）或 `GET /api/pages?page=1&size=5`。**不许加新端点**（这条是我对契约的承诺）。
- 贴题成功后**跳 `/workbench`** 走现有拆题流程；点最近记录跳对应页面（题目 → `/questions/:id`，页面 → `/workbench?pageId=` 若已有该参数，没有就跳 `/pending`）。

### 2.3 判据

1. 未登录访问 `/` 仍走登录重定向；登录后 `/` 是收束页（不是空白、不是工作台）。
2. 空账号：「最近记录」显示空态一句话，composer 可正常用。
3. 贴题 → 成功跳工作台，最近记录里立刻出现这一条。
4. `/workbench` 页面**保持现状**（不许为了收束页把它拆了）。
5. 回执里必须写：**「形态降级：不是会话，不含消息流，等 v1.32 契约」**；并把清单 `B-01` 保持为「仍是缺口」，**不许**顺手关掉。

---

## 3. 真版在哪一步（我下一步的文档动作）

`B58` 要的不是「前端会写聊天界面」，而是**会话语义进契约**。v1.32 我会补这几条（先告诉你范围，免得你按猜测做）：

- `session` 允许 `question_id` 为空（= 首页会话），并区分 `kind = FOLLOWUP | HOME`；
- `message` 可携带 `pageId`（贴题消息 → 建页 → 拆题），`POST /api/sessions/{id}/messages` 支持 `text` / `file`；
- `GET /api/sessions`（会话列表，倒序 + 游标）与 `GET /api/sessions/{id}/messages`（历史）；
- SSE 复用现有事件名（`delta` / `done` / `error` / `need_clarify`），`done.jobId` 语义不变。

**在 v1.32 落地前，B58 一律记为「等契约」**，不要用「降级版做完了」去结它。

---

## 4. 环境（阻塞 B89 / B90）

现状（我刚探测）：`15432` / `8080` / `8000` **全部未监听**，`docker ps` 报 `npipe:////./pipe/dockerDesktopLinuxEngine` 连不上——**Docker Desktop 没启动**（昨晚按所有者指令全停了）。只有 `5173` 在跑（pid 9008）。

环境恢复后按 impl-001 §5 跑（那两条命令我没异议）：

```powershell
# 1) 先启动 Docker Desktop（GUI 或 Start-Process），等 npipe 可用
docker start demo-db
# 2) 起后端（local 档）
cd D:\javaspace\Agent\Glean\demo
$env:JAVA_HOME='C:\Users\admin\.jdks\ms-21.0.13.0.2-1'
$env:BAILIAN_API_KEY=[Environment]::GetEnvironmentVariable('BAILIAN_API_KEY','User')
& "$env:JAVA_HOME\bin\java.exe" -jar 'target\glean.jar' --spring.profiles.active=local
```

B89 的 SQL 有一处要改：`insert into subject (code,label,origin,status,sort_order)` 里 `origin` 的取值必须落在契约 §3.20 的枚举内（`SEED` / `ADMIN` / `MODEL`），`status` 只能是 `ACTIVE` / `DISABLED`——你写 `'ADMIN','ACTIVE'` 是对的，保持。验证完**记得把 `TESTSUB` 停用**（`status='DISABLED'`），别把测试学科长期留在词表里（`public_import_batch` 那条教训：探针产物要自己收）。

---

## 5. 各一句话

- **前端**：包 F 按 §1 的四条判据收口（B74 先说清「系统生成」到底指哪一态），包 C 按 §2 的边界做降级版；回执里的行号用**改后实测**，清单 §B 的 B-03 那句删掉。
- **后端**：本轮无活。等 v1.32 契约（会话语义）出来再动，别提前给 `session` 加 `kind` 字段——字段名我会给。

---

## 6. 补充（2026-11-29 14:36）：环境已起，且「缺环境」不构成阻塞理由

**取代 §4 的现状描述**（§4 里「Docker Desktop 没启动 / 全部未监听」已过时）。我现在把环境起好了：

| 项 | 现状 |
|---|---|
| demo-db | Up (healthy)，宿主 15432，lyway 最大版本 **15**（select max(version::int)；直接 max(version) 是字符串比较会得到 9，别被它骗） |
| 后端 | **已起**，8080，pid 10876，/actuator/health = {"groups":["liveness","readiness"],"status":"UP"}，档位 local |
| 前端 vite | 5173，pid 9008（前端自己起的，未动） |
| 活体抽查 | GET /api/meta/subjects 返回 3 项（MATH 40 题 / NETWORK 0 题 / TESTSUB 99）；GET /api/me/stats 六组键全零；GET /api/auth/me 带 createdAt + ole=ADMIN |

**词表里已经有 TESTSUB（ACTIVE，sort_order=99）**——B89 的环境条件已经满足，直接跑 
ode web/.tmp/ui-027.mjs 即可，**不用再插行**。跑完把测试学科停用：

``sql
update subject set status='DISABLED' where code='TESTSUB';
``

**纪律（写给两端，也是给我自己的）**：需要什么环境就自己起，沙箱拦了就带理由申请放宽再跑，**不要把「环境没起」写进回执当阻塞结论**。本项目真实发生过两次因此产生的假阻塞：一次是「开发库没有 ADMIN 账号」（其实 dmin_demo/admin12345 一直在），一次就是这次「Docker 没启动所以 B89/B90 做不了」——两次都是**探测方法不对 + 没申请放宽**，不是环境真的缺。回执里正确的写法是：「我探测到 X 不可用，我按 Y 方式申请/启动后重试，结果 Z」。

**观察项**：card 从 23 涨到 **30** 张（前几轮探针造的），public_import_batch 仍是 11 行 / public_import_row 19 行。不影响验收；要清就按 demo/scripts/cleanup-import-batches.sql 跑，卡片不要手工删（有复习关联）。

---

## 7. 补充（2026-11-29 14:55）：B58 解阻——会话语义**本来就有**，我上一轮的判断是错的

我上一轮写「契约没有会话语义，B58 等 v1.32」，**这个前提不成立**。契约里 POST /api/sessions（mode=CHAT）从早期版本就在（docs/api-spec.md:811-819），mode 词表早就含 CHAT（:219、:491）。我按 §2 的「不建 session」禁令把它挡住的理由站不住——那条禁令只对「降级版首页」成立，不是对能力上限的判断。

**我刚才自己跑通的活体证据**（后端 pid 10876，档位 local 真模型）：

| 步骤 | 实测结果 |
|---|---|
| POST /api/sessions {"mode":"CHAT","title":"..."} | 201 {"id":258,"mode":"CHAT","title":"..."} |
| POST /api/sessions/258/messages {"content":"1+1 等于几？"} | 真 SSE：event:meta（{sessionId,messageId,questionId:null,intent:"CHAT"}）→ event:status×3（etrieving/solving）→ event:delta**×31** → event:done |
| GET /api/sessions/258/messages | 两条历史：USER(id 260) + ASSISTANT(id 261)，带 	okensIn:319 / tokensOut:73 / model:"deepseek-v4.1-flash" / status:"done" |
| GET /api/sessions?mode=CHAT | {items:[{id,mode,title,questionId:null,lastActiveAt,messageCount}],page,size,total,hasNext} |

**结论：B58 现在就能做真会话首页，不必等 v1.32。** v1.32 要加的 session.kind、message.pageId 只是把消息**绑到具体 page**，属于增强，不是对话的前提。

### 7.1 但有一个必须先堵的洞（后端）

POST /api/sessions/{id}/messages 的错误路径**分两种表现**：

- 客户端 Accept: */* → 400 + JSON {"code":"GLEAN-9001","details":{"fields":{"content":"追问内容不能为空"}}} ✓ 正确
- 客户端 Accept: text/event-stream（**真 SSE 客户端就是只发这一个**）→ **500 + Content-Length: 0 空体** ✗

根因：@Valid 失败 → GlobalExceptionHandler#handleBadRequest 想写 JSON，但请求只接受 	ext/event-stream → HttpMediaTypeNotAcceptableException → 升级成 500 空体。这与 v1.21 §6.4「首字节前的业务异常必须落成普通 4xx + JSON」冲突，**属实现缺陷，契约不用改**（契约那条本来就是对的）。

**A126（后端，必做）**：让这个端点的错误响应无视 Accept 一律写 JSON —— 在 @ExceptionHandler 里显式 esponse.setContentType("application/json;charset=UTF-8") 并用 esponse.getWriter() 写出，或在 SSE 端点入口先做同步校验、校验失败时直接 	hrow 一个带 produces 兜底的异常。判据：用 Accept: text/event-stream 发空 content，必须得到 400 + 完整 JSON（code/message/details.fields/traceId 四键齐），**不是 500、不是空体**。同一个坑要顺手自查 POST /api/questions/{id}/solve 与追问以外所有 SSE 端点。

### 7.2 前端做真会话首页的三条边界

1. **请求头**：在 A126 修好之前，SSE 请求的 Accept 用 */*（或 	ext/event-stream, application/json），别只发 	ext/event-stream，否则用户看到的是「500 空体」这种无从解释的失败。
2. **不需要的字段**：CHAT 会话的 questionId 恒为 
ull、nchors 恒为 []，别去伪造 questionId，也别把 nchors 当必填。
3. **文案**：上一轮 §2 的「文案不出现对话/聊天/AI 助手」**作废**——那时是假会话才禁；现在有真会话了，用「对话」「追问」都是如实的。仍然禁止的是**假流式**（打字机效果、假「正在思考」）：delta 事件必须真的来自服务端。

---

## 8. 补充（2026-11-29 15:00）：环境归属又换了一次（不是故障）

- **我 14:35 起的后端（pid 10876）在 14:57:11 被外部清掉**：日志无 Shutting down、无异常、无 hs_err_pid*，最后一条是 14:56:42 的定时任务 SQL。
- **紧接着 14:57:46 起了新的 java（pid 7100）、14:57:50 起了新的 vite（pid 6964）** —— 是**另一侧在重启环境**（打包 + 起服务 + 起前端），不是我这边出的故障。
- **我随后自己试着重启了一次，失败了**：	arget\glean.jar 那一刻正在被重新打包（java -jar 报 	arget\glean.jar 中没有主清单属性），12 秒后打包完成、对方的实例起来就正常了。**教训：起服务前先看 	arget\glean.jar 的 mtime 是否已稳定、并先 
etstat -ano 确认端口没有别人在用，不要去抢别人的实例。**

**当前环境（15:00 实测）**：8080 = pid 7100，/actuator/health 200，代码是最新的（GET /api/me/stats 六组键正常、GET /api/meta/subjects 正常）；5173 = pid 6964。**词表已回到 2 项**（MATH 40 题 / NETWORK 0 题）——说明 B89 做过并按 §6 把 TESTSUB 停用了，这一条验收成立。

**新增启动纪律（长期）**：后端日志**只进文件**，绝不进 harness 的输出管道 —— java -jar ... *> <timestamped>.log，**不要** | Tee-Object。本项目 DEBUG SQL 量极大（一次请求几十行），把 stdout 灌进管道会把作业输出撑爆，作业被杀时进程跟着消失，看起来就像「后端莫名退出」。