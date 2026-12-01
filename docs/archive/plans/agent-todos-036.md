# 待办 036 · 对话链路复验（A131/A132/A133/A134 已过）+ 两个新缺陷（A135 / A136）

> 复验时间 2026-11-29 20:10–20:30；环境：后端 8080（pid **20148**，另一方用新代码重启的实例，`local` 档真模型）、前端 5173（pid 9008）、库 `demo-db` healthy。
> 契约已升 **v1.38**（§3.7 两条新规则 + §3.1 畸形置空 + §5.3 路由纪律），**但 `/enums` 的 `gateRule` 本版故意没动**（理由见 §1.3）。

## 0. 我复验通过的（不是我改的，是他们的交付，我只做裁判）

| 项 | 我的活体证据 |
| --- | --- |
| **A131** CHAT 不得发 `need_clarify` | CHAT 会话问「求极限 lim_{x→0} sin(3x)/x」→ `meta×1 / status×3 / delta×15 / done×1`，**无 `need_clarify`**；`prompts/chat.md` 已落地 |
| **A132** `splitBbox` 裁剪 | `SplitQuality.clampBbox(x,y,w,h)`（`x/y` 截 `[0,1]`、`w ≤ 1-x`、`h ≤ 1-y`）+ `bboxChanged` 只对越界打 WARN；库内剩余 4 条越界是旧数据 |
| **A133** 空 `content` + `pageId` | `{"content":"","pageId":834}` → **200** + `delta×15`；`{"content":""}`（无 pageId）→ **400 `GLEAN-9001`**，`details.fields.content="追问内容不能为空"` |
| **A134** `QuestionSummary.shortAnswer` | `POST /api/pages`（text）返回 `questions[0]` 已带 `"shortAnswer": null` 键 |

**注意**：8080 现在不是我的实例。我 19:13 起的 pid 5124 在 20:04 被停（job exit 1、无 `hs_err_pid*`、无 `Shutting down`），20:04 之后 pid 20148 接手。以后谁要重启，请先 `netstat -ano | findstr :8080` 看归属，别在别人实例上跑 `package`。

## 1. A135（后端，**必修**，0.5 人日）：最终答案三处矛盾、且四闸全绿

### 1.1 实测（同一道题：`questionId=2562`，`pageId=834`，文本建页 → `solve`）

- 正文（`message 351` 末尾）算得**正确**：「令 $t=3x$，则 $\frac{\sin 3x}{x}=3\cdot\frac{\sin 3x}{3x}$，于是极限为 $3\times1=3$」；
- 「## 最终答案」段写的是 `极限值为 \$。`（畸形 LaTeX，本该 `$3$`）；
- `sediment 191.final_answer` = **`1`**（既不是 3，也不是畸形段里的东西）；
- `question 2562.short_answer` = `极限值为 \$`（垃圾，会被卡片/复习正面展示）；
- `gate_report` 四条常驻规则**全 pass**（confidence 0.88 / 解析 292 字 / 方法已给 / 错因合规）。

也就是说：**同一份解答里正文、答案段、`final_answer` 三处互相矛盾，而现有闸门一条都不管**。这类错会直接沉淀进个人库、进卡片、进复习。

### 1.2 两条新规则（都是确定性、零模型成本，符合口径 55）

