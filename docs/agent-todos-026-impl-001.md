# todos-026 §2 前端实施记录（B81–B87）

- 针对文档：`docs/agent-todos-026.md` §2（B81–B87）
- 契约基线：`docs/api-spec.md` **v1.29**（2026-11-28）§4.1 / §5.2 / §5.9
- 只新增，不改写 `agent-todos-026.md` 与既有的 `frontend-todos-*` / `closeout-*` 记录
- 记录时间：2026-11-28

## 0. 结论表

| 项 | 状态 | 验收方式 |
|---|---|---|
| **B81** 导入 summary 五键 | 完成 | 真后端 9/9（`ui-b80.mjs`）+ 全仓 0 命中 `ci-import-summary-keys` |
| **B82** `GLEAN-2010` / `GLEAN-2011` 分支 | 完成 | 拦截式（见 §3）+ 代码路径可读 |
| **B83** 写库探针自清 | 完成 | 连跑 3 次：`public_question` 40→40、`validated AND error_count>0` 0→0 |
| **B84** 工作台「贴题」入口 | 完成（真链路待后端） | 拦截式 6 条；后端 `POST /api/pages`（text）仍 400 `GLEAN-9001`（A118 未落） |
| **B85** `card.origin` 徽标 | 完成 | 代码 + 类型；真数据无 `origin` 值（库内卡 0 张 → 需造） |
| **B86** 我的页六组统计 | 完成（真链路待后端） | 拦截式 5 条；`GET /api/me/stats` 仍 404（A121 未落） |
| **B87** 学科词表 + 改学科 | 完成（词表真链路待后端） | 拦截式 5 条；`GET /api/meta/subjects` 仍 404（A122 未落），`PATCH .../subject` 未探 |

## 1. 代码改动

| 文件 | 改动 |
|---|---|
| `web/src/api/me.ts`（新） | `MyStats*` 六组类型 + `getMyStats()`（`GET /me/stats`）。注释写明「『我的』页唯一数据源，不许用列表接口拼算」 |
| `web/src/api/meta.ts` | `SubjectEntry{code,label,questionCount,sortOrder}`、`subjectsCache`、`getSubjects()`（sortOrder→code 排序，失败清缓存）、`refreshSubjects()` |
| `web/src/api/pages.ts` | `CreatePageInput` 拆 **image / text** 两形态；text → `form.append('text')` + `source=PASTE`；`subject` 改 `string` 且可选 |
| `web/src/api/questions.ts` | `patchQuestionSubject(id, subject)`（`PATCH /questions/{id}/subject`）；`SolveInput.subject` 改 `string` |
| `web/src/api/types.ts` | `CardOrigin`、`CardSummary/CardDetail.origin?`、`SubjectCode = string`（实体字段不再用 `Subject` 联合类型收窄，8 处） |
| `web/src/api/library.ts` / `public.ts` | 学科参数由 `Subject` 放宽为 `string` |
| `web/src/composables/useSubjects.ts`（新） | 词表单飞加载 + `options/hasOptions/defaultSubject/labelOf/load/refresh`；失败清空并可重试 |
| `web/src/stores/upload.ts` | `subject: ref<string>`；新增 `startText(text)`（无压缩段，40→70→100；9004 倒计时同规则） |
| `web/src/components/UploadPanel.vue` | 学科 `el-radio-group` → `el-select`（词表驱动）+「刷新学科」 |
| `web/src/views/WorkbenchView.vue` | 「贴题」入口 + 弹窗（`maxlength=4000`、实时字数、超长禁用）；成功后走与图片**完全相同**的 page 渲染链路 |
| `web/src/views/ProfileView.vue` | 重写：只调一次 `/me/stats`，六组统计卡；失败显示「暂时取不到统计」，不显示假数字 |
| `web/src/views/CardListView.vue` / `CardDetailView.vue` | `origin` 徽标（手动创建 / 来自沉淀 / 采纳建议），缺省按手动创建 |
| `web/src/views/LibraryView.vue` | 学科切换改词表驱动（删写死 radio） |
| `web/src/views/SolveView.vue` | 「改学科」→ `PATCH` 成功后**原地更新**学科标签；学科名走 `labelOf()` |
| `web/src/views/admin/AdminPublicQuestionsView.vue` | 学科筛选走词表；summary 五键渲染；`GLEAN-2010` 只清空文件、`GLEAN-2011` 关弹窗并重新预检 |
| `web/src/utils/copy.ts` | `workbench`（贴题/学科 16 键）、`cards`（origin 4 键）、`me`（22 键）、`admin`（`importSummaryUnchanged: '未变'`、`importRevalidateNotice`） |

