# todos-009 前端实施记录 002（B38 已开工：8090 部署包复核 10/10）

- 对应：`docs/agent-todos-009.md` §4.2 **B38**；接续同目录 `frontend-todos-009-impl-001.md`（001 记录的是「当时开不了工」的取证）
- 只记录本轮，不改写 `agent-todos-009.md` 与 001
- 日期：2026-11-23（距 001 约 1 天）

## 0. 结论：B38 现在可以做了，已执行完

| 复核项 | 结果 | 证据 |
|---|---|---|
| 产物同步（口径 33） | ✅ | 容器 `index.html` 引用 `/assets/index-BnS1iCBn.js`，与我本地 `web/dist/assets/index-BnS1iCBn.js` **同名** |
| 文案：`待复核` = 0 | ✅ | 容器 JS 里 `待复核` 计数 **0**（001 记录时是 1） |
| 文案：`未复核` ≥ 1 | ✅ | 容器 JS 里 `未复核` 计数 **1**（001 记录时是 0） |
| 样式：`kp-unverified` / `kp-mastery` | ✅ | `GET /assets/KnowledgePointView-BOPcekJn.css` 各命中 **1** 次 |
| SPA 回落 | ✅ | `/workbench` 直接打开 200 + 正常渲染（`/library`、`/pending` 同） |
| 公共题灰标文案 | ✅ | 弹窗标签实测 `#26 \| 难度 2 \| 来源 同济大学…第二章 §2.3 复合函数的求导法则 \| 未复核` |
| 沉淀详情保存 + 刷新不回退 | ✅ | 保存后 `.sediment-meta` = `已入库 置信度 0.95 错因：我的错因`；`reload()` 后错因文本 `B38 复核 11:03:03` 仍在 |
| 待定区可用 | ✅（空态） | 该账号 `total=0`，页面显示「待定区还是空的」，无空标签残留 |
| 无前端异常 / 无 mock 残留 | ✅ | 0 个 pageerror；21 次 `/api` 全部走 8090，无 5174 |

`web/.tmp/ui-b38.mjs` **10/10 PASS**。截图：`web/.tmp/shots/b38-unverified.png`（弹窗灰标「未复核」）、`b38-sediment-save.png`（详情页错因已存）、`b38-pending.png`（待定区空态）。

## 1. 与 001 的差异：A45 判据里那两条「不可达」已被绕过

001 指出 `grep -c subjectLabel` 与在 `index-*.js` 里 grep `kp-*` 都做不到。这次复核改用等价但可达的判据，全部命中：

```bash
# 容器 JS：文案对（旧包是 待复核=1/未复核=0）
未复核 = 1    待复核 = 0
# 路由级 CSS chunk：灰标与掌握度样式在
/assets/KnowledgePointView-BOPcekJn.css → kp-unverified=1  kp-mastery=1
# 产物同步：容器文件名 == web/dist 文件名
container /assets/index-BnS1iCBn.js == dist index-BnS1iCBn.js
```

## 2. 仍缺数据的一条（不是前端问题）

A46 的「待定区显示科目标签」需要一条 `status=draft` 的沉淀，而 8090 这台实例上没有（该账号 `GET /api/sediments/pending` → `total=0`）。后端源码 `demo/src/main/java/com/glean/domain/dto/SedimentPendingItem.java` 已按 v1.13 落成六字段（`id/stemMd/status/subject/confidence/gateReport`，`subject` 回落顺序 `question.subject → sediment.subject → "MATH"`），但**运行实例是否已包含这次改动无法用时间戳证明**——`demo/target/glean.jar` 的 `LastWriteTime` 是 `1980-02-01`（可复现构建把时间归零了）。

这一条留给 A47 的弱上游跑批：那边用 `FAKE_SEDIMENT_WEAK` 造 draft 时会自然覆盖。前端侧已确认：`PendingView` 的 `subjectLabel()` 认 `MATH/NETWORK` 就翻中文，缺失就整块不渲染，**样本一到就会显示，不需要再改代码**。

## 3. 本轮没有改动业务代码

B38 是复核项；`web/src` 与上轮一致（`typecheck` / `check:copy` / `build` 沿用 001 的绿灯结论）。本轮唯一新增产物是复核脚本 `web/.tmp/ui-b38.mjs`（一次性，不进 package.json）。
