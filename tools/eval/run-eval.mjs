// 独立测试集评测：把真题提交给真实流水线（建页 → 拆题 → 逐题 SSE 解答），与标准答案比对
// 用法: node tools/eval/run-eval.mjs --file data/eval/agieval-gaokao-mathqa-test.jsonl --limit 20
import { appendFile, mkdir, readFile } from 'node:fs/promises'
import { randomUUID } from 'node:crypto'

const API = process.env.EVAL_API ?? 'http://localhost:8080/api'
const args = process.argv.slice(2)
const opt = (name, def) => {
  const i = args.indexOf(`--${name}`)
  return i >= 0 ? args[i + 1] : def
}
const FILE = opt('file', 'data/eval/agieval-gaokao-mathqa-test.jsonl')
const LIMIT = Number(opt('limit', '20'))
const START = Number(opt('start', '0'))
const USER = opt('user', 'eval_bot')
const PASS = opt('pass', 'evalpass12345')
const SOLVE_TIMEOUT_MS = Number(opt('timeout', '240000'))

const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

async function api(path, init = {}) {
  const res = await fetch(API + path, init)
  return res
}

async function loginOrRegister() {
  const body = JSON.stringify({ username: USER, password: PASS })
  let res = await api('/auth/login', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body })
  if (res.ok) return (await res.json()).accessToken
  res = await api('/auth/register', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body })
  if (!res.ok) throw new Error(`注册失败 ${res.status} ${await res.text()}`)
  const j = await res.json()
  return j.accessToken ?? (await (await api('/auth/login', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body })).json()).accessToken
}

async function createPage(token, text) {
  for (let attempt = 0; attempt < 6; attempt++) {
    const fd = new FormData()
    fd.append('text', text)
    fd.append('source', 'PASTE')
    fd.append('subject', 'MATH')
    const res = await api('/pages', {
      method: 'POST',
      headers: { Authorization: `Bearer ${token}`, 'Idempotency-Key': randomUUID() },
      body: fd,
    })
    if (res.ok) return await res.json()
    const raw = await res.text()
    if (raw.includes('GLEAN-9004') || raw.includes('GLEAN-2007')) {
      await sleep(12000)
      continue
    }
    throw new Error(`建页失败 ${res.status} ${raw.slice(0, 200)}`)
  }
  throw new Error('建页重试耗尽')
}

// 读 SSE 直到 done / error，返回事件摘要
async function solve(token, questionId) {
  const res = await api(`/questions/${questionId}/solve`, {
    method: 'POST',
    headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json', Accept: '*/*' },
    body: JSON.stringify({ subject: 'MATH', style: 'step_by_step', hint: null, sessionId: null }),
  })
  if (!res.ok) return { httpError: `${res.status} ${(await res.text()).slice(0, 160)}` }

  const reader = res.body.getReader()
  const dec = new TextDecoder()
  let buf = ''
  const counts = {}
  let donePayload = null
  let errorPayload = null
  const deadline = Date.now() + SOLVE_TIMEOUT_MS

  while (Date.now() < deadline) {
    const { value, done } = await reader.read()
    if (done) break
    buf += dec.decode(value, { stream: true })
    const frames = buf.split('\n\n')
    buf = frames.pop() ?? ''
    for (const frame of frames) {
      const ev = /event:\s*(\w+)/.exec(frame)?.[1]
      if (!ev) continue
      counts[ev] = (counts[ev] ?? 0) + 1
      let data = frame
        .split('\n')
        .filter((l) => l.startsWith('data:'))
        .map((l) => l.slice(5).trim())
        .join('\n')
      try { data = JSON.parse(data) } catch { /* 保持原文 */ }
      if (ev === 'done') donePayload = data
      if (ev === 'error') errorPayload = data
    }
    if (donePayload || errorPayload) break
  }
  try { await reader.cancel() } catch { /* ignore */ }
  return { counts, done: donePayload, error: errorPayload }
}

function normMath(text) {
  return String(text ?? '')
    .replace(/\$/g, '')
    .replace(/\\left|\\right/g, '')
    .replace(/\\leq?/g, '≤')
    .replace(/\\geq?/g, '≥')
    .replace(/\\lt|</g, '<')
    .replace(/\\gt|>/g, '>')
    .replace(/\\mid/g, '|')
    .replace(/\\cdot/g, '·')
    .replace(/\\frac\{([^{}]+)\}\{([^{}]+)\}/g, '($1)/($2)')
    .replace(/[{}\s]/g, '')
    .replace(/[，,。；;]$/g, '')
}

// 用选项原文反查（产品侧 v1.40 的「整段相等反查」；此处用于评测侧补偿，因为产品的选择题识别对 `(A)` 格式不生效）
function optionLetterOf(answer, options) {
  const target = normMath(answer)
  if (!target) return null
  for (let i = 0; i < options.length; i++) {
    const body = String(options[i]).replace(/^\s*\(?[A-D]\)?\s*[.、)）]?\s*/, '')
    const opt = normMath(body)
    if (!opt) continue
    if (opt === target || opt.includes(target) || target.includes(opt)) return String.fromCharCode(65 + i)
  }
  return null
}

function lettersOf(text) {
  if (!text) return null
  const s = String(text)
  // 评测侧放宽：产品短答目前对 `(A)` 形式的选项行不识别，常把答案写成「…，对应选项 D」
  const patterns = [
    /选\s*([A-D](?:\s*[、,，]\s*[A-D])*)/,
    /(?:对应选项|正确选项|答案为|答案)[：:\s]*([A-D](?:\s*[、,，]\s*[A-D])*)/,
    /^([A-D](?:\s*[、,，]\s*[A-D])*)$/,
  ]
  for (const re of patterns) {
    const m = re.exec(s)
    if (m) return [...new Set(m[1].replace(/[^A-D]/g, '').split(''))].sort().join('')
  }
  const first = /^([A-D])(?:[：:．.]|$)/.exec(s.trim())
  if (first) return first[1]
  return null
}

