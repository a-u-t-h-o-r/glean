#!/usr/bin/env node
/**
 * Glean mock 服务（api-spec §9 / frontend-guide §16）
 * - 零第三方依赖，只用 node:http
 * - 端口 5174（MOCK_PORT 可覆盖），Vite 5173 把 /api 代理过来
 * - 延迟档位 MOCK_DELAY=fast|normal|slow（frontend-guide §16.1）
 * - 错误注入：?inject=GLEAN-xxxx / X-Mock-Error；timeout / stream-abort / slow-then-error / need_clarify / parse-fail
 * - 命中确认：请求头 X-Mock-Trace: 1 → 响应头 X-Mock-Trace 回显
 * 业务代码不得感知 mock：全部通过 HTTP 契约这一层。
 */
import { createServer } from 'node:http'
import { readFileSync } from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import { randomUUID } from 'node:crypto'

const here = path.dirname(fileURLToPath(import.meta.url))
const readFixture = (name) => JSON.parse(readFileSync(path.join(here, 'fixtures', name), 'utf8'))

const PORT = Number(process.env.MOCK_PORT || 5174)
const TIERS = {
  fast: { first: 500, frame: 120 },
  normal: { first: 3000, frame: 300 },
  slow: { first: 8000, frame: 600 },
}
const TIER_NAME = (process.env.MOCK_DELAY || 'normal').toLowerCase()
const TIER = TIERS[TIER_NAME] || TIERS.normal
const ERRORS = readFixture('errors.json')
const STREAM_ONLY = new Set(['GLEAN-3004', 'GLEAN-3005', 'GLEAN-3006', 'GLEAN-3007', 'GLEAN-3008'])
/** 201 软降级码：只有上传接口会自己发这种正常体，其余端点见到就忽略注入 */
const SOFT_DEGRADE = new Set(['GLEAN-2003', 'GLEAN-2005'])
const IDEMPOTENCY_TTL_MS = 30 * 60 * 1000

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms))
const nowIso = () => new Date().toISOString().replace('Z', '+08:00')
const traceId = () => randomUUID().replace(/-/g, '').slice(0, 12)

/** ---------------- 状态 ---------------- */
const authFixture = readFixture('auth.json')

const state = {
  user: {
    id: 1,
    username: authFixture.credentials.username,
    password: authFixture.credentials.password,
    displayName: authFixture.me.displayName,
    profile: authFixture.me.profile,
    profileCompleted: true,
    createdAt: authFixture.me.createdAt,
  },
  access: new Map(),
  refresh: new Map(),
  pages: new Map(),
  questions: new Map(),
  sessions: new Map(),
  messages: new Map(),
  sediments: new Map(),
  cards: new Map(),
  reviewItems: new Map(),
  reviewSessions: new Map(),
  jobs: new Map(),
  idempotency: new Map(),
  injectHits: new Map(),
  ids: { page: 100, question: 200, session: 300, message: 400, sediment: 500, card: 600, job: 700 },
}

const nextId = (kind) => ++state.ids[kind]

function seed() {
  const pageMulti = readFixture('page-multi.json')
  const pending = readFixture('sediments-pending.json')
  const cards = readFixture('cards.json')
  const reviewItems = readFixture('reviews-due.json')

  const questions = pageMulti.questions.map((q) => ({
    ...q,
    pageId: pageMulti.pageId,
    stemBlocks: [],
    errorMessage: null,
    createSource: 'AUTO_SPLIT',
    mergedFrom: null,
    latestSessionId: null,
    sedimentId: null,
    createdAt: nowIso(),
  }))
  state.pages.set(pageMulti.pageId, {
    pageId: pageMulti.pageId,
    status: pageMulti.status,
    source: pageMulti.source,
    imageWidth: pageMulti.imageWidth,
    imageHeight: pageMulti.imageHeight,
    questionCount: pageMulti.questionCount,
    detectNote: pageMulti.detectNote,
    questionIds: questions.map((q) => q.id),
    createdAt: nowIso(),
  })
  for (const q of questions) state.questions.set(q.id, q)

  for (const item of pending.items) {
    state.sediments.set(item.id, {
      id: item.id,
      subject: 'MATH',
      stemMd: item.stemMd,
      methodMd: null,
      pitfallsMd: null,
      errorCauseMd: null,
      errorCauseSource: 'SYSTEM_GUESS',
      solutionMd: '## 解法\n\n等价无穷小替换后可直接得到结果。',
      status: item.status,
      confidence: item.confidence,
      knowledgePointIds: [101],
      gateReport: item.gateReport,
      version: 1,
      createdAt: nowIso(),
      updatedAt: nowIso(),
    })
  }

  for (const card of cards.items) {
    state.cards.set(card.id, {
      ...card,
      summaryMd: '把这些陷阱放在一起对照看。',
      items: [
        { sedimentId: 6, role: 'TYPICAL', orderIndex: 0, stemMd: '', methodMd: '', status: 'confirmed' },
        { sedimentId: 7, role: 'VARIANT', orderIndex: 1, stemMd: '', methodMd: '', status: 'confirmed' },
      ],
    })
  }

  for (const item of reviewItems.items) state.reviewItems.set(item.reviewItemId, { ...item, result: null })
  state.reviewMeta = { totalDue: reviewItems.totalDue, streakDays: 3 }
}

seed()

/** ---------------- 基础工具 ---------------- */
function corsHeaders() {
  return {
    'Access-Control-Allow-Origin': '*',
    'Access-Control-Allow-Methods': 'GET,POST,PATCH,DELETE,OPTIONS',
    'Access-Control-Allow-Headers': 'content-type,authorization,idempotency-key,x-mock-error,x-mock-trace',
    'Access-Control-Expose-Headers': 'retry-after,x-mock-trace',
  }
}

function sendJson(res, status, body, extra = {}) {
  const payload = JSON.stringify(body)
  res.writeHead(status, {
    'Content-Type': 'application/json; charset=utf-8',
    'Content-Length': Buffer.byteLength(payload),
    ...corsHeaders(),
    ...extra,
  })
  res.end(payload)
}

function sendEmpty(res, status = 204) {
  res.writeHead(status, corsHeaders())
  res.end()
}

function sendError(res, code, extraDetails) {
  const entry = ERRORS[code] || { status: 500, message: '未预期的 mock 错误' }
  const details = extraDetails ?? entry.details ?? null
  const headers = {}
  if (code === 'GLEAN-3003' || code === 'GLEAN-9004') {
    headers['Retry-After'] = String(details?.retryAfter ?? 5)
  }
  sendJson(res, entry.status, { code, message: entry.message, details, traceId: traceId() }, headers)
}

function readBody(req) {
  return new Promise((resolve, reject) => {
    const chunks = []
    req.on('data', (chunk) => chunks.push(chunk))
    req.on('end', () => resolve(Buffer.concat(chunks)))
    req.on('error', reject)
  })
}

async function readJson(req) {
  const buf = await readBody(req)
  if (!buf.length) return {}
  try {
    return JSON.parse(buf.toString('utf8'))
  } catch {
    return {}
  }
}

/** multipart/form-data：只需要文本字段，二进制直接丢弃 */
function parseMultipart(buf, boundary) {
  const fields = {}
  const raw = buf.toString('latin1')
  for (const part of raw.split(`--${boundary}`)) {
    const headerEnd = part.indexOf('\r\n\r\n')
    if (headerEnd === -1) continue
    const headerText = part.slice(0, headerEnd)
    const nameMatch = /name="([^"]+)"/.exec(headerText)
    if (!nameMatch) continue
    const fileMatch = /filename="([^"]*)"/.exec(headerText)
    let value = part.slice(headerEnd + 4)
    if (value.endsWith('\r\n')) value = value.slice(0, -2)
    const decoded = Buffer.from(value, 'latin1')
    fields[nameMatch[1]] = fileMatch
      ? { filename: fileMatch[1], size: decoded.length }
      : decoded.toString('utf8')
  }
  return fields
}

