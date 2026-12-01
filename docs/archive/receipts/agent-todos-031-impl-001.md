# 前端回执：031 波 0 / 波 2 / 波 3

日期：2026-11-29
对应派单：`docs/agent-todos-031.md`（契约 v1.33）

## 结论表

| 项 | 状态 | 证据 |
| --- | --- | --- |
| 波0 B93（补 B89/B90 回执：SQL + 下拉项数） | 完成 | §1：`UPDATE 1` ×2 + `ui-b93.mjs` 3/3 + 3/3 |
| 波0 B90 补强（`Idempotency-Key` / `questionCount` / 强刷后 stats 只 1 次） | 完成 | §1.2：`ui-026-real.mjs` **18/18** |
| 波2 B95（学科词表化：删 `Subject` 联合类型、上传默认学科不再写死 MATH） | 完成 | §2：typecheck 0 + `grep` 只剩唯一兜底 + `ui-b93` 3 项下拉 |
| 波3 B67（个人库「沉淀」列表） | 完成（掌握度列部分达成，见 CONTRACT-ISSUE） | §3：`ui-b67.mjs` **22/22** |
| 波3 B68（标签来自 `copy.ts`） | 完成 | §3：断言页面不出现 `PENDING/CONFIRMED/draft/USER_EDIT/SYSTEM_GUESS` 等枚举原文 |
| 波3 B69（三筛选写 URL、刷新一致） | 完成 | §3：状态/知识点筛选进 query，`清空筛选`后 query 干净 |
| 波3 B70（普通用户 `/api/public/` = 0、窄屏降级、空态） | 完成 | §3：`/api/public/` 命中 0；900px 下无树、出现知识点筛选器 |
| 波1 B92（消息内题目卡） | 未开始 | 依赖 A127/A128：`Message.java` 无 `pageId`、migration 只到 V15 |
| 波4 B74（「系统生成」徽标） | 未开始 | 依赖 A104：无 `CardAutoTask`、`cardOrigin` 仍三值 |

## 1. 波 0：B93 + B90 补强

### 1.1 B93（下拉项数跟着词表走）

| 步骤 | 命令 | 结果 |
| --- | --- | --- |
| 启用测试学科 | `update subject set status='ACTIVE' where code='TESTSUB'` | `UPDATE 1` |
| 抓页面 | `node .tmp/ui-b93.mjs active` | **3/3**：项数 3、items `["数学","计算机网络","测试学科"]`、无 pageerror |
| 停用测试学科 | `update subject set status='DISABLED' where code='TESTSUB'` | `UPDATE 1` |
| 再抓页面 | `node .tmp/ui-b93.mjs disabled` | **3/3**：项数 2、items `["数学","计算机网络"]`、无 pageerror |

截图：`web/.tmp/shots/b93-active.png`、`b93-disabled.png`。库已回到 `DISABLED`。

### 1.2 B90 补强（真链路，无桩）

`web/.tmp/ui-026-real.mjs` 新增两条断言 + 收 `POST /api/pages` 的响应体，**18/18 PASS**：

- `B90 建页请求带 Idempotency-Key` → `keys=1 first=ae82d67c`
- `B90 建页响应 questionCount ≥ 1` → `questionCount=1 status=parsed`
- `B90 强刷后 /me/stats 仍只 1 次` → `calls=1`

## 2. 波 2：B95 学科词表化

| 改动 | 位置 |
| --- | --- |
| 删掉 `export type Subject = 'MATH' \| 'NETWORK'`，只留 `SubjectCode = string` | `web/src/api/types.ts:14` 附近 |
| 引用点改 `SubjectCode` | `web/src/api/reviews.ts`、`web/src/api/questions.ts`、`web/src/api/sediments.ts` |
| 上传默认学科不再预置 `'MATH'`，改空串、由组件在词表到达后填首项 | `web/src/stores/upload.ts:23` + `web/src/components/UploadPanel.vue` 的 `onMounted` |
| 唯一兜底映射（只给「词表没拉到」用） | `web/src/composables/useSubjects.ts:18-22` 的 `fallbackLabel` 与 `labelOrNull`（后者不兜底、直接不渲染） |
| `defaultSubject` 由 `?? 'MATH'` 改 `entries[0]?.code ?? ''` | `web/src/composables/useSubjects.ts:50` |

自查：`grep -n "'MATH'" web/src` 只剩 `useSubjects.ts` 的兜底、`copy.ts` 两条文案键、两处注释；`npm run typecheck` exit 0。

## 3. 波 3：B67–B70

### 3.1 改了什么

| 文件 | 内容 |
| --- | --- |
| `web/src/components/SedimentListPanel.vue`（新） | 一行一条：`#id` / 学科（词表徽标）/ 状态徽标 / 题面摘要 / 知识点 / 掌握度 / 更新时间；表头行；`PAGE_SIZE=20`；`watch` props 变化回第 1 页；`defineExpose({reload})`。题面摘要不渲染公式，用 `plainMath()` 把 `\frac{a}{b}`→`a/b`、`\lim`/`\to`/`\sin` 等映射成可读文本后再截 60 字（列表里塞 KaTeX 会把行撑开，详情页仍是完整渲染） |
| `web/src/views/LibraryView.vue` | 「知识点 / 沉淀」视图切换；筛选条（状态、知识点、清空）；`syncQuery()` 用 `router.replace` 把 `view/subject/status/kp` 写进 URL；窄屏（<1024）知识点树降级为「跳到知识点」下拉 + 说明文案；`loadAllKnowledgePoints()` 用整棵树做 id→名称 |
| `web/src/utils/copy.ts` | `library` 段新增视图/筛选/表头/空态/降级说明等键（含 `colId/colSubject/colStatus/colStem/colKp/colMastery/colTime`） |

