# Glean 后端实现说明书（backend-guide）

> 依赖契约版本：**api-spec v1.41（2026-12-03）**｜业务规则源：`PRD-产品功能蓝图.md` v1.1（只引章节号，不复述规则）
> 权威关系：字段名/类型/枚举/错误码/SSE 事件 → **`docs/api-spec.md` 逐字为准**；本文只约束「怎么实现」，冲突时以契约文档为准。
> 读者：后端实现者（1 人）。**全文零 TBD**，唯一未定项是「外部输入」（§5 环境变量表）。

## 1. 必读摘要与十条工程铁律

| 组件 | 版本 | 一句话 |
|---|---|---|
| Java | **21 (LTS)** | Boot 4 最低 17；21 才吃满虚拟线程与 record |
| Spring Boot | **4.1.x 最新 GA**（基线 4.1.0） | 4.2 仍 RC，不上；只跟 patch，改 parent/BOM 一行 |
| Spring Security | **7.x**（BOM） | DSL 变更见 §19.2 |
| Tomcat / Jackson | **11** / **3.0**（BOM） | Jackson 包名 `tools.jackson.*`，注解仍在 `com.fasterxml.jackson.annotation` |
| MyBatis-Plus | **3.5.18** | 坐标必须是 `mybatis-plus-spring-boot4-starter` |
| springdoc-openapi | **3.2.0** | 不用 Knife4j（无 Boot 4 artifact） |
| LangChain4j | **1.23.0** + **1.23.0-beta33** | 集成模块带 `-betaNN`，必须同 minor |
| PostgreSQL | **16 + pgvector** | `vector(1024)` + HNSW `vector_cosine_ops` |

**`mvnw` 用法**：`.\mvnw.cmd -DskipTests package`（PowerShell）/ `./mvnw -DskipTests package`（bash）/ `./mvnw test` / `./mvnw spring-boot:run -Dspring-boot.run.profiles=local`。本机**不装 Maven**，只用 start.spring.io 生成的 wrapper（`distributionUrl` 固定 Maven 3.9.x，首次自动下载）。
**`JAVA_HOME`**：指向 JDK 安装目录**本身**（不是 `bin`），wrapper 用 `$JAVA_HOME/bin/java`；`java -version` 必须 21；路径不得含空格（`D:\dev\jdk-21`）。
**契约纪律**：枚举字面量、错误码、SSE 事件名与载荷键**逐字照抄**；认为契约有误**不改**，在交付说明写 `CONTRACT-ISSUE: <端点/字段> <理由>` 由维护者升版（api-spec §1）。

**十条工程铁律**：① DTO 字段与契约响应示例一一对应，`null` 也下发（`default-property-inclusion=always`）｜② 按 id 取资源一律带 `user_id` 条件，越权 `GLEAN-1006`｜③ 失败只有 `{code,message,details,traceId}`，禁裸 500 文本｜④ 分页 1-based，`size≤100`，恒返 `{items,page,size,total,hasNext}`｜⑤ 写接口幂等或可安全重试｜⑥ 每次模型调用必写 `llm_call_log`（含失败）｜⑦ 降级不报错（拆题失败→`needs_review`，embedding 缺→空数组）｜⑧ 三个状态机只在 Service 推进，Mapper 不得直接改状态列｜⑨ SSE 首字节前用 HTTP 4xx、之后发 `error` 事件，`finally` 必清理残留 `running`/`streaming`｜⑩ 时间一律 `timestamptz` + `OffsetDateTime`，JSON 秒精度带偏移。

## 2. 版本锁定表

> 「BOM」= 由 `spring-boot-dependencies`（4.1.x，基线 4.1.0）管理，**禁止**手写版本号；其余必须在 `<properties>` 集中定义。选版基线：`4.1.0` 是本设计定稿时的 GA 版本，若已有更高 patch，只改 parent/BOM 版本，其余不动。

| groupId:artifactId | 版本 | 为什么选它 / 为什么不选替代 |
|---|---|---|
| `org.springframework.boot:spring-boot-starter-web` | BOM | 内嵌 Tomcat 11 + Spring MVC，`SseEmitter` 在此。不用 `-webflux`：与阻塞 JDBC 混用会把线程模型搞复杂，同步栈够用 |
| `...:spring-boot-starter-validation` | BOM | `@Valid` → `MethodArgumentNotValidException` → `GLEAN-9001` 的 `details.fields`；手写校验会让错误包不统一 |
| `...:spring-boot-starter-security` | BOM（Security 7） | 无状态 JWT 链与 401/403 定制。不用自写拦截器：越权/CSRF/CORS 边界全靠自觉 |
| `com.baomidou:mybatis-plus-spring-boot4-starter` | **3.5.18** | Boot 4 专用 starter，其 pom 已 import `spring-boot-dependencies:4.1.0`。`mybatis-plus-boot-starter` 绑定 Boot 3 的 `spring.factories`，Boot 4 下自动配置静默失效 |
| `com.baomidou:mybatis-plus-jsqlparser` | **3.5.18** | 3.5.9 起 `PaginationInnerInterceptor` 拆到此模块，缺它分页抛 `NoClassDefFoundError` |
| `org.postgresql:postgresql` | BOM | `PGobject` 是 pgvector 写入的官方姿势。不换 MySQL：无 pgvector/部分唯一索引/`jsonb` |
| `org.flywaydb:flyway-core` + `flyway-database-postgresql` | BOM（Flyway 11） | 启动即迁移、可回放可评审；方言包是 10+ 必备。不用 `spring.sql.init`：无版本管理 |
| `org.springdoc:springdoc-openapi-starter-webmvc-ui` | **3.2.0** | 3.x 专配 Boot 4 / Framework 7。Knife4j 停更于 4.5.0（2024-01）、无 Boot 4 artifact；springfox 早已停更 |
| `dev.langchain4j:langchain4j` | **1.23.0** | `ChatModel`/`StreamingChatModel`/`EmbeddingModel` 与 `PromptTemplate`。自搓 HTTP 要重写超时重试与用量统计 |
| `dev.langchain4j:langchain4j-open-ai` | **1.23.0** | 三模型全是 OpenAI 兼容协议，一个工厂出四个 bean。多厂商 SDK 要在 key/baseUrl/计费口径三处维护 |
| `dev.langchain4j:langchain4j-pgvector` | **1.23.0-beta33** | 与「PG + pgvector」存储一致。**不用** `langchain4j-spring-boot-starter`：Boot 4 适配滞后，且与 Security 7 抢 `ObjectMapper` |
| `com.nimbusds:nimbus-jose-jwt` | BOM | 纯 JOSE 实现 HS256，零 Jackson 依赖。`jjwt:jjwt-jackson` 绑定 Jackson **2** 的 `com.fasterxml`，与 Boot 4 的 Jackson 3 并存会带进两套 databind |
| `com.github.ben-manes.caffeine:caffeine` | BOM | 限流滑窗与短 TTL 缓存（api-spec §2.8）。2C4G 不为限流加 Redis |
| `org.projectlombok:lombok`（optional） | BOM | 减样板；团队禁用可整体去掉，不影响架构 |
| `...:spring-boot-starter-test` / `org.testcontainers:postgresql`+`junit-jupiter` | BOM | JUnit5+MockMvc+AssertJ；集成测试起真 pgvector（H2 无 `vector`/`jsonb`/部分唯一索引，测不出真问题） |

## 3. Maven `pom.xml` 关键片段

```xml
<properties>
  <java.version>21</java.version>
  <mybatis-plus.version>3.5.18</mybatis-plus.version>
  <springdoc.version>3.2.0</springdoc.version>
  <langchain4j.version>1.23.0</langchain4j.version>
  <langchain4j.integration.version>1.23.0-beta33</langchain4j.integration.version>
</properties>
<!-- 只列需要显式版本的依赖；BOM 管理的 starter 一律不写 <version>（全文见 §2） -->
<dependency><groupId>com.baomidou</groupId><artifactId>mybatis-plus-spring-boot4-starter</artifactId><version>${mybatis-plus.version}</version></dependency>
<dependency><groupId>com.baomidou</groupId><artifactId>mybatis-plus-jsqlparser</artifactId><version>${mybatis-plus.version}</version></dependency>
<dependency><groupId>org.springdoc</groupId><artifactId>springdoc-openapi-starter-webmvc-ui</artifactId><version>${springdoc.version}</version></dependency>
<dependency><groupId>dev.langchain4j</groupId><artifactId>langchain4j</artifactId><version>${langchain4j.version}</version></dependency>
<dependency><groupId>dev.langchain4j</groupId><artifactId>langchain4j-open-ai</artifactId><version>${langchain4j.version}</version></dependency>
<dependency><groupId>dev.langchain4j</groupId><artifactId>langchain4j-pgvector</artifactId><version>${langchain4j.integration.version}</version></dependency>
```

```xml
<plugin>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-maven-plugin</artifactId>
  <configuration>
    <finalName>glean</finalName>   <!-- Dockerfile 的 COPY target/glean.jar 才不随版本变 -->
    <excludes><exclude><groupId>org.projectlombok</groupId><artifactId>lombok</artifactId></exclude></excludes>
  </configuration>
</plugin>
```

> 纪律：`<properties>` 之外禁止出现字面版本号。不要显式配 `maven-compiler-plugin`——Boot parent 已配 `--release 21` 与 `-parameters`（后者是 `#{userId}` 参数名映射的前提，关掉会全变 `arg0`）。

## 4. 工程目录结构

```
com.glean
├─ controller/ Auth Page Question Solve Session Sediment Library Card Review Public File Job Usage Trace Export Meta
├─ service/    接口 + impl/：事务边界·状态机·多表编排·降级决策
├─ domain/     entity/(19 表一对一) dto/ enums/(api-spec §4.1 全表)
├─ mapper/     MP Mapper；复杂 SQL 走 @Select（白名单见 §7）
├─ ai/         LlmConfig PromptRepository SplitOrchestrator SolveOrchestrator SedimentExtractor IntentRouter
├─ config/     Security Mybatis Jackson OpenApi Async Web GleanProperties
├─ common/     error/ web/ pgvector/ util/ ratelimit/
└─ job/        SedimentJobWorker RetentionJob ReviewRecalcJob CleanupJob
```

| 层 | 只做 | 禁止 |
|---|---|---|
| `controller` | 绑定与校验、取 `userId`、调 service、返 DTO | 写 SQL、调模型、推状态机 |
| `service` | 事务边界、状态机、多表编排、降级决策 | 碰 `HttpServletRequest`、拼 SQL 字符串 |
| `mapper` | 单表 CRUD（MP）+ 白名单原生 SQL | 业务判断、循环里调别的 mapper（N+1） |
| `ai` | 提示词、模型调用、JSON 契约、重试降级 | 直接写库（必须经 service） |
| `job` | 取任务 → 调 service → 回写状态 | 复制 service 业务逻辑 |

