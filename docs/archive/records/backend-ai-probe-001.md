# 真上游联调实验报告 001（M2 开工前 5 个疑点）

- 日期：2026-11-21
- 执行者：后端（Glean M1/M2）
- 上游：`https://api.deepseek.com/v1`、`https://dashscope.aliyuncs.com/compatible-mode/v1`（**真 Key**，非假上游）
- 装置：`demo/.tmp/exp/M2Probe.java`（JDK21 单文件直跑，零依赖，scratch，不进生产代码）
- 原始日志：`demo/.tmp/exp/probe-all.log`（UTF-16 原样）→ `probe-all.txt`（转 UTF-8）
- 复跑命令：
  `java -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 demo/.tmp/exp/M2Probe.java <models|vision|jsonfmt|resolution|thinking|embedding|all>`

## 0. 模型清单（以 `GET /models` 实际返回为准）

| 用途 | 配置里要写的名字 | 是否在清单中 | 备注 |
| --- | --- | --- | --- |
| 求解（DeepSeek） | `deepseek-flash` | ✅ | 该账号 `/models` 只返回 `deepseek-flash`、`deepseek-v4-pro` 两个；`deepseek-chat` 不在清单里 |
| 识图（百炼） | `qwen3-vl-plus` | ✅ | 清单里另有 `qwen3.5-ocr`（纯 OCR，不做拆题） |
| 向量（百炼） | `qwen3.7-text-embedding` | ✅ | 另有 `qwen3.7-text-embedding-flash`（同维度的轻量版，待比价） |
| embedding 维度 | `dimensions=1024` | ✅ 实测 | 见 ⑤ |

## 1. 五个疑点的结论

### ① 百炼兼容模式能否直接收 `image_url` + base64 data URI → **通过**

- `POST /chat/completions`（`qwen3-vl-plus`，`content` 为 `[{type:text},{type:image_url,image_url:{url:"data:image/jpeg;base64,..."}}]`）→ **200 / 4045 ms**
- 返回内容直接是 JSON 对象（`{"subject":"MATH","detectNote":null,"questions":[...]}`），无围栏、无寒暄
- usage：`{"prompt_tokens":697,"completion_tokens":157,"total_tokens":854}`
- 含义：不需要把图片传到公网换 URL，也不需要改用 DashScope 原生报文格式；M1 的 `ImageContent.from(base64,"image/jpeg")` 路径可原样用于真上游。

### ② `response_format:{"type":"json_object"}` 是否支持且稳定 → **支持，3/3 纯 JSON**

- 3 次调用全部 200，耗时 3526 / 3821 / 3620 ms，三次输出均为纯 JSON（首字符 `{`、末字符 `}`、不含 ``` 围栏）
- 含义：`SplitOrchestrator` 的「剥围栏 + 失败重试 1 次」保留为兜底，但可以先把 `response_format` 打开提高一次成功率；重试逻辑不要因此删掉。

### ③ `max-edge-px` 取 2000 / 3000 / 4000 的公式包裹率 → **本次无法判定（测试图不合格）**

- 现有测试图 `demo/scripts/fixtures/img.png` 实测 **803 × 108**（长边 803），三档阈值都**没有触发缩放**：三次 jpeg 输出均为 9388 B，`$` 对数均为 6，裸 LaTeX 均为 0，样本逐字相同
- 结论：这三个数字只证明「同图同结果」，不能用来选阈值。**需要一张长边 ≥ 3000 的真实试卷截图**重跑 `resolution` 子命令。
- 现有 803×108 的图也不是试卷截图（像横条 banner），因此 ①② 的**结构**结论成立，但「拆多题、带公式的整页识别质量」尚未验证。

### ④ DeepSeek thinking 能否关掉 → **能，且首字延迟从 1425 ms 降到 237 ms**

| 配置 | 首个 reasoning_content | 首个 content | reasoning 分片数 | 正文长度 | 总耗时 |
| --- | --- | --- | --- | --- | --- |
| 不传 `thinking`（默认开启） | 805 ms | 1425 ms | 91 | 511 | 2294 ms |
| `thinking:{"type":"disabled"}` | **无** | **237 ms** | **0** | 889 | 2247 ms |

- 含义：M2 的解题/追问链路应显式传 `thinking:{type:"disabled"}`（A15），否则每个 SSE 首字节都要多等约 1.2 s，且 `reasoning_content` 会混进流。

### ⑤ embedding 真实维度与批量上限 → **维度 1024 通过；批量上限 20 确认**

- 单条 + `dimensions:1024` → 200 / 239 ms / **实际维度 1024**（可写入 `vector(1024)`）
- 批量 21 条 → **400** `InternalError.Algo.InvalidParameter: Value error, batch size is invalid, it should not be larger than 20.: input.contents`
- 批量 20 条 → 200 / 返回 20 条
- 含义：`EmbeddingService` 必须按 **20 条/批** 切片；写入前断言维度 == 1024。

## 2. 实验额外暴露的两个风险（不在原 5 问里，但会咬人）

### R1（高）DeepSeek 端点拒绝「字符串 content」，要求分块数组

- 首轮 ④ 用 `{"role":"user","content":"<纯文本>"}` → **422**
  `Failed to deserialize the JSON body into the target type: messages[0]: missing field `type` at line 1 column 162`
- 改成 `content:[{"type":"text","text":"..."}]` → 200
- 影响：LangChain4j 1.23 的 `OpenAiChatModel`/`OpenAiStreamingChatModel` 默认把纯文本用户消息序列化成字符串 content。若真上游坚持该格式，**M1 的 solve 链路在真上游下会 422**（M1 一直用假上游，未暴露）。
- 待办：M2 接真上游前先做一次最小验证（真 Key + 现有 `SolveOrchestrator`），失败则改发分块 content（`UserMessage` 里放 `TextContent`）。

### R2（中）测试图不是试卷

- 见 ③。需要一张真实试卷截图（长边 ≥ 3000）才能验证「一页多题、公式、阅读顺序」这类真正的拆题质量，也才能定 `max-edge-px`。

## 3. 对配置/代码的直接结论

1. `glean.ai.deepseek.model` → `deepseek-flash`（改配置值，不改结构）。
2. `glean.ai.bailian.vision-model` → `qwen3-vl-plus`；`embedding-model` → `qwen3.7-text-embedding`；`embedding-dimension` 保持 1024（已实测）。
3. 视觉请求：`response_format=json_object` 可开；`max-edge-px` **暂不定**（等 ③ 重跑）。
4. DeepSeek 请求：显式 `thinking:{type:"disabled"}`；先解决 R1 的 content 格式。
5. embedding 批大小硬上限 20。
6. 视觉价目（A11）需按 `qwen3-vl-plus` 实际价格重填 `glean.cost.price.*`，本报告不含价目结论。

## 4. 未完成

- ③ 分辨率实验（缺合格截图）
- R1 的真上游最小验证（需在 M2 改代码前跑一次）
- 真实拆题质量评估（缺试卷截图）
