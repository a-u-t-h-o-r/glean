# 切真上游 · 后端交接（M2 开工）

> 版本：**v1.0**（2026-11-21）
> 给谁：**后端对话**。前端对应文档是 `docs/m2-real-upstream-frontend.md`。
> 依据：`docs/m2-kickoff-corrections-001.md`（v1.1）、`docs/agent-todos-002.md`（v1.5）、`docs/api-spec.md`（v1.6）、`docs/backend-ai-round-001.md`
> 边界：**只改 `demo/`**。不改 `web/`、不改 `docs/`、不改契约、不改提示词（提示词已冻结到 M2 之后 —— `backend-guide.md` §9.1–§9.4 四段文本一字不动）。

---

## 0. 一页速览

| 步骤 | 动作 | 预计 | 失败会怎样 |
|---|---|---|---|
| **A** | A17：`local` 里四行假上游搬去新 profile `local-fake` | 10 分钟 | 永远打假上游，后面所有"真实效果"全是假的 |
| **B** | 放大/关闭 `warn-threshold-cny-per-user-day` | 2 分钟 | 成本告警天天误报，久了被无视 |
| **C** | 真上游首跑自检 4 项 | 15 分钟 | 没跑就是不知道 key 通不通、thinking 关没关 |
| **D** | M2 第一块：`V3__sediment.sql` → `EmbeddingService` → P4 → jobs 真行 → 沉淀端点 | 2–3 天 | — |

**唯一外部依赖**：`BAILIAN_API_KEY` 已配好（User 级环境变量），无需再申请 key。

---

## 1. 开工前已核实的事实（不要重复核对）

| 事实 | 证据 |
|---|---|
| `BAILIAN_API_KEY` **已配置**，User 级，116 字符 | 2026-11-21 实测 |
| `DEEPSEEK_API_KEY` **未配置** —— **这是正确状态，不要补** | 见 §1.1 |
| `application-local.yml:21-27` 四行仍是假上游硬编码 | 见 §2 |
| `application-local.yml` 的 `jwt.secret` 在 `:20`，键名是 `glean.jwt.secret` | 与契约裁决一致 |
| 8080（后端）/ 8000（假上游）/ 15432（DB）当前都在跑 | 当前运行态 = 假上游 |
| `cost` 配置块在 `application.yml:85-92` | 见 §3 |

### 1.1 ⚠️ 不要设置 `DEEPSEEK_API_KEY`

`application.yml` 里是这条回落链：

```
api-key: ${DEEPSEEK_API_KEY:${BAILIAN_API_KEY:}}
```

`base-url` 的默认值是**百炼**（`dashscope.aliyuncs.com/compatible-mode/v1`）。若把 DeepSeek 官方 key 填进 `DEEPSEEK_API_KEY`，它会**优先命中**，然后带着百炼的 base-url 去请求 → **401**。

顺带：注册表里有个**拼错名**的 `DEEPSEEK_API_KRY`（`sk-e07…`，35 字符，值是真的）。它不被任何配置引用，建议**直接删掉**，避免后来人以为已经配好。

---

## 2. 步骤 A · A17：把假上游移进 `local-fake` profile

### 现状（`demo/src/main/resources/application-local.yml:21-27`）

```yaml
  ai:
    deepseek:
      base-url: http://127.0.0.1:8000/v1
      api-key: fake-deepseek-key
    bailian:
      base-url: http://127.0.0.1:8000/v1
      api-key: fake-bailian-key
```

这四行是**字面量**，不是 `${ENV:默认}` 占位符，所以只要 `local` profile 生效，环境变量就完全无效——这是「怎么切都还在打假上游」的真正原因。

### 要做的两件事

1. **新建** `demo/src/main/resources/application-local-fake.yml`，把上面 `ai:` 整块搬过去（保持嵌套层级一致）：