**状态机转移（只此三处，`Service` 内一次写完，禁止散落）**

| 状态列 | 合法转移 | 触发点 |
|---|---|---|
| `question.solve_state` | `pending→running→done`；`running→failed`；`pending→skipped` | solve 建流 / 流结束 / 断流 / skip |
| `sediment.status` | `draft→pending`（闸门未过）；`draft→confirmed`；`pending→confirmed` | 抽取完成 / 用户修正后再确认 |
| `async_job.status` | `queued→running→done`；`running→failed`；`failed→queued`（重试） | worker 取任务 / 完成 / 失败 |

**模块落点（PRD §4 的 M1–M15 在后端只映射到下列位置，新增逻辑必须落进已有格子）**

| PRD 模块 | 后端落点 | 关键表 |
|---|---|---|
| M1 账号与画像 | `AuthController`、`userService.updateProfile` | `app_user` |
| M2 发题与拆题 | `PageController`、`SplitOrchestrator` | `page`、`question` |
| M3 题目编辑 | `QuestionController`（merge/split/crop）＋ `PageController.crop`（`POST /api/pages/{pageId}/crop`，空页补题，api-spec §5.2 v1.2） | `question.merged_from` |
| M4 求解与讲解 | `SolveController`、`SolveOrchestrator` | `session`、`message` |
| M5 追问 | `chatService` + P3 提示词 | `message.parent_message_id` |
| M6 闸门与错因防护 | `GateService`、`sedimentService.patch` | `sediment.error_cause_source` |
| M7 沉淀确认 | `sedimentService.confirm` | `sediment.status` |
| M8 公共库与库树 | `LibraryController` + 递归 CTE | `public_question`、`knowledge_point` |
| M9 个人知识树 | `libraryService.tree`（派生计数） | `mastery`、`sediment` |
| M10 卡片 | `CardController` + `ux_card_user_title` | `card`、`card_sediment` |
| M11 复习 | `ReviewController`、Leitner 计算 | `review_item`、`review_record` |
| M12 掌握度 | `ReviewRecalcJob` | `mastery` |
| M13 追溯 | `TraceController`（`refs`/`quality`） | `message` |
| M14 原图与留存 | `RetentionJob`、`fileService` | `page.image_path` |
| M15 成本护栏 | `UsageController` + 告警打点 | `llm_call_log` |

## 5. 配置项清单

```yaml
server: { port: 8080, shutdown: graceful }
spring:
  datasource:
    url: jdbc:postgresql://${DB_HOST:localhost}:${DB_PORT:5432}/${DB_NAME:glean}
    username: ${DB_USER:glean}
    password: ${DB_PASSWORD:glean}
    hikari: { maximum-pool-size: 10, minimum-idle: 2, connection-timeout: 5000 }
  flyway: { enabled: true, locations: classpath:db/migration, baseline-on-migrate: true }
  servlet.multipart: { max-file-size: 10MB, max-request-size: 12MB }
  jackson:
    default-property-inclusion: always          # null 必须下发：键存在性即契约
    serialization: { write-dates-as-timestamps: false }
  threads.virtual.enabled: true
glean:
  jwt: { secret: ${JWT_SECRET}, issuer: glean, access-ttl: 2h, refresh-ttl: 14d, bcrypt-strength: 12 }
  upload:
    dir: ${GLEAN_UPLOAD_DIR:./data/upload}
    page-retention-days: 10        # 原图 10 天（PRD §4-M14）
    soft-delete-retention-days: 7  # 软删 7 天物理清除
    idempotency-retention-days: 30
    max-bytes: 10485760
    max-edge-px: 4000
  ai:
    deepseek: { base-url: https://api.deepseek.com/v1, api-key: ${DEEPSEEK_API_KEY},
                model: deepseek-chat, timeout: 60s }
    bailian:  { base-url: https://dashscope.aliyuncs.com/compatible-mode/v1,
                api-key: ${BAILIAN_API_KEY}, vision-model: qwen3-vl-plus,
                embedding-model: qwen3.7-text-embedding,
                embedding-dimension: 1024 }
    max-json-retries: 1
  gate: { min-confidence: 0.55, max-questions-per-page: 10, max-typical-per-card: 3 }
  sse: { timeout: 10m, heartbeat: 15s, max-concurrent-per-user: 1 }
  async: { core-pool-size: 2, max-pool-size: 4, queue-capacity: 50, max-retries: 2 }
  cost:
    warn-threshold-cny-per-user-day: 5.00
    price: { deepseek-in: 2.00, deepseek-out: 8.00, vision-in: 3.00, vision-out: 9.00, embedding: 0.70 }  # vision 两项原按 qwen-vl-max 填，已下架；切 qwen3-vl-plus 后按控制台现价校准
```

**环境变量 / 外部输入**

| 变量 | 必填 | 获取方式 |
|---|---|---|
| `DEEPSEEK_API_KEY` | ✓ | DeepSeek 开放平台 → API Keys，`sk-xxxxxxxx`（外部输入）。文本求解 `deepseek-chat` |
| `BAILIAN_API_KEY` | ✓ | 阿里云百炼控制台 → API-KEY，`sk-xxxxxxxx`（外部输入）。识图 `qwen3-vl-plus`（**`qwen-vl-max` 已下架，2026-11-20 实测控制台仅 `qwen3-vl-plus` 可选**）+ embedding **`qwen3.7-text-embedding`**（`text-embedding-v3` 属更早一代；可选维度 2560/2048/1536/**1024 默认**/768/512/256，本项目固定 **1024**；**单请求最多 20 条**，单行上限 128K token） |
| `JWT_SECRET` | ✓ | `openssl rand -base64 48`，≥32 字节；不得跨环境复用 |
| `GLEAN_UPLOAD_DIR` | ✓ | local=`./data/upload`；compose=`/data/upload`（挂卷） |
| `DB_HOST`/`DB_PORT`/`DB_NAME`/`DB_USER`/`DB_PASSWORD` | ✓ | local=localhost；compose=`db` |
| 公共库种子 | 后置 | PRD §7.3 T0/T1 知识点骨架 + 标杆题，以 `V5__seed_public.sql` 人工入库（外部输入；空库同样跑通，见 §9.5 降级） |

**profile 差异**

| 键 | `local` | `compose` |
|---|---|---|
| `spring.datasource.url` | `jdbc:postgresql://localhost:5432/glean` | `jdbc:postgresql://db:5432/glean` |
| `hikari.maximum-pool-size` | 10 | **4**（2C4G：PG 与 app 同机，池大互相拖） |
| `springdoc..swagger-ui.enabled` | true | **false**（文档仅内网 curl） |
| `logging.level.com.glean` | `debug` | `info`（`com.glean.ai` 仍 `debug`，提示词可追） |
| `logging.level.org.springframework.security` | `debug` | `warn` |
| Actuator | 不开 | `health,metrics,prometheus`，仅内网 |

**图片处理流水线（所有入口共用 `ImageUtil`，不允许各自实现）**：读字节 → 校验魔数（仅 JPEG/PNG/WebP，拒 GIF/BMP）→ `image_bytes` ≤ `max-bytes` → 按 EXIF `Orientation` 正向旋转 → 长边超 `max-edge-px` 等比缩到 4000 → 统一重编码 JPEG q85（**先转正再缩**，否则竖拍题会转错方向）→ `sha256` 存 `details.hash` 供前端去重 → 落盘 `{yyyyMM}/{pageId}.jpg`。落盘成功才建 `page` 行；文件写失败直接 `GLEAN-9002`，**不留半截行**。

## 6. 完整 DDL（19 张表）

> 规则：状态/枚举列一律 `varchar` + `CHECK`（**不用 PG enum 类型**，加值不必 `ALTER TYPE`）；时间一律 `timestamptz`；JSON 一律 `jsonb`。
> Flyway 划分：`V1__init_account.sql`（extension + 触发器函数 + 账号/幂等）、`V2__page_question.sql`、`V3__sediment_library.sql`、`V4__review_search.sql`（复习表 + HNSW + 触发器绑定）、`V5__seed_public.sql`（可选种子）。每文件一个事务，**禁止**回改已合并的 V 文件。

### 6.1 V1：扩展、`updated_at` 函数、账号与幂等

```sql
CREATE EXTENSION IF NOT EXISTS vector;
CREATE FUNCTION set_updated_at() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN NEW.updated_at = now(); RETURN NEW; END $$;
CREATE TABLE app_user (id bigserial PRIMARY KEY, username varchar(50) NOT NULL,
  password_hash varchar(100) NOT NULL, display_name varchar(50) NOT NULL, profile jsonb,
  profile_completed boolean NOT NULL DEFAULT false,
  created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now());
CREATE UNIQUE INDEX ux_app_user_username ON app_user (lower(username));
CREATE TABLE refresh_token (id bigserial PRIMARY KEY, user_id bigint NOT NULL REFERENCES app_user(id),
  token_hash varchar(64) NOT NULL, expires_at timestamptz NOT NULL, revoked_at timestamptz,
  rotated_from bigint, created_at timestamptz NOT NULL DEFAULT now());
CREATE UNIQUE INDEX ux_refresh_hash ON refresh_token (token_hash);
CREATE TABLE idempotency_record (key varchar(64) PRIMARY KEY, user_id bigint NOT NULL REFERENCES app_user(id),
  endpoint varchar(80) NOT NULL, response_json jsonb NOT NULL, status_code smallint NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now());
CREATE INDEX ix_idem_created ON idempotency_record (created_at);
```

### 6.2 V2：页、题、会话

```sql
CREATE TABLE page (id bigserial PRIMARY KEY, user_id bigint NOT NULL REFERENCES app_user(id),
  status varchar(20) NOT NULL CHECK (status IN ('parsed','needs_review')),
  source varchar(20) NOT NULL CHECK (source IN ('PASTE','UPLOAD','CAPTURE')),
  image_path varchar(300) NOT NULL, image_width int, image_height int, image_bytes int,
  question_count int NOT NULL DEFAULT 0, ocr_text text, detect_note text,
  created_at timestamptz NOT NULL DEFAULT now(), deleted_at timestamptz);
CREATE INDEX ix_page_user ON page (user_id, created_at DESC);
CREATE TABLE question (id bigserial PRIMARY KEY, page_id bigint NOT NULL REFERENCES page(id),
  user_id bigint NOT NULL REFERENCES app_user(id), order_index int NOT NULL,
  subject varchar(20) NOT NULL CHECK (subject IN ('MATH','NETWORK')),
  stem_md text NOT NULL, stem_blocks jsonb,
  solve_state varchar(20) NOT NULL DEFAULT 'pending'
    CHECK (solve_state IN ('pending','running','done','skipped','failed')),
  error_message text, merged_from jsonb,
  create_source varchar(20) NOT NULL CHECK (create_source IN ('AUTO_SPLIT','MANUAL_CROP','MANUAL_SPLIT')),
  deleted_at timestamptz, created_at timestamptz NOT NULL DEFAULT now());
CREATE UNIQUE INDEX ux_question_page_order ON question (page_id, order_index) WHERE deleted_at IS NULL;
CREATE INDEX ix_question_user ON question (user_id, solve_state, created_at DESC);
CREATE TABLE session (id bigserial PRIMARY KEY, user_id bigint NOT NULL REFERENCES app_user(id),
  question_id bigint REFERENCES question(id), title varchar(120),
  mode varchar(20) NOT NULL CHECK (mode IN ('SOLVE','FOLLOWUP','CHAT')),
  last_active_at timestamptz NOT NULL DEFAULT now(), archived_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now());
CREATE INDEX ix_session_user ON session (user_id, last_active_at DESC);
```

