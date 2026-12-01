// 离线重判：不重跑模型，只把已有 run-*.jsonl 的短答重新与选项比对
// 用法: node tools/eval/regrade.mjs data/eval/runs/run-xxx.jsonl [data/eval/agieval-gaokao-mathqa-test.jsonl]
import { readFile } from 'node:fs/promises'

const RUN = process.argv[2]
const DATA = process.argv[3] ?? 'data/eval/agieval-gaokao-mathqa-test.jsonl'
if (!RUN) throw new Error('用法: node tools/eval/regrade.mjs <run.jsonl> [dataset.jsonl]')

const norm = (s) =>
  String(s ?? '')
    .replace(/\\(dfrac|tfrac)/g, '\\frac')
    .replace(/\$/g, '')
    .replace(/\\left|\\right/g, '')
    .replace(/\\leq?/g, '≤')
    .replace(/\\geq?/g, '≥')
    .replace(/\\lt|</g, '<')
    .replace(/\\gt|>/g, '>')
    .replace(/\\mid/g, '|')
    .replace(/\\cdot/g, '·')
    .replace(/\\sqrt\{([^{}]*)\}/g, '√($1)')
    .replace(/\\frac\{([^{}]+)\}\{([^{}]+)\}/g, '($1)/($2)')
    .replace(/[{}]/g, '')
    .replace(/[\s,，。；;：:]+/g, '')
    .replace(/^[（(]|[)）]$/g, '')

const mathSegments = (text) => {
  const s = String(text ?? '')
  const segs = [...s.matchAll(/\$([^$]+)\$/g)].map((m) => m[1])
  if (segs.length) return segs
  return s.split(/[，。；]/).filter(Boolean)
}

const optionBodies = (options) =>
  options.map((o) => String(o).replace(/^\s*\(?[A-D]\)?\s*[.、)）]?\s*/, ''))

function match(answerText, options) {
  const bodies = optionBodies(options).map(norm)
  const segs = mathSegments(answerText).map(norm).filter(Boolean)
  // 1) 数学片段与选项整段相等
  for (let i = 0; i < bodies.length; i++) {
    if (segs.some((s) => s === bodies[i])) return { letter: String.fromCharCode(65 + i), how: 'segment_eq' }
  }
  // 2) 退一步：片段包含选项且选项长度 ≥3（避免「1」「3」这种短值误命）
  for (let i = 0; i < bodies.length; i++) {
    const b = bodies[i]
    if (b.length >= 3 && segs.some((s) => s.includes(b))) return { letter: String.fromCharCode(65 + i), how: 'segment_contains' }
  }
  return { letter: null, how: 'no_match' }
}

const letterDirect = (text) => {
  const s = String(text ?? '')
  const m = /选\s*([A-D])/.exec(s) ?? /(?:对应选项|正确选项|答案为|答案)[：:\s]*([A-D])/.exec(s) ?? /^([A-D])$/.exec(s.trim())
  return m ? m[1] : null
}

const data = (await readFile(DATA, 'utf8')).trim().split('\n').map((l) => JSON.parse(l))
const rows = (await readFile(RUN, 'utf8')).trim().split('\n').map((l) => JSON.parse(l))

let correct = 0
let wrong = 0
let unmatched = 0
let skip = 0
const wrongList = []
const unmatchedList = []

for (const row of rows) {
  const q = data[row.i]
  if (!q) continue
  const expected = [...new Set(String(q.label).replace(/[^A-D]/g, '').split(''))].sort().join('')
  if (expected.length > 1) {
    skip++
    continue
  }
  const answer = row.shortAnswer ?? row.finalAnswer ?? ''
  const direct = letterDirect(row.shortAnswer) ?? letterDirect(row.finalAnswer)
  const m = direct ? { letter: direct, how: 'letter_direct' } : match(answer, q.options)
  row.grade = { expected, got: m.letter, how: m.how }
  if (!m.letter) {
    unmatched++
    unmatchedList.push({ i: row.i, expected, answer: String(answer).slice(0, 120) })
  } else if (m.letter === expected) {
    correct++
  } else {
    wrong++
    wrongList.push({ i: row.i, expected, got: m.letter, how: m.how, answer: String(answer).slice(0, 120) })
  }
}

const graded = correct + wrong + unmatched
const pct = (n, d) => ((n / d) * 100).toFixed(1)
console.log(`样本 ${rows.length} 题｜可判 ${graded}｜多选跳过 ${skip}`)
console.log(`答对 ${correct}（${pct(correct, graded)}%）｜答错 ${wrong}（${pct(wrong, graded)}%）｜答案与任何选项都对不上 ${unmatched}（${pct(unmatched, graded)}%）`)
console.log(`\n--- 答错 ${wrongList.length} 条 ---`)
for (const w of wrongList) console.log(`  [${w.i}] 期望 ${w.expected} 得到 ${w.got}（${w.how}） 答案: ${w.answer}`)
console.log(`\n--- 对不上选项 ${unmatchedList.length} 条 ---`)
for (const u of unmatchedList) console.log(`  [${u.i}] 期望 ${u.expected} 答案: ${u.answer}`)
