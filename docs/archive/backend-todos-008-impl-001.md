# backend-todos-008-impl-001 — 第八轮交付（A42 / A43 / A44）

> 版本：v1.0（2026-11-22）｜对应 `docs/agent-todos-008.md` §4.1｜依赖契约：api-spec v1.12
> 本文只增不改；之前所有 docs 未回改。`demo/scripts/recompute-kp.sql` 的 UPDATE 段**仍保持注释状态**。

---

## 1. 结论先行

| 项 | 状态 | 证据（可复现） |
|---|---|---|
| **A42** 前端静态产物托管 | ✅ 完成 | `http://127.0.0.1:8090/` 200 `text/html`（457 B index.html）；`/workbench`、`/library`、`/review`、`/settings` 直连刷新均 200 `text/html`（SPA 回落生效）；`/assets/*.js` 200 + `max-age=2592000, immutable` |
| **A43** `assumed` 增量 | ✅ 完成 | `UPDATE 40`；`GROUP BY verifiedBy` → `assumed=40`；`GET /api/public/questions/26` → `provenance.verifiedBy="assumed"` |
| **A44** 历史沉淀重算试算 | ✅ 出数（**未执行 UPDATE**） | 将被更新 **6** 行 / 其中新增挂载 **0** 行 / 会改变现有 `ids` **0** 行 |
| A41 价目校准 | ⛔ 维持阻塞 | 阈值仍 100.00，单价未动 |

---

## 2. A42：前端静态产物托管

### 2.1 改动

| 文件 | 改动 |
|---|---|
| `demo/nginx/glean.conf` | 加 `root /usr/share/nginx/html;` + `index index.html;`；`location /assets/` 单独长缓存 + `try_files $uri =404`；`location /` 用 `try_files $uri $uri/ /index.html`（history 路由回落）；`/api/` 与 `/actuator/health` 仍在最前 |
| `demo/docker-compose.yml` | nginx 服务增加只读挂载 `./web-dist:/usr/share/nginx/html:ro` |
| `demo/scripts/build-web-dist.ps1` | 新增：`cd web && npm run build` → 清空并复制 `web/dist/*` 到 `demo/web-dist/`。**只读 web/、只写 demo/，不改 web/ 任何文件** |
| `demo/web-dist/` | 已用现有 `web/dist` 产物填充（当前 1 个 index.html + favicon + assets 若干） |

一次性投放命令（给运维/用户）：

```powershell
powershell -ExecutionPolicy Bypass -File demo\scripts\build-web-dist.ps1
cd demo; $env:GATEWAY_PORT='8090'; docker compose --profile full up -d nginx
```

### 2.2 验收（`docker compose --profile full up -d` 后，实测）

```
GET /                    → 200 text/html  (457 B)
GET /workbench           → 200 text/html  (<!doctype html>… index.html，不是 404、不是 API JSON)
GET /library /review /settings → 200 text/html
GET /assets/CardDetailView-BY…js → 200 application/javascript, Cache-Control: public, max-age=2592000, immutable
GET /api/public/questions/26 → 200（走反代到 app:8080）
docker exec demo-nginx nginx -t → syntax is ok / test is successful
```

`M2`（你亲自刷 `/workbench`）现在可以直接做了：`http://127.0.0.1:8090/workbench`。

> 注意：`demo/web-dist/` 是**构建产物副本**，不会随前端源码自动更新；每次前端改完要重跑 `build-web-dist.ps1`，否则 Nginx 仍在发旧包。

---

## 3. A43：`assumed` 增量 SQL

`docs/public-library/workflow.md` 在本机不存在（只有 README/verify/review-packet/CSV/tools），因此按 todos §3.3 的语义自己写等价语句，执行并在同一事务里复核：

```sql
BEGIN;
UPDATE public_question
   SET provenance = jsonb_set(provenance, '{verifiedBy}', '"assumed"'::jsonb, true)
 WHERE provenance->>'verifiedBy' = 'pending';
-- UPDATE 40
SELECT provenance->>'verifiedBy' AS vb, count(*) FROM public_question GROUP BY 1 ORDER BY 1;
--  assumed | 40
COMMIT;
```

