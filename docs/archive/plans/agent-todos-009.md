# agent-todos-009 — 第八轮交付核实与新待办

> 版本：v1.0（2026-11-22）｜依赖契约：**api-spec v1.13**
> 前序：`docs/agent-todos-008.md`（A42–A44 / B34 / B37）
> 依据：`docs/backend-todos-008-impl-001.md`（129 行）、`docs/frontend-todos-008-impl-001.md`（93 行）
> 规则不变：本文只增不改，前序文档一律不回改。

---

## 0. 结论先行

| 项 | 自述 | 我的核实 | 判定 |
|---|---|---|---|
| **A42** 前端静态托管 | 完成，`/workbench` 刷新 200 | 我自己打了 3 个 URL：`/`、`/workbench`、`/library` 均 **200 text/html（457B）**；`nginx.conf` 有 `root /usr/share/nginx/html` + `location / { try_files $uri $uri/ /index.html; }`；compose 有 `./web-dist:/usr/share/nginx/html:ro` | ✅ 机制成立 |
| **A43** `assumed` 增量 | `UPDATE 40` → 全 `assumed` | 无法直连 DB 复核；但前端 `ui-b37.mjs` 实测 `verifiedBy 分布 {"assumed":40}`，且灰标仍显示（判据 `!== 'verified'`） | ✅ 采纳（数据侧以你库为准） |
| **A44** 历史重算试算 | 6 行候选 / 0 新增 / 0 改变 | 6 行全是 V6 之后写入的（names 非空），`new_ids` 与 `old_ids` 只是顺序差异 | ✅ 结论正确，见 §3.1 |
| **B34** draft 走查 | 14/14 PASS | 独立环境 8001/8081/5199；`draft` 不进 `sedimentCount`（0→0）、确认按钮禁用并给原因 | ✅ 采纳 |
| **B37** 灰标文案 | 「待复核」→「未复核」 | `copy.ts:250` `unverified: '未复核'` | ✅ 采纳；**但部署包是旧的**，见 §3.2 |
| **CI-13** 待定区 DTO 与契约不符 | 前端提出 | `SedimentPendingItem.java` 只有 `id/stemMd/status/confidence/gateReport`；契约 §5.5 说「`items[]` 额外含 `gateReport`」（暗示基类 `SedimentSummary`，含 `subject` 等） | ✅ 真冲突，已裁定并进契约 v1.13 |
| A41 价目校准 | 阻塞 | 阈值 100.00 未动 | ⛔ 维持 |
| B35 反向用例 | 延后 | 全 `assumed`，仍无 `verified` 样本 | ⏸ 延后 |

---

## 1. 契约 v1.13 的改动（已落盘）

| 位置 | 改动 |
|---|---|
| `api-spec.md:3` | 版本行 → v1.13（2026-11-22） |
| §5.5 `GET /api/sediments/pending` | `items[]` 明确为**精简 DTO `SedimentPendingItem`**（6 字段 `id`/`stemMd`/`status`/`subject`/`confidence`/`gateReport`），**不是** `SedimentSummary`；`version`/`errorCauseSource`/`knowledgePointIds`/`updatedAt`/`embedding` 等一律不下发，要用请按 `id` 取详情 |
| §5.5 示例 | 补 `"subject": "MATH"`，并注明**必填**（待定区要显示科目标签） |
| §10 changelog | 追加 v1.13 行（记 CI-13 与「后端需补 `subject`」） |
| `backend-guide.md:3` / `frontend-guide.md:3` | 依赖契约版本 → v1.13 |

**裁定理由**：契约原句「`items[]` 额外含 `gateReport`」里的「额外」隐含了 `SedimentSummary` 这个基类，但示例本身写的是 5 字段精简形状——**契约自己内部不一致**，实现选了示例那一侧。待定区是「快速分诊列表」，塞全量摘要既浪费又有 `version` 误用的前置风险（v1.10 已为此栽过一次）。所以**收窄契约**，只补一个 UI 真的需要的 `subject`。

---

## 2. 我亲自跑的核实（不是转述）

```
GET http://127.0.0.1:8090/          → 200 text/html len=457 <!doctype html> <html lang="zh-CN">
GET http://127.0.0.1:8090/workbench → 200 text/html len=457
GET http://127.0.0.1:8090/library   → 200 text/html len=457
```

三条都回同一份 index.html → **SPA history 回落确实生效**，A42 这一条成立。

`nginx/glean.conf` 关键行：`:7 root /usr/share/nginx/html;`、`:8 index index.html;`、`:39 location /assets/`（`:42 try_files $uri =404`，长缓存只在真文件上）、`:46 location /`（`:47 try_files $uri $uri/ /index.html`）。

---

## 3. 三点判断

### 3.1 A44 的答案是「不重算」，而且这条路对历史行是死的

三个数（6 / 0 / 0）说明：能命中重算的 6 行**全是 V6 之后写入的**，`new_ids` 与 `old_ids` 集合完全相同，差别只是 `[19,20]` 与 `[20,19]` 的顺序。

而真正需要救的历史沉淀 `knowledge_point_names IS NULL`——**没有原始名这个事实，任何匹配规则都无从下手**。所以：

- 这 6 行**不执行 UPDATE**（跑一遍只会重排数组、刷新 `updated_at`，污染「沉淀有没有被人动过」的观感）。
- 历史行只有一条路：**重跑 P4**（花真钱）。现在不做——等真实使用里出现「我明明解过这题，树上却没挂」的具体抱怨，再针对那几条单独跑。
- `recompute-kp.sql` 的 UPDATE 段**继续保持注释**，它的价值不是「跑」，是「以后规则再变时能算一遍看看差多少」。

### 3.2 8090 现在跑的是**两轮前的旧前端**（这一条是这轮最重要的发现）

