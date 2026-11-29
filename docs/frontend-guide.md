# Glean 前端实现说明书（frontend-guide）

> 依赖契约版本：**api-spec v1.36**（2026-11-29）｜业务规则源：`PRD-产品功能蓝图.md` v1.1（下称 PRD，只引章节号）
> 引用约定：`api-spec §x.y` 指接口契约文档章节；不带文档名的 `§N` 指本文档章节；`PRD §x` 指产品蓝图。
> 契约冲突时以 `docs/api-spec.md` 为准，前端不得改名字段、枚举、错误码、SSE 事件。

## 1. 必读摘要 + 十条前端铁律

三种任务态对应三条主流程：解题态（PRD §2.2-S1）、维护态（§2.2-S3）、复习态（§2.2-S5）。一页多题是一等公民（api-spec §0-4），串行由**前端**驱动；沉淀抽取异步，`done` 带 `jobId` 后轮询（api-spec §0-5）；图片必须鉴权取 blob（api-spec §0-9）。

| # | 铁律 | 违反后果 |
|---|---|---|
| 1 | 字段/枚举/错误码/SSE 事件名以 api-spec 为准，禁止改名、禁止新增枚举分支（api-spec §4.1、§6.2、§7） | 联调期静默错值 |
| 2 | **不引入 axios**，一切 HTTP 走 `src/api/request.ts`（`fetch`） | 401 单飞逻辑分叉 |
| 3 | SSE 只用 `fetch` + `ReadableStream`，**不用 `EventSource`**（api-spec §6.1） | 无法带 `Authorization`、无法 POST |
| 4 | 分页一律 **1-based**（`page=1`），响应键 `{items,page,size,total,hasNext}`（api-spec §2.5） | 首屏拿到第二页 |
| 5 | 错误只认 `{code,message,details,traceId}`，`message` 直接展示不做二次映射（api-spec §2.4） | 文案与后端不一致 |
| 6 | 图片一律 `fetch` + `Authorization` → `blob` → `createObjectURL`（api-spec §5.9） | `<img src>` 直连 401 |
| 7 | 不假设任何跨用户可见，越权按 `GLEAN-1006` 处理（api-spec §7.1） | 越权兜底缺失 |
| 8 | 文案集中在 `src/utils/copy.ts`；枚举→文案映射只允许掌握度一张（api-spec §4.2） | 文案漂移 |
| 9 | 代码中不得出现 `if (mock)` 分支，Mock 只切 `.env.local`（api-spec §9） | 双逻辑长歪 |
| 10 | 任何可点击状态必须有 `loading` + 禁用，同一动作禁止并发触发 | 重复提交、并发 `GLEAN-3003` |

## 2. 技术栈与初始化

| 层 | 选型 | 说明 |
|---|---|---|
| 框架 | Vue 3（`<script setup>` + TS） | 全部 SFC，禁用 Options API |
| 构建 / 包管理 | Vite（dev 5173）+ pnpm ≥9（**现仓库实际使用 npm**，见 `web/README.md`） | 以 `web/package-lock.json` 为准，**不要混用两种 lockfile** |
| UI | Element Plus | 一期全量引入，二期再按需 |
| 状态 / 路由 | Pinia + Vue Router 4（`createWebHistory`） | 只放跨页态，见 §13 |
| HTTP | 手写 `fetch` | 见 §6，不装 axios |
| Markdown | `markdown-it` + `katex` + `highlight.js` | 见 §12.1 |
| 运行时 | Node 24.x（项目内已确认） | 与 Vite 6 兼容 |

```bash
pnpm create vite web --template vue-ts        # 选 vue-ts
cd web && pnpm i
pnpm add vue-router pinia element-plus @element-plus/icons-vue markdown-it katex highlight.js
pnpm add -D @types/markdown-it vue-tsc
pnpm dev                                       # http://localhost:5173
```

版本约束：`vue ^3.5`、`vue-router ^4.5`、`pinia ^2.3`、`element-plus ^2.9`、`@element-plus/icons-vue ^2.3`、`markdown-it ^14.1`、`katex ^0.16`、`highlight.js ^11.10`；dev：`vite ^6`、`@vitejs/plugin-vue ^5`、`typescript ~5.6`、`vue-tsc ^2`。

## 3. 目录结构与职责


| 目录 | 一句话职责 |
|---|---|
| `src/api` | 所有网络交互的唯一入口；页面**只**调这里的函数，不直接 `fetch` |
| `src/stores` | 跨页共享的少量状态；**列表数据不进 store** |
| `src/router` | 路径↔组件映射 + 登录/画像守卫 |
| `src/views` | 组装页：布局、状态机、端点编排 |
| `src/components` | 受控展示，props 进 emits 出，**不发请求** |
| `src/composables` | 可复用逻辑单元（流、轮询、图片、分页） |
| `src/utils` | 无状态纯函数与常量表 |
| `mock/` | 前端先行的假后端，`pnpm dev:mock` 起在 5174 |

## 4. 路由表与守卫

| 路径 | 组件 | 需登录 | 需画像 |
|---|---|---|---|
| `/login`、`/register` | `LoginView`（Tab 切换注册） | 否 | 否 |
| `/` | 重定向 `/workbench` | 是 | — |
| `/workbench` | `WorkbenchView` | 是 | 是（可跳过） |
| `/questions/:questionId` | `SolveView` | 是 | 否 |
| `/pending` | `PendingView`（待定区） | 是 | 否 |
| `/library`、`/library/:knowledgePointId` | `LibraryView`、`KnowledgePointView` | 是 | 否 |
| `/cards`、`/cards/new`、`/cards/:cardId` | `CardListView`、`CardView` | 是 | 否 |
| `/review`、`/review/:sessionId`、`/review/:sessionId/result`、`/review/stats` | 复习四页 | 是 | 否 |
| `/me` | `ProfileView`（用量/导出/画像） | 是 | 否 |

守卫三条，按序执行：无 `accessToken` → `/login?redirect=<fullPath>`；`me` 为空先 `GET /api/auth/me`（唯一身份来源，api-spec §5.1）；`profileCompleted === false` 且目标路由 `meta.needsProfile` → **打开轻画像抽屉，不跳转**（PRD §2.3 可跳过），关闭即写 `localStorage['glean.profileHintDismissed']=1`。`GLEAN-1002/1005` 导致的跳登录**只在 `request.ts` 内部处理**，守卫不重复判断。