function normalizeExpected(label) {
  return [...new Set(String(label).replace(/[^A-D]/g, '').split(''))].sort().join('')
}

const lines = (await readFile(FILE, 'utf8')).trim().split('\n').map((l) => JSON.parse(l))
const slice = lines.slice(START, START + LIMIT)
const token = await loginOrRegister()
await mkdir('data/eval/runs', { recursive: true })
const stamp = new Date().toISOString().replace(/[:.]/g, '-').slice(0, 19)
const outFile = `data/eval/runs/run-${stamp}.jsonl`

console.log(`数据集 ${FILE}｜本次 ${slice.length} 题（${START}..${START + slice.length - 1}）｜账号 ${USER}`)
console.log(`结果追加写到 ${outFile}\n`)

let correct = 0
let graded = 0
let nullShort = 0
let consecutiveFailures = 0
const t0 = Date.now()

for (let i = 0; i < slice.length; i++) {
  const q = slice[i]
  const expected = normalizeExpected(q.label)
  const multi = expected.length > 1
  // todos-040 缺陷 B 已修（选项块会并回上一题），这里不再压空行——保留用户真实粘贴形态。
  const text = `${q.question}\n${q.options.join('\n')}`
  const row = {
    i: START + i,
    source: q.source,
    expected,
    multi,
    at: new Date().toISOString(),
  }
  try {
    const page = await createPage(token, text)
    row.pageId = page.pageId
    row.pageStatus = page.status
    row.splitCount = page.questions?.length ?? 0
    row.splitConfidence = page.questions?.[0]?.splitConfidence ?? null
    if (!row.splitCount) {
      row.outcome = 'no_question'
    } else {
      row.questionId = page.questions[0].id
      const s = await solve(token, row.questionId)
      row.events = s.counts ?? null
      row.solveError = s.error ?? s.httpError ?? null
      row.jobId = s.done?.jobId ?? null
      row.usage = s.done?.usage ?? null
      const detailRes = await api(`/questions/${row.questionId}`, { headers: { Authorization: `Bearer ${token}` } })
      const d = await detailRes.json()
      row.solveState = d.solveState
      row.shortAnswer = d.shortAnswer ?? null
      row.finalAnswer = d.finalAnswer ?? null
      row.gateFails = (d.gateReport ?? []).filter((g) => g.result !== 'pass').map((g) => g.rule)
      // 沉淀流水线是异步的：done 时 gateReport 通常为空，必须等它落库后再取一次，
      // 否则会得到「闸门 0 误伤、短答非空」的假象（见 docs/archive/plans/agent-todos-042.md §0）。
      const gateDeadline = Date.now() + 90_000
      while (!(d.gateReport ?? []).length && Date.now() < gateDeadline) {
        await new Promise((r) => setTimeout(r, 2000))
        const again = await api(`/questions/${row.questionId}`, { headers: { Authorization: `Bearer ${token}` } })
        Object.assign(d, await again.json())
      }
      row.gateWaitMs = 90_000 - Math.max(0, gateDeadline - Date.now())
      row.shortAnswer = d.shortAnswer ?? null
      row.finalAnswer = d.finalAnswer ?? null
      row.gateFails = (d.gateReport ?? []).filter((g) => g.result !== 'pass').map((g) => g.rule)
      if (!row.shortAnswer) nullShort++
      const letterGot = lettersOf(row.shortAnswer) ?? lettersOf(row.finalAnswer)
      const optionGot = letterGot ? null : optionLetterOf(row.shortAnswer ?? row.finalAnswer, q.options)
      const got = letterGot ?? optionGot
      row.got = got
      row.gotSource = letterGot ? 'letter' : optionGot ? 'option' : null
      if (row.multi) {
        row.outcome = 'skip_multi'
      } else if (got) {
        graded++
        row.correct = got === expected
        if (row.correct) correct++
        row.outcome = row.correct ? 'correct' : 'wrong'
      } else {
        row.correct = false
        row.outcome = 'no_letter'
      }
    }
  } catch (e) {
    row.outcome = 'exception'
    row.error = String(e.message ?? e)
  }
  consecutiveFailures = row.outcome === 'exception' ? consecutiveFailures + 1 : 0
  if (consecutiveFailures >= 3) {
    await appendFile(outFile, JSON.stringify(row) + '\n', 'utf8')
    console.log(`\n!! 连续 ${consecutiveFailures} 题异常（最后一条: ${row.error}），判定后端不可用，立即中止。`)
    process.exit(2)
  }
  await appendFile(outFile, JSON.stringify(row) + '\n', 'utf8')
  const mark = row.outcome === 'correct' ? '✓' : '✗'
  console.log(
    `[${START + i}] ${mark} ${row.outcome.padEnd(12)} 期望=${expected}${row.multi ? '(多选)' : ''} 得到=${row.got ?? '-'} ` +
      `切题=${row.splitCount ?? 0} 闸门fail=${(row.gateFails ?? []).join(',') || '无'} 用时=${Math.round((Date.now() - t0) / (i + 1) / 1000)}s/题`,
  )
}

console.log(
  `\n=== 汇总 ===\n题数 ${slice.length}｜判出字母 ${graded}｜答对 ${correct}｜` +
    `字母出现率 ${((graded / slice.length) * 100).toFixed(1)}%｜正确率(全量) ${((correct / slice.length) * 100).toFixed(1)}%｜` +
    `短答为空 ${nullShort}｜总耗时 ${Math.round((Date.now() - t0) / 60000)} 分钟`,
)
console.log(`明细: ${outFile}`)
