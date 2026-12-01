# 三包交付总表（包 B / 包 C / 包 F）

> 对应目标：按 `docs/refactor-consolidated-001.md` §3 顺序完成前端三包，逐条回执编号。
> 本文是**索引**：每条只写「现在什么状态、证据在哪个脚本、详细回执在哪份文档」。细节不在这里重复。

## 1. 总览

| 包 | 条目 | 状态 | 验收脚本 | 详细回执 |
| --- | --- | --- | --- | --- |
| B | B76 管理台独立 layout + 守卫 + 双入口 | 已交付，10/10 + 16/16 | `web/.tmp/ui-b78.mjs`、`web/.tmp/ui-b71.mjs` | `docs/refactor-consolidated-impl-003.md` |
| B | B77 看板（ECharts 只进 /admin chunk） | 已交付，真数据 12/12 | `web/.tmp/ui-b77-real.mjs` | `docs/agent-todos-023-impl-*.md`、`refactor-consolidated-impl-003.md` |
| B | B78 公共题列表 + 停用 | 已交付，10/10 | `web/.tmp/ui-b78.mjs` | `refactor-consolidated-impl-003.md` |
| B | B80 导入向导（预检/执行/回滚） | 已交付，9/9（含库自清） | `web/.tmp/ui-b80.mjs` | `refactor-consolidated-impl-003.md` |
| C | B58 对话式首页（真会话） | 已交付，11/11 + 真链路 7/7 | `web/.tmp/ui-chat.mjs`、`ui-chat-real.mjs` | `docs/agent-todos-029-impl-002.md` |
| C | B63 答案索引卡 | 已交付，8/8 | `web/.tmp/ui-index.mjs` | `docs/agent-todos-029-impl-003.md` |
| C | B64 视觉骨架 | 已满足（两栏 + 1023px 单栏） | 截图 `chat-empty.png`、`chat-real.png` | `docs/agent-todos-029-impl-003.md` §6 |
| C | B65 就地展开流式 | 已满足（delta 拼进当前气泡） | `ui-chat.mjs` 两条断言 | 同上 |
| C | B66 解答下方就地追问 | 已满足（composer 固定底部） | `ui-chat-real.mjs` 7/7、`ui-b60.mjs` 12/12 | 同上 |
| C | B59 拆题结果进消息内卡片 | **阻塞**：契约无 `message.pageId` | — | 见 §3 |
| C | B60 解题页追问 composer | 已交付，真链路 12/12 | `web/.tmp/ui-b60.mjs` | `refactor-consolidated-impl-003.md` |
| F | B72 我的页改版（账号区 + 8 数字 + 卡片 tab） | 已交付，16/16 + 8/8 | `web/.tmp/ui-f.mjs`、`ui-f-tail.mjs`、`ui-b91.mjs` | `docs/agent-todos-028-impl-001.md`、`029-impl-001.md` |
| F | B73 侧栏 6→5 + `/cards` 重定向 | 已交付，16/16 | `web/.tmp/ui-f.mjs` | 同上 |
| F | B75 统计失败显示「—」 | 已交付，16/16（8 格全「—」） | `web/.tmp/ui-f.mjs` | 同上 |
| F | B74「系统生成」徽标 | **阻塞**：`cardOrigin` 只有三值，无数据源 | — | 见 §3 |

## 2. 本轮（目标第 7 轮）回归实证

同一份代码，全部在当前工作区重跑：

