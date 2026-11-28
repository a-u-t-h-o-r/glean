# backend-todos-026-impl-001 — 本轮实施记录（A117–A123）

> 日期：2026-11-28｜契约基线：api-spec **v1.29**｜迁移：**V15**（统一，未跳号）
> 结论：`docs/agent-todos-026.md` §1 的七条全部落地，逐条判据在 §3 给出可核对的输出。

## 0. 结论先行

| 编号 | 内容 | 状态 | 一句话证据 |
|---|---|---|---|
| A117 | preview 覆盖同 sha256 的旧 `validated` 批次 | ✅ | 同内容预检 6 次后 `public_import_batch` 只剩 **1 个** `validated` 批次 + **1 行** row；`rolled_back` 9 条历史未被删 |
| A118 | `POST /api/pages` 支持 `text`（≤4000 字，二选一） | ✅ | 文本建页 201 / `questionCount=2` / `parsed` / 无图三列 NULL / `createSource=MANUAL_SPLIT`；`file`+`text` 同传 → 400 `GLEAN-2009` |
| A119 | `question.short_answer`（服务端从答案段抽首句） | ✅ | 新解一题 `shortAnswer="极限值为 $3$"`（≤200 字）；历史 done 题 170 条仍 NULL |
| A120 | `card.origin`（MANUAL/SEDIMENT/SUGGEST） | ✅ | 三条建卡路径 origin 依次 `MANUAL`/`SEDIMENT`/`SUGGEST`；存量 12 张全 `MANUAL` |
| A121 | `GET /api/me/stats` 六组统计 | ✅ | 键齐 6 组；空账号全零 200；连测 5 次 **10–17 ms** |
| A122 | `PATCH /api/questions/{id}/subject` + `GET /api/meta/subjects` | ✅ | 普通用户 token → 200 且只返回 ACTIVE；`MODEL_KIN`(DISABLED) → 400 `GLEAN-2009`；他人题 → 403 `GLEAN-1006`；同值两次都 200 |
| A123 | `SubjectResolver` 关键词推断学科 | ✅ | 文本页第二题被改写为 `NETWORK`、第一题保持 `MATH`；默认词表 + 样本命中率见 §3.7 |

## 1. 改动文件

### 1.1 迁移

- `demo/src/main/resources/db/migration/V15__text_page_short_answer_card_origin.sql`
  - `page.image_path/image_width/image_height/image_bytes` 四列 `DROP NOT NULL`（文本建页无图）；
  - `question.short_answer varchar(200)`；
  - `card.origin varchar(16) NOT NULL DEFAULT 'MANUAL'` + `card_origin_check CHECK (origin IN ('MANUAL','SEDIMENT','SUGGEST'))`；
  - 全部 `IF EXISTS`/`IF NOT EXISTS` 幂等，含列注释。

### 1.2 新增类

| 文件 | 作用 |
|---|---|
| `demo/src/main/java/com/glean/common/util/ShortAnswerExtractor.java` | A119 纯字符串抽取：取 `## 最终答案` 段首句、去 Markdown 前缀、选择题去「选 X：」保留原文、>200 字返回 null（不调模型） |
| `demo/src/main/java/com/glean/service/CardSuggestionMemory.java` | A120 建议指纹内存（TTL 30 分钟，命中即消费，最多留 8 条） |
| `demo/src/main/java/com/glean/service/SubjectOptionService.java` | A122 `GET /api/meta/subjects` 的数据源（ACTIVE + sortOrder） |
| `demo/src/main/java/com/glean/service/SubjectResolver.java` | A123 关键词 → 学科（唯一命中且 ACTIVE 才写入；命中/未命中计数日志） |
| `demo/src/main/java/com/glean/service/MeStatsService.java` | A121 六组统计（JdbcTemplate，`AT TIME ZONE 'Asia/Shanghai'` 切天算 streak） |
| `demo/src/main/java/com/glean/controller/MeController.java` | `GET /api/me/stats` |
| `demo/src/main/java/com/glean/domain/dto/SubjectOptionResponse.java` | `{code,label,questionCount,sortOrder}` |
| `demo/src/main/java/com/glean/domain/dto/QuestionSubjectRequest.java` / `QuestionSubjectResponse.java` | A122 请求/响应 |
| `demo/src/main/java/com/glean/domain/dto/MeStatsResponse.java` | A121 六组嵌套 record |

### 1.3 修改

