# 归档说明（archive）

> 版本：**v1.0**（2026-11-28）
> 归档日：2026-11-28｜归档文件数：**84**
> 性质：**历史记录，不是实现依据**。生效文档清单见 `../INDEX.md`。

---

## 为什么归档

到 2026-11-28，`docs/` 顶层堆了 97 份 md（合计约 1.27 MB），其中大部分是**过程记录**：

- `agent-todos-001..022`：每一轮的待办与派发语；
- `backend-todos-*` / `frontend-todos-*` / `*-impl-*`：两端的实现回执与核实记录；
- `backend-questions-*` / `*-answers-*`、`backend-ai-round-*`、`m1-*` / `m2-*`：问答与实验记录；
- `public-library-update-*` / `public-library-methods-*` / `public-questions-*`：公共库批次交付；
- `next-round-backlog-*`、`closeout-*-impl`、`closeout-002-verify-*`、`kickoff-prompts.md`、`method-layer-injection-001.md`。

这些文档的价值在"考证"，不在"规范"：字段名、端点、判据多数已被 `docs/api-spec.md` 的后续版本取代（当前 v1.25）。混放在顶层会让任何人（含 AI）误把旧口径当现状。

## 分组速查

| 前缀 | 数量 | 大致内容 |
|---|---|---|
| `agent-todos-*` | 27 | 逐轮待办、口径编号、派发语 |
| `backend-*` | 26 | 后端实现回执、问答、AI 实验记录 |
| `frontend-*` | 12 | 前端实现回执与走查记录 |
| `m1-*` / `m2-*` | 7 | 里程碑一的联调清单与里程碑二的落地上线记录 |
| `public-*` | 4 | 公共库批次交付与复核批注 |
| `next-round-*` | 3 | 早期收尾总账（已被 `../refactor-consolidated-001.md` 取代） |
| `closeout-*` | 3 | 收口核实记录 |
| 其它 | 2 | `kickoff-prompts.md`（旧开场提示）、`method-layer-injection-001.md`（方法注入设计，已实现） |

## 怎么用

1. **先看 `../INDEX.md`**，只有那里列出的文档是生效的。
2. 需要追溯某条决定：按编号在本目录搜（例：`agent-todos-022.md` = D-4「算对了但字母标错」的完整取证；`vision-quality-001.md` 的兄弟档案在顶层，未归档）。
3. 归档文档**不再更新**。若某条历史结论需要复活，做法是：在新文档里重新陈述结论 + 引用归档文件名，而不是直接改归档文件。

## 纪律

- 归档文件不得被引用为"契约"或"现状"；
- 归档文件不得被删除（除非确认其结论在生效文档中已有等价陈述）；
- 新增历史记录请直接写进本目录（`docs/archive/`），不要再堆回 `docs/` 顶层。
