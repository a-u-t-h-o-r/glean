#!/usr/bin/env node
/**
 * 中文文案检查（frontend-guide §15）：除 src/utils/copy.ts 外，业务代码里不许出现裸中文字面量；
 * 同时禁止宣传性禁词出现在任何文件（含 copy.ts）。
 * 零依赖，Node ≥ 18。用法：node scripts/check-copy.mjs
 */
import { readdir, readFile } from 'node:fs/promises'
import { fileURLToPath } from 'node:url'
import path from 'node:path'

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..')
const SCAN_DIRS = ['src']
const SCAN_EXT = new Set(['.ts', '.vue', '.js', '.mjs'])
const COPY_FILE = path.join(root, 'src', 'utils', 'copy.ts')
const CJK = /[\u4e00-\u9fa5]/
const IGNORE_MARK = 'copy-ignore'

/** 禁词表与 copy.ts 的 FORBIDDEN 同源：从源码里抽，避免两处维护 */
async function loadForbidden() {
  const source = await readFile(COPY_FILE, 'utf8')
  const block = source.match(/export const FORBIDDEN[\s\S]*?\[([\s\S]*?)\]/)
  if (!block) throw new Error('copy.ts 里找不到 FORBIDDEN 数组')
  return [...block[1].matchAll(/['"]([^'"]+)['"]/g)].map((m) => m[1])
}

async function* walk(dir) {
  let entries
  try {
    entries = await readdir(dir, { withFileTypes: true })
  } catch {
    return
  }
  for (const entry of entries) {
    const full = path.join(dir, entry.name)
    if (entry.isDirectory()) {
      if (entry.name === 'node_modules' || entry.name.startsWith('.')) continue
      yield* walk(full)
    } else if (SCAN_EXT.has(path.extname(entry.name))) {
      yield full
    }
  }
}

const forbidden = await loadForbidden()
const problems = []

/** 注释里的中文是允许的（项目文档风格）；只看「会渲染或被当成字符串」的部分 */
function stripComments(text, ext) {
  let out = text
  if (ext === '.vue') out = out.replace(/<!--[\s\S]*?-->/g, '')
  out = out.replace(/\/\*[\s\S]*?\*\//g, '')
  const lineComment = out.indexOf('//')
  if (lineComment !== -1) out = out.slice(0, lineComment)
  return out
}

for (const dir of SCAN_DIRS) {
  for await (const file of walk(path.join(root, dir))) {
    const isCopyFile = path.resolve(file) === COPY_FILE
    const ext = path.extname(file)
    const lines = (await readFile(file, 'utf8')).split(/\r?\n/)
    let inBlockComment = false
    lines.forEach((original, index) => {
      if (original.includes(IGNORE_MARK)) return
      const where = `${path.relative(root, file)}:${index + 1}`
      for (const word of forbidden) {
        if (original.includes(word)) problems.push(`${where} 禁词「${word}」`)
      }
      // 跨行块注释：以 /* 开头且未闭合时，后续行直到 */ 都跳过
      if (inBlockComment) {
        if (original.includes('*/')) inBlockComment = false
        return
      }
      if (/^\s*\/\*/.test(original) && !original.includes('*/')) {
        inBlockComment = true
        return
      }
      if (/^\s*(\*|\/\/)/.test(original)) return
      const code = stripComments(original, ext).trim()
      if (!code) return
      if (!isCopyFile && CJK.test(code)) problems.push(`${where} 裸中文：${code.slice(0, 60)}`)
    })
  }
}

if (problems.length === 0) {
  console.log('文案检查通过：无裸中文、无禁词')
} else {
  console.error(`文案检查发现 ${problems.length} 处问题：`)
  for (const line of problems) console.error(`  ${line}`)
  process.exitCode = 1
}
