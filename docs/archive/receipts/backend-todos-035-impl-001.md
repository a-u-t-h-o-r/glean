# 后端交付：todos-035（A131 / A132 / A133 / A134）

> 日期：2026-11-29｜契约基线：api-spec v1.37｜后端范围：A131、A132、A133、A134（B98 属前端）
> 结论：四条全部落地并逐条自证；回归 `mvnw -B test` 82/0/0/12（`GLEAN_DB_TESTS` 未开）、`smoke-m1` 85/85、`smoke-m1-edge` 27/27。

## 1. 结论先行

| 项 | 结论 | 一句话证据 |
|---|---|---|
| A131 CHAT 不得发 `need_clarify` | 完成 | CHAT 会话事件序 `meta,status,status,delta×15,status,done`；同一替身开 `FAKE_CLARIFY=1` 时 FOLLOWUP 变 `…need_clarify,done`（对照组），CHAT 仍 15 delta |
| A132 `splitBbox` clamp 到 0~1 | 完成 | 单测 `(0.03,1.08,0.92,0.22)` → `y=1.0,h=0.0` 且 `bboxChanged=true`；落库前 clamp 并打 WARN |
| A133 空 `content` + 非空 `pageId` 受理 | 完成 | 空 content + `pageId:713` → 200 SSE（首帧 meta、含 done）；两者都空 → 400 `GLEAN-9001` + `details.fields.content` |
| A134 `QuestionSummary.shortAnswer` | 完成 | `/api/questions?pageId=713` 两条 item 均带 `shortAnswer` 键；done 的 2272 = `极限值为 \$`，与库内逐字一致 |

## 2. 改动文件

| 文件 | 改动 |
|---|---|
| `demo/src/main/resources/prompts/chat.md` | 新增：无题面通用对话提示词（不反问、不编造题号、给最小可用回答） |
| `demo/src/main/java/com/glean/ai/PromptRepository.java` | 新增 `chatPrompt` 字段 + `load("prompts/chat.md")` + `chatPrompt()` |
| `demo/src/main/java/com/glean/ai/FollowupOrchestrator.java` | 8 参 `stream(...)` 保留并委托新 9 参 `stream(..., chatMode, sink)`；`buildPrompt(..., chatMode)` 走 `chat.md`；clarify 解析前置 `!chatMode` |
| `demo/src/main/java/com/glean/service/FollowupService.java` | 校验改为「content 空且 pageId 空 → 9001」；`MAX_CONTENT_CHARS=4000`；`promptContentFor` 生成占位原话；`chatMode = session.getQuestionId()==null` |
| `demo/src/main/java/com/glean/domain/dto/QuestionSummary.java` | 末尾新增 `shortAnswer` |
| `demo/src/main/java/com/glean/service/PageService.java` | `listQuestions`/`toPageResponse` 传 `shortAnswer`；`bboxJson(plan,pageId,orderIndex)` 落库前 clamp + 越界 WARN |
| `demo/src/main/java/com/glean/common/util/SplitQuality.java` | 新增 `clampBbox` / `bboxChanged` / 私有 `clamp01` |
| `demo/src/test/java/com/glean/m2/SplitQualityTest.java` | 新增 3 例 clamp 用例 |
| `demo/scripts/fake-upstream.mjs` | 新增 `FAKE_CLARIFY=1`（带题面的追问提示词回 `CLARIFY_JSON`） |

## 3. 判据逐条与输出

### A131（CHAT 不得发 need_clarify）
- CHAT 会话（`questionId=null`）：追问「求极限 sin(3x)/x」→ 事件序 `meta,status,status,delta,delta×14,status,done`，`need_clarify` 计数 **0**。
- CHAT 问候「你好，你能帮我做什么？」→ 15 个 delta、`need_clarify` 计数 0。
- **对照组（决定性）**：假上游 `FAKE_CLARIFY=1`（凡走到 `followup.md` 的提示词一律回澄清 JSON）后：
  - FOLLOWUP（`questionId` 非空的 SOLVE 会话）→ `meta,status,status,need_clarify,done`；
  - CHAT → 仍 15 个 delta、无 `need_clarify`。
  → 说明「替身本来就爱反问」，CHAT 不被反问只能来自 A131 的 chat 分支，而不是替身碰巧不反问。
