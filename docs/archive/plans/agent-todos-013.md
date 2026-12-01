# 待办 013 · 本轮 P0/P1/P2 验收与裁决（agent-todos-013）

> 版本：**v1.2**（2026-11-25）
> 针对：`docs/next-round-backlog-001.md`（P0 A55/A57/A56/B41、P1 A51/A52/A53、P2 A59）的执行结果
> 核对对象：`docs/backend-todos-010-impl-001.md`（144 行）、`docs/next-round-backlog-b41-impl-001.md`（62 行）、`docs/next-round-backlog-b41-impl-002.md`（91 行）、`docs/public-library-methods-001.md`（226 行）
> 契约基线：**api-spec v1.15**（本文升版，见 §2）
> 规则：本文只增不改，前序文档保持原样。

---

## 0. 一句结论

**P0/P1 全部落地且我逐条代码级核实过；P2 只到「取数能力」，未接线注入。** 有 3 处需要你裁决（§3），其中 1 处若不裁决，A60 接线后会把「未复核的方法」注入到所有解题里。

| 端 | 完成 | 我核实的方式 |
|---|---|---|
| 后端 A55/A57/A56/A51/A52/A53/A59 | 7/7 | 读 `prompts/*.md`、`SolvabilityChecker.java`、`GateService.java`、`SedimentPipeline.java`、`V7` 迁移、`SolvabilityGateTest` |
| 前端 B41 | 1/1（含真链路） | 读 `types.ts` / `copy.ts` / `SedimentDetailView.vue` / `PendingView.vue` 改动点 |
| 公共库方法层 | 方法覆盖 100%、**可注入 0%** | 读 `public-library-methods-001.md` §0/§3/§7 + 设计文档 §2.2 |

---

## 1. 核实到的代码级事实

### 1.1 后端

| 事实 | 位置 |
|---|---|
| 逃生舱措辞检测五词 | `demo/src/main/java/com/glean/ai/SolvabilityChecker.java:31` `ESCAPE_HATCH_TERMS = List.of("条件不足","无解","无法确定","需补充","无法证明")` |
| 复核触发=措辞命中 / `confidence` 空 / `< minConfidence` | 同文件 `:65 shouldReview(...)` |
| 复核结果三字段 | `:33 record SolvabilityResult(boolean solvable, String reason, List<String> triedApproaches)` |
| 第五行只在复核执行时追加 | `demo/src/main/java/com/glean/service/GateService.java:77 appendSolvability(...)`，`:85 if (solvability == null) return;` |
| 第五行语义写死 | `:92` `solvable=true` → `fail`「解答声称条件不足，但复核认为题面条件已足够」；`:94` `solvable=false` → `pass`「复核确认题面确实不足（属题面问题）」 |
| 闸门总体判定 | `:79 report.stream().allMatch(rule -> "pass".equals(rule.result()))` |
| 复核结果并入 `message.quality` | `demo/src/main/java/com/glean/service/SedimentPipeline.java:406-441 storeQuality(...)`，写 `quality.solvability = {trigger, solvable, reason, triedApproaches}` |
| 主链路接线 | 同文件 `:165-174`（`shouldReview` → `check` → `storeQuality` → `gateService.evaluate(...)`） |
| 新提示词 | `demo/src/main/resources/prompts/solvability.md`（1650 B）；`prompts/` 现 5 件 |
| 新迁移 | `V7__llm_log_self_correction.sql`（519 B）→ 库 schema 已到 **7** |
| `fail → draft` 有测试 | `demo/src/test/java/com/glean/m2/SolvabilityGateTest.java`：`:47 assertEquals(5, report().size())`、`:50 fail`、`:52 assertFalse(passed)`；另有 `solvable=false → pass`、`null → 四行`、`0.60 < 0.65 → fail` 三例 |

### 1.2 A59 的实际取数口径（**与设计文档不一致**）

`demo/src/main/java/com/glean/mapper/PublicQuestionMapper.java`：

- `:15` 注释已写「verified **优先**，其次 assumed」
- `:25` `AND coalesce(pq.provenance->>'verifiedBy','assumed') IN ('assumed','verified')`
- `:26` `ORDER BY CASE WHEN ... = 'verified' THEN 0 ELSE 1 END, ...`