我比对了两个 `index.html`：

| 位置 | 时间 | MD5 前 8 位 |
|---|---|---|
| `web/dist`（刚构建的） | 11-22 **16:30** | `23ACE66C` |
| `demo/web-dist`（Nginx 正在发） | 11-22 **14:26** | `9D865596` |

再直接查部署包里的字符串：

```
index-B1KpkPmt.js  bytes=1097739
含 '待复核' = True   含 '未复核' = False   含 subjectLabel = False
```

也就是说：**你现在打开 `http://127.0.0.1:8090/` 看到的还是「待复核」，B34 那个科目空标签的修复也没进去。** B37 的代码是对的、构建产物是对的（`web/dist` 16:30），错在中间那一步「拷到 `demo/web-dist`」是人工动作，没人做。

它自己在 §2.2 提醒过「web-dist 是副本不是构建钩子」——提醒是对的，但提醒不能替代机制。**A42 的验收判据当初只写了「能打开页面」，这是我写漏了**：应该写成「部署包里的字符串与源码一致」。→ A45。

### 3.3 A43 打坏了公共库自己的自检，这条归维护者

`docs/public-library/tools/verify.mjs:117` 断言 `p.verifiedBy !== 'pending'` 就报错，`:124` 的用例名也叫「verifiedBy 全部 pending」，`:246` 打印「未复核题占比 100%」。A43 之后这三处全错。

**不要删检查**（那是唯一的回归护栏），改判据：`verifiedBy` ∈ `{assumed, verified}`，并把它改名为「无遗留 `pending`」。这属 `docs/public-library/` 的范围——按分工归公共库维护者，不归后端也不归我。→ A47。

---

## 4. 新待办

### 4.1 后端

| 编号 | 事 | 判据 |
|---|---|---|
| **A45** | 重新生成部署包 + **防漂移**：跑 `demo/scripts/build-web-dist.ps1` 覆盖 `demo/web-dist`；并在 `docker-compose.yml` 的 nginx 服务或部署说明里把「先 build-web-dist、再 compose up」串成一条命令（不要把 `web/` 的 dist 直接挂给 Nginx——`demo/web-dist` 才是部署事实） | `docker exec demo-nginx sh -c "grep -c 未复核 /usr/share/nginx/html/assets/index-*.js"` ≥1 **且** `grep -c 待复核` = 0 **且** `grep -c subjectLabel` ≥1；浏览器打开 8090 的知识点弹窗看到「未复核」 |
| **A46** | CI-13 后端侧：`SedimentPendingItem` 补 `subject`（`MATH`/`NETWORK`），来源 `question.subject` | `GET /api/sediments/pending` 的 items 每项含 `subject` 且非空；前端待定区的科目标签自动出现（前端已有 `subjectLabel` + `v-if`，无需改代码） |
| A41 | 价目校准 | 维持阻塞（等百炼账单） |

### 4.2 前端

| 编号 | 事 | 判据 |
|---|---|---|
| **B38** | 部署包复核（等 A45）：在 8090 上走一遍「待定区 → 详情 → 编辑 → 确认」与「知识点弹窗灰标」 | 灰标文案为「未复核」；待定区科目标签显示「数学/网络」（A46 到位后）；`/workbench` 刷新不 404 |
| B35 | 反向用例 | 延后（等 `verified` 样本） |

### 4.3 公共库维护者

| 编号 | 事 | 判据 |
|---|---|---|
| **A47** | `tools/verify.mjs` 的 ④ 断言改判据：`verifiedBy ∈ {assumed, verified}`，用例名改「无遗留 pending」，`:246` 的统计行同步改 | `node tools/verify.mjs` exit 0，且输出里不再出现「全部 pending」字样；**检查项数量不减少**（仍是 9 项） |

### 4.4 我

| 编号 | 事 |
|---|---|
| M1 | A45 完成后，我自己再 `curl` 一次 + 查 bundle 字符串，确认部署包与源码一致（这轮就是把「机制成立」误当「部署完成」才漏掉的） |
| M2 | A46 完成后核 items 的 6 个字段齐全、无多余字段 |

---

## 5. 冻结口径（追加，编号续 008）

| # | 口径 |
|---|---|
| 33 | **部署完成 = 容器里发放的产物与源码一致**。「页面能打开」不算，必须能证明「这份 bundle 是这次构建出来的」——判据是部署包里出现的字符串/哈希与源码对得上 |
| 34 | `demo/web-dist/` 是**构建产物**，禁止当源码改、禁止当「事实源」；唯一事实源是 `web/src` + `web/dist` |
| 35 | `assumed` 是**有意的数据状态**，任何自检脚本的判据都写「无遗留 `pending`」，不写「全等于某值」 |

---

## 6. 剩余量

| 面 | 状态 |
|---|---|
| 后端功能 | 98%（缺 A41 价目、A46 一个字段） |
| 前端功能 | 92%（代码齐；**部署包落后两轮**） |
| 数据正确性 | 90%（挂载双缺陷已修；历史行不可救，只能重跑 P4） |
| 生命周期 | 95%（cron 未做时间旅行验证） |
| 部署运维 | 65% → **75%**（SPA 回落 + 备份 + 三容器成立；缺产物同步机制） |

结论：**再 1 轮**就能到「可以给别人用」——A45（产物同步）+ A46（一个字段）+ A47（自检判据）。A41 价目是账务正确性，不挡使用。

---

## 7. 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-11-22 | 首版：核实 A42/A43/A44 与 B34/B37（含我亲自 curl 8090 与 bundle 字符串证据）、契约 v1.13（CI-13 收窄 + `subject` 必填）、三点判断（A44 不重算 / **部署包落后两轮** / verify.mjs 归维护者）、新待办 A45–A47 与 B38、口径 33–35 |
