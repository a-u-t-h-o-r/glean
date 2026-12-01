# todos-008 前端实施记录 001（B34 draft 走查 + B37 灰标文案）

- 针对文档：`docs/agent-todos-008.md`（v1.0，依赖契约 api-spec v1.12）§4.2 前端 B34 / B37 / B35
- 只记录本轮，不改写 `agent-todos-008.md` 与既有的 `frontend-todos-00x-impl-*`
- 走查日期：2026-11-22

## 0. 结论表

| 项 | 状态 | 依据 |
|---|---|---|
| **B34** draft 态走查 | **完成** | 弱化假上游产出真 draft 样本，UI 走查 **14/14 PASS** |
| **B37** 灰标文案三态 | **完成** | 「待复核」→「未复核」；`assumed` 实测仍显示灰标（数量不变） |
| B35 待复核反向用例 | **延后** | 实测 40 条公共题 `verifiedBy` 全是 `assumed`，仍无 `verified` 样本 |

## 1. 为了跑 B34 搭的隔离环境（不动你正在用的 8080/5173）

B34 需要 `local,local-fake` 双 profile + 弱化假上游，而 8080/5173 已被占用，所以另起一套：

| 角色 | 端口 | 启动方式 |
|---|---|---|
| 弱化假上游 | 8001 | `$env:FAKE_SEDIMENT_WEAK='1'; node demo/scripts/fake-upstream.mjs --port 8001` |
| 后端（双 profile，上游指向 8001） | 8081 | `java -jar target/glean.jar --spring.profiles.active=local,local-fake --server.port=8081 --glean.ai.deepseek.base-url=http://127.0.0.1:8001/v1 --glean.ai.bailian.base-url=http://127.0.0.1:8001/v1` |
| 前端 dev server | 5199 | `$env:VITE_DEV_PORT='5199'; $env:VITE_API_PROXY_TARGET='http://127.0.0.1:8081'; npm run dev` |

为此改了一处**开发期配置**（`web/vite.config.ts`）：新增两个可选环境变量 `VITE_DEV_PORT`、`VITE_API_PROXY_TARGET`，默认值不变（5173 / mock5174 或 8080），**不影响生产构建**。理由：故障注入联调必须能并起第二套环境，否则每次都得抢 8080。

踩坑记录（供下次省时间）：
- `fake-upstream.mjs` **不读位置参数**，只认 `--port` 或 `FAKE_UPSTREAM_PORT`；`node fake-upstream.mjs 8001` 会照样抢 8000 并 `EADDRINUSE`。
- 上传用的测试图必须是**真 PNG**（自己按 IHDR/IDAT/IEND 拼 + `deflateSync`）；随手找的 1×1 base64 PNG 会被后端判 `GLEAN-2001 图片格式不支持`。

## 2. B34 走查结果（`web/.tmp/ui-b34.mjs`，Playwright + 本机 Chrome，1440×900）

```
PASS  建页 201                     status=201 pageId=401 q=3
PASS  拿到 questionId              id=1321
PASS  解题产出 jobId               jobId=107
PASS  job 结束                     status=done
PASS  job 产出沉淀                 sedimentId=62
PASS  沉淀为 draft 且闸门有 fail    status=draft gate=["confidence:fail","solutionDepth:pass","methodPresent:fail","errorCauseEvidence:pass"]
PASS  待定区含该沉淀                total=1
PASS  draft 不计入 sedimentCount    before=0 after=0
PASS  登录成功
PASS  待定区列表可见该沉淀          含 #62=true
PASS  闸门里置信度/方法描述显示未通过  [置信度:未通过, 解答完整度:通过, 方法描述:未通过, 错因依据:通过]
PASS  确认按钮禁用并说明原因          disabled=true reason=先改一处（方法、易错点或错因），才能确认入库
PASS  无页面异常
PASS  所有 /api 走 5199 代理          calls=30
合计 14，通过 14，失败 0
```

