# frontend-todos-003 实施记录 002：B18 / B19 / B20 / B22 完成

- 日期：2026-11-21
- 针对文档：`docs/agent-todos-003.md`（B 段 B18–B22、C 段口径）
- 衔接：`docs/frontend-todos-003-impl-001.md`（v1.0：两个用户报的 bug + B16 + B17）
- 纪律：本文件是**新增**记录，不改写 `agent-todos-003.md`，也不改写 `frontend-todos-003-impl-001.md`。
- 范围：只动 `web/`。未改 `demo/`、未改契约文件、未改 mock、未引入 axios。

---

## 0. 结论

| 条目 | 状态 | 依据 |
|---|---|---|
| B18 个人库 `LibraryView` + `KnowledgePointView` | 已完成 | UI 走查 + 截图 |
| B19 卡片三页 `CardList / CardEdit / CardDetail` | 已完成 | UI 走查 + 截图 |
| B20 复习 `ReviewHome / Session / Result / Stats` | 已完成 | UI 走查 + 截图 |
| B22 相似沉淀区块 | 已完成 | 做在 `KnowledgePointView.vue`，空数组整块不渲染 |
| B21 公共库只读 | **未开工（阻塞）** | `GET /api/public/library/tree` 仍 404 `GLEAN-2006`（A24 未落） |

闸门：`npm run typecheck` exit 0、`npm run check:copy`「文案检查通过：无裸中文、无禁词」exit 0、`npm run build` `✓ built in 6.27s`。

---

## 1. B18：个人库树 + 知识点详情

- `web/src/api/library.ts`（新）：`getLibraryTree(subject?)`、`getKnowledgePoint(id)`。
- `web/src/views/LibraryView.vue`：学科切换（MATH/NETWORK）→ `el-tree`（`node-key="knowledgePointId"`、默认展开、`:props` 用 `name/children`），节点标题右侧显示「N 条沉淀」；`sedimentCount === 0` 显示「陌生」标签但节点**仍然可见**（B18 验收）；`unmountedCount > 0` 显示「未挂载沉淀 N 条」。
- `web/src/views/KnowledgePointView.vue`：code、掌握度、样本数、描述、我的沉淀、公共题。

## 2. B19：卡片三页

- `web/src/api/cards.ts`（新）：`listCards / createCard / getCard / patchCard / deleteCard / addCardSediments / removeCardSediment / suggestCard`。
- `CardListView.vue`：分页（`total > size` 才显示分页器）、空态、「新建卡片」入口。
- `CardEditView.vue`：知识点下拉由 `getLibraryTree` 拍平（`'· '` 缩进层级）；沉淀多选来自 `listSediments({ status: 'confirmed', size: 50 })`；「让系统建议」调 `suggestCard`，展示 `items` 与 `mergeablePairs` 数量，「采纳建议」回填标题/概述/沉淀 id。
- `CardDetailView.vue`：典型/细节两组；`addCardSediments(..., 'TYPICAL' | 'DETAIL')`；第 4 个 TYPICAL 触发 `GLEAN-4006`，把 `details.reason` 原文放进 warning alert（B19 验收）；删除卡片后**只删卡片、不删沉淀**（`ElMessageBox.confirm` 二次确认后 `deleteCard`）。

## 3. B20：复习

- `web/src/api/reviews.ts`（新）：`listDue / createReviewSession / recordReview / getReviewSession / getReviewStats`。
- `web/src/stores/review.ts`（新）：创建会话时后端只给 `items`，之后 `GET /api/reviews/sessions/{id}` 只回摘要与 records，因此题面靠 store 保存；F5 后按 `listDue` 尽力还原。
- `ReviewHomeView.vue`：到期列表；`imageAvailable=false` 显示「原图已清理，题干仍可用」且**不发图片请求**；可展开答案；空态给「去解题」。
- `ReviewSessionView.vue`：四档自评 `AGAIN / HARD / GOOD / EASY`（类型依次 danger/warning/primary/success）；显示进度与用时；`recordReview` 成功后前进，评完跳结果页；`GLEAN-5003` 等错误直接显示错误码。
- `ReviewResultView.vue` / `ReviewStatsView.vue`：完成度与统计四宫格（`dueToday / learnedTotal / streakDays / nextDueAt`）+ 掌握度分布条（键 `'0'..'3'`）。

## 4. B22：相似沉淀

- 位于 `KnowledgePointView.vue` 沉淀行的展开区，`getSimilarSediments(id, 5)`。
- **空数组时整块不渲染**（B22 验收），请求异常吞成空数组，不弹红错。

## 5. 契约层新增

`web/src/api/sediments.ts`（`listSediments / listPendingSediments / getPendingCount / getSimilarSediments`）、`library.ts`、`cards.ts`、`reviews.ts`；`web/src/api/types.ts` 追加 `GateReportEntry / GateRule / SedimentSummary / Sediment / SimilarSediment / LibraryNode / LibraryTree / KnowledgePointSediment / PublicQuestionBrief / KnowledgePointDetail / CardItemRole / CardSummary / CardItem / CardDetail / CardSuggestionItem / MergeablePair / CardSuggestion / ReviewDueItem / ReviewDueResponse / ReviewRecordOutcome / ReviewSessionRecord / ReviewSessionDetail / ReviewStats`。