### 6.3 V2 续：消息、调用日志、异步任务

```sql
CREATE TABLE message (id bigserial PRIMARY KEY, session_id bigint NOT NULL REFERENCES session(id),
  parent_message_id bigint REFERENCES message(id),
  role varchar(12) NOT NULL CHECK (role IN ('USER','ASSISTANT','SYSTEM')),
  content_md text NOT NULL DEFAULT '', anchors jsonb, quality jsonb, refs jsonb,
  tokens_in int, tokens_out int, model varchar(60),
  status varchar(16) NOT NULL DEFAULT 'streaming' CHECK (status IN ('streaming','done','failed','clarify')),
  created_at timestamptz NOT NULL DEFAULT now());
CREATE INDEX ix_message_session ON message (session_id, id);
CREATE TABLE llm_call_log (id bigserial PRIMARY KEY, user_id bigint REFERENCES app_user(id),
  session_id bigint, message_id bigint,
  purpose varchar(20) NOT NULL
    CHECK (purpose IN ('VISION','SPLIT','SOLVE','FOLLOWUP','SEDIMENT','SELFCHECK','KEYWORD','EMBED')),
  provider varchar(20) NOT NULL CHECK (provider IN ('deepseek','bailian')),
  model varchar(60) NOT NULL, tokens_in int, tokens_out int, cost_cny numeric(10,4), latency_ms int,
  ok boolean NOT NULL, error_code varchar(40), created_at timestamptz NOT NULL DEFAULT now());
CREATE INDEX ix_llm_log_user_day ON llm_call_log (user_id, created_at DESC);
CREATE TABLE async_job (id bigserial PRIMARY KEY, user_id bigint NOT NULL REFERENCES app_user(id),
  type varchar(20) NOT NULL CHECK (type IN ('SEDIMENT_EXTRACT','EMBED_BACKFILL')),
  status varchar(16) NOT NULL DEFAULT 'queued' CHECK (status IN ('queued','running','done','failed')),
  payload jsonb, result jsonb, error_message text, attempts int NOT NULL DEFAULT 0,
  started_at timestamptz, finished_at timestamptz, created_at timestamptz NOT NULL DEFAULT now());
CREATE UNIQUE INDEX ux_async_job_active ON async_job (user_id, type, (payload->>'questionId'))
  WHERE status IN ('queued','running');
CREATE INDEX ix_async_job_scan ON async_job (status, created_at);
```

### 6.4 V3：沉淀与公共库

```sql
CREATE TABLE sediment (id bigserial PRIMARY KEY, user_id bigint NOT NULL REFERENCES app_user(id),
  question_id bigint REFERENCES question(id), session_id bigint REFERENCES session(id),
  message_id bigint REFERENCES message(id), subject varchar(20) NOT NULL CHECK (subject IN ('MATH','NETWORK')),
  stem_md text NOT NULL, solution_md text NOT NULL, final_answer text,
  method_md text, pitfalls_md text, error_cause_md text,
  error_cause_source varchar(20) NOT NULL DEFAULT 'SYSTEM_GUESS'
    CHECK (error_cause_source IN ('SYSTEM_GUESS','USER_EDIT')),
  knowledge_point_ids jsonb, gate_report jsonb,
  status varchar(16) NOT NULL DEFAULT 'draft' CHECK (status IN ('draft','pending','confirmed')),
  confidence numeric(3,2) CHECK (confidence BETWEEN 0 AND 1), embedding vector(1024),
  version int NOT NULL DEFAULT 0, deleted_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now());
CREATE UNIQUE INDEX ux_sediment_user_question ON sediment (user_id, question_id) WHERE deleted_at IS NULL;
CREATE INDEX ix_sediment_user_status ON sediment (user_id, status, created_at DESC);
CREATE INDEX ix_sediment_kp ON sediment USING gin (knowledge_point_ids jsonb_path_ops);
CREATE TABLE knowledge_point (id bigserial PRIMARY KEY, code varchar(60) NOT NULL UNIQUE,
  name varchar(120) NOT NULL, subject varchar(20) NOT NULL CHECK (subject IN ('MATH','NETWORK')),
  parent_id bigint REFERENCES knowledge_point(id), level smallint NOT NULL CHECK (level BETWEEN 1 AND 3),
  description_md text, aliases jsonb, is_active boolean NOT NULL DEFAULT true,
  created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now());
CREATE TABLE knowledge_point_edge (
  from_id bigint NOT NULL REFERENCES knowledge_point(id), to_id bigint NOT NULL REFERENCES knowledge_point(id),
  relation varchar(16) NOT NULL CHECK (relation IN ('PREREQ','RELATED')),
  weight numeric(3,2) DEFAULT 1.00 CHECK (weight BETWEEN 0 AND 1), PRIMARY KEY (from_id, to_id, relation));
CREATE TABLE public_question (id bigserial PRIMARY KEY,
  knowledge_point_id bigint NOT NULL REFERENCES knowledge_point(id),
  subject varchar(20) NOT NULL CHECK (subject IN ('MATH','NETWORK')),
  stem_md text NOT NULL, solution_md text NOT NULL, answer text, method_md text, pitfalls_md text,
  difficulty smallint CHECK (difficulty BETWEEN 1 AND 5), provenance jsonb NOT NULL,
  embedding vector(1024), is_active boolean NOT NULL DEFAULT true,
  created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now());
CREATE INDEX ix_pubq_kp ON public_question (knowledge_point_id) WHERE is_active;
CREATE TABLE card (id bigserial PRIMARY KEY, user_id bigint NOT NULL REFERENCES app_user(id),
  title varchar(120) NOT NULL, knowledge_point_id bigint REFERENCES knowledge_point(id),
  summary_md text, sediment_count int NOT NULL DEFAULT 0,
  created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now());
CREATE UNIQUE INDEX ux_card_user_title ON card (user_id, title);
CREATE TABLE card_sediment (card_id bigint NOT NULL REFERENCES card(id),
  sediment_id bigint NOT NULL REFERENCES sediment(id),
  role varchar(16) NOT NULL CHECK (role IN ('TYPICAL','DETAIL')), order_index int NOT NULL DEFAULT 0,
  PRIMARY KEY (card_id, sediment_id));
CREATE INDEX ix_card_sediment_sed ON card_sediment (sediment_id);
```

### 6.5 V4：复习、掌握度、HNSW 与触发器

> **实现现状（2026-11-21）**：`sediment` 的 `ix_sediment_embedding` 已随 **V3** 建好（空表秒建），V4 只保留 `public_question` 的 `ix_pubq_embedding`；触发器函数名统一为 **`set_updated_at()`**（V1 已建，禁止回改）。本节 SQL 按此口径阅读。

```sql
CREATE TABLE review_item (id bigserial PRIMARY KEY, user_id bigint NOT NULL REFERENCES app_user(id),
  sediment_id bigint NOT NULL REFERENCES sediment(id), knowledge_point_id bigint REFERENCES knowledge_point(id),
  due_at timestamptz NOT NULL, interval_days int NOT NULL DEFAULT 1,
  ease numeric(4,2) NOT NULL DEFAULT 2.50, lapses int NOT NULL DEFAULT 0,
  last_reviewed_at timestamptz, created_at timestamptz NOT NULL DEFAULT now());
CREATE UNIQUE INDEX ux_review_item_sediment ON review_item (sediment_id);
CREATE INDEX ix_review_item_due ON review_item (user_id, due_at);
CREATE TABLE review_session (id bigserial PRIMARY KEY, user_id bigint NOT NULL REFERENCES app_user(id),
  item_count int NOT NULL, done_count int NOT NULL DEFAULT 0,
  started_at timestamptz NOT NULL DEFAULT now(), ended_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now());
CREATE TABLE review_record (id bigserial PRIMARY KEY, session_id bigint NOT NULL REFERENCES review_session(id),
  review_item_id bigint NOT NULL REFERENCES review_item(id),
  result varchar(16) NOT NULL CHECK (result IN ('AGAIN','HARD','GOOD','EASY')),
  mastery_before smallint NOT NULL CHECK (mastery_before BETWEEN 0 AND 3),
  mastery_after smallint NOT NULL CHECK (mastery_after BETWEEN 0 AND 3),
  elapsed_ms int, created_at timestamptz NOT NULL DEFAULT now());
CREATE TABLE mastery (user_id bigint NOT NULL REFERENCES app_user(id),
  knowledge_point_id bigint NOT NULL REFERENCES knowledge_point(id),
  mastery smallint NOT NULL DEFAULT 0 CHECK (mastery BETWEEN 0 AND 3),
  sample_count int NOT NULL DEFAULT 0, updated_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, knowledge_point_id));
```

```sql
CREATE INDEX ix_sediment_embedding ON sediment USING hnsw (embedding vector_cosine_ops)
  WITH (m = 16, ef_construction = 64) WHERE embedding IS NOT NULL;
CREATE INDEX ix_pubq_embedding ON public_question USING hnsw (embedding vector_cosine_ops)
  WITH (m = 16, ef_construction = 64) WHERE embedding IS NOT NULL;
CREATE TRIGGER trg_app_user_touch BEFORE UPDATE ON app_user FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_sediment_touch BEFORE UPDATE ON sediment FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_kp_touch       BEFORE UPDATE ON knowledge_point FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_pubq_touch     BEFORE UPDATE ON public_question FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_card_touch     BEFORE UPDATE ON card FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_mastery_touch  BEFORE UPDATE ON mastery FOR EACH ROW EXECUTE FUNCTION set_updated_at();
```

> 触发器只维护 `updated_at`，**不**维护 `version`（乐观锁归 MP 的 `@Version`，两处兼管会双写）。
> `knowledge_point.sediment_count` 是**个人视角**派生值（api-spec §3.8），查询时算，不落列。
> 低频索引（`ix_kp_parent`、`ix_review_record_item`、`ix_review_session_user`）按 §7 白名单查询在 V4 末补；不建「以后可能用到」的索引。

## 7. MyBatis-Plus 规范

