# 公共库冷启动 · B1 批次交付说明（MATH：20 个 level-3 知识点 + 40 道标杆题）

> 口径唯一来源：`docs/public-library-spec.md` v1.0（§1–§9）。本文件只做交付说明与清单，不重复定义规则。
> 字段与端点参考：`docs/api-spec.md` §3.8–§3.10（三张表）、§5.8（公共库 3 个只读端点——任务书里写的 §5.7 实际是「复习（5 个）」，差异记入 [`docs/public-questions-001.md`](../public-questions-001.md)）。
> 边界与冷启动口径：`PRD-产品功能蓝图.md` §1.5、§3.5、§7.3。

## 0. 结论速览

| 指标 | 数值 | 说明 |
| --- | --- | --- |
| 知识点行 | **32** | level 1 = 3 章、level 2 = 9 节、level 3 = **20 点**，subject 全部 `MATH` |
| 标杆题 | **40** | 每个 level-3 点 2 道，全部挂 level=3、subject 一致 |
| 前置关系边 | **11** | 全部 `PREREQ`，每章 3–5 条（spec §1.2） |
| 成熟度 | **20/20 = 100.0%** | 有 ≥1 道可迁移标杆题的 level-3 点占比 |
| 未复核题 | **40/40 = 100%** | `provenance.verifiedBy` 全为 `pending`，无一道经所有者签字 |
| 导入自检 | **9/9 项通过** | 见 [`verify.md`](verify.md)，可复跑 `node docs/public-library/tools/verify.mjs` |

一句话状态：**内容可入库，但题解一律不可对外当权威**——40 题全部处于 `verifiedBy='pending'`，等所有者逐条对照教材签字。

## 1. 交付物清单

| # | 文件 | 作用 | 是否可反复生成 |
| --- | --- | --- | --- |
| 1 | [`docs/public-library/knowledge_points.csv`](knowledge_points.csv) | 32 行知识点（含 `parent_code` 而非 parent_id） | 是，`node docs/public-library/tools/build.mjs` |
| 2 | [`docs/public-library/public_questions.csv`](public_questions.csv) | 40 行标杆题（含 `knowledge_point_code`、`provenance` JSON） | 同上 |
| 3 | [`demo/src/main/resources/db/migration/V5__seed_public.sql`](../../demo/src/main/resources/db/migration/V5__seed_public.sql) | 幂等种子迁移：章 → 节 → 点 → 边 → 题 | 同上 |
| 4 | [`docs/public-library/verify.md`](verify.md) | 导入自检记录 + 数值抽查 + 已知偏差 | 手工维护，内容来自自检输出 |
| 5 | `docs/public-library/README.md`（本文件） | 出处清单、待复核表、成熟度 | 手工维护 |
| 附 | [`docs/public-library/tools/`](tools/) | `data-calc.mjs` / `data-linalg.mjs` / `data-prob.mjs` / `data.mjs` / `build.mjs` / `verify.mjs` | — |
| 附 | [`docs/public-questions-001.md`](../public-questions-001.md) | 契约缺口与待确认项（**未改任何既有文档**） | — |

V1–V4 迁移、`docs/*.md` 既有文档、`web/` 与 `demo/src/` 下的 Java 代码均**未改动**；本次新增的代码文件只有上面 6 个 `.mjs` 工具脚本，且全部位于 `docs/` 下。

## 2. 知识点树（3 章 / 9 节 / 20 点）

