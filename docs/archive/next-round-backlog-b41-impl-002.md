# B41 真数据验收记录 001（闸门第五行「可解性」+ 待定区科目标签）

- 针对文档：`docs/next-round-backlog-001.md` §3（B41 判据）、§6（B39 阻塞条件）；契约 api-spec **v1.14**
- 只记录本轮新增；不改写 `next-round-backlog-b41-impl-001.md`（拦截式 9/9 那次）与其它旧文档
- 记录时间：2026-11-25

## 0. 结论

| 项 | 结果 |
|---|---|
| **B41 真数据验收** | **通过**：后端真链路（`SolvabilityChecker` → `GateService` → DB）落出 5 行闸门，前端详情页第五行「可解性 · 未通过」+ 原因可读；普通题仍是 4 行 |
| **B39（顺带）** | **前端侧通过**：`GET /api/sediments/pending` 已带 `subject`，待定区显示「数学」标签；draft 样本可造（置信度 0.40 → `confidence` fail → `status=draft`） |
| 真模型判断质量 | **未验**（需真 Key）：本轮用受控假模型触发分支，验证的是「分支可达 + 渲染正确」，不是「模型判断准」 |

## 1. 这次和 001 的区别

001 是用 Playwright `page.route` 把 `/api/**` 拦掉塞假响应，只能证明**渲染函数**正确；
本轮把假响应换到**模型侧**，其余全是真的：

```
浏览器(5199) → vite 代理 → 后端(8081，真代码) → 假模型(8001，受控响应) → Postgres(15432)
```

- 后端代码未改一行；闸门、可解性复核、沉淀落库、待定区查询全走真实实现。
- 假模型 `web/.tmp/fake-solvable.mjs` 只做三件事让分支可达：解法正文含「条件不足」（命中 `SolvabilityChecker.mentionsEscapeHatch`）、沉淀置信度 0.40（低于 A57 的 0.65）、可解性提示词返回 `{"solvable":true,"reason":"…"}`。

## 2. 后端侧证据（`web/.tmp/probe-b41-8081.mjs`）

```
register ok userId=251
page 201 pageId=463 status parsed q=2
solve 200 → 解答含「条件不足」: true jobId=124
job done {"status":"draft","gatePassed":false,"sedimentId":93}
沉淀 93 status draft rows 5
  confidence      = fail :: 置信度 0.40 低于阈值 0.65
  solutionDepth   = pass :: 解析正文 111 字
  methodPresent   = pass :: 方法描述已给出
  errorCauseEvidence = pass :: 错因依据合规
  solvability     = fail :: 解答声称条件不足，但复核认为题面条件已足够：题面条件充分（solvable=true），但解答结论为「条件不足」
待定区 total 1 keys ["id","stemMd","status","subject","confidence","gateReport"]
```

`keys` 六项 = A46 的 v1.13 精简 DTO，说明**运行实例已含 A46**（`demo/target/glean.jar` 时间戳归零不能用时间戳判断，这次用响应字段判断）。

## 3. 前端侧证据（`web/.tmp/ui-b41-real.mjs`，1440×900，12/12 PASS）

```
PASS  登录成功                              http://localhost:5199
PASS  闸门渲染 5 行                         rows=5
PASS  第五行规则名为「可解性」
PASS  第五行为未通过且红色                  未通过 danger=true
PASS  第五行原因可读                        解答声称条件不足，但复核认为题面条件已足够：…
PASS  状态为「待定」或「待确认」             待定 置信度 0.40 错因：系统推测
PASS  确认按钮禁用并说明原因
PASS  待定区显示科目标签「数学」
PASS  待定区明细含「可解性」
PASS  待定区第一条正是该沉淀                  sedimentId=93
PASS  无页面异常
PASS  所有 /api 走 5199                      calls=11
```

截图：`web/.tmp/shots/b41-real-five-rows.png`（详情页五行，第五行红色「未通过」+ 原因整句）、`b41-real-pending.png`（待定区 #93 数学 置信度 0.40，展开后五行明细）。

## 4. 环境与复现命令

隔离端口，不抢用户自己的 8080/5173：

```powershell
# 1) 受控假模型（唯一与官方假上游不同的地方在文件头注释里写明）
node web/.tmp/fake-solvable.mjs --port 8001
# 2) 后端 8081 指向它（其余配置沿用 local profile）
cd demo
& 'C:\Users\admin\.jdks\ms-21.0.13.0.2-1\bin\java.exe' -jar target\glean.jar --spring.profiles.active=local --server.port=8081 `
  "--glean.ai.deepseek.base-url=http://127.0.0.1:8001/v1" "--glean.ai.bailian.base-url=http://127.0.0.1:8001/v1"
# 3) 前端 5199 指向 8081（vite.config.ts 的开发期开关，生产构建不受影响）
cd web; $env:VITE_DEV_PORT='5199'; $env:VITE_API_PROXY_TARGET='http://127.0.0.1:8081'; npm run dev
# 4) 造样本 + 核对
node web/.tmp/probe-b41-8081.mjs
node web/.tmp/ui-b41-real.mjs <用户名> glean1234 <sedimentId>
```

三个后台进程跑完即可关掉；它们不写 app 配置、不改仓库文件（脚本都在 `web/.tmp/`）。

## 5. 仍未验的与建议

| 项 | 说明 | 建议 |
|---|---|---|
| 可解性判断质量 | 假模型只会按我给的 reason 回答，真实模型是否会「误判为不可解」未知 | 用真 Key 跑 §3 的原题（`f(0)=f(1)=-2, ∫₀¹f=0`）一次，看第五行是否为「通过」且解答给出正确构造 |
| `solvable=false` 分支 | 本轮只覆盖 `solvable=true` → fail | 若要覆盖 pass 分支，把假模型的 `solvable` 改成 false 再跑一次即可（脚本改一行） |
| B40 / B42 | 等后端对应项 | 不动 |
| B39 完整判据 | 前端侧已通过；「draft 必须能被人工修正后入库」需走一次 `PATCH` + `confirm`（B31 已验，样本不同） | 需要时可以复用 `#93` 这条 draft 跑一次 |
