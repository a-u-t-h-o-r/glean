# 真上游联调实验报告 002（更正 001 的 R1，并补 LangChain4j 实测）

- 日期：2026-11-21
- 针对文档：`docs/backend-ai-probe-001.md` 的 **§2 R1（高）DeepSeek 端点拒绝字符串 content** —— **该结论作废**
- 追加原因：R1 不是上游限制，是我探针 `M2Probe.chatBody()` 的构造 bug；已用两组独立实验证伪

## 1. R1 作废，根因在我自己的探针

**根因**：`M2Probe.chatBody(model, content, ...)` 里 `content` 参数用于「视觉分块的 content 数组」，但 ④ 的 `runStream()` 误把**整个 messages 列表**传了进去，于是报文被包成

```json
{"messages":[{"role":"user","content":[{"role":"user","content":"…"}]}]}
```

`content` 成了对象数组，上游自然按「分块数组」去解析并要求每个元素带 `type` → 422 `messages[0]: missing field `type``。**报文形状写错，与上游无关。**

### 证据 A：7 种手写报文全部 200（`demo/.tmp/exp/DsProbe.java`）

| # | 报文形态 | 结果 |
| --- | --- | --- |
| 1 | 极简 `content:"hi"`，stream=false | 200 |
| 2 | 极简，stream=true | 200 |
| 3 | 正文含 `\n` 换行 | 200 |
| 4 | 正文含 `$` 与反斜杠 LaTeX | 200 |
| 5 | 复刻首轮「失败」正文（中文冒号 + LaTeX） | **200** |
| 6 | 键顺序不同（stream 在前） | 200 |
| 7 | `content:[{"type":"text","text":"hi"}]` 分块数组 | 200 |

→ 纯字符串 content **完全可用**，分块数组也可用，上游两种都收。

### 证据 B：LangChain4j 1.23 直接打真 DeepSeek 三项全通（`demo/.tmp/exp/LcProbe.java`）

用项目真实依赖（`mvnw dependency:build-classpath` 生成的 `demo/.tmp/cp.txt`）编译运行：

| 用例 | 调用方式 | 结果 |
| --- | --- | --- |
| A | `OpenAiChatModel` + `UserMessage.from(纯文本)`，不传 thinking | **200 / 1499 ms**，`inputTokenCount=39 outputTokenCount=112`，其中 `reasoningTokens=64`（证明默认开思考） |
| B | 同上 + `customParameters({"thinking":{"type":"disabled"}})` | **200 / 646 ms**，输出无推理痕迹 |
| C | `OpenAiStreamingChatModel`（**M1 solve 同款调用**）+ thinking disabled | **200 / 首字 313 ms / 总 641 ms / 57 字**，usage 正常回填 |

结论：**M1 的 `SolveOrchestrator` 调用形态在真上游下可直接工作**，无需改成手写 HTTP；`thinking` 开关通过 LangChain4j 的 `customParameters` 即可下发，不必绕开框架。

## 2. 与 001 一致的结论（不变）

- ① 百炼兼容模式收 `image_url` + base64 data URI：**通过**（200 / 4045 ms / 直接返回 JSON）
- ② `response_format:{"type":"json_object"}`：**支持**，3/3 纯 JSON
- ④ thinking 开关：默认会吐 `reasoning_content`（首字 1425 ms）；`thinking:{type:"disabled"}` 后 `reasoning_content` 消失、首字 **237 ms**（`M2Probe` 直连测得的 313 ms 首字与 LangChain4j 一致，两套装置互相印证）
- ⑤ embedding：`dimensions=1024` 实测 **1024 维**；批量 **20 条/请求**上限（21 条 → 400 `batch size is invalid, it should not be larger than 20`）

## 3. 仍然阻塞的一项

- ③ `max-edge-px`（2000 / 3000 / 4000）无法判定：`demo/scripts/fixtures/img.png` 实测 **803 × 108**，三档都不触发缩放（输出 jpeg 均 9388 B、样本逐字相同）。
- 需要条件：一张**真实试卷截图、长边 ≥ 3000**，放进 `demo/scripts/fixtures/`，然后跑
  `java -Dstdout.encoding=UTF-8 -Dimg=demo/scripts/fixtures/<新图> demo/.tmp/exp/M2Probe.java resolution`
- 该图同时能用于验证「一页多题 + 公式 + 阅读顺序」的真实拆题质量（目前只验证了报文可用性）。

## 4. 对配置的最终结论（覆盖 001 §3 的第 4 条）

1. `glean.ai.deepseek.model` = `deepseek-flash`
2. `glean.ai.bailian.vision-model` = `qwen3-vl-plus`；`embedding-model` = `qwen3.7-text-embedding`；`embedding-dimension` = 1024
3. 视觉请求可开 `response_format=json_object`（剥围栏 + 重试 1 次仍保留兜底）
4. DeepSeek 请求通过 `customParameters` 下发 `thinking:{type:"disabled"}`；**不需要**改 HTTP 客户端
5. embedding 按 **20 条/批**切片
6. `max-edge-px` 等 ③ 重跑后再定（当前生产值 4000 不动）