```yaml
# 仅用于故障注入联调：把上游指向本地假服务 demo/scripts/fake-upstream.mjs
glean:
  ai:
    deepseek:
      base-url: http://127.0.0.1:8000/v1
      api-key: fake-deepseek-key
    bailian:
      base-url: http://127.0.0.1:8000/v1
      api-key: fake-bailian-key
```

2. **删除** `application-local.yml` 里的 `glean.ai` 整块（`:21-27`），让它回落到 `application.yml` 的真值。

### 两种跑法

| 场景 | 启动参数 |
|---|---|
| **真上游**（默认，M2 起都用这个） | `-Dspring-boot.run.profiles=local` |
| 假上游故障注入 | 先 `node demo/scripts/fake-upstream.mjs`，再 `-Dspring-boot.run.profiles=local,local-fake` |

### 验收

- `local` 单 profile 启动后，`application-local-fake.yml` 存在但**不被加载**；建页时的上游请求打到 `dashscope.aliyuncs.com`（看日志里的上游 URL 或 `llm_call_log` 成本非 0）。
- `local,local-fake` 启动后行为与今天完全一致（85 条 smoke 仍应全绿）。

---

## 3. 步骤 B · 成本告警先放大

`demo/src/main/resources/application.yml:85-92`：

```yaml
  cost:
    warn-threshold-cny-per-user-day: 5.00     # ← :86，先改
    price:
      deepseek-in: 2.00                        # 以下五行全是旧价，A16 延后处理
      deepseek-out: 8.00
      vision-in: 3.00
      vision-out: 9.00
      embedding: 0.70
```

- **现在**：把 `warn-threshold-cny-per-user-day` 改成 `100.00`（或设 `0` 关闭告警）。
- **为什么**：价目表还是 DeepSeek 官方旧价，实际计费走百炼 → `cost_cny` 系统性偏离，¥5 阈值会天天误报，久了你就会无视它，那护栏等于没有。
- **什么时候改回来**：百炼免费额度（每模型 1M token）用尽后，按控制台现价重填五行价目，再把阈值调回（待办 **A16**）。
- 额度期内 `llm_call_log.cost_cny` **只作参考**，不要拿它做决策（口径 14）。

---

## 4. 步骤 C · 真上游首跑自检（4 项，缺一不可）

> 前提：`local` 单 profile + 已配 `BAILIAN_API_KEY`。

| # | 检查 | 通过标准 | 不通过说明什么 |
|---|---|---|---|
| ① | 建页（真试卷图） | `201`、`status="parsed"`（或 `needs_review`）、`detectNote=null`（除非真的超 10 题）、题数 ≤ 10 | `401/403` → key 或端点不对，不是代码问题；`needs_review` + `detectNote="解析服务暂不可用…"` → 上游不可达但被软降级吞掉了 |
| ② | **`llm_call_log` 有 `SPLIT` 行且 `cost_cny` 不为 0** | 至少一行 `type='SPLIT'`，`cost_cny > 0` | **最硬的证据**：假上游的成本恒为 0。若为 0 → 还在打假上游 |
| ③ | `GET /api/files/page/{pageId}` | `200`、`Content-Type: image/*`、字节数 > 1000 | 原图落盘/回读链路断 |
| ④ | 单题 solve 首字延迟 | 端到端首字 **< 1s**（上游正文首字实测 237ms） | 明显 > 1s → thinking 没关（`LlmConfig.java:40/54` 的 `customParameters` 没生效） |

### 4.1 这些脚本在真上游下**不能当验收**

- `demo/scripts/smoke-m1.mjs`（85 条）、`demo/scripts/smoke-m1-edge.mjs`（22 条）**依赖假上游的行为**（固定 3 题、`__toomany` 返回 12 条、固定 `usage`）。真上游下列断言会失真。
- 结论：**smoke 只在 `local,local-fake` 下有判据力**。真上游的验收就是上面 4 项 + 人工看图。
- 这正是 M1 的教训：假上游全绿，但 `GLEAN-2005` 分支在真模型下根本不可达（P1 永远最多返回 10 条）。

---