而 `docs/method-layer-injection-001.md` §2.2 写的是「**只取 `verified`**（`assumed` 不注入，方法错会扩散）」。两者冲突，见 §3-D1。

### 1.3 前端

- `web/src/api/types.ts`：`GateRule` 增第五值 `'solvability'`；`GateReportEntry.rule` 引用 `GateRule`。
- `web/src/utils/copy.ts`：新增 `sediment.gateSolvability` / `pending.solvability`；**改了两条既有文案**——`gateSummaryPass` 由「四条规则全部通过」改为「闸门全部通过」（有第五行时原文案会说错）、`gateSummaryFail` 改为「按下面的原因处理后再确认入库」（第五行失败不是靠改方法能解决的）。这是正确的连带修改。
- `SedimentDetailView.vue` / `PendingView.vue`：`RULE_LABEL` 补 `solvability` + `?? entry.rule` 兜底；渲染仍是 `v-for`，无分支。
- 验证分层清楚：`impl-001` 用 `page.route` 拦截（只证明渲染，9/9）；`impl-002` 把假响应换到**模型侧**、其余全真（5199 → 8081 → 8001 → 15432），12/12 且后端侧落出 5 行、`status=draft`、待定区六键。

### 1.4 公共库

| 事实 | 数字 |
|---|---|
| `method_md` 非空 | **40/40 = 100%**（20/20 个 level-3 点全覆盖） |
| `pitfalls_md` 非空 | 40/40；唯一超 120 字的 Q-10 已压到 95 字 |
| 本轮实际改动 | 7 题（6 条 `method_md` 补「识别条件/步骤/边界」、1 条 `pitfalls_md` 压缩），题数仍 40、点数仍 32 |
| 可注入（`verified`） | **0/40 = 0%** ← 真正的闸门不是方法，是签字 |
| `verify.mjs` | 9 → **10/10**（新增 ⑨ 方法层可注入性检查） |
| V5 保护 | `--csv-only`，V5 的 mtime/MD5 未变（A49 的纪律被遵守） |
| 增量 SQL | `docs/public-library/sql/methods-update-001.generated.sql`（逐行 `md5(stem_md)` 定位 + `IS DISTINCT FROM` 守卫） |

---

## 2. 契约 v1.15 已落（6 处）

| 位置 | 改动 |
|---|---|
| `docs/api-spec.md:3` | 版本行 → **v1.15（2026-11-25）** |
| `docs/api-spec.md:231` | `quality` 由固定四键改为**可扩展对象**：三重自检四项**当前恒 `null`**（占位，未实现）；新增可选 `solvability = {trigger, solvable, reason, triedApproaches[]}` |
| `docs/api-spec.md:260` | `gate_report` 第五值补**语义**：`fail` = 解答称条件不足但复核认为充分；`pass` = 复核确认题面确实不足（属题面问题）；**两者都不代表答案正确** |
| `docs/api-spec.md` §10 | 追加 v1.15 行（含渲染纪律：按数组遍历、`rule` 取中文名、未知值原样显示、不补空行） |
| `docs/backend-guide.md:3` | 依赖版本 → v1.15 |
| `docs/frontend-guide.md:3` | 依赖版本 → v1.15 |

> 为什么必须改契约：`quality` 原本被写成固定四键，而实现已写入第五个键 `solvability`。不是实现越界，是契约漏了——**三重自检从来没实现过**（M1 起 `quality` 全 null），四键只是当初照 PRD §3.4 抄的形状。

---

## 3. 三处需你裁决

### D1 · 方法注入的取数口径（**最急，不定就没法接线 A60**）

实现已经把条件放宽成 `assumed + verified`（`verified` 排前），而设计文档写的是「只取 `verified`」。当前状态是 `verified = 0/40`，所以按设计文档执行 = **永远注入 0 条**。

| 选项 | 后果 |
|---|---|
| **A. 接受放宽**（`assumed + verified`，`verified` 优先） | A60 立刻有料可用；代价是「没人核对过的方法」可能影响解答。缓解：注入段标题写明「参考方法（未复核）」，且提示词已有「本题优先/参考的是方法不是条件」 |
| B. 保持 `verified` only | 必须先签字。而签字卡在 Q-03（教材类出处 `url`/`page` 全 null，只能凭「书名+章节号」判定）——需要你先定这条口径 |
| C. 先做 A60 但不接线（只留能力） | 等于继续放着；`sources` 里不会出现 `method` |

