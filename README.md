# Glean — 从一道题到一组可复习的资产

[![ci](https://github.com/a-u-t-h-o-r/glean/actions/workflows/ci.yml/badge.svg)](https://github.com/a-u-t-h-o-r/glean/actions/workflows/ci.yml)
![Java](https://img.shields.io/badge/Java-21-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1.2-6db33f)
![Vue](https://img.shields.io/badge/Vue-3.5-42b883)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16%20%2B%20pgvector-336791)

拍照或粘贴题目 → 自动拆题 → 逐题流式解答 → 过闸门 → 沉淀成知识点挂载的资产 → 生成卡片 → 按 SM-2 复习 → 下次更熟。

面向自学者与备考者（单用户到十人规模）。前后端分离，全部跑在本机或一台 2C4G 云主机上。

---

## 1. 能做什么

| 能力 | 一句话 |
| --- | --- |
| 对话即入口 | 首页是会话流：贴图 / 拖入 / 粘贴 / 打字都行，像题的文本自动走「建页→拆题→逐题解答」流水线，闲聊直答 |
| 拍题与拆题 | 视觉模型识题，一页切成多题；框选、合并、拆分、换图、跳过等纠错动作齐全 |
| 逐题解答 | 服务端 `text/event-stream` 流式输出，前端逐字渲染；并发 1 用户 1 求解，刷新可恢复 |
| 质量闸门 | 十条闸门规则（4 常驻 + 6 可选）决定这条解答能否进个人库；不过闸门就落 `draft` 等人看 |
| 沉淀与个人库 | 解答抽成沉淀（结论 / 方法 / 易错点 / 出处），自动挂到知识点上；个人库按知识点看掌握度 |
| 卡片与复习 | 沉淀或建议可转卡片；SM-2 风格间隔重复（AGAIN / HARD / GOOD 三档，ease 2.50 起，AGAIN 重置为 1 天） |
| 公共库 | 40 道带知识点的公共题（题干 + 答案 + 来源），可作为冷启动与「同类题」参考 |
| 管理台 | 独立 `/admin`：流量与计费看板（ECharts，深色）、公共题上下架、学科词表管理、CSV 批量导入（预览 / 应用 / 回滚） |

---

## 2. 界面

四张图都是真机拍摄（本地 8080 + 真模型，非 Mock；`docs/assets/screenshots/`）。

| 对话式主页 | 题目详情 |
| --- | --- |
| ![对话](docs/assets/screenshots/01-conversation.png) | ![题目详情](docs/assets/screenshots/04-question-detail.png) |
| 贴一段题面就走流水线：建页 → 拆题 → 逐题解答，卡片上直接给答案 | 解答正文落库、公式按 TeX 渲染，可继续追问 |

| 沉淀详情（闸门检查） | 管理台（流量与计费） |
| --- | --- |
| ![沉淀](docs/assets/screenshots/02-gate-report.png) | ![管理台](docs/assets/screenshots/03-admin-dashboard.png) |
| 十条闸门逐条给出结论与理由，不过闸门就落 `draft` 等人看 | ECharts 按用途/按日聚合调用量、token 与估算成本；ECharts 只进 `/admin` chunk |


---
## 3. 架构

```
┌─────────────┐   REST + SSE    ┌──────────────────────────────┐
│  web (Vue3) │ ──────────────► │  demo (Spring Boot 4.1)      │
│  Vite + TS  │ ◄────────────── │  18 个 Controller / 68 端点  │
└─────────────┘   text/event-   │  Service / Mapper(MyBatis+)   │
                    stream      └──────────┬───────────────────┘
                                           │
                        ┌──────────────────┴───────────────────┐
                        │                                      │
              ┌─────────▼─────────┐                 ┌──────────▼──────────┐
              │ PostgreSQL 16     │                 │ 模型（百炼兼容模式）  │
              │ + pgvector(HNSW)  │                 │ qwen3-vl-plus 识题   │
              │ 22 张表 / V1–V17  │                 │ deepseek-v4.1-flash  │
              └───────────────────┘                 │ qwen3.7-embedding    │
                                                    └─────────────────────┘
```

关键设计取舍（都写在 `docs/api-spec.md` 里，不是口头约定）：

- **契约先行**：`docs/api-spec.md` 是字段名 / 枚举 / 错误码 / SSE 事件名的唯一权威；实现与契约冲突时改实现，不改断言。
- **SSE 的错误纪律**：首字节前的一切失败（鉴权、参数、并发、页状态）一律 `4xx` + JSON，**与请求的 `Accept` 无关**；流开始后才用 `error` 事件。前端因此可以放心用 `response.ok` 分流。
- **闸门只查形式，不声明正确**：`confidence` / `solutionDepth` / `methodPresent` / `errorCauseEvidence` 常驻，`solvability` / `answerUniqueness` / `answerOptionConsistency` / `noSolutionClaim` / `finalAnswerWellFormed` / `answerBodyConsistency` 按条件出现。确定性可判的错误用确定性代码拦（零模型成本），语义判断只给「题面 + 结论」做盲复核。
- **不调模型也算一条消息**：贴图后服务端直接落一句固定开场白（`model=PAGE_ACK`、`tokens=0`、事件恰 `meta→delta→done`），既省调用又不让用户空等。
- **向量检索**：`sediment.embedding vector(1024)`，`hnsw (vector_cosine_ops)`；知识点挂载走名称 + `aliases` 等值匹配，命中率低于 0.5 打 WARN。

---

## 4. 技术栈

| 层 | 选型 |
| --- | --- |
| 前端 | Vue 3.5 + TypeScript 5.6 + Vite 6 + Element Plus 2.9 + Pinia 2.3 + Vue Router 4.5；`markdown-it` 渲染解答正文里的 TeX 片段；HTTP 层是手写 `fetch` 封装（无 axios），自带 token 单飞刷新与 SSE 解析 |
| 后端 | Spring Boot 4.1.2 / Java 21 / Spring Security 7 + 无状态 JWT（`nimbus-jose-jwt`）/ springdoc 3.2 |
| 数据 | PostgreSQL 16 + pgvector，MyBatis-Plus 3.5.18，Flyway `V1–V17` |
| AI | LangChain4j 1.23（core + open-ai，手写 Bean 不用 starter）；识图 `qwen3-vl-plus`、求解与复核 `deepseek-v4.1-flash`（关思考）、向量 `qwen3.7-text-embedding`（`dimensions=1024`） |
| 前端图表 | ECharts 6.1（只进 `/admin` chunk，主入口零依赖） |
| 测试 | JUnit 5 + Spring Boot Test，**94 例**（12 例需外部模型，默认 skip） |

---

## 5. 目录

```
demo/                      后端（Maven wrapper 自带）
  src/main/java/com/glean/
    controller/            18 个控制器：Auth / Page / Question / Session / Sediment / Library /
                           Card / Review / Public / Meta / Me / File / Job / Observability / Admin×4
    service/               业务（PageService 拆题、SolveService 解答、GateService 闸门、
                           SedimentPipeline 沉淀、ReviewService 复习）
    ai/                    模型编排与提示词装配（PromptRepository / FollowupOrchestrator）
    common/                错误码、异常处理、工具（ShortAnswerExtractor / SplitQuality）
    task/                  定时任务（CardAutoTask 每日 04:30 自动建卡）
  src/main/resources/
    db/migration/          Flyway V1–V17
    prompts/               识题 / 拆题 / 解答 / 复核 / 沉淀 / 闲聊 六类提示词（Markdown）
web/                       前端（Vite dev 端口 5173）
  src/views/               18 个视图（主站 16 + admin 2）
  src/api/                 手写 fetch 封装（含 token 单飞刷新、幂等键、SSE 解析）
  src/composables/         求解队列、知识点树索引、学科词表
docs/                      活文档（契约 / 手册 / 索引）+ archive/ 归档（见 §7）
```

---

## 6. 快速开始

前置：JDK 21、Node 20+、Docker。

```powershell
# 1) 数据库（宿主 15432 → 容器 5432，库名 glean，用户 glean）
docker run -d --name demo-db -p 15432:5432 `
  -e POSTGRES_USER=glean -e POSTGRES_PASSWORD=glean -e POSTGRES_DB=glean `
  -v glean_pgdata:/var/lib/postgresql/data pgvector/pgvector:pg16

# 2) 模型 Key（百炼；只放 User scope，不要写进文件）
[Environment]::SetEnvironmentVariable('BAILIAN_API_KEY','<your-key>','User')

# 3) 后端（Flyway 启动自动建表 + 灌 32 知识点 / 40 公共题）
cd demo
$env:JAVA_HOME = '<jdk21>'
.\mvnw.cmd spring-boot:run          # http://localhost:8080  健康：/actuator/health

# 4) 前端
cd web
npm install
npm run dev                          # http://localhost:5173
```

本地开发账号：`admin_demo / admin12345`（`role=ADMIN`，可进 `/admin`；仅在本地 seed 里）。

---

## 7. 质量与验收

```powershell
cd demo; .\mvnw.cmd -B test      # 139 tests / 0 failures / 12 skipped
cd web;  npm run typecheck; npm run check:copy; npm run build
```

这道门有三层，缺一层就会出现「测试全绿但线上崩」：

1. **契约驱动测试**：`EnumContractTest` 直接解析 `docs/api-spec.md` §4.1 的枚举表，和 `/api/meta/enums` 逐字比对——契约改了实现没改，测试就红。
2. **缺陷形状固定成测试**：`SseGateTest`（并发闸门必须释放）、`SplitQualityTest`（框选越界钳制）、`FinalAnswerGateTest`（畸形答案必须被拦）、`CardAutoTaskTest`（同日不重复建卡）。
3. **活体探针**：真起服务、真登录、真打 SSE，断言事件序列与库内行（例如「空 `content` + `pageId` → `meta/delta/done` 且 `model=PAGE_ACK`」）。

### 独立测试集（AGIEval 高考数学真题，2026-12-03）

拿**外部真题**而不是自己出的题来量产品：从 AGIEval `gaokao-mathqa` 的 test 集均匀抽 30 道单选题（2008–2022，30 个不同卷别来源），走真实链路 `POST /api/pages`（文本）→ 自动拆题 → `POST /questions/{id}/solve` → 读 `short_answer` 与标准答案比对。

| 指标 | 结果 |
| --- | --- |
| 判出选项字母 | **30 / 30** |
| 答对 | **29 / 30（96.7%）** |
| 用户能看到答案（`short_answer` 非空） | **30 / 30** |
| 能进个人库（`pending` 及以上） | **29 / 30** |
| 单题耗时（拆题→求解→沉淀→闸门） | ≈ 7 s |

口径提醒：闸门与沉淀状态以**查库**为准——`GET /api/questions/{id}` 不返回 `gateReport`，脚本回执里那个字段恒为空。复现：`node tools/eval/run-eval.mjs --file data/eval/sets/subset-30.jsonl --limit 30`，再跑 `tools/eval/check-gate.ps1` 查库。

这套外部集一共暴露并修掉 **5 类**「形式判据」缺陷（都不是模型能力问题）：选项行正则不认 `(A)` 版式、空行切题把选项切成第二题、`noSolutionClaim` 扫全文而非结论段、`\dfrac` 与 `\frac` 未归一、抄完选项后补括注被判不一致。

局限（诚实）：① 30 题样本小，±5% 的差异不可信；② 公开基准很可能已在训练语料里（污染风险）；③ 闸门只拦「可机械判定的形态」，不判答案对错——那 1 道错答的沉淀照样进 `pending`。

---

## 8. 文档

| 文档 | 作用 |
| --- | --- |
| [`docs/api-spec.md`](docs/api-spec.md) | **唯一契约源**：68 端点 / 22 表 / 42 错误码 / SSE 事件 / 枚举。收尾冻结于 v1.40 |
| [`PRD-产品功能蓝图.md`](PRD-产品功能蓝图.md) | 业务权威：用户故事、验收标准、里程碑 |
| [`docs/backend-guide.md`](docs/backend-guide.md) | 后端实现手册：DDL、分层、提示词全文 |
| [`docs/frontend-guide.md`](docs/frontend-guide.md) | 前端实现手册：路由、状态、mock 约定 |
| [`docs/INDEX.md`](docs/INDEX.md) | 文档权威优先级与索引 |
| [`docs/archive/records/progress-001.md`](docs/archive/records/progress-001.md) | 进度快照与收尾结论（归档） |
| [`docs/archive/`](docs/archive/) | 147 份过程文档：派单 / 回执 / 方案 / 记录（判据见其 README） |

---

## 9. 已知边界（诚实清单）

- 闸门只保证**形式**：答案对不对由「触发式独立复核 + 人看」兜底，界面上的「全部通过」不等于「答案已核对」。
- 历史 `short_answer` 不回填；`card.origin=SUGGEST` 是进程内指纹（重启降级为 `MANUAL`），不落表。
- 学科种子只有 `MATH` / `NETWORK`；单题 CRUD、学科管理页、复习漏斗改造均未做。
- 单用户到十人规模，没做多租户隔离与横向扩展。

---

## 10. 数据规模（开发库实测，2026-11-30）

22 张表 ｜ 32 个知识点 ｜ 40 道公共题 ｜ 169 条沉淀 ｜ 30 张卡片 ｜ 2713 道用户题 ｜ 430 个账号（压测与探针产生）
