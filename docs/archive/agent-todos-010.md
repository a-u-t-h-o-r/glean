# agent-todos-010 — 第九轮交付核实与新待办

> 版本：v1.0（2026-11-23）｜依赖契约：**api-spec v1.13**（本轮无契约改动）
> 前序：`docs/agent-todos-009.md`（v1.0，A45–A47 / B38）
> 依据：`docs/backend-todos-009-impl-001.md`（130 行）、`docs/frontend-todos-009-impl-001.md`（92 行）、`docs/frontend-todos-009-impl-002.md`（44 行，**注意不是根目录那份，实际在 `docs/` 下**）、`docs/public-library-update-001.md`（143 行）
> 规则不变：本文只增不改，前序文档一律不回改。

---

## 0. 结论先行

| 项 | 自述 | 我的核实 | 判定 |
|---|---|---|---|
| **A45** 部署包重建 | 容器内 `未复核`=1、`待复核`=0 | 我下载容器里的 `index-BnS1iCBn.js` 与本地 `web/dist` 同名文件 **MD5 完全相同**；两边 `未复核`=1、`待复核`=0、`数学`=1；`KnowledgePointView-BOPcekJn.css` 里 `kp-unverified`=1、`kp-mastery`=1 | ✅ 通过，且是 **hash 级**证据 |
| **A46** pending 增 `subject` | 六字段、`question.subject → sediment.subject → "MATH"` 回落 | `SedimentPendingItem.java` record 六字段顺序正确（`id/stemMd/status/subject/confidence/gateReport`）；`SedimentService` 已注入 `QuestionMapper`；**打包进 `demo/target/glean.jar` 的 class 里能看到 `subject`/`stemMd`/`gateReport` 三个符号** | ✅ 代码与产物两层都成立 |
| **A47** 自检第 ④ 条改判 | 白名单 + 字面统一为 `assumed` | `verify.mjs:19` `const VERIFIED_STATES = new Set(['assumed','verified'])`；V5 与两份 CSV 里 `"pending"` **0 次**、`"assumed"` **40 次** | ✅ 采纳 |
| **B38** 部署包复核 | 10/10 PASS | 与我的独立探测一致（产物同名、文案已换、CSS chunk 有灰标样式、SPA 回落 200） | ✅ 采纳 |
| **A48** 验收 | 除 1 条外全过 | 「`subjectLabel` 出现在产物里」这条**确实做不到**，见 §2.1 | ✅ 判据要改，不是实现有问题 |
| V5 checksum 冲突 | 已定位并 repair | 与 `build.mjs` 的设计冲突有关，**会周期性复发**，见 §2.2 | ⚠️ 治标已过，治本待办 |
| A41 价目 / B35 反向用例 | 阻塞 / 延后 | 无误 | ⛔ / ⏸ 维持 |

**一句话**：这一轮三件事都真做完了，`8090` 现在发的确实是这次构建的产物（哈希对得上）。真正的隐患不在这一轮的任何交付里，而在「生成器会覆写已应用的迁移文件」这个机制上。

---

## 1. 我亲自核的命令与输出

```powershell
# 1) 容器发的 index.html → 引用的 js 文件名
GET http://127.0.0.1:8090/            → /assets/index-BnS1iCBn.js
本地 web/dist/index.html              → /assets/index-BnS1iCBn.js      # 同名

# 2) 落盘比对（注意：必须落盘再用 UTF8 读，见 §2.3）
container index-BnS1iCBn.js  len=1092579  未复核=1  待复核=0  数学=1
web/dist index-BnS1iCBn.js   len=1092579  未复核=1  待复核=0
两者 MD5 相同 = True

# 3) 路由级 CSS chunk
GET /assets/KnowledgePointView-BOPcekJn.css → kp-unverified=1  kp-mastery=1

# 4) 打包产物里的 DTO
demo/target/glean.jar → BOOT-INF/classes/com/glean/domain/dto/SedimentPendingItem.class (2385 B)
class 内 ASCII 可见 'subject' / 'stemMd' / 'gateReport'
```

`GET /`、`/workbench`、`/library` 三条仍是 `200 text/html 457B` 同一份 index.html —— SPA 回落没被这轮改动破坏。

---

## 2. 三点判断

### 2.1 A45 的判据里有两条不可达，是我写漏了（前后端各独立发现一次）

我在 `agent-todos-009.md` §4.1 A45 写的判据里有一条 `grep -c subjectLabel ≥1`。这条**做不到**：

- `subjectLabel` 是 `<script setup>` 里的局部函数，生产构建会改名，产物里这个字符串恒为 0。
- `kp-unverified` / `kp-mastery` 是**路由级 CSS chunk** 里的类名，不在 `index-*.js` 里。

后端在 §3.2 说了、前端在 impl-001 §4 也说了，两份独立证据——**是我把「源码里的符号」当成了「产物里的字符串」**。正式改判据（后续一律按这四条）：

```bash
# ① 文案
docker exec demo-nginx sh -c "grep -c 未复核 /usr/share/nginx/html/assets/index-*.js"   # ≥1
docker exec demo-nginx sh -c "grep -c 待复核 /usr/share/nginx/html/assets/index-*.js"   # =0
# ② 路由级样式（注意是 CSS chunk，不是 index-*.js）
docker exec demo-nginx sh -c "grep -c kp-unverified /usr/share/nginx/html/assets/KnowledgePointView-*.css"  # ≥1
# ③ 产物同步（终判据）：容器里的 js 与 web/dist 里的**同名文件哈希相同**
# ④ 业务事实：pending 的 items 每项含 subject（需 draft 样本，见 B39）
```

第 ③ 条才是口径 33 说的「能证明这份 bundle 是这次构建出来的」。文件名相同只是弱证据，**哈希相同才是强证据**（见口径 38）。