**我的建议：A**，理由与你之前的裁决一致（40 题已按「默认采信」入库；不采信就等于什么都没入库）。但注入文案必须显式写「未复核」，否则等于偷偷给未核数据盖了可信的章。

### D2 · 「题面确实不足」的沉淀该去哪

`solvability=pass` 时（复核确认题目本身缺条件），现在沉淀仍是 `pending` → 会进个人库。但一条内容是「这题条件不足」的沉淀**没法复习**——它不是解题记录，更像「这题有问题」的报告。

| 选项 | 后果 |
|---|---|
| **A. 落 `draft` 进待定区**，红标「题面疑似不足」 | 用户会看到并从个人库排除；但会占待定区（待定区语义本是「解答要修」） |
| B. 保持 `pending` | 现状；个人库里会积累一批不可复习的条目 |
| C. 单独加一个可见标记（不进待定区、在库里灰显） | 最准确，但要动契约 + 前端 |

**我的建议：暂不动（选 B），等真实数据**——目前这类样本数未知，先别为一个没见过的比例改状态机。

### D3 · §9① 出口判据的偏差

`next-round-backlog-001.md` §9 第 1 条要求「你那道题：五条含 `solvability=fail` + 沉淀 draft」。后端说这条组合在 A55 修好提示词后**结构上不可达**（模型不再声称条件不足 → 不触发复核），并给了三段证据替代（主路径四行、手工插入真题五行 `pass`、单测覆盖 `fail→draft`）。

**我已核实并接受**：`SolvabilityGateTest` 确实断言了五行 / `fail` / `passed=false`，落 draft 由既有逻辑承担。**建议不改实现**，只更新判据（见 §6）。

---

## 4. 剩余待办

| # | 端 | 内容 | 优先级 |
|---|---|---|---|
| **A60** | 后端 | P2 注入【参考方法】+ 三条纪律 + `sources[].type="method"`；**落地时契约升 v1.16** | P2（等 D1） |
| **A61** | 后端 | 开关 `glean.ai.method-injection.enabled`（默认 false） | P2 |
| **V8 迁移** | 后端 | 把 `docs/public-library/sql/methods-update-001.generated.sql` 包成 **`V8__methods_update_001.sql`** | P2 |
| **B40** | 前端 | 流式结束后突出 `## 最终答案`（可选） | P1 |
| **B42** | 前端 | trace 面板展示 `type="method"`（可选） | P2 |
| **B39** | 前端 | draft 样本后验科目标签 + 六字段（`impl-002` 已顺带验到，可关） | P3 |
| **A41** | 后端 | 价目表按百炼账单校准（仍 DeepSeek 官方价） | P3 |
| **A49** | 后端 | `build.mjs` 输出不得覆写已应用迁移 | P3 |
| **A50** | 我 | 把「已应用 `V*.sql` 禁改」写进 `public-library-spec` | P3 |
| **Q-03** | 你 | 教材类出处凭「书名+章节号」能否判 `verified`（决定注入是否要等签字） | 待定 |

> ⚠ **版本号冲突（已发生一次）**：`public-library-methods-001.md` §9② 建议包成「如 `V7__methods_update_001.sql`」，但后端已在同一时间用掉 **V7**（`V7__llm_log_self_correction.sql`）。必须用 **V8**，否则 Flyway 报 `Found more than one migration with version 7`。

---

## 5. 本轮口径（新增 43–45）

| # | 口径 |
|---|---|
| 43 | 方法层注入取数＝`assumed + verified`（`verified` 优先），**注入文案必须标明「未复核」**；`pending` 一律不注入 |
| 44 | 判据必须是「真机可复现的路径」；若某组合在产品语义上不可达，**改判据不改实现**——写判据前先问「这条组合在缺陷修好之后还会发生吗」 |
| 45 | `quality` 是**可扩展对象**：新增子对象只升版本号 + 补语义，前端必须容错（不得断言键集、不得因多出未知键崩溃） |

---

## 6. 出口判据更新（替换 `next-round-backlog-001.md` §9 第 1 条）

1. ~~原题五条含 `solvability=fail`~~ → **改**：
   - 你的原题重跑：正文含辅助函数构造、零逃生舱措辞、`gate_report` **四行**（未触发复核）、沉淀 `pending`；
   - 另造一道**真不足**的题：`gate_report` 五行、第五行 `pass`、`quality.solvability.solvable=false`；
   - `fail → draft`：`SolvabilityGateTest` 全绿（已覆盖）。
