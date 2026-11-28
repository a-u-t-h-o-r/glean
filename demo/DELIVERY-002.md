# Glean M1 后端交付说明 · 增补 002

本文件是对 `demo/DELIVERY.md`（001）的**追加**，不修改原文。生成日期：2026-11-20（第二轮收尾）。

---

## 1. 本轮新增/修改的文件

| 文件 | 变更 |
|---|---|
| `demo/scripts/smoke-m1-edge.mjs` | 新增：22 条边界与负面路径断言（见第 2 节） |
| `demo/scripts/fake-upstream.mjs` | 新增失败模式：`__badjson`（200 但正文非 JSON）、`__fail500`（上游 500）、`__hang`（不响应）；原有 `__empty` / `__toomany` 不变 |
| `demo/scripts/smoke-m1.mjs` | 仅修 `Cache-Control` 断言为「指令包含」判定（Spring 规范化顺序 `max-age=86400, private`，语义同契约） |
| `demo/.gitignore` | 追加 `.tmp/`、`.mvn-home/`、`data/` |

（`SecurityConfig` 的 `dispatcherTypeMatchers(ASYNC, ERROR)`、`JacksonConfig` 的秒级时间格式已在 001 前落地，此处只做记录。）

---

## 2. 边界与负面路径验收（`node demo/scripts/smoke-m1-edge.mjs`）

**通过 22 条 / 失败 0 条**。逐条覆盖：

| 场景 | 期望 | 实测 |
|---|---|---|
| 上游返回非 JSON（`__badjson`） | 201 + `needs_review` + `questionCount=0` + `detectNote="解析服务暂不可用，请手动框选或重新拆题"` | 全部符合 |
| 同上页面 reparse 仍失败 | 422 + `GLEAN-2004` + `details.suggest` | 422 / `GLEAN-2004` / `请调整提示后重新拆题，或手动框选补题` |
| 上游 500（`__fail500`） | 仍 201 软降级，不把 5xx 透给前端 | 201 / `needs_review` |
| 非图片（GIF 头） | 400 + `GLEAN-2001` | 400 / `GLEAN-2001` |
| 超大图（>10MB） | 413 + `GLEAN-2002` | 413 / `GLEAN-2002` |
| 页不存在 | 404 + `GLEAN-2006` | 404 / `GLEAN-2006` |
| 他人页 | 403 + `GLEAN-1006` | 403 / `GLEAN-1006` |
| 原图被清理后取图 | 400 + `GLEAN-2001` + `details.expired=true` | 400 / `GLEAN-2001` / `true` |
| 同用户建页第 11 次（10 次/分钟） | 429 + `GLEAN-9004` + `Retry-After` | 429 / `GLEAN-9004` / `60` |

至此 **api-spec §7.2.1 的三条固定 detectNote 文案全部被真跑验证过**（`未识别到题目`、`已识别 {N} 题，…请框选前 10 题`、`解析服务暂不可用，请手动框选或重新拆题`），第四种（正常）为 `null` + `parsed`。

---

## 3. 最终验收证据（同一份 target/glean.jar）

| 项 | 命令 | 结果 |
|---|---|---|
| 构建 | `.\mvnw.cmd -B -DskipTests package` | **BUILD SUCCESS**，`demo/target/glean.jar`（约 48MB） |
| 单测 | `.\mvnw.cmd -B test` | **17 tests / 0 failures**（SplitOrchestrator 5、ImageUtil 6、JwtService 6） |
| 服务 | `java -jar target/glean.jar --spring.profiles.active=local` | 8080 起、`/actuator/health` = UP，Flyway 应用 V1/V2 |
| 主流程 | `node demo/scripts/smoke-m1.mjs` | **85 条通过 / 0 失败** |
| 边界 | `node demo/scripts/smoke-m1-edge.mjs` | **22 条通过 / 0 失败** |

### api-spec §8 M1 六条复核

| # | 口径 | 结论 | 证据来源 |
|---|---|---|---|
| ① | 3 道数学题截图 → questionCount=3、文本与顺序正确 | 通过 | smoke 组 3：`status=parsed`、`questionCount=3`、`orderIndex=[0,1,2]` |
| ② | 逐题求解 → 流式完整解、done 后 usage 有值 | 通过 | smoke 组 6：`meta,status,status,delta×16,status,done`；`done.usage={tokensIn:128,tokensOut:64}` |
| ③ | 断网/刷新重进 → solveState 与现实一致（done 不重跑） | 通过 | smoke 组 10：断流后 `failed`；组 9：已 done 再求解 409 `GLEAN-3002` |
| ④ | 未登录访问 → `GLEAN-1001` | 通过 | smoke 组 2/5：401 + 统一错误包 + `X-Trace-Id` |
| ⑤ | access 过期 → 静默刷新重放成功无感 | 后端契约侧通过 | 1002 / refresh 轮换 / 重放已在 smoke 覆盖；「无感」需前端 401 拦截器联调 |
| ⑥ | 0 题或超 10 题 → 仍 201 + needs_review + detectNote，页级 crop 补第一题 → 页转 parsed | 通过 | smoke 组 11/12（`__empty` 与 `__toomany`）；edge 组补第三条文案与 reparse 2004 |

---

## 4. 尚未闭合（需要外部输入）

1. **真实截图**：`demo/scripts/fixtures/` 里现有一张临时生成图 `_tmp-smoke.jpg`（非交付资产）。你把真图放进去、删掉它，两条脚本都会自动用它重跑，结论应当不变（断言只看题数/顺序/状态，不看像素内容）。
2. **§8 ⑤ 的「无感」**：需要前端在 401/`GLEAN-1002` 时单飞刷新一次再重放；后端已按契约提供 1002 与 refresh 轮换，无法在后端单侧证明「无感」。
3. **提示词效果**：P1/P2 逐字落盘但假上游不读提示词，真实模型下的拆题质量未验证。
4. **连续跑 smoke 的限流**：登录 5 次/分钟/IP 是契约行为，1 分钟内连跑 3 次会得到 `GLEAN-9004`（这是正确行为，不是缺陷）；间隔一分钟即可。

---

## 5. 给前端的补充（在 001 的 5 条之外）

6. **`needs_review` 有三种成因**，前端只需原文直出 `detectNote`：未识别（0 题）、超 10 题（保留前 10 题）、上游不可用（0 题）。三种都能用 `POST /api/pages/{pageId}/crop` 补出第一题，补成功后页自动变 `parsed`。
7. **`POST .../reparse` 可能返回 422 `GLEAN-2004`**（这是唯一会以 4xx 出现的「拆题失败」），请把 `details.suggest` 直接展示给用户；其余拆题失败一律 201 软降级。
8. **取图 400 ≠ 图片坏**：`GLEAN-2001` 且 `details.expired=true` 表示原图/裁切图已过保留期，请把该题标成「原图不可用」而不是重试。
