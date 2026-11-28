#!/usr/bin/env node
/**
 * 统一的启动包装器：
 *  1) 把 TEMP/TMP 指到工作区内的 .tmp —— 本机 %LOCALAPPDATA%\Temp 下 esbuild 临时文件删不掉
 *     （`remove ...\Temp\esbuild-xxx: Access is denied`），指到工作区就正常；
 *  2) stdio 用 inherit —— 沙箱下管道 stdio 会 spawn EPERM。
 * 用法：node scripts/with-tmp.mjs <node 脚本相对路径> [...参数]
 */
import { mkdirSync } from 'node:fs'
import { spawn } from 'node:child_process'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..')
const tmpDir = path.join(root, '.tmp')
mkdirSync(tmpDir, { recursive: true })

const [script, ...args] = process.argv.slice(2)
if (!script) {
  console.error('用法：node scripts/with-tmp.mjs <node 脚本> [...参数]')
  process.exit(2)
}

const child = spawn(process.execPath, [path.join(root, script), ...args], {
  cwd: root,
  stdio: 'inherit',
  env: { ...process.env, TEMP: tmpDir, TMP: tmpDir },
})

child.on('exit', (code, signal) => {
  if (signal) process.exit(1)
  process.exit(code ?? 0)
})
