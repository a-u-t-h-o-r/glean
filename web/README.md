# Glean 前端（web/）

Vue 3 + TypeScript + Vite + Element Plus + Pinia + Vue Router。契约以 `../docs/api-spec.md` 为准，实现手册是 `../docs/frontend-guide.md`。

## 跑起来

```bash
cd web
npm install                # 本机沙箱下需要：npm install --ignore-scripts
npm run dev:mock           # 同时起 mock(5174) + vite(5173)，浏览器开 http://localhost:5173
```

只起其中一个：

```bash
npm run mock               # 仅 mock 契约服务，端口 5174
npm run dev                # 仅 vite，端口 5173（/api 代理到 5174）
```

其它脚本：`npm run typecheck`（vue-tsc --noEmit）、`npm run build`、`npm run check:copy`（裸中文与禁词检查）。

### 本机沙箱注意（实测）

- `npm` 需要本地缓存与跳过 lifecycle 脚本：`$env:npm_config_cache='D:\javaspace\Agent\Glean\.npm-cache'` + `npm install --ignore-scripts`。
- `vite dev` / `vite build` 会 spawn esbuild 子进程，在受限沙箱下报 `spawn EPERM`；需要放宽沙箱，并把 `TEMP`/`TMP` 指到 `web/.tmp`（`web/scripts/with-tmp.mjs` 已代劳）。
- `npm run mock`、`npm run typecheck`、`npm run check:copy` 在受限沙箱下可直接跑。

## 环境变量（`.env.local`）

| 变量 | 默认 | 说明 |
|---|---|---|
| `VITE_API_BASE` | `/api` | 走 vite 代理 |
| `VITE_USE_MOCK` | `true` | `true` 时代理指向 5174，否则 8080 |
| `MOCK_DELAY` | `normal` | mock 延迟档：`fast`(0.5s/120ms)、`normal`(3s/300ms)、`slow`(8s/600ms) |
| `MOCK_PORT` | `5174` | mock 端口 |

## 错误注入（只影响 mock，业务代码无分支）

页面级开关是 query：`?inject=GLEAN-3003`，也可用请求头 `X-Mock-Error`。

- `GLEAN-xxxx`：按码表返回。按错误码前缀归属端点：`1xx→/auth`、`2xx→上传与题目`、`3xx→求解/追问`、`4xx→沉淀`、`5xx→复习`、`6xx→卡片`、`9xx→任意`；不归属的端点会忽略注入（否则整页所有请求都会被同一个错码打死）。
- `timeout`：挂 30s 后断开。
- `stream-abort`：吐 3 个 delta 后断流，不发 done/error。
- `slow-then-error`：先慢一档首帧时长，再在流内发 `error` 帧。
- `need_clarify`：`meta` 之后直接发 `need_clarify` 并关流。
- 命中确认：请求头 `X-Mock-Trace: 1`，响应头回显命中的注入值。

## 目录

```
src/
  api/        types.ts(契约类型) request.ts(含 1002 单飞刷新重放) sse.ts(POST+ReadableStream)
              auth.ts pages.ts questions.ts sediments.ts files.ts
  composables/ useBreakpoint.ts useSolveQueue.ts(逐题串行 SSE 队列)
  components/  MarkdownView UploadPanel PageResultPanel CropDialog PagePlaceholder
  layouts/     AppLayout(三栏/两栏/单列 + 抽屉) AppSidebar
  router/      路由与三条守卫
  stores/      auth upload library
  styles/      设计令牌与全局样式
  utils/       copy.ts(全部文案) markdown.ts(KaTeX+hljs) image.ts(压缩) storage.ts
mock/          server.mjs(零依赖 node:http) + fixtures/
scripts/       with-tmp.mjs dev-mock.mjs check-copy.mjs smoke-mock.mjs
```

## 契约与自验

- 契约问题集中在 `../docs/frontend-open-issues.md`（CI-09…CI-12），前端按「默认行动」实现，没有改 api-spec。
- mock 契约自证：`node scripts/smoke-mock.mjs`（18 条断言，需 5174 已在跑）。
- M2 自走查记录见 `../docs/frontend-open-issues.md` §6。
