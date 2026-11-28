import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'
import { fileURLToPath, URL } from 'node:url'

// 依据 docs/frontend-guide.md §16（vite.config.ts 原文）：/api 代理到 mock(5174) 或真实后端(8080)。
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), 'VITE_')
  // 默认 /api 指向 mock(5174) 或真实后端(8080)。故障注入联调时后端可能跑在别的端口
  // （如 local,local-fake 双 profile 起的实例），用 VITE_API_PROXY_TARGET 临时改指向；
  // 再配 VITE_DEV_PORT 起第二个 dev server，避免抢 5173/8080。两者都不影响生产构建。
  const target =
    env.VITE_API_PROXY_TARGET ||
    (env.VITE_USE_MOCK === 'true' ? 'http://localhost:5174' : 'http://localhost:8080')
  const port = Number(env.VITE_DEV_PORT || 5173)
  return {
    plugins: [vue()],
    resolve: { alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) } },
    server: {
      port,
      strictPort: true,
      // Windows 上 chokidar 撞到被占用的临时文件会直接 EBUSY 退出整个 dev server：
      // .tmp 下有构建临时目录与浏览器 profile，编辑器原子写会留下 *.tmpdir/*.tmp，
      // JetBrains 系列还会留 `*.vue~RF<hex>.TMP`（大写、且带 ~RF 前缀）。
      watch: {
        ignored: [
          '**/.tmp/**',
          '**/.tmp-browser/**',
          '**/*.tmpdir/**',
          '**/*.tmp',
          '**/*.TMP',
          '**/*~RF*',
          '**/.npm-cache/**',
          '**/mock/fixtures/**',
        ],
      },
      proxy: { '/api': { target, changeOrigin: true, ws: false } },
    },
  }
})