| 项 | 约定 |
|---|---|
| 表映射 | `@TableName("sediment")` 显式写表名，关掉驼峰推断的意外 |
| 主键 | `@TableId(type = IdType.AUTO)`（对应 `bigserial`） |
| 时间 | `OffsetDateTime`；`created_at`/`updated_at` 由 DB 维护，字段加 `@TableField(insertStrategy = NEVER, updateStrategy = NEVER)` |
| 乐观锁 | `@Version private Integer version;`（仅 `sediment`） |
| 向量 | `@TableName(autoResultMap = true)` + `@TableField(typeHandler = VectorTypeHandler.class)` |
| 逻辑删除 | **不用** `@TableLogic`：19 张表只有 3 张有 `deleted_at`（`page`/`question`/`sediment`），全局开关无法表达「清理任务要看已删行」；DB 存字符串、实体用 `String` + 常量类（状态类小写、任务类大写），不用 `@EnumValue` |

**类型映射（逐列对齐，禁止靠推断）**

| PG 列 | Java 字段 | 说明 |
|---|---|---|
| `bigserial` / `bigint` | `Long` | — |
| `varchar` | `String` | 枚举列也用 `String`，合法性在 `enums/` 常量类校验 |
| `timestamptz` | `OffsetDateTime` | 序列化为秒精度带偏移 |
| `jsonb` | `JsonNode` 或具体 record | `@TableField(typeHandler = JacksonTypeHandler.class)` |
| `vector(1024)` | `float[]` | `VectorTypeHandler`（§8） |
| `numeric` | `BigDecimal` | 置信度/成本禁止 `double` |

**手动过滤**（统一在 Mapper default 方法里给谓词，Service 只调它，禁止散写）：

```java
default List<Sediment> listActive(Long userId) {
    return selectList(Wrappers.<Sediment>lambdaQuery()
        .eq(Sediment::getUserId, userId).isNull(Sediment::getDeletedAt).orderByDesc(Sediment::getCreatedAt));
}
```

**分页**：`PaginationInnerInterceptor(DbType.POSTGRE_SQL)` + `setMaxLimit(100L)` + `setOverflow(false)`。MP 的 `Page<T>` **本身 1-based**（`new Page<>(page, size)`），与契约一致；Controller 只兜底 `page>=1`、`1<=size<=100`；响应统一 `PageResult.of(page)` → `hasNext = page*size < total`。禁止先捞全量再内存分页。

**并发与事务规则**：① 事务边界在 `service`，单个事务内不做模型调用与文件 IO（否则连接被长时间占用，2C4G 上池 4 会瞬间打满）；② SSE/异步线程内**不开**长事务，落库用短事务分段；③ `sediment` 并发编辑走 `@Version`，冲突抛 `GLEAN-9003`，**不自动重试**（用户手改的内容不能被静默覆盖）；④ 复习提交用 `SELECT ... FOR UPDATE SKIP LOCKED` 取 `review_item`，避免双端重复计分；⑤ 全局只读事务标注 `@Transactional(readOnly = true)`。

**`LambdaQueryWrapper` 允许**：单表等值/`IN`/`LIKE`/范围/排序/`isNull`、单表 `count`/`exists`、单表带 `version` 的更新。
**必须走原生 SQL**：向量距离排序、递归 CTE、多表 `GROUP BY`、`ON CONFLICT` upsert。

**原生 SQL 白名单（只有这 6 类可写 `@Select`）**：① ANN 召回 3 条（§8）｜② 库树递归 CTE｜③ 统计聚合（`usage/summary`、`reviews/stats`、`sedimentCount` 批量、`messageCount`）｜④ 掌握度 upsert（`ON CONFLICT (user_id, knowledge_point_id) DO UPDATE`）｜⑤ 清理任务批量删除（子查询 + `LIMIT`）｜⑥ 复习快照（`FOR UPDATE SKIP LOCKED`）。白名单外一律 Code Review 驳回。

## 8. pgvector 集成

**`float[]` ↔ `vector(1024)` 的 `TypeHandler`**：写入用 `PGobject`（`setType("vector")`，值形如 `[0.1,0.2]`），**不能** `setString`；读出用 `getString()` 再解析（驱动不认 `vector`，`getArray()` 会抛）。

```java
public class VectorTypeHandler extends BaseTypeHandler<float[]> {
    @Override public void setNonNullParameter(PreparedStatement ps, int i, float[] v, JdbcType t) throws SQLException {
        StringBuilder sb = new StringBuilder(v.length * 9).append('[');
        for (int k = 0; k < v.length; k++) { if (k > 0) sb.append(','); sb.append(v[k]); }
        PGobject o = new PGobject(); o.setType("vector"); o.setValue(sb.append(']').toString());
        ps.setObject(i, o);
    }
    @Override public float[] getNullableResult(ResultSet rs, String col) throws SQLException {
        String s = rs.getString(col);                          // "[0.1,0.2,...]"
        if (s == null) return null;
        String[] p = s.substring(1, s.length() - 1).split(",");
        float[] out = new float[p.length];
        for (int k = 0; k < p.length; k++) out[k] = Float.parseFloat(p[k]);
        return out;
    }
}
```

注册：`mybatis-plus.type-handlers-package: com.glean.common.pgvector` + 实体 `@TableField(typeHandler=…)` 双保险。**维度前置校验**：写库前断言 `length == 1024`，不符即抛 `GLEAN-9002` 并落 `ok=false` 的 `llm_call_log`，别让 PG 抛 `expected 1024 dimensions`。`embedding` **永不进 DTO**（api-spec §3.7「不下发」）：用专门投影，禁止 `select *` 直出实体。

**写入时机**：沉淀生成时先落 sediment（无 embedding）→ 调 embedding → 成功再 `UPDATE ... SET embedding=?`；失败只留 `null`（`similar` 返空数组，契约允许），不阻塞确认。公共库种子用 `EMBED_BACKFILL` 任务分批 100 条回填。

```sql
-- ① 相似沉淀（GET /api/sediments/{id}/similar）
SELECT id, stem_md, 1 - (embedding <=> #{vec}::vector) AS similarity FROM sediment
WHERE user_id = #{userId} AND status = 'confirmed' AND deleted_at IS NULL
  AND embedding IS NOT NULL AND id <> #{selfId}
ORDER BY embedding <=> #{vec}::vector LIMIT #{limit};
-- ② 相似公共题（M2 召回第 1 站：公共库保正确性）
SELECT id, knowledge_point_id, stem_md, solution_md, difficulty,
       1 - (embedding <=> #{vec}::vector) AS similarity FROM public_question
WHERE is_active AND embedding IS NOT NULL ORDER BY embedding <=> #{vec}::vector LIMIT #{limit};
-- ③ 按知识点过滤（追问/复习只在本点内召回）
SELECT id, stem_md, method_md, 1 - (embedding <=> #{vec}::vector) AS similarity FROM sediment
WHERE user_id = #{userId} AND status = 'confirmed' AND deleted_at IS NULL
  AND knowledge_point_ids @> to_jsonb(#{knowledgePointId}::bigint) AND embedding IS NOT NULL
ORDER BY embedding <=> #{vec}::vector LIMIT #{limit};
```

要点与禁令：`<=>` 是余弦**距离**（0 最近），相似度 `= 1 - distance`；排序**必须**用 `ORDER BY embedding <=> $1::vector` 原式 + 强转，否则 HNSW 不生效；`LIMIT` 必填（默认 5、上限 10，否则退化全表扫描）；`hnsw.ef_search` 默认 40 够用。
**禁止**用 `LambdaQueryWrapper` 拼向量条件（无 `<=>` 表达、注入与索引失效双风险）；**禁止**召回 SQL 里 `JOIN` 用户表；**禁止**把 `embedding` 放进任何 `SELECT *` 路径（1024 维浮点会把列表接口拖死）。

## 9. AI 链路

**提示词一次定稿，接线分批（不要一次把四条链路都接上）**：

| 提示词 | 文件 | 首次接线里程碑 | 理由 |
|---|---|---|---|
| P1 识图拆题 | `prompts/split.md` | **M1** | 无它 `POST /api/pages` 产不出 `questions[]`，前端三入口无数据 |
| P2 单题求解 | `prompts/solve.md` | **M1** | 核心闭环，`useSolveQueue` 直接消费 |
| P4 沉淀抽取 | `prompts/sediment.md` | M2 | M1 只需 `done.jobId` 有值、`GET /api/jobs/{id}` 返回 `status=done` 与空 payload，**不调 LLM** |
| P3 追问 | `prompts/followup.md` | M2 | 前端追问 UI（`SolveView`）在 M2 才建 |

四段提示词的**文本**在 M1 前一次定稿（输出格式属契约级：P1 的 JSON 键直接成为接口字段，P4 的键直接映射 `sediment` 表，分批改会连带改 §9.5 解析降级与前端 `types.ts`）；但**接线顺序**严格按上表。

**四个模型 Bean**：不用 `langchain4j-spring-boot-starter`，全部手写；LangChain4j 1.x 把流式拆到 `StreamingChatModel`，故 DeepSeek 需要「阻塞 + 流式」两个 bean，另两个是 Qwen-VL 与 Embedding。

```java
@Configuration
@EnableConfigurationProperties(GleanProperties.class)
public class LlmConfig {
    @Bean ChatModel deepSeekChatModel(GleanProperties p) {
        var d = p.ai().deepseek();
        return OpenAiChatModel.builder().baseUrl(d.baseUrl()).apiKey(d.apiKey())
            .modelName(d.model()).timeout(d.timeout()).maxRetries(1).build();
    }
    @Bean StreamingChatModel deepSeekStreamingModel(GleanProperties p) {          // SSE 专用
        var d = p.ai().deepseek();
        return OpenAiStreamingChatModel.builder().baseUrl(d.baseUrl()).apiKey(d.apiKey())
            .modelName(d.model()).timeout(d.timeout()).build();
    }
    @Bean ChatModel qwenVisionModel(GleanProperties p) {                          // 识图拆题
        var b = p.ai().bailian();
        return OpenAiChatModel.builder().baseUrl(b.baseUrl()).apiKey(b.apiKey())
            .modelName(b.visionModel()).timeout(Duration.ofSeconds(90)).build();
    }
    @Bean EmbeddingModel qwenEmbeddingModel(GleanProperties p) {                  // qwen3.7-text-embedding, dimensions=1024
        var b = p.ai().bailian();
        return OpenAiEmbeddingModel.builder().baseUrl(b.baseUrl()).apiKey(b.apiKey())
            .modelName(b.embeddingModel()).dimensions(1024).build();
    }
}
```

注入用参数名或 `@Qualifier`，**不要** `@Primary`：两个 `ChatModel` 都重要，静默选错会把图片发给 DeepSeek 或把文本发给视觉模型。图片入参：`UserMessage.from(ImageContent.from(base64,"image/jpeg"), TextContent.from(prompt))`。`maxRetries(1)` 只兜网络抖动；业务重试见 §9.5。

### 9.1 P1 识图拆题（`prompts/split.md` · `qwen3-vl-plus` · purpose `VISION`+`SPLIT`）

