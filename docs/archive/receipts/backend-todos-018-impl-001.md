# backend-todos-018 实施记录 001（A70：测试库隔离）

> 版本：v1.0（2026-11-27）｜对应待办：`docs/agent-todos-018.md` §1（A70）｜契约基线：api-spec v1.20（无契约改动）
> 结论：**A70 完成**。`GLEAN_DB_TESTS=true` 时测试上下文连的是独立库 **`glean_test`**，开发库 `glean` 在测试前后**逐项不变**（§3）。配置文件**一个字都没改**。

---

## 1. 做法（为什么不是 `src/test/resources/application-local.yml`）

待办给了两条路：① `src/test/resources/application-local.yml` 覆盖数据源；② `@DynamicPropertySource`。我选了 ②，理由是踩过 ① 的坑：

- Spring 的 config data 对**同一个文件名**只取 classpath 上第一个命中项。把 `application-local.yml` 放进 `src/test/resources` 会把主配置里那个文件**整份盖掉**（`glean.jwt.secret`、`glean.ai.*`、hikari 池等全丢），进而触发「secret 不足 32 字节」之类的启动失败。
- 换成 `src/test/resources/application.yml` 也不行：它会被 `application-local.yml`（profile 级）反压回去，库名又变回 `glean`。
- 结论：不动任何 `application*.yml`，用 `@DynamicPropertySource` **只覆盖 `spring.datasource.url` 一个键**。

改动清单：

| 文件 | 改动 |
|---|---|
| `demo/src/test/java/com/glean/TestDatabaseSupport.java`（新增） | 抽象基类：`@DynamicPropertySource static void datasourceForTests(...)` 把 `spring.datasource.url` 指到 `jdbc:postgresql://{TEST_DB_HOST:-DB_HOST:-127.0.0.1}:{TEST_DB_PORT:-DB_PORT:-15432}/glean_test`；常量 `TEST_DB_NAME = "glean_test"` |
| `demo/src/test/java/com/glean/job/RetentionTaskTest.java` | 类声明 `extends TestDatabaseSupport` + import |
| `demo/src/test/java/com/glean/m2/MethodRetrievalTest.java` | 同上 |
| `demo/src/test/java/com/glean/m2/VectorRoundTripTest.java` | 同上 |
| `demo/src/test/java/com/glean/m2/RecomputeGateTest.java` | 同上（它会写 `sediment.status`/`gate_report`，理应一起隔离） |
| `demo/src/main/resources/application.yml`、`application-local.yml`、`application-local-fake.yml` | **未改**（`application-local.yml` 的 SHA256 `2DD261140EE6043E105A87B96725B77A3432846326A8185996CE1D9EFD297E90`，仍是联调用的 `glean` 库） |

`EscapeHatchRealDataTest` 自 A69 起已改成纯内联样本、不启动 Spring，故不需要继承。

---

## 2. 首次跑之前怎么建库（只需一次）

```powershell
docker exec demo-db psql -U glean -d postgres -c "CREATE DATABASE glean_test OWNER glean"
```

- 想从头再来（Flyway 重新从 V1 跑到最新）：`DROP DATABASE glean_test;` 再执行上面那行，下一次 `mvnw -B test` 会自动建表 + 灌公共库种子（V5 的 32 知识点 / 40 题、V8 的方法字段）。
- 连接参数可用 `TEST_DB_HOST` / `TEST_DB_PORT` 覆盖；缺省回落到 `DB_HOST` / `DB_PORT`（本地 compose 是 `127.0.0.1:15432`）。
- 用户名/密码仍沿用主配置的 `${DB_USER:glean}` / `${DB_PASSWORD:glean}`，不额外引入新配置项。

---

## 3. 判据（两条都给数字）

### 判据 1：`GLEAN_DB_TESTS=true mvnw -B test` 全绿

```
$env:GLEAN_DB_TESTS='true'; .\mvnw.cmd -B test
2026-11-27T19:17:43 INFO o.f.core.internal.command.DbMigrate : Successfully applied 10 migrations to schema "public", now at version v10
[INFO] Tests run: 47, Failures: 0, Errors: 0, Skipped: 2
[INFO] BUILD SUCCESS    (EXIT=0)
```

`Skipped: 2` = `RecomputeGateTest`（`-Dglean.recompute=true` 门控）+ `VectorRoundTripTest.embeddingRealUpstreamReturns1024`（`BAILIAN_API_KEY` 门控）。
默认路径（不设 `GLEAN_DB_TESTS`）复跑：`Tests run: 47, Failures: 0, Errors: 0, Skipped: 11`、`BUILD SUCCESS`、`EXIT=0` —— 未因本轮改动退化。

### 判据 2：开发库 `glean` 在测试前后不变

| 指标 | 测试前 | 测试后 |
|---|---|---|
| `select count(*) from sediment` | **87** | **87** |
| `select max(version::int) from flyway_schema_history` | **10** | **10** |
| `flyway_schema_history` 行数 | **10** | **10** |
| `max(installed_on)` | `2026-11-27 18:58:13.148401`（A67 那次） | 同上（**没有新迁移记录**） |
| `sediment_id_seq.last_value` | 132 | 132 |

### 反向证据：写入确实落在了 `glean_test`

只证明「开发库没变」还不够，还要证明测试是真的跑了、只是跑在别处：

```
glean_test:
  flyway_schema_history  版本 1..10，共 10 行，max=10
  knowledge_point        32 行（V5 种子）
  public_question        40 行
  sediment_id_seq        3   ← VectorRoundTripTest 插入过 3 条（用例结束时自清）
  page_id_seq            3   ← RetentionTaskTest 插入过 3 个 page
  app_user               1 行（RetentionTaskTest 留下的测试用户）
  sediment               0 行（用例自清后）
```

也就是说：同一批 47 条测试里，凡写库的用例都落在 `glean_test`，开发库 `glean` 的计数、序列与迁移记录全都没动。

---

## 4. 影响面与后续

- **默认路径不受影响**：不设 `GLEAN_DB_TESTS` 时 4 个真库类照旧整体跳过（A69 的门控还在），`glean_test` 不会被连接。
- **`RecomputeGateTest` 也隔离了**：它是「一次性重算」工具（`-Dglean.recompute=true`），本轮把它一起指到 `glean_test`，避免误伤开发库。要重算真实数据时，请显式设 `DB_NAME=glean` 或用 `TEST_DB_*` 指回开发库，并在跑之前自己确认（这类一次性写库动作不该是默认行为）。
- **仍共用的一处**：上传目录 `glean.upload.dir` 默认 `./data/upload`，测试与开发共用磁盘目录（`RetentionTaskTest` 用自己的文件并在 `@AfterEach` 清理）。数据库之外的文件隔离不在 A70 判据内，如需要可以后续用 `GLEAN_UPLOAD_DIR` + 测试覆盖再做一层；本轮刻意没有扩大范围。
- 口径 59 落地情况：会让 Spring 启动的测试（含 Flyway、`@Scheduled` 兜底扫描）现在全部指向 `glean_test`，测试跑出来的迁移记录不再出现在开发库上。

---

## 5. 运行态（交付时）

- 8080：`--spring.profiles.active=local,local-fake`（后台 job），连的仍是开发库 `glean`（`application-local.yml` 未改）。
- 8000：`node demo/scripts/fake-upstream.mjs 8000`（普通模式，后台 job）。
- `demo-db`（15432）：`glean`（开发）+ `glean_test`（测试，本轮新建）。
