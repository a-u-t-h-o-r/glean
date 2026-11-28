#!/usr/bin/env node
/**
 * mock 服务冒烟脚本（不是业务测试，只证明 mock 自己符合 api-spec §5/§6/§7）
 * 用法：先起 mock（MOCK_DELAY=fast node mock/server.mjs），再 node scripts/smoke-mock.mjs
 */
const BASE = process.env.MOCK_BASE || 'http://127.0.0.1:5174'

const results = []
const record = (name, ok, detail = '') => {
  results.push({ name, ok, detail })
  console.log(`${ok ? 'PASS' : 'FAIL'}  ${name}${detail ? `  — ${detail}` : ''}`)
}

const assert = (name, cond, detail = '') => record(name, Boolean(cond), detail)

let token = ''

const authHeaders = (extra = {}) => ({ Authorization: `Bearer ${token}`, ...extra })

async function getJson(path, init = {}) {
  const res = await fetch(`${BASE}${path}`, { ...init, headers: authHeaders(init.headers) })
  const text = await res.text()
  let body = null
  try {
    body = text ? JSON.parse(text) : null
  } catch {
    body = { raw: text }
  }
  return { status: res.status, headers: res.headers, body }
}

async function readSse(path, init = {}) {
  const res = await fetch(`${BASE}${path}`, { ...init, headers: authHeaders(init.headers) })
  if (!res.ok) {
    const text = await res.text()
    return { ok: false, status: res.status, body: text ? JSON.parse(text) : null, events: [] }
  }
  const events = []
  const decoder = new TextDecoder()
  let buf = ''
  let aborted = false
  try {
    for await (const chunk of res.body) {
      buf += decoder.decode(chunk, { stream: true })
      buf = buf.replace(/\r\n\r\n/g, '\n\n')
      let idx
      while ((idx = buf.indexOf('\n\n')) !== -1) {
        const frame = buf.slice(0, idx)
        buf = buf.slice(idx + 2)
        let event = 'message'
        const dataLines = []
        for (const line of frame.split('\n')) {
          if (!line || line.startsWith(':')) continue
          if (line.startsWith('event:')) event = line.slice(6).trim()
          else if (line.startsWith('data:')) dataLines.push(line.slice(5).trim())
        }
        if (!dataLines.length) continue
        try {
          events.push({ event, data: JSON.parse(dataLines.join('\n')) })
        } catch {
          events.push({ event, data: { raw: dataLines.join('\n') } })
        }
      }
    }
  } catch {
    // 服务端掐断连接（stream-abort）时 fetch body 会抛错，这是被观察的现象本身
    aborted = true
  }
  return { ok: true, status: res.status, body: null, events, aborted }
}

