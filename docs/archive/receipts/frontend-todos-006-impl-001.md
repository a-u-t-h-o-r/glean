# todos-006 前端实施记录 001（B31 沉淀详情与确认入口）

- 针对文档：`docs/agent-todos-006.md`（v1.0，依赖契约 api-spec v1.10）§4 前端 B31–B33、§5 口径 21–25
- 本文档只记录本轮新增内容，不改写 `docs/agent-todos-006.md` 与既有的 `docs/frontend-todos-005-impl-001/002.md`
- 记录时间：2026-11-22

## 0. 结论表

| 项 | 状态 | 说明 |
|---|---|---|
| B31 沉淀详情页 + 确认/修正入口 | **完成** | 代码落盘、三道闸门通过、UI 走查 14/14 |
| B32 draft 态样本走查 | **阻塞（缺数据）** | `/api/sediments/pending` 仍 `total=0`，没有任何 `status=draft` 样本 |
| B33 待复核灰标反向用例 | **阻塞（缺数据）** | 40 条公共题 `provenance.verifiedBy` 全部 `pending`，无 `verified` 样本 |

## 1. 先做的事实核查（文档里有三处与实际不符）

1. `agent-todos-006.md` 称「`web/src/views/PendingView.vue` 等 11 个 view 仍是 0KB 占位」——**不成立**。实测 `web/src/views/*.vue` 全部 1.4–12.1 KB（`PendingView.vue` 6303 B、`LibraryView.vue` 10828 B、`KnowledgePointView.vue` 12097 B、`CardDetailView.vue` 10146 B…），15 个路由页在 B17–B22 那一轮都已换成真实实现。因此 B31 的定位是**新增沉淀详情页**，不是补占位。
2. 待定区只收 `draft`：`docs/api-spec.md:489-494` 写明 `draft --gate pass--> pending --user confirm--> confirmed`，`gate fail` 则留在 `draft`；`GET /api/sediments/pending` 的示例 item 就是 `status:"draft"`（`docs/api-spec.md:791-796`）。所以「`/sediments` 里有 `status=pending` 但待定区为空」是正确行为，`PendingView.vue` 不需要额外按状态过滤。
3. 确认必须带详情 `version`：`agent-todos-006.md` §2 的提醒是对的，实测也复现了——用列表摘要上的 `version ?? 1` 调 `confirm` 得 `409 GLEAN-9003` 且 `details.version` 给出服务端当前值（0）；改成先 `GET /api/sediments/{id}` 再确认就 200。

## 2. 契约落点（api-spec v1.10）

| 端点 | 位置 | 本轮用法 |
|---|---|---|
| `GET /api/sediments/{sedimentId}` | `docs/api-spec.md:742-800`（§5.5） | 进页面第一件事取完整对象：`version`、`gateReport`、`errorCauseSource` 都从这里来 |
| `PATCH /api/sediments/{sedimentId}` | 同上 | body 只放改动字段 + `version`；改 `errorCauseMd` 时服务端强制 `errorCauseSource=USER_EDIT`，响应回整对象 |
| `POST /api/sediments/{sedimentId}/confirm` | 同上 | `{patch, version}` → `{id, status, version, reviewItemId}`；闸门 fail 未修正时 `GLEAN-4007`，`version` 过期 `GLEAN-9003` |
| `POST /api/sediments/{sedimentId}/reject` | 同上 | 204，接口保留在 UI 的「不要了」按钮上 |
| `DELETE /api/sediments/{sedimentId}` | 同上 | 204，只对已入库沉淀显示 |

## 3. 代码改动清单

