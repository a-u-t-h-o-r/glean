# todos-038 §1/§2/§3 后端实现交付（P1 提示词 / P2 开场白不调模型 / P3 按题型短答）

日期：2026-11-30　执行者：后端　口径来源：`docs/agent-todos-038.md` §1/§2/§3（所有者裁决见其 §0）
契约基线：api-spec v1.39（本单待升 v1.40，措辞建议见 §4，**未自行改动 api-spec**）

---

## 1. 结论

| 项 | 状态 | 一句话 |
| --- | --- | --- |
| P1 `prompts/chat.md` 去废话、去虚假承诺 | ✅ 完成 | 三条必改全部落地；真上游两组问句各 3 次，字数 ≤120、禁用字样 0 命中 |
| P2 建页开场白不调模型 | ✅ 完成 | 空 `content` + `pageId` 走 `PAGE_ACK` 分支，`model=PAGE_ACK`、`tokensIn/Out=0`、事件只有 `meta→delta→done` |
| P3 `shortAnswer` 按题型 | ✅ 完成 | `kindOf` + 四类取法（选择只出字母、填空取等号右侧、计算取结果、其它首句），抽不出一律 `null`；原 6 例未回归 |

验收数字：活体探针 `demo/.tmp/exp/round038.mjs` **44 passed / 0 failed**（真上游）·
`mvnw -B test` **94 / 0 / 0 / 12 skipped**（`GLEAN_DB_TESTS` 未开）·
`smoke-m1` **85 / 85** · `smoke-m1-edge` **27 / 27**（同一 jar，`local,local-fake`）· jar **50,761,337 B**

---

## 2. 改动清单

| 文件 | 位置 | 改动 |
| --- | --- | --- |
| `demo/src/main/resources/prompts/chat.md` | `:6` | 篇幅改「**3 句以内、120 字以内**：先给结论或关键数值，再补一句理由」 |
| 同上 | `:14` | 【硬约束】新增禁承诺条：「不要写任何承诺或邀约：『我马上解答 / 我来算一下 / 我们继续下一步 / 需要我继续吗 / 点开卡片把题发给我』这类话一律不写」 |
| 同上 | `:20` | 删掉第 4 条与【示例】尾句里的「点题目卡片上的『打开』把这道题发给我」；改写成反面示例行（`×`）以固化禁令 |
| `demo/src/main/java/com/glean/service/FollowupService.java` | `:45`、`:47` | 新增 `PAGE_ACK_MODEL = "PAGE_ACK"`、`pageAckText(long questionCount)`（N=0 另一句） |
| 同上 | `:121-134` | `run(...)` 判 `pageAck = 空内容 && pageId != null`；`model` 取 `PAGE_ACK`；发完 `meta` 即 `sendPageAck(...)` 并 `return`（不进出编排器） |
| 同上 | `:249-270` | `sendPageAck`：按 `page_id = ? and solve_state <> 'invalid' and deleted_at is null` 统计 N → 写 `content_md`、`tokensIn/Out=0` → `finishFollowupSuccess` → 发单个 `delta` + `done{jobId:null,usage:{0,0}}` |
| 同上 | 删除 `promptContentFor` | 原「我上传了一页题目（pageId=N），请简短确认…」注入语是诱导承诺的源头，整段删除 |
| `demo/src/main/java/com/glean/common/util/ShortAnswerExtractor.java` | `:29` | 新增 `public enum Kind { CHOICE, FILL, CALC, OTHER }` |
| 同上 | `:69`、`:80` | 旧 `extract(String)` 保留（视为 `OTHER`，既有 6 例不动）；新增 `extract(String stemMd, String solutionMd)` 分派 |
| 同上 | `:107` | `public static Kind kindOf(String stemMd)` |
| 同上 | `:125` | `choiceAnswer`：先抓「选 X / 答案 X」字母（多选去重 `A、C`），否则用选项表**整段相等**反查，都失败 → `null` |
| 同上 | `:170` | `filledAnswer`：去引导词 → 取最后一个 `=` 右侧 → `balanceDollars` 收尾 `$` 落单则丢弃 |
| 同上 | `:180` | `calcAnswer`：去引导词取首句；>200 字且含 `=` 时取右侧 |
| `demo/src/main/java/com/glean/service/SolveService.java` | `:187` | 改为 `ShortAnswerExtractor.extract(question.getStemMd(), content.toString())` |
| `demo/src/test/java/com/glean/m2/ShortAnswerExtractorTest.java` | 118 行 | 原 6 例**未改**，新增 8 例（种类判定、字母、多选、无字母无原文 → null、原文反查、填空取值、无答案段 → null、计算结果） |

---

## 3. 验收证据（判据逐条）

### P1（§1 判据：真上游各问 3 次）
- 「求极限 $\lim_{x\to0}\frac{\sin 3x}{x}$」→ 60 / 61 / 74 字（均 ≤120），`打开|发给我|我再|我来|需要我|继续下一步` **0 命中**。
- 「你好」→ 39 / 29 / 34 字，句数 2 / 2 / 2（≤2 句），禁用字样 0 命中。
- 探针侧另有独立扫描：`acceptance` 里对每次 delta 全文做同一正则，全部空数组。

