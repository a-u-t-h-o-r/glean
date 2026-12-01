# backend-todos-031 实施记录（A127 / A128 / A129 / A104）

> 对应 `docs/agent-todos-031.md` §1 波 1、波 2、波 4 的后端条目；契约基线 api-spec v1.33。
> 本轮只做 A127 / A128 / A129 / A104；B93/B92/B95/B67–B70/B74 属前端，波 5 清账属所有者。
> 本文只增不改：后续更正请新建文档。

## 1. 结论先行

| 项 | 状态 | 关键证据 |
|---|---|---|
| A127 `message.page_id` | ✅ | `V16__message_page_id.sql` 已应用；`page_id IS NOT NULL` 2 行（USER+ASSISTANT，同值 781）；`page_id IS NULL` 287 行（老消息不受影响） |
| A128 `pageId` 校验 | ✅ | 页不存在 → `404 GLEAN-2006` + `application/json`；`needs_review` 页 → `400 GLEAN-2009` + `application/json`（均 `Accept: text/event-stream` 下） |
| A129 `/api/meta/enums` 的 subject | ✅ | `TESTSUB` ACTIVE → `subject=MATH,NETWORK,TESTSUB`；DISABLED → `MATH,NETWORK`；`labels.subject` 与 `label` 同源；其余枚举仍静态 |
| A104 每日自动整理卡 | ✅ | `V17__card_origin_auto.sql` 放宽 CHECK 到四值；`CardAutoTaskTest`（`GLEAN_DB_TESTS=true`）1/1：首跑建 1 张 `origin='AUTO'`、同日重跑仍 1 张、2 条沉淀用户 0 张、成员 `role='TYPICAL'` |

回归：`mvnw -B test` **78 tests / 0 failures / 0 errors / 12 skipped**；`smoke-m1` **85/85**；`smoke-m1-edge` **27/27**。

## 2. 改动文件

**迁移（连续编号，均在 `demo/src/main/resources/db/migration/`）**

| 文件 | 内容 |
|---|---|
| `V16__message_page_id.sql` | `message.page_id bigint REFERENCES page(id)` + 部分索引 `ix_message_page (page_id) WHERE page_id IS NOT NULL` + COMMENT |
| `V17__card_origin_auto.sql` | `card_origin_check` 放宽为 `('MANUAL','SEDIMENT','SUGGEST','AUTO')` + COMMENT |

**代码**

| 文件 | 改动 |
|---|---|
| `demo/src/main/java/com/glean/domain/entity/Message.java` | 加 `pageId` |
| `demo/src/main/java/com/glean/domain/dto/MessageResponse.java` | 加 `pageId`（`GET /messages` 每条都下发） |
| `demo/src/main/java/com/glean/domain/dto/FollowupRequest.java` | 加 `pageId`（可选） |
| `demo/src/main/java/com/glean/service/SolvePersistence.java` | `beginFollowup(..., Long pageId)`：USER 与 ASSISTANT 两行同写 |
| `demo/src/main/java/com/glean/service/FollowupService.java` | 透传 `pageId`；新增 `validatePage(...)`（2006 / 2009，全部在 SSE 首字节前）；注入 `PageMapper` |
| `demo/src/main/java/com/glean/controller/SessionController.java` | 透传 `request.pageId()` |
| `demo/src/main/java/com/glean/controller/MetaController.java` | `subject` 与 `labels.subject` 改为 `SubjectOptionService.activeSubjects()` 动态生成，其余枚举静态 |
| `demo/src/main/java/com/glean/task/CardAutoTask.java` | 新增：`@Scheduled(cron="0 30 4 * * *")`，`runOnce()` 可单测 |
| `demo/src/test/java/com/glean/task/CardAutoTaskTest.java` | 新增：三条判据（≥3 建卡 / 同日幂等 / 2 条不建卡） |

## 3. 判据逐条自证

### A127（0.4）
1. 带 `pageId` 追问后 `count(*) where page_id is not null` ≥ 2 → **2**（id 287 USER / 288 ASSISTANT，同 `session_id=266`，同 `page_id=781`）。
2. `GET /api/sessions/266/messages` 每条都带 `pageId` 键 → 探针断言「每条都带 pageId 键」PASS。
3. 老消息不受影响 → `page_id IS NULL` **287** 行，无写入异常。

### A128（0.3）
- 正常：`pageId=781` → SSE 200，首帧 `event:meta`，含 `event:done`。
- 页不存在：`pageId=999999999` → `404 GLEAN-2006`，`content-type: application/json`。
- 页非 parsed（`__empty` 造出的 `needs_review` 页）→ `400 GLEAN-2009`，`content-type: application/json`。
- 两处都在 SSE 首字节前，探针在 `Accept: text/event-stream` 下断言（不再出现 500 空体）。

### A129（0.1）
- ACTIVE：`subject = MATH,NETWORK,TESTSUB`，`labels.subject = MATH,NETWORK,TESTSUB`。
- DISABLED：`subject = MATH,NETWORK`，`labels.subject = MATH,NETWORK`。
- 其余枚举静态不变（`pageStatus` 仍含 `needs_review`）。
- 测试数据 `TESTSUB` 已删除，`subject` 表回到 `MATH`(10) / `NETWORK`(20)。

### A104（0.9）
- ① 3 条沉淀用户 → `count(*) where origin='AUTO'` = **1**。
- ② 同日再跑 → 仍 **1**（返回新增 0）。
- ③ 2 条沉淀用户 → **0**。
- 成员：`role='TYPICAL'` 1 条，取自最近一条 **confirmed** 沉淀；只有 pending 的用户不建卡。

## 4. 实现侧须知

1. `pageId` **双写**是契约要求（USER 与 ASSISTANT 同值）；未传 `pageId` 的追问仍可用（两行都为 NULL），与老客户端兼容。
2. A104 的 `AUTO` 是**落库持久**来源，与 `SUGGEST`（进程内 30 分钟建议指纹，重启即失效）语义不同，两者不得互推。
3. `CardAutoTask` 的判重是「当日（Asia/Shanghai）是否已有 `origin='AUTO'` 卡」，不是「当天首次运行」；因此同日重复触发（含手工重跑）都幂等。
4. 卡片标题为 `自动整理·MM-dd`，满足 `ux_card_user_title` 的用户内唯一约束；若用户手改标题后再到次日，会正常再建一张。
5. 观察（不在本轮范围）：`/api/meta/enums` 的 `solveState` 仍为五值、`gateRule` 仍为四值，与 v1.33 的 `invalid` 与新增闸门规则不完全同步 —— 建议下一轮作为独立条目确认后一起改（本轮只按 A129 改了 `subject`）。

## 5. 运行态

- 8080：`java -jar target\glean.jar --spring.profiles.active=local,local-fake`（后台 job），`Started GleanApplication in 7.577 seconds`。
- 8000：假上游 `node scripts/fake-upstream.mjs 8000`。
- 数据库：`demo-db` 15432，Flyway 已到 **v17**（`16 - message page id`、`17 - card origin auto` 各 `Successfully applied`）。