2. 隐函数极值题：零自我纠错词、`## 最终答案` 在末尾、答案正确。
3. 回归：3 道普通题仍正常入库（已验：confidence 0.90/0.90/0.93）。
4. A59 覆盖率已产出（40/40）；**D1 裁决后**才谈 A60 接线。
5. `mvnw -B test` **34/34** + smoke 85/85 + edge 27/27（已验）。

---

## 6.5 D1/D2 两项裁决已定（v1.1 追加，不改写上文）

### 6.5.1 D1 → 选 A：方法注入取数放宽到 `assumed + verified`

- **裁定**：注入候选 = `is_active AND provenance.verifiedBy IN ('assumed','verified')`，`verified` 排前；注入段文案标注「参考方法（未复核）」。`pending` 仍不注入。
- **理由**（与我此前判断一致，用户认可）：当前 40 条全部 `assumed`（2026-11-22 批量采信），若坚持「只取 `verified`」，注入条数恒为 **0**，A60 上线即空转；而 `assumed` 的语义本就是「未复核、默认采信」，与方法参考的用途匹配（方法只做思路提示，不复制题面条件、不复制最终答案）。
- **契约动作**：api-spec **v1.16 不含此项**（这是取数策略，不是字段/枚举变更）；口径见本文 §5 口径 43。
- **给后端的一句话**：A60 按 D1 接线，`PublicQuestionMapper` 现有 SQL（`:25` `coalesce(...) IN ('assumed','verified')`、`:26` `verified` 优先）**已是正确实现，不要改回去**；`docs/method-layer-injection-001.md` §2.2「只取 verified」那句作废。

### 6.5.2 D2 → 选 B：新增 `question.solveState=invalid`，题面不足即作废

- **裁定**：`SolvabilityChecker` 判定 `solvable=false`（复核确认**题面本身**不足）时，该题置 `solveState=invalid`，**跳过 P4 沉淀抽取**、不写 `sediment`、不产生 `jobId`。
- **理由（用户原话推演）**：用户先追问「这类题明显是无效的吧？」——正是。题面不足有**两种来源**，必须分开处置：
  - ① 模型想不出构造就声称「条件不足」（**模型的错**）→ A55/A56 已修，剩下的漏网落 `draft` 让你修；
  - ② 复核确认题面真的不足（截图没框全 / 多列丢条件 / 残题）→ 沉淀下来也不能复习，**根本不该进个人库**。
  用户因此否掉「落 `draft`」「落 `pending`」「灰显」三案，选给题目加独立状态。
- **两条出路**：`POST /api/questions/{id}/crop` 替换题面 → 回 `pending`（题面修好了）；`POST /api/questions/{id}/skip` → `skipped`（放弃这题，幂等成功）。
- **`retry` 对 `invalid`**：返回 `GLEAN-3002`（重跑同一残题只会再判一次无效，先换题面）。
- **不计入「待解答题数」**，但仍计入 `questionCount`（它确实是一道题）。
- **契约已落**：api-spec **v1.16**（`:3` 版本行、§3.4 `solve_state` 枚举 `:201`、§4.1 枚举行 `:440`、§4.3 状态机与四条语义、§5.2 `skip`/`retry`/`crop` 三处、§5.3 `solve` 的 `GLEAN-3002` 措辞、§10 changelog v1.16），两份手册 `:3` 同步 v1.16。

### 6.5.3 由此新增的两条待办

| 编号 | 端 | 内容 | 判据 |
|---|---|---|---|
| **A62** | 后端 | 实现 `invalid`：`solvable=false` → 该题 `solveState=invalid`、跳过 P4、不建 `async_job`；`skip`/`retry`/`crop` 三处语义照 api-spec v1.16；`GET /api/questions/{id}` 与列表的 `solveState` 能返回 `invalid` | 构造一道真不足的题（截图只框半句）→ 解答被复核判 `solvable=false` → `question.solveState=invalid`、`async_job` 无新行、`GET /api/sediments?questionId=` 为空；再 `crop` 换题面 → `solveState=pending`，可正常求解并出沉淀 |
| **B43** | 前端 | 题目卡 `invalid` 态：标「题面疑似不完整（未入库）」+ 两个动作「重新框选/重拍」「放弃这题」；批量队列遍历**跳过** `invalid`，进度按非 `invalid` 题数算 | 一页 3 题里 1 题变 `invalid` → 队列自动跳过它、进度显示 x/2；该卡片出现两个动作且「放弃这题」调 `skip` 后变 `skipped`；控制台零报错 |

