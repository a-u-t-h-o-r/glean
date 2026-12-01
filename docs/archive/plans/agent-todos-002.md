# 待办清单 002（M1 后端交付后）

> 版本：**v1.5**（2026-11-21）
> 针对：`docs/agent-todos.md` 的 **B 段（前端）** 与 **C 段（冻结口径）**
> 依据：`demo/DELIVERY.md`、`demo/DELIVERY-002.md`、`demo/DELIVERY-003.md` 的「给前端」条目 + `docs/m1-integration-checklist.md` v1.0
> 规则：本文件只说「谁做什么」，**不含代码**。前端转给前端对话，后端转给后端对话。

---

## A 段 · 后端（M1 收尾与切真 Key 准备）

> 注意：**A9–A15 全部是「切真 Key 前必改/必验」项**，假上游阶段不阻塞。优先级：A14（模型名已停用，不改直接 4xx）> A10（同上）> A9（契约-实现偏差）> A12/A13 > A15（可暂不关）。

| 编号 | 待办 | 为什么 | 判定 |
|---|---|---|---|
| ~~**A6**~~ | ~~`smoke-m1.mjs` 第 5 步改 `GET /api/files/page/{pageId}`~~ **已完成**（`demo/scripts/smoke-m1.mjs:205` 已是该端点） | M1 无 `sediments` 端点，原脚本写错 | 无需动作 |
| **A7** | smoke 连跑加 3s 间隔（或换账号） | 撞登录 5 次/分钟/IP 限流报 `GLEAN-9004` | 连跑 3 次全绿；**限流配置不许放松** |
| **A8** | 联调期只修缺陷、不改行为；发现契约缺口写 `docs/backend-questions-003.md` | 防止边联调边改契约导致三份文档失步 | 联调窗口内 api-spec 版本号不变 |
| ~~**A9**~~ ✅ **已完成 2026-11-20** | `POST /api/pages` 的 `Idempotency-Key` 改**必带**：`PageService.createPage` 入口判空 → `GLEAN-9001` + `details.fields["Idempotency-Key"]`（约 5 行） | 契约 v1.5 §2.2/§5.2 已定必带；`PageController.java:43` 现为 `required=false`、`PageService.java:105` 缺键即 `key=null`，是 M1 唯一契约-实现偏差（用户 2026-11-20 裁决走"补代码"） | 不带该头发请求 → `400 GLEAN-9001`；带合法 UUID 正常建页；`smoke-m1.mjs` 与前端均不受影响（前者已带、后者恒发）。**交付证据**：`demo/DELIVERY-004.md`（`PageService.java:105-113` 判空；`PageController` 故意保留 `required=false` 以便给出具体头名）；edge smoke **27/27** |
| **A10** | 视觉模型默认值改 **`qwen3-vl-plus`**：`demo/src/main/java/com/glean/config/GleanProperties.java:70` 现为 `visionModel = "qwen-vl-max"` | **`qwen-vl-max` 已下架**（用户 2026-11-20 在百炼控制台实测，只有 `qwen3-vl-plus`）；`docs/backend-guide.md` §5 环境表与 §9.1 标题已同步为 `qwen3-vl-plus`，代码默认值还没改 | 切真 Key 后建页 200 且 JSON 合法；假上游阶段改不改都能跑，但**切真 Key 前必须改**，否则模型不存在直接 4xx |
| **A11** | `docs/backend-guide.md:167` 的 `vision-in: 3.00 / vision-out: 9.00` 按 `qwen3-vl-plus` 控制台现价重填 | 原值取自 `qwen-vl-max` 列表价，模型已变，成本护栏会算错 | 与 `llm_call_log.cost_cny` 实测值同量级（误差 <2 倍） |
| **A12** | 向量模型默认值改 **`qwen3.7-text-embedding`**：`GleanProperties.java:71` 现为 `embeddingModel = "text-embedding-v3"` | 用户 2026-11-20 在百炼控制台确认最新一代是 `qwen3.7-text-embedding`（及 `-flash`），旧型号属更早一代 | 换后调一次 embedding，`data[0].embedding.length == 1024` |
| **A13** | embedding 调用**显式传 `dimensions=1024`**，不依赖服务端默认；批量按 **≤20 条/请求** 分批 | 该模型维度可选 256~2560（默认 1024），默认值随时可能变；单请求上限 20 行，超了直接 4xx | 单条与批量都返回 1024 维；一次 25 条会自动拆成 20+5 两批 |
| **A14** | 文本模型默认值改 **`deepseek-flash`**：`GleanProperties.java:61` 现为 `model = "deepseek-chat"` | 用户 2026-11-20 实测：DeepSeek 当前只有 `deepseek-flash`（V4.1-Flash-1017）与 `deepseek-v4-pro` 可用，**`deepseek-chat` 已不在列表**；Flash 支持图像理解、并发 2500（Pro 不支持图像、并发 500）、输出价 ¥4/¥8 每百万（闲/峰）远低于 Pro 的 ¥13.5/¥27 | `GET /models` 返回值里含 `deepseek-flash`；切真 Key 前必须改，否则模型不存在直接 4xx |
| **A15** | **thinking 关闭（优先级已降级）**：关闭方式 = 请求体加 `{"thinking":{"type":"disabled"}}`（默认 `enabled` + `effort=high`）；LangChain4j 若支持自定义字段则改一行（约 5 分钟），不支持则**先不关** | ① 关思考后 `temperature` 才真正生效（思考模式下 `temperature`/`presence_penalty`/`frequency_penalty` 被静默忽略），求解稳定性才可调；② 不关则每题多等 3–8 秒、贵 2–3 倍，§8 验收「首字 ≤2s」会失守。**但这不是阻塞项**：LangChain4j 只映射 `content`、丢弃 `reasoning_content`，思考开着也不污染渲染 | 切真 Key 时验 5 分钟：响应/流里**不应出现 `reasoning_content`**，且首字 ≤2s。若 A 路（`customParameters`）不通 → 先走「暂不关」跑通 M2；自写 OkHttp 流式（约 80 行）留到 M2 有真实解题数据、确认需要思考模式做难题时再做 |
| **A16** | **价目表校准**：`demo/src/main/resources/application.yml:87-92` 的 `deepseek-in: 2.00 / deepseek-out: 8.00` 仍是 DeepSeek **官方**价，`vision-in: 3.00 / vision-out: 9.00` 仍是 `qwen-vl-max` 价 | 实际计费走**百炼**（`deepseek-v4.1-flash`）与 `qwen3-vl-plus`；`llm_call_log.cost_cny` 会系统性偏离 → 单日 ¥5 护栏提前误报或形同虚设（`docs/m2-kickoff-corrections-001.md` C4） | 抽 3 次真调用，`cost_cny` 与百炼账单同量级（误差 <2 倍）；`warn-threshold-cny-per-user-day` 同时复核。**⚠ 用户裁决 2026-11-21：免费额度期（每模型 1M token）不做校准**——但额度期内必须先把 `warn-threshold-cny-per-user-day: 5.00` 临时放大或关掉告警，否则按旧价算出的 `cost_cny` 会天天误报 |
| **A17** ⏱ **立即做（用户 2026-11-21 批准早切换）** | **把假上游从 `local` 里搬走**：`application-local.yml:26-32` 的四行 base-url/api-key 是**硬编码字面量**，环境变量无法覆盖 → 新建 `application-local-fake.yml` 装这四行，`local` 回落到 `application.yml` 的 `${ENV:默认}`（C2 方案 B） | 只要 `local` 生效，`DEEPSEEK_BASE_URL`/`BAILIAN_API_KEY` 完全无效，请求永远打 `127.0.0.1:8000` — 这是「切真上游」的唯一真开关 | `--spring.profiles.active=local` → 请求打百炼；`local,local-fake` → 打 8000；两条命令各跑一次建页即证 |
| **A18** | **Java 默认值与 yml 对齐**（低优先）：`GleanProperties.java:61/70/71` 仍是 `deepseek-chat`/`qwen-vl-max`/`text-embedding-v3` | yml 已全覆盖，**不影响运行**；但 A10/A12/A14 里「不改直接 4xx」的判据已因 yml 覆盖而失效，默认值只剩「有人删了 yml 那几行」时才暴露（C5） | 三个字段值与 `application.yml:65/70/71` 逐字一致 |
| ~~**A19**~~ ⊘ **已关闭（用户裁决 2026-11-21）** | ~~提供一张长边 ≥3000 的真实试卷图~~ | 用户指出：**长边 4000 级的试卷图基本等于整页十几题，必然先撞 10 题上限被截断** —— 为验证缩放去找这种图，本身就自相矛盾；且手机主摄长边 4032 只会被缩到 4000（0.8%，几乎无损）。`max-edge-px` 的真实作用只是**挡超巨图省 token**，不是质量参数 | 无需动作；`max-edge-px` 保持 4000（C6 从「待验证」降级为「不需验证」） |