function issueTokens() {
  const accessToken = `mock-access-${randomUUID()}`
  const refreshToken = `mock-refresh-${randomUUID()}`
  state.access.set(accessToken, { userId: state.user.id, expiresAt: Date.now() + 2 * 60 * 60 * 1000 })
  state.refresh.set(refreshToken, { userId: state.user.id })
  return { accessToken, refreshToken, expiresIn: 7200 }
}

/** 返回 null 表示已响应错误；否则返回 token */
function authenticate(req, res) {
  const header = req.headers.authorization || ''
  const token = header.startsWith('Bearer ') ? header.slice(7) : ''
  if (!token) {
    sendError(res, 'GLEAN-1001')
    return null
  }
  const record = state.access.get(token)
  if (!record || token.includes('expired') || record.expiresAt < Date.now()) {
    sendError(res, 'GLEAN-1002')
    return null
  }
  return token
}

function meBody() {
  return {
    id: state.user.id,
    username: state.user.username,
    displayName: state.user.displayName,
    profile: state.user.profile,
    profileCompleted: state.user.profileCompleted,
    createdAt: state.user.createdAt,
  }
}

function pageBody(page, withReplayed = false) {
  const questions = page.questionIds
    .map((id) => state.questions.get(id))
    .filter((q) => q && !q.deletedAt)
    .sort((a, b) => a.orderIndex - b.orderIndex)
    .map((q) => ({
      id: q.id,
      orderIndex: q.orderIndex,
      subject: q.subject,
      stemMd: q.stemMd,
      stemBlocks: q.stemBlocks ?? [],
      solveState: q.solveState,
    }))
  const body = {
    pageId: page.pageId,
    status: page.status,
    source: page.source,
    imageWidth: page.imageWidth,
    imageHeight: page.imageHeight,
    questionCount: questions.length,
    detectNote: page.detectNote,
    questions,
  }
  if (withReplayed) body.replayed = false
  return body
}

function questionBody(q) {
  return {
    id: q.id,
    pageId: q.pageId,
    orderIndex: q.orderIndex,
    subject: q.subject,
    stemMd: q.stemMd,
    stemBlocks: q.stemBlocks ?? [],
    solveState: q.solveState,
    errorMessage: q.errorMessage ?? null,
    createSource: q.createSource ?? 'AUTO_SPLIT',
    mergedFrom: q.mergedFrom ?? null,
    latestSessionId: q.latestSessionId ?? null,
    sedimentId: q.sedimentId ?? null,
    createdAt: q.createdAt ?? nowIso(),
  }
}

function paged(items, page, size, total) {
  return { items, page, size, total: total ?? items.length, hasNext: page * size < (total ?? items.length) }
}

function queryInt(url, key, fallback) {
  const raw = Number(url.searchParams.get(key))
  return Number.isFinite(raw) && raw > 0 ? Math.floor(raw) : fallback
}

/** ---------------- 注入 ---------------- */
function getInject(req, url) {
  const fromQuery = url.searchParams.get('inject')
  const fromHeader = req.headers['x-mock-error']
  return (fromQuery || fromHeader || '').trim() || null
}

function markTrace(req, res, inject) {
  if (req.headers['x-mock-trace'] === '1') res.setHeader('X-Mock-Trace', inject ? `inject=${inject}` : 'none')
}

/**
 * 注入归属（frontend-guide §16.1 的 UI 走查用法）：`?inject=` 会随页面 URL 透传到该页
 * 发出的所有接口，若不加区分，`inject=GLEAN-3003` 会把登录、角标也一并打回 429。
 * 因此 GLEAN-xxxx 只在其「所属端点族」命中，其余端点照常返回；9xx（服务端通用）不限。
 */
const INJECT_FAMILY = [
  { prefix: 'GLEAN-1', owns: (pathname) => pathname.startsWith('/api/auth') },
  {
    prefix: 'GLEAN-2',
    owns: (pathname) => pathname.startsWith('/api/pages') || pathname.startsWith('/api/questions'),
  },
  { prefix: 'GLEAN-3', owns: (pathname) => /\/(solve|messages|retry|skip)$/.test(pathname) },
  { prefix: 'GLEAN-4', owns: (pathname) => pathname.startsWith('/api/sediments') },
  { prefix: 'GLEAN-5', owns: (pathname) => pathname.startsWith('/api/reviews') },
  { prefix: 'GLEAN-6', owns: (pathname) => pathname.startsWith('/api/cards') },
]

function injectOwns(inject, pathname) {
  if (!/^GLEAN-\d{4}$/.test(inject)) return true
  const rule = INJECT_FAMILY.find((item) => inject.startsWith(item.prefix))
  return !rule || rule.owns(pathname)
}

/** HTTP 层注入：返回 true 表示已经响应 */
async function applyHttpInject(req, res, inject) {
  if (!inject) return false
  if (!injectOwns(inject, new URL(req.url, 'http://mock').pathname)) return false

  if (inject === 'timeout') {
    await sleep(30000)
    if (!res.writableEnded) {
      req.destroy()
    }
    return true
  }

  if (inject === 'slow-then-error' && !STREAM_ONLY.has(inject)) {
    await sleep(TIER.first)
    sendError(res, 'GLEAN-3005')
    return true
  }

  if (SOFT_DEGRADE.has(inject)) return false

  if (/^GLEAN-\d{4}$/.test(inject) && !STREAM_ONLY.has(inject)) {
    if (inject === 'GLEAN-1002') {
      // 单飞刷新专测：同一条请求路径奇数次命中 1002，偶数次放行，
      // 这样「刷新 + 重放」能走通，而并发 3 个请求只触发 1 次刷新也仍然可验。
      const key = `${req.method} ${new URL(req.url, 'http://mock').pathname}`
      const hits = (state.injectHits.get(key) || 0) + 1
      state.injectHits.set(key, hits)
      if (hits % 2 === 1) {
        sendError(res, 'GLEAN-1002')
        return true
      }
      return false
    }
    sendError(res, inject)
    return true
  }

  return false
}

/** ---------------- SSE ---------------- */
const SOLVE_CHUNKS = [
  '## 思路\n\n',
  '这是 $\\dfrac{0}{0}$ 型极限，先尝试直接代入：',
  '分子分母在 $x\\to 0$ 时都趋于 $0$，',
  '所以可以走等价无穷小或洛必达。\n\n',
  '## 步骤\n\n',
  '1. 由等价无穷小 $\\sin x \\sim x$（$x\\to 0$），得 $\\dfrac{\\sin x}{x}\\to 1$。\n',
  '2. 也可用洛必达：$\\lim\\limits_{x\\to0}\\dfrac{\\sin x}{x}=\\lim\\limits_{x\\to0}\\dfrac{\\cos x}{1}=1$。\n\n',
  '## 结论\n\n',
  '原极限为 $1$。',
]

const FOLLOWUP_CHUNKS = [
  '可以直接代入，',
  '因为这一步的极限已经化成了 $\\dfrac{0}{0}$ 型，',
  '分子分母都在 $x\\to0$ 处连续且可导。',
]

