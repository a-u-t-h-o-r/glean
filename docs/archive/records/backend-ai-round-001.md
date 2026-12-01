# 真上游联调合并报告（本轮 M2 开工前实验 + M1 补丁 + 配置落地）

- 日期：2026-11-21
- 合并来源：`docs/backend-ai-probe-001～004.md`、`demo/DELIVERY-005～007.md`（7 份），重复内容已去重，**每条结论的演变过程保留在「变更历史」里**
- 契约：全程零改动（未新增/修改任何接口、字段、枚举、错误码）

## 1. 变更历史（按时间顺序，含被推翻的结论）

| # | 时点 | 做了什么 | 当时的结论 | 后来怎样 |
| --- | --- | --- | --- | --- |
| 1 | 第一轮实验 | `M2Probe.java` 跑 models/①②③④⑤ | ①②④⑤ 通过；③ 因测试图 803×108 无法判定；**R1「DeepSeek 拒绝字符串 content」记为高风险** | R1 **作废**（见 #2） |
| 2 | 复查 R1 | `DsProbe.java` 7 种手写报文 + `LcProbe.java` 用项目依赖打真 DeepSeek | 7/7 报文 200、LangChain4j 三用例全通 → **R1 是我探针的 bug**：`chatBody()` 把整个 messages 列表塞进了视觉分块的 `content` | 保留为教训 |
| 3 | 用户放入真实截图 | 新增 `real` 子命令逐图拆题 | 数学两页优秀（公式 100% 包裹）；计网页「并题」被记为**模型缺陷** | 归因**被更正**（见 #4） |
| 4 | 用户说明源图 | 重新核对 | 计网页源图本身填空 5/6/7 排在同一段，模型是照实切；**真问题是后端**：模型自报 `detectNote` 被丢弃、`GLEAN-2005` 分支在真实模型下不可达 | 引出 #5 补丁 |
| 5 | M1 补丁 | `PageService.planFromSplit` 采信模型 `detectNote`；`applyQuestionCount` 改 `LambdaUpdateWrapper` | 补题后 `parsed` 会残留旧告警（MyBatis-Plus `updateById` 跳过 null） | 已修 |
| 6 | 配置替换 | 三个模型名换成实测存在的 id + DeepSeek 关思考 | 真上游端到端跑通（5 题拆出、961 帧流式、usage 569/961） | — |
| 7 | DeepSeek 改走百炼 | `base-url`/`api-key`/`model` 三键调整 | 百炼 Key 调 `deepseek-v4.1-flash` 正常 | 发现模型会**谎报超限**，补 #8 |
| 8 | 误报修复 | 采信规则加前置条件 `questions.size() >= max` | 6 题页被谎报超限 → 忽略；15 题页仍需 `needs_review` | 当前代码状态 |

## 2. 环境与装置

- 装置（scratch，不进生产代码）：`demo/.tmp/exp/M2Probe.java`（单文件直跑）、`DsProbe.java`、`LcProbe.java`、`real-solve.mjs`、`ds-on-bailian.mjs`、`regress-004.mjs`
- 复跑：`java -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 demo/.tmp/exp/M2Probe.java <models|vision|jsonfmt|resolution|thinking|embedding|real|all>`
- Key 注入：用户级环境变量 → 进程环境，不落盘不打印。注意本机注册表里 DeepSeek 的变量名实际是 **`DEEPSEEK_API_KRY`**（拼错），正确的应为 `DEEPSEEK_API_KEY`
- PowerShell 5.1 坑：不支持三元 `?:`；`*>` 重定向写 UTF-16，读回要用 `[Text.Encoding]::Unicode`

## 3. 五个疑点结论

| # | 疑点 | 结论 | 证据 |
| --- | --- | --- | --- |
| ① | 百炼兼容模式能否直收 `image_url` + base64 data URI | **通过** | 200 / 4045 ms，返回纯 JSON，usage 697/157 |
| ② | `response_format:{"type":"json_object"}` | **支持且稳定** | 3/3 全 200、3/3 纯 JSON（3526/3821/3620 ms） |
| ③ | `max-edge-px` 2000/3000/4000 比公式包裹率 | **无法判定 → 保持 4000** | 三张真实图长边仅 926/935/1049，任何档都不触发缩放；三档输出 jpeg 均 9388 B、`$` 对数均 6、样本逐字相同 |
| ④ | thinking 能否关 | **能，首字快约 6 倍** | 默认 reasoning 首 805 ms / 正文首 1425 ms / 91 片；`thinking:{type:"disabled"}` → 无 reasoning、正文首 237 ms |
| ⑤ | embedding 真实维度 | **1024 ✓，批量上限 20** | 单条 239 ms 实测 1024；21 条 → 400 `batch size is invalid, it should not be larger than 20`；20 条 → 200 |