```ts
router.beforeEach(async (to) => {
  if (to.meta.public) return true
  const auth = useAuthStore()
  if (!auth.accessToken) return { path: '/login', query: { redirect: to.fullPath } }
  if (!auth.me) await auth.fetchMe()                          // GET /api/auth/me
  if (to.meta.needsProfile && !auth.me?.profileCompleted && !profileHintDismissed()) {
    auth.openProfileDrawer()                                  // 不阻断导航
  }
  return true
})
```

## 5. 页面清单与交互流程

### 5.1 解题链路（登录 → 工作台 → 解题会话 → 待定区）

| 页面 | 关键区域 | 状态机 | 端点 |
|---|---|---|---|
| 登录/注册 | Tab、用户名、密码、提交、错误条 | `idle → submitting → ok / error` | `POST /api/auth/register`、`POST /api/auth/login`、`POST /api/auth/refresh`、`GET /api/auth/me` |
| 工作台 | 三入口区、四段进度条、拆题题目列表、`全部解答`、待定区角标 | `idle → compressing → uploading → parsing → ready`；无题→`needs_review` | `POST /api/pages`、`GET /api/pages/{pageId}`、`POST /api/pages/{pageId}/reparse`、`POST /api/pages/{pageId}/questions/merge`、`POST /api/questions/{questionId}/split`、`POST /api/questions/{questionId}/crop` |
| 解题会话 | 题干回显、`StreamingAnswer`、自检条、追问框、`ClarifyBubble`、沉淀状态条 | 消息态 `streaming → done / failed / clarify` | `GET /api/questions/{questionId}`、`POST /api/questions/{questionId}/solve`、`POST /api/sessions/{sessionId}/messages`、`GET /api/sessions/{sessionId}/messages`、`POST /api/questions/{questionId}/retry`、`GET /api/jobs/{jobId}`、`GET /api/files/{kind}/{id}`、`GET /api/trace/messages/{messageId}` |
| 待定区 | 列表（题面+`confidence`+`GateReportList`）、编辑抽屉、批量条 | `loading → ready`；单条 `draft → pending → confirmed` | `GET /api/sediments/pending`、`PATCH /api/sediments/{sedimentId}`、`POST /api/sediments/{sedimentId}/confirm`、`POST /api/sediments/{sedimentId}/reject`、`GET /api/sediments/{sedimentId}/similar` |

工作台上传进度必须是确定值（`fetch` 不暴露上传字节进度，引 XHR/axios 违反铁律 2）：

| 阶段 | 区间 | 数据来源 |
|---|---|---|
| 压缩 | 0–40% | 本地 canvas 阶段，真实百分比 |
| 上传 | 40–70% | 不确定态条纹（`indeterminate`） |
| 拆题 | 70–95% | 请求未返回期间的服务端处理 |
| 完成 | 100% | 响应 `201` |

空/错处置：工作台空态「粘贴或拖入一张题目截图」；`status="needs_review"` **不报错**（api-spec §5.2 说明），展示 `detectNote` + 「手动框选」；`GLEAN-2001` 提示仅 jpg/png/webp；`GLEAN-2002` 提示压缩后重传；`GLEAN-2004` 展示 `details.suggest`；`GLEAN-2005` 提示「已识别 N 题，超过 10 题上限，请框选前 10 题」；`GLEAN-2007` 换新 `Idempotency-Key` 重试一次。登录页 `GLEAN-1003` 留在本页（不区分用户不存在/密码错）、`GLEAN-1004` 聚焦用户名、`GLEAN-9004` 按 `Retry-After` 退避且按钮冷却 60s（限流 5 次/分钟/IP）。

### 5.2 资产与复习链路（个人库 → 卡片 → 复习 → 个人中心）

| 页面 | 关键区域 | 状态机 | 端点 |
|---|---|---|---|
| 个人库 | 左 `LibraryTree`（公共骨架 + 我的计数 + 掌握度）、右侧知识点档案、学科/状态/关键词筛选、未挂载入口 | `loading → ready`；筛选防抖 300ms 后重拉 | `GET /api/library/tree`、`GET /api/library/knowledge-points/{knowledgePointId}`、`GET /api/sediments`、`POST /api/cards/suggest` |
| 卡片 | 列表、详情（摘要+典型题≤3+成员）、`CardEditor` 抽屉、成员 Tab、建议采纳面板 | `loading → ready`；编辑 `idle → saving → saved` | `GET /api/cards`、`POST /api/cards`、`GET /api/cards/{cardId}`、`PATCH /api/cards/{cardId}`、`DELETE /api/cards/{cardId}`、`POST /api/cards/{cardId}/sediments`、`DELETE /api/cards/{cardId}/sediments/{sedimentId}`、`POST /api/cards/suggest` |
| 复习 | 清单（`dueAt asc`+`totalDue` 徽标）、会话卡、四档自评、结果页、统计 | `loading → answering → submitting → next`（`doneCount/itemCount`） | `GET /api/reviews/due`、`POST /api/reviews/sessions`、`POST /api/reviews/sessions/{sessionId}/records`、`GET /api/reviews/sessions/{sessionId}`、`GET /api/reviews/stats` |
| 个人中心 | 用量卡（`totalCalls`/`totalTokensIn`/`estimatedCostCny`/`byPurpose`）、导出、画像表单 | `loading → ready`；导出 `idle → exporting → done` | `GET /api/usage/summary`、`GET /api/export`、`GET /api/auth/me`、`POST /api/auth/logout` |

关键确定值：① 个人库树即使 `sedimentCount=0` 也渲染公共骨架（`source="PUBLIC"`），`mastery=null` 显示「陌生」，不可编辑（PRD §4-M9）；`unmountedCount > 0` 时树底部固定「未挂载 N 条」。② `POST /api/cards/suggest` **不落库**，用户点「采纳」才 `POST /api/cards`，`mergeablePairs` 仅提示（PRD §4-M10）。③ 复习 `items=[]`、`totalDue=0` 是合法空态，显示「去解题」引导（api-spec §5.7）；`imageAvailable=false` 时不发图片请求。④ 导出走 `fetch` → `blob` → `a[download]`，文件名 `glean-export-<yyyyMMdd>.json`，**不含原图**；用量只观测、不拦截（PRD §4-M15）。⑤ `GLEAN-4007` 引导先编辑再确认；`GLEAN-4006` 展示 `details.reason` 且只允许加 `DETAIL`；`GLEAN-6001` 显示「未挂载」态而非报错；`GLEAN-5003` 结束本轮回统计页。

