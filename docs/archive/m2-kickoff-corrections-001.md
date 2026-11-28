# M2 开工清单 · 更正 001

> 版本：**v1.1**（2026-11-21）　·　v1.1 仅追加 §3.5 用户裁决，正文 §0–§3 未改
> 针对：`docs/m2-kickoff-checklist.md` **v1.0** 的 §1.1（两 Key 两 Provider）、§1.2（三个必改模型名）、§2（五个必验疑点）、§3（护栏）
> 依据：`docs/backend-ai-round-001.md`（后端真上游实验报告）+ 我逐行复核的真实配置文件
> 规则：本文件只说「哪里写错了、实际是什么、谁改哪几行」，**不含代码**。旧文档不改写，两者冲突时**以本文件为准**。

---

## 0. 一页速览

| # | 我在 m2-kickoff v1.0 里写的 | 实际是什么 | 影响 |
|---|---|---|---|
| **C1** | 文本模型改 `deepseek-flash`，走 `api.deepseek.com` | **`deepseek-v4.1-flash`，走百炼兼容端点**（`application.yml:63/65`） | 只需一个百炼 Key 就能跑通三模型；DeepSeek 官方 Key 变可选 |
| **C2** | 用环境变量 `DEEPSEEK_BASE_URL` 切真上游 | **环境变量无效**：`application-local.yml:26-32` 是硬编码字面量 | 不改文件就永远打假上游，护栏白做 |
| **C3** | thinking 关闭列为「必验疑点 ④」 | **已闭环**：`LlmConfig.java:27` + `.customParameters()` @ `:40`/`:54`，实测首字 1425ms → **237ms** | A15 从必验降为「切换时扫一眼」 |
| **C4** | 价目表 `vision-in/out` 待校准 | 更严重：**`deepseek-in/out` 也错**（`application.yml:88-89` 仍是 DeepSeek 官方价 2.00/8.00） | `cost_cny` 与真实账单偏离，护栏阈值失去意义 |
| **C5** | （未提） | `GleanProperties.java:61/70/71` 三个 Java 默认值仍是旧模型名 | 不影响运行（yml 覆盖），但会误导后来人 |
| **C6** | 疑点 ③ `max-edge-px` 待验 | **仍然无法判定**：三张真图长边 926/935/1049，任何档都不触发缩放 | 需要一张长边 ≥3000 的真图 |
| **C7** | （未提） | 真 P2 行内公式用 **`\(...\)`**，不是提示词要求的 `$...$`；单页视觉 **15–24s** | 前端必须同时支持 4 种定界符；转圈文案按 20–30s |

---

## 1. 逐条更正

### C1 文本模型：`deepseek-v4.1-flash` + 百炼端点（不是 `deepseek-flash` + 官方端点）

真实配置（`demo/src/main/resources/application.yml`）：

| 行 | 内容 |
|---|---|
| `:63` | `base-url: ${DEEPSEEK_BASE_URL:https://dashscope.aliyuncs.com/compatible-mode/v1}` |
| `:64` | `api-key: ${DEEPSEEK_API_KEY:${BAILIAN_API_KEY:}}` ← **未设 DeepSeek Key 时回落百炼 Key** |
| `:65` | `model: deepseek-v4.1-flash` |
| `:68` | `bailian.base-url: ${BAILIAN_BASE_URL:https://dashscope.aliyuncs.com/compatible-mode/v1}` |
| `:69` | `bailian.api-key: ${BAILIAN_API_KEY:}` |
| `:70–72` | `vision-model: qwen3-vl-plus` / `embedding-model: qwen3.7-text-embedding` / `embedding-dimension: 1024` |

因此 **m2-kickoff §1.1 的「两 Key 两 Provider」要降级为「一 Key 三模型」**：

