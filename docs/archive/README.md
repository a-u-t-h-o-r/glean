# 归档说明（archive）

> 版本：**v2.0**（2026-12-01）
> 归档文件数：**146**（另有本文）
> 性质：**历史记录，不是实现依据**。生效文档清单见 `../INDEX.md`。

---

## 为什么归档

`docs/` 顶层曾经堆过 150 多份 md，其中绝大多数是**过程记录**：逐轮派单、两端回执、联调清单、走查修复、进度快照。

这些文档的价值在**考证**，不在**规范**——字段名、端点、判据多数已被 `../api-spec.md` 的后续版本取代（当前 v1.40 收尾冻结）。混放在顶层会让任何人（含 AI）误把旧口径当现状。

2026-12-01 一次性整理完：顶层只留 4 份生效文档，其余全部归档，并按「它回答什么问题」分成四类。

---

## 四类判据

| 目录 | 份数 | 判据（放进去的东西回答什么问题） | 命名特征 |
| --- | --- | --- | --- |
| `plans/` | 44 | **要做什么**：派单、开工清单、交接材料 | `agent-todos-NNN`、`backend-todos-*`、`frontend-todos-*`、`next-round-backlog-*`、`kickoff-prompts`、`m2-kickoff-*`、`m2-real-upstream-*` |
| `receipts/` | 69 | **做成了什么、怎么验的**：实现回执、核实报告、收尾记录 | `*-impl-NNN`、`closeout-*`、`m1-integration-report-*`、`refactor-consolidated-delivery-*`、`backend-a126-*`、`backend-admin-import-*` |
| `design/` | 13 | **当时是怎么想的**：方案、规格、设计稿（结论已进契约或代码） | `chat-first-00x`、`library-rework-001`、`cards-auto-001`、`subject-open-vocab-001`、`vision-quality-001`、`public-library-*`、`refactor-consolidated-001`、`public-questions-001`、`method-layer-injection-001` |
| `records/` | 20 | **过程长什么样**：验收清单、走查记录、进度快照、问答 | `acceptance-checklist-001`、`walkthrough-fixes-001`、`progress-001`、`frontend-open-issues*`、`public-library-update-00x`、`m1-integration-checklist` |

**旧引用怎么换算**：代码注释、迁移脚本注释、pi-spec.md 的 §10 changelog 里出现的 docs/agent-todos-NNN.md、docs/backend-todos-*-impl-*.md 等旧路径，现在都按同一名字落到对应分类下——gent-todos-* → plans/，*-impl-* → eceipts/，方案类 → design/，其余 → ecords/。历史引用本身不改写（它们是记录，不是导航）。

分类之间有一条判断顺序：先看它是不是**派单**（plans），再看是不是**回执/报告**（receipts），再看是不是**方案**（design），剩下的进 records。

---

## 怎么用

1. **先看 `../INDEX.md`** —— 只有那里 §1 列的四份是生效文档。
2. **按轮次追溯**：`plans/agent-todos-0NN.md` 与 `receipts/*-impl-00X.md` 一一对应；轮次越大越接近收尾。
3. **按主题追溯**：直接全文搜，例如
   - 某条闸门规则的来历 → 搜规则名（`answerUniqueness` / `noSolutionClaim` / `finalAnswerWellFormed`）
   - 某个错误码的引入 → 搜 `GLEAN-20`
   - 某次现场投诉的处理 → 搜投诉关键词（「排队中」/「9002」/「是哪一步」）
4. **不要在这里找现状**：端点、字段、枚举、错误码一律以 `../api-spec.md` 为准。

---

## 纪律

- 归档文件**不再更新**；需要复活某条结论时，在新文档里重述结论 + 引用归档文件名，而不是改归档文件。
- 归档文件**不得被引用为「契约」或「现状」**。
- 归档文件**不删除**（除非确认其结论在生效文档中已有等价陈述，且已在提交信息里写明理由）。
- **契约不留历史版本**：`api-spec.md` 只有一份，历史改动记在它的 §10 changelog 里，不另存 v1.39 / v1.38 等副本。
- 新增过程记录**直接进本目录对应分类**，不要再堆回 `docs/` 顶层。