## 6. API 客户端约定

| 构件 | 约定 |
|---|---|
| `apiFetch<T>(path, init)` | `path` 不含 `/api`（由 `VITE_API_BASE` 提供），返回已解析 JSON |
| `ApiError` | `{code, message, details, traceId, status}`，`code` 形如 `GLEAN-<4 位>`（api-spec §2.4） |
| 单飞刷新 | 模块级 `refreshing: Promise<boolean> \| null`，并发 `GLEAN-1002` 共享同一 Promise（api-spec §2.7） |
| 重放 | 刷新成功对原请求重放**一次**（`retry:false`），再失败即清态跳登录 |
| 取消 | `init.signal` 原样交给 `fetch`，`AbortController` 天然透传 |
| 幂等键 | `newIdempotencyKey()` = `crypto.randomUUID()`，只用于 `POST /api/pages` |
| 204 | 直接返回 `undefined`，不调 `res.json()` |

```ts
// src/api/request.ts
export class ApiError extends Error {
  constructor(readonly code: string, message: string, readonly details: any,
              readonly traceId: string, readonly status: number) { super(message) }
}
const BASE = import.meta.env.VITE_API_BASE as string
let refreshing: Promise<boolean> | null = null

function refreshOnce(): Promise<boolean> {
  refreshing ??= (async () => {
    const refreshToken = localStorage.getItem('glean.refreshToken'); if (!refreshToken) return false
    const res = await fetch(`${BASE}/auth/refresh`, { method: 'POST',
      headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ refreshToken }) })
    if (!res.ok) return false
    const d = await res.json(); auth.setTokens(d.accessToken, d.refreshToken)   // 轮换：旧 token 作废
    return true
  })().finally(() => { refreshing = null })
  return refreshing
}

export async function apiFetch<T>(path: string, init: RequestInit & { retry?: boolean } = {}): Promise<T> {
  const headers = new Headers(init.headers)
  if (init.body && !(init.body instanceof FormData)) headers.set('Content-Type', 'application/json; charset=utf-8')
  if (auth.accessToken) headers.set('Authorization', `Bearer ${auth.accessToken}`)
  const res = await fetch(`${BASE}${path}`, { ...init, headers })            // init.signal 原样透传
  if (res.status === 204) return undefined as T
  if (res.ok) return res.json() as Promise<T>
  const p = await res.json().catch(() => null)
  const err = new ApiError(p?.code ?? 'GLEAN-9002', p?.message ?? '请求失败', p?.details ?? null,
    p?.traceId ?? res.headers.get('X-Trace-Id') ?? '', res.status)
  if (err.code === 'GLEAN-1002' && init.retry !== false) {
    if (await refreshOnce()) return apiFetch<T>(path, { ...init, retry: false })
    auth.logout(); toLogin()
  } else if (err.code === 'GLEAN-1001' || err.code === 'GLEAN-1005') { auth.logout(); toLogin() }
  throw err
}
export const newIdempotencyKey = () => crypto.randomUUID()
```

端点函数只做拼装、不写业务判断，例：`skipQuestion = (id) => apiFetch(`/questions/${id}/skip`, { method: 'POST', body: '{}' })`。

## 7. `types.ts` 编写规则

| 规则 | 说明 |
|---|---|
| 枚举 | 用**联合字面量类型**，禁止 `enum`（会产生运行时代码且与 JSON 字面量不对齐） |
| 命名 | 与 api-spec 逐字同名（camelCase），不得改写（`stemMd` 不可写成 `stem`） |
| 时间 | 统一 `string`（ISO-8601 带偏移，api-spec §2.1），不转 `Date` |
| 可空 | 服务端可空字段写 `T \| null`，不用可选 `?`（避免与「未下发」混淆） |
| 分页 | 唯一泛型 `Paged<T>`，五键与 api-spec §2.5 一致 |
| 唯一性 | 一个类型只按数据字典（api-spec §3）转写一次，页面禁止就地声明同名类型 |

```ts
// src/api/types.ts（机械转写示例，字段顺序同 api-spec §3.4 / §3.7）
export type Subject = 'MATH' | 'NETWORK'
export type SolveState = 'pending' | 'running' | 'done' | 'skipped' | 'failed'
export type SedimentStatus = 'draft' | 'pending' | 'confirmed'
export type ErrorCauseSource = 'SYSTEM_GUESS' | 'USER_EDIT'

export interface Question {
  id: number; pageId: number; orderIndex: number; subject: Subject
  stemMd: string; stemBlocks: StemBlock[] | null; solveState: SolveState
  errorMessage: string | null; latestSessionId: number | null; sedimentId: number | null
  createSource: 'AUTO_SPLIT' | 'MANUAL_CROP' | 'MANUAL_SPLIT'; mergedFrom: number[] | null
  createdAt: string
}
export interface SedimentSummary {    // 列表摘要（api-spec §5.5）：不含 solutionMd 全文
  id: number; subject: Subject; stemMd: string; methodMd: string | null
  status: SedimentStatus; errorCauseSource: ErrorCauseSource
  knowledgePointIds: number[] | null; confidence: number | null
  createdAt: string; updatedAt: string
}
export interface Paged<T> { items: T[]; page: number; size: number; total: number; hasNext: boolean }
```

## 8. SSE 客户端

必须覆盖 api-spec §6.7 五条解析规则：①`TextDecoder` 流式解码保留残余；②以 `\n\n` 切帧（兼容 `\r\n\r\n`），不完整尾部留缓冲；③`:` 开头为心跳、`event:` 取事件名、`data:` 单行 JSON；④`JSON.parse` 失败丢帧并 `console.warn`，不中断流；⑤`done`/`error`/`need_clarify` 后主动 `cancel()`。另加四条约束：卸载即 `abort()`；**断流不续传**（api-spec §6.5，重连=新请求=新 message）；`done` 后按 `jobId` 起轮询；`response.ok === false` 时按 HTTP 错误包处理、不进流解析（api-spec §6.4）。