```text
【角色】你是试卷题目切分器。输入是一页试卷/作业的照片，输出是该页的题目清单。
【任务】1) 识别所有独立题目，按阅读顺序（左→右、上→下）编号 orderIndex，从 0 开始。
2) 每题给题面 Markdown（行内公式 $...$、独立公式 $$...$$）、学科、置信度、相对包围盒。
3) 页眉页脚/页码/装订线/「第 X 页」一律丢弃；选择题的 A/B/C/D 属题干本体，不得拆成独立题。
4) 明显是解题草稿的手写丢弃；无法判断则保留，但 confidence 压到 0.6 以下。
5) 一页超 10 题只输出前 10 题，并在 detectNote 逐字跟抄契约 §7.2.1 的固定文案：
   "已识别 {N} 题，超过 10 题上限，请框选前 10 题"（{N} 换成本页实际识别到的题数，不要写「约」「十余」）。
【学科】MATH=数学（极限/微积分/概率/线代/几何）；NETWORK=计算机网络（TCP/IP、路由、协议、子网）。
都不像时按 MATH 输出且 confidence ≤0.5。
【输出】只输出一个 JSON 对象，不要代码围栏、不要解释文字：
{"subject":"MATH","detectNote":null,"questions":[
 {"orderIndex":0,"stemMd":"求 $\\lim_{x\\to 0}\\frac{\\sin x}{x}$","confidence":0.94,
  "bbox":{"x":0.05,"y":0.10,"w":0.90,"h":0.18}}]}
字段约束：subject ∈ MATH|NETWORK；detectNote 为 string|null；confidence 是 0~1 两位小数；
bbox 是相对原图的 0~1 比例，x/y 为左上角。识别不到任何题目时输出：
{"subject":"MATH","detectNote":"未识别到题目","questions":[]}
【反例（违反即作废）】×输出 ```json 围栏或「以下是结果：」；×把两小道合并成一题，或把大题的小问
(1)(2) 拆成独立题（小问属同一题）；×用 Unicode 伪符号（"x→0"）代替 LaTeX；×confidence 全填 0.99
（模糊字迹应 ≤0.6）；×输出任何注释、评语、或"我无法识别"之类自由文本。
```

### 9.2 P2 单题求解（`prompts/solve.md` · `deepseek-chat` 流式 · purpose `SOLVE`）

```text
【角色】你是耐心的理科讲题老师，面向备考学生，讲清"为什么"，不是给答案的机器。
【输入】题目 Markdown（含公式）、学科、可选 hint、可召回资料：公共标杆题（权威，标 [公共题#id]）、
个人历史沉淀（只能用于提醒，非权威，标 [我的沉淀#id]）、联网结果（若存在，整段加"未核验"前缀）。
【输出结构】严格按序，Markdown 渲染：
1. 一句最终答案（加粗，独立成段，最前面出现）。
2. "## 分步解析"：每步一个 ### 小标题，写清依据（公式/定理名），公式用 $...$。
3. "## 涉及的考点"：3~5 条，每条一句话。4. "## 易错点"：0~3 条，只写本题真实陷阱，没有则整节省略。
5. "## 来源"：用到的资料逐条列出 [公共题#id] / [我的沉淀#id] / [联网·未核验]。
【硬约束】只用题面给的条件；条件不足时不要编造，在解析结尾写"这题缺少 X 条件，以下按 Y 假设求解"。
每一步必须可验算：出现数值结果时同一步内给出代入验证。若两条思路结论不一致，两种都写并注明
"两种解法结论不一致，请以验算为准"。不复述题目原文，不堆无关方法论，不输出图片/HTML，**不要用 ``` 代码围栏包裹整段回答**
（前端按 Markdown + KaTeX 渲染，整段围栏会变成代码块、公式全失效）。
来源标记 `[公共题#id]` / `[我的沉淀#id]` / `[联网·未核验]` 必须**原样保留**，不得改写成中文
描述、不得加空格或换括号（前端正则靠它渲染角标）。中文（公式与术语除外）。
【反例】×开头寒暄"这是一道很经典的题"；×只给答案不给推导；×把未核验的联网结果与自有解析混排；
×易错点写"注意审题"这类空话。
```

### 9.3 P3 追问（`prompts/followup.md` · `deepseek-chat` 流式 · purpose `FOLLOWUP`）

```text
【角色】你是随堂答疑老师。学生正指着解析里的某一步提问，你只解释那一步。
【输入】题目、完整解析、追问原文、锚点 anchors={questionId, stepNo, quote}（可能为 null）。
【输出】纯 Markdown 自然段，不超过 400 字：1) 先用一句话直接回答"能/不能/为什么"；
2) 再解释这一步的依据（引用的定理、隐含前提、上一步到这一步的变换）；
3) 若这一步本身有误，明确指出"第 N 步有问题，正确应为 …"，不要替原答案圆场。
【指代与澄清】无法确定问的是哪一步（anchors 为空且追问只写"这一步/这里/这个"）时不要猜，
只输出这个 JSON、不输出任何其他内容：
{"clarify":true,"question":"你问的是第几步？","options":["第 2 步：代入","第 3 步：求导"]}
【硬约束】不重新讲整题；不做全量检索；不新建知识点；不打分、不评价学生水平。中文；公式用 $...$。
【反例】×"整道题的解法是……"重讲一遍；×"多练练就懂了"式含糊回答；×该反问时硬猜一步作答。
```

### 9.4 P4 沉淀抽取（`prompts/sediment.md` · `deepseek-chat` · purpose `SEDIMENT`）

```text
【角色】你是错题本整理员。把一次已完成的问答整理成一条可复习的沉淀记录。
【输入】题目、最终解析全文、追问链（学生问过的问题）、可选同知识点历史沉淀的方法摘要。
【输出】只输出一个 JSON 对象，无代码围栏、无解释：
{"stemMd":"题面快照，不改写不精简","solutionMd":"解答步骤 Markdown，保留原小节结构",
 "finalAnswer":"最终答案，可含 $...$","methodMd":"方法/套路 1~3 句，写成可迁移的通用描述",
 "pitfallsMd":"易错点 0~3 条，- 列表；没有给 null","errorCauseMd":"错因推测 1 句；无法推测给 null",
 "knowledgePointNames":["极限·洛必达法则","等价无穷小"],"confidence":0.86}
【错因纪律（最重要）】errorCauseMd 只能基于**学生自己说过的话**（追问里的困惑点）推断；没有证据就填 null。
禁止把"学生可能会错在符号"这类猜测写成确定结论。该字段最终可信级别由系统决定（默认 SYSTEM_GUESS），
你不要在文本里声称"这是你的错因"。
【字段纪律】knowledgePointNames 写中文知识点名（2~4 个），系统再与公共骨架做名称/别名匹配，不要编造 id；
methodMd 与 pitfallsMd 必须来自本题解析，不得复制输入里的历史沉淀原文；confidence 为 0~1 两位小数，
反映整体可信度（题面清晰度 × 解析自洽度）；任一字段无内容用 null，不要用空串或"无"。
【反例（违反即作废）】×输出 ```json 围栏或"好的，已为你整理："；×solutionMd 写"同上"或省步骤；
×knowledgePointNames 写成 id 数组或英文代码；×errorCauseMd 写"粗心"这类无证据模板话术。
```

### 9.5 JSON 契约解析：一次重试 → 降级

1. Jackson 3 的 `JsonMapper` 反序列化到 record；**先剥**可能的 ```json 围栏与前后空白再 parse。
2. 失败（`JsonProcessingException` / 必填缺失 / 枚举越界）→ 重试 **1 次**：追加一条 user 消息「上一次输出不是合法 JSON 或缺少必填字段，请只输出 JSON 对象」。
3. 仍失败 → 按用途降级，**不抛 500**（下表严格对照 PRD §3.4 四条退化路径）：

| 失败点 | 降级动作 | 用户感知 |
|---|---|---|
| P1 拆题 JSON | `page.status='needs_review'`、`questionCount=0`、`detectNote` 写原因 | 「没读懂这页，点这里手动框选」（= api-spec §5.2 的 2003 语义，不报错） |
| 相似题召回为空 / 无 embedding | 退为**题型级方法模板**召回（`subject` + 关键词匹配 `public_question.method_md`） | 无感（PRD §3.4 第 1 行） |
| 知识点挂载失败 | `knowledge_point_ids=null`（未挂载），`errorCauseSource` 仍 `SYSTEM_GUESS` | 计入库树 `unmountedCount` |
| 答案正确性存疑 | 三重自检照跑，`quality.passed=false` | 解析里提示「结果未通过验算」 |
| P4 抽取彻底失败 | `async_job.status='failed'`，`errorMessage` 可展示；`question`/`message` 保持 `done` | 「沉淀没整理成功，可重试」，**不影响已完成的解答** |
| 复习卡片生成 | 由个人沉淀自身聚合，不依赖公共方法论（PRD §3.4 第 4 行） | 无感 |

### 9.6 成本与 `llm_call_log` 写入点

`cost_cny = tokens_in/1e6*price_in + tokens_out/1e6*price_out`（embedding 只算 `tokens_in`）。价格全部来自 `glean.cost.price.*`（默认 DeepSeek 入 2.00/出 8.00、视觉 入 3.00/出 9.00、embedding 0.70 元每百万 token），**禁止**写死常量。

| purpose | 触发点 | 关联 |
|---|---|---|
| `VISION`/`SPLIT` | `POST /api/pages`、`crop` 后单独识图 | `user_id`，无 session/message |
| `SOLVE`/`FOLLOWUP` | SSE 流结束（含失败） | `session_id`、`message_id` |
| `SEDIMENT` | 异步任务内（job id 记在 `payload`） | `user_id`、`session_id` |
| `SELFCHECK` | 三重自检的独立调用 | `message_id` |
| `KEYWORD` | 意图判定 / 知识点名匹配 | `session_id` |
| `EMBED` | 沉淀 embedding 与 `EMBED_BACKFILL` | `user_id` |

纪律：`ok=false` 也必须写（记上游 `error_code`）；用 `REQUIRES_NEW` 或异步线程写，避免主流程回滚吞日志；流式在 `done` 后一次性写（token 取流的 usage）。拿不到 usage 时 `tokens_in/out` 记 `null`，**不要记 0**（0 会被成本统计当成免费）。

## 10. 鉴权（Spring Security 7 + 无状态 JWT）

```java
@Bean
SecurityFilterChain chain(HttpSecurity http, JwtAuthFilter jwt, ObjectMapper om) throws Exception {
    http.csrf(c -> c.disable()).cors(Customizer.withDefaults())
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(a -> a
            .requestMatchers("/api/auth{,/**}", "/api/public{,/**}", "/api/meta/enums").permitAll()
            .requestMatchers("/actuator/health", "/v3/api-docs/**").permitAll()
            .anyRequest().authenticated())
        .exceptionHandling(e -> e
            .authenticationEntryPoint((rq, rs, ex) -> write(rs, om, 401, "GLEAN-1001"))
            .accessDeniedHandler((rq, rs, ex) -> write(rs, om, 403, "GLEAN-1006")))
        .addFilterBefore(jwt, UsernamePasswordAuthenticationFilter.class);
    return http.build();
}
```

| 项 | 确定值 |
|---|---|
| 算法/密钥 | HS256（`nimbus-jose-jwt`），密钥 = `JWT_SECRET` 的 UTF-8 字节，≥32B |
| access 声明 | `sub`=userId、`iss`=`glean`、`iat`、`exp`=+2h、`typ`=access |
| refresh 存储 | 只存 `sha256(token)`（`token_hash varchar(64)`），明文仅登录响应出现一次 |
| 轮换 | `POST /api/auth/refresh`：新行 `rotated_from=旧 id`，旧行 `revoked_at=now()` |
| 盗用检测 | 收到 `revoked_at != null` 的 refresh → 判定重放 → 吊销该用户**全部**未过期 refresh → `GLEAN-1005` |
| 登出 | 传 refresh 只吊销该条；不传吊销该用户全部 |
| bcrypt | `BCryptPasswordEncoder(12)`（≈250ms/次，配合 api-spec §2.8 的 5 次/分钟/IP） |
| 凭据错误 | 用户名不存在与密码错**一律** `GLEAN-1003`，不区分 |

- 401 细分：无 token / token 非法 → `GLEAN-1001`；`exp` 已过 → `GLEAN-1002`（前端据此静默刷新一次）。
- 401/403 必须走同一 `write(...)` helper，产出 `{code,message,details,traceId}` 且回填 `X-Trace-Id`——不配 `authenticationEntryPoint` 就只剩状态码，前端拿不到错误包。
- 禁止把 `password_hash`、`token_hash`、`image_path`、`embedding` 放进任何 DTO（api-spec §3.1「永不出现在响应中」）。
- 越权判定统一前置：查询带 `user_id`，命中 0 行时先判存在性——存在但非本人 → `GLEAN-1006`，不存在 → `GLEAN-2006`/`GLEAN-4001`。

**限流落实（api-spec §2.8 的 4 条，全部用 Caffeine + 固定窗口，2C4G 不上 Redis）**

| 粒度 | 键 | 阈值 | 超限 |
|---|---|---|---|
| 登录 | IP | 5 次/分钟 | `GLEAN-9004` + `Retry-After` |
| 建页 | `user_id` | 10 次/分钟 | `GLEAN-9004` |
| SSE 并发 | `user_id` | 1 条 | `GLEAN-3003`（429，**不是** 9004） |
| 其他写/读 | `user_id` | 120 次/分钟 | `GLEAN-9004` |

窗口过期即回收（`expireAfterWrite(1, MINUTES)`），键 `rate:{scope}:{id}`；限流在 filter 里做、早于业务，避免超限请求仍打库。

## 11. SSE 服务端实现

| 阶段 | 做法 |
|---|---|
| 建立 | Controller **同步**校验（鉴权、题目归属、`solveState`、并发闸门）全通过后 `new SseEmitter(600_000L)`（10 分钟，api-spec §6.1） |
| 首字节前失败 | 直接 `throw` 业务异常 → 全局 Advice 出 **HTTP 4xx JSON**，**不建立 SSE**（api-spec §6.4） |
| 首字节后失败 | 已发过任何帧 → `emitter.send(event().name("error")...)` 再 `complete()`，**不再**改 HTTP 状态 |
| 响应头 | `text/event-stream; charset=utf-8`、`Cache-Control: no-cache`、`X-Accel-Buffering: no` |
| 帧 | `event: <name>\n` + `data: <单行 JSON>\n\n`；`data` 内不得含换行（Jackson 紧凑序列化天然满足） |
| 心跳 | 每 **15s** 发 `: ping\n\n`（注释行，非事件） |
| 结束 | `done`/`need_clarify`/`error` 三者之一发出后立即 `complete()` |

```java
public SseEmitter solve(Long questionId, SolveRequest req) {
    SolveContext ctx = solveService.prepare(questionId, currentUserId(), req); // 同步校验，失败抛异常
    SseEmitter em = new SseEmitter(600_000L);
    ctx.setEmitter(em);
    sseRegistry.bind(currentUserId(), em);          // 并发 1/用户；第二个直接 GLEAN-3003
    em.onTimeout(() -> abort(ctx, "GLEAN-3005"));
    em.onError(t -> abort(ctx, "GLEAN-3008"));
    em.onCompletion(() -> sseRegistry.unbind(currentUserId()));
    sseExecutor.execute(() -> solveService.stream(ctx));
    return em;
}
```

- 用 `SseEmitter.event().name(n).data(json, MediaType.APPLICATION_JSON)` 编码；**不要**手拼 `"data: "`（换行与转义自己拼必错）。
- 首帧必须 `meta`（键固定 `sessionId/messageId/questionId/intent`）；`intent=CHAT` 时 `questionId=null` 且 `done.jobId` 必为 `null`（AC-07）。
- **线程池**：`sseExecutor` core 4 / max 8 / queue 32 / `CallerRunsPolicy`，线程名 `sse-`；Controller 校验完即返回，推流不占 Tomcat 工作线程；心跳由单个 `@Scheduled(fixedDelay=15_000)` 扫注册表统一发，不为每条流开定时器。
- **并发闸门**用 `ConcurrentHashMap<Long, SseEmitter>`：单实例假设（2C4G 一台机）；多实例需换 Redis 占位，标注为后置。
- **清理**：`stream()` 的 `finally` 里若 `message.status='streaming'` → 置 `failed`，`question.solveState='running'` → 置 `failed`（api-spec §6.5）。客户端 `abort()` 后 Tomcat 抛 `AsyncRequestNotUsableException`（`ClientAbortException` 的后继）→ 在 Advice 里显式 `@ExceptionHandler` **吞掉并只记 debug**，返回 `void`，否则日志刷屏还会误报 500。`send` 抛 `IOException` 走同一条 `abort`。禁止在 `onCompletion` 里再 `send`（必定抛）。

## 12. 异步任务

- **生命周期**：`queued → running → done | failed`；`failed` 且 `attempts < 2` 时自动重排回 `queued` 并 `attempts+1`，即「最多 2 次重试」= 最多 3 次执行。`attempts` 初始 0；`started_at` 在转 `running` 时写，`finished_at` 只在终态写；`result` 固定 `{sedimentId, status, gatePassed}`（api-spec §3.18）。
- **线程池**：`jobExecutor` core 2 / max 4 / queue 50，线程名 `job-`；队列满则任务留 `queued`，由 `@Scheduled(fixedDelay=30s)` 兜底再提交。一个任务一个事务；embedding 写入单独事务（失败不回滚 sediment）。
- **幂等**：`INSERT ... ON CONFLICT` 命中 `ux_async_job_active (user_id, type, (payload->>'questionId')) WHERE status IN ('queued','running')` 时复用已有行并返回其 id。第二道闸是 `ux_sediment_user_question`：重复抽取只更新同一条 sediment（`ON CONFLICT DO UPDATE`，且**不覆盖** `error_cause_source='USER_EDIT'` 的行）。
- **`GET /api/jobs/{id}`** 只查本人：不存在 → `GLEAN-2006`（按 404 返回，api-spec §5.9）；他人 job → `GLEAN-1006`。响应键：`{id,type,status,result,errorMessage,attempts,createdAt,finishedAt}`。
- **失败语义**：任务失败**不得**回滚 `message.status='done'` 与 `question.solveState='done'`（「不影响已完成的解答」）；前端轮询 1s、上限 90s，超时视为抽取失败但页面照常可用。`EMBED_BACKFILL` 走同一 worker，`payload={batchSize:100, sinceId:0}`。
- **背压**：queue 50 是 2C4G 下“一天几十次求解”的量级上限；满了宁可让任务在库里排队（`queued`），也不丢任务——前端看到的仍是“整理中”，90s 后转失败提示可重试。

## 13. 定时任务与数据生命周期

| 任务 | 时点 | 判定条件（确定值） | 动作 |
|---|---|---|---|
| 原图清理 | 每日 03:10 | `page.created_at < now()-10d` **且** 该页下无 `status='confirmed'` 且 `deleted_at is null` 的沉淀 | 删磁盘文件；**保留** page 行与 `image_path` |
| 软删物理清除 | 每日 03:20 | `deleted_at < now()-7d` | 物理删 `sediment` 行，级联删 `card_sediment`、`review_item`；`question`/`page` 同理 |
| 复习到期重算 | 每日 00:10 | 全量 | 依 `review_record` 重算 `mastery` 与 `sample_count`；`lapses>=5 且 due_at < now()-60d` 重置 `interval_days=1`；`ease` 夹到 `[1.30,3.00]` |
| 幂等记录清理 | 每日 03:30 | `created_at < now()-30d` | `DELETE`（api-spec §3.19） |
| 兜底扫 `queued` | 每 30s | `status='queued' AND created_at < now()-30s` | 重新提交线程池 |
| 残留状态修复 | 每 10min | `solve_state='running'` 超 15min 的题；`message.status='streaming'` 超 15min | 置 `failed`（进程被杀后的孤儿） |

**数据生命周期（每张表的留存与删除策略，唯一口径）**

| 表 | 删除方式 | 保留 | 谁删 |
|---|---|---|---|
| `page` | 软删 `deleted_at` | 行永久保留（只删原图文件） | 用户删页 / 原图清理 |
| `question` | 软删 | 行保留，供 trace 追溯 | 用户删题 |
| `session` / `message` | 不删 | 永久 | — |
| `sediment` | 软删 → 7 天后物理删 | 软删窗口 7 天 | 用户删沉淀 / `CleanupJob` |
| `card` / `card_sediment` | 物理删（卡片是视图） | — | 用户删卡（连带 `card_sediment`） |
| `review_item` | 随 sediment 级联物理删 | — | `CleanupJob` |
| `review_session` / `review_record` | 不删 | 永久（掌握度依据） | — |
| `mastery` | 不删，重算覆盖 | 永久 | `ReviewRecalcJob` |
| `knowledge_point` / `edge` / `public_question` | 不删（公共只读） | 永久；下线用 `is_active=false` | 运维 |
| `llm_call_log` | 不删 | 永久（成本审计，量小） | — |
| `async_job` | 不删 | 永久（轻量） | — |
| `refresh_token` | 过期 30 天后物理删 | 30 天 | `CleanupJob` |
| `idempotency_record` | 30 天后物理删 | 30 分钟有效 + 保留 30 天 | `CleanupJob` |

**「钉住免清理」的实现口径（关键决策）**：契约 §3 全表**无 `pinned` 列**，PRD §4-M14 却要求「钉住的原图不受 10 天限制」。确定口径：**该页存在任一 `status='confirmed'` 且 `deleted_at is null` 的沉淀即视为钉住，跳过清理**。理由：确认过的沉淀是用户已收进库、有追溯价值的资产；`draft`/`pending` 不构成钉住，否则待定区积压会把磁盘吃满。

**「原图已过期」判定（不加列）**：`GET /api/files/{kind}/{id}` 与 `GET /api/reviews/due` 统一用 `Files.exists(uploadDir.resolve(imagePath))` 判；文件不在 → `GLEAN-2001` 且 `details.expired=true`（api-spec §5.9 明确该码此义）、复习清单 `imageAvailable=false`。文件路径按 `{yyyyMM}/{pageId}.jpg`、`crop/{questionId}.png` 由 id 推导，不依赖 `image_path` 反查。

## 14. 异常与错误码映射

```java
@ExceptionHandler(GleanException.class)
public ResponseEntity<ApiError> biz(GleanException ex) {
    ErrorCode c = ex.code();
    return ResponseEntity.status(c.httpStatus()).header("X-Trace-Id", MDC.get("traceId"))
        .body(new ApiError(c.code(), c.defaultMessage(), ex.details(), MDC.get("traceId")));
}
```

- `ApiError` 是 record `(String code, String message, Object details, String traceId)`，字段名与 api-spec §2.4 完全一致；每个 `ErrorCode` 枚举项自带 `code`/`httpStatus`/`defaultMessage`（中文可直接展示）。业务代码禁止 `new RuntimeException("...")`。
- 兜底 `@ExceptionHandler(Exception.class)` → `GLEAN-9002`（500），只记堆栈，响应体不含堆栈。`MethodArgumentNotValidException` → `GLEAN-9001` + `details.fields={字段:原因}`。
- `DataIntegrityViolationException`：撞 `ux_card_user_title` → `GLEAN-4003`；撞 `ux_app_user_username` → `GLEAN-1004`；其余 `GLEAN-9002`。`OptimisticLockingFailureException` / 带 `version` 更新影响 0 行 → `GLEAN-9003`。`AsyncRequestNotUsableException` → 吞掉（§11）。

| 码 | HTTP | 异常类（抛出点） | 码 | HTTP | 异常类（抛出点） |
|---|---|---|---|---|---|
| `GLEAN-1001` | 401 | `UnauthenticatedException`（entryPoint/无 token） | `GLEAN-3003` | 429 | `SolveBusyException`（solve/skip/retry） |
| `GLEAN-1002` | 401 | `AccessTokenExpiredException`（JWT filter） | `GLEAN-3004` | 200(SSE) | `NeedClarifyException`→`need_clarify` |
| `GLEAN-1003` | 401 | `BadCredentialsException`（login） | `GLEAN-3005` | 504(SSE) | `UpstreamTimeoutException`→`error` |
| `GLEAN-1004` | 409 | `UsernameTakenException`（register） | `GLEAN-3006` | 429(SSE) | `UpstreamRateLimitException`→`error` |
| `GLEAN-1005` | 401 | `RefreshTokenInvalidException`（refresh/logout） | `GLEAN-3007` | 413(SSE) | `ContextTooLongException`→`error` |
| `GLEAN-1006` | 403 | `ForbiddenException`（所有按 id 取资源） | `GLEAN-3008` | —(SSE) | `StreamAbortedException`（仅日志） |
| `GLEAN-2001` | 400 | `ImageFormatException`（pages/files 过期） | `GLEAN-4001` | 404 | `SedimentNotFoundException` |
| `GLEAN-2002` | 413 | `ImageTooLargeException`（>10MB/长边>4000） | `GLEAN-4002` | 409 | `SedimentStateException`（PATCH/confirm） |
| `GLEAN-2003` | **201（软降级）** | 建页未识别到题目（**不抛异常**，页仍创建，见 api-spec §5.2/§7.2） | `GLEAN-4003` | 409 | `CardTitleDuplicateException` |
| `GLEAN-2004` | 422 | `NoQuestionDetectedException`/`SplitFailedException`（**仅 reparse/evaluate 路径**，页已存在） | `GLEAN-4004` | 404 | `CardNotFoundException` |
| `GLEAN-2005` | **201（软降级）** | `TooManyQuestionsException`（**不抛异常**：页仍创建，只保留前 10 题 + detectNote）；`QuestionAlreadyDoneException` **归 M2**（届时用 `GLEAN-3002`） | `GLEAN-4005` | 403 | `ForeignSedimentException` |
| `GLEAN-2006` | 404 | `ResourceNotFoundException`（pages/questions/files） | `GLEAN-4006` | 409 | `CardTypicalLimitException` |
| `GLEAN-2007` | 409 | `IdempotencyConflictException`（同 key 异 user） | `GLEAN-4007` | 422 | `GateRejectedException`（confirm） |
| `GLEAN-2008` | 409 | `MergeInvalidException`（跨页/同 id/done 未确认） | `GLEAN-5001` | 404 | `ReviewItemNotFoundException` |
| `GLEAN-2009` | 400 | `SplitCropInvalidException`（split/crop） | `GLEAN-5002` | 400 | `ReviewResultInvalidException` |
| `GLEAN-3001` | 404 | `SessionNotFoundException` | `GLEAN-5003` | 409 | `ReviewSessionClosedException` |
| `GLEAN-3002` | 409 | `SessionArchivedException`（messages） | `GLEAN-6001` | 404 | `PublicResourceNotFoundException` |
| `GLEAN-9001` | 400 | `ValidationException`（Bean Validation 兜底） | `GLEAN-6002` | 405 | `PublicReadOnlyException` |
| `GLEAN-9002` | 500 | `InternalException` | `GLEAN-9004` | 429 | `RateLimitedException`（带 `Retry-After`） |
| `GLEAN-9003` | 409 | `OptimisticLockException` | `GLEAN-9005` | 503 | `FeatureUnavailableException` |

**`X-Trace-Id`**：`TraceIdFilter extends OncePerRequestFilter` + `@Order(Ordered.HIGHEST_PRECEDENCE)`，**早于** Security 链（否则 401 没 traceId）。取 `X-Request-Id`（若是合法安全值）否则 `UUID.randomUUID()`；写 MDC `traceId`、回写响应头、`finally` 清 MDC。异步传播靠 `TaskDecorator` 把 MDC 复制到 `sse-`/`job-` 线程，日志 pattern 带 `%X{traceId}`。

**日志与可观测（2C4G 不引链路追踪，只靠三样）**

| 信号 | 位置 | 用途 |
|---|---|---|
| 结构化日志键 | `traceId`/`userId`/`sessionId`/`purpose`/`latencyMs`/`ok` | grep 单请求全链路 |
| Actuator metric | `glean.llm.latency{purpose}`、`glean.cost.over_threshold`、`glean.stream.active`、`glean.job.queue` | 容量与退化趋势 |
| 告警日志 | `log.warn("cost-guard …")`、`log.warn("stream-abort …")`、`log.error` 带 `errorCode` | 人工扫 `docker logs` |

日志级别：`INFO` 记请求进出与状态机转移，`DEBUG` 记提示词全文（仅 `com.glean.ai`，生产开）；**禁止**打印 API Key、JWT、`password_hash` 与完整 `stem_md`（脱敏到 40 字）。

## 15. 成本护栏（只告警不拦截）

```sql
SELECT user_id, coalesce(sum(cost_cny),0) AS day_cost FROM llm_call_log
WHERE created_at >= date_trunc('day', now()) AND user_id IS NOT NULL
GROUP BY user_id HAVING coalesce(sum(cost_cny),0) > #{threshold};   -- 5.00 元/人/天，每 10 分钟
```

超阈值只做两件事：`log.warn("cost-guard user={} day={} cny={}")` + 打 Actuator metric `glean.cost.over_threshold`。**不返回错误、不降级模型、不拒绝请求**（PRD §4-M15「不做计费/额度/超限降级/成本面板」）。`GET /api/usage/summary` 与护栏共用同一聚合口径（`cost_cny` 是估算值，契约也只承诺 `estimatedCostCny`）。每日另打一条汇总日志（总调用/总 token/总成本），供 2C4G 盘容量与成本趋势。

## 16. 测试清单

| # | 用例 | 断言要点 |
|---|---|---|
| 16.1 | 三重自检单测 | 符号验算/选项回代/多解一致性各 2 正 1 负；`quality.passed = 三者 and`；非选择题 `optionCheck=null`（api-spec §5.3） |
| 16.2 | Leitner 单测 | `AGAIN/HARD/GOOD/EASY` 四档对 `intervalDays`/`ease`/`lapses` 的确定值；`ease` 夹逼 `[1.30,3.00]`；`mastery` 不出 `0..3` |
| 16.3 | 错因保护单测 | `PATCH` 传 `errorCauseMd` → `errorCauseSource` 必为 `USER_EDIT`；后续抽取 upsert 不得覆盖 `USER_EDIT` 行 |
| 16.4 | JSON 校验重试单测 | 带 ```json 围栏应被剥掉且成功；返回非 JSON → 恰好重试 1 次；两次失败 → 走降级而非 500 |
| 16.5 | 鉴权与越权 | 无 token→401 `GLEAN-1001`；过期→`GLEAN-1002`；A 取 B 的 sediment→403 `GLEAN-1006`；`/api/public/**` 免 token |
| 16.6 | SSE 帧格式 | MockMvc 拉 `text/event-stream`：首帧 `meta`、末帧 `done`、`data` 单行、`\n\n` 分帧、`X-Accel-Buffering: no`、首字节后 `error` 路径 |
| 16.7 | 原生 SQL 集成测试 | Testcontainers `pgvector/pgvector:pg16`：HNSW 召回顺序、递归 CTE 层级、`(user_id,question_id)` 部分唯一、`ON CONFLICT` upsert |

```bash
./mvnw test                        # 全量（单测 + Testcontainers）
./mvnw -Dtest=LeitnerTest test     # 单类
./mvnw -Dtest='*SseTest' test      # 通配
```

集成测试用 `@Sql("/fixtures/minimal.sql")` 预置数据提速，另设 1 个 `MigrationIT` 专测 Flyway 全量迁移；`-Dspring.testcontainers.reuse=true` 复用容器（2C4G 上每次起容器会拖垮时长）。**最小可跑门槛**：`./mvnw test` 在干净 clone + Docker 运行的前提下必须全绿；缺 `DEEPSEEK_API_KEY`/`BAILIAN_API_KEY` 时集成测试跳过（`@EnabledIfEnvironmentVariable`），单测不得依赖外网。

## 17. 部署

```dockerfile
FROM eclipse-temurin:21-jre
WORKDIR /app
RUN addgroup --system glean && adduser --system --ingroup glean glean
COPY target/glean.jar app.jar
RUN mkdir -p /data/upload && chown -R glean:glean /data
USER glean
ENV TZ=Asia/Shanghai JAVA_TOOL_OPTIONS="-Xmx512m -XX:MaxMetaspaceSize=192m -XX:ActiveProcessorCount=2 -XX:+ExitOnOutOfMemoryError -Duser.timezone=Asia/Shanghai"
EXPOSE 8080
ENTRYPOINT ["java","-jar","/app/app.jar","--spring.profiles.active=compose"]
```

镜像里**不装 Maven、不带源码**（构建阶段在 CI/本机 `./mvnw -DskipTests package`）。`-Xmx512m` 显式写死便于 2C4G 容量推算（堆 512M + Metaspace 192M + 直接内存/栈 ≈ 1G 内）；容器感知默认开（cgroup v2），`ActiveProcessorCount=2` 防 GC 线程按宿主机核数膨胀。

```yaml
services:
  db:
    image: pgvector/pgvector:pg16
    environment: [POSTGRES_DB=glean, POSTGRES_USER=glean, POSTGRES_PASSWORD=${DB_PASSWORD}]
    volumes: ["pgdata:/var/lib/postgresql/data"]
    healthcheck: { test: ["CMD-SHELL","pg_isready -U glean"], interval: 10s, retries: 5 }
  app:
    build: .
    image: glean/app:latest
    environment: [DB_HOST=db, JWT_SECRET=${JWT_SECRET}, DEEPSEEK_API_KEY=${DEEPSEEK_API_KEY},
                  BAILIAN_API_KEY=${BAILIAN_API_KEY}, GLEAN_UPLOAD_DIR=/data/upload]
    volumes: ["uploads:/data/upload"]
    depends_on: { db: { condition: service_healthy } }
    deploy: { resources: { limits: { cpus: "1.5", memory: 2g } } }
  nginx:
    image: nginx:1.27-alpine
    ports: ["80:80"]
    volumes: ["./deploy/nginx.conf:/etc/nginx/conf.d/default.conf:ro"]
volumes: { pgdata: {}, uploads: {} }
```

```nginx
location /api/ {
    proxy_pass http://app:8080;
    proxy_http_version 1.1;  proxy_set_header Connection "";
    proxy_set_header X-Request-Id $request_id;
    proxy_buffering off;              # SSE 必须关，否则 delta 攒到 4k 才吐
    proxy_read_timeout 600s;  proxy_send_timeout 600s;   # ≥ SseEmitter 的 10 分钟
    client_max_body_size 12m;         # 与 multipart max-request-size 对齐
}
```

`gzip` 不要套在 `text/event-stream` 上（引入缓冲延迟）；其它 location 保留 `proxy_buffering on`，只有求解/追问两条流式路径 off。**备份**：`pg_dump -Fc glean > backup/glean-$(date +%F).dump` 每日 04:00、留 7 份（`pg_restore` 每季度演练一次）；`uploads` 卷每周 `tar czf`、留 2 份。PG 数据卷与图片卷**分别挂**，备份策略不同。

## 18. 验收清单（后端侧，对齐 api-spec §8）

**M1「能发题、能出解」**
- [ ] 表齐备：`app_user`、`refresh_token`、`page`、`question`、`session`、`message`、`llm_call_log`、`async_job`、`idempotency_record`
- [ ] 5 个认证端点全通（register/login/refresh/logout/me），`expiresIn=7200`
- [ ] `POST /api/pages`：一页 3 题 → `questionCount=3`、`orderIndex` 0/1/2、`status="parsed"`
- [ ] 同 `Idempotency-Key` 二次调用 → `replayed=true` 且不新建 page
- [ ] `GET /api/pages/{id}`、`GET /api/questions/{id}` 字段与契约示例逐键一致（含 `latestSessionId`、`sedimentId`）
- [ ] `solve` 出流：`meta`→`status(retrieving)`→`status(solving)`→`delta*`→`status(selfcheck)`→`done`，`done.usage` 有值
- [ ] 并发第二个求解 → `GLEAN-3003`（429，首字节前）；`GET /api/files/page/{id}` 无 token→401、他人文件→403
- [ ] `GET /api/jobs/{id}` 键齐全；断流后 `solveState` 与现实一致（`done` 不重跑）

**M2「能沉淀、能维护」**
- [ ] 表齐备：`sediment`、`knowledge_point`、`public_question`、`card`、`card_sediment`
- [ ] 解答完成 ≤90s 内出现沉淀（`draft` 或 `pending`），`GET /api/jobs/{id}` 可查到 `done`
- [ ] 闸门不通过只进 `GET /api/sediments/pending`，不出现在 `status=confirmed` 列表
- [ ] `PATCH` 改错因 → `errorCauseSource` 变 `USER_EDIT` 且不被后续抽取覆盖
- [ ] `confirm` → `status=confirmed` 且**必**返回 `reviewItemId`；闸门未过且未修正 → `GLEAN-4007`
- [ ] `GET /api/library/tree`：`sedimentCount=0` 的公共节点仍在（骨架影子），`unmountedCount` 正确
- [ ] 卡片只存 `sedimentId` 引用；`DELETE /api/cards/{id}` 后沉淀仍在；`TYPICAL` 第 4 条 → `GLEAN-4006`
- [ ] 对 `/api/public/**` 发 POST → `GLEAN-6002`（405）；`similar` 无 embedding 返 `{items:[]}`

**M3「能复习、能追溯」**
- [ ] 表齐备：`review_item`、`review_session`、`review_record`、`mastery`、`knowledge_point_edge`
- [ ] 确认沉淀后 `dueAt`=次日、`intervalDays=1`、`ease=2.50`、`lapses=0`
- [ ] 提交 `result=GOOD` → `dueAt` 后移、`intervalDays` 增大、`session.doneCount` 递增
- [ ] 原图清理后 `imageAvailable=false` 且 `stemMd` 完整；零沉淀用户 → `{items:[],totalDue:0}`
- [ ] `GET /api/reviews/stats` 的 `masteryDistribution` 覆盖 0–3 四键
- [ ] `GET /api/trace/messages/{id}` 列出 `sources[].used` 真值；`GET /api/usage/summary` 与 `llm_call_log` 聚合一致
- [ ] 定时任务跑过一轮：10 天原图被删、7 天软删被清、30 天幂等记录被清
- [ ] 越权矩阵自查：任一 `{id}` 端点用他人 id → 403 `GLEAN-1006`

**冷启动后端落点（PRD §7.3 T0–T3）**：T0 空库时公共表可为空——`library/tree` 返回本地骨架空树 + 个人沉淀节点，`similar` 返空数组，求解走「题型级方法模板」；T1 起 `knowledge_point` 由 `V5__seed_public.sql` 灌入（`sediment_count` 仍按个人视角算）；T2–T3 增长期只靠 `EMBED_BACKFILL` 补齐 `public_question.embedding`，**不重建索引**（V4 的 HNSW 持续维护）。

## 19. 常见坑

**19.1 Jackson 3 包名**：`tools.jackson.databind.ObjectMapper` / `json.JsonMapper` / `JsonNode`；`com.fasterxml.jackson.databind.ObjectMapper` **已不存在**，注入它编译即失败。注解**没变**（`@JsonProperty`、`@JsonFormat`、`@JsonInclude` 仍在 `com.fasterxml.jackson.annotation`）——IDE 补全会给出 `tools.jackson.*` 下的同名注解（不存在），别选错。自定义 bean 用 `JsonMapper.builder()...build()`；**不要**再引 `jackson-databind` 2.x（`jjwt-jackson`、老版 Knife4j 会偷偷带进来）。`default-property-inclusion=always` 必须显式配，否则 `null` 键消失、前端按键存在性判断全崩。

**19.2 Security 7 DSL**：`and()` 已删除；`authorizeRequests()` 删除 → 用 `authorizeHttpRequests`；`AntPathRequestMatcher` 删除 → `requestMatchers("/api/auth/**")` 走 `PathPatternRequestMatcher`（`/api/auth/**` **不含** `/api/auth` 本身，需写 `/api/auth{,/**}`）；`csrf().disable()` 这种空参链式已不可编译，用 `csrf(c -> c.disable())`；不配 `authenticationEntryPoint` 就只剩 401 状态码、没有错误包。

**19.3 MP 与 Boot 4 对齐**：必须 `mybatis-plus-spring-boot4-starter`（用 `mybatis-plus-boot-starter` 会**静默**没有 `SqlSessionFactory`，启动不报错但所有 mapper 注入失败）；3.5.18 需额外 `mybatis-plus-jsqlparser`，否则分页 `NoClassDefFoundError`；该 starter 内部 import 的 `spring-boot-dependencies` 不随你的 parent 升级，版本差要在交付说明记一笔；`-parameters` 别关（否则 `#{userId}` 变 `arg0`）。

**19.4 langchain4j beta 后缀**：core `1.23.0` ↔ 集成 `1.23.0-beta33`，**必须同 minor**（接口签名在 minor 间变动，混用运行期 `NoSuchMethodError`）；不引 `langchain4j-spring-boot-starter`（Boot 4 适配滞后 + 抢 `ObjectMapper` + 带 Jackson 2）；`ChatModel` 与 `StreamingChatModel` 是两个接口，SSE 必须注入后者；`langchain4j-pgvector` 只用作 embedding 存储工具，**召回 SQL 仍自己写**（`EmbeddingStore` 抽象带不了 `knowledge_point_ids` 这类业务过滤）。

**19.5 HNSW 建索引时机**：空表建索引秒完成、之后逐条插入持续维护图（插入变慢但可用）；先灌数据再建索引一次成图更快（`SET maintenance_work_mem='256MB'`）。本项目取舍：**`sediment` 的 HNSW 随 V3 建、`public_question` 的随 V4 建**（空表秒建、实现简单），`V5` 种子灌入时接受插入变慢；若种子超 5 万行改为「V5 灌数据 → V6 建索引」。索引只在 `ORDER BY embedding <=> $1::vector LIMIT n` 时被选中——写成 `ORDER BY 1 - (embedding <=> $1)` 会退化为全表排序。

**19.6 SSE 被 Nginx 缓冲**：症状是本地 curl 逐字出、过 Nginx 后一次吐出。三件套缺一不可：`proxy_buffering off`、后端响应头 `X-Accel-Buffering: no`、`proxy_http_version 1.1` + 清空 `Connection`；另外 `gzip on` 套在 `text/event-stream` 上也会缓冲。

**19.7 大模型超时与重试**：三层各管一段——SDK `timeout`（连接+读）、`SseEmitter` 10 分钟（整条流）、Nginx `proxy_read_timeout` 600s（≥ 前者），只调一层等于没调。重试只对网络抖动/5xx/读超时，4xx（内容审核、上下文超长）重试纯烧钱。`GLEAN-3006`（上游限流）退避 5s 后**不再重试**（已出帧，重试会产生重复 message），让用户手动重发。JSON 解析失败属**业务重试**（§9.5），与 SDK `maxRetries` 分开计数。

---

**维护纪律**：api-spec 升版时本文只同步三处——§2 版本锁定表、§6 DDL、§14 错误码表；其余章节引章节号，不复制规则。

