# closeout-001 前端实施记录 002（B48 / B49 / B50 / B51 真数据复核）

- 针对文档：`docs/closeout-001.md` §2.1 **B48**、§2.2 **B49**、§2.3 **B50**、§2.4 **B51**
- 前一份记录：`docs/closeout-001-frontend-001.md`（B49/B50 的代码与拦截式验收）
- 本轮前提：后端 A72 / A76 / A80 / A83 已落地（代码与运行实例都在）
- 记录时间：2026-11-28；只新增，不改写 `closeout-001.md`

## 0. 结论

| 项 | 状态 | 证据 |
|---|---|---|
| **B51** `splitConfidence < 0.6` 轻提示 | **已完成（含真链路）** | 代码 3 处改动 + 真链路 UI **10/10** |
| **B48** 首字节前错误走 4xx + JSON | **回归通过** | 真链路 API **8/8**（409/JSON/`GLEAN-3002`、404/`GLEAN-2006`） |
| **B49** `answerOptionConsistency` 真数据 | **通过** | 真链路造出 sediment **165**，`answerOptionConsistency:fail`，UI **13/13** |
| **B50** `noSolutionClaim` 真数据 | **通过** | 同一条 sediment 的第八行，UI 同上 |

## 1. B51 代码改动（3 个文件）

| 文件 | 改动 |
|---|---|
| `web/src/api/types.ts` | `PageQuestion` 补 v1.23 只读字段 `splitConfidence: number \| null`、`splitBbox: SplitBbox \| null`；新增 `SplitBbox{x,y,w,h}`（不引 `pages.ts` 的 `CropBox`，避免 types → pages 的反向依赖） |
| `web/src/components/PageResultPanel.vue` | 新增 `LOW_SPLIT_CONFIDENCE = 0.6` 与 `isLowSplitConfidence(q)`；科目标签后追加 `el-tag type="warning" effect="plain"` + `title` 悬停说明；CSS `.question-item__low-confidence`（只调透明度，不抢眼） |
| `web/src/utils/copy.ts` | `workbench.lowSplitConfidence: '识别可能有误'`、`lowSplitConfidenceHint: '识图阶段这一题的置信度偏低，建议核对题面是否完整、选项有没有漏。'` |

**刻意不做的三件事**：不阻塞、不改 `solveState`、不参与任何判定（契约 v1.23 明写「不参与任何自动判定」）；`splitBbox` 只进类型不吃逻辑——框选初始框属 A84，另开一轮。

## 2. 验收证据（全部真链路，不是拦截桩）

环境：`8001` 假上游（`FAKE_SPLIT_LOW=0.42`、`FAKE_ANSWER_MISMATCH=1`、`FAKE_NO_SOLUTION_CLAIM=1`、`FAKE_SOLVABLE=true`）→ `8081` 后端（`--spring.profiles.active=local,local-fake`）→ `5199` vite（`VITE_DEV_PORT=5199`、`VITE_API_PROXY_TARGET=http://127.0.0.1:8081`）。不动别人在跑的 8080/8000/5173。

### 2.1 B51（`web/.tmp/ui-b51.mjs`，10/10）

```
PASS  注册 / 登录 / 上传 → 三题渲染
PASS  只有第一题带「识别可能有误」                 [true,false,false]
PASS  标签文案 / 悬停说明正确
PASS  其余两题不受影响（仍「排队中」）
PASS  轻提示不阻塞：全部解答可用
PASS  无页面异常
```

截图：`web/.tmp/shots/b51-low-confidence.png`（#0 是 `MATH · 识别可能有误 · 排队中`，#1/#2 只有 `MATH · 排队中`）。

### 2.2 B48（`web/.tmp/probe-b48.mjs`，8/8）

```
PASS  正常题：200 + text/event-stream（1085 字节，真出帧）
PASS  第一题落定 solveState=done
PASS  已结束题再 solve → 409 + content-type: application/json + GLEAN-3002（会话已归档或题目已结束）
PASS  不存在的题 → 404 + JSON + GLEAN-2006
```

也就是说 A72 生效了：**首字节前的业务错误不再被 `text/event-stream` 吞成 500**，前端 `isSoftError` 的软提示路径能按设计走。

### 2.3 B49 + B50 真数据（`web/.tmp/probe-b4950-real.mjs` 造样本，`web/.tmp/ui-b4950-real.mjs` 复核，UI 13/13）

造样本方式：上传一页 → 用**页级 crop 带选项表题面**造题（选项 C 原文是 `$M=c,\ m=b$`，模型答案写的是 `选 C：$M=b,\ m=c$`）→ solve → job → sediment。

真实沉淀 **165**（`status=draft`）的闸门：

```
confidence:pass · solutionDepth:pass · methodPresent:pass · errorCauseEvidence:pass
answerOptionConsistency:fail  所选字母 C 的原文是「$M=c,\ m=b$」，而答案写的是「$M = b, m = c$」，字母与原文不一致
noSolutionClaim:fail          结论段声称「无解」，需人工确认：## 最终答案 在给定条件下本题无解，题面条件自相矛盾。
```

UI 复核（详情页 + 待定区）：

```
PASS  详情页 6 行；第七行「答案与选项一致·未通过」、第八行「无解断言·未通过」
PASS  两行各自带提示（前者「指向答案字母，不是题面」、后者「需人工确认」）
PASS  最终答案「选 C：M=b,m=c」渲染成公式，无裸 $
PASS  待定区能看到 #165，展开明细 6 行且两行都有提示
PASS  无页面异常
```

截图：`web/.tmp/shots/b4950-real-detail.png`、`b4950-real-pending.png`。

## 3. 闸门

- `npm run typecheck` exit 0
- `npm run check:copy`「文案检查通过：无裸中文、无禁词」
- `npm run build` `✓ built in 7.01s`（`index-D4yaV3uC.js` 1,099.40 kB / gzip 364.55 kB）

## 4. 一条新的 UI 瑕疵（本轮发现，未改，等你定）

闸门的 `reason` 是**纯文本**，而 A76 的原因句里会引用选项原文，于是详情页/待定区会显示成：

> 所选字母 C 的原文是「`$M=c,\ m=b$`」，而答案写的是「`$M = b, m = c$`」，字母与原文不一致

裸 `$…$` 对用户不友好。三种可选做法（需要你选，我不擅自改契约或渲染层）：

1. **前端「只渲染公式、不解析 Markdown」**：对 `reason` 做仅 `$…$` → KaTeX 的局部替换。风险低，但要多一个渲染函数，且仍会碰到「半截公式」的流式场景（`reason` 是一次性到的，不存在半截）。
2. **后端在 `reason` 里不带 TeX**：把选项原文去掉 `$` 再写进提示（最省事，属后端改动）。
3. 维持纯文本（现状）。

我的建议是 **2**（一句话的事，前端零风险）；若你更希望前端兜，我按 1 做，并顺手处理 `## 最终答案` 这类以 `#` 开头的片段（第 8 行原因里就有，用 Markdown 渲染会变成标题，所以一定不能用整段 `md.render`）。
