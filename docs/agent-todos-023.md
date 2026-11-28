# 待办 023 —— round-026 四份交付核实结论 + 下一轮派发

- 版本：v1.0（2026-11-28）
- 核实对象：`docs/refactor-consolidated-impl-001.md`（B76/B77）、`docs/refactor-consolidated-impl-002.md`（B60 + 阻塞取证）、`docs/refactor-consolidated-impl-003.md`（B78）、`docs/backend-refactor-consolidated-001-impl-001.md`（A106/A107/A108/A96/A109）
- 契约现状：**`docs/api-spec.md` v1.26**（本轮把 admin 章节补进契约，见 §0 结论 3）
- 核实方式：读代码行 + 查库 + **自己跑测试**，不采信交付方自述

---

## 0. 我的核实结论（先看这张表）

| 交付项 | 交付方自述 | 我的实测 | 判定 |
|---|---|---|---|
| A106 `app_user.role` + JWT 读库角色 | 完成 | `V12__user_role.sql` 有 `role varchar(16) NOT NULL DEFAULT 'USER'` + CHECK；`JwtAuthenticationFilter.java:57-69` 按库内 `role` 生成 `ROLE_ADMIN`/`ROLE_USER`；库里 `role` 分布 **ADMIN 1 / USER 300** | ✅ 成立 |
| A107 `GET /api/admin/stats` | 完成 | `AdminStatsController` + `AdminStatsResponse`（`range/totalCalls/totalTokensIn/totalTokensOut/estimatedCostCny/costNote/byPurpose/byDay/users`） | ✅ 成立 |
| A108 `/api/public/**` 仅 ADMIN | 完成 | `SecurityConfig.java:56` `hasRole("ADMIN")`、`:58` 同 | ✅ 成立 |
| A96 学科词表四端点 | 完成 | `AdminSubjectController` + `V13__subject_vocab.sql`；库内 `subject` **3 行**（`MATH`/`NETWORK` SEED+ACTIVE、`MODEL_KIN` MODEL+DISABLED 是合并测试残留） | ✅ 成立（**但种子只有 2 项**，见 §4 第 2 条） |
| A109 公共题列表 + 停用 | 完成 | `AdminPublicQuestionController`；库内 `public_question` **40 行全 `is_active`** | ✅ 成立 |
| 后端测试 | `62 / 0 / 0 / 11` | `mvnw -B test` → `Tests run: 62, Failures: 0, Errors: 0, Skipped: 11`、BUILD SUCCESS | ✅ 成立 |
| 迁移 | 到 V13 | `flyway_schema_history` `max(version)=13` | ✅ 成立 |
| B76 管理台骨架 + 守卫 | 完成 | `AdminLayout.vue`、`router/index.ts` `meta.requiresAdmin`、深色只作用 `.admin-shell` | ✅ 成立 |
| B77 看板（ECharts 只进 /admin） | 完成（真数据未验） | `AdminDashboardView.vue` + `echarts@6.1.0`；主入口 gzip 未增长 | ✅ 代码成立，**真数据可以验，见 §2.2** |
| B60 追问 composer | 完成 | `SolveView.vue` 走 `streamMessage` + 流后 `reloadMessages` | ✅ 成立 |
| B78 公共库页签 + 导入向导 | 列表完成、向导阻塞 | 列表/筛选/停用开关成立；`A110–A112` 全库 grep 0 命中 | ✅ 判定正确 |
| B58 系 / B72 系 | 阻塞 | `page.source` 仍 `PASTE|UPLOAD|CAPTURE`；`short_answer`/`card.origin`/`/api/me/stats` 全库 0 命中 | ✅ 判定正确 |

**一句话**：四份交付**没有虚报**。唯一需要纠正的是「开发库没有 ADMIN 账号」——**有**（见 §2.2）。

---

## 1. 本轮我改了什么（契约侧，只动文档）

