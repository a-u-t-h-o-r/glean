# refactor-consolidated 前端实施记录 001（包 B：B76 管理台骨架 + B77 看板）

- 针对文档：`docs/refactor-consolidated-001.md` §3 包 B（A106–A112 后端 + B76/B77/B78 前端）
- 只记录本轮新增，不改写 `refactor-consolidated-001.md` 与既有 impl 记录
- 契约基线：`docs/api-spec.md` v1.25（admin 章节尚未收录）

## 0. 结论表

| 项 | 状态 | 依据 |
|---|---|---|
| **B76** 管理台独立 layout + 守卫 + 懒加载 + 双入口分流 | **完成** | 拦截式 13/13 + 真链路 9/9 |
| **B77** 看板（4 KPI + 趋势 + 用途分布 + 成本角标） | **完成**（真数据待 ADMIN 账号） | 拦截式 13/13，字段已对齐后端真实 DTO |
| B78 公共库管理页 | 未开工 | 端点已就绪（A109–A112），排在包 C/F 之后 |
| 包 C（B58–B66）/ 包 F（B72–B75） | 未开工 | 按用户指定顺序 |

## 1. 后端现状（与前一稿的判断相反，已更正）

A106–A112 **已全部落地**，不是「零命中」：

- `SecurityConfig.java:56` `/api/admin/**` → `hasRole('ADMIN')`；`:58` `/api/public/**` 同样只给 ADMIN（A108）
- `AdminStatsController.java`（A107）`GET /api/admin/stats`，可选 `from`/`to`
- `AdminPublicQuestionController.java`（A109）`/api/admin/public-questions`（列表 + `PATCH .../{id}`）
- `AdminSubjectController.java` `POST /api/admin/subjects`
- `V12__user_role.sql`：`app_user.role varchar(16) NOT NULL DEFAULT 'USER'` + check `('USER','ADMIN')`

`GET /api/admin/stats` 的真实形状（照抄 `demo/src/main/java/com/glean/domain/dto/admin/AdminStatsResponse.java`）：

```
{ range:{from,to}, totalCalls, totalTokensIn, totalTokensOut, estimatedCostCny,
  costNote, byPurpose:[{purpose,calls,tokensIn,tokensOut,estimatedCostCny}],
  byDay:[{date,calls,tokensIn,tokensOut,estimatedCostCny}], users:{total,activeLast7d} }
```

`web/src/api/admin.ts` 已按此重写（此前的预演字段 `calls/tokensIn/tokensOut/costCny/costEstimated` 全部废弃）；`AdminDashboardView.vue` 的 4 个 KPI 与成本角标同步改成真实字段，成本角标直接显示后端给的 `costNote`（不在前端拼「价目未校准」）。

## 2. 代码改动

| 文件 | 改动 |
|---|---|
| `web/package.json` | 新增 `echarts@6.1.0` |
| `web/src/api/admin.ts`（新） | 真实 DTO 类型 + `getAdminStats()` + `isForbidden()`（`GLEAN-1006`/403） |
| `web/src/stores/admin.ts`（新） | `capability:'unknown'\|'admin'\|'denied'`、`ensure()`（先看 `me.role`，否则探测一次 stats，单飞）、`loadStats()`、`reset()` |
| `web/src/api/types.ts` | `AdminRole='USER'\|'ADMIN'`；`Me.role?: AdminRole\|null` |
| `web/src/layouts/AdminLayout.vue`（新） | `.admin-shell[data-theme="dark"]` + 深色令牌（含 EP 变量覆盖）+ 顶栏/侧导航/main；≤1023px 折顶部横条 |
| `web/src/views/admin/AdminDashboardView.vue`（新） | ECharts 按需注册；4 KPI + 折线 + donut；`ResizeObserver`；卸载 dispose；403 → `el-alert` |
| `web/src/router/index.ts` | `RouteMeta.requiresAdmin`；`/admin` 懒加载父路由 + `dashboard` 子路由；守卫 `await validateAdminAccess()` 非 admin → `/workbench` |
| `web/src/views/LoginView.vue` | 登录后分流：显式 `redirect` 优先，否则 admin → `/admin/dashboard`，否则 `/workbench` |
| `web/src/utils/copy.ts` | `titles.adminDashboard` + `admin` 段（21 键） |
| `web/vite.config.ts` | `watch.ignored` 增 `**/*.TMP`、`**/*~RF*`（JetBrains 原子写临时文件会让 dev server EBUSY 退出） |