/** 定积分模板：∫₀¹ x² dx */
const SOLVE_CHUNKS_INTEGRAL = [
  '## 思路\n\n',
  '被积函数 $x^2$ 是幂函数，直接用牛顿-莱布尼茨公式：',
  '先求原函数 $F(x)=\\dfrac{x^3}{3}$，再代入上下限相减。\n\n',
  '## 步骤\n\n',
  '1. 求原函数：$\\displaystyle\\int x^2\\,dx=\\dfrac{x^3}{3}+C$。\n',
  '2. 代入上下限：$\\displaystyle\\int_0^1 x^2\\,dx=\\left.\\dfrac{x^3}{3}\\right|_0^1=\\dfrac{1}{3}-0$。\n\n',
  '## 结论\n\n',
  '原积分为 $\\dfrac{1}{3}$。',
]

/** 数列模板：aₙ = (1 + 1/n)ⁿ 是否收敛 */
const SOLVE_CHUNKS_SERIES = [
  '## 思路\n\n',
  '先看单调性，再看有没有上界：单调有界数列必收敛。\n\n',
  '## 步骤\n\n',
  '1. 由二项式展开，$a_n=\\left(1+\\dfrac{1}{n}\\right)^n$ 关于 $n$ 单调递增。\n',
  '2. 同时 $a_n<\\displaystyle\\sum_{k=0}^{n}\\dfrac{1}{k!}<3$，有上界。\n',
  '3. 因此 $\\lim\\limits_{n\\to\\infty}a_n=e$。\n\n',
  '## 结论\n\n',
  '数列收敛，极限为 $e$。',
]

/** 按题干挑一套解答模板，避免三道题显示同一份答案 */
function solveKindOf(question) {
  const stem = question?.stemMd ?? ''
  if (/\\int|∫/.test(stem)) return 'integral'
  if (/\\sum|∑|a_\{?n\}?/.test(stem)) return 'series'
  return 'limit'
}

function solveChunksFor(question) {
  const kind = solveKindOf(question)
  if (kind === 'integral') return SOLVE_CHUNKS_INTEGRAL
  if (kind === 'series') return SOLVE_CHUNKS_SERIES
  return SOLVE_CHUNKS
}

const SOLVE_METHOD = {
  limit: '等价无穷小替换',
  integral: '牛顿-莱布尼茨公式',
  series: '单调有界准则',
}

function startStream(res) {
  res.writeHead(200, {
    'Content-Type': 'text/event-stream; charset=utf-8',
    'Cache-Control': 'no-cache',
    Connection: 'keep-alive',
    'X-Accel-Buffering': 'no',
    ...corsHeaders(),
  })
  // 立刻把响应头推给客户端：否则浏览器要等到第一帧才知道流已经开始（§6.4 首字节前错误/之后流内错误的区分也依赖这一点）
  if (typeof res.flushHeaders === 'function') res.flushHeaders()
}

function sendFrame(res, event, data) {
  if (res.writableEnded) return
  res.write(`event: ${event}\ndata: ${JSON.stringify(data)}\n\n`)
}

async function sleepOrStop(req, res, ms) {
  const deadline = Date.now() + ms
  while (Date.now() < deadline) {
    // 注意：不能用 req.destroyed 判断客户端断开 —— 请求体读完后 IncomingMessage
    // 会自动 destroy 自己，导致流刚开始就误判为「对方已走」。以响应侧为准。
    if (res.writableEnded || res.destroyed || !res.writable) return false
    await sleep(Math.min(50, Math.max(1, deadline - Date.now())))
  }
  return !res.writableEnded && !res.destroyed
}

/**
 * 帧序列严格照 api-spec §6.6：meta → status×2 → delta…（中间一次 ping）→ status selfcheck → done
 */
async function runStream(req, res, opts) {
  const { sessionId, messageId, questionId, intent, chunks, inject } = opts
  startStream(res)

  if (!(await sleepOrStop(req, res, TIER.first))) return

  if (inject === 'slow-then-error') {
    if (!(await sleepOrStop(req, res, TIER.first))) return
    sendFrame(res, 'error', { code: 'GLEAN-3005', message: ERRORS['GLEAN-3005'].message })
    res.end()
    return
  }

  sendFrame(res, 'meta', { sessionId, messageId, questionId, intent })
  if (!(await sleepOrStop(req, res, TIER.frame))) return

  if (inject === 'need_clarify') {
    sendFrame(res, 'need_clarify', {
      question: '你说的是第 2 题的哪一步？',
      options: ['求导那步', '代入那步'],
    })
    res.end()
    return
  }

  sendFrame(res, 'status', { stage: 'retrieving' })
  if (!(await sleepOrStop(req, res, TIER.frame))) return
  sendFrame(res, 'status', { stage: 'solving' })
  if (!(await sleepOrStop(req, res, TIER.frame))) return

  let sent = 0
  for (const text of chunks) {
    if (!(await sleepOrStop(req, res, TIER.frame))) return
    if (inject === 'stream-abort' && sent === 3) {
      // 模拟网络中断：不发 done/error，直接掐断连接
      res.destroy()
      return
    }
    if (STREAM_ONLY.has(inject) && inject !== 'GLEAN-3008' && sent === 3) {
      sendFrame(res, 'error', { code: inject, message: ERRORS[inject].message })
      res.end()
      return
    }
    sendFrame(res, 'delta', { text })
    sent += 1
    if (sent === 4) {
      res.write(': ping\n\n')
    }
  }

  if (!(await sleepOrStop(req, res, TIER.frame))) return
  sendFrame(res, 'status', { stage: 'selfcheck' })
  if (!(await sleepOrStop(req, res, TIER.frame))) return
  sendFrame(res, 'done', {
    messageId,
    usage: { tokensIn: 1200, tokensOut: 380 },
    jobId: intent === 'CHAT' ? null : nextId('job'),
  })
  res.end()
}

/** ---------------- 路由 ---------------- */
const routes = []
const route = (method, pattern, handler) => routes.push({ method, pattern, handler })

/* --- 认证 5 个 --- */
route('POST', /^\/api\/auth\/register$/, async (req, res) => {
  const body = await readJson(req)
  const problems = {}
  if (typeof body.username !== 'string' || body.username.length < 3 || body.username.length > 50) {
    problems.username = '长度需在 3–50 之间'
  }
  if (typeof body.password !== 'string' || body.password.length < 8) {
    problems.password = '至少 8 个字符'
  }
  if (Object.keys(problems).length) return sendError(res, 'GLEAN-9001', { fields: problems })
  if (body.username === state.user.username) return sendError(res, 'GLEAN-1004')

  state.user.username = body.username
  state.user.password = body.password
  state.user.displayName = body.displayName || body.username
  state.user.profileCompleted = false
  sendJson(res, 201, { userId: state.user.id, username: state.user.username, displayName: state.user.displayName, ...issueTokens() })
})

route('POST', /^\/api\/auth\/login$/, async (req, res) => {
  const body = await readJson(req)
  if (body.username !== state.user.username || body.password !== state.user.password) {
    return sendError(res, 'GLEAN-1003')
  }
  sendJson(res, 200, { userId: state.user.id, username: state.user.username, displayName: state.user.displayName, ...issueTokens() })
})

route('POST', /^\/api\/auth\/refresh$/, async (req, res) => {
  const body = await readJson(req)
  const record = state.refresh.get(body.refreshToken)
  if (!record) return sendError(res, 'GLEAN-1005')
  state.refresh.delete(body.refreshToken)
  sendJson(res, 200, issueTokens())
})

route('POST', /^\/api\/auth\/logout$/, async (req, res) => {
  const body = await readJson(req)
  if (body.refreshToken) state.refresh.delete(body.refreshToken)
  else state.refresh.clear()
  sendEmpty(res)
})

route('GET', /^\/api\/auth\/me$/, async (req, res) => {
  if (!authenticate(req, res)) return
  sendJson(res, 200, meBody())
})