| level | code | name | 父级 | 别名条数 |
| --- | --- | --- | --- | --- |
| 1 | `MATH.CALC` | 高等数学 | — | 0（spec §4 只要求 level-3 点） |
| 1 | `MATH.LINALG` | 线性代数 | — | 0 |
| 1 | `MATH.PROB` | 概率论与数理统计 | — | 0 |
| 2 | `MATH.CALC.LIMIT` | 极限与连续 | `MATH.CALC` | 0 |
| 2 | `MATH.CALC.DIFF` | 导数与微分 | `MATH.CALC` | 0 |
| 2 | `MATH.CALC.INT` | 一元积分及其应用 | `MATH.CALC` | 0 |
| 2 | `MATH.LINALG.MAT` | 矩阵与行列式 | `MATH.LINALG` | 0 |
| 2 | `MATH.LINALG.SYS` | 向量组与线性方程组 | `MATH.LINALG` | 0 |
| 2 | `MATH.LINALG.EIG` | 特征值与二次型 | `MATH.LINALG` | 0 |
| 2 | `MATH.PROB.BASIC` | 随机事件与概率 | `MATH.PROB` | 0 |
| 2 | `MATH.PROB.RV` | 随机变量及其分布 | `MATH.PROB` | 0 |
| 2 | `MATH.PROB.NUM` | 随机变量的数字特征 | `MATH.PROB` | 0 |
| 3 | `MATH.CALC.LIMIT.EQUIV` | 等价无穷小替换 | `MATH.CALC.LIMIT` | 4 |
| 3 | `MATH.CALC.LIMIT.LHOSPITAL` | 洛必达法则 | `MATH.CALC.LIMIT` | 4 |
| 3 | `MATH.CALC.LIMIT.ONEX` | 幂指型极限 1^∞ | `MATH.CALC.LIMIT` | 4 |
| 3 | `MATH.CALC.DIFF.CHAIN` | 复合与隐函数求导 | `MATH.CALC.DIFF` | 4 |
| 3 | `MATH.CALC.DIFF.MEAN` | 中值定理与极值判定 | `MATH.CALC.DIFF` | 4 |
| 3 | `MATH.CALC.INT.SUBN` | 换元积分法 | `MATH.CALC.INT` | 4 |
| 3 | `MATH.CALC.INT.PARTS` | 分部积分法 | `MATH.CALC.INT` | 4 |
| 3 | `MATH.CALC.INT.DEFBY` | 变上限积分求导 | `MATH.CALC.INT` | 4 |
| 3 | `MATH.CALC.INT.AREA` | 定积分求面积与体积 | `MATH.CALC.INT` | 4 |
| 3 | `MATH.LINALG.MAT.DETCALC` | 行列式的计算 | `MATH.LINALG.MAT` | 4 |
| 3 | `MATH.LINALG.MAT.INVERSE` | 逆矩阵与伴随矩阵 | `MATH.LINALG.MAT` | 4 |
| 3 | `MATH.LINALG.SYS.SOLVE` | 线性方程组解的结构 | `MATH.LINALG.SYS` | 4 |
| 3 | `MATH.LINALG.EIG.EIGVAL` | 特征值与特征向量 | `MATH.LINALG.EIG` | 4 |
| 3 | `MATH.LINALG.EIG.QUADFORM` | 二次型与正定性 | `MATH.LINALG.EIG` | 4 |
| 3 | `MATH.PROB.BASIC.BAYES` | 全概率与贝叶斯公式 | `MATH.PROB.BASIC` | 4 |
| 3 | `MATH.PROB.BASIC.INDP` | 条件概率与独立性 | `MATH.PROB.BASIC` | 4 |
| 3 | `MATH.PROB.RV.NORMAL` | 正态分布的标准化 | `MATH.PROB.RV` | 4 |
| 3 | `MATH.PROB.RV.FUNC` | 随机变量函数的分布 | `MATH.PROB.RV` | 4 |
| 3 | `MATH.PROB.NUM.EXPECT` | 期望与方差 | `MATH.PROB.NUM` | 4 |
| 3 | `MATH.PROB.NUM.COV` | 协方差与相关系数 | `MATH.PROB.NUM` | 4 |

分布：高等数学 9 点 / 线性代数 5 点 / 概率论 6 点。每个 level-3 点 4 条别名，均含口语说法、英文或缩写，全部为 2–8 字的名词性短语（英文别名按 spec §4「英文/缩写」口径不按字数折算）。

**PREREQ 边（11 条，`from` 为前置、`to` 为后继）**