纪律：不引 axios（走 `apiFetch`）；未改任何既有接口字段；文案全进 `copy.ts`（`check:copy` 通过）。

## 3. 体积隔离

| chunk | 大小 | 说明 |
|---|---|---|
| `index-AJ8qt_sO.js` | 1,076.29 kB / **gzip 357.03 kB** | 主入口，与上一版（gzip 364.55）相比**未增长** |
| `AdminDashboardView-BMeRJf81.js` | 548.73 kB / gzip 188.11 kB | ECharts 只在这里 |
| `AdminLayout-*.js` | 1.64 kB | 布局壳 |

主入口产物 grep `echarts|zrender` = 0；深色令牌只挂在 `.admin-shell`，无 `html.dark`；主站 `body` 仍是 `rgb(245,246,248)`。

## 4. 验收

### 4.1 真链路（`web/.tmp/probe-b76-admin.mjs`，9/9）

```
PASS  注册成功  status=201 role=(none)
PASS  新用户不是 ADMIN
PASS  登录成功
PASS  普通用户 /api/admin/stats 被拒  status=403 code=GLEAN-1006
PASS  错误码是 GLEAN-1006
PASS  /api/public/** 普通用户 403（A108）
PASS  UI：被重定向到 /workbench
PASS  UI：不渲染管理台  shell=0
PASS  UI：没有页面异常
admin 端点请求记录： ["403 /api/admin/stats"]
```

即：守卫的 `denied` 分支、`GLEAN-1006` 识别、UI 打回都是在**真后端**上验的。

### 4.2 拦截式（`web/.tmp/ui-b76b77.mjs`，13/13）

```
PASS  B76 管理员停留在 /admin/dashboard
PASS  B76 深色只作用于 .admin-shell   {"theme":"dark","bg":"rgb(15, 17, 21)"}
PASS  B77 4 个 KPI 卡                1,234 / 4,567,890 / 234,567 / 12.35
PASS  B77 调用数带千分位
PASS  B77 成本标「价目未校准」
PASS  B77 两张图都渲染出 canvas      canvas=2
PASS  B76 导航高亮当前页
PASS  B76 主站没有深色残留           adminShell=0, htmlTheme=null
PASS  B76 主站 body 仍是浅色         rgb(245, 246, 248)
PASS  A 无页面异常
PASS  B76 非管理员被重定向到主站
PASS  B76 非管理员看不到管理台
PASS  B 无页面异常
```

截图：`web/.tmp/shots/b76-admin-dashboard.png`、`b76-denied-real.png`。

闸门：`typecheck` 0、`check:copy` 通过、`build` 成功。

## 5. 三条需要你（所有者）拍板的事

1. **开发环境没有 ADMIN 账号**：`V12` 只加列、默认 `USER`，没有种子管理员；`docker`/`psql` 在我这儿都不可用，所以我无法把某账号提成 ADMIN。因此 B77 的**真数据**（真统计数字）没能验，只验了「普通用户被拒」这条真链路。
   - 需要：一句 SQL（`UPDATE app_user SET role='ADMIN' WHERE username='xxx';`）或后端加一个 local-only 的提权命令。给我其中一个，我立刻补跑真数据看板。
2. **`/api/public/**` 现在对普通用户 403（A108）**，而主站「个人库 → 公共库」页签仍对所有用户可见（B21 时代实现）。用户点进去会看到 403。
   - 这是包 D 的 **B71**（公共库只读双视图，依赖 A108 + B76），不在你这次指定的包 B/C/F 里，所以我没动。
   - 若你要我顺手先做最小修复：非管理员隐藏该页签 + 直链返回个人库，一句话即可。
3. **`GET /api/admin/stats` 仍未写进 `api-spec.md`**（CONTRACT-ISSUE `ci-admin-stats-shape`）：本轮按后端 DTO 精确对齐，但契约里缺这一节，后端改字段前端不会有契约层提醒。

## 6. 环境小坑（已修）

dev server 因 chokidar 监视到 JetBrains 原子写临时文件（`LoginView.vue~RF132e399.TMP`，以及一次直接撞到被写入中的 `.vue`）而 `EBUSY` 退出；已在 `watch.ignored` 加 `**/*.TMP`、`**/*~RF*`。这类崩溃是整进程退出，不是 HMR 报错，容易误判成代码问题。