`docs/api-spec.md` 升 **v1.26**，把已落地的管理台补进契约（此前是「先实现、后补文档」，两边都在摸黑）：

1. 新增 **§3.20 `subject` 学科词表**，表数 19 → **20**；
2. §3.1 `app_user` 增 `role` 行，并写明「**角色读库**，改角色即时生效」；
3. §4.1 新增 `userRole` / `subjectOrigin` / `subjectStatus` 三个枚举，并注明 `subject` 取值自此以词表为准；
4. **新增 §5.10 管理台 7 个端点**（stats / public-questions 列表 / PATCH / subjects 列表 / activate / disable / merge），DTO 逐个照抄实现，端点总数 55 → **62**（原合计改 §5.11）；
5. **§5.8 公共库三端点鉴权由「公开」改为 ADMIN**（A108 已实现），铁律 6 同步改为「已收紧」；
6. §5.1 `GET /api/auth/me` 补 `role` 字段说明——**实现还没返回，见 A113**。

两份手册的「依赖契约版本」行同步到 v1.26。

---

## 2. 后端待办

### 2.1 A113（必做，1 行字段 + 契约对齐）

**现状**：`demo/src/main/java/com/glean/domain/dto/MeResponse.java` 只有 `id / username / displayName / profile / profileCompleted / createdAt`，**没有 `role`**。而契约 v1.26 §5.1 已写 `role`，前端 `stores/admin.ts` 也已按 `me.role` 优先、探测 `/api/admin/stats` 兜底。

**要做**：
- `MeResponse` 增 `String role`（值域 `USER`/`ADMIN`），读库；
- 不要把它当鉴权依据（服务端仍是 `/api/admin/**` 的 403 说话）。

**验收判据**（逐条给命令级判据，别只截图）：
1. 普通用户登录 → `GET /api/auth/me` 的 `role` = `"USER"`；
2. `admin_demo` 登录 → `role` = `"ADMIN"`；
3. 把某用户 `UPDATE app_user SET role='ADMIN' WHERE username='<x>'` 后**不重新登录**，再查 `me` → `role` 变 `"ADMIN"`（证明读库、不是写进 token）；
4. 现有 `mvnw -B test` 仍 62/0/0/11。

### 2.2 三条「核对而非新功能」的项（请顺手确认，不改契约）

| 项 | 要确认什么 | 为什么 |
|---|---|---|
| `POST /api/admin/subjects/{code}/merge` 自合并 | `merge(MATH → MATH)` 现在返回什么？契约 v1.26 写「应拒绝」，若实现是直接返回 200 无操作，请告知，我改契约措辞而不是逼你加校验 | 自合并语义两可 |
| merge 的 `into` 非 ACTIVE | 契约写 `GLEAN-2009`，实现是否真的返回它？ | 契约不能凭空写错误码 |
| `MODEL_KIN` 残留行 | 库内 `subject` 有一行 `MODEL_KIN / DISABLED`（合并测试留的）。要么留着当样例，要么删掉——**别让它出现在管理台列表里让人误以为是真实数据** | 干净数据便于验收 |

### 2.3 A110–A112（CSV 导入，包 B 剩余）

预检 / 执行 / 批次回滚三个端点 + 审计表 `public_import_batch` / `public_import_row`，迁移从 **V14** 起。
设计和判据见 `docs/public-library-admin-001.md`；前端 `AdminPublicQuestionsView.vue` 的导入按钮已按「禁用 + tooltip」占位，端点一落即可接。
**提醒**：导入校验必须复用 `docs/public-library/tools/verify.mjs` 那套规矩的子集，否则会出现「离线过、线上不过」两套标准。

---

## 3. 前端待办

### 3.1 B71（最高优先，当前唯一用户可见故障）

