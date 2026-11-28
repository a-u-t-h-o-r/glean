#!/usr/bin/env node
/**
 * 一条命令同时起 mock（5174）+ vite（5173），Ctrl+C 一起退（frontend-guide §16）。
 * 零依赖；stdio 用 inherit，避免沙箱下管道 EPERM。
 */
import { spawn } from 'node:child_process'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..')
const children = []

function run(label, args, extraEnv = {}) {
  const child = spawn(process.execPath, args, {
    cwd: root,
    stdio: 'inherit',
    env: { ...process.env, VITE_USE_MOCK: 'true', ...extraEnv },
  })
  child.on('exit', (code) => {
    if (code !== 0 && code !== null) console.error(`[dev-mock] ${label} 退出，code=${code}`)
    shutdown()
  })
  children.push(child)
  return child
}

let closing = false
function shutdown() {
  if (closing) return
  closing = true
  for (const child of children) {
    if (!child.killed) child.kill()
  }
}

process.on('SIGINT', shutdown)
process.on('SIGTERM', shutdown)

run('mock', ['mock/server.mjs'])
run('vite', ['node_modules/vite/bin/vite.js'])