- 只配 `BAILIAN_API_KEY` → 求解（`deepseek-v4.1-flash` @ 百炼）、识图（`qwen3-vl-plus`）、向量（`qwen3.7-text-embedding`）全部走通。
- `DEEPSEEK_API_KEY` 变成**可选**：只在你想直连 DeepSeek 官方端点时才需要，且必须同时把 `DEEPSEEK_BASE_URL` 设成 `https://api.deepseek.com/v1`。
- 后端实测：百炼 Key 下 `deepseek-v4.1-flash` 不传参数 reasoning 首 512ms / 正文 955ms；`thinking disabled` → 正文 **527ms**。

> 结论：**M2 的 Key 清单从 2 个减到 1 个**（百炼）。请在百炼控制台确认免费额度覆盖 `deepseek-v4.1-flash`。

### C2 切真上游的开关在 `application-local.yml`，不在环境变量

`demo/src/main/resources/application-local.yml:26-32`（逐字）：

```yaml
  ai:
    deepseek:
      base-url: http://127.0.0.1:8000/v1
      api-key: fake-deepseek-key
    bailian:
      base-url: http://127.0.0.1:8000/v1
      api-key: fake-bailian-key
```

这四行是**字面量，不是 `${ENV:default}` 占位符**，所以：

- 只要 `local` profile 生效，设 `DEEPSEEK_BASE_URL` / `BAILIAN_API_KEY` **完全无效**，请求照样打 `127.0.0.1:8000`。
- 这也是为什么「现在 8080 跑的是新 jar + local profile → 直连假上游」（`backend-ai-round-001.md` §8 运行态）。

三种切法（**推荐 B**）：

| 方案 | 做法 | 代价 |
|---|---|---|
| A | 直接改 `application-local.yml` 这四行为真值 | 之后要跑假上游故障注入又得改回来，来回切易出错 |
| **B（推荐）** | 新增 `application-local-fake.yml` 装这四行，`local` 里删掉（回落到 `application.yml` 的 `${ENV:默认}`） | 两条命令各跑一边：`--spring.profiles.active=local` 真上游 / `local,local-fake` 假上游 |
| C | 取消 `local` profile 启动 | 会连带丢掉 `springdoc.swagger-ui.enabled`、`logging.level.com.glean: debug`、`DB_PORT:15432` |

### C3 thinking 已关闭并生效（A15 闭环）

`demo/src/main/java/com/glean/ai/LlmConfig.java`：

- `:27` `THINKING_DISABLED = Map.of("thinking", Map.of("type", "disabled"))`
- `:40` 与 `:54` 两个 DeepSeek Bean（流式 + 非流式）都挂 `.customParameters(THINKING_DISABLED)`
- LangChain4j 直接透传该 map，**未改 HTTP 客户端** — 与我 A15 里「若 A 路不通则自写 OkHttp」的分支无关了。

实测证据（`backend-ai-round-001.md` §3-④）：默认 reasoning 首 805ms / 正文首 1425ms / 91 片；关闭后无 `reasoning_content`、正文首 **237ms**（约 6 倍）。

### C4 价目表两处都错，不只是视觉

`application.yml:86-92`：

```yaml
  cost:
    warn-threshold-cny-per-user-day: 5.00
    price:
      deepseek-in: 2.00
      deepseek-out: 8.00
      vision-in: 3.00
      vision-out: 9.00
      embedding: 0.70
```

- `deepseek-in/out` = DeepSeek **官方**价；实际计费走**百炼**（`deepseek-v4.1-flash`）。
- `vision-in/out` = `qwen-vl-max` 的价；实际模型是 `qwen3-vl-plus`。
- 后果：`llm_call_log.cost_cny` 系统性偏离真实账单 → 单日 ¥5 护栏要么提前误报、要么形同虚设。见待办 **A16**。

### C5 Java 默认值仍是旧模型名（不影响运行，影响可读性）

`demo/src/main/java/com/glean/config/GleanProperties.java`：

| 行 | 现值 | 实际生效值（来自 yml） |
|---|---|---|
| `:61` | `model = "deepseek-chat"` | `deepseek-v4.1-flash` |
| `:70` | `visionModel = "qwen-vl-max"` | `qwen3-vl-plus` |
| `:71` | `embeddingModel = "text-embedding-v3"` | `qwen3.7-text-embedding` |
| `:72` | `embeddingDimension = 1024` | 1024 ✅ 一致 |

