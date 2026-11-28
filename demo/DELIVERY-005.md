# DELIVERY-005（M1 补丁：超限页 detectNote 丢失 + 页面转 parsed 后遗留旧提示）

- 日期：2026-11-21
- 触发：真上游实验 `docs/backend-ai-probe-003/004` 用真实试卷图 `img_3.png`（5 选择 + 10 填空 = 15 题）打真 qwen3-vl-plus，发现 M1 的两处语义缺陷
- 不新增任何接口/字段/枚举/配置项，契约（api-spec v1.5）零改动

## 1. 修了什么

### 缺陷 A：`GLEAN-2005` 分支在真实模型下不可达

- 文件：`demo/src/main/java/com/glean/service/PageService.java`
- 原因：P1 提示词要求「一页超 10 题时**只输出前 10 题**」，模型照做后 `questions.size()` 恒 ≤ 10，而 `planFromSplit` 只在 `size() > max` 时才走 `needs_review`；模型自报的 `detectNote` 在这一支被丢弃 → 15 题页面静默变成「干净 10 题 parsed」。
- 修法：新增 `NOTE_TOO_MANY_CAPTURE = ^已识别 (\d+) 题，超过 10 题上限，请框选前 10 题$`，在 1..max 分支里读模型的 `detectNote`：
  - 匹配且 `N > 10` → 原文保留 + `status=needs_review`；
  - 匹配但 `N ≤ 10` → 回落 §7.2.1 兜底句 `已识别 10 题以上，超过 10 题上限，请框选前 10 题` + `needs_review`；
  - 其它 / 为空 → 维持 `parsed` + `null`（≤10 题正常页行为不变）。

### 缺陷 B：页面转 `parsed` 后 `detect_note` 仍是旧提示

- 文件：同上，`applyQuestionCount`
- 原因：MyBatis-Plus 的 `updateById` 默认跳过 null 字段，`page.setDetectNote(null)` 不会落库 → 页级 crop 补题后 `status=parsed` 但 `detectNote` 还挂着「已识别 15 题…」，前端会一直显示告警。
- 修法：改用 `LambdaUpdateWrapper` 显式 `.set(Page::getDetectNote, detectNote)`（null 也写），一次 update 同时落 `question_count` / `status` / `detect_note`。

## 2. 回归证据（真上游，端口 8081，vision 用真 `qwen3-vl-plus`）

脚本：`demo/.tmp/exp/regress-004.mjs`，图：`demo/scripts/fixtures/img_3.png`

```
create -> 201
{ "status": "needs_review", "questionCount": 10,
  "detectNote": "已识别 15 题，超过 10 题上限，请框选前 10 题",
  "questions": 10,
  "firstStem": "1. VLAN的主要作用有（ ）。 A. 保证网络安全 B. 抑制广播风暴 C. 简化网络管理 D. 提高网络设计灵活性" }

crop -> 201（createSource=MANUAL_CROP，orderIndex=10）
get page -> 200 status=parsed count=11 note=null
== ALL PASS ==
```

要点：

1. 真实模型这次自报 `{N}=15`（与实际题数一致），按契约原文保留并转 `needs_review`；
2. 补题成功后页转 `parsed`、`questionCount=11`、`detectNote` **被正确清空**（修复前是 `已识别 15 题…` 残留）；
3. 同一张图第一次跑（改动前）是 `status=parsed / questionCount=10 / detectNote=null` —— 正是缺陷 A 的现场。

## 3. 全量回归（打包后同一份 `target/glean.jar`）

| 项 | 结果 |
| --- | --- |
| `.\mvnw.cmd -B -DskipTests package` | BUILD SUCCESS |
| `.\mvnw.cmd -B test` | Tests run: 17, Failures: 0, Errors: 0 |
| `node demo/scripts/smoke-m1.mjs` | **85/85 通过**（含 `__toomany` 12 题 → needs_review + §7.2.1 文案） |
| `node demo/scripts/smoke-m1-edge.mjs` | **27/27 通过** |
| 真上游专项 `regress-004.mjs` | **ALL PASS**（见上） |

## 4. 过程中的两个环境事实（记录备查）

1. **`qwen-vl-max` 在本账号下不存在**：`application.yml`/`application-local.yml` 里仍是文档默认的 `qwen-vl-max`，直连真上游返回 `Model not exist`（`model_not_found`）。本次回归用环境变量覆盖 `GLEAN_AI_BAILIAN_VISION_MODEL=qwen3-vl-plus` 跑通——**yml 里的模型名仍未改**，属 M2 待落的配置项（同批还有 `deepseek-flash`、`qwen3.7-text-embedding`、thinking disabled、embedding 20 条分批）。
2. 重新打包前必须先停掉占用 `target/glean.jar` 的实例，否则 `spring-boot-maven-plugin:repackage` 报 `Unable to rename 'glean.jar' to 'glean.jar.original'`（Windows 文件占用）。

## 5. 当前运行态

- `8080`：新 jar + `local` profile（vision 指向本地假上游 `127.0.0.1:8000`），供前端联调
- `8000`：`demo/scripts/fake-upstream.mjs`
- `8081`：本次回归实例，已关闭

## 6. 仍未闭合

- yml 里的模型名仍是文档旧值（等 M2 配置一次性替换）
- `max-edge-px` 仍无法用真实素材验证（现有三张图长边 926–1049，均 < 2000），当前保持 4000
