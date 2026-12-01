# B71 实施记录（公共库页签按管理员能力收口）

- 针对文档：`docs/agent-todos-023.md` §3.1（B71，所有者 2026-11-28 20:00 拍板「立刻做」）
- 新建文档，不改写 `agent-todos-023.md`；契约基线 api-spec **v1.25**（A113 `me.role` 未落，故走 `stores/admin.ts` 的能力探测）
- 记录时间：2026-11-28

## 0. 结论

| 判据 | 结果 |
|---|---|
| ① 普通用户 `/library` 只有一个「个人库」页签、body 不含「公共库」、`/api/public/` 请求数 = 0 | **PASS** |
| ② `admin_demo / admin12345` 两个页签都在、公共库列出 32 个知识点（`GET /api/public/knowledge-points` 200）、`/admin/public-questions` 仍正常 | **PASS** |
| ③ 直接刷新 `/library` 仍满足第 ① 条、`/api/public/` 无 403 | **PASS**（管理员能力探测会发 **1 次** `/api/admin/stats` 403，得 `denied` 后不重试，这是 A113 未落时的既定代价，见 §3） |

闸门：`npm run typecheck` 0、`npm run check:copy`「文案检查通过：无裸中文、无禁词」、`npm run build` 成功；主入口 `index-ZyZusx6x.js` **1078.63 kB / gzip 357.89 kB**（B78 时 1078.63 / 357.88，未增长），主入口 `echarts|zrender` 命中 **0**。

## 1. 改动（只动 `web/src/views/LibraryView.vue`，三处 + 一处配套）

| 位置 | 改动 |
|---|---|
| `web/src/views/LibraryView.vue:2` | `import { computed, onMounted, ref, watch } from 'vue'`（加 `watch`） |
| `:6`、`:34-35` | 新增 `import { useAdminStore } from '@/stores/admin'`；`const admin = useAdminStore()`、`const isAdmin = computed(() => admin.isAdmin)` |
| `:70`（`loadPublic` 首行） | `if (!admin.isAdmin) return` —— 页签藏了但请求照发是这次要杜绝的那种「假收口」 |
| `:114`（`onMounted`） | 改为 `async`：`void load()`；`if (admin.capability === 'unknown') await admin.ensure()`；`if (admin.isAdmin) void loadPublic()`，否则 `tab.value = 'mine'` |
| `:119-127`（新增 `watch(tab)`） | `tab === 'public'` 且非管理员 → 强制回 `'mine'`；是管理员且列表为空 → 懒加载一次 |
| `:193`（模板） | `<el-tab-pane :label="COPY.library.publicTab" name="public">` → 加 `v-if="isAdmin"` |

**没做**（按 §3.1「不许做」）：没有新造路由（`/library/public` 本来就不存在）、没有改 `web/src/api/public.ts` 的函数签名、没有给普通用户兜底成空列表、没有动后端、没有删 `COPY.library.publicTab` 文案。

## 2. 验收证据（`web/.tmp/ui-b71.mjs`，Playwright + 本机 Chrome，1440×900，真后端 8080）

```
PASS  普通用户：页签栏只有个人库            ["个人库"]
PASS  普通用户：body 文本不含「公共库」
PASS  普通用户：/api/public/ 请求数 = 0      []
PASS  普通用户：/api/public/ 无 403          []
PASS  普通用户：admin 能力探测最多 1 次 403  ["403 /api/admin/stats"]
PASS  刷新后：body 文本不含「公共库」
PASS  刷新后：/api/public/ 请求数 = 0        []
PASS  刷新后：/api/public/ 无 403            []
PASS  刷新后：admin 能力探测不重试（≤1 次 403）["403 /api/admin/stats"]
PASS  管理员：登录后进入管理台              /admin/dashboard
PASS  管理员：两个页签都在                  ["个人库","公共库"]
PASS  管理员：公共库列出知识点              items=32 高等数学MATH.CALC层级 1 | …
PASS  管理员：GET /api/public/knowledge-points 200  1
PASS  管理台公共库页仍正常
PASS  普通用户无 pageerror                  []
PASS  管理员无 pageerror                    []
合计 16，通过 16，失败 0
```

截图：`web/.tmp/shots/b71-normal-user.png`（普通用户：只有「个人库」一个页签）、`b71-admin-library.png`（管理员：两个页签 + 公共库 32 个知识点）。

## 3. 一条必须写明的代价（不是缺陷，是 A113 未落的既定成本）

`GET /api/admin/stats` 是当前唯一能判定「是不是管理员」的探测点（`/api/auth/me` 还没有 `role`）。结果是：**任何一次硬刷新进入主站，普通用户都会产生 1 次 403**（拿到 `denied` 后本次会话不再重试）。

- 它**不**出现在 `/api/public/**` 上，也不会让页面弹错；
- 从登录页进来时不会额外发生（`LoginView` 已经探测过，store 有缓存）；
- A113 落地后，`stores/admin.ts:36-40` 会走 `me.role === 'ADMIN'` 短路，这 1 次 403 自动消失——**不需要再改 `LibraryView.vue`**。

如果所有者认为「普通用户刷新时也不该有这一次 403」，可选方案是给 `GET /api/auth/me` 加 `role`（= A113），或在契约里加一个轻量的 `/api/me/capabilities`；两者都属后端/契约，本轮未动。