/* --- 页面与题目 11 个 --- */
route('POST', /^\/api\/pages$/, async (req, res) => {
  if (!authenticate(req, res)) return
  const inject = getInject(req, new URL(req.url, 'http://mock'))
  // 上传的三种软降级要靠正常 201 body 表达，不走通用错误包
  const uploadOwned = new Set(['GLEAN-2003', 'GLEAN-2005', 'parse-fail'])
  if (!uploadOwned.has(inject) && (await applyHttpInject(req, res, inject))) return

  const contentType = req.headers['content-type'] || ''
  const boundaryMatch = /boundary=(?:"([^"]+)"|([^;]+))/.exec(contentType)
  const buf = await readBody(req)
  const fields = boundaryMatch ? parseMultipart(buf, boundaryMatch[1] || boundaryMatch[2]) : {}

  const filename = fields.file?.filename || 'upload.jpg'
  const ext = path.extname(filename).toLowerCase()
  if (ext && !['.jpg', '.jpeg', '.png', '.webp'].includes(ext)) return sendError(res, 'GLEAN-2001')
  if ((fields.file?.size ?? 0) > 10 * 1024 * 1024) return sendError(res, 'GLEAN-2002')

  await sleep(TIER.first)

  const idempotencyKey = req.headers['idempotency-key']
  if (idempotencyKey) {
    const cached = state.idempotency.get(idempotencyKey)
    if (cached && Date.now() - cached.at < IDEMPOTENCY_TTL_MS) {
      return sendJson(res, 201, { ...cached.body, replayed: true })
    }
  }

  const hint = typeof fields.hint === 'string' ? fields.hint : ''
  let page

  if (inject === 'GLEAN-2003' || inject === 'parse-fail' || hint.includes('拆不出')) {
    const empty = readFixture('page-empty.json')
    page = {
      pageId: nextId('page'),
      status: 'needs_review',
      source: fields.source || 'UPLOAD',
      imageWidth: empty.imageWidth,
      imageHeight: empty.imageHeight,
      detectNote:
        inject === 'parse-fail' ? '解析服务暂不可用，请手动框选或重新拆题' : empty.detectNote,
      questionIds: [],
      createdAt: nowIso(),
    }
    state.pages.set(page.pageId, page)
    const body = { ...pageBody(page), replayed: false }
    if (idempotencyKey) state.idempotency.set(idempotencyKey, { at: Date.now(), body })
    return sendJson(res, 201, body)
  }

  const template = readFixture('page-multi.json')
  const count = inject === 'GLEAN-2005' ? 12 : template.questions.length
  const questionIds = []
  for (let i = 0; i < count; i += 1) {
    const source = template.questions[i % template.questions.length]
    const question = {
      ...source,
      id: nextId('question'),
      orderIndex: i,
      stemMd: i < template.questions.length ? source.stemMd : `${source.stemMd}（第 ${i + 1} 题）`,
      stemBlocks: [],
      solveState: 'pending',
      errorMessage: null,
      createSource: 'AUTO_SPLIT',
      mergedFrom: null,
      latestSessionId: null,
      sedimentId: null,
      pageId: 0,
      createdAt: nowIso(),
    }
    state.questions.set(question.id, question)
    questionIds.push(question.id)
  }

  page = {
    pageId: nextId('page'),
    status: inject === 'GLEAN-2005' ? 'needs_review' : 'parsed',
    source: fields.source || 'UPLOAD',
    imageWidth: template.imageWidth,
    imageHeight: template.imageHeight,
    detectNote:
      inject === 'GLEAN-2005' ? `已识别 ${count} 题，超过 10 题上限，请框选前 10 题` : null,
    questionIds,
    createdAt: nowIso(),
  }
  state.pages.set(page.pageId, page)
  for (const id of questionIds) state.questions.get(id).pageId = page.pageId

  const body = { ...pageBody(page), replayed: false }
  if (idempotencyKey) state.idempotency.set(idempotencyKey, { at: Date.now(), body })
  sendJson(res, 201, body)
})

route('GET', /^\/api\/pages\/(\d+)$/, async (req, res, params) => {
  if (!authenticate(req, res)) return
  const page = state.pages.get(Number(params[0]))
  if (!page) return sendError(res, 'GLEAN-2006')
  sendJson(res, 200, pageBody(page))
})

route('POST', /^\/api\/pages\/(\d+)\/reparse$/, async (req, res, params) => {
  if (!authenticate(req, res)) return
  const inject = getInject(req, new URL(req.url, 'http://mock'))
  const page = state.pages.get(Number(params[0]))
  if (!page) return sendError(res, 'GLEAN-2006')
  await readJson(req)
  await sleep(TIER.first)
  if (inject === 'GLEAN-2004') return sendError(res, 'GLEAN-2004')
  page.status = 'parsed'
  page.detectNote = null
  sendJson(res, 200, pageBody(page))
})

route('POST', /^\/api\/pages\/(\d+)\/questions\/merge$/, async (req, res, params) => {
  if (!authenticate(req, res)) return
  const page = state.pages.get(Number(params[0]))
  if (!page) return sendError(res, 'GLEAN-2006')
  const body = await readJson(req)
  const ids = Array.isArray(body.questionIds) ? body.questionIds : []
  if (ids.length < 2 || new Set(ids).size !== ids.length) return sendError(res, 'GLEAN-2008')
  const targets = ids.map((id) => state.questions.get(id)).filter(Boolean)
  if (targets.length !== ids.length) return sendError(res, 'GLEAN-2008')
  if (targets.some((q) => q.pageId !== page.pageId)) return sendError(res, 'GLEAN-2008')
  if (targets.some((q) => q.solveState === 'done') && !body.confirmDiscard) return sendError(res, 'GLEAN-2008')

  const merged = {
    ...questionBody(targets[0]),
    id: nextId('question'),
    pageId: page.pageId,
    orderIndex: Math.min(...targets.map((q) => q.orderIndex)),
    stemMd: targets.map((q) => q.stemMd).join('\n\n'),
    solveState: 'pending',
    createSource: 'MANUAL_SPLIT',
    mergedFrom: ids,
    latestSessionId: null,
    sedimentId: null,
    createdAt: nowIso(),
  }
  state.questions.set(merged.id, merged)
  const removedIds = []
  for (const q of targets.slice(1)) {
    q.deletedAt = nowIso()
    removedIds.push(q.id)
  }
  page.questionIds = page.questionIds.filter((id) => !removedIds.includes(id))
  page.questionIds.push(merged.id)
  sendJson(res, 200, { question: questionBody(merged), removedIds })
})

route('POST', /^\/api\/questions\/(\d+)\/split$/, async (req, res, params) => {
  if (!authenticate(req, res)) return
  const question = state.questions.get(Number(params[0]))
  if (!question) return sendError(res, 'GLEAN-2006')
  const body = await readJson(req)
  const splits = Array.isArray(body.splits) ? body.splits : []
  if (splits.length < 2 || splits.length > 10) return sendError(res, 'GLEAN-2009')
  if (splits.some((s) => typeof s?.stemMd !== 'string' || !s.stemMd.trim())) return sendError(res, 'GLEAN-2009')

  const created = splits.map((s, index) => {
    const next = {
      ...questionBody(question),
      id: nextId('question'),
      orderIndex: question.orderIndex + index,
      stemMd: s.stemMd,
      solveState: 'pending',
      createSource: 'MANUAL_SPLIT',
      mergedFrom: [question.id],
      latestSessionId: null,
      sedimentId: null,
      createdAt: nowIso(),
    }
    state.questions.set(next.id, next)
    return next
  })
  question.deletedAt = nowIso()
  const page = state.pages.get(question.pageId)
  if (page) {
    page.questionIds = page.questionIds.filter((id) => id !== question.id)
    page.questionIds.push(...created.map((q) => q.id))
  }
  sendJson(res, 200, { questions: created.map(questionBody) })
})