| # | 前置 | 后继 |
| --- | --- | --- |
| 1 | `MATH.CALC.LIMIT.EQUIV` | `MATH.CALC.LIMIT.LHOSPITAL` |
| 2 | `MATH.CALC.LIMIT.LHOSPITAL` | `MATH.CALC.LIMIT.ONEX` |
| 3 | `MATH.CALC.DIFF.CHAIN` | `MATH.CALC.DIFF.MEAN` |
| 4 | `MATH.CALC.INT.SUBN` | `MATH.CALC.INT.PARTS` |
| 5 | `MATH.LINALG.MAT.DETCALC` | `MATH.LINALG.MAT.INVERSE` |
| 6 | `MATH.LINALG.MAT.INVERSE` | `MATH.LINALG.SYS.SOLVE` |
| 7 | `MATH.LINALG.SYS.SOLVE` | `MATH.LINALG.EIG.EIGVAL` |
| 8 | `MATH.LINALG.EIG.EIGVAL` | `MATH.LINALG.EIG.QUADFORM` |
| 9 | `MATH.PROB.BASIC.INDP` | `MATH.PROB.BASIC.BAYES` |
| 10 | `MATH.PROB.RV.NORMAL` | `MATH.PROB.NUM.EXPECT` |
| 11 | `MATH.PROB.RV.FUNC` | `MATH.PROB.NUM.COV` |

## 3. 出处清单

### 3.1 公开检索到的框架与口径来源（用于确定章节骨架，不直接挂题）

| # | 出处 | URL | 用途 |
| --- | --- | --- | --- |
| P1 | 《2024 年全国硕士研究生招生考试数学（一）考试大纲》全文（GitHub `RC-diamond-GH/math2master` 仓库公开笔记） | https://github.com/RC-diamond-GH/math2master/blob/main/2024%20%E8%80%83%E7%A0%94%E6%95%B0%E5%AD%A6%EF%BC%88%E4%B8%80%EF%BC%89%E8%80%83%E8%AF%95%E5%A4%A7%E7%BA%B2.md | 章节骨架、考点范围（高数/线代/概率三模块的节级划分） |
| P2 | 新东方《考研数学考试内容与要求全解析》（2026 专题页） | https://mtoutiao.xdf.cn/kaoyan/202608/15323731.html | 三大模块的分值比例与「题型—考点」对应口径 |

检索过程中确认：`zh.wikipedia.org`、`baike.baidu.com` 在本机网络环境下不可达（403/超时），因此没有把这两个站点写进任何 provenance；GitHub 与上述新东方页面可正常访问。访问不到 ≠ 不存在，但也**不能**当作出处写进题里，故只用于框架确认。

### 3.2 教材章节级出处（挂题用，20 个点 × 2 题）

教材条目（无 URL、无页码，原因见 [`docs/public-questions-001.md`](../public-questions-001.md) Q-03）：

- **高数7上** = 同济大学数学系《高等数学》第七版 上册（高等教育出版社），`year=2014`
- **线代** = 同济大学数学系《工程数学·线性代数》（高等教育出版社），`year=null`（版次未核实，不写）
- **概率** = 盛骤等《概率论与数理统计》（高等教育出版社），`year=null`（同上）

