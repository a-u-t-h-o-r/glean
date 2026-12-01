// 从 HuggingFace datasets-server 拉 C-Eval 数学 val 集，落成本地 JSONL（data/ 已 gitignore）
// 用法: node tools/eval/fetch-ceval.mjs [config ...]
import { mkdir, writeFile } from 'node:fs/promises'

const CONFIGS = process.argv.slice(2)
const DEFAULT = ['middle_school_mathematics', 'high_school_mathematics']
const configs = CONFIGS.length ? CONFIGS : DEFAULT
const SPLIT = 'val'
const PAGE = 100

async function pull(config) {
  const rows = []
  let offset = 0
  for (;;) {
    const url =
      `https://datasets-server.huggingface.co/rows?dataset=ceval%2Fceval-exam` +
      `&config=${config}&split=${SPLIT}&offset=${offset}&length=${PAGE}`
    const res = await fetch(url)
    if (!res.ok) throw new Error(`${config} offset=${offset} HTTP ${res.status}`)
    const body = await res.json()
    const batch = body.rows.map((r) => ({
      config,
      id: r.row.id,
      question: r.row.question,
      A: r.row.A,
      B: r.row.B,
      C: r.row.C,
      D: r.row.D,
      answer: r.row.answer,
      explanation: r.row.explanation ?? null,
    }))
    rows.push(...batch)
    if (batch.length < PAGE || rows.length >= body.num_rows_total) break
    offset += PAGE
  }
  return rows
}

await mkdir('data/eval', { recursive: true })
const all = []
for (const c of configs) {
  const rows = await pull(c)
  console.log(`  ${c}: ${rows.length} 题`)
  all.push(...rows)
}
const file = 'data/eval/ceval-math.jsonl'
await writeFile(file, all.map((r) => JSON.stringify(r)).join('\n') + '\n', 'utf8')

const byAnswer = all.reduce((m, r) => ((m[r.answer] = (m[r.answer] ?? 0) + 1), m), {})
console.log(`\n总计 ${all.length} 题 → ${file}`)
console.log('答案分布:', JSON.stringify(byAnswer))
const noD = all.filter((r) => !r.D).length
console.log('缺少 D 选项的题:', noD)
console.log('\n样例:')
console.log(' ', all[0].question.slice(0, 70))
console.log(`  A=${all[0].A.slice(0, 40)}  ...  答案=${all[0].answer}`)
