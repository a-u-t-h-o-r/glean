# 前端回执：B91 完成、B88 自证、B89/B90 被环境阻塞（001）

> 对应 `docs/agent-todos-028.md` §2 的前端待办。本文只记录本轮做了/没做什么、证据落在哪一行、以及阻塞我的具体环境状态。

## 1. 结论表

| 项 | 状态 | 证据 |
| --- | --- | --- |
| **B91**「我的」页显示注册时间 + 管理员徽标 | ✅ 完成 | 代码 + 拦截式 8/8（`web/.tmp/ui-b91.mjs`） |
| **B88** 待定区学科徽标改走词表 | ✅ 完成（上一轮已改，本轮补自证） | `web/src/views/PendingView.vue:7`、`:20`、`:77-78`；拦截式 5/5（`web/.tmp/ui-b88.mjs`） |
| **B89** 词表自证（subject 表加一项 → 界面自动可见） | ⛔ 被环境阻塞 | 本机 `15432`/`8080` 均未监听、docker 管道不存在 → 无法加行、无法跑真接口 |
| **B90** B84/B86/B87 真链路复跑 | ⛔ 被环境阻塞 | 同上；上一轮真链路 15/15 的结论在 `docs/agent-todos-026-impl-001.md` §5 |
| 顺手：卡片统计卡 hint 只显示一个「张」 | ✅ 修掉 | `copy.ts` 新增 `me.cardsHint: '已建卡片'`，`ProfileView.vue` 改成「已建卡片 N 张」 |
| 顺手：`docs/acceptance-checklist-001.md` §B 按 agent-todos-028 §1 审计结果改写 | ✅ 已改 | 见该文件 §B（B-02/B-03/B-07 标「已确认非缺陷」，B-04 改口径说明，B-08 标待裁决） |

## 2. B91 实现细节

### 2.1 新增文件

`web/src/utils/datetime.ts`（新）

```ts
export function formatLocalDateTime(iso: string | null | undefined): string | null {
  if (!iso) return null
  const date = new Date(iso)
  if (Number.isNaN(date.getTime())) return null
  const ymd = `${date.getFullYear()}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())}`
  return `${ymd} ${pad2(date.getHours())}:${pad2(date.getMinutes())}`
}
```

为什么不用 `toLocaleString()`：不同浏览器/语言环境回退格式不稳定（有的带「上午」、有的用 `/`），同一条数据在两个浏览器上会长得不一样。这里按本地时区显式拼装，格式固定 `YYYY-MM-DD HH:mm`；解析失败返回 `null`，占位文案由调用方给（工具函数里不写中文）。

### 2.2 `web/src/views/ProfileView.vue`

- `:5-6` 增加 `import { formatLocalDateTime } from '@/utils/datetime'`
- `:16-24` 新增两个 computed：

```ts
const createdAtText = computed(() => formatLocalDateTime(auth.me?.createdAt) ?? COPY.me.createdAtUnknown)
const isAdmin = computed(() => auth.me?.role === 'ADMIN')
```

- 账号区加标题行 + 徽标（`:100-105`）：

```html
<div class="profile-card__head">
  <h2 class="profile-card__title">{{ COPY.me.accountTitle }}</h2>
  <el-tag v-if="isAdmin" type="warning" effect="plain" class="profile-card__role">
    {{ COPY.me.roleBadgeAdmin }}
  </el-tag>
</div>
```

- 账号区新增一行（`:112-115`）：`<dt>{{ COPY.me.createdAtLabel }}</dt>` + `<dd class="profile-row__created">{{ createdAtText }}</dd>`
- 样式：`.profile-card__head/__title/__role`、`.profile-row__created { font-variant-numeric: tabular-nums }`（数字等宽，时间不跳字）

### 2.3 文案（`web/src/utils/copy.ts` 的 `me` 段）

```ts
createdAtLabel: '注册时间',
createdAtUnknown: '—',
roleBadgeAdmin: '管理员',
cardsHint: '已建卡片',
```

`npm run check:copy` 通过（无裸中文、无禁词）。

### 2.4 约束遵守情况

- **没有**改后端 `MeResponse`、**没有**新增 `/api/me/profile` 之类端点；`Me.createdAt` 与 `Me.role?` 早就在 `web/src/api/types.ts:85`、`:87` 声明。
- `role` 只用于展示：`/admin` 的准入仍由路由守卫 + `/api/admin/**` 的 403 决定（`web/src/stores/admin.ts` 的 `ensure()`），本页不参与。
- USER 不显示任何角色标签（不出现「普通用户」）。

## 3. B91 验收证据（拦截式 8/8）

脚本 `web/.tmp/ui-b91.mjs`；本机后端未起，故用 `page.route` 只拦 `/api/...`（不拦 vite 的 `/src/api/*.ts` 模块请求）造 `/api/auth/me` 与 `/api/me/stats`。

