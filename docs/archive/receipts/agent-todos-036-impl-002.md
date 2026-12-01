# 前端回执 002：A136 + B98 真链路补验（补 001 的 §5）

> 001（`docs/agent-todos-036-impl-001.md`）里唯一没做完的那条是「真后端补验」，原因是当时 8080 全 500（jar 在运行期间被重新打包）。本轮把服务自己起起来重跑，并顺手修掉真链路暴露的一个显示缺陷。

## 1. 环境：自己起的

| 组件 | 做法 | 结果 |
| --- | --- | --- |
| `demo-db` | `docker start demo-db`（本来 Exited 23h） | `Up (healthy)`，15432，23 张表 |
| 后端 8080 | 已在跑（pid 6436，20:42 启动），`/actuator/health` = 200、`admin_demo` 登录 = 200 | 直接复用，没有重复起 |
| 假上游 8000 | 本机无 `DEEPSEEK_API_KEY` / `BAILIAN_API_KEY`，真上游会 401；8000 已有实例在跑 | 复用（后端 profile 走 `local,local-fake`） |
| 前端 5173 | `npm run dev`（后台 job `pwsh-bc159d960e5848a8`） | 200 |

> 我另外尝试自己 `java -jar target/glean.jar`，被 JDK 版本挡住：PATH 上的 `java` 是 Java 8（class 52），jar 需要 Java 17（class 61）。既有实例已经健康，就没有再折腾 JAVA_HOME。

## 2. 真链路结果（`web/.tmp/ui-a136-real.mjs`，8/8）

| # | 断言 | 实测 |
| --- | --- | --- |
| 1 | 登录 | `status=200` |
| 2 | 像题自动建页并显示「已按题目解答」 | `pageId=877` |
| 3 | 卡片出现最终答案（自动解答跑完） | 是 |
| 4 | 该页有题 | `questions=1` |
| 5 | 题目都已 done | `done=1/1` |
| 6 | `shortAnswer` 已落库（不依赖前端内存） | `#2685=$1+1=2$` |
| 7 | 刷新后答案仍在 | 卡片仍显示「答案：1+1 的值为 2」 |
| 8 | 无页面异常 | 是 |

拦截式那套同时复跑仍是 **12/12**。

## 3. 真链路暴露的缺陷（已修）

**现象**：后端下发的 `shortAnswer` 是 TeX（`$1+1=2$`），卡片直接 `${COPY.home.answerPrefix}${item.shortAnswer}` 输出，界面上出现**裸 `$1+1$ 的值为 $2$`**——这是 001 里漏掉的。

**修法**（`web/src/components/MessagePageCard.vue`）：

1. 答案正文改用与详情页同一条 Markdown 管线 `renderMarkdown()`，`$…$` 由 KaTeX 渲染；
2. 前缀「答案：」保持纯文本，正文单独一个 `<span class="page-card__answer-body" v-html>`（带注释说明为什么这里允许 `v-html`，与 `MarkdownView` 同源）；
3. CSS：`~ :deep(p) { margin: 0; display: inline }` 把段落压平，`.katex-mathml { display: none }` 去掉列表单元格里重复朗读的 MathML 副本（详情页不动）；
4. 答案列从 `160px` 放宽到 `220px`——原来「答案：」和公式会各占一行。

修后真链路截图 `web/.tmp/shots/a136-real-card.png`：`#1 数学 计算 1+1 的值等于多少 · 已完成 · 答案：1 + 1 的值为 2 · 打开`，单行、无 `$`。

拦截式脚本同时补了两条断言：卡片答案里 `.katex` 至少 1 个、卡片文本里不含 `$`（桩里把第二题 `shortAnswer` 改成 `$\frac{1}{3}$` 专门覆盖这条）。

## 4. 三闸门（本轮复跑）

| 闸门 | 结果 |
| --- | --- |
| `npm run typecheck` | exit 0 |
| `npm run check:copy` | 文案检查通过：无裸中文、无禁词 |
| `npm run build` | ✓ 8.13s；`index-B21sNVn2.js` **1,110.39 kB / gzip 368.63 kB**、`index-BfFNc1MA.css` 397.29 kB / gzip 58.40 kB、`HomeView-4o978elT.js` 24.30 kB / gzip 8.74 kB |

## 5. 验收脚本的两个口径修正（都不是产品缺陷）

- **答案列要等两题都到**：串行解答时第一题先出答案，原来 `waitForTimeout(3000)` 之后立刻断言会把「第二题还没到」当失败。改成轮询 `.page-card__answer` 数量到 2。
- **`innerText` 会把行内公式拆成多行**：`答案：\n\n1\n+\n1…`，所以断言 `cardText.includes('答案：3')` 永远不成立。改成 `/答案：\s*3/`。

## 6. 复跑命令

```powershell
# 依赖：demo-db Up、后端 8080 健康、（无 key 时）8000 假上游在跑
cd D:\javaspace\Agent\Glean\web
$env:TEMP='D:\javaspace\Agent\Glean\web\.tmp-browser'; $env:TMP=$env:TEMP
node .tmp\ui-a136.mjs        # 12/12，桩
node .tmp\ui-a136-real.mjs   # 8/8，真后端
```

## 7. 仍未做

- `GLEAN-2009`（页存在但非 `parsed`）依然没有单独用例，理由同 001 §7。
- 自动解答期间仍只有 800ms 轮询，没有逐题进度条。