yml 全覆盖了前三项，所以 A10/A12 的「不改直接 4xx」**已经不再成立**（那两条是为当时还没改 yml 写的）。默认值只在有人删掉 yml 那几行时才暴露 → 见待办 **A17**，优先级低。

### C6 疑点 ③ `max-edge-px` 仍未判定

三张真实试卷图长边只有 **926 / 935 / 1049**，`max-edge-px: 4000` 永不触发缩放；2000/3000/4000 三档输出 jpeg 均 9388 B、`$` 对数均 6、样本逐字相同 → 无法比较。要判定必须来一张长边 ≥3000 的图。见待办 **A19**（等你给图）。

### C7 前端必知两条（原报告 §9-4，我的 m2-kickoff 漏了）

1. **公式定界符**：真 P2 输出的行内公式是 `\(...\)`，不是提示词里要求的 `$...$`。前端必须同时支持 `$...$`、`$$...$$`、`\(...\)`、`\[...\]` 四种。KaTeX/MathJax 默认不认 `\(`——不处理就等于一串裸文本。
2. **耗时预期**：单页视觉拆题实测 **15–24s**；上传后的等待文案按 **20–30s** 设计，禁止写「预计 3–5 秒」。

### C8 五疑点状态更新（替换 m2-kickoff §2）

| # | 疑点 | v1.0 状态 | 现在 |
|---|---|---|---|
| ① | `image_url` + base64 data URI | 必验 | ✅ **通过**（200 / 4045ms / usage 697-157） |
| ② | `response_format: json_object` | 必验 | ✅ **支持且稳定**（3/3 纯 JSON） |
| ③ | `max-edge-px` 2000/3000/4000 | 必验 | ⬜ **无法判定**（见 C6），暂保持 4000 |
| ④ | thinking 能否关闭 | 必验 | ✅ **已关闭并生效**（见 C3） |
| ⑤ | embedding 1024 + 批量上限 | 必验 | ✅ **1024 ✓，上限 20 条/请求**（21 条 → 400 `batch size is invalid, it should not be larger than 20`） |

> 结论：**M2 开工前不再有必须跑的技术验证**，五疑点只剩 ③ 等素材。M2 可以直接从 `V3__sediment.sql` + `EmbeddingService` 起。

---

## 2. 待办归属（已同步进 `docs/agent-todos-002.md` v1.4）

| 编号 | 端 | 内容 | 阻塞谁 |
|---|---|---|---|
| **A16** | 后端 | `application.yml:87-92` 价目表按百炼 `deepseek-v4.1-flash` + `qwen3-vl-plus` 现价重填；复核 `warn-threshold-cny-per-user-day: 5.00` | M2 成本护栏 |
| **A17** | 后端 | `application-local.yml` 四行假上游移到新 `local-fake` profile（C2 方案 B）；`local` 回真值 | 你切真上游的那一刻 |
| **A18** | 后端 | `GleanProperties.java:61/70/71` 三个默认值与 yml 对齐（低优先） | 无人（防误导） |
| **A19** | 你 | 提供一张长边 ≥3000 的真试卷图，用于判定 `max-edge-px` | 疑点 ③ 永久挂着 |
| **B14** | 前端 | `MarkdownView`（及复制纯文本逻辑）支持 `\(...\)` / `\[...\]` 与 `$...$` / `$$...$$` 四定界符 | 真上游接管后公式全变裸文本 |
| **B15** | 前端 | 上传/拆题等待文案按 20–30s 设计 | 用户体验 |

---

## 3. 一句话交接

> M2 开工前**只需配一个 `BAILIAN_API_KEY`**，并把 `application-local.yml` 里的假上游搬到 `local-fake` profile（A17）；三个模型名、thinking 关闭、JSON 模式、embedding 维度与批量上限**都已在代码里落地并实测**，m2-kickoff v1.0 的 §1.2/§2 可以按本文件作废重读。

