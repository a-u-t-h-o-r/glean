# 第十九轮：round-18 三项核实（B47 / B40 / A70）

> 版本：**v1.0**（2026-11-27）
> 针对：`docs/agent-todos-018-impl-001.md`（前端 B47 + B40）、`docs/backend-todos-018-impl-001.md`（后端 A70）
> 契约基线：`docs/api-spec.md` **v1.20**（本轮无契约改动）
> 纪律：本文只新增；代码改动一律写成待办由用户转发

---

## 0. 结论表

| 项 | 结论 | 我的独立证据（不是转述） |
|---|---|---|
| **B47** `answerUniqueness` 真链路 | ✅ **成立** | `sediment 133` = `draft`、5 行、末行 `answerUniqueness:fail`，reason「单选题给出 2 个选项（B、D）…」；**触发条件真成立**：其 `question_id=1732` 题面确含 `(A)(B)(C)(D)`；**反例也成立**：`sediment 132` → question 1672（题面无选项）只有 4 行、无该规则；截图 `web/.tmp/shots/b47-detail.png` 我逐字看过 |
| **B40** 跳到最终答案 | ✅ **成立**（含一处口径修正，见 §2） | `MarkdownView.vue:17/26/48/91` + `copy.ts:176/177` 全部落地；`ui-b40.mjs` 8KB、截图 `b40-jump.png` 存在；**我另查库：11-25 起 31 条 assistant 消息含 `## 最终答案`**，说明真数据上会显示 |
| **A70** 测试库隔离 | ✅ **成立** | 我自己跑 `GLEAN_DB_TESTS=true mvnw -B test` → **47 / 0 failures / 0 errors / 2 skipped / BUILD SUCCESS / exit 0**；开发库 `glean` 前后**逐项相同**（见 §1）；`glean_test` 确有写入痕迹；`application-local.yml` SHA256 与自述**完全一致** |

---

## 1. A70 我的验证细节（两向都要）

**向一：开发库没有被碰**（测试前 → 测试后）

| 指标 | 前 | 后 |
|---|---|---|
| `count(*) from sediment` | 88 | **88** |
| `max(version) from flyway_schema_history` | 10 | **10** |
| `count(*) from flyway_schema_history` | 10 | **10** |
| `sediment_id_seq.last_value` | 133 | **133** |
| `max(installed_on)` | `2026-11-27 18:58:13.148401` | **同上**（A67 那次，本轮没有新记录） |

**向二：测试确实跑了、但跑在别处**

`glean_test` 实测：`flyway_schema_history` 10 行（max=10）、`knowledge_point`=32、`public_question`=40、`sediment`=0（用例自清）、`sediment_id_seq.last_value`=**6**。

后端交付时记的是 **3**，我这次跑完变成 **6** —— 这正好是隔离生效的**反向证据**：每跑一次写库用例，序列就在 `glean_test` 里前进 3，而开发库的 133 一动不动。

**配置未改**：`demo/src/main/resources/application-local.yml` SHA256 = `2DD261140EE6043E105A87B96725B77A3432846326A8185996CE1D9EFD297E90`，与交付文档里写的一字不差。

**做法我也核了**：`demo/src/test/java/com/glean/TestDatabaseSupport.java:25-33` 是抽象基类，只覆盖一个键 `spring.datasource.url`（`:32` `registry.add("spring.datasource.url", TestDatabaseSupport::jdbcUrl)`），库名常量 `TEST_DB_NAME = "glean_test"`（`:28`），host/port 支持 `TEST_DB_HOST`/`TEST_DB_PORT` 覆盖；四个真库测试类 `RetentionTaskTest:32`、`MethodRetrievalTest:27`、`RecomputeGateTest:32`、`VectorRoundTripTest:36` 都 `extends TestDatabaseSupport`。他没选 `src/test/resources/application-local.yml` 的理由（同文件名会被整份盖掉、`jwt.secret` 等全丢）是对的。

---

## 2. 一处口径修正：B40 不会"一直不显示"

前端 §2 的边界里写「真链路（假上游 / 模型）产出的解答里目前**没有** `## 最终答案` 小节」。**这句不准确**——那是假上游固定样本造成的印象。