### 2.2 V5 checksum 冲突的根因不是「谁手改了 V5」，是生成器就写着这个路径

事故现场：`V5__seed_public.sql` mtime `2026-11-22 17:47:09`，大小 57152 → 57242 B，内容里 `pending` 换成 `assumed`；库里 `flyway_schema_history` 还是 11-21 22:11:48 安装时的旧 checksum → 应用起不来，`demo-app` 反复 `Restarting (1)`。

它的处置是干净的（幂等重跑证明数据一致 → `UPDATE flyway_schema_history SET checksum=...` → **没有**关掉 `validate-on-migrate`），这点要肯定。

但根因没消：`docs/public-library/tools/build.mjs` 的**输出目标就是** `demo/src/main/resources/db/migration/V5__seed_public.sql`。也就是说，只要以后任何一次改 CSV 再跑 `build.mjs`，V5 会被再写一遍 → checksum 再炸一次。而下次炸的时候，旁边的人最容易做的事就是把 `validate-on-migrate=false` 打开——那就把整套迁移纪律废了。

→ **A49**（见 §3）。这是本轮唯一需要改机制的地方。

### 2.3 一条工具坑：PowerShell 5.1 的 `Invoke-WebRequest .Content` 会按 ISO-8859-1 解码

我第一次数容器里那个 bundle，得到 `未复核=0 待复核=0 数学=0`——**是假结论**。原因：响应没带 charset 时 PS 5.1 把每个字节当 Latin-1 字符（`decodedLen` 恰好等于字节数 1097739 就是线索）。

正确姿势：`Invoke-WebRequest -OutFile` 落盘，再 `[System.IO.File]::ReadAllText($p, [Text.Encoding]::UTF8)`，或直接比 MD5。已进口径 37。

---

## 3. 新待办

### 3.1 后端 / 部署

| 编号 | 事 | 判据 |
|---|---|---|
| **A49** | **把 `build.mjs` 的输出从「覆写 V5 迁移」改掉**，二选一：(a) 输出到 `docs/public-library/sql/V5__seed_public.generated.sql`，由后端核对后手工放进 migration 目录且**只在首次安装时**使用；(b) 每次数据变更由脚本生成 `V7__seed_public_r2.sql`、`V8__…` 这类**新版本号**文件。同时把「V5 已应用，冻结」写进 public-library-spec | `build.mjs` 再跑一次，`demo/src/main/resources/db/migration/V5__seed_public.sql` 的 **mtime 与 MD5 都不变**；`mvnw -B test` 仍 26/26；重启 8080 无 `Migration checksum mismatch` |
| **A50** | 把「已应用的 `V*.sql` 一律不许再改」写进 `docs/public-library-spec.md`（新增一节，不改原文） | 文档里能搜到该规则，且给出 A49 的两个可选做法 |
| A41 | 价目校准 | 维持阻塞（等额度用尽，按百炼现价重填 `glean.cost.price.*`；`warn-threshold-cny-per-user-day` 保持 100.00） |

### 3.2 前端

| 编号 | 事 | 判据 |
|---|---|---|
| **B39** | draft 样本到位后，补验「待定区条目的科目标签显示『数学/网络』」+ 顺手复核 items 六字段齐全、无多余键 | 8090 上 `GET /api/sediments/pending` 有 1 条 `draft`，页面标签显示中文；Network 里 items 只有 6 个键 |
| B35 | 反向用例 | 延后（等 `verified` 样本，A41 之后由你签字时自然产生） |

### 3.3 我

| 编号 | 事 |
|---|---|
| M1 | A49 落地后，我自己跑一次 `build.mjs` 并比 `V5` 的 MD5 前 8 位，确认「生成器不再碰迁移文件」 |
| M2 | 把「判据必须可达」这条回写到 `docs/backend-guide.md` §19 常见坑（下一轮做，避免本轮改动过散） |

---

## 4. 冻结口径（追加，编号续 009）

| # | 口径 |
|---|---|
| 36 | **已应用过的 `V*.sql` 一律不许再改**——哪怕只是把一个字面值换个写法。任何数据变更走新的版本号文件。checksum 冲突的正确处置是「先确认文件内容是否已生效，再幂等重跑 + 更新 `flyway_schema_history.checksum`」，**永远不关 `validate-on-migrate`** |
| 37 | **判据必须可达**：不得把「会被构建改名/压缩的符号」或「在别的 chunk 里的类名」当作产物判据。写判据前先在产物上实测一遍能否命中；PS 5.1 取文本一律落盘后按 UTF-8 读 |
| 38 | **「产物同步」的终判据是哈希相等**，不是文件名相同。文件同名只说明构建配置没变，哈希相同才说明内容就是这次构建的 |

---

## 5. 剩余量

| 面 | 状态 |
|---|---|
| 后端功能 | 98%（缺 A41 价目；A46 已落） |
| 前端功能 | 95%（代码齐、部署包已同步、B39 待样本） |
| 数据正确性 | 90% |
| 生命周期 | 95%（cron 未做时间旅行验证） |
| 部署运维 | **85%**（SPA 回落成立、产物已同步且有 hash 证据、Flyway 纪律已补；缺 A49 的机制化） |

**结论：已经到「可以给别人用」了。** 剩下的都不是功能：A41 是账务正确性，B35/B39 等数据样本，A49 是防止下次踩同一个坑。

---

## 6. 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-11-23 | 首版：核实 A45（hash 级）/ A46（代码 + jar 双层）/ A47 / B38；判据修正（`subjectLabel` 不可达，改四条可达判据）；指出 V5 覆写是生成器造成的结构性隐患 → A49；新增口径 36–38 与 PS 5.1 解码坑 |