| level-3 code | 名称 | 题号 | provenance.source（章节级） |
| --- | --- | --- | --- |
| `MATH.CALC.LIMIT.EQUIV` | 等价无穷小替换 | Q01 / Q02 | 高数7上·第一章 §1.7 无穷小的比较<br>高数7上·第一章 §1.7 无穷小的比较 |
| `MATH.CALC.LIMIT.LHOSPITAL` | 洛必达法则 | Q03 / Q04 | 高数7上·第三章 §3.2 洛必达法则<br>高数7上·第三章 §3.2 洛必达法则 |
| `MATH.CALC.LIMIT.ONEX` | 幂指型极限 1^∞ | Q05 / Q06 | 高数7上·第一章 §1.6 两个重要极限<br>高数7上·第一章 §1.6 两个重要极限（综合泰勒展开） |
| `MATH.CALC.DIFF.CHAIN` | 复合与隐函数求导 | Q07 / Q08 | 高数7上·第二章 §2.3 复合函数的求导法则<br>高数7上·第二章 §2.4 隐函数的求导法则 |
| `MATH.CALC.DIFF.MEAN` | 中值定理与极值判定 | Q09 / Q10 | 高数7上·第三章 §3.5 函数的极值与最大值最小值<br>高数7上·第三章 §3.1 微分中值定理 |
| `MATH.CALC.INT.SUBN` | 换元积分法 | Q11 / Q12 | 高数7上·第四章 §4.2 换元积分法<br>高数7上·第四章 §4.2 换元积分法；第五章 §5.2 定积分的换元法 |
| `MATH.CALC.INT.PARTS` | 分部积分法 | Q13 / Q14 | 高数7上·第四章 §4.3 分部积分法<br>高数7上·第四章 §4.3 分部积分法；第五章 §5.4 反常积分 |
| `MATH.CALC.INT.DEFBY` | 变上限积分求导 | Q15 / Q16 | 高数7上·第五章 §5.3 微积分基本公式<br>高数7上·第五章 §5.3 微积分基本公式 |
| `MATH.CALC.INT.AREA` | 定积分求面积与体积 | Q17 / Q18 | 高数7上·第六章 §6.1 定积分的元素法；第六章 平面图形的面积<br>高数7上·第六章 §6.2 旋转体的体积 |
| `MATH.LINALG.MAT.DETCALC` | 行列式的计算 | Q19 / Q20 | 线代·第一章 行列式 §1.2 行列式按行按列展开<br>线代·第一章 行列式 §1.4 行列式的性质；范德蒙德行列式 |
| `MATH.LINALG.MAT.INVERSE` | 逆矩阵与伴随矩阵 | Q21 / Q22 | 线代·第二章 矩阵 §2.3 逆矩阵<br>线代·第二章 矩阵 §2.3 逆矩阵（矩阵方程） |
| `MATH.LINALG.SYS.SOLVE` | 线性方程组解的结构 | Q23 / Q24 | 线代·第三章 矩阵的初等变换与线性方程组 §3.4 线性方程组的解<br>线代·第三章 §3.4 线性方程组的解（齐次方程组的基础解系） |
| `MATH.LINALG.EIG.EIGVAL` | 特征值与特征向量 | Q25 / Q26 | 线代·第五章 相似矩阵及二次型 §5.2 方阵的特征值与特征向量<br>线代·第五章 §5.3 相似矩阵（特征值的性质）；§2.3 伴随矩阵 |
| `MATH.LINALG.EIG.QUADFORM` | 二次型与正定性 | Q27 / Q28 | 线代·第五章 §5.6 二次型及其标准形（正定二次型）<br>线代·第五章 §5.6 二次型及其标准形（正定的判定） |
| `MATH.PROB.BASIC.BAYES` | 全概率与贝叶斯公式 | Q29 / Q30 | 概率·第一章 概率论的基本概念 §1.5 条件概率（贝叶斯公式）<br>概率·第一章 §1.5 条件概率（全概率公式与贝叶斯公式） |
| `MATH.PROB.BASIC.INDP` | 条件概率与独立性 | Q31 / Q32 | 概率·第一章 §1.6 独立性<br>概率·第一章 §1.6 独立性（伯努利试验） |
| `MATH.PROB.RV.NORMAL` | 正态分布的标准化 | Q33 / Q34 | 概率·第二章 随机变量及其分布 §2.4 连续型随机变量（正态分布）<br>概率·第二章 §2.4 正态分布的性质（对称性） |
| `MATH.PROB.RV.FUNC` | 随机变量函数的分布 | Q35 / Q36 | 概率·第二章 §2.5 随机变量的函数及其分布<br>概率·第二章 §2.5 随机变量的函数及其分布 |
| `MATH.PROB.NUM.EXPECT` | 期望与方差 | Q37 / Q38 | 概率·第四章 随机变量的数字特征 §4.1 数学期望；§4.2 方差<br>概率·第四章 §4.1 数学期望（连续型）；§4.2 方差 |
| `MATH.PROB.NUM.COV` | 协方差与相关系数 | Q39 / Q40 | 概率·第四章 §4.3 协方差及相关系数<br>概率·第四章 §4.3 协方差及相关系数（计算） |

**重要限度（请所有者先读这一段）**：这些题是**按上表章节所覆盖的标准题型重写**的（换数、换场景），不是教材原题原文，也没有比对过具体页码。因此：

