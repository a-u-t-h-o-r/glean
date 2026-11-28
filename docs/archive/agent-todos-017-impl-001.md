# todos-017 前端实施记录 001（B46：闸门规则改名 `optionCheck` → `answerUniqueness`）

- 针对文档：`docs/agent-todos-017.md` §4 B46（契约基线 api-spec **v1.20**）
- 只记录本轮新增，不改写 `agent-todos-017.md`
- 记录时间：2026-11-27

## 0. 结论表

| 项 | 状态 | 依据 |
|---|---|---|
| B46 前端改名 | **完成** | 6 个文件改完；拦截式 **16/16**；三道闸门全绿 |
| `types.ts:143` 的 `optionCheck`（`quality` 三重自检字段） | **按文档要求未动** | 复查：`src` 内仅剩 2 处 `optionCheck`，都在 `types.ts`（`:143` 字段 + `:236` 改名沿革注释） |
| 未知 `rule` 兜底 | **已验证未退化** | 新脚本第 3 组用例：`futureRule` 原样显示枚举值 + 原因，5 行不崩 |
| 真数据复核（A68 造 `answerUniqueness:fail`） | **未做** | 依赖后端 A67 改名 + V10 迁移 + A68 假上游开关，当前代码里仍是 `appendOptionCheck` |

## 1. 改动清单

| 文件 | 位置 | 改动 |
|---|---|---|
| `web/src/api/types.ts` | `:219-224`、`:231-245` | 两段注释的规则名与版本号（v1.19 → v1.20）同步；`GateRule` 联合类型 `| 'optionCheck'` → `| 'answerUniqueness'`；补一句「v1.19 叫 `optionCheck`，与 `MessageQuality.optionCheck` 同名不同义」 |
| `web/src/api/types.ts` | `:143` | **未动**（`optionCheck: boolean | null` 属 `MessageQuality`） |
| `web/src/utils/copy.ts` | `:351-352` | `optionCheck`/`optionCheckHint` → `answerUniqueness`/`answerUniquenessHint`（值不变） |
| `web/src/utils/copy.ts` | `:369-371` | `gateOptionCheck`/`gateOptionCheckHint` → `gateAnswerUniqueness`/`gateAnswerUniquenessHint`（值不变） |
| `web/src/views/PendingView.vue` | `:18`、`:25`、`:30`、`:33` | 注释版本号、`RULE_LABEL` 键、`ruleHint()` 的判断字符串 |
| `web/src/views/SedimentDetailView.vue` | `:46`、`:55`、`:60`、`:63` | 同上（该页 `ruleHint` 保留 `solvability` 分支） |
| `web/.tmp/ui-b46.mjs` | 新建 | 由 `ui-b45.mjs` 改出：桩数据用新名，并新增「未知 rule」与「不残留旧名」两组断言；`ui-b45.mjs` 保留作历史证据 |

未改动的相邻项（有意为之）：

- `web/mock/server.mjs:935`、`:978` 的 `quality: { …, optionCheck: null, … }` —— 这是 `message.quality`，不是闸门规则；
- `PendingView` / `SedimentDetailView` 的 `ruleLabel()` 链条 `labelOf(...) ?? RULE_LABEL[rule] ?? rule` 原样保留 —— 这就是未知规则的原样兜底。

## 2. 验收（`web/.tmp/ui-b46.mjs`，Playwright + 本机 Chrome，1440×1000，`page.route` 拦 `/api/**`）

```
PASS  详情页：五行（含新规则）              rows=5
PASS  详情页：标签为「答案唯一性」
PASS  详情页：该行为未通过                  未通过 …
PASS  详情页：原因可读（含 C、D）
PASS  详情页：说明指向答案                  这类失败指向答案本身，与题面无关
PASS  详情页：不残留旧规则名 optionCheck
PASS  详情页：四行场景仍是 4 行             rows=4
PASS  详情页：四行场景不出现「答案唯一性」
PASS  未知 rule：仍渲染 5 行                rows=5
PASS  未知 rule：原样显示枚举值              futureRule
PASS  未知 rule：原因照常显示
PASS  待定区：五行含新规则                  rows=5
PASS  待定区：标签「答案唯一性」
PASS  待定区：说明指向答案                  指向答案本身，与题面无关
PASS  待定区：四行场景 4 行且无提示          rows=4
PASS  无页面异常
合计 16，通过 16，失败 0
```

截图：`web/.tmp/shots/b46-detail-uniqueness.png`（详情页五行，第五行「答案唯一性 · 未通过」+ 原因 + 橙色说明）、`b46-pending-uniqueness.png`（待定区明细同样五行 + 提示）。

三道闸门：`npm run typecheck` exit 0；`npm run check:copy`「文案检查通过：无裸中文、无禁词」；`npm run build` `✓ built in 6.67s`（`index--_0PioOQ.js` 1,098.59 kB / gzip 364.31 kB）。

## 3. 与后端的同批上线约束

- 这份前端只认新名 `answerUniqueness`。**A67 之前，库里 `gate_report.rule` 还是 `optionCheck`**，此时前端会把那条规则原样显示成 `optionCheck`（不崩、但中文名丢了）。这不是前端 bug，是「前端先行」的必然中间态，A67 + V10 迁移落地后自动恢复。
- A68 落地后用真链路复核一次：`FAKE_OPTION_DOUBLE=1` + 后端 `local,local-fake` → 跑一道含 `(A)(B)(C)(D)` 的题 → 详情页应看到「答案唯一性 · 未通过」，待定区同步显示提示。复跑命令与 B45 相同，脚本目录 `web/.tmp/`。

## 4. 环境备注

- 5173 由本轮启动的 `npm run dev` 提供（后台 job `pwsh-120a22f2e23049fc`），验收全程未依赖后端。
- 脚本与截图都在 `web/.tmp/`，不入仓库、不进 `package.json`。