| 规则 | 判据 | fail 后果 |
| --- | --- | --- |
| `finalAnswerWellFormed` | `final_answer` 去空白后为空；或 `$` 计数为奇数（未闭合）；或去掉 `$`/`\`/空白后没有可读字符 | 落 `draft`（同其它 fail 规则），并且 `short_answer` 置 `null` |
| `answerBodyConsistency` | 取 `solution_md` 末尾「最终答案」段的可读文本（去 Markdown 标记、去 `$`/空白、归一化数字格式），与 `final_answer` 归一化后比对；不一致即 fail | 落 `draft` |

- 归一化口径（两边同用，写进实现注释）：去掉首尾「答：」「最终答案：」等前缀、去掉 `$` 与反斜杠转义、压缩空白、全角数字转半角、`1/2` 与 `\frac{1}{2}` **不要求**等价（做不到就别硬做，只比纯数字/纯文本形态）。
- 两条规则**条件不成立时整条不出现**（例如解答正文里根本没有「最终答案」段 → 只跑前一条），与现有可选规则一致。

### 1.3 `/enums` 与 `EnumContractTest` 必须同一次提交改（这是 v1.38 只改 §3.7 的原因）

`demo/src/test/java/com/glean/m2/EnumContractTest.java:122-142` 的 `parseGateRules` 硬编码了「八个取值」和 `values.size() < 8` / `== 8`。所以：

1. `MetaController` 的 `gateRule` 数组从 8 值改 **10 值**；
2. 契约 §5.9 的「**八个**取值」改为「**十个**取值」并列出两个新名；
3. `parseGateRules` 同步改（`contains("十个取值")`、`< 10`、`== 10`）；
4. 以上三项**在同一提交**里完成，否则 A130 的契约驱动用例会红——**那种红是预期内的，不是回归**。

### 1.4 判据

1. 重跑同一道题（`POST /api/pages` text → `solve`）：`sediment.final_answer` 要么是 `3`，要么整条落 `draft` 且 `gate_report` 里能看到 `answerBodyConsistency=fail` 或 `finalAnswerWellFormed=fail`（**三者必须占其一：正确答案 / 明确失败 / 不进库**，不允许"错的答案四闸全绿"）；
2. `question.short_answer` 不得再出现 `极限值为 \$` 这类畸形值（要么 `null`，要么可读）；
3. 补两条单测：`final_answer="极限值为 \\$"` → `finalAnswerWellFormed=fail`；`final_answer="1"` + 正文「极限为 3」→ `answerBodyConsistency=fail`；
4. `mvnw -B test` 与 `EnumContractTest` 全绿（改完 `/enums` 之后）。

## 2. A136（前端，**所有者已裁决：自动按题目解答**，0.8 人日）

所有者 2026-11-29 20:26 选择：「**自动按题目解答**（推荐）」——判定像题就走建页+拆题+逐题解答，判定不像题仍是闲聊。

**实现（后端零改动，全部在前端，因为 A133 的"空 content + pageId"语义正好就是"直接解答这一页"）**：

1. `HomeView.vue` 发送前判定 `looksLikeProblem(draft)`：
   - 命中任一强特征即算题：出现 `$…$` 或 `\lim`/`\frac`/`\int`/`\sum` 等 LaTeX 命令；出现「求…」「证明…」「设…」「计算」「已知」等题干词；出现 `A.`/`B.`/`C.`/`D.` 选项行；出现行首编号 `1.`/`（1）`；
   - 且长度 ≥ 12 字（防止「求」一个字就建页）。
2. 判定为题：`POST /api/pages`（`text=<草稿>`、`source=PASTE`，带 `Idempotency-Key`）→ 拿 `pageId` → 用 `{"content":"","pageId":N}` 发消息（A133）→ 交给 B98 的自动解答把这一页跑完。
3. 判定不是题：维持现状（CHAT 直答）。
4. **必须可见**：气泡上方标一行「已按题目解答 · 第 N 页」，并给「改成直接聊天回答」的次级按钮（误判兜底：点了就 `PATCH` 无效、直接新发一条 `content=<草稿>` 的纯聊天消息，不必回收页面）。
5. 误判成本写进注释：误判会多花一次拆题（识图/文本切分）+ 一次建页，但不会污染数据（页可删）。

**判据**：
- 输入「求极限 lim_{x->0} sin(3x)/x」→ 发出后 `POST /api/pages` 1 次、`POST /api/sessions/{id}/messages` 1 次（`content=""`、`pageId` 非空）、随后每题 `POST /api/questions/{id}/solve` 各 1 次；
- 输入「你好，你能帮我做什么」→ **无** `POST /api/pages`，直接 `delta` 回答；
- 误判兜底按钮可用，且点击后不再产生新的建页请求。

## 3. 我改的契约（v1.38）

| 位置 | 改动 |
| --- | --- |
| 版本行 | v1.37 → **v1.38**（2026-11-29） |
| §3.7 `gate_report` | `rule` 由八值说明改为**十值**（新增 `finalAnswerWellFormed` / `answerBodyConsistency`，附语义与实测背景），并写明「`/enums` 暂不动，A135 落地时与 `EnumContractTest` 同次改十值」 |
| §3.1 `short_answer` | 补「**v1.38：`final_answer` 本身畸形时同样置 `null`**（`$` 未闭合、只剩转义符、无可读内容）」 |
| §5.3 | 补路由纪律：像题的文本先 `POST /api/pages`(text) 建页再用 `content=""`+`pageId` 发送，CHAT 直答只用于闲聊 |
| §10 changelog | 追加 v1.38 行 |
| 两份手册 `:3` | 后端 `**api-spec v1.38（2026-11-29）**`、前端 `**api-spec v1.38**（2026-11-29）` |

## 4. 顺序

`A135`（先修答案可信度，否则用户拿到的答案不可信）→ `A136` + `B98`（前端一次性做完：判题路由 + 发送闸门 + 自动解答 + 卡上显示最终答案）。B98 见 [agent-todos-035.md](agent-todos-035.md) §5。