- 会话类型判定依据是 `session.question_id`（服务端读取），不依赖客户端传参。

### A132（`splitBbox` clamp）
- 单测三例：越界被夹到单位正方形；界内不动；宽度被剩余空间截断。
- 落库路径：`PageService.bboxJson(plan, pageId, orderIndex)` 先 `SplitQuality.clampBbox`，`bboxChanged` 为真时 `log.warn("split bbox out of range, clamped: pageId={} orderIndex={} raw=... -> ...")`，两处调用点（重拆 :469、建页 :949）都换了签名。
- 已知边界：只对**新写入**生效，历史行未回填（如需回填要单独一轮，见 §6）。

### A133（空 content + 非空 pageId）
- `content:""` + `pageId:713` → **200**，`text/event-stream`，首帧 `event:meta`，末尾 `event:done`。
- `content:""` 且无 `pageId` → **400**，`{"code":"GLEAN-9001","message":"参数校验失败","details":{"fields":{"content":"追问内容不能为空"}}}`。
- `pageId` 仍走既有校验（页不存在/非本人 → `GLEAN-2006`；页 `status != parsed` → `GLEAN-2009`），且都在 SSE 首字节之前返回 JSON。

### A134（`shortAnswer`）
- `/api/questions?pageId=713` 返回两条 item，均含 `shortAnswer` 键；`solveState=done` 的 2272 值为 `极限值为 \$`，`failed` 的 2273 为 `null`。
- 库内逐字核对（`demo_accept` 名下 3 条 done）：
  - DB：`2272 / 2192 / 2190` → `极限值为 \$`
  - API：`GET /api/questions/{id}` → `"极限值为 \\$"`（JSON 解码后即 `极限值为 \$`）
  → 三者一致，无二次加工。

## 4. 实现侧须知（给前端）

1. **`shortAnswer` 已进列表**：列表页不必逐题拉详情；值为 `null` 表示「未解出/未抽取到」，前端不要兜底猜。
2. **CHAT 与 FOLLOWUP 的区别对前端透明**：同一个 `POST /api/sessions/{id}/messages`，服务端按会话是否挂题决定提示词与是否允许澄清。所以「在通用对话里被反问」这类体验问题在 CHAT 会话侧已不存在。
3. **贴图不写字也能发**：`content` 可空，但必须带 `pageId`（页面归属与状态会被校验）。若前端只有图片没有页面 id，会拿到 400 `GLEAN-9001`。
4. `content` 上限 4000 字（本次新增，超出 → 400 `GLEAN-9001` 并带实际字数）。

## 5. 回归与环境

| 项 | 结果 |
|---|---|
| `mvnw -B test` | **82 / 0 / 0 / 12 skipped**（`GLEAN_DB_TESTS` **未开**） |
| `node demo/scripts/smoke-m1.mjs` | **85 / 85** |
| `node demo/scripts/smoke-m1-edge.mjs` | **27 / 27** |
| 验收探针 `demo/.tmp/exp/round035.mjs` | **18 / 0** |
| 产物 | `demo/target/glean.jar` 50,753,569 B |
| 运行态 | 8080 `--spring.profiles.active=local,local-fake`；8000 假上游；`demo-db` 15432；schema v17 |

## 6. 未做 / 待裁决

- **B98（前端）**：气泡内联「查看答案」——属前端范围，本轮未涉及。
- **A132 历史回填**：`question.split_bbox` 里已存在的越界值未改；如需统一，需单独一轮脚本（先只列不改，再批量 clamp）。
- **A133 的空 content 语义**：当前占位原话是「我上传了一页题目（pageId=…），请简短确认已收到…」，属服务端生成、不进用户可见回显（`content_md` 落空串）。若产品希望把「贴图提问」在会话里显示成某句话，需要契约再定一条文案。