route('POST', /^\/api\/questions\/(\d+)\/crop$/, async (req, res, params) => {
  if (!authenticate(req, res)) return
  const question = state.questions.get(Number(params[0]))
  if (!question) return sendError(res, 'GLEAN-2006')
  const body = await readJson(req)
  const box = body.box || {}
  const numbers = ['x', 'y', 'w', 'h'].map((k) => Number(box[k]))
  if (numbers.some((n) => !Number.isFinite(n)) || numbers[2] <= 0 || numbers[3] <= 0) {
    return sendError(res, 'GLEAN-2009')
  }
  if (numbers[0] < 0 || numbers[1] < 0 || numbers[0] + numbers[2] > 1.001 || numbers[1] + numbers[3] > 1.001) {
    return sendError(res, 'GLEAN-2009')
  }
  const created = {
    ...questionBody(question),
    id: nextId('question'),
    orderIndex: question.orderIndex,
    stemMd: typeof body.stemMd === 'string' && body.stemMd.trim() ? body.stemMd : question.stemMd,
    solveState: 'pending',
    createSource: 'MANUAL_CROP',
    mergedFrom: null,
    latestSessionId: null,
    sedimentId: null,
    createdAt: nowIso(),
  }
  state.questions.set(created.id, created)
  const page = state.pages.get(question.pageId)
  if (page) page.questionIds.push(created.id)
  sendJson(res, 201, { question: questionBody(created) })
})

route('GET', /^\/api\/questions$/, async (req, res) => {
  if (!authenticate(req, res)) return
  const url = new URL(req.url, 'http://mock')
  const pageNo = queryInt(url, 'page', 1)
  const size = Math.min(queryInt(url, 'size', 20), 100)
  const subject = url.searchParams.get('subject')
  const solveState = url.searchParams.get('solveState')
  const pageId = url.searchParams.get('pageId')

  let items = [...state.questions.values()].filter((q) => !q.deletedAt)
  if (subject) items = items.filter((q) => q.subject === subject)
  if (solveState) items = items.filter((q) => q.solveState === solveState)
  if (pageId) items = items.filter((q) => q.pageId === Number(pageId))
  items.sort((a, b) => (url.searchParams.get('sort') === 'createdAt_asc' ? a.id - b.id : b.id - a.id))

  const total = items.length
  const start = (pageNo - 1) * size
  const slice = items.slice(start, start + size).map((q) => ({
    id: q.id,
    pageId: q.pageId,
    orderIndex: q.orderIndex,
    subject: q.subject,
    stemMd: q.stemMd,
    solveState: q.solveState,
    createdAt: q.createdAt,
  }))
  sendJson(res, 200, paged(slice, pageNo, size, total))
})

route('GET', /^\/api\/questions\/(\d+)$/, async (req, res, params) => {
  if (!authenticate(req, res)) return
  const question = state.questions.get(Number(params[0]))
  if (!question || question.deletedAt) return sendError(res, 'GLEAN-2006')
  sendJson(res, 200, questionBody(question))
})

route('POST', /^\/api\/questions\/(\d+)\/skip$/, async (req, res, params) => {
  if (!authenticate(req, res)) return
  const question = state.questions.get(Number(params[0]))
  if (!question) return sendError(res, 'GLEAN-2006')
  if (question.solveState === 'running') return sendError(res, 'GLEAN-3003')
  question.solveState = 'skipped'
  sendJson(res, 200, { id: question.id, solveState: question.solveState })
})

route('POST', /^\/api\/questions\/(\d+)\/retry$/, async (req, res, params) => {
  if (!authenticate(req, res)) return
  const question = state.questions.get(Number(params[0]))
  if (!question) return sendError(res, 'GLEAN-2006')
  if (question.solveState === 'running') return sendError(res, 'GLEAN-3003')

  const sessionId = nextId('session')
  state.sessions.set(sessionId, {
    id: sessionId,
    mode: 'SOLVE',
    questionId: question.id,
    title: question.stemMd.slice(0, 24),
    lastActiveAt: nowIso(),
    archived: false,
    messageIds: [],
  })
  question.solveState = 'running'
  question.latestSessionId = sessionId
  sendJson(res, 200, { questionId: question.id, solveState: 'running', sessionId })
})

route('GET', /^\/api\/questions\/(\d+)\/sessions$/, async (req, res, params) => {
  if (!authenticate(req, res)) return
  const questionId = Number(params[0])
  const items = [...state.sessions.values()]
    .filter((s) => s.questionId === questionId)
    .map((s) => ({ id: s.id, mode: s.mode, title: s.title, lastActiveAt: s.lastActiveAt }))
  sendJson(res, 200, paged(items, 1, 20, items.length))
})

/* --- 求解与追问 --- */
route('POST', /^\/api\/questions\/(\d+)\/solve$/, async (req, res, params) => {
  if (!authenticate(req, res)) return
  const inject = getInject(req, new URL(req.url, 'http://mock'))
  const question = state.questions.get(Number(params[0]))
  if (!question || question.deletedAt) return sendError(res, 'GLEAN-2006')
  if (await applyHttpInject(req, res, inject)) return
  if (question.solveState === 'done') return sendError(res, 'GLEAN-3002')
  if (question.solveState === 'running') return sendError(res, 'GLEAN-3003')

  await readJson(req)
  const sessionId = nextId('session')
  const messageId = nextId('message')
  state.sessions.set(sessionId, {
    id: sessionId,
    mode: 'SOLVE',
    questionId: question.id,
    title: question.stemMd.slice(0, 24),
    lastActiveAt: nowIso(),
    archived: false,
    messageIds: [messageId],
  })
  question.solveState = 'running'
  question.latestSessionId = sessionId

  await runStream(req, res, {
    sessionId,
    messageId,
    questionId: question.id,
    intent: 'NEW_SOLVE',
    chunks: solveChunksFor(question),
    inject,
  })

  if (res.writableEnded && !req.destroyed) {
    question.solveState = 'done'
    const sedimentId = nextId('sediment')
    state.sediments.set(sedimentId, {
      id: sedimentId,
      subject: question.subject,
      stemMd: question.stemMd,
      methodMd: SOLVE_METHOD[solveKindOf(question)],
      pitfallsMd: null,
      errorCauseMd: null,
      errorCauseSource: 'SYSTEM_GUESS',
      solutionMd: solveChunksFor(question).join(''),
      status: 'draft',
      confidence: 0.58,
      knowledgePointIds: [101],
      gateReport: [{ rule: 'symbolCheck', result: 'pass', reason: null }],
      version: 1,
      createdAt: nowIso(),
      updatedAt: nowIso(),
    })
    question.sedimentId = sedimentId
    state.messages.set(messageId, {
      id: messageId,
      sessionId,
      parentMessageId: null,
      role: 'ASSISTANT',
      contentMd: solveChunksFor(question).join(''),
      anchors: null,
      quality: { symbolCheck: true, optionCheck: null, multiSolveConsistent: true, passed: true },
      refs: [],
      tokensIn: 1200,
      tokensOut: 380,
      model: 'mock-llm',
      status: 'done',
      createdAt: nowIso(),
    })
  } else {
    question.solveState = 'failed'
  }
})