1. 章节级出处 = 「该解法/该题型属于这一节」，可核；
2. `verifiedBy='pending'` = 「尚无人工逐题对照教材确认」，**不可**写成 `owner`；
3. 题解里的每一步都可以独立验算（见 [`verify.md`](verify.md) §3 的 24 项数值抽查），但「数值对」不等于「出处对」。

## 4. `verifiedBy='pending'` 待复核表（40 题）

复核方式建议：打开出处章节 → 对照题面的题型与解法 → 确认无误后把该题 `provenance.verifiedBy` 改成签字人标识（spec §5 要求 `owner` 表示可上生产）→ 在 [`verify.md`](verify.md) 登记签字日期。

| 题号 | knowledge_point | 点名称 | 难度 | 出处（章节） | verifiedBy |
| --- | --- | --- | --- | --- | --- |
| Q01 | `MATH.CALC.LIMIT.EQUIV` | 等价无穷小替换 | 2 | 高数7上第一章 §1.7 无穷小的比较 | pending |
| Q02 | `MATH.CALC.LIMIT.EQUIV` | 等价无穷小替换 | 2 | 高数7上第一章 §1.7 无穷小的比较 | pending |
| Q03 | `MATH.CALC.LIMIT.LHOSPITAL` | 洛必达法则 | 3 | 高数7上第三章 §3.2 洛必达法则 | pending |
| Q04 | `MATH.CALC.LIMIT.LHOSPITAL` | 洛必达法则 | 3 | 高数7上第三章 §3.2 洛必达法则 | pending |
| Q05 | `MATH.CALC.LIMIT.ONEX` | 幂指型极限 1^∞ | 2 | 高数7上第一章 §1.6 两个重要极限 | pending |
| Q06 | `MATH.CALC.LIMIT.ONEX` | 幂指型极限 1^∞ | 4 | 高数7上第一章 §1.6 两个重要极限（综合泰勒展开） | pending |
| Q07 | `MATH.CALC.DIFF.CHAIN` | 复合与隐函数求导 | 2 | 高数7上第二章 §2.3 复合函数的求导法则 | pending |
| Q08 | `MATH.CALC.DIFF.CHAIN` | 复合与隐函数求导 | 3 | 高数7上第二章 §2.4 隐函数的求导法则 | pending |
| Q09 | `MATH.CALC.DIFF.MEAN` | 中值定理与极值判定 | 3 | 高数7上第三章 §3.5 函数的极值与最大值最小值 | pending |
| Q10 | `MATH.CALC.DIFF.MEAN` | 中值定理与极值判定 | 4 | 高数7上第三章 §3.1 微分中值定理 | pending |
| Q11 | `MATH.CALC.INT.SUBN` | 换元积分法 | 1 | 高数7上第四章 §4.2 换元积分法 | pending |
| Q12 | `MATH.CALC.INT.SUBN` | 换元积分法 | 3 | 高数7上第四章 §4.2 换元积分法；第五章 §5.2 定积分的换元法 | pending |
| Q13 | `MATH.CALC.INT.PARTS` | 分部积分法 | 2 | 高数7上第四章 §4.3 分部积分法 | pending |
| Q14 | `MATH.CALC.INT.PARTS` | 分部积分法 | 4 | 高数7上第四章 §4.3 分部积分法；第五章 §5.4 反常积分 | pending |
| Q15 | `MATH.CALC.INT.DEFBY` | 变上限积分求导 | 2 | 高数7上第五章 §5.3 微积分基本公式 | pending |
| Q16 | `MATH.CALC.INT.DEFBY` | 变上限积分求导 | 3 | 高数7上第五章 §5.3 微积分基本公式 | pending |
| Q17 | `MATH.CALC.INT.AREA` | 定积分求面积与体积 | 2 | 高数7上第六章 §6.1 定积分的元素法；第六章 平面图形的面积 | pending |
| Q18 | `MATH.CALC.INT.AREA` | 定积分求面积与体积 | 3 | 高数7上第六章 §6.2 旋转体的体积 | pending |
| Q19 | `MATH.LINALG.MAT.DETCALC` | 行列式的计算 | 2 | 线代第一章 行列式 §1.2 行列式按行按列展开 | pending |
| Q20 | `MATH.LINALG.MAT.DETCALC` | 行列式的计算 | 3 | 线代第一章 行列式 §1.4 行列式的性质；范德蒙德行列式 | pending |
| Q21 | `MATH.LINALG.MAT.INVERSE` | 逆矩阵与伴随矩阵 | 2 | 线代第二章 矩阵 §2.3 逆矩阵 | pending |
| Q22 | `MATH.LINALG.MAT.INVERSE` | 逆矩阵与伴随矩阵 | 3 | 线代第二章 矩阵 §2.3 逆矩阵（矩阵方程） | pending |
| Q23 | `MATH.LINALG.SYS.SOLVE` | 线性方程组解的结构 | 3 | 线代第三章 矩阵的初等变换与线性方程组 §3.4 线性方程组的解 | pending |
| Q24 | `MATH.LINALG.SYS.SOLVE` | 线性方程组解的结构 | 3 | 线代第三章 §3.4 线性方程组的解（齐次方程组的基础解系） | pending |
| Q25 | `MATH.LINALG.EIG.EIGVAL` | 特征值与特征向量 | 2 | 线代第五章 相似矩阵及二次型 §5.2 方阵的特征值与特征向量 | pending |
| Q26 | `MATH.LINALG.EIG.EIGVAL` | 特征值与特征向量 | 4 | 线代第五章 §5.3 相似矩阵（特征值的性质）；§2.3 伴随矩阵 | pending |
| Q27 | `MATH.LINALG.EIG.QUADFORM` | 二次型与正定性 | 3 | 线代第五章 §5.6 二次型及其标准形（正定二次型） | pending |
| Q28 | `MATH.LINALG.EIG.QUADFORM` | 二次型与正定性 | 3 | 线代第五章 §5.6 二次型及其标准形（正定的判定） | pending |
| Q29 | `MATH.PROB.BASIC.BAYES` | 全概率与贝叶斯公式 | 4 | 概率第一章 概率论的基本概念 §1.5 条件概率（贝叶斯公式） | pending |
| Q30 | `MATH.PROB.BASIC.BAYES` | 全概率与贝叶斯公式 | 3 | 概率第一章 §1.5 条件概率（全概率公式与贝叶斯公式） | pending |
| Q31 | `MATH.PROB.BASIC.INDP` | 条件概率与独立性 | 1 | 概率第一章 §1.6 独立性 | pending |
| Q32 | `MATH.PROB.BASIC.INDP` | 条件概率与独立性 | 2 | 概率第一章 §1.6 独立性（伯努利试验） | pending |
| Q33 | `MATH.PROB.RV.NORMAL` | 正态分布的标准化 | 2 | 概率第二章 随机变量及其分布 §2.4 连续型随机变量（正态分布） | pending |
| Q34 | `MATH.PROB.RV.NORMAL` | 正态分布的标准化 | 3 | 概率第二章 §2.4 正态分布的性质（对称性） | pending |
| Q35 | `MATH.PROB.RV.FUNC` | 随机变量函数的分布 | 3 | 概率第二章 §2.5 随机变量的函数及其分布 | pending |
| Q36 | `MATH.PROB.RV.FUNC` | 随机变量函数的分布 | 3 | 概率第二章 §2.5 随机变量的函数及其分布 | pending |
| Q37 | `MATH.PROB.NUM.EXPECT` | 期望与方差 | 2 | 概率第四章 随机变量的数字特征 §4.1 数学期望；§4.2 方差 | pending |
| Q38 | `MATH.PROB.NUM.EXPECT` | 期望与方差 | 3 | 概率第四章 §4.1 数学期望（连续型）；§4.2 方差 | pending |
| Q39 | `MATH.PROB.NUM.COV` | 协方差与相关系数 | 3 | 概率第四章 §4.3 协方差及相关系数 | pending |
| Q40 | `MATH.PROB.NUM.COV` | 协方差与相关系数 | 4 | 概率第四章 §4.3 协方差及相关系数（计算） | pending |