```ts
// src/composables/useSolveStream.ts
import { ref, watch, onUnmounted } from 'vue'
import { auth } from '@/stores/auth'
import { useJobPolling } from './useJobPolling'

function parseFrame(raw: string): { event: string; data: any } | null {   // 规则 ③④
  let event = ''; let data = ''
  for (const line of raw.split(/\r?\n/)) {
    if (line.startsWith(':')) continue                                    // 心跳 `: ping`
    if (line.startsWith('event:')) event = line.slice(6).trim()
    else if (line.startsWith('data:')) data += line.slice(5).trim()
  }
  if (!event || !data) return null
  try { return { event, data: JSON.parse(data) } } catch { return null }
}
export function useSolveStream() {
  const text = ref(''); const stage = ref<string | null>(null); const meta = ref<any>(null)
  const clarify = ref<any>(null); const usage = ref<any>(null); const jobId = ref<number | null>(null)
  const state = ref<'idle' | 'streaming' | 'done' | 'failed' | 'clarify'>('idle')
  const error = ref<{ code: string; message: string } | null>(null)
  const { start: pollJob } = useJobPolling(); let ac: AbortController | null = null

  function onEvent({ event, data }: { event: string; data: any }) {
    if (event === 'meta') meta.value = data                              // 收到 meta 才挂到会话
    else if (event === 'status') stage.value = data.stage               // 只切文案，不推百分比
    else if (event === 'delta') text.value += data.text                 // 顺序拼接，不重发全文
    else if (event === 'need_clarify') { clarify.value = data; state.value = 'clarify' }
    else if (event === 'done') { usage.value = data.usage; jobId.value = data.jobId; state.value = 'done' }
    else if (event === 'error') { error.value = data; state.value = 'failed' }   // 保留已收 delta
  }
  async function open(url: string, body: unknown) {
    if (state.value === 'streaming') return                              // 并发 1/用户（GLEAN-3003）
    ac = new AbortController(); text.value = ''; state.value = 'streaming'
    const res = await fetch(url, { method: 'POST', signal: ac.signal, body: JSON.stringify(body),
      headers: { 'Accept': 'text/event-stream', 'Content-Type': 'application/json',
                 'Authorization': `Bearer ${auth.accessToken ?? ''}` } })
    if (!res.ok) {                                                       // 首字节前：普通 HTTP 错误包
      state.value = 'failed'
      error.value = await res.json().catch(() => ({ code: 'GLEAN-9002', message: '请求失败' })); return
    }
    const reader = res.body!.getReader(); const dec = new TextDecoder('utf-8'); let buf = ''
    try {
      for (;;) {
        const { done, value } = await reader.read(); if (done) break
        buf += dec.decode(value, { stream: true })                       // 规则 ①：保留跨 chunk 残余
        let i: number
        while ((i = buf.search(/\r?\n\r?\n/)) >= 0) {                    // 规则 ②
          const raw = buf.slice(0, i); buf = buf.slice(i + (buf[i] === '\r' ? 4 : 2))
          const ev = parseFrame(raw); if (!ev) continue                  // 规则 ④：丢帧不丢流
          onEvent(ev)
          if (['done', 'error', 'need_clarify'].includes(ev.event)) { void reader.cancel(); return }
        }
      }
      if (state.value === 'streaming') state.value = 'failed'            // 断流不续传
    } catch { if (!ac.signal.aborted) state.value = 'failed' }
  }
  watch(state, (s) => { if (s === 'done' && jobId.value) pollJob(jobId.value) })
  onUnmounted(() => ac?.abort())                                         // 卸载即中断
  return { text, stage, state, meta, clarify, usage, jobId, error, open, abort: () => ac?.abort() }
}
```

```ts
// src/composables/useJobPolling.ts —— 1s 间隔，90s 上限，终态即停
export function useJobPolling() {
  const job = ref<AsyncJob | null>(null); const timedOut = ref(false)
  let timer: number | null = null
  const stop = () => { if (timer !== null) { clearInterval(timer); timer = null } }
  function start(jobId: number) {
    stop(); timedOut.value = false; const t0 = Date.now()
    timer = window.setInterval(async () => {
      if (Date.now() - t0 > 90_000) { stop(); timedOut.value = true; return }   // 超时不回滚解答
      try {
        const j = await apiFetch<AsyncJob>(`/jobs/${jobId}`); job.value = j
        if (j.status === 'done' || j.status === 'failed') stop()
      } catch { /* 单跳失败忽略，下一跳重试 */ }
    }, 1000)
  }
  onUnmounted(stop)
  return { job, timedOut, start, stop }
}
```

`need_clarify` 不跟 `done`，服务端已关流：用户回答必须**新发一次** `POST /api/sessions/{sessionId}/messages`，不是恢复旧流。

## 9. 批量解题队列（一页多题）

后端不维护跨请求队列（api-spec §0-10），队列状态机全在前端且不持久化，刷新后以 `solveState` 为唯一真相重建。

- 阶段：`idle` —「全部解答」→ `running`；队列耗尽 → `done`；`running` —「继续」— `paused` —「暂停后续」— 回 `running`（停在题边界，不打断当前流）。
- 题目：`pending` → `running` → `done`；`running` → `failed`（失败跳过，继续下一题）；任意态 → `skipped`（「跳过此题」）。

```ts
// src/composables/useSolveQueue.ts（关键伪代码）
type QState = 'pending' | 'running' | 'done' | 'failed' | 'skipped'
const phase = ref<'idle' | 'running' | 'paused' | 'done'>('idle')
const queue = ref<{ id: number; state: QState }[]>([])
let skipFlag = false
async function drive() {
  phase.value = 'running'
  for (const item of queue.value) {
    if (item.state === 'done' || item.state === 'skipped') continue   // 刷新恢复后不重跑
    if (skipFlag) {                                                    // 「跳过此题」
      skipFlag = false
      await apiFetch(`/questions/${item.id}/skip`, { method: 'POST', body: '{}' })
      item.state = 'skipped'; continue
    }
    while (phase.value === 'paused') await sleep(300)                  // 「暂停后续」
    item.state = 'running'
    try { await runOne(item.id); item.state = 'done' }                 // 复用 useSolveStream.open
    catch { item.state = 'failed' }                                    // 失败不中断整队
  }
  phase.value = 'done'
}
```

徽标四色：`pending` 灰、`running` 蓝、`done` 绿、`failed` 红、`skipped` 虚线灰；`running` 时「全部解答」变「暂停后续」，「跳过此题」只对当前项可点。

## 10. 图片三入口与压缩