对照 todos-008 §4.2 给的 B34 判据，逐条落地：

| 判据 | 实测 |
|---|---|
| 待定区列表可见 | ✅ 列表出现 `#62`，侧栏角标 `1` |
| 点进详情时「确认」禁用（`gateFailed` 且未编辑） | ✅ `disabled=true`，右侧给出原因文案 |
| `gateReport` 四条里 `confidence`/`methodPresent` 显示 fail | ✅ 两条红色「未通过」，另两条绿色「通过」，且理由为后端原文（`置信度 0.30 低于阈值 0.55`、`缺少可迁移的方法/套路描述`） |
| `sedimentCount` 不变（draft 不计入） | ✅ 树上合计 `0 → 0` |

截图：`web/.tmp/shots/b34-pending.png`（待定区一条 draft，含置信度 0.30 与「看闸门明细 / 打开」）、`b34-draft-detail.png`（详情页：闸门四行、确认按钮禁用 + 原因、方法/易错点/错因三个输入框）。

## 3. B37 灰标文案

`web/src/utils/copy.ts` 里 `library.unverified`：`待复核` → **`未复核`**，并加注释说明三态规则。判据保持 `provenance.verifiedBy !== 'verified'`——`pending` 与 `assumed` 都显示「未复核」，只有人工签字的 `verified` 不显示。

实测（`web/.tmp/ui-b37.mjs`，打 8080 真实数据）：

```
verifiedBy 分布 {"assumed":40}
弹窗标签 ["#26","难度 2","来源 同济大学…第二章 §2.3 复合函数的求导法则","未复核"]
灰标数量 1
```

也就是说 A43 已把 40 题刷成 `assumed`，前端**灰标数量没有变化**、文案变成「未复核」，与 todos-008 的验收判据一致。截图 `web/.tmp/shots/b37-unverified.png`。

## 4. 顺带修掉的一个可见缺陷（走查中发现）

待定区列表项左侧原本有一个**空标签块**：模板直接渲染 `{{ item.subject }}`，而 `GET /api/sediments/pending` 的 items 实测**没有 `subject` 字段**（后端 `SedimentPendingItem` 只序列化 `id/stemMd/status/confidence/gateReport`），于是标签是空的；即使有值也会把 `MATH` 这种枚举直出给用户。

改法（`web/src/views/PendingView.vue`）：新增 `subjectLabel(item)`，`MATH`/`NETWORK` 翻成「数学」「网络」，认不得或缺失时**整块不渲染**（`v-if`）。

## 5. 需要你转给后端的一条（契约与实现对不上）

**CI-13**：`docs/api-spec.md` §5.5 把 `GET /api/sediments/pending` 的 items 定义为 `SedimentSummary` + `gateReport`，而 `SedimentSummary` 含 `subject`、`errorCauseSource`、`knowledgePointIds`、`createdAt/updatedAt`；后端 `demo/src/main/java/com/glean/domain/dto/SedimentPendingItem.java` 只回 `id / stemMd / status / confidence / gateReport`。

- 影响：前端类型按契约写（`PendingSediment extends SedimentSummary`），运行时这些字段是 `undefined`；我已在 UI 做了缺省处理，不会崩，但**契约要么收窄成这个精简 DTO，要么后端补齐字段**，二者选一。
- 我这边不改契约，等你/后端定；默认行动：前端继续按「缺就不显示」处理。

## 6. 阻塞与下一步

- **B35**：等出现第一个 `verified` 样本再补反向用例（A43 之后是 `assumed`，不是 `verified`）。
- B34 的 draft 样本环境（8001/8081/5199 三件套）我随时可重建，脚本是 `web/.tmp/ui-b34.mjs`，重建命令见 §1。
- 闸门：`npm run typecheck` exit 0、`npm run check:copy`「无裸中文、无禁词」、`npm run build` 通过（`✓ built in 4.99s`）。