---

## 3.5 用户三项裁决（2026-11-21，追记）

> 本节记录用户对 §2 中三条「需用户决定」项的答复与据此产生的后果。**不改写上文**，上文保留为「当时的判断」。

### 3.5.1 提示词优化 → 冻结到 M2 之后

- 用户选择：**冻结到 M2 之后，有真实数据再改**。
- 后果：`docs/backend-guide.md` §9.1–§9.4 四段提示词（含 P1 的「多列自上而下」「`__` 不与下题号合并」等待优化项）**在 M2 内不得修改**；任何针对提示词的改进，必须等 M2 跑出真实沉淀数据后另行提议。
- 原因：提示词输出格式是契约级（P1 的 JSON 键直接映射接口字段、P4 的键直接映射 `sediment` 表），在没有真实使用数据前调参属于凭猜测改契约。

### 3.5.2 A19（`max-edge-px` 判定用大图）→ 关闭

- 用户原话：「实际上很难找到 4000 的图，4000 的图大概率会触发题目超限。这里先跳过吧。」
- 裁定：**A19 关闭**，`max-edge-px` 从「待验证档位」降级为**成本护栏**，理由链如下：
  1. 长边 4000 的试卷图必然是整页十几题 → 先撞「10 题上限」，判定缩放档位的实验永远拿不到干净样本；
  2. `max-edge-px` 的真实作用只是挡超巨图省 token，不是质量旋钮：手机主摄长边 4032 只缩到 4000，**0.8% 缩放几乎无损**；
  3. 疑点 ③ 因此**永久标记为「不需判定」**，不再挂在 M2 出口条件上。
- 落点：`docs/agent-todos-002.md` v1.5 C 段口径 13。

### 3.5.3 切真上游时机 → 立即；价目表校准 → 延后

- 用户原话：「这里早切换吧，另外价格表不急着校准，目前是免费额度过度，等免费额度用完（每个模型 1M）再来校准。」
- 裁定：
  - **A17 立即做**（假上游四行搬到 `local-fake` profile），`local` 回真值 → 真上游从现在起就是默认路径；
  - **A16 延后**到免费额度用尽（百炼每模型 1M token）后再按现价重填价目表；
  - ⚠️ **额度期内必须先把 `cost.warn-threshold-cny-per-user-day: 5.00` 放大或关闭**：旧价目表 + 真实调用会让 `llm_call_log.cost_cny` 系统性偏离，成本告警会天天误报，久了就被无视（见 `agent-todos-002.md` C 段口径 14）。
- 由此产生的 M2 前唯一阻塞项：**配一个可用的 `BAILIAN_API_KEY`**（`DEEPSEEK_API_KEY` 可空，有回落链）。

### 3.5.4 契约侧连带修订（v1.6）

`docs/backend-ai-round-001.md` §6-C 暴露「模型会谎报超限」，据此在 `docs/api-spec.md` §7.2.1 新增**采信前置条件**：模型自报「已识别 {N} 题，超过 10 题上限…」**只有在本响应确实返回 10 条时才采信**并置 `needs_review`；返回不足 10 条一律忽略自报，按 `status="parsed"` + `detectNote=null` 处理。该规则对 `POST /api/pages` 与 `reparse` 两条路径同样生效。

---

## 4. 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-11-21 | 首版：C1–C8（模型名与端点、切真上游开关位置、thinking 闭环、价目表、Java 默认值、max-edge-px、前端两条、五疑点状态表）+ 待办 A16–A19 / B14–B15 归属 |
| v1.1 | 2026-11-21 | 追加 §3.5 用户三项裁决：提示词冻结到 M2 之后；**A19 关闭**（4000 级图必先撞 10 题上限，`max-edge-px` 降级为成本护栏，疑点 ③ 永久标为不需判定）；**A17 立即做 + A16 延后**到免费额度用尽，额度期内须先放大/关闭成本告警。同步记录契约 v1.6「采信前置条件」。§0–§3 未改 |
