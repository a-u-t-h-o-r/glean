# M1 联调报告（前端侧）

> 针对 `docs/m1-integration-checklist.md` v1.0 的 14 项联调，按 `docs/api-spec.md` v1.5 口径执行。
> 本文是**新建文档**，不改写 `m1-integration-checklist.md` / `frontend-open-issues.md`（用户要求：补充另建文件）。
> 执行时间：2026-11-20；环境：后端 8080（local profile + 假上游 8000）、前端 5173（`VITE_USE_MOCK=false`）。

## 0. 结论

| 闸门 | 结果 |
|---|---|
| 14 项联调 | API 层 **14/14 PASS**；UI 层 **9/9 PASS** + 过期图专项 1/1 PASS |
| 零契约违背 | 代码里出现的错误码全部落在 api-spec §7 的 40 个之内（未自创 code / 事件名 / 字段） |
| 无 mock 残留 | `.env.local` 为 `VITE_USE_MOCK=false`；业务代码无 `if (mock)` 分支（仅 `vite-env.d.ts` 声明了环境变量类型） |

## 1. API 层证据（`web/.tmp/integration-check.mjs`）

直连 `http://127.0.0.1:8080/api`，每次运行注册一个新账号，逐项打印证据：

| # | 结果 | 实测 |
|---|---|---|
| 01 登录 | PASS | 200，`accessToken` / `refreshToken` 均返回 |
| 02 建页 | PASS | 201 `pageId=111` `status=parsed` `q=3` `orderIndex=[0,1,2]` `detectNote=null` |
| 03 幂等重放 | PASS | 同 key → 201 `replayed=true`、`pageId` 与首次一致（111） |
| 04 SSE 帧序 | PASS | 200：`meta` → `status`×2 → `delta`×14 → `status` → `done`；`done.jobId=12`（非空） |
| 05 首字延迟 | PASS | 首个 `delta` **57ms**，全程 733ms |
| 06 jobs 轮询 | PASS | `GET /jobs/12` → 200 `status=done`，`result={status:done, gatePassed:false, sedimentId:null}`（M1 stub，符合预期） |
| 07 图片回读 | PASS | `GET /files/page/111` → 200 `image/jpeg` 48801B；无令牌 → 401 `GLEAN-1001` |
| 08 reparse | PASS | 200，`status=parsed`，`q=4`（重拆后题目数变化） |
| 13 solveState | PASS | `GET /questions/{id}` → 200 `solveState=done`，`latestSessionId=18`（F5 恢复依据） |
| 09 merge 二次确认 | PASS | 不传 `confirmDiscard` → **409 `GLEAN-2008`**；传 `true` → 200，`createSource=MANUAL_SPLIT`，`mergedFrom=[379,382]` |
| 10 页级 crop | PASS | 201 新题 `id=386` `createSource=MANUAL_CROP` `orderIndex=4`；`questionCount` 3 → 4 |
| 12 1002 刷新重放 | PASS | 伪造过期 access（用 local profile 的 dev secret 签 HS256）→ 401 `GLEAN-1002`；`/auth/refresh` → 200；用新令牌重放 → 200 |
| 14 错误路径 | PASS | GIF → 400 `GLEAN-2001`「图片格式不支持，仅支持 jpg/png/webp」；11MB → 413 `GLEAN-2002`；删除磁盘原图后回读 → 400 `GLEAN-2001` + `details.expired=true` |
| 11 建页限流 | PASS | 第 8 次 → 429 `GLEAN-9004`，`Retry-After: 58`，`details.retryAfter=58` |

合计 **14 项，14 通过**。

## 2. UI 层证据（`web/.tmp/ui-check.mjs`，Playwright + 本机 Chrome，1440×900）

| 项 | 结果 | 实测 |
|---|---|---|
| 01 登录 | PASS | 提交后落地 `/workbench`，`localStorage` 有 access token |
| 02 粘贴建页 | PASS | 粘贴图片 → 3 个 `.question-item`，进度文案「识别完成」 |
| 04 SSE 上屏 | PASS | 首个答案文本 **113ms** 出现，首题落定 786ms，过程文案「解题中」 |
| 06 job 轮询 | PASS | 三题标签 `["MATH","已完成","已整理成沉淀"]` |
| 13 F5 恢复 | PASS | 刷新后 3 题仍「已完成」，`glean.lastPageId` 保留，不重复求解 |
| 09 merge 二次确认 | PASS | 409 后弹「合并会丢掉已有解答」，不直接报错 |
| 11 9004 倒计时 | PASS | 限流时 UI 提示「请求过于频繁，请稍后重试 / 错误码 GLEAN-9004 / 提交太频繁，请 51 秒后再试」；两个上传入口 `disabled=true`；侧栏仍可跳转 |
| 无 pageerror | PASS | 控制台无未捕获异常 |
| 无 mock 残留 | PASS | 44 次 `/api` 请求全部打到 8080，无一条指向 5174 |

合计 **9 项，9 通过**（脚本 `total 9, pass 9, fail 0`）。

限流用例的取证方式：连点上传不会触发限流（每次上传本身超过 7s，跨了 60s 窗口），所以先在页面里用同一令牌把建页配额打满（`statuses=[201×9,429]`，`Retry-After: 54`），再由 UI 触发一次上传——这才是用户真实会遇到的第 N 次提交。

另有 `web/.tmp/ui-expired.mjs` 专验第 14 项的 UI 侧：

| 项 | 结果 | 实测 |
|---|---|---|
| 14 原图过期 | PASS | 删除磁盘原图后打开「手动框选」→ 提示「原图已过期，无法再显示，请重新上传」，弹窗内**没有**「重试」按钮 |