route('POST', /^\/api\/sessions\/(\d+)\/messages$/, async (req, res, params) => {
  if (!authenticate(req, res)) return
  const inject = getInject(req, new URL(req.url, 'http://mock'))
  const session = state.sessions.get(Number(params[0]))
  if (!session) return sendError(res, 'GLEAN-3001')
  if (await applyHttpInject(req, res, inject)) return
  if (session.archived) return sendError(res, 'GLEAN-3002')

  const body = await readJson(req)
  const content = typeof body.content === 'string' ? body.content : ''
  const intent = content.includes('你好') || content.includes('随便聊') ? 'CHAT' : 'FOLLOWUP'
  const messageId = nextId('message')
  const clarify = inject === 'need_clarify' || content.includes('指代')

  await runStream(req, res, {
    sessionId: session.id,
    messageId,
    questionId: intent === 'CHAT' ? null : session.questionId,
    intent,
    chunks: FOLLOWUP_CHUNKS,
    inject: clarify ? 'need_clarify' : inject,
  })

  state.messages.set(messageId, {
    id: messageId,
    sessionId: session.id,
    parentMessageId: null,
    role: 'ASSISTANT',
    contentMd: clarify ? '' : FOLLOWUP_CHUNKS.join(''),
    anchors: body.anchors ?? null,
    quality: { symbolCheck: true, optionCheck: null, multiSolveConsistent: true, passed: true },
    refs: [],
    tokensIn: 800,
    tokensOut: 160,
    model: 'mock-llm',
    status: clarify ? 'clarify' : 'done',
    createdAt: nowIso(),
  })
  session.messageIds.push(messageId)
  session.lastActiveAt = nowIso()
})

route('GET', /^\/api\/sessions\/(\d+)\/messages$/, async (req, res, params) => {
  if (!authenticate(req, res)) return
  const session = state.sessions.get(Number(params[0]))
  if (!session) return sendError(res, 'GLEAN-3001')
  const items = session.messageIds.map((id) => state.messages.get(id)).filter(Boolean)
  sendJson(res, 200, paged(items, 1, 50, items.length))
})

/* --- 会话 3 个 --- */
route('GET', /^\/api\/sessions$/, async (req, res) => {
  if (!authenticate(req, res)) return
  const items = [...state.sessions.values()].map((s) => ({
    id: s.id,
    mode: s.mode,
    questionId: s.questionId,
    title: s.title,
    lastActiveAt: s.lastActiveAt,
  }))
  sendJson(res, 200, paged(items, 1, 20, items.length))
})

route('POST', /^\/api\/sessions$/, async (req, res) => {
  if (!authenticate(req, res)) return
  const body = await readJson(req)
  const sessionId = nextId('session')
  state.sessions.set(sessionId, {
    id: sessionId,
    mode: 'CHAT',
    questionId: null,
    title: body.title || '新会话',
    lastActiveAt: nowIso(),
    archived: false,
    messageIds: [],
  })
  sendJson(res, 201, state.sessions.get(sessionId))
})

route('GET', /^\/api\/sessions\/(\d+)$/, async (req, res, params) => {
  if (!authenticate(req, res)) return
  const session = state.sessions.get(Number(params[0]))
  if (!session) return sendError(res, 'GLEAN-3001')
  sendJson(res, 200, { ...session, messages: session.messageIds.map((id) => state.messages.get(id)).filter(Boolean) })
})

/* --- 沉淀 8 个 --- */
route('GET', /^\/api\/sediments$/, async (req, res) => {
  if (!authenticate(req, res)) return
  const url = new URL(req.url, 'http://mock')
  const status = url.searchParams.get('status')
  let items = [...state.sediments.values()].filter((s) => !s.deletedAt)
  if (status) items = items.filter((s) => s.status === status)
  const total = items.length
  sendJson(
    res,
    200,
    paged(
      items.map((s) => ({
        id: s.id,
        subject: s.subject,
        stemMd: s.stemMd,
        methodMd: s.methodMd,
        status: s.status,
        errorCauseSource: s.errorCauseSource,
        knowledgePointIds: s.knowledgePointIds,
        confidence: s.confidence,
        createdAt: s.createdAt,
        updatedAt: s.updatedAt,
      })),
      1,
      20,
      total,
    ),
  )
})

route('GET', /^\/api\/sediments\/pending$/, async (req, res) => {
  if (!authenticate(req, res)) return
  const url = new URL(req.url, 'http://mock')
  const pageNo = queryInt(url, 'page', 1)
  const size = Math.min(queryInt(url, 'size', 20), 100)
  const items = [...state.sediments.values()].filter((s) => s.status === 'draft' && !s.deletedAt)
  const slice = items.slice((pageNo - 1) * size, pageNo * size).map((s) => ({
    id: s.id,
    stemMd: s.stemMd,
    status: s.status,
    confidence: s.confidence,
    gateReport: s.gateReport ?? [],
  }))
  sendJson(res, 200, paged(slice, pageNo, size, items.length))
})

route('GET', /^\/api\/sediments\/(\d+)\/similar$/, async (req, res, params) => {
  if (!authenticate(req, res)) return
  if (!state.sediments.get(Number(params[0]))) return sendError(res, 'GLEAN-4001')
  sendJson(res, 200, paged([], 1, 20, 0))
})

route('GET', /^\/api\/sediments\/(\d+)$/, async (req, res, params) => {
  if (!authenticate(req, res)) return
  const sediment = state.sediments.get(Number(params[0]))
  if (!sediment || sediment.deletedAt) return sendError(res, 'GLEAN-4001')
  sendJson(res, 200, sediment)
})

route('PATCH', /^\/api\/sediments\/(\d+)$/, async (req, res, params) => {
  if (!authenticate(req, res)) return
  const sediment = state.sediments.get(Number(params[0]))
  if (!sediment || sediment.deletedAt) return sendError(res, 'GLEAN-4001')
  if (sediment.status === 'rejected') return sendError(res, 'GLEAN-4002')
  const body = await readJson(req)
  if (typeof body.version === 'number' && body.version !== sediment.version) return sendError(res, 'GLEAN-9003')

  for (const key of ['methodMd', 'pitfallsMd', 'errorCauseMd', 'knowledgePointIds']) {
    if (body[key] !== undefined) sediment[key] = body[key]
  }
  if (body.errorCauseMd !== undefined) sediment.errorCauseSource = 'USER_EDIT'
  sediment.version += 1
  sediment.updatedAt = nowIso()
  sendJson(res, 200, sediment)
})

route('POST', /^\/api\/sediments\/(\d+)\/confirm$/, async (req, res, params) => {
  if (!authenticate(req, res)) return
  const sediment = state.sediments.get(Number(params[0]))
  if (!sediment || sediment.deletedAt) return sendError(res, 'GLEAN-4001')
  const body = await readJson(req)
  if (typeof body.version === 'number' && body.version !== sediment.version) return sendError(res, 'GLEAN-9003')
  const gateFailed = (sediment.gateReport ?? []).some((r) => r.result === 'fail')
  if (gateFailed && !body.patch) return sendError(res, 'GLEAN-4007')
  if (body.patch) Object.assign(sediment, body.patch)
  sediment.status = 'confirmed'
  sediment.version += 1
  sediment.updatedAt = nowIso()
  const reviewItemId = nextId('sediment') + 1000
  state.reviewItems.set(reviewItemId, {
    reviewItemId,
    sedimentId: sediment.id,
    knowledgePointId: sediment.knowledgePointIds?.[0] ?? null,
    stemMd: sediment.stemMd,
    methodMd: sediment.methodMd,
    dueAt: nowIso(),
    intervalDays: 1,
    lastMastery: 1,
    imageAvailable: false,
  })
  sendJson(res, 200, { id: sediment.id, status: sediment.status, version: sediment.version, reviewItemId })
})

