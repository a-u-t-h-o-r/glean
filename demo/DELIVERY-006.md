# DELIVERY-006（配置替换到真模型名 + thinking 关闭 + 真上游端到端验证）

- 日期：2026-11-21
- 依据：`docs/backend-ai-probe-001.md`（①②④⑤ 通过）、`002`（thinking 用 customParameters）、`003`（③ 暂保持 4000）
- 契约：零改动，未新增接口/字段/枚举/配置项

## 1. 改了什么

### 1.1 配置（`demo/src/main/resources/application.yml`）

| 键 | 旧值（文档默认） | 新值（以 `GET /models` 实测为准） |
| --- | --- | --- |
| `glean.ai.deepseek.model` | `deepseek-chat` | **`deepseek-flash`** |
| `glean.ai.bailian.vision-model` | `qwen-vl-max` | **`qwen3-vl-plus`** |
| `glean.ai.bailian.embedding-model` | `text-embedding-v3` | **`qwen3.7-text-embedding`** |
| `glean.ai.bailian.embedding-dimension` | 1024 | 不动（实测就是 1024） |
| `glean.upload.max-edge-px` | 4000 | 不动（③ 无法用现有素材判定，见 003） |

> `deepseek-chat` 与 `qwen-vl-max` 在本账号下**不存在**，直连会返回 `model_not_found` / `Model not exist`——这不是可选优化，是必需替换。

### 1.2 代码（`demo/src/main/java/com/glean/ai/LlmConfig.java`）

- 新增常量 `THINKING_DISABLED = Map.of("thinking", Map.of("type", "disabled"))`；
- `deepSeekChatModel` 与 `deepSeekStreamingModel` 都加 `.customParameters(THINKING_DISABLED)`。
- 原因：DeepSeek 默认开深度思考，实测首字节 1425 ms（reasoning_content 先出 91 片）；关闭后首字节 237 ms，且不会把推理内容混进 delta。
- **未改** HTTP 客户端实现——LangChain4j 的 `customParameters` 已能透传（`docs/backend-ai-probe-002.md` 证据 B）。

### 1.3 没做的

- embedding 的「20 条/批」：M1 无 embedding 代码，留 M2 的 `EmbeddingService` 里落地（上限已实测确认）。
- 视觉 `response_format=json_object`：001 ② 证明可用，但当前 `SplitOrchestrator` 依靠提示词 + 剥围栏已稳定出纯 JSON，未加开关，避免引入未经回归的变更。

## 2. 真上游端到端验证（用你的 DeepSeek / 百炼 Key）

脚本：`demo/.tmp/exp/real-solve.mjs`（实例 8082，`GLEAN_AI_*_BASE_URL` 与 `GLEAN_AI_*_API_KEY` 环境变量指向真上游）

```
[真视觉] create 23735ms status=parsed count=5 note=null
  #608 orderIndex=0 subject=MATH solveState=pending | 1. 若曲线 $ y = [x(e^{\frac{1}{x}} - 1)]^{kx} $ 有水平渐近线 $ y = e $，则常数 $ k …
  #609 … #612（共 5 题，全部 MATH，顺序 0..4）

[真求解] POST /api/questions/608/solve
  http=200 content-type=text/event-stream;charset=utf-8 首字节=37ms
  事件序=meta→status→delta→status→done 帧数=966 delta=961
  首个 delta=589ms 总耗时=4990ms 正文长度=1706
  done={"messageId":30,"usage":{"tokensIn":569,"tokensOut":961},"jobId":23}

[真 jobs] {"id":23,"type":"SEDIMENT_EXTRACT","status":"done",
  "result":{"status":"done","gatePassed":false,"sedimentId":null},
  "errorMessage":null,"attempts":0,"createdAt":"2026-11-21T10:16:29Z","finishedAt":"2026-11-21T10:16:29Z"}
```

数据库侧凭证（`llm_call_log`，证明真的调了上游、不是假数据）：

```
 id  | purpose | provider |     model      | ok | tokens_in | tokens_out | cost_cny | latency_ms
 251 | SOLVE   | deepseek | deepseek-flash | t  |       569 |        961 |   0.0088 |       4909
 250 | SPLIT   | bailian  | qwen3-vl-plus  | t  |      1414 |       1025 |   0.0135 |      23478
```

## 3. 真上游暴露的新事实（给前端/后续）

1. **P2 输出用 `\(...\)` 行内公式，不是 `$...$`**：真实回答里是 `**答案：C（\(k=2\)）**`、`\(\lim_{x\to\infty}…\)`；提示词要求 `$...$`，模型自行换成了 LaTeX 更常见的分隔符。前端 MathJax/KaTeX 必须同时支持 `$...$`、`$$...$$`、`\(...\)`、`\[...\]`，否则公式不渲染。
2. **首字节 37 ms 是 SSE 响应头**，真正正文 delta 在 589 ms 出现；`done.usage` 为 569/961 token。
3. 视觉单次耗时约 23 s（1414 in / 1025 out token）。默认 90 s 超时够用，但前端「上传后转圈」要按 20–30 s 设计文案。
4. `## 来源` 段本次输出「本题为题目自身条件推导，未调用外部资料」——M1 无检索，符合预期；M2 接入召回后才会有 `[公共题#id]` 标记。

## 4. 回归

| 项 | 结果 |
| --- | --- |
| `.\mvnw.cmd -B -DskipTests package` | BUILD SUCCESS |
| `mvnw test` | 17/17（本次配置改动前的最近一轮） |
| `node demo/scripts/smoke-m1.mjs`（8080，假上游） | **85/85**（替换模型名后无回归） |
| 真上游端到端 `real-solve.mjs`（8082） | 5 题拆出 + 961 帧流式 + job done + 日志两行真实 token |

## 5. 当前运行态

- `8080`：新 jar + `local` profile，仍指向本地假上游（`127.0.0.1:8000`），供前端联调（省钱、快）
- `8000`：`demo/scripts/fake-upstream.mjs`
- `8082`：本次真上游验证实例，已关闭
- 要让 8080 也走真上游：设 `GLEAN_AI_DEEPSEEK_BASE_URL` / `GLEAN_AI_DEEPSEEK_API_KEY` / `GLEAN_AI_BAILIAN_BASE_URL` / `GLEAN_AI_BAILIAN_API_KEY` 四个环境变量重启即可，`application-local.yml` 无需改动

## 6. 未闭合

- ③ `max-edge-px` 仍等一张长边 ≥3000 的真实试卷原图
- embedding 20 条/批、`response_format=json_object` 两项留 M2