> `Cache-Control` 顺序（`max-age=86400, private`）**不改**，两种都合法。

---

## B 段 · 前端（M1 收尾，8 项）

> **状态回填 2026-11-21**：B6–B13 **全部已在 M1 联调中验证通过**（证据：`docs/m1-integration-report-001.md` —— 幂等重放 `replayed=true` 同 `pageId`、needs_review 原文直出、流内 `3005` 可读报错、`9004` 倒计时且侧栏仍可跳转、F5 后状态一致、reparse `details.suggest` 展示、过期图提示不含「重试」、merge 409 弹二次确认）。**本节保留原文仅作口径记录，不要再当待办派发。**

| 编号 | 待办 | 依据 | 判定 |
|---|---|---|---|
| **B6** | 幂等重放：同一张图重复上传必须复用第一次的 `pageId`，`replayed` 读**顶层**（不在 `details` 里） | DELIVERY §6-1、api-spec §2.6 | 连点两次只产生 1 个 page |
| **B7** | 建页永远当 `201` 处理：`needs_review` 不是错误，`detectNote` **原文直出**不加工 | DELIVERY §6-2、DELIVERY-002 补充 1 | 三种 needs_review 成因（未识别/超 10 题/解析失败）都能显示且都能用页级 crop 补题 |
| **B8** | `resolve` 流失败帧：`3005/3006/3007` 必须显示 message 并可重试；来源标记 `[公共题#id]` 原样透传（M1 内容为空） | DELIVERY §6-3 | 注入 `X-Mock-Error`/假上游 `__fail500` 时前端有可读报错 |
| **B9** | 限流/并发：`3003`、`9004` 按 `details.retryAfter` 倒计时，**只禁用当前按钮**，不整页禁用 | DELIVERY §6-4、DELIVERY-002 补充 | 第 11 次建页时其他功能仍可用 |
| **B10** | 状态以 `GET /api/questions/{id}.solveState` 为准；刷新恢复不依赖内存队列 | DELIVERY §6-5、api-spec §0-10 | F5 后列表状态与刷新前一致 |
| **B11** | reparse 唯一 4xx 是 `422 GLEAN-2004`，必须展示 `details.suggest` 原文 | DELIVERY-002 补充 2 | 用户能照 suggest 操作 |
| **B12** | 取图 `400 GLEAN-2001` + `details.expired=true` → 标「原图不可用」，**不要重试** | DELIVERY-002 补充 3 | 过期图不刷屏重试 |
| **B13** | （承接 B5）merge 补 `confirmDiscard` 二次确认；未接前 409 `GLEAN-2008` 属**安全拒绝**，要提示而不是报错红屏 | answers-001 §Q7、api-spec §5.2 | 二次确认后 merge 成功，`mergedFrom` 非空 |
| **B14** | **公式定界符全支持**：`MarkdownView`（含复制出的纯文本）必须同时识别 `$...$`、`$$...$$`、`\(...\)`、`\[...\]` 四种 | 真 P2 输出行内公式用的是 **`\(...\)`**，不是提示词要求的 `$...$`（`backend-ai-round-001.md` §9-4）；KaTeX/MathJax 默认不认 `\(`，不处理就是裸文本 | 真上游把 `\(x^2\)` 渲成公式而不是字面文本；四种定界符各验一条 |
| **B15** | 上传/拆题等待文案按 **20–30s** 设计 | 单页视觉拆题实测 **15–24s**（`qwen3-vl-plus`，三张真图） | 文案里不出现「预计 3–5 秒」；等待态有进度说明或动效，不让人以为卡死 |