难度分布（`difficulty` 1–5）：1 级 2 题、2 级 13 题、3 级 19 题、4 级 6 题、5 级 0 题。本批定位是「标杆题」，不追求竞赛难度。

## 5. 成熟度

**定义**（spec §6）：成熟度 = 至少有 1 道可迁移标杆题的 level-3 知识点占比。

**本批数值：20 / 20 = 100.0%。**

口径细节，避免后面复算时对不上：

- 分母 = `knowledge_point` 中 `level = 3 AND is_active = true` 的行数 = 20；
- 分子 = 其中在 `public_question` 里存在 `is_active = true` 题的行数 = 20；
- 「可迁移」的判定用的是 spec §3 的判据（换数/换场景解法不变），20 个点都各配了 2 道换数即可复用的典型题；
- 100% 是**本批 20 个点自洽**的结果，不代表全数学库成熟（本批只覆盖一元微积分主干 + 线代入门 + 概率基础，见 §7）。

V5 迁移后在库里一条 SQL 复算（`dsh` 或 `psql` 均可）：

```sql
SELECT count(*) FILTER (WHERE has_q) AS mature_points,
       count(*)                         AS total_level3_points,
       round(100.0 * count(*) FILTER (WHERE has_q) / count(*), 1) AS maturity_pct
  FROM (
    SELECT kp.id,
           EXISTS (SELECT 1 FROM public_question q
                    WHERE q.knowledge_point_id = kp.id AND q.is_active) AS has_q
      FROM knowledge_point kp
     WHERE kp.level = 3 AND kp.is_active
  ) t;
-- 期望：20 | 20 | 100.0
```

