# todos-018 前端实施记录 001（B47 真链路复核 + B40 「跳到最终答案」）

- 针对文档：`docs/agent-todos-018.md` §4 B47、§5 B40 定稿（契约 api-spec v1.20，纯前端无契约变更）
- 只记录本轮新增，不改写 `agent-todos-018.md`
- 记录时间：2026-11-27

## 0. 结论表

| 项 | 状态 | 依据 |
|---|---|---|
| **B47** `answerUniqueness` 真链路复核 | **完成** | 假上游 `FAKE_OPTION_DOUBLE=1` → 沉淀 #133 `answerUniqueness:fail`；详情页/待定区各一张真数据图 |
| **B40** 流式结束后突出「最终答案」 | **完成** | `MarkdownView` 加 `anchor-key`；拦截式 **10/10**；三道闸门全绿 |

## 1. B47：真链路复核

服务隔离（不抢他人的 8080/8000）：

| 端口 | 进程 | 说明 |
|---|---|---|
| 8001 | `FAKE_OPTION_DOUBLE=1 FAKE_SOLVABLE=true node demo/scripts/fake-upstream.mjs --port 8001` | A68 已落地（`fake-upstream.mjs:67-68`、`:100`、`:234-237`） |
| 8081 | `java -jar target\glean.jar --spring.profiles.active=local,local-fake --server.port=8081 --glean.ai.deepseek.base-url=http://127.0.0.1:8001/v1` | 与 8080 共用 15432 库，所以数据在 5173（代理到 8080）上照样能看 |
| 5173 | `npm run dev` | 前端 |

`web/.tmp/probe-b47.mjs`（真链路造样本，自带真 PNG 构造器）：

```
注册 287
建页 553 parsed q=3
页级补题 1732 solveState=pending
SSE 完成 jobId=147
job "done" {"status":"draft","gatePassed":false,"sedimentId":133}
沉淀 133 status=draft rules=["confidence:pass","solutionDepth:pass","methodPresent:pass","errorCauseEvidence:pass","answerUniqueness:fail"]
answerUniqueness 行 {"rule":"answerUniqueness","reason":"单选题给出 2 个选项（B、D），请确认是否漏看「多选」或答案有误","result":"fail"}
```

关键点：**题面必须自己带 `(A)(B)(C)(D)`**——假上游视觉分支的模板题没有选项，我走「页级 crop + 手输题面」造了带选项的一道题（`pageId 553` → `questionId 1732`），答案侧由 `FAKE_OPTION_DOUBLE=1` 给出 `(B)、(D)`，两条判据同时满足才 `fail`。

`web/.tmp/ui-b47.mjs`（5173 + 真库）**12/12 PASS**：

```
PASS  登录成功
PASS  详情页：闸门五条                        rows=5
PASS  详情页：出现「答案唯一性」
PASS  详情页：该行未通过
PASS  详情页：原因可读（含 B、D）              单选题给出 2 个选项（B、D）…
PASS  详情页：提示指向答案                     这类失败指向答案本身，与题面无关
PASS  详情页：不残留旧规则名
PASS  详情页：状态为待定                       待定 置信度 0.88 错因：系统推测
PASS  待定区：含该沉淀                        #133 数学 置信度 0.88
PASS  待定区：五行含「答案唯一性」
PASS  待定区：说明「指向答案本身，与题面无关」
PASS  无页面异常
```

截图：`web/.tmp/shots/b47-detail.png`（详情页：第五条「答案唯一性 · 未通过」，原因 + 橙色说明，`最终答案` 显示「正确的是 (B)、(D)。」）、`b47-pending.png`（待定区明细同样五行 + 提示）。

## 2. B40：「跳到最终答案」

**做法**（全部在 `web/src/components/MarkdownView.vue`）：