route('POST', /^\/api\/sediments\/(\d+)\/reject$/, async (req, res, params) => {
  if (!authenticate(req, res)) return
  const sediment = state.sediments.get(Number(params[0]))
  if (!sediment) return sendError(res, 'GLEAN-4001')
  sediment.deletedAt = nowIso()
  sediment.status = 'rejected'
  sendEmpty(res)
})

route('DELETE', /^\/api\/sediments\/(\d+)$/, async (req, res, params) => {
  if (!authenticate(req, res)) return
  const sediment = state.sediments.get(Number(params[0]))
  if (!sediment) return sendError(res, 'GLEAN-4001')
  sediment.deletedAt = nowIso()
  sendEmpty(res)
})

/* --- 个人库与卡片 10 个 --- */
route('GET', /^\/api\/library\/tree$/, async (req, res) => {
  if (!authenticate(req, res)) return
  const tree = readFixture('library-tree.json')
  const confirmed = [...state.sediments.values()].filter((s) => s.status === 'confirmed' && !s.deletedAt).length
  if (tree.nodes[0]?.children?.[0]) tree.nodes[0].children[0].sedimentCount = confirmed
  sendJson(res, 200, tree)
})

route('GET', /^\/api\/library\/knowledge-points\/(\d+)$/, async (req, res, params) => {
  if (!authenticate(req, res)) return
  const id = Number(params[0])
  if (id !== 101) return sendError(res, 'GLEAN-6001')
  sendJson(res, 200, {
    id,
    code: 'MATH.LIMIT.LHOSPITAL',
    name: '洛必达法则',
    subject: 'MATH',
    descriptionMd: '适用 $\\dfrac{0}{0}$ 与 $\\dfrac{\\infty}{\\infty}$ 型。',
    mastery: 2,
    sampleCount: 4,
    sediments: [...state.sediments.values()]
      .filter((s) => s.knowledgePointIds?.includes(id) && !s.deletedAt)
      .map((s) => ({ id: s.id, stemMd: s.stemMd, methodMd: s.methodMd })),
    publicQuestions: [{ id: 7, stemMd: '求 $\\lim\\limits_{x\\to0}\\dfrac{\\tan x-x}{x^3}$', difficulty: 3 }],
  })
})

route('GET', /^\/api\/cards$/, async (req, res) => {
  if (!authenticate(req, res)) return
  const items = [...state.cards.values()].map((c) => ({
    id: c.id,
    title: c.title,
    knowledgePointId: c.knowledgePointId,
    sedimentCount: c.items?.length ?? 0,
    updatedAt: c.updatedAt || nowIso(),
  }))
  sendJson(res, 200, paged(items, 1, 20, items.length))
})

route('POST', /^\/api\/cards$/, async (req, res) => {
  if (!authenticate(req, res)) return
  const body = await readJson(req)
  if ([...state.cards.values()].some((c) => c.title === body.title)) return sendError(res, 'GLEAN-4003')
  const id = nextId('card')
  state.cards.set(id, {
    id,
    title: body.title,
    knowledgePointId: body.knowledgePointId ?? null,
    summaryMd: body.summaryMd ?? '',
    items: (body.sedimentIds ?? []).map((sedimentId, index) => ({
      sedimentId,
      role: index === 0 ? 'TYPICAL' : 'VARIANT',
      orderIndex: index,
      stemMd: state.sediments.get(sedimentId)?.stemMd ?? '',
      methodMd: state.sediments.get(sedimentId)?.methodMd ?? '',
      status: state.sediments.get(sedimentId)?.status ?? 'draft',
    })),
    updatedAt: nowIso(),
  })
  sendJson(res, 201, { id, title: body.title, sedimentCount: (body.sedimentIds ?? []).length })
})

route('GET', /^\/api\/cards\/(\d+)$/, async (req, res, params) => {
  if (!authenticate(req, res)) return
  const card = state.cards.get(Number(params[0]))
  if (!card) return sendError(res, 'GLEAN-4004')
  sendJson(res, 200, card)
})

route('PATCH', /^\/api\/cards\/(\d+)$/, async (req, res, params) => {
  if (!authenticate(req, res)) return
  const card = state.cards.get(Number(params[0]))
  if (!card) return sendError(res, 'GLEAN-4004')
  const body = await readJson(req)
  if (body.title && body.title !== card.title && [...state.cards.values()].some((c) => c.title === body.title)) {
    return sendError(res, 'GLEAN-4003')
  }
  Object.assign(card, { title: body.title ?? card.title, summaryMd: body.summaryMd ?? card.summaryMd, knowledgePointId: body.knowledgePointId ?? card.knowledgePointId, updatedAt: nowIso() })
  sendJson(res, 200, card)
})

route('DELETE', /^\/api\/cards\/(\d+)$/, async (req, res, params) => {
  if (!authenticate(req, res)) return
  if (!state.cards.delete(Number(params[0]))) return sendError(res, 'GLEAN-4004')
  sendEmpty(res)
})

route('POST', /^\/api\/cards\/(\d+)\/sediments$/, async (req, res, params) => {
  if (!authenticate(req, res)) return
  const card = state.cards.get(Number(params[0]))
  if (!card) return sendError(res, 'GLEAN-4004')
  const body = await readJson(req)
  const sedimentId = body.sedimentId ?? body.id
  const sediment = state.sediments.get(sedimentId)
  if (!sediment) return sendError(res, 'GLEAN-4001')
  const typical = card.items.filter((i) => i.role === 'TYPICAL').length
  if (body.role === 'TYPICAL' && typical >= 3) return sendError(res, 'GLEAN-4006')
  card.items.push({
    sedimentId,
    role: body.role ?? 'VARIANT',
    orderIndex: card.items.length,
    stemMd: sediment.stemMd,
    methodMd: sediment.methodMd,
    status: sediment.status,
  })
  sendJson(res, 200, card)
})

route('DELETE', /^\/api\/cards\/(\d+)\/sediments\/(\d+)$/, async (req, res, params) => {
  if (!authenticate(req, res)) return
  const card = state.cards.get(Number(params[0]))
  if (!card) return sendError(res, 'GLEAN-4004')
  const sedimentId = Number(params[1])
  card.items = card.items.filter((i) => i.sedimentId !== sedimentId)
  sendJson(res, 200, card)
})

route('POST', /^\/api\/cards\/suggest$/, async (req, res) => {
  if (!authenticate(req, res)) return
  sendJson(res, 200, { suggestions: [], mergeablePairs: [] })
})

/* --- 复习 5 个 --- */
route('GET', /^\/api\/reviews\/due$/, async (req, res) => {
  if (!authenticate(req, res)) return
  const items = [...state.reviewItems.values()].filter((i) => !i.result)
  sendJson(res, 200, { items, totalDue: items.length })
})

route('POST', /^\/api\/reviews\/sessions$/, async (req, res) => {
  if (!authenticate(req, res)) return
  const body = await readJson(req)
  const limit = Math.min(Number(body.limit) || 20, 50)
  const items = [...state.reviewItems.values()].filter((i) => !i.result).slice(0, limit)
  const id = nextId('session')
  state.reviewSessions.set(id, {
    id,
    itemCount: items.length,
    doneCount: 0,
    startedAt: nowIso(),
    endedAt: null,
    records: [],
    items,
  })
  sendJson(res, 201, { id, itemCount: items.length, items })
})

