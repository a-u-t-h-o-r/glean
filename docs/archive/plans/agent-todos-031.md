# 待办 031 —— 剩余全部任务一次派发（五波，按顺序做）

> 版本：**v1.0**（2026-11-29）
> 依赖契约：`docs/api-spec.md` **v1.33**（本轮我改的三处，见 §1）
> 权威顺序：契约 > PRD > 本待办。字段级细节以契约为准，本文只写「谁做、改哪里、怎么判完成」。
> 覆盖范围：重构批次六个包里**所有未完成项**（≈2.9 人日）。已完成的包不在此文重开。

---

## 0. 现状（我核过代码/库/活体，不是自述）

| 包 | 状态 | 未完成的就是下面这些 |
|---|---|---|
| A 地基 | ✅ | — |
| B admin + 公共库管理 | ✅ | — |
| C 对话式 | 🟡 | **A127/A128 → B92**（消息内题目卡） |
| D 个人库重组 | 🟡 | **B67/B68/B69/B70**（一行一条沉淀 + 筛选 + URL 同步 + 按角色显隐） |
| E 学科开放化 | 🟡 | **A129**（`/enums` 读词表）、**B95**（前端去硬编码）、B57 学科管理页（**等管理页验收后再做，不计入本轮**） |
| F 卡片自动化 + 我的 | 🟡 | **A104**（自动建卡，`origin=AUTO`）→ **B74**（「系统生成」徽标） |
| 审计欠账 | 🟡 | **B93**（补 B89/B90 回执） |

---

## 1. 我本轮改的契约（v1.33，已落并自检）

1. §5.3 **`pageId` 双写**：同一次请求的 USER 与 ASSISTANT 两行 `page_id` 相同；校验失败必须在 SSE 首字节前落 JSON。
2. §3.11 + §4.1 **`cardOrigin` 增第四值 `AUTO`**（A104 产出，落库持久，≠ `SUGGEST` 的内存指纹）。
3. §5.9 `GET /api/meta/enums` 的 `subject` 与 `labels.subject` **必须由词表生成**，其余枚举仍可静态维护。

端点 68 / 表 22 不变。

---

## 2. 顺序与依赖（照这个顺序做，别并行跳）

```
波 0  B93                          （30 分钟，清审计欠账）
波 1  A127+A128  →  B92/B59        （0.7 人日，关掉包 C）
波 2  A129       →  B95            （0.2 人日，消掉两套学科真相）
波 3  B67→B68→B69→B70              （1.2 人日，纯前端，包 D 收口）
波 4  A104       →  B74            （1.3 人日，包 F 收口）
波 5  清账：清单/进度/契约回写、判不做项归档
```

---

## 3. 波 0 —— B93 补 B89/B90 回执（前端，0.1 人日）

- **背景**：`docs/agent-todos-028-impl-001.md:11-12` 记「被环境阻塞」，但库内 `subject.TESTSUB` 一度 `ACTIVE`、现为 `DISABLED` —— 有人跑过收尾动作，**没有回执**。
- **做法**：`insert into subject(code,label,origin,status,sort_order) values('TESTSUB','测试学科','ADMIN','ACTIVE',99);` → 刷新前端学科下拉应多一项 → 再 `update subject set status='DISABLED' where code='TESTSUB';` → 下拉应少一项。
- **判据（回执里必须贴）**：两条 SQL 的返回行数 + 两次下拉项数（`MATH`/`NETWORK` + `TESTSUB` = 3 项 vs 2 项）。只写「已验过 API」不算完成。

---

## 4. 波 1 —— A127 + A128 → B92（关掉包 C）

### A127 —— `message.page_id` 落库与下发（后端，0.4）

- 迁移（与 A104 分开，**本波只用 V16**）：`V16__message_page_id.sql`
  `alter table message add column page_id bigint references page(id);`
  `create index ix_message_page on message(page_id) where page_id is not null;`