我查了 `message` 表（`role='ASSISTANT'`，按天统计）：

| 日期 | assistant 消息数 | 含 `## 最终答案` |
|---|---|---|
| 11-20 | 27 | 0 |
| 11-21 | 76 | 0 |
| 11-22 | 33 | 0 |
| 11-23 | 4 | 0 |
| **11-25** | 22 | **14** |
| **11-26** | 24 | **15** |
| **11-27** | 4 | **2** |

分界线正是 A51 改提示词那天：改之前 0 条，改之后约 **六成** 的解答带这个结尾小节。所以：

- B40 在真数据上**会显示**，不是"可能一直不出现"；
- 但仍有约 **1/3–40%** 的解答不带该小节 → 「找不到就不显示」这个设计是对的，**不能改成"必有按钮"**。

（顺带确认：`## 最终答案` 一直在正文末尾，取样尾部就是 `## 最终答案\n\n正确的是 **(B)、(D)**。`，与 A51 的结构要求一致。）

---

## 3. 新观察（不改结论，请你定要不要做）

**A71（P2，可选）：`sediment.stem_md` 是模型重写的副本，可能与原题面漂移。**

- 事实：`sediment 133` 的 `question_id=1732`，而 1732 的题面是「下列各式中正确的是：(A) 1 (B) 2 (C) 3 (D) 4」，可 `sediment 133` 自己存的 `stem_md` 是「求 $\lim_{x\to0}\frac{\sin x}{x}$」。
- 根因这次是**假上游**：`demo/scripts/fake-upstream.mjs:61` 的 `SEDIMENT_JSON.stemMd` 是写死的 `'求 $\lim_{x\to0}\frac{\sin x}{x}$'`，与本题无关。
- 但真上游也有同类风险：`sediment.stem_md` 来自 P4 对解答文本的重写，不是从 `question.stem_md` 复制的。于是「沉淀页显示的题面」和「原题」可能不一致，而 PRD 要求沉淀**来源可查**。
- 可选取舍（等你定）：① 保持现状（模型重写，允许轻微漂移）；② `sediment.stem_md` 改为建沉淀时从 `question.stem_md` 复制（一次写死，不再由模型决定）——改动小、只影响写入侧，但会让"沉淀是独立快照"的语义变弱一点；③ 两者都存（新增列），过度设计。
- 我的倾向：**②**。理由：题面是客观输入，不该由模型改写；模型该负责的是解答、方法、易错点。

---

## 4. 剩余待办

| 项 | 状态 |
|---|---|
| **A41** 价目表校准 | ⛔ 仍阻塞（等百炼免费额度用尽后按账单重填 `application.yml:86-92`） |
| **A71** 沉淀题面来源 | 待你裁决（见 §3） |
| **B40 兜底位置**（可选） | 约 1/3 解答无该小节时是否退化为"跳到答案区顶部"——需要定一个非契约的落点，我暂不建议做 |
| 共享上传目录 | 测试与开发共用 `./data/upload`（后端 §4 已声明，A70 判据不含此层）；如要隔离可用 `GLEAN_UPLOAD_DIR`，同样只是个开关 |

---

## 5. 新增口径

- **61** 隔离类改动的判据必须**两向**：既要证明"源没有被碰"（计数 / 序列 / 迁移记录前后相同），也要证明"写入确实落在目标上"（目标库的序列/行数有前进痕迹）。只做前者，可能只是测试根本没跑。
- **62** 「找不到就隐藏」的 UI 必须同时报出**命中率**，否则无法区分"功能没做"和"数据里本来就没有这个结构"——本轮前端就是因此把"假上游样本没有该小节"误写成"真链路没有该小节"，一查库就反了。

---

## 6. 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-11-27 | 首版：B47 / B40 / A70 三项全部核实通过（含我自跑 `GLEAN_DB_TESTS=true mvnw -B test` 的 47/0/0/2 skipped 与两向隔离证据）；修正 B40「真链路无该小节」的口径并给出按天命中率；新增 A71（沉淀题面来源）与口径 61–62 |
