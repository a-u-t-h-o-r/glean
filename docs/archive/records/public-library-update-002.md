# public-library-update-002 — M1 落地：可注入统计改按 D1 口径（assumed + verified）

> 版本：**v1.0**（2026-11-26）
> 触发：`docs/agent-todos-014.md:99`（M1，公共库维护者）+ §5.3 精确改法；上游裁定 `docs/agent-todos-013.md` §3-D1 / §6.6（注入取数 = `assumed + verified`，与后端 `PublicQuestionMapper.java:25` 一致）
> 规则：本文只补不改。本文列出的旧表述现按本文读；旧文档正文保持原样。

---

## 0. 做了什么

一个文件、两行，纯报表口径，**不改任何检查逻辑**：

| 位置 | 改前 | 改后 |
|---|---|---|
| `docs/public-library/tools/verify.mjs:283` | `qs.filter((q) => q.method_md && q.method_md.trim() && JSON.parse(q.provenance).verifiedBy === 'verified')` | `qs.filter((q) => q.method_md && q.method_md.trim() && ['assumed', 'verified'].includes(JSON.parse(q.provenance).verifiedBy))`（上移一行加注释「M1（D1 口径）：注入取数 = assumed + verified，与后端 PublicQuestionMapper.java:25 一致」） |
| `docs/public-library/tools/verify.mjs:284` | 「可注入（方法非空且 verified）」 | 「可注入（方法非空且 assumed/verified）」 |

**明确没动**（按 M1 的「两处不要动」）：

- 检查 ⑨（`:250-264`）：判的是 `method_md` 非空且 ≤300 字、`pitfalls_md` ≤120 字，与 `verifiedBy` 无关，改了就是改坏判据。
- 检查 ④（`:118-130`）：判 provenance 五键齐全且 `verifiedBy ∈ {assumed, verified}`，本来就对。
- 其余 ①–③、⑤–⑧ 与「附加」一字未动；`build*.mjs`、数据模块、CSV、V5、增量 SQL 全部未动（无需重跑 build）。

---

## 1. 验收（判据原文 + 实测）

判据（`docs/agent-todos-014.md:99`）：汇总行 `:284` 打印「可注入（方法非空且 assumed/verified）**40/40**」，10 项检查仍全 PASS，退出码 0。

实测 `node docs/public-library/tools/verify.mjs`：

```
PASS  [④] provenance 五键齐全、source/verifiedBy 必填、无遗留 pending
      40 题 provenance 齐全，verifiedBy 分布 {assumed:40}，无遗留 pending，涉及 36 个不同出处
PASS  [⑨] method_md 非空且 ≤300 字、pitfalls_md ≤120 字（方法层可注入性）
      40/40 题 method_md 非空且 ≤300 字，覆盖 20/20 个 level-3 点；pitfalls_md 全部非空且 ≤120 字

知识点 32 行（章 3 / 节 9 / 点 20），题 40 道，边 11 条，出处 36 处
成熟度（≥1 道可迁移标杆题的 level-3 点占比）= 20/20 = 100.0%
复核状态 = 推定(assumed) 40/40（100.0%）｜已签字(verified) 0/40
未复核占比（assumed / 全部）= 40/40 = 100.0%（无遗留 pending）
方法层：method_md 非空 40/40（100.0%），覆盖 20/20 个 level-3 点｜可注入（方法非空且 assumed/verified）40/40
结果：10/10 项通过
exit=0
```

- `结果：10/10 项通过`，`exit=0`（`process.exitCode` 路径未变）。
- 可注入从 `0/40` 变 `40/40`，其余数字（32/40/11/36、20/20、assumed 40、verified 0）全部不变。符合预期：只改统计口径，不改数据、不改判据。

---

## 2. 本文取代的旧表述

| 旧文位置 | 旧写法 | 现读作 |
|---|---|---|
| `docs/public-library-methods-001.md:15` | 可注入（`verifiedBy='verified'`）**0/40 = 0.0%** | 按 D1 口径：`method_md` 非空且 `verifiedBy ∈ {assumed, verified}` = **40/40 = 100.0%**；「0/40」反映的是旧报表口径，不是方法层缺口 |
| `docs/public-library-methods-001.md:22` | 「当前仍一条都注入不了……只取 `verified`」 | 现口径为 `assumed + verified`，故方法层**全部可注入**；`verified` 仍为 0/40 只影响「是否已签字」，不阻塞注入 |
| `docs/public-library-methods-001.md:43` | 「真正低于 50% 的是『可注入率』」 | 按 D1 口径可注入率 = 100%，不存在该缺口 |
| `docs/public-library-methods-001.md:170` | 自检行尾 `可注入（方法非空且 verified）0/40` | 现输出 `可注入（方法非空且 assumed/verified）40/40`（文案与数字均已改） |
| `docs/public-library-methods-001.md:183`、`:215` | 「§2.2 只取 verified」「§7 的 0/40 何时变成可注入」 | 取数口径由 `agent-todos-013` §3-D1 裁定为 `assumed + verified`；Q-03（教材出处判据）仍影响 `assumed → verified` 的**签字进度**，但不再影响「能不能注入」 |
| `docs/public-library-spec.md:224` | 「⑨ 的统计会常年显示 0%，须改为按 D1 计数」 | 已改（本文件 §0） |
| `docs/method-layer-injection-001.md:54`、`:142` | 「只取 `verified`；`assumed` 待 B2 复核后再放开」 | 由 `agent-todos-013` §3-D1 覆盖：`assumed` 与 `verified` 均可注入 |

`docs/agent-todos-013.md:19`、`:65`、`docs/agent-todos-014.md` 中描述「可注入 0%」的现状行，同样按本节读作历史上的旧口径。

---

## 3. 结论与后续

- 方法层现状：**40/40 题有方法、20/20 个 level-3 点覆盖、可注入 40/40（100%）**。数据侧对 A60 注入不需要再补料。
- 与签字相关的仍是 `verified` 0/40（卡 Q-03 的出处判据），但它**不再**是可注入性的前置条件；按现状即可注入。
- 本轮未新增/删除题目，`public_questions.csv`、`knowledge_points.csv`、`V5__seed_public.sql`、`sql/methods-update-001.generated.sql`、`review-packet.md` 全部未变（未跑 build，无重生成）。

---

## 4. 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-11-26 | 首版：M1 两行改动 + 验收输出（10/10、exit 0、可注入 40/40）+ 取代 `methods-001` §0/§6/§7 与 `spec.md:224`、`method-layer-injection-001.md:54/:142` 的旧口径表述 |