### 6.5.4 新增口径

**46. 题面不足 = 作废不沉淀，用 `solveState=invalid` 表达。** 不要用「落 `draft` / 落 `pending` / 灰显 / 删除题目」表达题面不足——`draft` 是「沉淀质量待修」、`pending` 是「已过闸门待确认」，两者都假设题目本身有效；删除题目会破坏 `questionCount` 与页面结构。`invalid` 保留「这道题存在但无法作答」这个事实，且可逆（`crop` 换题面即复活）。

---

## 6.6 Q-03 已定（v1.2 追加）：出处有则标出，没有不阻塞

> 所有者原话（2026-11-25）：「如果有权威出处就标出，如果没有也不应当阻塞。」

- **裁定**：`provenance.url` / `page` / `year` 允许为 `null`；`source` 与 `verifiedBy` 仍必填。**缺出处不降级、不入 `pending`、不阻塞入库与注入**。`verified` 的判据是「答案正确 +（拿得出出处就署名）」，不是「出处必须完整可核」。
- **已落盘**：`docs/public-library-spec.md` **v1.1** 新增 §9.5（含这条裁定、前端不示警的要求、以及顺带纠正 §5 里过时的 `verifiedBy:"owner"` → `verified`）。
- **不需要契约改动**：api-spec §3.10 `provenance` 本就允许 `url`/`page`/`year` 为 `null`（v1.11 已明确三态），本次是数据口径裁定而非字段变更 → **api-spec 停在 v1.16 不动**。
- **前端不需要改**：`KnowledgePointView` 已按 `provenance.source` 展示来源，`url` 为 `null` 时本就不渲染链接；只要别为「缺出处」新增警示标即可（写入口径 47）。

### 6.6.1 因此产生的唯一一条维护者待办（不是阻塞项）

| 编号 | 归属 | 内容 | 判据 |
|---|---|---|---|
| **M1**（公共库维护者） | `docs/public-library/tools/verify.mjs` | ⑨ 检查项的可注入统计仍按 `verifiedBy === 'verified'`（`:283`）→ D1 裁决后应为 `assumed + verified`；同时 ①（`code` 白名单）与 ④（五键齐全）**不要改**，它们符合本裁定 | 跑一次 `node docs/public-library/tools/verify.mjs` → ⑨ 报出的「可注入条数」= 40（不是 0），其余 9 项仍全 PASS |

**6.6.2 新增口径**

**47. 出处是「有则署名」，不是「无则禁用」。** 不许因为 `url=null` 就降级、拦住入库、或在前端加黄色警示。仍然不许的是「凭空生成题解并声称有出处」——判据是愿不愿意署名，不是有没有链接。

---

## 7. 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-11-25 | 首版：四份交付的代码级核实、契约 v1.15 六处、三处裁决（D1 注入取数 / D2 题面不足沉淀归宿 / D3 出口判据偏差）、剩余待办与新发现（V7 版本号已被占用 → 方法增量必须 V8）、口径 43–45、出口判据更新 |
| v1.1 | 2026-11-25 | 追加 §6.5：D1 选定 A（注入取数 = `assumed+verified`，`verified` 优先）、D2 选定 B（新增 `solveState=invalid` 作废题面不足的题）；契约升 v1.16（§3.4/§4.1/§4.3/§5.2 三处/§5.3/§10 共 9 处），两份手册版本行同步 v1.16；新增待办 A62（后端实现 `invalid`）、B43（前端 `invalid` 态）；新增口径 46 |
| v1.2 | 2026-11-25 | 追加 §6.6：Q-03 裁定「有权威出处就标出，没有出处也不阻塞」→ `url`/`page`/`year` 可 `null`、缺出处不降级不阻塞；`public-library-spec.md` 升 v1.1 并新增 §9.5；api-spec 不动（仍 v1.16，非字段变更）；新增维护者待办 M1（`tools/verify.mjs:283` 可注入统计改按 D1 计数）；新增口径 47 |