接口侧：`GET /api/public/questions/26` → `id=26 verifiedBy=assumed`，`provenance` 五键仍齐（`page/source/url/verifiedBy/year`）。数据库直查 `id IN (1,26)` 也都是 `assumed`。

**副作用（有意为之的护栏）**：`docs/public-library/tools/verify.mjs` 第 ④ 项断言「全员 `pending`」，现在跑会 FAIL。verify.md:139 已写明这种情况要改断言或加白名单，**不要直接删检查**——这条留给文档侧决定，我没动 `docs/`。

---

## 4. A44：历史沉淀重算试算（只 SELECT）

### 4.1 三个数（`demo/scripts/recompute-kp.sql` 第 1 段的等价聚合）

| 指标 | 数值 |
|---|---|
| 将被更新行数（`new_ids` 非空） | **6** |
| 其中会**新增挂载**的行数（原 `knowledge_point_ids` 为空） | **0** |
| 会**改变现有 ids** 的行数（集合比较，忽略顺序） | **0** |
| 有 `knowledge_point_names` 的候选行 | 6（`id` = 47/48/49/53/54/55） |

### 4.2 逐行明细

```
sediment_id | new_ids  | old_ids  | asked_terms | matched_terms
47          | [19, 20] | [20, 19] | 3           | 3
48          | [19, 20] | [20, 19] | 3           | 3
49          | [19, 20] | [20, 19] | 3           | 3
53          | [21, 23] | [21, 23] | 4           | 2
54          | [23]     | [23]     | 4           | 1
55          | [19, 20] | [20, 19] | 3           | 3
```

结论：

1. 这 6 行**本来就是 V6 之后写入的**（`knowledge_point_names` 非空），命中结果与现状**集合完全相同**，`new_ids` 与 `old_ids` 的差别只是数组顺序（`[19,20]` vs `[20,19]`）。
2. 历史沉淀（V6 之前那批）`knowledge_point_names IS NULL`，**根本不进候选**——所以「能不能重算历史行」的答案是：**这条脚本解决不了历史，只能靠重跑 P4**。
3. 我的建议：**不执行 UPDATE**。跑了只会把数组重排一遍并刷新 `updated_at`，没有任何语义收益，却会污染「沉淀是否被人动过」的观感。

---

## 5. 回归

| 项 | 结果 |
|---|---|
| `demo/nginx/glean.conf` 语法 | `nginx -t` ok |
| 三容器 | `demo-db` / `demo-app` / `demo-nginx` 全部 running（nginx `8090->80`） |
| 本地 dev 后端 `:8080` | 仍在跑（`local,local-fake`），供 smoke 使用 |
| `smoke-m1` / `smoke-m1-edge` | 本轮未重跑（无后端代码改动；A42/A43/A44 只动 nginx 配置、静态产物与数据） |

---

## 6. 未闭合

1. **A41 价目校准**：仍等百炼账单口径。
2. **`demo/web-dist/` 与前端源码可能不同步**：它是副本，不是构建钩子。要么每次手动跑 `build-web-dist.ps1`，要么以后在 CI 里串起来。
3. **cron 表达式的「真的会跑」仍无证据**：`RetentionTaskTest` 只证明方法被调时行为正确（todos-008 也点了这一条）。
4. **`verify.mjs` ④ 项会因 A43 而 FAIL**：需要文档侧把断言改成「非 `pending`」或加白名单，我不改 `docs/`。
5. **历史沉淀挂载**：只能重跑 P4（费用真实）或在未来给历史行补 `knowledge_point_names` 后再试算。

---

## 7. 给前端的一句话

`http://127.0.0.1:8090/` 现在就是完整站点（SPA + `/api` 反代）。前端请求只要保持相对路径 `/api/...` 即可；SSE 不要经过任何压缩层——Nginx 那边已经 `proxy_buffering off` + `gzip off`。