| # | 断言 | 结果 |
| --- | --- | --- |
| 1 | USER：账号区有「注册时间」行 | PASS（昵称/用户名/注册时间） |
| 2 | USER：注册时间按本地时区渲染 | PASS `2026-11-28 19:18`（源数据 `2026-11-28T11:18:00Z`，Asia/Shanghai +8） |
| 3 | USER：不直接显示 ISO 原文 | PASS |
| 4 | USER：不出现「普通用户」标签 | PASS |
| 5 | USER：无管理员徽标 | PASS `null` |
| 6 | ADMIN：显示「管理员」徽标 | PASS |
| 7 | ADMIN：注册时间同样本地化 | PASS |
| 8 | 无页面异常 | PASS |

截图：`web/.tmp/shots/b91-me-user.png`（无徽标）、`b91-me-admin.png`（有「管理员」徽标）。

## 4. B88 自证（上一轮已改，本轮贴代码行 + 5/5）

- `web/src/views/PendingView.vue:7` → `import { useSubjects } from '@/composables/useSubjects'`
- `:20` → `const { labelOrNull, load: loadSubjects } = useSubjects()`
- `:77-78` → `function subjectLabel(item) { return labelOrNull(item.subject) }`
- 模板 `:138` → `<el-tag v-if="subjectLabel(item)" size="small" type="info">{{ subjectLabel(item) }}</el-tag>`

脚本 `web/.tmp/ui-b88.mjs`（词表桩里加了前端不认识的 `TESTSUB`）：

| # | 断言 | 结果 |
| --- | --- | --- |
| 1 | `MATH` 显示词表 label「数学」 | PASS |
| 2 | 词表新增项 `TESTSUB` 自动显示「测试学科」 | PASS |
| 3 | 词表里没有的 code 不显示徽标、也不裸出 code | PASS |
| 4 | 页面不出现硬编码的「网络」污染 | PASS |
| 5 | 无页面异常 | PASS |

**与待办的差异（需你确认）**：待办写的是 `labelOf`，我实际用的是 `labelOrNull`。原因：`labelOf` 在词表未命中时会回退到写死的 `MATH→数学 / NETWORK→网络`（`web/src/composables/useSubjects.ts:19-20`），等于把硬编码又留了一条后路；`labelOrNull` 在词表未命中时返回 `null`，徽标直接不渲染。两者都满足「词表新增一项自动显示」；如果你要的是「词表挂了也要显示 MATH/网络」，一行改回 `labelOf` 即可。

## 5. B89 / B90 为什么没做（具体环境状态）

本轮开工时探测：

```
15432 -            # 数据库容器端口未监听
8080  -            # 后端未起
8000  -            # 假上游未起
5173  LISTEN 9008  # 只有前端在跑
docker ps → failed to connect to the docker API at npipe:////./pipe/dockerDesktopLinuxEngine
```

即 **Docker Desktop 没启动**，所以数据库起不来、后端起不来。B89（往 `subject` 表插一行）与 B90（真链路复跑）都必须连真库/真后端，不能用拦截式替代——那样验的就不是「后端是否下发」。

环境恢复后请按这两步跑（我可以直接接手）：

```powershell
# 1) 起库与后端（Docker Desktop 先手动启动）
cd D:\javaspace\Agent\Glean
docker compose up -d
# 2) 起后端（local 档；要假数据就 local,local-fake + 假上游 :8000）

# 3) B89：词表加一项（只用 SQL，不改前端代码）
docker exec -i demo-db psql -U glean -d glean -c "insert into subject (code,label,origin,status,sort_order) values ('TESTSUB','测试学科','ADMIN','ACTIVE',99) on conflict (code) do update set status='ACTIVE', label='测试学科'"
# 4) 跑验收
$env:TEMP='D:\javaspace\Agent\Glean\web\.tmp-browser'; $env:TMP=$env:TEMP
node web/.tmp/ui-027.mjs    # B89：工作台/个人库/改学科三处下拉都出现「测试学科」
node web/.tmp/ui-026-real.mjs  # B90：真链路（含 Idempotency-Key、单次 me/stats、单次 meta/subjects）
```

B90 上一轮的真链路结果（后端当时是活的）：`docs/agent-todos-026-impl-001.md` §5，`ui-026-real.mjs` **15/15**，其中包含「`/me/stats` 只发 1 次」「词表只拉 1 次」「`POST /api/pages` 带 `Idempotency-Key`」。

## 6. 三闸门

| 闸门 | 结果 |
| --- | --- |
| `npm run typecheck` | exit 0 |
| `npm run check:copy` | 文案检查通过：无裸中文、无禁词 |
| `npm run build` | ✓ built in 7.97s；`index-DIeus3Un.js` 1,108.27 kB / gzip 367.78 kB；`ProfileView-Bn95KQBf.js` 3.96 kB / gzip 1.59 kB；`ProfileView-CYcjh2vp.css` 1.89 kB |

## 7. 复跑

```powershell
cd D:\javaspace\Agent\Glean\web
npm run typecheck; npm run check:copy; npm run build
$env:TEMP='D:\javaspace\Agent\Glean\web\.tmp-browser'; $env:TMP=$env:TEMP
node .tmp\ui-b91.mjs   # 8/8
node .tmp\ui-b88.mjs   # 5/5
```
