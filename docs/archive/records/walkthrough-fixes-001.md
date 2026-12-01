# 走查清单交付 + 自查修掉的 7 个 UI 缺陷（001）

> 起因：你要求「完整的验收/回归走查清单，我自己点一遍，把问题再交给你改」。清单已交付为 `docs/acceptance-checklist-001.md`。
> 在给清单截图取证的过程中，我用真后端把主链路自己点了一遍，**顺带发现并当场修掉 7 个 UI 缺陷**。本文只记录这 7 个修复与当前状态；清单本身的条目不在本文重复。

## 1. 结论

| 项 | 状态 |
| --- | --- |
| 走查清单 | `docs/acceptance-checklist-001.md`（A1–A11 共 78 条 + §B 8 条已知未修 + §C 记录模板） |
| 自查发现缺陷 | 7 个，全部已修 |
| `npm run typecheck` | exit 0 |
| `npm run check:copy` | 文案检查通过：无裸中文、无禁词 |
| `npm run build` | ✓ built in 10.90s；主入口 `dist/assets/index-DwR8MG8O.js` 1,108.17 kB / gzip 367.74 kB；`WorkbenchView-yrnT1cZD.js` 34.58 kB |
| 真痛点来源 | 真后端 8080 + 真 vite 5173 + 新注册账号，逐页截图（`web/.tmp/shots/walk-1..7-*.png`） |

## 2. 修复明细

### 2.1 工作台：学科行被挤成竖排（`web/src/components/UploadPanel.vue`）

- 现象：`.upload-meta` 里「学科」label 只有 13px 宽、逐字换行；`el-select` 只剩 47px，显示「数…」；补充说明输入框吃掉剩余宽度。
- 根因：`.upload-meta` 是 flex，label/select 都没设 `flex-shrink: 0`，宽 `hint` 输入框把前两者压扁。
- 修法：`el-select` 加 `class="upload-meta__select subject-select"`；CSS 新增 `.upload-meta__label { white-space: nowrap; flex: 0 0 auto }`、`.upload-meta__select { flex: 0 0 auto; width: 150px }`、`.upload-meta__hint { flex: 1 1 240px; min-width: 200px }`。
- 实测：label 26px、select 150px、hint 572px，一行排开。

### 2.2 工作台：「贴题」入口孤立成一行（`web/src/components/UploadPanel.vue`、`web/src/views/WorkbenchView.vue`）

- 现象：「贴题」挂在标题右侧单独一行，和「选择图片 / 手机拍照」不在同一视觉组里。
- 根因：`WorkbenchView` 里 `.workbench-actions` 自带 `margin-bottom: -8px` 且独立于 `UploadPanel`。
- 修法：`UploadPanel.vue` 在 `.upload-actions` 末尾加 `<slot name="actions" />`；`WorkbenchView.vue` 改成把按钮塞进该 slot，删掉 `.workbench-actions` 规则。
- 实测：三个入口同排（`web/.tmp/shots/walk-1-workbench.png`）。

### 2.3 「我的」：统计卡数字与中文贴死（`web/src/views/ProfileView.vue`）

- 现象：`解过的题0 道`、`连续天数 · 近 7 天有练习0 天`。
- 修法：五处 hint 统一改为 `${提示语} ${数字}${单位}`（中间留空格）；活跃卡去掉重复的「连续天数」，改成 `${COPY.me.activeDays7d} ${days7d}${dayUnitSuffix}`。

### 2.4 「我的」：重试按钮常显（`web/src/views/ProfileView.vue`）

- 现象：加载成功、数据正常时右侧也挂着一个「重试」。
- 修法：加 `v-if="failed"`，只在失败态出现。

### 2.5 「我的」：加载态借用「重试」文案（`web/src/views/ProfileView.vue`、`web/src/utils/copy.ts`）

- 现象：首屏加载中显示的是「重试」两个字，读起来像按钮失效。
- 修法：`copy.ts` 的 `me` 段新增 `statsLoading: '正在统计…'`，模板 `v-else-if="loading"` 用它。

### 2.6 题目详情：同一句提示出现两次（`web/src/views/SolveView.vue`、`web/src/utils/copy.ts`）

- 现象：未解答时追问区上面一行是 textarea placeholder「先解一次这题，才能在这里追问。」，下面 hint 又是同一句。
- 修法：`copy.ts` 的 `solve` 段新增 `followupHintEmpty: '这题还没解过；上面点「开始解答」后就能在这里追问。'` 与 `followupPlaceholderDisabled: '解答后可以在这里追问'`；两处分别取值。

### 2.7 纯文本页仍给「手动框选 / 换这张图」（`web/src/components/PageResultPanel.vue`）

- 现象：贴题建出来的页（`source=PASTE`、`imageWidth=null`）没有原图，但页级「手动框选」和每题「换这张图」照常显示，点了必然失败。
- 修法：新增 `const hasPageImage = computed(() => Boolean(props.page.imageWidth && props.page.imageHeight))`；页级框选按钮 `v-if="hasPageImage"`；题级按钮 `v-if="hasPageImage || queueById.get(question.id)?.state === 'invalid'"`（题面作废时保留「换题面」，它走手输题面兜底）。

## 3. 自查里确认「不是缺陷」的两点（避免你重复报）

- 进度条四段在「识别完成」后：DOM 上确实是 `压缩/上传/识别 = is-done（正文色）`、`完成 = is-active（accent + 600 字重）`；截图缩到 25% 后蓝色小字看着像灰的，属于截图观感。实测取值见 `web/.tmp/probe-steps3.mjs` 输出：`{"t":"完成","c":"is-active","color":"rgb(59, 91, 219)","w":"600"}`。
- 题号从 `#0` 起：序号直接取 `orderIndex`（契约 0 起）。要不要从 1 显示需要你拍板，已列进清单 §B-08。

## 4. 已写进清单 §B 的未修项（等你决定）

| 号 | 现象 | 归属 |
| --- | --- | --- |
| B-01 | 主页不是对话式聊天形态 | 等契约给会话语义（B58 挂起） |
| B-02 | 卡片「采纳建议」来源看不到 | 后端无「采纳 → 建卡」落库路径 |
| B-03 | 导入预检「跳过」列 | 契约写 `skip`，实测 `unchanged` |
| B-04 | 闸门原因里可能裸出 LaTeX | 后端 `reason` 是纯文本 |
| B-05 | 公共库管理缺单题 CRUD | 契约未提供 |
| B-06 | 管理台缺学科管理页 | 后端 API 有，页面没排 |
| B-07 | 「我的」账号区无注册时间/角色 | `GET /auth/me` 无该字段 |
| B-08 | 题号从 `#0` 起 | 待你拍板 |

## 5. 复跑方式

```powershell
cd D:\javaspace\Agent\Glean\web
npm run typecheck; npm run check:copy; npm run build
```

```powershell
# 真后端 + 真 vite 上逐页截图（Playwright 需 danger-full-access）
$env:TEMP='D:\javaspace\Agent\Glean\web\.tmp-browser'; $env:TMP=$env:TEMP
node .tmp\shots-walk.mjs
```