| 入口 | 触发 | 关键实现 | `source` |
|---|---|---|---|
| 粘贴 | `document.addEventListener('paste')` | `e.clipboardData?.files` 取首张 `image/*`，无文件则忽略 | `PASTE` |
| 拖拽/选择 | `dragover` / `dragleave` / `drop` + `<input type="file" accept="image/*">` | `dragover` 加 `.is-dragover` 高亮并 `preventDefault()`；`drop` 取 `e.dataTransfer.files` | `UPLOAD` |
| 拍照 | `<input type="file" accept="image/*" capture="environment">` | 移动端唤起后置摄像头，PC 退化为文件选择 | `CAPTURE` |

三入口必须汇聚到同一个 `acceptImage(file)`，再统一压缩 → `POST /api/pages`（`multipart/form-data`：`file`、`source`、`subject?`、`hint?`，带 `Idempotency-Key`）。

| 压缩参数 | 确定值 |
|---|---|
| 长边上限 | **2000px**（服务端上限 4000px，前端留余量） |
| 质量 | JPEG **0.85**，超 10MB 再降到 **0.7** 重试一次 |
| 目标体积 | ≤ **10MB**，仍超则提示 `GLEAN-2002` |
| 方向 | `createImageBitmap(file, { imageOrientation: 'from-image' })` 保留 EXIF 方向 |

```ts
// src/utils/image.ts
export async function compressImage(file: File): Promise<Blob> {
  const bmp = await createImageBitmap(file, { imageOrientation: 'from-image' })  // 方向烘焙进像素
  const scale = Math.min(1, 2000 / Math.max(bmp.width, bmp.height))
  const canvas = document.createElement('canvas')
  canvas.width = Math.round(bmp.width * scale); canvas.height = Math.round(bmp.height * scale)
  canvas.getContext('2d')!.drawImage(bmp, 0, 0, canvas.width, canvas.height)
  const toBlob = (q: number) => new Promise<Blob | null>((r) => canvas.toBlob(r, 'image/jpeg', q))
  const blob = (await toBlob(0.85)) ?? (await toBlob(0.7)); bmp.close()
  if (!blob) throw new Error('图片压缩失败')
  if (blob.size > 10 * 1024 * 1024) throw new ApiError('GLEAN-2002', '图片过大，请裁剪后重试', null, '', 413)
  return blob
}
```

`toBlob('image/jpeg')` 会丢弃 EXIF，方向已在 `drawImage` 阶段烘焙，上传后无需再处理旋转。裁剪/框选的 `box` 用**相对比例**（0–1，api-spec §5.2），由 `offsetX / clientWidth` 换算。

## 11. 图片展示（鉴权 blob）

`GET /api/files/{kind}/{id}` 必须带 Bearer，`<img src>` 不可直连；流程固定 `fetch` → `blob` → `createObjectURL`，并在**替换或卸载**时 `revokeObjectURL`（否则内存泄漏）。

```ts
// src/composables/useAuthImage.ts
export function useAuthImage(src: Ref<string | null>) {
  const url = ref<string | null>(null); const expired = ref(false); const error = ref<string | null>(null)
  let current: string | null = null
  const release = () => { if (current) { URL.revokeObjectURL(current); current = null } }
  async function load() {
    release(); url.value = null; expired.value = false; error.value = null
    if (!src.value) return
    const res = await fetch(src.value, { headers: { Authorization: `Bearer ${auth.accessToken ?? ''}` } })
    if (!res.ok) {
      const p = await res.json().catch(() => ({}))
      if (p.code === 'GLEAN-2001' && p.details?.expired === true) expired.value = true
      else error.value = p.message ?? '图片加载失败'
      return
    }
    current = URL.createObjectURL(await res.blob()); url.value = current
  }
  watch(src, load, { immediate: true }); onUnmounted(release)
  return { url, expired, error, reload: load }
}
```

`expired=true` 时显示占位卡「原图已过期，题干仍可用」（PRD §4-M14），不显示红色错误。同一 `kind/id` 只请求一次，用 `Map<string, string>` 缓存 objectURL，`router.afterEach` 回收离开路由的条目。

## 12. 组件清单与契约

约定：组件**不发请求**，数据与命令由父级传入；`v-model` 只用于表单类；`emit` 用动词。

| 组件 | 成员 | 类型 | 必填 | 说明 |
|---|---|---|---|---|
| `QuestionCard` | prop `question` | `QuestionSummary` | ✓ | `GET /api/questions` 的 items 项 |
| | prop `queueState` | `'pending'\|'running'\|'done'\|'failed'\|'skipped' \| null` | | 非空显示队列徽标 |
| | prop `disabled` | `boolean` | | 队列运行时禁止单点 |
| | emit `solve` / `open` / `skip` | `(id: number) => void` | ✓ | `open` 跳 `/questions/:id` |
| `StreamingAnswer` | prop `text` | `string` | ✓ | `delta` 累计文本，内部补齐未闭合符号 |
| | prop `stage` | `'retrieving'\|'solving'\|'selfcheck' \| null` | | 骨架文案，不推百分比 |
| | prop `state` | `'idle'\|'streaming'\|'done'\|'failed'\|'clarify'` | ✓ | 决定光标与错误条 |
| | prop `quality` | `Quality \| null` | | `passed=false` 显示「结果未通过验算」 |
| | emit `retry` | `() => void` | | `GLEAN-3005` 后出现 |
| `ClarifyBubble` | prop `question` | `string` | ✓ | `need_clarify.question` 原文 |
| | prop `options` | `string[] \| null` | ✓ | 为 `null` 时只给输入框 |
| | emit `answer` | `(text: string) => void` | ✓ | 父级据此再发 `messages` |
| `SedimentEditor` | prop `sediment` | `Sediment` | ✓ | 完整对象（api-spec §5.5） |
| | prop `readonly` | `boolean` | | `confirmed` 仍可编辑但需带 `version` |
| | emit `save` | `(patch: SedimentPatch, version: number) => void` | ✓ | `PATCH /api/sediments/{sedimentId}` |
| | emit `confirm` / `reject` | `(version: number) => void` | ✓ | 两个动作分开，避免误触 |
| `GateReportList` | prop `report` | `GateReportItem[]` | ✓ | `{rule,result,reason}` 数组 |
| | prop `confidence` | `number \| null` | | 0–1，展示为百分比 |
| `LibraryTree` | prop `nodes` | `LibraryNode[]` | ✓ | 含 `knowledgePointId`/`code`/`level`/`source`/`sedimentCount`/`mastery`/`children` |
| | prop `unmountedCount` | `number` | ✓ | 底部「未挂载 N 条」 |
| | prop `selectedId` | `number \| null` | | 高亮 |
| | emit `select` / `openUnmounted` | `(id: number) => void` / `() => void` | ✓ | 点节点只换右侧，不改路由 |
| `CardEditor` | prop `mode` | `'create' \| 'edit' \| 'suggest'` | ✓ | `suggest` 预填 `POST /api/cards/suggest` 结果 |
| | prop `initial` | `CardDraft \| null` | | |
| | emit `submit` | `(draft: CardDraft) => void` | ✓ | `create`→`POST`，`edit`→`PATCH` |
| `ReviewItem` | prop `item` | `ReviewDueItem` | ✓ | 含 `imageAvailable`/`lastMastery` |
| | prop `submitting` | `boolean` | | 四档按钮全禁用 |
| | emit `grade` | `(result: ReviewResult) => void` | ✓ | `AGAIN\|HARD\|GOOD\|EASY` |
| | emit `ask` | `(text: string) => void` | | 卡内短上下文追问 |
| `ImageDropZone` | prop `disabled` / `uploading` | `boolean` | | `uploading` 时显示进度条 |
| | prop `progress` | `number` | | 0–100，四段映射见 §5.1 |
| | emit `picked` | `(file: File, source: 'PASTE'\|'UPLOAD'\|'CAPTURE') => void` | ✓ | 三入口统一出口 |
| `EmptyState` | prop `title` / `hint` | `string` | ✓ / | 标题、补充说明 |
| | prop `actionText` | `string` | | 有值才渲染主按钮 |
| | emit `action` | `() => void` | | |
| `ErrorState` | prop `code` | `string` | ✓ | `GLEAN-xxxx`，只展示不改写 |
| | prop `message` | `string` | ✓ | 后端 `message` 原样 |
| | prop `traceId` | `string` | | 可复制，`GLEAN-9002` 必显 |
| | emit `retry` | `() => void` | | |