## 4. 模型与参数选型

### 4.1 可用模型（以 `GET /models` 实测为准）

| 用途 | 选定 | 说明 |
| --- | --- | --- |
| 拆题识图 | `qwen3-vl-plus` | 百炼清单存在；`qwen-vl-max`（文档默认）在本账号**不存在**，直连 `Model not exist` |
| 求解 | `deepseek-v4.1-flash` | 见 4.2；DeepSeek 官方端点侧的 `deepseek-flash` 也可用，但当前按用户要求改走百炼 Key |
| 向量 | `qwen3.7-text-embedding` | 另有 `-flash` 轻量版待比价；`text-embedding-v3`（文档默认）不存在 |

### 4.2 百炼 Key 调 deepseek 的选型实测（3 模型 × 3 参数形态，全部 200）

| 模型 | 不传参数 | `thinking:{type:"disabled"}` |
| --- | --- | --- |
| **`deepseek-v4.1-flash`（选它）** | reasoning 首 512 ms（32 片）/ 正文 955 ms | 无 reasoning / 正文 **527 ms** |
| `deepseek-v4-flash-0731` | 921 ms / 1342 ms | 1108 ms |
| `deepseek-v4.1-flash-1017` | 451 ms / 936 ms | 528 ms |

`enable_thinking:false` 同样有效，但保留 `thinking` 形态（两家端点都认）。

## 5. 拆题质量实测（真 `qwen3-vl-plus`）

| 图 | 尺寸 | 学科 | 题数 | 公式覆盖 | 耗时 | 评价 |
| --- | --- | --- | --- | --- | --- | --- |
| `img_1.png` 数学选择题 | 1049×762 | MATH ✅ | 5 | 100%（裸 LaTeX 0） | ~15–24 s | 优秀 |
| `img_2.png` 数学填空题 | 935×415 | MATH ✅ | 6 | 100% | ~20 s | 优秀；`________.` 占位符保留 |
| `img_3.png` 计网（5 选择 + 10 填空 = 15 题） | 926×764 | NETWORK ✅ | 返回 10（截断） | 0%（网络题无公式，正常） | ~24 s | **源图排版问题**：填空 5/6/7 挤在一段，模型照实切，出现并题——不是模型缺陷 |

LaTeX 质量抽查（逐字）：`\begin{cases}` 分段函数、`\dfrac`、`\boldsymbol{\alpha}` 秩表达式、`f^{(100)}(x)` 均正确。

## 6. M1 补丁（三处，均在 `demo/src/main/java/com/glean/service/PageService.java`）

### 6.1 缺陷 A：`GLEAN-2005` 分支在真实模型下不可达

P1 提示词要求「超 10 题只输出前 10 题」，模型照做后 `size()` 恒 ≤ 10，而原代码只在 `size() > max` 时才走 `needs_review`，模型自报的 `detectNote` 被丢弃 → 15 题页面静默变成「干净 10 题 parsed」。假上游按 `__toomany` 返回 12 条，正好走进旧分支，所以 M1 验收一直是绿的。

修法：新增 `NOTE_TOO_MANY_CAPTURE = ^已识别 (\d+) 题，超过 10 题上限，请框选前 10 题$`，在 1..max 分支里读模型自报——`N > 10` 原文保留 + `needs_review`；`N ≤ 10` 回落 §7.2.1 兜底句 `已识别 10 题以上，超过 10 题上限，请框选前 10 题`。

### 6.2 缺陷 B：页面转 `parsed` 后 `detect_note` 残留

MyBatis-Plus 的 `updateById` 跳过 null 字段，`setDetectNote(null)` 不落库 → 补题后 `status=parsed` 但旧告警一直挂着。修法：改用 `LambdaUpdateWrapper` 显式 `.set(...)`（null 也写），一次更新落 `question_count`/`status`/`detect_note`。

### 6.3 缺陷 C：模型会**谎报**超限（实测同一张 6 题图也自称「已识别 10 题以上」）

采信规则再加前置条件：**只有本次确实拿到 `max` 条（说明被截断过）才信模型自报**；不足 10 条说明没截断，自称超限一律忽略。

```java
if (modelNote != null && all.size() >= max) { ...采信... }
return new SplitPlan("parsed", null, all);
```

