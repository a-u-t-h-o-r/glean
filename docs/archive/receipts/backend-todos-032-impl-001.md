# backend-todos-032-impl-001 — A130：`/api/meta/enums` 与契约 §4.1 对齐

> 日期：2026-11-29｜对应派发：`docs/agent-todos-032.md` §2（A130）｜契约基线：api-spec **v1.34**
> 本文只记录本轮改动与证据，不改动任何既有文档。

---

## 1. 结论先行

| # | 要求 | 结果 | 证据 |
|---|---|---|---|
| ① | `solveState` 补齐 `invalid`（六值） | ✅ | 线上 `solveState` 长度 **6**：`pending,running,done,skipped,failed,invalid` |
| ② | `gateRule` 补齐八字 | ✅ | 线上 `gateRule` 长度 **8**：`confidence,solutionDepth,methodPresent,errorCauseEvidence,solvability,answerUniqueness,answerOptionConsistency,noSolutionClaim` |
| ③ | 删掉静态表里被 `putIfAbsent` 覆盖的 `subject` 死代码 | ✅（A129 时已删，本轮复核） | `MetaController.java` 里 `"subject"` 只剩两处**动态**写入：`:74` `body.put("subject", …)`、`:82` `labels.put("subject", …)` |
| ④ | 加「从 `docs/api-spec.md` §4.1 解析期望集合并比对」的用例 | ✅ | `demo/src/test/java/com/glean/m2/EnumContractTest.java`，`Tests run: 1, Failures: 0, Errors: 0, Skipped: 0`（**Skipped=0** 说明真的解析并比对了契约，而不是走「文件缺失即跳过」） |
| ⑤ | `mvnw -B test` 通过，并写明是否开 `GLEAN_DB_TESTS` | ✅ | `Tests run: 79, Failures: 0, Errors: 0, Skipped: 12`，**未开** `GLEAN_DB_TESTS`（12 条依赖真库/真 Key 的用例按门控跳过） |

---

## 2. 改动文件

| 文件 | 改动 |
|---|---|
| `demo/src/main/java/com/glean/controller/MetaController.java` | `ENUMS` 的 `solveState` 由 5 值补 **`invalid`**（`:38-39`）；`gateRule` 由 4 值补到 **8 值**（`:51-53`）；两处都加了注释指向 api-spec §4.1 / v1.34 |
| `demo/src/test/java/com/glean/m2/EnumContractTest.java`（新增，约 190 行） | 契约驱动的枚举一致性用例（见 §3） |

`subject` 与 `labels.subject` 不在此次改动范围内：A129 之后已由 `SubjectOptionService.activeSubjects()`（ACTIVE + `sortOrder`）动态生成，静态表里不存在重复项。

---

## 3. 契约比对用例怎么工作

1. **定位契约**：从 `System.getProperty("user.dir")` 向上最多 6 层找 `docs/api-spec.md`；找不到就 `Assumptions.assumeTrue(false, …)` → **跳过而不是失败**（CI 未挂 `docs/` 时不误报）。
2. **解析 §4.1**：从 `### 4.1` 行到 `### 4.2` 行之间，用 `TABLE_ROW`（``^\|\s*`([A-Za-z]+)`\s*\|(.+?)\|.*$``）取「枚举名 → 第二列的反引号字面量」，用 `LITERAL`（`^[A-Za-z][A-Za-z0-9_]*$|^\d$`）过滤掉字段名/枚举名/带空格的说明短语。
3. **比对**：`/enums` 也暴露的枚举逐一 `containsExactlyElementsOf`；§4.1 里有但 `/enums` 不暴露的（`mastery`、`relation`）跳过，但要求**至少比对到 5 个**，防止解析失效却静默通过。
4. **`gateRule` 单独解析**：它不在 §4.1 表格里，而在 §3.7 的 `gate_report` 行「`rule` 有八个取值」处；用例从含「八个取值」的那句取前 8 个反引号字面量，再与 `/enums` 完全一致比对。
5. **不碰数据库**：控制器用 `new SubjectOptionService(null, null) { activeSubjects() → MATH/NETWORK }` 桩装配，避免真库依赖。

---

## 4. 线上证据（`--spring.profiles.active=local,local-fake`，pid 22512，8.556 s 启动）

```text
$ node -e "…fetch('/api/meta/enums')…"
solveState 6 pending,running,done,skipped,failed,invalid
gateRule   8 confidence,solutionDepth,methodPresent,errorCauseEvidence,solvability,answerUniqueness,answerOptionConsistency,noSolutionClaim
labels.subject {"MATH":"数学","NETWORK":"计算机网络"}
```

`labels.subject` 仍与词表同源（`SubjectOptionService`），未退回静态表。

---

## 5. 环境与回归

- 编译：`mvnw -B -q -DskipTests compile` → `EXIT=0`
- 用例：`mvnw -B test -Dtest=EnumContractTest` → `1 / 0 / 0 / 0`
- 全量：`mvnw -B test`（**`GLEAN_DB_TESTS` 未开**）→ `79 / 0 / 0 / 12 skipped`、`BUILD SUCCESS`
- 打包：`taskkill /PID 7404 /F` → `mvnw -B -DskipTests package` → `target/glean.jar` **50,750,874 B**

---

## 6. 注意事项

1. **报测试数字必须带 `GLEAN_DB_TESTS` 状态**（todos-032 §1-1 裁定）：`79/0/0/12`（未开）与 `79/0/0/1`（开）是两套口径，混用会被当成回归。
2. 契约若再改 §4.1，本用例会自动失败并打印差异 —— 正常流程是「契约先行，代码跟随」，不要反过来改断言。
3. `EnumContractTest` 只校验**枚举集合**，不校验顺序之外的语义；`gateRule` 的常驻/可选分组（前 4 / 后 4）由 §3.7 说明承载，代码里保持契约顺序。