### 12.1 Markdown 渲染最小集成

```ts
// src/utils/markdown.ts —— markdown-it + katex + highlight.js
import MarkdownIt from 'markdown-it'
import katex from 'katex'
import hljs from 'highlight.js'

const md = new MarkdownIt({ html: false, linkify: true, breaks: true,
  highlight: (code, lang) => (lang && hljs.getLanguage(lang))
    ? `<pre class="hljs"><code>${hljs.highlight(code, { language: lang }).value}</code></pre>` : '' })
const MATH = /\$\$([\s\S]+?)\$\$|\\\(([\s\S]+?)\\\)|\$([^$\n]+?)\$/g

export function renderMarkdown(src: string): string {
  const html = closeOpenMarks(src).replace(MATH, (raw, block, paren, inline) => {
    try { return katex.renderToString(block ?? paren ?? inline, { displayMode: !!block, throwOnError: false }) }
    catch { return raw }
  })
  return md.render(html)
}
```

`closeOpenMarks` 规则（确定值）：行内 `$`、`**`、反引号计数为奇数则末尾各补一个；`$$` 计数为奇数补 `$$`。公式渲染失败降级为原文，不抛错、不中断流。

## 13. 状态管理（Pinia）

| store | 内容 | 明确不放进 store |
|---|---|---|
| `auth` | `accessToken`、`refreshToken`（仅此项落 localStorage）、`me`、`profile`、`profileCompleted`、`openProfileDrawer` | 密码、用户名以外的身份信息（api-spec §5.1 禁止本地持久化） |
| `upload` | 当前 `pageId`、`questions[]`、`phase`、队列 `queue[]` 与 `phase` | 题目正文缓存、分页列表 |
| `library` | `tree`（含 `unmountedCount`）、`selectedKnowledgePointId`、筛选条件 | 沉淀列表本身 |
| `review` | `sessionId`、`itemCount`、`doneCount`、当前索引 | 题目列表、统计图数据 |

列表一律「本地组件态 + 分页 composable」：`usePagedList<T>(fetcher)` 暴露 `items / page / hasNext / loading / error / loadMore() / reset()`，`page` 从 **1** 起，`size` 默认 20、上限 100（api-spec §2.5）。依赖方向固定：`request.ts` 只 import `auth`，`auth` 不 import `request.ts`（避免循环依赖），`auth` 通过 `apiFetch` 的薄包装发请求。

## 14. 断点与布局

| 断点 | 布局 | 说明 |
|---|---|---|
| ≥1440px | 三栏：侧栏 240px + 主区 + 右侧上下文 320px | **验收宽度**，工作台与解题页按此设计 |
| 1024–1439px | 两栏：侧栏折叠为 64px 图标条 | 主区不小于 720px |
| 768–1023px | 单列，侧栏变抽屉（`Esc` 关闭） | 只保证可用 |
| <768px | 单列，主区 padding 16px | 不做移动专项，但不得横向滚动 |

侧栏折叠：折叠态只显示图标 + `title`，当前路由项保持高亮；状态存 `localStorage['glean.sidebarCollapsed']`，不进 store。键盘与读屏（一期必做）：① Tab 顺序 = 视觉顺序（侧栏 → 标题 → 主操作 → 内容），禁止 `tabindex > 0`；② 路由切换后焦点落到 `<h1 tabindex="-1">`，立即播报页名；③ 流式容器 `aria-live="polite"` + 流式中 `aria-busy="true"`，`StreamingAnswer` 内部节流播报（每 800ms 或累计 40 字合并一次），避免逐帧刷屏；④ 抽屉/对话框做焦点陷阱，`Esc` 关闭并归还焦点到触发元素；⑤ 纯图标按钮必须有 `aria-label`，状态变化用 `role="status"`，除 `GLEAN-9002` 外不抢焦点。

## 15. 文案与禁词

所有用户可见中文集中在 `src/utils/copy.ts`，组件内不写裸中文字面量（Element Plus 内置文案除外）。禁词是 PRD §8.4 AC-13「禁词为零」的工程化落地——本产品不做任何效果承诺。

| 类别 | 禁词 | 替代表述 |
|---|---|---|
| 效果承诺 | 保证、一定、百分百、稳过、必考、包你会、押题命中、原题命中 | 帮你、通常会、可作为参考 |
| 能力夸大 | 全能、覆盖所有学科、任何题都能解 | 支持数学与网络方向、常见题型 |
| 虚假确定 | 绝对正确、零错误 | 已通过三重自检、结果未通过验算 |