| 脚本 | 结果 | 覆盖 |
| --- | --- | --- |
| `ui-chat.mjs` | 11/11 | 首页会话：懒建会话、delta 拼接、done 回拉、会话列表、4000 钳制 |
| `ui-chat-real.mjs` | 7/7 | 真后端：刷新后用户/助手消息仍在（证明渲染服务端历史） |
| `ui-index.mjs` | 8/8 | 答案索引：出/不出、跳转、高亮、id 对应 |
| `ui-b60.mjs` | 12/12 | 解题链路：首解 + 追问 + 刷新历史 |
| `ui-f.mjs` | 16/16 | 侧栏 5 项、`/cards` 重定向、8 数字、失败全「—」、重试恢复 |
| `ui-f-tail.mjs` | 8/8 | 折叠态 5 图标、replaceState 不新增条目、详情返回仍在卡片 tab |
| `ui-b91.mjs` | 8/8 | 账号区注册时间本地化、ADMIN 徽标 |
| `ui-b71.mjs` | 16/16 | 主站公共库页签仅管理员、普通用户 `/api/public/` 0 请求 |
| `ui-b77-real.mjs` | 12/12 | 看板真数据（1267 次调用等） |
| `ui-b78.mjs` | 10/10 | 公共题列表、即选即查、PATCH 停用 |
| `ui-b80.mjs` | 9/9 | 导入预检/执行/回滚 + 库内自清 |

三闸门（本轮改动后复跑）：`typecheck` exit 0、`check:copy` 通过、`build` ✓ 6.50s，主入口 `index-DuIWjPO1.js` 1,109.65 kB / gzip 368.28 kB，ECharts 仍只在 admin chunk。

### 本轮顺手修的两处

1. **`ui-b78.mjs` 断言过时**：B78 当时断言「导入 CSV 按钮禁用（A110–A112 未落）」，A110–A112 已落且 B80 做了向导，按钮现在是可用的 → 改为断言「存在且可用」，复跑 10/10。
2. **`ui-home.mjs` 已废弃**：它断言的是 B58 第一版「贴题收束页」的 `.home__recent`，B58 升级成真会话后该选择器不存在。已重命名为 `web/.tmp/ui-home-superseded.mjs` 并在文件头注明「等价断言搬到 `ui-chat.mjs` / `ui-chat-real.mjs`」，不再纳入验收。

## 3. 两个阻塞项的准确状态（契约侧未落，前端无法自行解决）

### B59 拆题结果进消息内卡片

- 需要：`message` 带 `pageId`，才能把某次拆题的结果挂到某条消息下渲染成卡片。
- 现状：`docs/api-spec.md` 仍是 **v1.31**，`SessionMessage` 无 `pageId` 字段；`grep` 全文只有 §7 错误样例里的 `details.pageId`（D11 那个 400 包），不是消息字段。
- 前端已就位：`HomeView` 的消息渲染是数据驱动的，字段一落只需在气泡里加一个卡片分支，不需要改数据结构。
- 临时处理：图片入口保留为「传图拆题」，点击跳工作台，文案明说「图片仍走工作台：拆完逐题解，结果在那里看」——不假装它进了会话。

### B74「系统生成」徽标

- 需要：一个「系统/自动建卡」的 `origin` 值。
- 现状：`docs/api-spec.md:509` 的 `cardOrigin` 只有 `MANUAL, SEDIMENT, SUGGEST`；后端 `CardService.resolveOrigin(...)` 也只写这三值，全仓无 `CardAutoTask`。
- 已按口径收口：`SUGGEST` 显示「采纳建议」，不新增第二套叫法；若「系统生成」指别的来源，需要契约先加枚举值。

## 4. 需要你拍板的一条（与上面无关）

**B-09**：`/me` 页签切换目前用 `replaceState`（`history.length` 不变，但浏览器后退会直接离开 `/me`）。`docs/agent-todos-029.md` §1 同时要求「不新增历史条目」与「后退能回到上一个 tab」，这两条互斥。当前取前者。若要后者，改成 `pushState` 即可，代价是每次切页签都多一条历史记录。

## 5. 复跑方式

```powershell
cd D:\javaspace\Agent\Glean\web
$env:TEMP='D:\javaspace\Agent\Glean\web\.tmp-browser'; $env:TMP=$env:TEMP
node .tmp\ui-chat.mjs; node .tmp\ui-index.mjs; node .tmp\ui-f.mjs; node .tmp\ui-f-tail.mjs; node .tmp\ui-b91.mjs
# 需要 8080 + 15432：
node .tmp\ui-chat-real.mjs; node .tmp\ui-b60.mjs; node .tmp\ui-b71.mjs; node .tmp\ui-b77-real.mjs; node .tmp\ui-b78.mjs; node .tmp\ui-b80.mjs
```