---

## C 段 · 冻结口径（新增 9–12，与 1–8 同级）

9. **`Idempotency-Key` 必带**（`POST /api/pages`）：缺失或非 UUID → `9001` + `details.fields["Idempotency-Key"]`。前端已恒发，无需改。
10. **时间字段偏移**：`Z` 与 `+08:00` 都合法，禁止字符串全等比较，一律按 `Date.parse` 比较。
11. **`llm_call_log` 一次模型调用一条**（`SPLIT` / `VISION` / `SOLVE`）；假上游只是上游假，日志照写。
12. **jobs stub 合法**：M1 `GET /api/jobs/{id}` 返回 `status='done'` 且 `result.sedimentId=null` 是设计如此，**不是 bug**，前端不许为空值报警。
13. **`max-edge-px` 不是质量参数**：它只用来挡超巨图省 token（手机主摄 4032 长边仅缩到 4000，0.8% 几乎无损）；不要再当成「待验证档位」。一页超 10 题由 `detectNote` + 页级 `crop` 兜底。
14. **免费额度期**：百炼每模型 1M 免费 token 用尽前，`llm_call_log.cost_cny` 只作参考；额度期内必须放大或关闭 `warn-threshold-cny-per-user-day`（否则按旧价算的成本天天误报），用尽后再按百炼现价重填（A16）。
15. **真上游切换后公式可能是 `\(...\)`**：前端不得假设只有 `$...$`（B14）。

