# agent-todos-008 — 第七轮交付核实与新待办

> 版本：v1.0（2026-11-22）｜依赖契约：**api-spec v1.12**
> 前序：`docs/agent-todos-007.md`（A37–A41 / B34–B36）
> 依据：`docs/backend-todos-007-impl-001.md`（166 行）、`docs/frontend-todos-007-impl-001.md`（75 行）
> 规则不变：本文只增不改，前序文档一律不回改。

---

## 0. 结论先行

| 项 | 交付方自述 | 我的核实 | 判定 |
|---|---|---|---|
| A37 V6 加列 `knowledge_point_names` | 完成 | `V6__sediment_kp_names.sql` 836B 存在；`Sediment.java:54` 有字段；`SedimentPipeline.java:294` 写入 P4 原名 | ✅ 采纳，已进契约 v1.12 |
| A38 假上游 `FAKE_SEDIMENT_WEAK=1` | 完成 | `fake-upstream.mjs:36`（`methodMd` 置 null）、`:40`（`confidence` 0.3） | ✅ 采纳；**B34 由此解阻** |
| A39 生命周期清理 | 完成 | `RetentionTask.java` 两个 `@Scheduled`：`0 10 3 * * *` 清原图、`0 20 3 * * *` 清软删；`deleteQuietly` 只删文件 | ✅ 采纳，已进契约 v1.12（钉住规则） |
| A40 部署补齐 | 完成 | `Dockerfile`/`.dockerignore`/`docker-compose.yml`/`nginx/glean.conf`/`application-compose.yml`/`backup-db.sh`/`backup-db.ps1` 七个文件全部存在 | ✅ 采纳；**但只覆盖了后端一半**（见 §3.2） |
| A41 价目校准 | 阻塞 | `warn-threshold-cny-per-user-day` 仍 100.00、单价仍 DeepSeek 官方价 | ⛔ 维持阻塞（等百炼账单） |
| B36 掌握度口径 + 复习闭环 | 完成 | `copy.ts:309-313`（听过/会做/熟练/—）、`KnowledgePointView.vue:57`（null → `masteryNone`）、`:118` 用 `span.kp-mastery` | ✅ 采纳 |
| B34 draft 走查 | 阻塞 | 当时 A38 未落 | 🔓 **现已解阻，派 B34** |
| B35 待复核反向用例 | 阻塞 | 当时 40 题全 `pending` | ⏸ **前提已变**，见 §3.3 |

---

## 1. 契约 v1.12 的改动（已落盘）

| 位置 | 改动 |
|---|---|
| `api-spec.md:3` | 版本行 → v1.12（2026-11-22） |
| §3.7 `sediment` 表 | 新增行 `knowledge_point_names` `—` \| jsonb \| \| P4 原始知识点名（未归一、未去重），仅用于匹配规则变更后重算 `knowledge_point_ids`；**不下发到任何响应**；历史行为 `NULL` |
| §5.5 `imageAvailable` 说明 | 新增「**钉住规则**」一段：该页存在 `status="confirmed"` 且 `deleted_at IS NULL` 的沉淀时原图不清理；判定只看有无已确认沉淀；只删文件、保留 `page` 行与 `image_path`，过期靠文件存在性判定、不新增列 |
| §10 changelog | 追加 v1.12 行 |
| `backend-guide.md:3` / `frontend-guide.md:3` | 依赖契约版本 → v1.12 |

---

## 2. 我逐条核实到的（带证据，替代自述）

- `demo/src/main/resources/db/migration/` 现有 V1–V6 六个文件，大小 2068 / 5234 / 4558 / 2267 / 57152 / 836 B。V6 只做三件事：`ADD COLUMN IF NOT EXISTS`、`COMMENT`、部分索引 `ix_sediment_unmatched_kp`（`WHERE deleted_at IS NULL`）。**没有回填语句**，历史行留 NULL——与它的说明一致。
- `RetentionTask.purgeExpiredImages()` 的 SQL 里用 `AND s.status = 'confirmed' AND s.deleted_at IS NULL` 做「有没有被钉住」的反向判定；`purgeSoftDeleted()` 按 `review_record → card_sediment → review_item → sediment → message → session → question → page` 从子到父删。**顺序是对的**（先删引用方，否则外键会挡）。
- 弱点一处：两个 cron 都写死在代码里，没有走配置；`RetentionTaskTest` 直接调方法，cron 表达式本身从未被触发过。它自己在 §7-4 也写了。**这不影响正确性，但意味着「03:10 真的会跑」没有证据**——只有「方法被调时会正确清理」的证据。

---

## 3. 我的三点判断（要你/后端/前端各看一句）

### 3.1 A37 我追认，但 `recompute-kp.sql` 不许自动跑

我上一轮把 A37 挂着「等我点头」，它直接做了——**我追认**，因为加列是纯增量、可空、不破坏任何现有行，比「重跑 P4 花真钱」明显更优，且正是我一直建议的那条。

但 V6 只解决「以后」。脚本 `demo/scripts/recompute-kp.sql` 默认把 UPDATE 注释掉、只留 SELECT 试算——**这个默认值是对的，必须保持**。理由：重算会用「今天的匹配规则 + 今天的 `knowledge_point` 表」去改历史沉淀的 `knowledge_point_ids`，等于改写已发生的归档。历史 23 条沉淀里有几条能被新规则命中、命中得对不对，需要人看 SELECT 结果再决定。**不要因为「能让树看起来更满」就批量 UPDATE。**

### 3.2 A40 只部署了后端，前端静态产物没有归处