## 6. 导入与复现

### 6.1 应用迁移

V5 是普通 Flyway 迁移，会随应用启动自动执行；手工执行等价于：

```bash
psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f demo/src/main/resources/db/migration/V5__seed_public.sql
```

迁移特性（可重复执行，spec §7⑦）：

- `knowledge_point`：章/节/点三条语句均 `ON CONFLICT (code) DO UPDATE`，重跑只覆盖名称、父级、层级、描述、别名，不产生重复行；
- `knowledge_point_edge`：`ON CONFLICT (from_id, to_id, relation) DO NOTHING`；
- `public_question`：`WHERE NOT EXISTS (... md5(q.stem_md) = md5(v.stem_md))` 判重后只插缺失行——因为 V3/V4 没有 `(knowledge_point_id, md5(stem_md))` 唯一索引，按 spec §8 的备注不自行加索引，缺口记入 [`docs/public-questions-001.md`](../public-questions-001.md) Q-01；
- 全程 `BEGIN; ... COMMIT;`，无 `DELETE`、无 `DROP`。

### 6.2 从 CSV 导入（不想走 SQL 时）

两份 CSV 用 `parent_code` / `knowledge_point_code` 代替自增 id（理由见 [`docs/public-questions-001.md`](../public-questions-001.md) Q-02），按 code 反查 id 后即可导入；`aliases` 与 `provenance` 列是 JSON 文本。

### 6.3 重新生成与自检

```bash
node docs/public-library/tools/build.mjs    # 由 data-*.mjs 重新生成两份 CSV 与 V5 SQL
node docs/public-library/tools/verify.mjs   # 跑 spec §7 的 8 条 + aliases 附加校验，末行给出 9/9
```

两个脚本只依赖 Node 内置模块（`node:fs` / `node:path` / `node:url`），无第三方依赖；改内容只改 `docs/public-library/tools/data-*.mjs`，不要手改 CSV 或 SQL。

## 7. 本批未覆盖（留给 B2/B3，避免误读成「数学库已齐」）

| 缺口 | 归属 |
| --- | --- |
| 无穷级数（含幂级数、傅里叶级数） | 高数，B2 补 |
| 常微分方程 | 高数，B2 补 |
| 多元函数微积分（偏导、重积分、曲线曲面积分） | 高数，B2/B3 补 |
| 向量组的线性相关性、秩、施密特正交化 | 线代，B2 补 |
| 随机事件的古典概型、几何概型 | 概率，B2 补 |
| 大数定律、中心极限定理 | 概率，B2 补 |
| 数理统计（抽样分布、参数估计、假设检验） | 概率统计，B3 补 |
| 计算机网络（`NETWORK`，spec §6 规定 B3 加 20 点） | B3 |
| `knowledge_point_edge` 的 `RELATED` 关系 | 首批只做 PREREQ（spec §1.2 允许） |