- `demo/src/main/java/com/glean/service/PageService.java`：`createPage` 增 `text` 形参与二选一校验、`createTextPage`/`splitTextToPlans`/`splitByNumbering`/`textNumber`/`resolveTextSubject`、`insertQuestions` 增 `createSource` 形参、`updateSubject`（A122）、`toQuestionResponse` 下发 `shortAnswer`、`A123` 逐题解析学科。
- `demo/src/main/java/com/glean/service/SolvePersistence.java`：`finishSuccess(question, message, shortAnswer)`。
- `demo/src/main/java/com/glean/service/SolveService.java`：调 `ShortAnswerExtractor.extract(...)`。
- `demo/src/main/java/com/glean/service/FileService.java`：`kind=page` 且 `imagePath` 为空 → `GLEAN-2001` + `details.expired=true`。
- `demo/src/main/java/com/glean/service/CardService.java`：`create` 写 `origin`、`suggest` 记指纹、`list` 返回 `origin`。
- `demo/src/main/java/com/glean/service/PublicImportService.java`：`preview` 前调 `supersedeValidated(sha256)`（只删 `validated`）。
- `demo/src/main/java/com/glean/controller/PageController.java`：`file` 改 `required=false` 并新增 `text`。
- `demo/src/main/java/com/glean/controller/QuestionController.java`：`PATCH /{questionId}/subject`。
- `demo/src/main/java/com/glean/controller/MetaController.java`：`GET /subjects`（普通用户端点，未挂 `/api/admin/**`）。
- `demo/src/main/java/com/glean/domain/entity/Question.java` / `Card.java`：`shortAnswer` / `origin` 字段。
- `demo/src/main/java/com/glean/config/GleanProperties.java`：`Ai.subjectKeywords` 默认词表（MATH 22 词 / NETWORK 18 词）。
- `demo/src/main/java/com/glean/domain/dto/QuestionResponse.java` / `CardSummary.java`：补 `shortAnswer` / `origin`。
- `demo/scripts/fake-upstream.mjs`：`SOLVE_ANSWER` 追加 `## 最终答案` 段（A119 抽取需要）。

## 2. 测试

- 新增 `demo/src/test/java/com/glean/m2/ShortAnswerExtractorTest.java`（6 例）
- 新增 `demo/src/test/java/com/glean/m2/SubjectAndImportRulesTest.java`（6 例：`isSupersedable` 五态、`matchedSubjects` 唯一/无/多命中、默认词表命中率、`isActiveSubject`）
- 全量：`mvnw -B test` → **74 tests / 0 failures / 0 errors / 11 skipped**
- 验收探针（假上游，零外部费用）：`demo/.tmp/exp/round030-r026.mjs` → **28 passed, 0 failed**
- 回归：`demo/scripts/smoke-m1.mjs` **85/85**、`demo/scripts/smoke-m1-edge.mjs` **27/27**

## 3. 判据逐条证据

### 3.1 A117 覆盖同 sha256 旧 validated 批次

```
filename='r026-same.csv' 的批次：
  id=48 | validated | new=1 update=0 skip=0 error=0     ← 仅剩 1 个
  row 计数：48 → 1 行
同 sha256 的 validated 计数：44055e4d…5283 → 1（探针共预检 6 次：上一轮 3 次 + 本轮 3 次）
全库状态分布：rolled_back=9（历史未删）、validated=2（1 条为本轮残留的 smoke-good.csv）
```
`isSupersedable(status)` 只对 `validated` 返回 true，`applied`/`rolled_back`/`failed` 全部 false（单测 `SubjectAndImportRulesTest.supersedeOnlyValidated`）。

### 3.2 A118 文本建页

```
POST /api/pages  (text=两道题，source=PASTE)
201 {status:"parsed", source:"PASTE", questionCount:2, imageWidth:null, imageHeight:null}
GET /api/questions/{id} → createSource:"MANUAL_SPLIT"
POST /api/pages (file+text 同传) → 400 {"code":"GLEAN-2009","details":{"reason":"file 与 text 只能二选一…"}}
GET /api/files/page/{pageId} → 400 {"code":"GLEAN-2001","details":{"expired":true}}
```
文本路径不调视觉模型（`createTextPage` 内无 `SplitOrchestrator` 调用），因此零 `VISION/SPLIT` 调用与费用。

### 3.3 A119 shortAnswer