### 3.2 验收（`web/.tmp/ui-b67.mjs`，拦截式 22/22）

| # | 断言 | 结果 |
| --- | --- | --- |
| 1 | 沉淀视图一行一条（3 条 → 3 行） | PASS |
| 2 | 行内有题号 `#301` | PASS |
| 3 | 学科显示词表名「数学」 | PASS |
| 4 | 知识点显示「极限 · 重要极限」 | PASS |
| 5 | 掌握度位显示占位「—」 | PASS |
| 6 | 更新时间本地化 `2026-11-29 09:10` | PASS |
| 7 | 页面不出现后端枚举原文（`PENDING/CONFIRMED/DISCARDED/SELF/SYSTEM/pending/confirmed/draft`） | PASS |
| 8 | 状态筛选写进 URL `status=pending` | PASS |
| 9 | 状态筛选传给接口 `status=pending` | PASS |
| 10 | 状态筛选后只剩 1 条 | PASS |
| 11 | 直接带 query 刷新后筛选仍生效 | PASS |
| 12 | 刷新后仍停在「沉淀」视图 | PASS |
| 13 | 知识点筛选写进 URL `kp=12` | PASS |
| 14 | 知识点筛选传给接口 | PASS |
| 15 | 清空筛选后 query 干净 | PASS |
| 16 | 清空后回到全量 3 条 | PASS |
| 17 | 普通用户 `/api/public/` 请求数 = 0 | PASS |
| 18 | 900px 下出现知识点筛选器 | PASS |
| 19 | 900px 下不渲染整棵树 | PASS |
| 20 | 900px 下有降级说明 | PASS |
| 21 | 空数据给空态 | PASS |
| 22 | 无页面异常 | PASS |

截图：`web/.tmp/shots/b67-list.png`（1440 列表）、`b67-narrow.png`（900 降级）、`b67-empty.png`（空态）。

### 3.3 写脚本时踩的坑（不是产品缺陷）

- `el-radio-button` 的真实 `input` 被 `<span class="el-radio-button__inner">` 盖住，`getByRole('radio')` 点不动 → 改点 `.el-radio-button__inner`。
- 我的桩第一版把 sediment 状态写成大写 `PENDING/CONFIRMED/DISCARDED`，而契约 §3.4（`api-spec.md:264`、`:499`、`:551`）是小写 `draft/pending/confirmed` → 组件按契约实现，桩错了。改成小写后 22/22。
- 空态文案分两条（有筛选 / 无筛选），断言只认「还没有沉淀」会误判 → 改断言「包含『还没有』」。

## 4. CONTRACT-ISSUE（B67 的「行内显示掌握度」只能算部分达成）

`GET /api/sediments` 列表项实测字段只有：
`{id, subject, stemMd, methodMd, status, errorCauseSource, knowledgePointIds, confidence, createdAt, updatedAt}`

- **没有 `mastery`**：掌握度在 `review_item` 上，列表不返回。库里 `sediment` 表虽然有 `knowledge_point_names` 列，但响应也不下发**知识点名称**。
- 前端处理：知识点名称用「整棵知识点树 + `knowledgePointIds`」在客户端翻译（一次 `GET /api/library/tree`，不新增端点）；掌握度无从获得，列位显示「—」并带 title 说明「列表接口不含掌握度，进详情查看」。
- 要让 B67 完整达成，需要契约在列表 DTO 里补 `mastery`（或提供能一次取到的批量口径）。**我没有自己加字段，也不打算在列表里逐条打详情接口**（20 条就是 20 次请求）。

## 5. 三闸门

| 闸门 | 结果 |
| --- | --- |
| `npm run typecheck` | exit 0 |
| `npm run check:copy` | 文案检查通过：无裸中文、无禁词 |
| `npm run build` | ✓ 6.35s；`index-CJJXWXye.js` 1,110.42 kB / gzip 368.55 kB；`LibraryView-Dxc-599U.js` 14.60 kB / gzip 4.82 kB（独立 chunk） |

## 6. 还没做的（等后端）

| 项 | 阻塞点 | 落地后的前端动作 |
| --- | --- | --- |
| B92 消息内题目卡 | A127/A128：`Message` 无 `pageId`、migration 只到 V15 | `SessionMessage` 加 `pageId`，助手气泡里按 `pageId` 渲染 `<PageResultPanel>` |
| B74「系统生成」徽标 | A104：无 `CardAutoTask`、`cardOrigin` 仍三值 | `CardOrigin` 加 AUTO，`CardListPanel`/`CardDetailView` 补徽标 |

## 7. 复跑

```powershell
cd D:\javaspace\Agent\Glean\web
$env:TEMP='D:\javaspace\Agent\Glean\web\.tmp-browser'; $env:TMP=$env:TEMP
node .tmp\ui-b93.mjs active     # 需先 update subject set status='ACTIVE' where code='TESTSUB'
node .tmp\ui-b93.mjs disabled   # 跑完记得停用
node .tmp\ui-b67.mjs            # 22/22，拦截式
node .tmp\ui-026-real.mjs       # 18/18，真链路
```