route('POST', /^\/api\/reviews\/sessions\/(\d+)\/records$/, async (req, res, params) => {
  if (!authenticate(req, res)) return
  const session = state.reviewSessions.get(Number(params[0]))
  if (!session) return sendError(res, 'GLEAN-5003')
  if (session.endedAt) return sendError(res, 'GLEAN-5003')
  const body = await readJson(req)
  if (!['AGAIN', 'HARD', 'GOOD', 'EASY'].includes(body.result)) return sendError(res, 'GLEAN-5002')
  const item = state.reviewItems.get(body.reviewItemId)
  if (!item) return sendError(res, 'GLEAN-5001')
  const intervals = { AGAIN: 1, HARD: 2, GOOD: 4, EASY: 7 }
  const intervalDays = intervals[body.result]
  item.intervalDays = intervalDays
  item.dueAt = new Date(Date.now() + intervalDays * 86400000).toISOString()
  item.result = body.result
  session.doneCount += 1
  session.records.push({ reviewItemId: item.reviewItemId, result: body.result, elapsedMs: body.elapsedMs ?? null, createdAt: nowIso() })
  sendJson(res, 200, {
    reviewItemId: item.reviewItemId,
    dueAt: item.dueAt,
    intervalDays,
    masteryBefore: item.lastMastery ?? 1,
    masteryAfter: Math.min(3, (item.lastMastery ?? 1) + (body.result === 'EASY' ? 1 : 0)),
    knowledgePointId: item.knowledgePointId,
    session: { doneCount: session.doneCount, itemCount: session.itemCount },
  })
})

route('GET', /^\/api\/reviews\/sessions\/(\d+)$/, async (req, res, params) => {
  if (!authenticate(req, res)) return
  const session = state.reviewSessions.get(Number(params[0]))
  if (!session) return sendError(res, 'GLEAN-5003')
  sendJson(res, 200, {
    id: session.id,
    itemCount: session.itemCount,
    doneCount: session.doneCount,
    startedAt: session.startedAt,
    endedAt: session.endedAt,
    records: session.records,
  })
})

route('GET', /^\/api\/reviews\/stats$/, async (req, res) => {
  if (!authenticate(req, res)) return
  const items = [...state.reviewItems.values()]
  sendJson(res, 200, {
    dueToday: items.filter((i) => !i.result).length,
    learnedTotal: items.length,
    masteryDistribution: { 0: 5, 1: 10, 2: 20, 3: 7 },
    streakDays: state.reviewMeta?.streakDays ?? 0,
    nextDueAt: items[0]?.dueAt ?? null,
  })
})

/* --- 公共库 3 个（只读） --- */
route('GET', /^\/api\/public\/knowledge-points$/, async (req, res) => {
  sendJson(res, 200, paged([{ id: 101, code: 'MATH.LIMIT.LHOSPITAL', name: '洛必达法则', subject: 'MATH', level: 3 }], 1, 20, 1))
})

route('GET', /^\/api\/public\/knowledge-points\/(\d+)$/, async (req, res) => {
  sendJson(res, 200, { id: 101, code: 'MATH.LIMIT.LHOSPITAL', name: '洛必达法则', subject: 'MATH', descriptionMd: '只读公共知识点。' })
})

route('GET', /^\/api\/public\/questions\/(\d+)$/, async (req, res, params) => {
  sendJson(res, 200, { id: Number(params[0]), stemMd: '公共标杆题示例', difficulty: 3, answerMd: '略。' })
})

/* --- 文件、任务、用量、追溯、导出、枚举 6 个 --- */
function placeholderImage(kind, id) {
  const width = kind === 'crop' ? 720 : 1440
  const height = kind === 'crop' ? 260 : 2560
  const lines =
    kind === 'crop'
      ? ['（mock 裁切图）', `crop#${id}`]
      : ['（mock 题图占位）', 'math-01', '共 3 题', `page#${id}`]
  const text = lines
    .map((line, index) => `<text x="60" y="${120 + index * 90}" font-size="56" fill="#1f2937">${line}</text>`)
    .join('')
  return `<?xml version="1.0" encoding="UTF-8"?>
<svg xmlns="http://www.w3.org/2000/svg" width="${width}" height="${height}" viewBox="0 0 ${width} ${height}">
  <rect width="100%" height="100%" fill="#f8fafc"/>
  <rect x="24" y="24" width="${width - 48}" height="${height - 48}" fill="#ffffff" stroke="#cbd5e1" stroke-width="4"/>
  ${text}
</svg>`
}

route('GET', /^\/api\/files\/(page|crop)\/(\d+)$/, async (req, res, params) => {
  if (!authenticate(req, res)) return
  const svg = placeholderImage(params[0], params[1])
  res.writeHead(200, {
    'Content-Type': 'image/svg+xml; charset=utf-8',
    'Cache-Control': 'private, max-age=60',
    ...corsHeaders(),
  })
  res.end(svg)
})

route('GET', /^\/api\/jobs\/(\d+)$/, async (req, res, params) => {
  if (!authenticate(req, res)) return
  sendJson(res, 200, {
    id: Number(params[1]),
    type: 'SEDIMENT_EXTRACT',
    status: 'succeeded',
    progress: 100,
    error: null,
    createdAt: nowIso(),
    finishedAt: nowIso(),
  })
})

route('GET', /^\/api\/usage\/summary$/, async (req, res) => {
  if (!authenticate(req, res)) return
  sendJson(res, 200, {
    period: 'month',
    tokensIn: 120000,
    tokensOut: 30000,
    costCny: 1.8,
    callsByPurpose: { solve: 12, followup: 4, extract: 3 },
  })
})

route('GET', /^\/api\/trace\/messages\/(\d+)$/, async (req, res) => {
  if (!authenticate(req, res)) return
  sendJson(res, 200, { messageId: Number(req.url.split('/').pop()), refs: [], calls: [] })
})

route('GET', /^\/api\/export$/, async (req, res) => {
  if (!authenticate(req, res)) return
  sendJson(res, 200, { url: '/api/files/page/12', expiresIn: 600 })
})

route('GET', /^\/api\/meta\/enums$/, async (req, res) => {
  sendJson(res, 200, {
    subject: ['MATH', 'NETWORK'],
    pageStatus: ['parsed', 'needs_review'],
    solveState: ['pending', 'running', 'done', 'failed', 'skipped'],
    mastery: [0, 1, 2, 3],
  })
})

/** ---------------- 分发 ---------------- */
const server = createServer(async (req, res) => {
  const url = new URL(req.url, `http://${req.headers.host || 'localhost'}`)
  const inject = getInject(req, url)
  markTrace(req, res, inject)

  if (req.method === 'OPTIONS') {
    res.writeHead(204, corsHeaders())
    res.end()
    return
  }

  // SSE 端点与上传端点自己处理注入（前者要按 §6.3 走错误帧，后者要发 201 软降级体）
  const ownsInjection =
    /\/(solve|messages)$/.test(url.pathname) || (req.method === 'POST' && url.pathname === '/api/pages')
  if (!ownsInjection && (await applyHttpInject(req, res, inject))) return

  for (const entry of routes) {
    if (entry.method !== req.method) continue
    const match = entry.pattern.exec(url.pathname)
    if (!match) continue
    try {
      const startedAt = Date.now()
      res.on('finish', () => {
        if (process.env.MOCK_QUIET === '1') return
        console.log(`[mock] ${entry.method} ${url.pathname}${url.search} → ${res.statusCode} (${Date.now() - startedAt}ms)`)
      })
      await entry.handler(req, res, match.slice(1), url)
    } catch (error) {
      console.error('[mock] 处理失败', url.pathname, error)
      if (!res.headersSent) sendError(res, 'GLEAN-9002')
      else res.end()
    }
    return
  }

  if (!res.headersSent) sendError(res, 'GLEAN-6002')
})

server.listen(PORT, () => {
  console.log(`[mock] http://localhost:${PORT}  delay=${TIER_NAME}(first=${TIER.first}ms, frame=${TIER.frame}ms)`)
  console.log('[mock] 账号 alice / glean1234；注入示例 /api/auth/me?inject=GLEAN-1002')
})