所有写请求 body 一律 `JSON.stringify`（`apiFetch` 不自动序列化）。

## 6. UI 走查证据

脚本 `web/.tmp/ui-todos003.mjs`（Playwright + 本机 Chrome，真后端 8080，1440×900）：**10/10 PASS**

- 登录进入工作台
- 待定区渲染（空态文案正常）
- 个人库树可见（2 个节点：函数极限、洛必达法则，均显示「陌生」）
- 知识点详情渲染（`/library/1`）
- 卡片列表 / 卡片编辑页渲染
- 复习首页 / 复习统计渲染（4 格）
- 无请求打到 mock 5174
- 无页面异常

截图目录 `web/.tmp/shots/`：`b17-pending.png`、`b18-library.png`、`b18-knowledge-point.png`、`b19-card-list.png`、`b19-card-edit.png`、`b20-review-home.png`、`b20-review-stats.png`。

## 7. 遗留与阻塞

1. **B21 公共库**：`GET /api/public/library/tree` 404 `GLEAN-2006`，等后端 A24；前端入口留在知识点页，端点落地后再接。
2. 空库账号只验证了空态与骨架；**有数据的路径**（真实沉淀到期、卡片加满 4 个 TYPICAL）需沉淀抽取真实产出后再走一遍。
3. 后端题级 `POST /api/questions/{id}/crop` 仍是空实现（返回原题、`questionCount` 不变），UI 已加「这个框没生成新题」提示兜底；属后端范围。
4. 包体仍 >500kB（`MarkdownView` chunk 1.35MB / gzip 440kB，katex + hljs 全量），M2 阶段接受。

---

## 8. 补记（2026-11-21 晚）：B21 公共库已开工并完成

上一版本把 B21 记为“阻塞”，依据是我探测了 `GET /api/public/library/tree` 得到 404——**这个路径在 api-spec 里不存在，是我的错误**。按契约 §5.8（`api-spec.md:948-961`）复测，三个只读端点均已就绪。

### 8.1 契约实测（直连 8080）

| 端点 | 结果 |
|---|---|
| `GET /api/public/knowledge-points?page&size&subject&level&parentId` | 200，分页包，当前 `total=2` |
| `GET /api/public/knowledge-points/{id}` | 200（`descriptionMd` / `aliases` / `prereqIds` / `relatedIds` / `publicQuestionCount`） |
| `GET /api/public/questions/{id}` | 404 `GLEAN-6001`（端点存在，库中无公共题） |

现有公共知识点：`id=1 MATH.LIMIT level=1`、`id=2 MATH.LIMIT.LHOSPITAL level=3`；`parentId` 均为 `null`，即**公共库是平铺分页列表，不是树**。

### 8.2 实现

- `web/src/api/public.ts`（新）：`listPublicKnowledgePoints({subject,level,parentId,page,size})`、`getPublicKnowledgePoint(id)`、`getPublicQuestion(id)`；`GLEAN-6001` 由 `ApiError` 透出给调用方。
- `web/src/api/types.ts` 追加 `PublicKnowledgePointSummary`、`PublicKnowledgePointDetail`、`PublicQuestion`。
- `web/src/views/LibraryView.vue`：改为 `el-tabs` 两个页签——「个人库」保留原有树；「公共库」为平铺列表（`code` / 层级标签）、分页（`total > size` 才出现）、点击开只读详情弹窗（说明、别名、前置、相关、公共题数量）。**没有任何写入口**。
- `web/src/views/KnowledgePointView.vue`：个人知识点页的「公共题」列表每行加「看这道公共题」；`GLEAN-6001` 时该行转灰态「未挂载」标签并禁用按钮，**不弹红错、不阻断页面**；能取到时弹只读详情（题干、方法、解法、答案、易错、来源 `provenance` 原样展示）。
- `web/src/utils/copy.ts` 新增 `library.*`：`unmounted / viewPublic / publicDetailTitle / publicAnswerLabel / publicMethodLabel / publicSolutionLabel / publicPitfallsLabel / publicProvenanceLabel / publicEmptyField / publicTab / publicIntro / publicEmpty / publicLevelPrefix / publicQuestionCountPrefix / publicQuestionCountSuffix / publicAliasesPrefix / publicPrereqPrefix / publicRelatedPrefix / publicClose / publicLoadFailedList / publicDetailFailed`。

### 8.3 闸门与证据

- `npm run typecheck` exit 0、`npm run check:copy`「文案检查通过：无裸中文、无禁词」exit 0、`npm run build` `✓ built in 6.46s`。
- UI 走查 `web/.tmp/ui-public.mjs`：**5/5 PASS**
  - 公共库列表渲染（2 条：函数极限 `MATH.LIMIT` 层级 1、洛必达法则 `MATH.LIMIT.LHOSPITAL` 层级 3）
  - 公共知识点详情弹窗打开
  - 公共库无写入口（只读）
  - 无请求打到 mock 5174
  - 无页面异常
- 截图：`web/.tmp/shots/b21-public-list.png`、`b21-public-detail.png`。

### 8.4 仍未验证

「未挂载」灰态只有等公共题入库、且个人知识点引用到已下架公共题时才会出现；当前 `publicQuestionCount` 全为 0，只能靠伪造 id 命中 6001，无法在 UI 上自然触发。等入库后我再补一次走查。