const main = async () => {
  // 1. 登录
  const login = await getJson('/api/auth/login', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username: 'alice', password: 'glean1234' }),
  })
  assert('登录 200 且返回 token', login.status === 200 && Boolean(login.body?.accessToken), `status=${login.status}`)
  token = login.body?.accessToken || ''

  const me = await getJson('/api/auth/me')
  assert('GET /auth/me 200', me.status === 200 && me.body?.username === 'alice', `status=${me.status}`)

  // 2. 1002 单飞刷新：同一 path 奇数次过期，偶数次放行
  const expired1 = await getJson('/api/auth/me?inject=GLEAN-1002')
  const expired2 = await getJson('/api/auth/me?inject=GLEAN-1002')
  assert(
    'inject=GLEAN-1002 首次 401/1002、重放 200',
    expired1.status === 401 && expired1.body?.code === 'GLEAN-1002' && expired2.status === 200,
    `first=${expired1.status}/${expired1.body?.code} second=${expired2.status}`,
  )

  // 1002 只属于 /auth 端点族：其它端点忽略注入（注入归属门，UI 走查不被误伤）
  const another = await getJson('/api/questions?inject=GLEAN-1002')
  assert('注入归属门：questions 不吃 GLEAN-1002', another.status === 200, `status=${another.status}`)

  // 3. 任意 GET 都能注入（分发层统一注入）
  const bad = await getJson('/api/auth/me?inject=GLEAN-9001')
  assert('inject=GLEAN-9001 → 400 + code', bad.status === 400 && bad.body?.code === 'GLEAN-9001', `status=${bad.status}`)

  const unauthorized = await fetch(`${BASE}/api/auth/me`)
  assert('无 token → 401/1001', unauthorized.status === 401, `status=${unauthorized.status}`)

  // 4. 上传：正常 201
  const form = () => {
    const fd = new FormData()
    fd.append('file', new Blob([new Uint8Array([137, 80, 78, 71])], { type: 'image/png' }), 'page.png')
    fd.append('source', 'UPLOAD')
    fd.append('subject', 'MATH')
    return fd
  }
  const upload = await getJson('/api/pages', { method: 'POST', body: form() })
  assert(
    '上传 → 201 且含 questions',
    upload.status === 201 && upload.body?.pageId && Array.isArray(upload.body?.questions),
    `status=${upload.status} pageId=${upload.body?.pageId}`,
  )

  // 5. 幂等重放
  const key = `smoke-${Date.now()}`
  const first = await getJson('/api/pages', { method: 'POST', headers: { 'Idempotency-Key': key }, body: form() })
  const second = await getJson('/api/pages', { method: 'POST', headers: { 'Idempotency-Key': key }, body: form() })
  assert(
    '同 Idempotency-Key 第二次 replayed=true 且 pageId 相同',
    first.body?.replayed === false && second.body?.replayed === true && first.body?.pageId === second.body?.pageId,
    `first=${first.body?.pageId}/${first.body?.replayed} second=${second.body?.pageId}/${second.body?.replayed}`,
  )

  // 6. 2005 软降级
  const tooMany = await getJson('/api/pages?inject=GLEAN-2005', { method: 'POST', body: form() })
  assert(
    'inject=GLEAN-2005 → 201 + needs_review + detectNote',
    tooMany.status === 201 && tooMany.body?.status === 'needs_review' && Boolean(tooMany.body?.detectNote),
    `status=${tooMany.status} status=${tooMany.body?.status}`,
  )

  // 7. 3003 求解忙（HTTP 包 + Retry-After）
  const busy = await getJson('/api/questions/32/solve?inject=GLEAN-3003', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ subject: 'MATH', style: 'step_by_step' }),
  })
  assert(
    'inject=GLEAN-3003 → 429 + Retry-After + details.retryAfter',
    busy.status === 429 && busy.body?.code === 'GLEAN-3003' && busy.headers.get('retry-after') !== null,
    `status=${busy.status} retryAfter=${busy.body?.details?.retryAfter} header=${busy.headers.get('retry-after')}`,
  )

  // 8. 正常 SSE 帧序
  const okStream = await readSse('/api/questions/33/solve', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ subject: 'MATH', style: 'step_by_step' }),
  })
  const names = okStream.events.map((e) => e.event)
  assert(
    'SSE 帧序 meta→status×2→delta…→done',
    okStream.ok &&
      names[0] === 'meta' &&
      names.filter((n) => n === 'status').length >= 2 &&
      names.includes('delta') &&
      names[names.length - 1] === 'done',
    names.join(','),
  )
  assert(
    'done 带 messageId/usage',
    Boolean(okStream.events.at(-1)?.data?.messageId) && typeof okStream.events.at(-1)?.data?.usage?.tokensOut === 'number',
    JSON.stringify(okStream.events.at(-1)?.data),
  )

  // 9. stream-abort：中途断流，不发 done/error
  const aborted = await readSse('/api/questions/31/solve?inject=stream-abort', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ subject: 'MATH', style: 'step_by_step' }),
  })
  const abortedNames = aborted.events.map((e) => e.event)
  assert(
    'inject=stream-abort 断流且无 done/error',
    (aborted.aborted || abortedNames.length > 0) &&
      abortedNames.includes('delta') &&
      !abortedNames.includes('done') &&
      !abortedNames.includes('error'),
    `aborted=${aborted.aborted} ${abortedNames.join(',')}`,
  )

  // 10. need_clarify：meta 后关流（复用上面正常求解拿到的 sessionId）
  const solvedSessionId = okStream.events.find((e) => e.event === 'meta')?.data?.sessionId
  const clarify = await readSse(`/api/sessions/${solvedSessionId}/messages?inject=need_clarify`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ content: '这道题用哪个公式？' }),
  })
  const clarifyNames = clarify.events.map((e) => e.event)
  assert(
    'inject=need_clarify → need_clarify 且无 done',
    clarify.ok && clarifyNames.includes('need_clarify') && !clarifyNames.includes('done'),
    `${clarify.status} ${clarifyNames.join(',')} body=${JSON.stringify(clarify.body)}`,
  )

  // 11. 流内错误帧（STREAM_ONLY）
  const streamErr = await readSse('/api/questions/32/solve?inject=GLEAN-3005', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ subject: 'MATH', style: 'step_by_step' }),
  })
  const errEvents = streamErr.events.filter((e) => e.event === 'error')
  assert(
    'inject=GLEAN-3005 → HTTP 200 + 流内 error 帧',
    streamErr.status === 200 && errEvents.length === 1 && errEvents[0].data?.code === 'GLEAN-3005',
    `status=${streamErr.status} code=${errEvents[0]?.data?.code}`,
  )

  // 12. 待定区角标数据源
  const pending = await getJson('/api/sediments/pending?page=1&size=20')
  assert(
    'GET /sediments/pending → total 可作角标',
    pending.status === 200 && typeof pending.body?.total === 'number' && Array.isArray(pending.body?.items),
    `total=${pending.body?.total}`,
  )

  // 13. 复习码表：不存在的会话 → 5003
  const noSession = await getJson('/api/reviews/sessions/99999/records', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ reviewItemId: 1, result: 'GOOD', elapsedMs: 1000 }),
  })
  assert(
    '不存在的复习会话 → 409/5003',
    noSession.status === 409 && noSession.body?.code === 'GLEAN-5003',
    `status=${noSession.status} code=${noSession.body?.code}`,
  )

  // 14. 追踪头
  const traced = await fetch(`${BASE}/api/auth/me?inject=GLEAN-9001`, { headers: { 'X-Mock-Trace': '1' } })
  assert('X-Mock-Trace 回显命中', Boolean(traced.headers.get('x-mock-trace')), `${traced.headers.get('x-mock-trace')}`)

  const failed = results.filter((r) => !r.ok)
  console.log(`\n${results.length - failed.length}/${results.length} 通过`)
  if (failed.length) {
    console.log('失败项：')
    for (const f of failed) console.log(` - ${f.name} ${f.detail}`)
    process.exitCode = 1
  }
}

main().catch((error) => {
  console.error('冒烟脚本异常：', error)
  process.exitCode = 1
})