行为测试用的稳定钩子（新增，纯语义类名）：`.text-entry`、`.text-dialog__input`、`.text-dialog__submit`、`.subject-select`、`.solve-subject`、`.solve-subject-change`、`.subject-dialog`。

## 2. 关键实现说明

- **B84 超长处理**：`el-input` 的 `maxlength=4000` 会把输入钳制到 4000（实测填 4100 字后 `value.length === 4000`），所以「超 4000 禁用且不发请求」在 UI 层表现为**钳制 + 无请求**，而不是「允许输入再报错」。这比「输入后才报错」更少一次无效交互。
- **B86 只有一个请求**：`ProfileView` 不再调用 `listQuestions/listSediments/listCards/listDue` 拼算（旧实现是 4 个列表接口 + 本地累加），现在只打 `/me/stats`；失败时整块替换为占位，不给 0 值冒充满意数据。
- **B87 改学科**：只改 `question.subject`，**不重算已完成解答**（契约明写）——前端仅原地替换标签，不重新拉列表、不触发 solve。
- **B87 无写死词表**：`web/src` 里 `'MATH' | 'NETWORK'` 只剩 4 处**文案映射/兜底**（`api/types.ts:14` 联合类型、`useSubjects.ts:19-20` 与 `:50`、`stores/upload.ts:23` 初值、`PendingView.vue:74-75` 文案），没有任何写死下拉数组。

## 3. 验收

### 3.1 B81/B82/B83（真后端，`admin_demo`）

- `web/.tmp/ui-b80.mjs`：**9/9**；summary 显示五段「新增/更新/未变/冲突/错误」；坏 CSV → `错误 1` 且执行禁用；好 CSV → `新增 2` → 执行 → 回滚 `已删除 2`。
- **B83 连跑 3 次（含一次超时中断）**：每次都打印 `[cleanup] DELETE n`；跑前/跑后 `select count(*) from public_question` = **40 / 40**；`select count(*) from public_import_batch where status='validated' and error_count>0` = **0 / 0**。
  - 修正一处判据：表名是 **`public_import_batch`**（不是 `import_batch`），`error_count` 列在该表上。
  - 清理逻辑放在脚本**最外层 finally**，超时/异常也执行（第 3 次运行超时后仍清干净，是这条判据的直接证据）。

### 3.2 B84/B86/B87（拦截式，`web/.tmp/ui-026.mjs`）16/16

```
PASS  B84 工作台有「贴题」入口
PASS  B84 输入框钳制在 4000 字（maxlength）  len=4000
PASS  B84 超长文本不发请求  pages=0
PASS  B84 纯文本建页后进入题目列表
PASS  B84 请求体是 text + source=PASTE
PASS  B84 纯文本页不请求原图  files=0
PASS  B86 六组统计卡  cards=6
PASS  B86 me/stats 只请求 1 次  calls=1
PASS  B86 数值来自 /me/stats
PASS  B86 失败时显示占位提示  暂时取不到统计
PASS  B86 失败时不显示假数字  cards=0
PASS  B87 学科下拉来自 /api/meta/subjects
PASS  B87 词表里的新学科出现在下拉里  数学 网络 物理
PASS  B87 改学科调用 PATCH  calls=1
PASS  B87 改完原地生效（不刷新）  数学 -> 物理
PASS  无页面异常
```

截图：`web/.tmp/shots/b84-b86-b87.png`（详情页改学科后「物理」+ toast「学科已更新」）、`web/.tmp/shots/b80-import-rollback.png`（导入五段 summary + 回滚结果）。

### 3.3 闸门

