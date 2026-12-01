// 拉 AGIEval 高考数学真题（选择题，带答案字母）→ data/eval/agieval-gaokao-mathqa.jsonl
// 用法: node tools/eval/fetch-agieval.mjs [config] [split]
import { mkdir, writeFile } from 'node:fs/promises'

const CONFIG = process.argv[2] ?? 'gaokao-mathqa'
const SPLIT = process.argv[3] ?? 'test'
const PAGE = 100

const rows = []
let offset = 0
for (;;) {
  const url =
    `https://datasets-server.huggingface.co/rows?dataset=RUCAIBox%2Fagieval` +
    `&config=${encodeURIComponent(CONFIG)}&split=${SPLIT}&offset=${offset}&length=${PAGE}`
  const res = await fetch(url)
  if (!res.ok) throw new Error(`offset=${offset} HTTP ${res.status}`)
  const body = await res.json()
  const batch = body.rows.map((r) => ({
    config: CONFIG,
    split: SPLIT,
    idx: r.row_idx,
    passage: r.row.passage ?? null,
    question: r.row.question,
    options: r.row.options ?? [],
    label: String(r.row.label ?? '').trim().toUpperCase(),
    source: r.row.other?.source ?? null,
    explanation: r.row.explanation ?? null,
  }))
  rows.push(...batch)
  if (batch.length < PAGE || rows.length >= body.num_rows_total) break
  offset += PAGE
}

await mkdir('data/eval', { recursive: true })
const file = `data/eval/agieval-${CONFIG}-${SPLIT}.jsonl`
await writeFile(file, rows.map((r) => JSON.stringify(r)).join('\n') + '\n', 'utf8')

const dist = rows.reduce((m, r) => ((m[r.label] = (m[r.label] ?? 0) + 1), m), {})
const noOpt = rows.filter((r) => !Array.isArray(r.options) || r.options.length < 2).length
console.log(`  ${CONFIG}/${SPLIT}: ${rows.length} 题 → ${file}`)
console.log('  答案分布:', JSON.stringify(dist))
console.log('  选项缺失/不足 2 项的题:', noOpt)
console.log('  出处样例:', [...new Set(rows.map((r) => r.source))].slice(0, 5).join(' / '))