B2 目标 50 点 / 100 题、B3 再 +50 点 / 100–200 题（spec §6）；本批刻意控制在「20 点 / 40 题、每点 2 题」以确保质量可复核。

## 8. 口径差异与契约缺口

未改动任何既有文档，全部记入新文件 [`docs/public-questions-001.md`](../public-questions-001.md)：

| 编号 | 事项 | 本批的处理 |
| --- | --- | --- |
| Q-01 | V3/V4 缺少 `public_question (knowledge_point_id, md5(stem_md))` 唯一索引，spec §7⑦/§8 假定了它 | 不用 `ON CONFLICT`，改 `WHERE NOT EXISTS` 幂等；请后端在 V6 补索引（**未自行加索引**） |
| Q-02 | spec §1 要求 CSV 与表字段对齐，但 CSV 里没有 id，用 id 无法离线核父级 | CSV 用 `parent_code` / `knowledge_point_code` 列名，导入时按 code 反查 |
| Q-03 | spec §5 要求「公开真题/教材且有 URL 或页码」才能写 `verifiedBy='owner'`，本机无法核实教材页码与版次 | 教材条目 `url/page/year` 留空并全部 `pending`，请所有者提供权威版本后再签字 |
| Q-04 | 任务书写「`api-spec.md` §5.7」，实际 §5.7 是「复习（5 个）」，公共库三端点位于 §5.8 | 以实际 §5.8 为准执行，差异记入缺口清单，不改 `api-spec.md` |
| Q-05 | `knowledge_point_edge.from_id/to_id` 在 spec 与 V3 注释里都没写方向语义 | 本批按「from = 前置、to = 后继」写入，并在 V5 注释里显式声明；若后端约定相反，改一条 `UPDATE` 即可纠正 |
| Q-06 | 本机无 PostgreSQL（无 psql、docker daemon 在沙箱内不可达），V5 未在真库执行 | 用 CSV↔SQL 交叉核对代替 §7⑧，[`verify.md`](verify.md) §1/§5 如实标注「未做真实迁移执行」；真库验证列为待办 |

## 9. 硬规则自检（对照 m00001 任务书）

| 规则 | 状态 |
| --- | --- |
| 不凭空生成题解后标已核实 | 遵守：40 题 `verifiedBy` 全部 `pending`，README §3.2 明确写出「题面是按章节题型重写」 |
| 自推题解不入库 | 遵守：每题都有章节级 provenance，无来源的题一道也没收 |
| 每题 provenance、`verifiedBy` 先填 `pending` | 遵守：40/40（verify ④） |
| 不改 V1–V4 | 遵守：只新增 `V5__seed_public.sql` |
| 不改 `docs/*.md` 既有文档 | 遵守：新增文件为 `docs/public-library/**` 与 `docs/public-questions-001.md` |
| 不动 `web/` 与 `demo/src/` 里的 Java 代码 | 遵守：`demo/src/` 下只新增迁移 SQL，无 `.java` 变更（本批期间 `demo/src/**/*.java` 与 `web/**` 确有新 mtime，那是别的对话在并发开发，本批从未写过这些路径；留痕见 [`verify.md`](verify.md) §1.1） |
| code / level / aliases 严格照 spec §2–§4 | 遵守：verify ①②⑤附加 全部通过 |
| 契约缺口写新文档，不改契约 | 遵守：全部落在 [`docs/public-questions-001.md`](../public-questions-001.md) |

## 10. 复查入口

1. 想知道「为什么这 20 个点」→ 本文件 §2 + §7；
2. 想知道「这些题凭什么入库」→ 本文件 §3.2 + [`verify.md`](verify.md) §3（24 项数值抽查）与 §4（偏差）；
3. 想知道「能不能上线」→ 本文件 §4 待复核表；`pending` 一天不签字，题解就一天不能当权威；
4. 想改动内容 → 改 `docs/public-library/tools/data-*.mjs` → `build.mjs` → `verify.mjs`，三步跑完再看 diff。