- `demo/src/main/java/com/glean/domain/entity/Message.java` 加 `pageId`；`MessageResponse`（`GET /api/sessions/{id}/messages` 的元素）加 `pageId`。
- 写入点在追问落库处：带 `pageId` 时 **USER 行与 ASSISTANT 行同时写同值**（契约 §5.3 v1.33）。
- 判据：① 一次带 `pageId` 的追问后 `select count(*) from message where page_id is not null` ≥ **2**；② `GET /messages` 每条都带 `pageId` 键（无则 `null`）；③ 老消息不受影响。

### A128 —— `pageId` 三类校验与错误形态（后端，0.3）

- 页不存在或非本人 → `GLEAN-2006`；页 `status <> 'parsed'` → `GLEAN-2009`；两处都必须在 **SSE 首字节之前**返回。
- 判据：三个测试（正常 / 2006 / 2009），且每个测试断言 `Content-Type: application/json`（`Accept: text/event-stream` 下也一样——这是 A126 修好后应得的形状）。

### B92 / B59 —— 消息内题目卡（前端，0.3，等 A127）

- `web/src/views/HomeView.vue`：消息有 `pageId` 时，其下方渲染题目卡（复用 `AnswerIndexCard.vue`），数据 `GET /api/questions?pageId={pageId}`；**不要**用 `pageId` 猜题号，也不要在前端配对 USER/ASSISTANT。
- 无 `pageId` 的消息不渲染占位；403/404 显示一行文案而不是破图。
- 判据：挂页追问 → 刷新页面后卡片仍在；取消挂页的会话里没有任何卡片位。

---

## 5. 波 2 —— A129 → B95（0.2 人日）

### A129 —— `/api/meta/enums` 的 `subject` 改由词表生成（后端，0.1）

- `demo/src/main/java/com/glean/controller/MetaController.java`：`ENUMS.put("subject", ...)` 与 `LABELS.put("subject", ...)` 改为从 `SubjectOptionService`（ACTIVE、按 `sortOrder`）动态生成；其余枚举保持静态。
- 端点仍 `permitAll`（词表是公开信息，别顺手加鉴权）。
- 判据：`TESTSUB` 为 ACTIVE 时 `/api/meta/enums` 的 `subject` 含 `TESTSUB`，置 DISABLED 后不含；`labels.subject` 与 `label` 同源。

### B95 —— 前端清掉学科硬编码（前端，0.1）

- `web/src/api/types.ts:14` `export type Subject = 'MATH' | 'NETWORK'` → 改为 `string`（已有 `SubjectCode`），全仓引用点跟着改。
- `web/src/stores/upload.ts:23` `const subject = ref<string>('MATH')` → 空串或词表首项，不得写死。
- `web/src/composables/useSubjects.ts:19` 的 `if (code === 'MATH')` 兜底与 `:50` 的 `?? 'MATH'`：保留**唯一一处**兜底映射（用于词表请求失败），并把 `?? 'MATH'` 改成 `entries[0]?.code ?? ''`。
- 判据：`grep -r "MATH" web/src` 只剩兜底映射与文案常量；`typecheck` 通过；学科下拉在有 3 项词表时显示 3 项。

---

## 6. 波 3 —— B67→B70 个人库重组（前端，1.2 人日，**不需要后端**）

> `GET /api/sediments` 已支持 `subject` / `status` / `knowledgePointId` / `q` / `sort`（契约 §5.5），**不要新增端点、不要改契约**。