### P2（§2 判据：不调模型、固定文案、tokens 0）
- 3 题文本页：SSE 事件序列恰为 **`meta, delta, done`**（无 `status`、无 `need_clarify`）；`delta` 文案 `这一页共 3 题，答案显示在下方题目卡片。`；`done.jobId=null`；`done.usage={tokensIn:0,tokensOut:0}`。
- N=0 夹具页（SQL 插入 `page 886`、`status=parsed`、0 题）：`这一页没识别出题目，可以点『重试』换一张图。`
- 库内：`message 437 | page 890 | PAGE_ACK | 0 | 0 | done | 这一页共 3 题…`、`message 439 | page 886 | PAGE_ACK | 0 | 0 | done | 这一页没识别出题目…`。
- 对照组（内容非空仍走模型）：`model=deepseek-v4.1-flash`、`tokensIn=467`、事件含 `status`。

### P3（§3 判据：按题型、铁律、6 例不回归）
- 选择题 `2700` → `short_answer="C"`；`2701` → `"B"`（真上游两个模型各自选中）。
- 填空题 `2702`（`$f(3)=$ ____`）→ `"9"`；同时 `sediment 210.final_answer=$f(3)=9$` **完整保留**（只动短答，不动答案）。
- 单测：`ShortAnswerExtractorTest` 14 / 14（原 6 例一字未改）；全量 94 / 0 / 0 / 12。
- 抽不出即 `null`：`choiceAnswerReturnsNullWhenNoLetterAndNoOptionText`、`fillAnswerReturnsNullWithoutAnswerSection` 两例固定该行为。

---

## 4. 建议写进契约的措辞（待所有者定，本单未改 api-spec）

### 4.1 §3 表 `question.short_answer`（现 `docs/api-spec.md:202`）与 §5.2 `shortAnswer`（`docs/api-spec.md:661`、`:716`）

把现在「`solveState=done` 时由服务端从 `final_answer` 抽取首句」改成按题型的取法：

> **v1.40 按题型抽取**：`solveState=done` 时由服务端按题面题型从 `final_answer` 抽取，规则如下——
> ｜题型｜判定｜`shortAnswer` 取值｜
> ｜选择｜题面出现 ≥2 行选项（`A.` / `A、` / `(A)` …）或含「下列/以下/正确的是/不正确的是」+ 选项行｜**只写字母**，升序去重、全角逗号统一为 `、`（如 `A、C`）；字母优先取自答案原文的「选 X / 答案 X」，取不到时用选项文本与答案**整段相等**反查（不做包含匹配）；仍取不到 → `null`｜
> ｜填空｜题面含 `____`、`（ ）` 或 `\underline{}`｜取答案段最后一个 `=` 右侧的内容，去引导词、保留 `$...$`；无 `=` 时取答案段首句；抽不出 → `null`｜
> ｜计算/证明/其它｜其余｜答案段首句（>200 字且含 `=` 时取等号右侧），≤200 字｜
> 一律**抽不出即 `null`**：不猜、不截断正文、不调模型；`solveState≠done` 恒 `null`；答案闸门 `finalAnswerWellFormed`/`answerBodyConsistency` 判 fail 时同样置 `null`（v1.38 行为不变）。
> 前端**不得**再自行截断正文伪造，也不得为显示答案逐题调 `GET /api/questions/{id}`。

### 4.2 §5.3 空 `content`（现 `docs/api-spec.md:789`）

把「语义是直接解答这一页」的说明补成「不调模型 + 固定开场白」：

> **v1.40：空 `content` + `pageId` 非空时服务端不调用任何模型**，直接落一条固定开场白并走 SSE：
> - N = 该页 `solve_state <> 'invalid' and deleted_at is null` 的题数；
> - N>0 → `这一页共 N 题，答案显示在下方题目卡片。`；N=0 → `这一页没识别出题目，可以点『重试』换一张图。`；
> - 事件序列恰为 `meta` → 单个 `delta`（整段文案一次推完）→ `done`，**不出现 `status` 与 `need_clarify`**；
> - `done.jobId = null`，`done.usage = {"tokensIn":0,"tokensOut":0}`；
> - 落库 `message.model = "PAGE_ACK"`（用于统计省下的模型调用次数，不是真实模型名）、`tokens_in/tokens_out = 0`、`status = done`。
> `content` 为空且 `pageId` 也为空仍是 `GLEAN-9001`（`details.fields.content`），不变。

### 4.3 §3 表 `message.model` 取值

> 允许出现非模型名 `PAGE_ACK`（服务端本地生成的固定消息，`tokens_*` 恒 0）；统计/成本计算必须把它排除在模型调用次数与 token 汇总之外。

### 4.4 §7 提示词一节（P1 直答，`prompts/chat.md`）

> P1 直答篇幅**3 句以内、120 字以内**，先给结论或关键数值再补一句理由；**禁止任何承诺或邀约**（「我马上解答 / 我来算一下 / 我们继续下一步 / 需要我继续吗 / 点开卡片把题发给我」），特别是**不得承诺「点题目卡片的『打开』会把题发回模型」**——该按钮只跳详情页，不产生任何回传。

---

## 5. 未闭合

1. **历史 `short_answer` 不回填**：P3 只影响新产生的行；库里按旧口径落下的「首句」行（例如 `极限值为 \$`）保持不变。要回填需单独跑一次重算脚本（会动 100+ 行，需要所有者点头）。
2. **P4 是否保留「## 最终答案」段**：真上游 `answerBodyConsistency` 目前因 P4 输出无答案段而整条不出现（A135 遗留项），与本单无冲突但同样待裁决。
3. **前端 B 段**（不在本单）：`.chat-thread` 宽度改 1200px、题目卡片「答案：」行改用 `shortAnswer`、`PAGE_ACK` 消息按普通助手气泡渲染（无 `status` 事件也不应卡住 loading）。
4. 契约措辞（§4）需所有者确认后再写进 `docs/api-spec.md` 并升 v1.40；对方负责契约的对话改完后，本单代码无需再动。