**现象**：A108 把 `/api/public/**` 收紧为仅 ADMIN，但主站「个人库 → 公共库」页签仍对所有用户可见（B21 时代实现）→ **普通用户点进去就是 403**。后端交付文档 §3 也明确写了「前端影响：普通用户的公共库页签必须去掉或降级」。

**要做**（最小修复，不扩范围）：
- 非管理员**不渲染**该页签（`me.role === 'ADMIN'` 才显示；A113 未落前可沿用 `stores/admin.ts` 的 `capability`）；
- 直链 `/library/public`（或现路由）被普通用户访问 → 重定向回个人库，并给一次 `ElMessage` 说明「公共库已移至管理台」，不要弹红色错误。

**验收判据**：
1. 普通用户登录 → 侧栏/页签里**没有**「公共库」，`document.body.innerText` 不含「公共库」；
2. 直接输 URL 访问 → 落到个人库，无 4xx 请求、无页面异常；
3. `admin_demo` 登录 → 管理台 `/admin/public-questions` 正常，主站不重复出现公共库入口。

### 3.2 B77 真数据复跑（不是新功能，是补验收）

交付方称「开发库没有 ADMIN 账号，无法验真数据」——**不成立**：`admin_demo / admin12345`（uid 312，`role=ADMIN`，仅本地）就是管理员账号。
请用它在真后端上复跑看板，判据：
1. 4 个 KPI 有非零真实值（`totalCalls` 应 ≥ 千级，库里确有 `llm_call_log`）；
2. 两张图都有数据点（`byDay` 至少 1 天）；
3. 成本金额**必须**与 `costNote`（`估算·价目未校准`）同屏；
4. 切 `from`/`to` 后数字变化，刷新后不报错。

### 3.3 B78 导入向导

阻塞在 A110–A112（§2.3）。**不要先造字段**——等端点落地后按契约 §5.10 之后的导入章节接（那一节我会随端点一起写进 v1.27）。

### 3.4 B58 系 / B72 系（继续阻塞，解阻条件写清楚）

| 编号 | 解阻条件（缺一不可） |
|---|---|
| B58 / B59 / B64 / B65 / B66（对话式） | ① 契约 v1.27：`page.source` 增 `TEXT`、`POST /api/pages` 的 `text` 入参与 `file` **二选一**、`question.short_answer` 字段与「后端从 `【短答案】…` 解析」的说明；② 后端 A97–A101 落地 + `V14` 迁移 |
| B63（答案索引卡） | 同上 + `short_answer` 真的从 solve 输出里解析出来（有值可渲染） |
| B72–B75（我的页 + 卡片自动化） | 契约 v1.28：`card.origin`、`GET /api/me/stats` 的**响应形状逐字给出**（字段名不接受前端推断） |

---

## 4. 请所有者拍板的三件事

1. **B71 是否立刻做？** 普通用户点「公共库」现在吃 403，属于我这轮核实发现的唯一**线上可感知**缺陷。我建议立刻做（约 0.3 人日，不动后端）。
2. **学科种子要不要补到 10 项？** 现在只有 `MATH`/`NETWORK`。包 E（学科自动识别）之前，只有 2 项意味着题目全挤在两个学科里；`docs/subject-open-vocab-001.md` 原设计是 10 项种子。要么现在补（纯数据，一次 SQL），要么明确「等包 E 一起做」。
3. **5173 前端谁起？** 现在 5173 是 DOWN 的（vite 没了），8080 是别人的实例但健康 `UP`。要我起就说一声（我用 full-access 在 `web` 下 `npm run dev`，之后只能走 `http://localhost:5173`）。

---

## 5. 一句话给两端

- **后端**：只做 A113（`me.role`），再做 A110–A112；admin 七端点已进契约，按 §5.10 对齐即可，**别再改字段名**。
- **前端**：先做 B71（隐藏公共库页签），再用 `admin_demo` 复跑 B77 真数据；B58 系/B72 系继续等契约，**不要自造 `text`/`short_answer`/`origin`/`me/stats`**。
