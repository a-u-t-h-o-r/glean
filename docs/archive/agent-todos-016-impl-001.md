# todos-016 前端实施记录 001（B45：`optionCheck` 答案唯一性）

- 针对：`docs/agent-todos-016.md` §4 契约影响第 3 条与 `## 前端（B45）`（契约 api-spec **v1.19**）
- 只新增，不改写 `docs/agent-todos-016.md` 与既有 impl 记录
- 与 B41（`solvability` 第五行）合并为同一次改动，符合文档「同一处代码，建议合并一次改」

## 0. 结论表

| 项 | 状态 | 依据 |
|---|---|---|
| B45 前端标签与说明 | **完成** | 拦截式 12/12，详情页与待定区都能渲染该行；无该行时仍四行 |
| 「造一条真 `optionCheck=fail` 的沉淀」 | **阻塞（后端 A65 未落地）** | 见 §4 |
| 闸门（typecheck / copy / build） | 全绿 | 见 §5 |

## 1. 契约要求 → 实现

`docs/api-spec.md:260`（v1.19）把 `gate_report.rule` 定为六个取值，后两个是可选规则：

| rule | 中文标签 | 失败指向 | 落点 |
|---|---|---|---|
| `solvability` | 可解性 | **题面**（复核确认题面不足） | `draft` |
| `optionCheck` | **答案唯一性** | **答案**（题面含选项，但答案字母数与单选/多选判定不符） | `draft` |

前端只做三件事，**不加分支逻辑**：

1. `GateRule` 联合类型补 `optionCheck`（顺带把注释升级到 v1.19 的六值说明）；
2. 两个 `RULE_LABEL` 映射补 `optionCheck`；
3. 可选规则 `fail` 时在原因后追加一句指向说明（这正是文档要求的「说明这类失败指向答案而非题面」）。

`confirmBlocked` 逻辑未动——凡是 `fail` 都要先改一处才能确认，`optionCheck` 天然落在这个规则里。

## 2. 代码清单

| 文件 | 改动 |
|---|---|
| `web/src/api/types.ts:219-238` | `GateReportEntry` 注释升级到 v1.19；`GateRule` 补 `'optionCheck'`，并写明两条可选规则的语义差异 |
| `web/src/utils/copy.ts:350-351` | `pending.optionCheck: '答案唯一性'`、`pending.optionCheckHint: '指向答案本身，与题面无关'` |
| `web/src/utils/copy.ts:366-369` | `sediment.gateOptionCheck: '答案唯一性'`、`sediment.gateOptionCheckHint: '这类失败指向答案本身，与题面无关：改答案措辞，或放弃这一题。'`、`sediment.gateSolvabilityHint: '这类失败指向题面：换一张题面或重新拆题。'` |
| `web/src/views/PendingView.vue:19-33` | `RULE_LABEL` 补 `optionCheck`；新增 `ruleHint(rule)`（只对 `optionCheck` 返回说明） |
| `web/src/views/PendingView.vue:137-145` | 明细行在 `fail` 且有 hint 时追加 `（指向答案本身，与题面无关）`，`.pending-item__gate-hint` 用 warning 色 |
| `web/src/views/SedimentDetailView.vue:45-64` | `RULE_LABEL` 补 `optionCheck`；新增 `ruleHint(rule)`（`optionCheck` → 答案、`solvability` → 题面） |
| `web/src/views/SedimentDetailView.vue:256-264` | 闸门行在 `fail` 且有 hint 时追加说明，`.sediment-gate__hint` 用 warning 色 |

## 3. 验收（`web/.tmp/ui-b45.mjs`，拦截 `/api/**` 塞桩，12/12 PASS）

| 用例 | 断言 |
|---|---|
| 详情页（5 行） | `rows=5`；含「答案唯一性」；该行「未通过」；原因含 `C、D`；说明含「指向答案本身」 |
| 详情页（4 行） | 仍渲染 4 行；不出现「答案唯一性」；不出现「未通过」；无空行 |
| 待定区（5 行） | 明细展开后 5 行；含「答案唯一性」；含「指向答案本身，与题面无关」 |
| 待定区（4 行） | 4 行且无提示文案 |
| 页面异常 | 0 条 |

截图：`web/.tmp/shots/b45-detail-option-fail.png`、`b45-pending-option-fail.png`。

> 第一次跑是 11/12，唯一的 FAIL 是**我自己的桩造错了**（把 `optionCheck` 塞进四条常驻里替换了一条，只出 4 行）；改成「四条常驻 + 第 5 行 optionCheck」后转绿。这说明「非五即四」的断言是有效的。

## 4. 为什么没有真数据样本

判据要求「造一条 `optionCheck=fail` 的沉淀」，但目前造不出来，原因是后端还没实现：

```
Get-ChildItem demo/src/main/java -Recurse -Filter *.java | Select-String "optionCheck"
→ 无命中（GateService 只有 solvability 的 appendSolvability）
```

`demo/scripts/fake-upstream.mjs` 也没有任何选项相关开关，所以假上游同样造不出。等 **A65**（确定性「答案唯一性」检查）落地后，用它的回归用例 `question 1596` 即可直接验；前端这边无需再改代码。

## 5. 闸门

`npm run typecheck` exit 0 · `npm run check:copy`「无裸中文、无禁词」exit 0 · `npm run build` `✓ built in 6.22s`
（`index-Hrx2sBcf.js` 1,098.57 kB / gzip 364.29 kB；`index-BLBjEH60.css` 398.09 kB / gzip 58.53 kB）

## 6. 复跑

```powershell
cd web
npm run typecheck; npm run check:copy
$env:TEMP='D:\javaspace\Agent\Glean\web\.tmp-browser'; $env:TMP=$env:TEMP
node .tmp/ui-b45.mjs     # 拦截式 12 条，不依赖后端
```

A65 落地后的真链路补验：上传一道含 `(A)/(B)/(C)/(D)` 选项的题 → 让模型答出两个字母 → 详情页与待定区应各出现「答案唯一性 · 未通过」。