## 7. 当前配置（`demo/src/main/resources/application.yml`）

```yaml
glean:
  ai:
    deepseek:
      base-url: ${DEEPSEEK_BASE_URL:https://dashscope.aliyuncs.com/compatible-mode/v1}
      api-key:  ${DEEPSEEK_API_KEY:${BAILIAN_API_KEY:}}    # 未设 DEEPSEEK_API_KEY 时回落百炼 Key
      model:    deepseek-v4.1-flash
    bailian:
      vision-model:    qwen3-vl-plus
      embedding-model: qwen3.7-text-embedding
      embedding-dimension: 1024
  upload:
    max-edge-px: 4000     # ③ 无法判定，维持文档值
```

`LlmConfig.java` 增加 `THINKING_DISABLED = Map.of("thinking", Map.of("type","disabled"))`，两个 DeepSeek Bean 都挂 `customParameters`（LangChain4j 直接透传，未改 HTTP 客户端）。

切回自有 DeepSeek Key：把 `DEEPSEEK_BASE_URL=https://api.deepseek.com/v1`、`DEEPSEEK_API_KEY=<key>`、`glean.ai.deepseek.model=deepseek-flash` 改回即可，无代码改动。

## 8. 验证记录

### 8.1 真上游端到端（8082/8083 实例）

| 项 | 结果 |
| --- | --- |
| 拆题（`img_1.png`） | 23.7 s，5 题，`status=parsed`、`detectNote=null`，全部 MATH、orderIndex 0..4 |
| 求解（真 deepseek） | SSE 200，`meta→status→delta→status→done`，961 帧 delta，正文 1706 字，`done.usage={tokensIn:569,tokensOut:961}`，`job=23 done` |
| 换百炼 Key 后求解 | 275–319 帧，`usage={tokensIn:550,tokensOut:894}` |
| `llm_call_log` 落库 | `SOLVE/deepseek/deepseek-flash 569/961 cost 0.0088 4909ms`；`SPLIT/bailian/qwen3-vl-plus 1414/1025 cost 0.0135 23478ms` |
| 误报回归 | `img_2.png`（6 题）→ `parsed`/`note=null`；`img_3.png`（15 题）→ `needs_review`/`note="已识别 15 题，超过 10 题上限，请框选前 10 题"`/`count=10` |
| 补题回归 | 页级 crop → 201 `MANUAL_CROP`、`orderIndex=10`；再取页 `parsed`、`count=11`、`note=null` |

### 8.2 全量回归

| 项 | 结果 |
| --- | --- |
| `.\mvnw.cmd -B -DskipTests package` | BUILD SUCCESS |
| `mvnw test` | 17/17 |
| `node demo/scripts/smoke-m1.mjs` | **85/85** |
| `node demo/scripts/smoke-m1-edge.mjs` | **27/27** |

### 8.3 运维注意

- 重新打包前必须先停掉占用 `target/glean.jar` 的实例，否则 `spring-boot:repackage` 报 `Unable to rename 'glean.jar' to 'glean.jar.original'`
- 当前运行态：`8080` = 新 jar + `local` profile → 本地假上游 `127.0.0.1:8000`（供前端联调）；`8000` = `demo/scripts/fake-upstream.mjs`

## 9. 未闭合 / 待办

1. **③ `max-edge-px`**：等一张长边 ≥3000 的真实试卷原图补跑（现有素材 926–1049 全不触发阈值）。
2. **价目表**：`glean.cost.price.deepseek-in/out` 仍是 `2.00/8.00`（DeepSeek 官方价），现在实际走百炼计费 → `llm_call_log.cost_cny` 会与账单偏离，需按 `deepseek-v4.1-flash` 单价重填。
3. **embedding 20 条/批**：M1 无 embedding 代码，留 M2 `EmbeddingService` 落地。
4. **前端需知**：真 P2 输出行内公式用的是 `\(...\)`（不是提示词要求的 `$...$`），MathJax/KaTeX 必须同时支持 `$...$`、`$$...$$`、`\(...\)`、`\[...\]`；视觉单次约 20–24 s，上传后转圈文案按 20–30 s 设计。
5. **提示词可优化项（未动）**：多列/填空密排版式提示（先列内自上而下、`__` 不与下一题题号合并）。提示词属冻结内容，改需用户点头。
6. **假上游定位**：M2 起降级为故障注入工具（`__empty`/`__toomany`/`__badjson`/`__fail500`/`__hang`）。