| 键（`copy.*`） | 一期文案 |
|---|---|
| `emptyWorkbench` | 粘贴或拖入一张题目截图开始 |
| `parsing` | 正在读题… |
| `sedimentDone` | 已收进你的知识库，期末可直接复习这张卡 |
| `sedimentTimeout` | 处理超时，解答已保留，可稍后在个人库再看看 |
| `reviewEmpty` | 还没有可复习的内容，先去解一道题 |
| `imageExpired` | 原图已过期，题干仍可用 |
| `networkError` | 网络有点问题，请稍后再试 |

禁词数组 `FORBIDDEN`（与上表逐字一致）同样从 `copy.ts` 导出，供校验脚本引用，不在组件里内联。

校验脚本 `pnpm check:copy`（`scripts/check-copy.mjs`，零依赖）：① 递归扫 `src/**/*.vue` 与 `src/**/*.ts`，跳过 `src/utils/copy.ts` 自身；② 正则 `/['"\`]([^'"\`\n]*[\u4e00-\u9fa5][^'"\`\n]*)['"\`]/g` 提取中文字面量，跳过带 `copy-ignore` 注释的行；③ 逐条匹配 `FORBIDDEN`，命中输出 `文件:行 命中词` 并 `process.exitCode = 1`；④ 挂到 `pnpm lint` 前置（`"check:copy": "node scripts/check-copy.mjs"`）。

## 16. 本地开发

```bash
# .env.local（不进版本库）
VITE_API_BASE=/api
VITE_USE_MOCK=false      # true 时走 mock/server.mjs
```

```ts
// vite.config.ts
import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'
import { fileURLToPath, URL } from 'node:url'

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), 'VITE_')
  const target = env.VITE_USE_MOCK === 'true' ? 'http://localhost:5174' : 'http://localhost:8080'
  return { plugins: [vue()],
    resolve: { alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) } },
    server: { port: 5173, proxy: { '/api': { target, changeOrigin: true, ws: false } } } }
})
```

| 命令 | 作用 |
|---|---|
| `pnpm dev` | 前端 5173，`/api` 代理到 `http://localhost:8080` |
| `pnpm dev:mock` | 先 `node mock/server.mjs`（5174）再起 5173，配合 `VITE_USE_MOCK=true` |
| `pnpm build` | `vue-tsc --noEmit && vite build` |
| `pnpm check:copy` | 禁词扫描（§15） |

Mock 必须逐字复制 api-spec §9 的 fixtures 结构（`items`、`hasNext`、错误包全键）；SSE 模拟按 api-spec §6.6 帧序列发帧，间隔随 §16.1 档位（`fast` 120ms），用于验证解析器与中断。切真实后端只改 `.env.local`，代码零改动。

### 16.1 mock 延迟档位与错误注入开关

与 `api-spec §9` 的关系：**§9 定「怎么假」，本节定「假到什么程度才敢用」**。`mock/server.mjs` 只读环境变量与请求侧开关，不读业务代码。

| 档位 | 首帧延迟 | SSE 帧间隔 | 用途 |
|---|---|---|---|
| `fast` | 0.5s | 120ms | 日常开发、批量截图与视觉校对 |
| `normal`（默认） | 3s | 300ms | 联调与验收主档位 |
| `slow` | 8s | 600ms | **验证「等待 8 秒用户是否还想等」**——这是 mock 唯一的真实价值之一 |

```powershell
$env:MOCK_DELAY='slow'; pnpm dev:mock     # PowerShell；cmd 下用 set MOCK_DELAY=slow
```

`slow` 档必须实机走一遍工作台与解题页：骨架是否在 3s 内出现、`中断` 是否始终可点、「继续等待 / 换一题」是否在 8s 后出现。首帧延迟指 `POST /api/.../solve` 到第一个 SSE 帧的间隔，不是 HTTP 响应时间。

| 注入开关 | 写法 | mock 行为 |
|---|---|---|
| 单码注入 | `?inject=GLEAN-3003` 或请求头 `X-Mock-Error: GLEAN-3003` | 按 `api-spec §7` 返回标准错误包 `{code,message,details,traceId}` |
| 挂起 | `inject=timeout` | 请求挂起 30s 后断开（走 `AbortController` 之外的网络失败路径） |
| 断流 | `inject=stream-abort` | SSE 发到第 3 个 `delta` 后直接断流，**不发 `done` / `error`** |
| 慢后错 | `inject=slow-then-error` | 先慢 8s，再吐 `GLEAN-3004` |

两条通道必须都能注入：**SSE 通道**的错误按 `api-spec §6.3` 的**错误帧**（`event: error`、`data: {code,message}`）下发，HTTP 状态仍是 `200`；**HTTP 层**的错误按统一错误包下发，非 2xx。只做其中一条不算覆盖——`GLEAN-3004` 在流内、`GLEAN-3003` 在流外，前端处置完全不同（前者给「重试」，后者倒计时）。

注入开关**只存在于 URL、请求头与环境变量**，业务代码零感知：`request.ts` 与 `useSolveStream.ts` 不需要知道当前是真是假，组件里不得出现 `if (mock)`（铁律 9）。注入结果可用 `X-Mock-Trace: 1` 在 devtools 里确认命中，不进生产构建。

`mock/fixtures/images/` 放 **3–5 张真实题目截图**（数学 2 张含分式与公式、网络 1 张含拓扑图、1 张竖拍带 EXIF 旋转），用于验证 canvas 压缩后长边 ≤2000px、`<input capture>` 唤起、以及 `objectURL` 释放；**不要纯色占位图**，纯色图暴露不了压缩失真与公式渲染问题。fixture 命名 `<subject>-<序号>.jpg`（如 `math-01.jpg`），与 `pages.json` 的 `fileKey` 对应。

验收时按下表逐条点一遍，每条都能在 30 秒内复现：

