# Glean M1 后端交付说明 · 增补 004

追加于 001/002/003，不改动原文。生成日期：2026-11-20。主题：`Idempotency-Key` 收口为必带（契约 v1.5）。

---

## 1. 改了什么

| 文件 | 变更 |
|---|---|
| `demo/src/main/java/com/glean/service/PageService.java:105-113` | `createPage` 入口新增判空：`idempotencyKey == null \|\| isBlank()` → `GLEAN-9001`，`details.fields["Idempotency-Key"]="该请求头必填"`；去掉原先 `key = null` 直接建页的旁路 |
| `demo/scripts/smoke-m1-edge.mjs` | 新增第 9 组 5 条断言（缺头 / 空串 / 带头仍 201） |

`demo/src/main/java/com/glean/controller/PageController.java:43` **保持 `required = false` 不变**：若交给 Spring 的 `required = true`，抛的是 `MissingRequestHeaderException`，只能给出笼统的 9001，拿不到 `details.fields`；在 Service 里判空才能按契约把「哪个头」告诉前端。

行为对照：

| 请求 | 之前 | 现在 |
|---|---|---|
| 缺 `Idempotency-Key` | 201 建页，`key=null`（不写幂等记录） | **400 `GLEAN-9001`**，`details.fields={"Idempotency-Key":"该请求头必填"}` |
| `Idempotency-Key: "   "`（空白） | 同上，按 null 处理 | 同上 400 |
| 带合法 key | 201（可重放） | 不变 |

---

## 2. 验收

| 项 | 结果 |
|---|---|
| `.\mvnw.cmd -B -DskipTests package` | BUILD SUCCESS |
| `node demo/scripts/smoke-m1-edge.mjs` | **27 通过 / 0 失败**（原 22 条 + 新增 5 条） |
| `node demo/scripts/smoke-m1.mjs` | **85 通过 / 0 失败**（未受影响，与预期一致：脚本与前端恒发该头） |

新增断言实测输出：

```
✓ 建页缺 Idempotency-Key → 400 — 实际 400
✓ 建页缺 Idempotency-Key → GLEAN-9001 — GLEAN-9001
✓ 建页缺 Idempotency-Key → details.fields 指出该头 — {"fields":{"Idempotency-Key":"该请求头必填"}}
✓ 建页空串 Idempotency-Key → GLEAN-9001 — GLEAN-9001
✓ 建页带 Idempotency-Key → 仍 201 — 实际 201
```

---

## 3. 对前端的影响

`web/src/api/pages.ts:26` 已经在建页时恒发 `Idempotency-Key`（`newIdempotencyKey()` 生成 uuid），因此**前端无需改动**。仅当有人手工用 Postman/curl 调建页时才需要补这个头。