- `npm run typecheck` exit 0
- `npm run check:copy`「文案检查通过：无裸中文、无禁词」
- `npm run build` `✓ built in 11.19s`；主入口 `index-DpGocwPX.js` **1082.03 kB / gzip 359.08**（上一版 1080.50 / 358.50），`echarts|zrender` 主入口仍然 **0** 命中；`WorkbenchView` 33.58 kB、`SolveView` 9.96 kB、`ProfileView` 3.06 kB、`AdminPublicQuestionsView` 11.43 kB 各自独立 chunk。

## 4. 未完成 / 待后端

| 事项 | 卡在哪 |
|---|---|
| B84 真链路 | `POST /api/pages`（只有 `text`）→ 400 `GLEAN-9001`（A118 未落） |
| B86 真链路 | `GET /api/me/stats` → 404 `GLEAN-2006`（A121 未落） |
| B87 词表真链路 | `GET /api/meta/subjects` → 404（A122 未落）；`PATCH /api/questions/{id}/subject` 未探到实现 |
| B85 真数据 | 库内 `card` 0 张、且无 `origin` 字段值可读（v1.29 列已加但无数据），需造三张不同 origin 的卡 |
| 导入 summary 键名 | 契约 `api-spec.md:1168` 写 `skip`，实测后端返回 **`unchanged`**；前端按后端实现（五键），契约待更正 |

## 5. 真链路补验（2026-11-28 22:09 后端 A118/A121/A122 已落）

后端三项落地后探测：`GET /api/meta/subjects` 200（`MATH 数学 / NETWORK 计算机网络`，sortOrder 10/20）、`GET /api/me/stats` 200（全零新账号）、`POST /api/pages`（只有 `text`+`PASTE`）**201**。

`web/.tmp/ui-026-real.mjs`（无网络层桩）**15/15 PASS**：

```
PASS  真链路：注册账号  userId=371
PASS  B84 输入框钳制在 4000 字  len=4000
PASS  B84 真后端 text 建页 201  calls=1
PASS  B84 纯文本页不请求原图
PASS  B84 题目列表渲染  rows=1
PASS  B86 六组统计卡  cards=6
PASS  B86 me/stats 只调 1 次  calls=1
PASS  B86 数值来自真 /me/stats（题量≥1）  题目 1 解过的题0 道 | 沉淀 0 | 卡片 0 | 复习 0 | 掌握度 0 | 活跃 0
PASS  B86 me/stats 200  status=200
PASS  B87 学科词表 200  status=200
PASS  B87 下拉来自真词表（含计算机网络）  数学 计算机网络
PASS  B87 改学科 PATCH 200  calls=1
PASS  B87 原地生效（不刷新）  数学 -> 计算机网络
PASS  B87 刷新后仍保留  计算机网络
PASS  无页面异常
```

B85 真数据（此前卡为 0 张）现在补上了两类来源：

- `POST /api/cards {title}` → `GET /api/cards` 返回 `origin:"MANUAL"`；UI 列表与详情徽标都显示「手动创建」（截图 `web/.tmp/shots/b85-cards-origin.png`）。
- 解题 → `job.result.sedimentId=179` → `POST /api/cards {title, sedimentIds:[179]}` → `origin:"SEDIMENT"`（API 级证据；该账号 UI 未截图）。
- **`SUGGEST` 仍未取得真样本**：契约写「由服务端按创建路径写入」，但 `POST /api/cards/suggest` 不落库、也没找到「采纳建议后建卡」的端点参数，需要后端明确采纳路径才能造。

截图：`web/.tmp/shots/b84b86b87-real.png`（B87 全链路后的详情页）、`b87-subject-real.png`（学科标签稳定为「计算机网络」）、`b85-cards-origin.png`（卡片徽标）。

## 6. 后续补跑命令

```
node .tmp/ui-026.mjs        # 拦截式（16/16）
node .tmp/ui-026-real.mjs   # 真链路（15/15，需 8080 + 8000 + 5173）
```

`SUGGEST` 来源一旦有采纳路径，用同一条真链路脚本补一张卡即可（列表/详情徽标渲染已就绪）。