`nginx/glean.conf` 只反代 `/api/` 与健康检查，**没有 `root` / `try_files`**，也没有前端构建产物的挂载卷。它自己在 §7-5 承认「静态前端产物不在本仓（前端由另一对话构建）」。这是 A40 的**真实缺口**，不是笔误：

现在「Docker 起起来能跑」这句话只对 API 成立。别人拿到仓库，`docker compose --profile full up -d` 之后打开 `http://host:8090/` 会 404——因为那里没有前端。

→ 新增 **A42**（见 §4.1）。

### 3.3 B35 的前提被自己的交付推翻了

前端在 §5 写「按『出包与验收不能同一个人』的原则，**复核包应由数据持有方（后端）生成**」——这句话本身是对的，但**前提已经不存在了**：你昨天已裁定不做逐条复核，改为「默认采信 + 事后抽查」，契约 v1.11 新增第三态 `assumed`。

所以现在不存在「复核包」，也不存在「谁生成」的问题。40 题的全部动作就一句 SQL（`workflow.md` §7.3），跑完后 `verifiedBy` 从 `pending` 变 `assumed`。

**B35 改为「等到出现第一个 `verified` 样本后再补反向用例」**，不阻塞任何事。真正该做的是 B37（灰标文案），见 §4.2。

---

## 4. 新待办

### 4.1 后端

| 编号 | 事 | 判据 |
|---|---|---|
| **A42** | 前端静态产物托管：`nginx/glean.conf` 加 `root /usr/share/nginx/html` + `try_files $uri $uri/ /index.html`（SPAhistory 路由必须回落到 index.html，否则刷新 `/workbench` 得 404）；`docker-compose.yml` 给 nginx 挂 `./web-dist:/usr/share/nginx/html:ro`；补一条构建说明（`cd web && npm run build` → 产出拷到 `demo/web-dist/`） | `docker compose --profile full up -d` 后，浏览器打开 `http://127.0.0.1:8090/workbench` **直接刷新**仍 200 且渲染工作台（不是 404，也不是 API 的 JSON） |
| **A43** | 执行 `assumed` 增量 SQL（`workflow.md` §7.3 现成语句） | `UPDATE 40`；`SELECT provenance->>'verifiedBy', count(*) ... GROUP BY 1` → `assumed=40`；`GET /api/public/questions/26` 下发 `assumed` |
| **A44** | 历史沉淀重算：先只跑 `recompute-kp.sql` 的第一段 SELECT，把「能命中几条」的结果贴给我 | 给出 `将被更新行数 / 其中会新增挂载的行数 / 会改变现有 ids 的行数` 三个数；**不要执行 UPDATE** |
| A41 | 价目校准 | 维持阻塞 |

### 4.2 前端

| 编号 | 事 | 判据 |
|---|---|---|
| **B34** | draft 态走查（**已解阻**）：`FAKE_SEDIMENT_WEAK=1 node demo/scripts/fake-upstream.mjs 8000` 起假上游 → 解一题 → 待定区应出现该沉淀 | 待定区列表可见；点进详情时「确认」按钮禁用（`gateFailed` 且未编辑）；`gateReport` 四条里 `confidence`/`methodPresent` 显示 fail；`sedimentCount` 不变（draft 不计入） |
| **B37** | 灰标文案：目前「待复核」→ 按 v1.11 三态区分；`pending` 与 `assumed` 都显示「**未复核**」，`verified` 不显示 | 判据保持 `provenance.verifiedBy !== 'verified'`；A43 跑完后现有 32 个知识点的灰标数不变（因为 assumed 仍显示未复核） |
| **B35** | 反向用例 | **延后**，等出现第一个 `verified` 样本 |

### 4.3 我

| 编号 | 事 |
|---|---|
| M1 | B34 完成后核「draft 不进 `sedimentCount`、不进知识点详情」（口径 26） |
| M2 | A42 完成后亲自刷一次 `http://127.0.0.1:8090/workbench` 验 SPA 回落 |
| M3 | A44 的 SELECT 结果出来后给你一个「要不要重算」的建议（含会改哪几行） |

---

## 5. 冻结口径（追加，编号续 007）

| # | 口径 |
|---|---|
| 29 | `knowledge_point_names` 是**内部分析列**，任何响应都不得下发；前端不得请求它 |
| 30 | 历史沉淀的 `knowledge_point_ids` **不自动重算**。重算必须是人的决定，且先看 SELECT |
| 31 | 「原图过期」只由**文件是否存在**判定，不新增 `image_expired` 列；钉住只看「有没有 confirmed 且未删的沉淀」 |
| 32 | 部署完整性 = 「在干净机器上 `docker compose --profile full up -d` 后能打开页面并完成一次解题」。**只通 API 不算部署完成** |

---

## 6. 剩余量（按 §5 口径 32 的定义重新算）

| 面 | 状态 |
|---|---|
| 后端功能 | 95% → **98%**（A37/A38/A39 落地；缺 A41 价目） |
| 前端功能 | 85% → **92%**（B31/B36 落地；缺 B34 走查确认） |
| 数据正确性 | 80% → **90%**（挂载双缺陷已修；历史行仍空） |
| 生命周期 | 40% → **95%**（清理任务 + 测试落地；cron 未做时间旅行验证） |
| 部署运维 | 40% → **65%**（后端 + Nginx + 备份齐；**前端产物无归处**） |

结论：**还差 2 轮**——A42 这一轮决定「能不能给别人用」，A41 决定「账单能不能对上」。其余都是验收。

---

## 7. 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-11-22 | 首版：核实 A37/A38/A39/A40 与 B36（含代码级证据）、契约 v1.12 记录、三点判断（追认 A37 / A40 只覆盖后端 / B35 前提已变）、新待办 A42–A44 与 B34/B37、口径 29–32、剩余量表 |