---

## D 段 · 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-11-20 | 首版：A6–A8、B6–B13、C 段口径 9–12 |
| v1.1 | 2026-11-20 | A6 标已完成；新增 A9（幂等键必带）、A10（视觉模型换 qwen3-vl-plus）、A11（视觉单价校准）、A12（向量模型换 qwen3.7-text-embedding）、A13（显式 dimensions=1024 + 每请求≤20 条） |
| v1.2 | 2026-11-20 | 新增 **A14**（文本模型 `deepseek-chat` 已停用 → 换 `deepseek-flash`，切真 Key 前必改）、**A15**（thinking 默认 enabled，关闭需请求体带 `{"thinking":{"type":"disabled"}}`；**优先级降级为「切真 Key 时验 5 分钟，不通则暂不关」**，不阻塞 M2）；A 段标题与优先级说明同步 |
| v1.3 | 2026-11-21 | 状态回填：**A9 已完成**（`demo/DELIVERY-004.md`，edge smoke 27/27）；**B6–B13 全部已验**（`docs/m1-integration-report-001.md`）；用户决定 M2 起**全程真上游**，M2 衔接见 `docs/m2-kickoff-checklist.md` |
| v1.4 | 2026-11-21 | 按 `docs/m2-kickoff-corrections-001.md` 同步：新增 **A16**（价目表两处都错，按百炼 `deepseek-v4.1-flash`/`qwen3-vl-plus` 重填）、**A17**（假上游四行搬去 `local-fake`，`local` 回真值——环境变量覆盖不了硬编码）、**A18**（`GleanProperties` 三个默认值对齐，低优先；A10/A12/A14 的「不改直接 4xx」已因 yml 覆盖失效）、**A19**（需用户给长边 ≥3000 真图）；新增 **B14**（四定界符，真 P2 用 `\(...\)`）、**B15**（等待文案按 20–30s） |
| v1.5 | 2026-11-21 | 用户三项裁决回填：① 提示词优化**冻结到 M2 之后**（`backend-ai-round-001.md` §9-5 不动）；② **A19 关闭**——4000 级试卷图必先撞 10 题上限，为验证缩放找这种图自相矛盾，`max-edge-px` 降级为「不需验证」；③ **A17 立即做**（早切真上游）；**A16 延后**到免费额度用尽（每模型 1M），但额度期内需先放大/关闭成本告警。C 段新增口径 13–15 |