## 5. 步骤 D · M2 第一块开工顺序

按依赖顺序，**不要并行**（后一步依赖前一步的表或能力）：

1. **`V3__sediment.sql`**：`sediment` 表 + `embedding vector(1024)` 列 + HNSW 索引（`vector_cosine_ops`）。同时把 `pgvector` 扩展建起来（`CREATE EXTENSION IF NOT EXISTS vector;` 放这条迁移里）。
2. **`EmbeddingService`**：`dimensions=1024` 显式传；**单请求 ≤ 20 条**（21 条会 400 `batch size is invalid, it should not be larger than 20`），代码里自己做分批。
3. **P4 沉淀抽取接线**：求解流结束后**真的**跑一次抽取，把 `async_job` 那行 stub 换成真实结果（`result.sedimentId` 不再是 `null`）。
4. **沉淀端点 8 个**（`api-spec` §5 第 5 组），闸门与待定状态按 §7.2 判据：闸门未过 → `201`/`200` + `status="pending"`，**不是错误**。
5. **`V4__review_search.sql`** 与复习、卡片聚合留到第二块。

### 5.1 向量查询的硬约束（避免走弯路）

- 实体字段用 `float[]`，配自定义 `TypeHandler`；**不要**用 Wrapper 拼向量。
- ANN 查询只写 `@Select` 原生 SQL：`ORDER BY embedding <=> #{vec}::vector`，`SELECT` 里显式 `LIMIT`。
- 维度固定 1024 —— `qwen3.7-text-embedding` 的可选区间是 2560/2048/1536/**1024（默认）**/768/512/256，选 1024 是为了将来可退 `-flash` 而不用改 DDL。

---

## 6. 验收与回滚

- **M2 第一块出口判据**：真上游建页能落下一条带 `embedding` 的沉淀；`GET /api/jobs/{id}` 的 `result.sedimentId` 非空；同一题重复建页走幂等重放（返回同一 `pageId`）。
- **回滚**：A17 的回滚就是加 `local-fake` profile；不需要改代码。真上游出问题（额度耗尽 / key 失效）时，切回假上游即可继续开发前端联调。
- **额度耗尽与 key 无效的报错形态很像**（都是 401/403 一类），排查顺序：先看 `llm_call_log` 最近一条的时间与 `cost_cny`，再看百炼控制台余量。

---

## 7. 禁止事项与已知坑

**禁止**

1. 不改 `docs/`、不改 `web/`、不改契约（发现缺口写 `docs/backend-questions-003.md`）。
2. 不改 `backend-guide.md` §9.1–§9.4 四段提示词（已冻结）。
3. 不放松限流（`9004` / `Retry-After` 是对的行为）。
4. 不加 `if (mock)` 之类的开关——假上游是换 profile，不是代码分支。

**已知坑（都是踩过的）**

| 坑 | 现象 | 处理 |
|---|---|---|
| Maven 家目录不可写 | `~/.m2` 写入失败 | `$env:MAVEN_USER_HOME='D:\javaspace\Agent\Glean\demo\.mvn-home'` + `$env:MAVEN_ARGS='-Dmaven.repo.local=<同路径>\repository'` |
| 重新打包时 jar 被占用 | `Unable to rename 'glean.jar' to 'glean.jar.original'` | 先停占用 `target/glean.jar` 的进程 |
| PowerShell 5.1 | 无三元 `?:`；`*>` 重定向写 UTF-16 | 用 `[Text.Encoding]::Unicode` 读回 |
| 登录限流 | 连跑 smoke 撞 5 次/分钟/IP → `GLEAN-9004` | 加 3s 间隔；**不要**为此调大限流 |

---

## 8. 一句话交接

> `BAILIAN_API_KEY` 已就绪；A17 把假上游挪进 `local-fake` 后，`local` 就是真上游。先跑 §4 的 4 项自检（其中 `cost_cny > 0` 是唯一不可能造假的证据），再开 `V3__sediment.sql`。