| 文件 | 改动 |
|---|---|
| `web/src/api/sediments.ts` | 新增 `getSediment`、`SedimentPatch`、`patchSediment(sedimentId, patch, version)`、`ConfirmSedimentResult`、`confirmSediment(sedimentId, patch, version)`、`rejectSediment`、`deleteSediment`；注释写明 `version` 必须取自详情 |
| `web/src/api/types.ts` | `Sediment extends SedimentSummary` 补齐 `questionId`、`sessionId`、`finalAnswer`（模板要用 `finalAnswer`） |
| `web/src/views/SedimentDetailView.vue` | 新建（433 行）：闸门四行 + 题面/最终答案/解答 Markdown 渲染 + 方法/易错点/错因三个可编辑框 + 挂靠知识点 + 保存/确认/不要了/删除；`confirmBlocked`（闸门 fail 且用户未做人工修正）时禁用确认并显示原因 |
| `web/src/router/index.ts` | 新增 `sediments/:sedimentId`（name `sediment-detail`，`props: true`，`meta.title = COPY.titles.sediment`） |
| `web/src/views/PendingView.vue` | 每行加「打开」→ `/sediments/{id}` |
| `web/src/views/KnowledgePointView.vue` | 我的沉淀行加同样的「打开」入口 |
| `web/src/utils/copy.ts` | `titles.sediment`；新增 `sediment` 段 40 余个键（闸门/状态/错因来源/按钮/错误提示），全部走 `COPY` 不裸写中文 |

交互细节（口径 21–25 的落点）：

- **版本号一律来自详情**：`save()` 与 `confirm()` 都用 `sediment.version`，`GLEAN-9003` 时提示后重新 `load()` 拉最新详情，不做任何本地版本自增猜测。
- **人工修正判定**：三份快照 `sediment`（服务端最新）/`form`（编辑中）/`saved`（上次保存值）；`dirty` 看 `form` 与 `saved` 的差异，`editedOnce` 记录是否已保存过修正，`confirmBlocked = gateFailed && !dirty && !editedOnce`。
- **4007 / 6001 / 3002 都是软错误**：`GLEAN-4007` 走 `ElMessage.warning`，不弹红框；`3002`（题目已解答）在题行也是 warning。

## 4. 验收证据

脚本 `web/.tmp/ui-b31.mjs`（Playwright + 本机 Chrome，viewport 1440×900，账号 `b30128889`）：

```
PASS  登录
PASS  闸门四条规则            置信度=通过 | 解答完整度=通过 | 方法描述=通过 | 错因依据=通过
PASS  闸门规则名已本地化       置信度/解答完整度/方法描述/错因依据
PASS  状态为待确认            待确认 置信度 0.95 错因：系统推测
PASS  初始错因为系统推测
PASS  题面/答案已渲染为 Markdown   count=3
PASS  保存后错因来源变「我的错因」 待确认 置信度 0.95 错因：我的错因
PASS  刷新后来源仍为「我的错因」
PASS  刷新后错因文本保留       我把 $\sin x$ 的等价无穷小记成 $x^2$…
PASS  确认按钮可用（无 fail 闸门）
PASS  确认后状态已入库         已入库 置信度 0.95 错因：我的错因
PASS  已入库后出现删除入口
PASS  无请求打到 mock 5174    bad=0
PASS  无页面异常
合计 14，通过 14，失败 0
```

截图（`web/.tmp/shots/`）：

- `b31-detail.png`（整页）：沉淀 #33，闸门四行全绿、`最终答案 3/2`、解答里的公式是渲染后的 KaTeX、错因框已写入且 meta 显示「我的错因」、底部「保存修改 / 确认入库 / 不要了」；
- `b31-confirmed.png`：确认后 meta 变「已入库」，按钮区换成「删除」，「返回个人库」替代「返回待定区」。

闸门（B31 改动后复跑）：

```
npm run typecheck   → exit 0
npm run check:copy  → 文案检查通过：无裸中文、无禁词
npm run build       → ✓ built in 6.59s
```

## 5. 仍未完成与依据

| 项 | 阻塞原因 | 解阻条件 |
|---|---|---|
| B32 draft 走查 | `GET /api/sediments/pending` 实测 `total=0`；本轮三条沉淀 `gateReport` 全部 4 条 pass，生成不出 `draft` | 出现一条闸门 fail 的沉淀（真实上游解析质量差时会自然产生） |
| B33 待复核反向用例 | 40 条公共题 `provenance.verifiedBy` 全部 `pending`，没有 `verified` 样本可验证「不该出现待复核标签」 | 公共题库出现至少 1 条 `verifiedBy=verified` 的记录 |

另注：本轮实测三条沉淀 `knowledgePointIds=[]`，与 `agent-todos-006.md` §1.1 的 A34（知识点短名匹配落空）一致——个人库全「陌生」是后端问题，前端按 `strange`/`unmounted` 文案如实展示，未做任何掩盖。