> 这一项在本轮首次运行是 **FAIL**（提示成了「没识别到题目」），根因是本轮新写的 `web/src/api/files.ts` 把 `apiBase()` 的 `/api` 与 `withInject()` 自带的 `/api` 拼了两遍，请求打到了 `/api/api/files/page/{id}` → 404 → 落进「不是过期」的分支。已修正为只传相对路径 `/files/{kind}/{id}`，复跑通过。**这个 bug 只在应用内可见，纯 API 脚本（第 1 节 07 项）因为直接 fetch 而漏掉了它**，属于本轮联调的真实收获。


## 3. 本轮前端改动（契约增量）

| 文件 | 改动 |
|---|---|
| `web/src/api/pages.ts` | `mergeQuestions(pageId, ids, { keepOrder?, confirmDiscard? })`；新增页级补题 `cropPage(pageId, box, stemMd?)` → `POST /pages/{pageId}/crop` |
| `web/src/api/jobs.ts`（新） | `getJob(id)`、`pollJob(id, { intervalMs=1000, timeoutMs=90000, signal, onUpdate })` |
| `web/src/api/files.ts` | 失败时解析错误包抛 `ApiError`；新增 `isExpiredImage(cause)`（`GLEAN-2001 && details.expired=true`） |
| `web/src/stores/upload.ts` | `retryAfter` 秒级倒计时 + `canStart`；`GLEAN-9004` 按 `details.retryAfter`（缺省 5s）起倒计时 |
| `web/src/composables/useSolveQueue.ts` | `done.jobId` → `pollJob` 轮询，题行显示「整理排队中/正在整理/已整理/整理失败」；`GLEAN-3006` 退避 5s |
| `web/src/components/PageResultPanel.vue` | merge 409 → 二次确认弹窗（`confirmDiscard: true` 重试）；reparse `GLEAN-2004` 展示 `details.suggest` 原文；纠错成功后 `GET /pages/{id}` 回填 `status`/`questionCount`/题目 |
| `web/src/components/CropDialog.vue` | 空页也能框选（走页级 crop，原 CI-11 关闭）；原图过期显示「原图已过期，无法再显示，请重新上传」 |
| `web/src/components/UploadPanel.vue` | 限流期只锁上传入口（`canStart`），倒计时文案进错误块；9004 时不显示「重新上传」 |

## 4. 遗留与建议

### 4.1 后端侧（按严重度）

| # | 事项 | 证据 | 前端当前处理 |
|---|---|---|---|
| B-1 | `result.sedimentId` 恒为 `null`（M1 stub，沉淀未真正生成） | `GET /jobs/12` → `result={status:done, gatePassed:false, sedimentId:null}` | 只在 `job.status==='done'` 时显示「已整理成沉淀」；`sedimentId` 为空则不提供跳转，等 M2 补 |
| B-2 | 页级 `POST /pages/{pageId}/crop` 返回的新题 `createdAt=null` | 201 `{question:{id:386, orderIndex:4, createSource:"MANUAL_CROP", createdAt:null}}`；题级 crop 与建页的题都有值 | 前端不依赖该字段渲染，暂不影响；建议后端补齐 |
| B-3 | `GET /api/meta/enums` 未实现（404 `GLEAN-2006`） | 清单「已知坑」已列 | 前端不调用，枚举全部写死在 `web/src/api/types.ts` 的联合字面量里（符合 frontend-guide §7 禁 enum） |
| B-4 | 建页限流阈值实测 **10 次/60s**（清单未写具体阈值） | 第 8 次起 429，`Retry-After: 54~58` | 按 `details.retryAfter` 倒计时，缺省 5s；阈值本身前端不需要知道 |

### 4.2 前端侧（已知未做/待拍板）

| # | 事项 | 现状 |
|---|---|---|
| F-1 | `need_clarify` 分支未在联调中触发 | 后端 M1 未产生真实「指代不明」；前端已按 §6 实现（收到即关流、显示问题与选项），留给 M2 用追问场景验证 |
| F-2 | `GLEAN-3004`（指代不明）与 `GLEAN-3006`（上游限流）的 UI 表现 | 3006 已验证退避 5s；3004 同 F-1 |
| F-3 | 打包体积 | `WorkbenchView` chunk 1,373 kB / gzip 449 kB（katex + highlight.js 全量）。M1 接受；若要压，下一轮改按需引入 hljs 语言包 + 动态 import |
| F-4 | Playwright 浏览器 | 未下载 `chromium`（CDN 217MB、沙箱内 fork 被拒），改用本机 Chrome 157（`channel:'chrome'`），脚本在 `web/.tmp/` 下，未进 `package.json` |
| F-5 | M2 遗留决策 | 交互 5 条建议 + CI-09~CI-12 仍在 `docs/frontend-open-issues.md`，等你拍板 |

### 4.3 本轮联调发现并已修的真问题

1. **`web/src/api/files.ts` 双 `/api`**：`withInject()` 自带 `BASE`，我又拼了 `apiBase()` → 请求打到 `/api/api/files/page/{id}` 404，导致「手动框选」弹窗永远显示「没识别到题目」、原图过期提示失效。已改为相对路径 `/files/{kind}/{id}`。
2. **`PageResultPanel.vue` 在 `page.questions` 缺省时崩页**（第二轮之前）：现在所有读取都过 `?? []`。
3. **合并确认**：`GLEAN-2008` 之前直接当错误弹红条，现在走二次确认 + `confirmDiscard: true` 重试。
4. **reparse 的 `GLEAN-2004`**：之前只显示 message，现在把 `details.suggest` 原文一起显示（清单第 8 项要求）。
5. **空页框选**：页级 `cropPage` 接上后，原 CI-11（无 questionId 无法框选）在 v1.5 契约下已关闭。

