# Glean M1 后端交付说明 · 增补 003

追加于 `demo/DELIVERY.md`（001）与 `demo/DELIVERY-002.md`（002），不改动原文。生成日期：2026-11-20（真实截图到位后的复核）。

---

## 1. 用真实截图（`demo/scripts/fixtures/img.png`，22296 字节 PNG）复跑

- `node demo/scripts/smoke-m1.mjs` → **85 通过 / 0 失败**
- `node demo/scripts/smoke-m1-edge.mjs` → **22 通过 / 0 失败**
- 临时图 `_tmp-smoke.jpg` 已删除，`fixtures/` 里只剩真实截图。

**必须说清的一点**：假上游 `fake-upstream.mjs` 不读图片像素，它按提示词关键词返回固定结构（默认 3 题）。所以本轮验证成立的是「真实 PNG 的字节能过完整流水线」——魔数校验、EXIF 转正、等比缩放、重编码 JPEG q85、落盘 `{yyyyMM}/{pageId}.jpg`、`GET /api/files/page/{id}` 回读；**不能**证明真实模型对这张截图的拆题准确度。换真实 Key 后请再点一次建页看题数与文本。

---

## 2. 顺手修的一个缺陷：未映射路径返回 500

`GET /api/meta/enums`（api-spec 里是公开端点，但不在 M1 交付清单内）原先落到兜底异常处理，返回 **500 `GLEAN-9002`**——对前端来说是「后端崩了」的错误印象，且不可诊断。

修法：`demo/src/main/java/com/glean/common/error/GlobalExceptionHandler.java` 新增 `handleNotFound`，捕获 `NoResourceFoundException`（Boot 4 未命中静态资源）与 `NoHandlerFoundException`，统一返回 **404 + `{code:"GLEAN-2006",message:"资源不存在",details:null,traceId}`**。

实测（重启后）：

```
GET /api/meta/enums  →  404 {"code":"GLEAN-2006","message":"资源不存在",...}
```

M1 范围外的端点因此表现为「404 不存在」而不是「500 内部错误」，符合 api-spec §7.2.6 的语义。**这不是新增接口**，只是错误码归类修正。

---

## 3. 「前端访问全是无信息报错」的排查结论（后端侧证据）

| 检查 | 结果 |
|---|---|
| 8080 是否在听 | 是（`Test-NetConnection` 8080 = True，进程 job 常驻） |
| `GET /actuator/health` | **200** |
| `GET /api/auth/me`（无 token） | **401** `{"code":"GLEAN-1001","message":"未登录或缺少令牌",...,"traceId":"…"}` |
| 5173（Vite dev） | 当时 **未监听** |
| 5174（mock server） | 当时 **未监听** |

原因链（前端侧配置，属于 `web/` 目录，我按约定没有改动）：

1. `web/.env.local` 当前是 `VITE_USE_MOCK=true`；
2. `web/vite.config.ts` 据此把 `/api` 代理到 `http://localhost:5174`（mock），而不是 `http://localhost:8080`（真后端）；
3. 5174 上没有服务 → 代理 ECONNREFUSED → Vite 返回 500 且**响应体不是 JSON**；
4. 前端 `web/src/api/request.ts:66` 是 `res.json().catch(() => null)`，于是 `message` 为空串、`code` 回落 `GLEAN-9002`，页面上就是「无信息报错」。

**切到真后端的做法（需前端同学执行）**：把 `web/.env.local` 的 `VITE_USE_MOCK` 改成 `false`，重启 `npm run dev`；此后 `/api` 直连 8080，错误都带 `{code,message,details,traceId}` 四个键。首次使用在页面上注册一个新账号即可（用户名 3–50 字符、密码 ≥8 位）。

---

## 4. 本轮改动文件

| 文件 | 变更 |
|---|---|
| `demo/src/main/java/com/glean/common/error/GlobalExceptionHandler.java` | 新增 `handleNotFound`：未映射路径 → 404 `GLEAN-2006` |
| `demo/scripts/fixtures/_tmp-smoke.jpg` | 删除（临时图，已被真实截图取代） |