- **B67 一行一条沉淀**：`web/src/views/LibraryView.vue` 增「沉淀」视图（新建 `web/src/components/SedimentListPanel.vue`），每行：题面摘要（`stemMd` 截断）+ 学科徽标 + 状态徽标 + 掌握度 + 时间；`GET /api/sediments?size=20` 分页。
- **B68 标签映射**：`knowledgePointIds` → 名称（复用现有知识点树数据 + `useSubjects`），状态文案走 `copy.ts`，**不要自己拼中文**。
- **B69 筛选条 + URL 同步**：学科（走 `meta/subjects`）/ 状态 / 知识点三项，写进 query 串并用 `router.replace`；刷新/后退不炸。
- **B70 按角色显隐**：普通用户隐藏「公共库」页签（B71 已做，别回退）；知识点树在窄屏降级为折叠筛选器；空账号给空态文案而不是空白。
- 判据：① 普通用户进 `/library` 时 `/api/public/` 请求数 **= 0**（回归项，不许退化）；② 筛选后刷新，URL 与结果一致；③ 一条沉淀只占一行（不再是一条一行一个卡片大块）。

---

## 7. 波 4 —— A104 → B74（1.3 人日，包 F 收口）

### A104 —— 卡片自动生成任务（后端，0.9）

- 迁移 `V17__card_origin_auto.sql`：放宽 `card_origin_check` 到 `('MANUAL','SEDIMENT','SUGGEST','AUTO')`。
- 新类 `demo/src/main/java/com/glean/task/CardAutoTask.java`：`@Scheduled(cron = "0 30 4 * * *")`
  - 逐用户判断：`pending + confirmed` 沉淀数 **≥ 3**；该用户**当天还没有** `origin='AUTO'` 的卡。
  - 从最近的 `confirmed` 沉淀里取 1 条生成卡（`role='TYPICAL'`，`origin='AUTO'`），幂等（同日重跑不翻倍）。
  - 沉淀 < 3 的用户**一张都不建**；失败只记 WARN，不影响其它用户。
- 判据：① 造一个 3 条沉淀的用户，跑一次任务后 `select count(*) from card where origin='AUTO'` ≥ 1；② 同一天再跑一次，数量不变；③ 沉淀 2 条的用户仍为 0。

### B74 —— 「系统生成」徽标（前端，0.4）

- `web/src/utils/copy.ts` 增 `originAuto: '系统生成'`；`CardListPanel.vue` / `CardDetailView.vue` 四下徽标按 `origin` 选文案（`MANUAL` 手动创建 / `SEDIMENT` 来自沉淀 / `SUGGEST` 采纳建议 / `AUTO` 系统生成）。
- 判据：卡片列表与详情都能看到「系统生成」；另外三态文案**一个字都不许改**。

---

## 8. 波 5 —— 清账（我这边）

| 动作 | 谁 |
|---|---|
| `docs/acceptance-checklist-001.md` §B：B-02/B-03/B-07 三条误报标注「已澄清」；B-09 标「已定案 `replaceState`」；B-01 待 A127 落地后关闭 | 我 |
| `docs/progress-001.md` §9 追加本轮五波与完成度 | 我 |
| `docs/refactor-consolidated-001.md` 附录追加 v1.33 路线 | 我 |
| 交付回执核实 + 契约回写（若有实现与契约的新差异） | 我 |

---

## 9. 全局纪律（违反则整批退回）

1. **不许造假**：不建 `session.kind`、不伪造 `questionId`/`anchors`、不做打字机假流式、不给 `cardOrigin` 再编新值。
2. **回执必须带证据**：SQL 返回行数 / 接口状态码 / 页面断言结果，三者至少其一，禁止「已验证」四个字。
3. **环境自己起**：缺 docker / 缺服务 / 缺测试学科，自己 `docker start` + `run_in_background` 起服务 + 造数据，**不得把「环境没起」写成阻塞结论**；起服务前先 `netstat -ano` 看端口归属，不抢别人的实例。
4. **契约不是可选项**：实现与契约不符时，先回执说明，由我改契约；不得让代码与文档各说一套。

---

## 10. 本轮明确不做

- 单题 CRUD（B-05，契约确无此端点，本期不开）。
- 学科种子补到 10 项（等管理页验收后再补，所有者已裁定）。
- 学科管理页 B57（同上）。
- `card.origin=SUGGEST` 落表（A124，已判不落）。
