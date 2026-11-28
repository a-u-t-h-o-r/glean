# DELIVERY-007（DeepSeek 改走百炼 Key + 模型自报超限的采信规则收紧）

- 日期：2026-11-21
- 用户要求（m01748）：「deepseek 也改用百炼的 KEY 来调用，等免费额度用完后再更换」
- 契约零改动

## 1. 配置改动（`demo/src/main/resources/application.yml`）

```yaml
glean:
  ai:
    deepseek:
      base-url: ${DEEPSEEK_BASE_URL:https://dashscope.aliyuncs.com/compatible-mode/v1}   # 默认改走百炼兼容模式
      api-key:  ${DEEPSEEK_API_KEY:${BAILIAN_API_KEY:}}                                  # 未设 DEEPSEEK_API_KEY 时回落百炼 Key
      model:    deepseek-v4.1-flash                                                      # 百炼侧可用的 deepseek 模型
```

要点：

- **只有一处改动就能切回自有 Key**：以后把 `DEEPSEEK_API_KEY` 与 `DEEPSEEK_BASE_URL` 两个环境变量指向 `https://api.deepseek.com/v1` 即可，代码不用动。
- 模型名换成百炼侧的 id：`GET https://dashscope.aliyuncs.com/compatible-mode/v1/models` 共 191 个，deepseek 相关里可用且是 flash 档的是 `deepseek-v4.1-flash`（另有 `-1017` 钉版、`deepseek-v4-flash-0731`、`deepseek-v4-pro`、`vanchin/*`、`siliconflow/*`）。
- `thinking:{type:"disabled"}` 在百炼兼容模式下同样被接受（`LlmConfig` 不用改）：实测关闭后 reasoning_content 消失、首字 397–528 ms。

### 选型实测（`demo/.tmp/exp/ds-on-bailian.mjs`，3 模型 × 3 参数形态，全 200）

| 模型 | 不传参数 | `thinking:{type:disabled}` | `enable_thinking:false` |
| --- | --- | --- | --- |
| `deepseek-v4.1-flash` | reasoning 首 512ms(32 片) / content 首 955ms | 无 reasoning / content 首 **527ms** | 无 reasoning / content 首 397ms |
| `deepseek-v4-flash-0731` | reasoning 首 921ms / content 首 1342ms | 无 reasoning / content 首 1108ms | 无 reasoning / 855ms |
| `deepseek-v4.1-flash-1017` | reasoning 首 451ms / content 首 936ms | 无 reasoning / content 首 528ms | 无 reasoning / 792ms |

→ 选 `deepseek-v4.1-flash`（未钉版，最新 flash 档）；两种关思考参数都有效，保留 `thinking` 形态。

## 2. 顺带修的一个真缺陷：模型自报「超过 10 题」会误报

用百炼 Key 跑 `img_2.png`（实际 **6 道**填空题）时，模型输出 `detectNote="已识别 10 题以上，超过 10 题上限，请框选前 10 题"`，页面被误判成 `needs_review`。同一张图前一次跑却返回 `note=null` —— 说明**模型自报不可全信**。

`demo/src/main/java/com/glean/service/PageService.java` 的 `planFromSplit` 收紧采信规则：

```java
if (modelNote != null && all.size() >= max) {   // ← 新增 all.size() >= max 前提
    ...采信模型自报...
}
return new SplitPlan("parsed", null, all);
```

理由：P1 提示词只在「超过 10 题」时才让模型截断；**若本次拿到的题数不足 10 条，说明没有被截断，模型仍自称超限即属谎报**，一律忽略。

## 3. 验证（真上游，8083 实例，deepseek 与 vision 都用百炼 Key）

| 用例 | 结果 |
| --- | --- |
| `img_2.png`（6 题，曾被谎报超限） | `status=parsed`、`count=6`、`note=null` ✅ 误报已被忽略 |
| `img_3.png`（15 题，真超限） | `status=needs_review`、`count=10`、`note="已识别 15 题，超过 10 题上限，请框选前 10 题"` ✅ |
| 真求解（deepseek-v4.1-flash 走百炼） | SSE 200，`meta→status→delta→status→done`，275 帧，`done.usage={tokensIn:550,tokensOut:894}`，job 26 done |

## 4. 全量回归

| 项 | 结果 |
| --- | --- |
| `.\mvnw.cmd -B -DskipTests package` | BUILD SUCCESS |
| `mvnw test` | 17/17 |
| `node demo/scripts/smoke-m1.mjs`（8080 假上游） | **85/85** |
| `node demo/scripts/smoke-m1-edge.mjs` | **27/27** |

## 5. 价目表待办（未动）

`glean.cost.price.deepseek-in/out` 仍是 `2.00/8.00` 元/百万 token（原 DeepSeek 官方价）。现在实际走百炼计费，**成本核算会偏离**——需要按百炼 `deepseek-v4.1-flash` 的单价重填，等你给价目或在 M2 的成本护栏里一并处理。

## 6. 运行态

- `8080`：新 jar + `local` profile → 本地假上游（`127.0.0.1:8000`），供前端联调
- `8000`：`demo/scripts/fake-upstream.mjs`
- `8083`：本轮真上游验证实例，已关闭
- 想让 8080 走真百炼：设 `BAILIAN_API_KEY` 后重启即可（application.yml 已默认用百炼 Key）
