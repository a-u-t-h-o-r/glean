# backend-todos-027-impl-001 — A124 裁决与 A125 确认

> 日期：2026-11-28｜契约基线：api-spec **v1.30**｜本轮后端**零代码改动**
> 依据：`docs/agent-todos-027.md` §3（后端待办只有 A124/A125）、§4（环境纪律）

## 1. A124 裁决：**不落表**

所有者 2026-11-28 裁决：**不为 `card.origin=SUGGEST` 建表**。

结论与后果（与契约 v1.30 §3.11 的记载一致，不是缺陷）：

- `SUGGEST` 由 `demo/src/main/java/com/glean/service/CardSuggestionMemory.java` 的进程内指纹判定（TTL 30 分钟、命中即消费、最多 8 条/用户）；
- **进程重启后**，同一次 `POST /api/cards/suggest` 之后的建卡会降级为 `MANUAL`（若带 `sedimentIds` 则为 `SEDIMENT`）；
- 因此 `card.origin` 的 `SUGGEST` 只用于「本次会话内即时采纳」的标记，**不能**用作跨重启的推荐采纳率统计；
- 若后续产品要做采纳率，则必须落表（新增迁移号从 **V16** 起）+ 配套过期清理任务，届时单开一版，不在本轮。

本轮未新增迁移、未新增表、未改 `CardService`/`CardSuggestionMemory` 一行。

## 2. A125 确认：不做二次清洗

所有者口径：`short_answer` 遇到 `$` / `\$` / LaTeX 一律**原样保存**，不做二次清洗或再抽取。核对结果：

- `demo/src/main/java/com/glean/common/util/ShortAnswerExtractor.java:81-88` 的 `clean(...)` 只做三件事：去掉行首 Markdown 标记（`-`/`>`/`*`）、去掉 `**`/`__` 强调符、`trim()`；
- **没有任何**针对 `$`、`\$`、`\\`、LaTeX 命令的替换或剥离；
- `stripChoicePrefix(...)`（:92-105）只在选择题场景去掉「选 X：」前缀，冒号后的选项原文（含 `$...$`）逐字保留；
- 长度判据是 `MAX_LENGTH=200` 的**字符数**（不是去符号后的长度），超长直接返回 null（不猜、不截断）。

结论：**A125 无需改代码**，当前实现已符合该口径；未新增测试（口径是「不改行为」，加测试只会把「原样保存」重复固化）。

## 3. 测试基线与环境纪律

- 测试基线以 **22:14 批为准：`Tests run: 74, Failures: 0, Errors: 0, Skipped: 11`**；
- `demo/target/surefire-reports/` 里 16:14 的 `DebugGateProbe*` 报告属**已删除类的残留文件**（`mvn clean` 之前的产物），不计入本轮结果；
- 环境纪律核对（本轮实测）：
  - 8080 监听 pid `11452`，`StartTime = 2026-11-28 22:02:46`；
  - 最新编译产物 `demo/target/classes/com/glean/**/*.class` 最新写于 `22:01:19`，`demo/target/glean.jar` = `50,742,834 B`；
  - **进程启动时间晚于构建时间** → 8080 跑的是当前代码，前面几轮的活体验收结论成立；
- 探针提醒：任何 `POST /api/pages` 调用（脚本/curl/联调）必须带合法 `Idempotency-Key`，否则稳定 `400 GLEAN-9001`。本轮三个探针（`round030-r026.mjs`、`smoke-m1.mjs`、`smoke-m1-edge.mjs`）都已带。

## 4. 运行态

- 8080：`--spring.profiles.active=local,local-fake`（后台 job `pwsh-052556d699bd4dd8`），schema **v15**
- 8000：假上游（`demo/scripts/fake-upstream.mjs`）
- `demo-db`（15432）：healthy