1. 新 prop `anchorKey?: string | number | null`，锚点 id = `answer-anchor-{anchorKey}`（调用方传 `messageId`，批量队列每题不冲突）。
2. `watch([streaming, source, anchorId])`，只在**非流式**状态下 `nextTick()` 后扫一次 `h1,h2,h3`：`textContent.trim().startsWith(COPY.solve.finalAnswerHeading)` → 命中则挂 id、`hasAnchor = true`，右上角出现「跳到最终答案」。
3. 点击 → `scrollIntoView({ block: 'center', behavior: 'smooth' })` + 加 `answer-anchor--flash` class（`background: #fff7e6`），1.2s 后移除。
4. 找不到 → 什么都不渲染（无按钮、无占位、无日志）。重解同一题先 `resetAnchor()` 再重扫，避免重复 id。

没有做的事（按 §5「不做什么」）：没用正则从正文切答案、没动 `renderMarkdown` 的三段式与 `html:false`、没在流式过程中查 DOM、没有折叠其他小节。

接线两处：`PageResultPanel.vue`（队列里**已完成**的那一题才传 `messageId`，流式中传 `null`）、`SolveView.vue`（每条历史 `ASSISTANT` 消息传 `item.id`）。

`web/.tmp/ui-b40.mjs`（拦截 `/api/**`，两题：一含 `## 最终答案`、一不含）**10/10 PASS**：

```
PASS  流式中不出现按钮              count=0
PASS  含「最终答案」的题出现按钮      count=1
PASS  按钮文案                     跳到最终答案
PASS  锚点 id 唯一且带 messageId    ["answer-anchor-501"]
PASS  点击后进入视口                before=647 after=336
PASS  点击后短暂高亮                flash=true
PASS  1.2s 后高亮自动移除            gone=true
PASS  不含小节时不显示按钮           按钮总数=1
PASS  无页面异常 / 无 console 错误
```

截图：`web/.tmp/shots/b40-jump.png`（跳转后标题居中并高亮）。

**边界（如实说明）**：真链路（假上游 / 模型）产出的解答里目前**没有** `## 最终答案` 小节——A68 只在 `FAKE_OPTION_DOUBLE=1` 时把答案写成「正确的是 (B)、(D)」，`## 最终答案` 这个标题来自 `solve.md` 提示词的结构，线上是否稳定输出要等真上游跑几题才知道。按文档要求，找不到就不显示，所以**功能不会因为结构变化而坏，但也可能一直不出现**。若你希望「没有该小节时退化为跳到答案区顶部」，那是另一个决定（需要一个非契约的兜底位置），我没擅自加。

## 3. 闸门

- `npm run typecheck` exit 0
- `npm run check:copy`「文案检查通过：无裸中文、无禁词」
- `npm run build` `✓ built in 5.51s`（`index-XEN4fj6I.js` 1,098.67 kB / gzip 364.34 kB）

新增 copy 键两个：`solve.finalAnswerHeading: '最终答案'`、`solve.jumpToAnswer: '跳到最终答案'`。

## 4. 复跑命令

```powershell
# 假上游（带选项双答案）
cd demo; $env:FAKE_OPTION_DOUBLE='1'; $env:FAKE_SOLVABLE='true'; node scripts/fake-upstream.mjs --port 8001
# 隔离后端
$env:TEMP='D:\javaspace\Agent\Glean\demo\.tmp'
& 'C:\Users\admin\.jdks\ms-21.0.13.0.2-1\bin\java.exe' -jar target\glean.jar --spring.profiles.active=local,local-fake --server.port=8081 "--glean.ai.deepseek.base-url=http://127.0.0.1:8001/v1" "--glean.ai.bailian.base-url=http://127.0.0.1:8001/v1"
# 前端
cd ..\web; npm run dev
# 脚本（Playwright 需 danger-full-access）
node .tmp\probe-b47.mjs      # 造样本，打印 sedimentId
node .tmp\ui-b47.mjs         # 真数据 UI 复核（账号/sedimentId 写死在脚本头）
node .tmp\ui-b40.mjs         # B40 拦截式验收
```