```
新解一题：GET /api/questions/{id}.shortAnswer = "极限值为 $3$"（长度 12，≤200）
历史题：done 且 short_answer 非空 = 6 条；done 且为 NULL = 170 条（不回填）
failed = 40 全 NULL；invalid = 4 全 NULL；pending = 1859 全 NULL
```

### 3.4 A120 card.origin

```
手建卡（无 sedimentIds）→ origin=MANUAL
选沉淀建卡（sedimentIds=[70]）→ origin=SEDIMENT
POST /api/cards/suggest 后按其返回 sedimentIds 建卡 → origin=SUGGEST
GET /api/cards 每项含 origin 键
库内分布：MANUAL=12（存量全部默认值）、SEDIMENT=6、SUGGEST=2
```

### 3.5 A121 /api/me/stats

```
普通账号 5 连测：status=200，耗时 17/15/12/11/10 ms（均 <300ms），键数 6
空账号（新注册）：{questions{0,0},sediments{0,0,0},cards{0},reviews{0,0},mastery{0,0},active{0,0}} 全零 200
3 题解 2 题账号：questions.total=3, solved=2
```
`streakDays` 口径写在 `MeStatsService.streak(...)` 注释：以 `Asia/Shanghai` 日界，今天无活动则从昨天起连算；活动来源 = 已完成消息 ∪ 复习记录 ∪ 沉淀。

### 3.6 A122 subject

```
普通用户 token：GET /api/meta/subjects → 200，仅返回 ACTIVE（MATH/NETWORK），字段 code/label/questionCount/sortOrder
questionCount 取 public_question 计数（MATH=40 / NETWORK=0），与管理端点统计全库 question 不同
PATCH /api/questions/{id}/subject {"subject":"MATH"} 两次 → 都 200 {id,subject,updatedAt}（同值幂等不写库）
{"subject":"MODEL_KIN"} → 400 GLEAN-2009（非 ACTIVE / 不在词表）
他人题 → 403 GLEAN-1006；不存在 → 404 GLEAN-2006；限流 30/min/用户
```

### 3.7 A123 学科推断

```
文本页两题：
  q1「求极限 lim_{x→0} sin x / x」 → subject=MATH（未命中词表之外，保持原值）
  q2「TCP 三次握手后窗口如何变化」   → subject=NETWORK（唯一命中 → 改写）
日志：subject resolve hit: code=NETWORK keywordMatched=true hits=N misses=M
      subject resolve miss: matched={} hits=N misses=M
默认词表命中率单测（SubjectAndImportRulesTest.defaultKeywordTableHitRateOnSamples）：
  纯数学 3 道 + 纯计网 3 道 → 唯一命中 6/6；混合 3 道 → 命中 ≥2 学科（不唯一 → 保持原值）
```

## 4. 实现侧须知

1. `GET /api/meta/subjects` 是**普通用户**端点（`permitAll` 之外的 authenticated），与管理端点 `/api/admin/subjects` 完全分开；本轮未把任何 admin 逻辑挂上去。
2. A118 的文本路径**完全不走视觉模型**，所以 `detectNote` 只可能来自 `planFromSplit` 的兜底（正常为 `null` + `parsed`）。
3. A117 的覆盖只作用于 `validated`；同 sha 若已 `applied`，再次预检仍会新建一个 `validated` 批次并复用判断（`reused=true` 的既有行为不受影响）。
4. `me/stats` 的 `mastered` 口径 = `mastery=3`，`touched` = `sample_count>0`（与个人库页面一致）。
5. `short_answer` 只在**新完成**的求解里写入，历史题不回填（契约 §3.4 明确「抽不出即 null，不猜」）。

## 5. 未做 / 待裁决

- **A116（额度放宽）**：本轮按用户裁决不动，仍为 5 MB / 2000 行。
- **A119 历史回填**：不做（契约要求只在成功路径写）。若需要，可另开一次性重算脚本（只读 `message.content_md` 重抽，不动其它列）。
- **A123 词表运营**：当前词表在 `GleanProperties.Ai` 默认值里，未做成管理端点（todos-026 未要求）。
- **前端对应项**：B71/B72（文本建页入口、shortAnswer 展示）、B79（`role==='ADMIN'` 判定）不在本轮后端范围。

## 6. 运行态

- 8080：`java -jar target/glean.jar --spring.profiles.active=local,local-fake`（后台 job `pwsh-052556d699bd4dd8`），jar `50,742,834 B`
- 8000：`node demo/scripts/fake-upstream.mjs`（假上游，本轮验收零外部费用）
- `demo-db`（15432）：healthy，schema **v15**