| 错误码 | 触发方式 | 前端期望动作 |
|---|---|---|
| `GLEAN-1002` | 把 `localStorage['glean.accessToken']` 改成过期值，再点任意列表 | 静默 `POST /api/auth/refresh` 并重放原请求，用户无感；并发 3 个请求只刷新 1 次 |
| `GLEAN-2005` | `POST /api/pages` 带 `inject=GLEAN-2005` | 提示「已识别 N 题，超过 10 题上限，请框选前 10 题」，仍展示已识别题目，不整页报错 |
| `GLEAN-3003` | `?inject=GLEAN-3003` | 显示「操作太频繁，请 N 秒后再试」并按 `details.retryAfter`（无则 5s）倒计时，**界面不整体禁用** |
| `GLEAN-3005` | `inject=slow-then-error`（流内 `error` 帧）或 `inject=GLEAN-3005` | 保留已收 `delta`，气泡标「解答未完成」并给「重试」按钮，重试发新请求。**`slow-then-error` 只许发 `GLEAN-3005`（上游超时）**；`GLEAN-3004`（指代不明）走 `need_clarify` 事件、不是 `error` 帧（CI-09） |
| `GLEAN-4002` | `PATCH /api/sediments/{sedimentId}` 带 `inject=GLEAN-4002`（非法状态迁移，409） | 局部提示「当前状态不可这样操作」+ 按钮置灰，**不进全屏错误页**。注意：**「闸门未过 → 落待定」不是错误**，它是 `201/200` + `sediment.status="pending"`，用 fixture `mock/fixtures/sediments-pending.json` 覆盖，**不要用 `GLEAN-4002` 注入**（CI-10、api-spec §7.4） |
| `GLEAN-9001` | 任意 GET 带 `inject=GLEAN-9001` | 全屏 `ErrorState`：`message` 原样 + `traceId` 可复制 + 「重试」按钮 |

## 17. 验收清单（前端侧，人工可验）

**M1 能发题、能出解**（api-spec §8）

- [ ] 上传含 3 道数学题的截图 → 列表 3 条，`orderIndex` 为 0/1/2，题干含 `$...$` 且公式渲染正确。
- [ ] 三个入口（`Ctrl+V` / 拖拽 / 拍照）都能出题，`source` 分别为 `PASTE`/`UPLOAD`/`CAPTURE`。
- [ ] 点「解答」→ 依次出现 `retrieving`/`solving`/`selfcheck` 骨架，文本逐段出现且含跨 chunk 的 `**`、`$` 时不错乱。
- [ ] `done` 后气泡置 `done`，`usage.tokensIn/tokensOut` 有值，沉淀状态条从「抽取中」转终态。
- [ ] 点「中断」→ 流立即停止，切页无残留定时器、无控制台报错（`onUnmounted` 生效）。
- [ ] 刷新解题页 → `done` 的题不重跑，`running` 的题显示「继续」而非自动重发。
- [ ] access 过期时并发 3 个请求 → 只发生 **1 次** `POST /api/auth/refresh`，三请求均成功重放。
- [ ] 未登录访问 `/workbench` → 跳 `/login?redirect=/workbench`，登录后回跳。

**M2 能沉淀、能维护**

- [ ] 解答完成 ≤90s 内个人库出现该沉淀；轮询恰 1s 一次，90s 后停止并显示超时文案。
- [ ] 闸门未过（`status=draft`）只出现在待定区，正式库列表不出现。
- [ ] 改错因保存后 `errorCauseSource` 变 `USER_EDIT`，重开不回退为 `SYSTEM_GUESS`。
- [ ] 版本冲突（`GLEAN-9003`）→ 自动重拉后提示重试，用户已输内容不丢。
- [ ] 卡片只显示引用；删除卡片后 `GET /api/sediments/{sedimentId}` 仍能取到沉淀。
- [ ] 加第 4 个 `TYPICAL` → 展示 `details.reason` 且只允许 `DETAIL`。
- [ ] 公共骨架节点 `sedimentCount=0` 仍可见、不可编辑，掌握度显示「陌生」。
- [ ] 引用已下架知识点 → `GLEAN-6001` 显示「未挂载」态，不弹红色错误。

**M3 能复习、能追溯**

- [ ] 确认沉淀后 `GET /api/reviews/due` 出现该复习项，`dueAt` 为次日。
- [ ] 提交四档自评 → `dueAt`/`intervalDays` 变化与响应一致，结果页显示 `doneCount/itemCount`。
- [ ] `imageAvailable=false` → 不发图片请求，显示「原图已过期，题干仍可用」，题干与方法完整。
- [ ] 零沉淀用户进 `/review` → 空态「去解题」，控制台无 4xx。
- [ ] 打开「来源」面板列出 `sources[]`，`used=true/false` 视觉可区分。
- [ ] 导出 `json` 与 `md` 均能下载，文件名含日期，内容不含原图。
- [ ] `pnpm check:copy` 返回 0 命中。

## 18. 常见坑

| 坑 | 现象 | 处置 |
|---|---|---|
| SSE 帧跨 chunk 断裂 | 偶发解析失败，`delta` 少一段 | `TextDecoder(..., {stream:true})` + 字符串缓冲，不完整尾部不切帧（§8 规则 ①②） |
| `\r\n` 兼容 | 本地 mock 正常，线上整帧解析为空 | 切帧用 `/\r?\n\r?\n/`，行解析用 `split(/\r?\n/)`；切片偏移按末字符是否 `\r` 取 4/2 |
| 误用 `EventSource` | 无法带 `Authorization`、无法 POST → 401/405 | 只用 `fetch` + `ReadableStream`（api-spec §6.1 `EventSource` 不支持自定义头与请求体） |
| 图片 blob 泄漏 | 长时间浏览后内存持续上涨 | 替换与卸载都 `revokeObjectURL`；统一走 `useAuthImage`，禁止页面裸调 |
| 解构 props 丢响应式 | `const { question } = props` 后父级更新不刷新 | 直接读 `props.question` 或用 `toRef(props,'question')`，不解构 `defineProps` 结果 |
| `ElMessage` 重复弹出 | 批量操作刷出十几条 | 统一 `utils/toast.ts`：同 `code` 300ms 内只弹一次 + `ElMessage` 的 `grouping` |
| 刷新丢流无法恢复 | 回来只见半截答案，状态仍 `running` | 断流不续传（api-spec §6.5）；按 `solveState` 渲染，`running` 给「继续」（`POST /api/questions/{questionId}/retry`）或「跳过」 |
| Token 过期刷新风暴 | 挂载时 10 个请求同时 1002 → 多次 refresh，后续 `GLEAN-1005` | 单飞共享同一 Promise（§6）；刷新失败只跳一次登录 |
| 上传进度造假 | 进度条卡 70% 再跳 100% | 按四段映射（§5.1），只有压缩段是真实百分比 |
| `enum` 与 JSON 字面量不对齐 | `enum Subject { MATH }` 比较屡屡失败 | 用联合字面量类型，禁用 `enum`（§7） |
