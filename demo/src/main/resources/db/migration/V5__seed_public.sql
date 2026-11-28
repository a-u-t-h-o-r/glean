-- V5：公共库冷启动种子（B1 批次：20 个 MATH level-3 点 + 40 道标杆题 + 11 条 PREREQ 边）
-- 生成来源：docs/public-library/tools/build.mjs（数据在 data-calc/linalg/prob.mjs），
--          落地清单与待复核口径见 docs/public-library/README.md、verify.md。
-- 幂等：knowledge_point 按 code upsert；knowledge_point_edge 按 (from_id,to_id,relation) DO NOTHING；
--       public_question 按 (knowledge_point_id, md5(stem_md)) 判重后仅插入缺失行
--       （V3/V4 无该唯一索引，故用 WHERE NOT EXISTS 实现，见 docs/public-questions-001.md）。
-- 全部题目 provenance.verifiedBy = 'assumed'（A47：出处可核、未经所有者签字），
-- 未签字前不得当作权威题解对外承诺；签字后由复核回写改为 'verified'。

BEGIN;

-- 1) level=1 章
INSERT INTO knowledge_point (code, name, subject, parent_id, level, description_md, aliases, is_active) VALUES
  ($md$MATH.CALC$md$, $md$高等数学$md$, 'MATH', NULL, 1,
   $md$一元函数微积分为主干：极限与连续、导数与微分、一元积分及其应用。B1 只覆盖一元部分，级数与微分方程留待后续批次。$md$, '[]'::jsonb, true),
  ($md$MATH.LINALG$md$, $md$线性代数$md$, 'MATH', NULL, 1,
   $md$从行列式与矩阵运算出发，经向量组与线性方程组，落到特征值、对角化与二次型。$md$, '[]'::jsonb, true),
  ($md$MATH.PROB$md$, $md$概率论与数理统计$md$, 'MATH', NULL, 1,
   $md$事件与概率、随机变量及其分布、数字特征三块。B1 只覆盖概率部分，数理统计留待后续批次。$md$, '[]'::jsonb, true)
ON CONFLICT (code) DO UPDATE
   SET name = EXCLUDED.name, parent_id = EXCLUDED.parent_id, level = EXCLUDED.level,
       description_md = EXCLUDED.description_md, aliases = EXCLUDED.aliases, is_active = true;

-- 2) level=2 节（parent_id 由父 code 子查询解析）
INSERT INTO knowledge_point (code, name, subject, parent_id, level, description_md, aliases, is_active)
SELECT v.code, v.name, 'MATH', p.id, v.level, v.description_md, v.aliases::jsonb, true
  FROM (VALUES
    ($md$MATH.CALC.LIMIT$md$, $md$极限与连续$md$, 2, $md$MATH.CALC$md$, $md$函数极限的计算与连续性的判定：等价无穷小、洛必达、幂指型极限、间断点。这一节决定后面所有章节的运算基础。$md$, $md$[]$md$),
    ($md$MATH.CALC.DIFF$md$, $md$导数与微分$md$, 2, $md$MATH.CALC$md$, $md$复合与隐函数求导、中值定理、单调性与极值。导数一章既是计算题主战场，也是证明题（中值定理）的入口。$md$, $md$[]$md$),
    ($md$MATH.CALC.INT$md$, $md$一元积分及其应用$md$, 2, $md$MATH.CALC$md$, $md$不定积分的换元与分部、定积分与变上限积分、面积与旋转体体积。把「求原函数」和「用积分求几何量」分开练。$md$, $md$[]$md$),
    ($md$MATH.LINALG.MAT$md$, $md$矩阵与行列式$md$, 2, $md$MATH.LINALG$md$, $md$行列式的计算与矩阵运算：行列式计算、逆矩阵与伴随矩阵。线代的全部后续内容都建立在这一节的运算能力上。$md$, $md$[]$md$),
    ($md$MATH.LINALG.SYS$md$, $md$向量组与线性方程组$md$, 2, $md$MATH.LINALG$md$, $md$用秩统一处理「方程组有没有解、有多少解」，以及基础解系与通解的写法。$md$, $md$[]$md$),
    ($md$MATH.LINALG.EIG$md$, $md$特征值与二次型$md$, 2, $md$MATH.LINALG$md$, $md$特征值/特征向量、矩阵对角化、二次型的正定性。是线代压轴题（二次型化标准形）的入口。$md$, $md$[]$md$),
    ($md$MATH.PROB.BASIC$md$, $md$随机事件与概率$md$, 2, $md$MATH.PROB$md$, $md$事件的运算、条件概率、全概率与贝叶斯、独立性。这一节是概率部分所有应用题的建模入口。$md$, $md$[]$md$),
    ($md$MATH.PROB.RV$md$, $md$随机变量及其分布$md$, 2, $md$MATH.PROB$md$, $md$分布函数、密度函数、常见分布（正态、均匀、指数、二项），以及随机变量函数的分布。$md$, $md$[]$md$),
    ($md$MATH.PROB.NUM$md$, $md$随机变量的数字特征$md$, 2, $md$MATH.PROB$md$, $md$期望、方差、协方差与相关系数，以及组合随机变量的数字特征运算。$md$, $md$[]$md$)
  ) AS v(code, name, level, parent_code, description_md, aliases)
  JOIN knowledge_point p ON p.code = v.parent_code
ON CONFLICT (code) DO UPDATE
   SET name = EXCLUDED.name, parent_id = EXCLUDED.parent_id, level = EXCLUDED.level,
       description_md = EXCLUDED.description_md, aliases = EXCLUDED.aliases, is_active = true;

-- 3) level=3 点（20 个，subject 全部 MATH）
INSERT INTO knowledge_point (code, name, subject, parent_id, level, description_md, aliases, is_active)
SELECT v.code, v.name, 'MATH', p.id, v.level, v.description_md, v.aliases::jsonb, true
  FROM (VALUES
    ($md$MATH.CALC.LIMIT.EQUIV$md$, $md$等价无穷小替换$md$, 3, $md$MATH.CALC.LIMIT$md$, $md$解决 0/0 型极限算得慢的问题。把趋零因子换成等价的简单无穷小（$\sin x\sim x$、$\ln(1+x)\sim x$、$1-\cos x\sim \frac{x^{2}}{2}$），一步降阶。
只对乘除因子整体替换；遇到加减项要先化成乘积再替换，否则会算出错误结果。$md$, $md$["等价无穷小","等价替换","无穷小比较","equivalent infinitesimal"]$md$),
    ($md$MATH.CALC.LIMIT.LHOSPITAL$md$, $md$洛必达法则$md$, 3, $md$MATH.CALC.LIMIT$md$, $md$0/0、∞/∞ 型极限的标准手段：分子分母分别求导再取极限。
用前先确认型别；能等价化简就先化简，避免越洛越复杂。求导次数多时改用泰勒展开更快。$md$, $md$["洛必达","洛必达法则","未定式","L'Hopital"]$md$),
    ($md$MATH.CALC.LIMIT.ONEX$md$, $md$幂指型极限 1^∞$md$, 3, $md$MATH.CALC.LIMIT$md$, $md$专治 $1^{\infty}$ 型幂指函数极限，如 $\left(1+\frac{2}{x}\right)^{x}$。
统一套路：取对数把指数变成乘积，或用 $u^{v}=e^{v\ln u}$。
识别口诀：底趋于 1、指数趋于无穷才是 $1^{\infty}$，别和 $0^{0}$、$\infty^{0}$ 混。$md$, $md$["1的无穷次方","幂指函数极限","取对数求极限","重要极限"]$md$),
    ($md$MATH.CALC.DIFF.CHAIN$md$, $md$复合与隐函数求导$md$, 3, $md$MATH.CALC.DIFF$md$, $md$解决「函数套函数」和「y 藏在方程里」的求导问题。
复合函数由外向内逐层乘内层导数；隐函数对方程两边同时对 $x$ 求导，再解出 $y'$。
求某点导数值时，先用原方程算出该点的 $y$，不要直接代入导数式。$md$, $md$["复合函数求导","链式法则","隐函数求导","chain rule"]$md$),
    ($md$MATH.CALC.DIFF.MEAN$md$, $md$中值定理与极值判定$md$, 3, $md$MATH.CALC.DIFF$md$, $md$罗尔、拉格朗日、柯西中值定理把「函数差」换成「某点导数」，是证不等式和存在性的主力。
极值判定看导数变号（或二阶导符号）；闭区间最值必须和端点值比较。$md$, $md$["中值定理","拉格朗日中值定理","极值判定","罗尔定理"]$md$),
    ($md$MATH.CALC.INT.SUBN$md$, $md$换元积分法$md$, 3, $md$MATH.CALC.INT$md$, $md$解决被积函数是复合形式的积分：把内层整体设成 $u$，凑出 $du$。
定积分换元要同步改上下限，换完不必回代。
常见凑法：$x\,dx=\frac{1}{2}d(x^{2})$、$\frac{dx}{x}=d(\ln x)$。$md$, $md$["换元积分","凑微分","变量代换","substitution"]$md$),
    ($md$MATH.CALC.INT.PARTS$md$, $md$分部积分法$md$, 3, $md$MATH.CALC.INT$md$, $md$处理两类函数相乘的积分，如 $x e^{x}$、$x\ln x$。
口诀「反对幂指三」决定谁当 $u$（求导变简单），另一个当 $dv$。
必要时连续分部两次，或用循环法处理 $\int e^{x}\sin x\,dx$ 这类。$md$, $md$["分部积分","反对幂指三","integration by parts"]$md$),
    ($md$MATH.CALC.INT.DEFBY$md$, $md$变上限积分求导$md$, 3, $md$MATH.CALC.INT$md$, $md$解决积分里带上限变量的求导，如 $\frac{d}{dx}\int_{0}^{x^{2}}\sin t\,dt$。
公式：把被积函数的 $t$ 换成上限，再乘上限的导数。
上下限都含 $x$ 时拆成两段相减；被积函数里含 $x$ 要先换元把它挪出去。$md$, $md$["变上限积分","积分上限函数","变限积分求导","牛顿莱布尼茨"]$md$),
    ($md$MATH.CALC.INT.AREA$md$, $md$定积分求面积与体积$md$, 3, $md$MATH.CALC.INT$md$, $md$把图形面积、旋转体体积化成定积分。
面积＝上减下对 $x$ 积分（或右减左对 $y$ 积分），积分区间由交点确定。
旋转体：绕 $x$ 轴 $V=\pi\int y^{2}dx$；绕 $y$ 轴用柱壳 $2\pi\int xy\,dx$ 或圆盘 $\pi\int x^{2}dy$。$md$, $md$["定积分求面积","旋转体体积","面积计算","曲线围成面积"]$md$),
    ($md$MATH.LINALG.MAT.DETCALC$md$, $md$行列式的计算$md$, 3, $md$MATH.LINALG.MAT$md$, $md$行列式是判定矩阵可逆、求特征值、算体积的统一工具。
三阶以内用对角线法则或按行（列）展开；更高阶先做初等变换制造 0 再降阶。
特殊结构（范德蒙德、爪型、各行元素和相等）直接套结论最快。$md$, $md$["行列式","行列式计算","范德蒙德行列式","det"]$md$),
    ($md$MATH.LINALG.MAT.INVERSE$md$, $md$逆矩阵与伴随矩阵$md$, 3, $md$MATH.LINALG.MAT$md$, $md$解决求逆与解矩阵方程 $AX=B$。
数值矩阵用 $A^{-1}=\dfrac{1}{|A|}A^{*}$；抽象矩阵满足矩阵方程时，用凑 $AB=kE$ 的办法。
二阶矩阵有专用公式，不必硬算伴随矩阵。$md$, $md$["逆矩阵","伴随矩阵","矩阵求逆","adjugate"]$md$),
    ($md$MATH.LINALG.SYS.SOLVE$md$, $md$线性方程组解的结构$md$, 3, $md$MATH.LINALG.SYS$md$, $md$判断方程组有唯一解、无穷多解还是无解，并写出通解。
对增广矩阵做行变换化阶梯形，比较 $r(A)$ 与 $r(A|b)$；齐次时基础解系含 $n-r(A)$ 个向量。
通解 = 一个特解 + 齐次通解。$md$, $md$["线性方程组","基础解系","齐次方程组","非齐次方程组"]$md$),
    ($md$MATH.LINALG.EIG.EIGVAL$md$, $md$特征值与特征向量$md$, 3, $md$MATH.LINALG.EIG$md$, $md$解特征方程 $|\lambda E-A|=0$ 得特征值，再解 $(\lambda E-A)x=0$ 得特征向量。
用迹与行列式快速校验：$\sum\lambda_i=\mathrm{tr}A$，$\prod\lambda_i=|A|$。
求 $f(A)$ 的行列式时，只需求出 $f(\lambda_i)$ 再相乘。$md$, $md$["特征值","特征向量","特征方程","eigenvalue"]$md$),
    ($md$MATH.LINALG.EIG.QUADFORM$md$, $md$二次型与正定性$md$, 3, $md$MATH.LINALG.EIG$md$, $md$把二次型写成对称矩阵，再用顺序主子式或特征值判定正定。
交叉项 $2a_{ij}x_ix_j$ 的系数要除以 2 才是矩阵元素，这是最常见的错。
含参数的正定问题＝解一族顺序主子式 $>0$ 的不等式。$md$, $md$["二次型","正定矩阵","顺序主子式","正定性"]$md$),
    ($md$MATH.PROB.BASIC.BAYES$md$, $md$全概率与贝叶斯公式$md$, 3, $md$MATH.PROB.BASIC$md$, $md$已知「原因→结果」的概率，反推「结果→原因」的条件概率。
先设完备事件组 $A_1,\dots,A_n$，用全概率公式算分母 $P(B)$，再用贝叶斯公式算后验 $P(A_i|B)$。
列式前先画树状图，比分清 $P(B|A_i)$ 与 $P(A_i|B)$ 更省事。$md$, $md$["贝叶斯公式","全概率公式","后验概率","完备事件组"]$md$),
    ($md$MATH.PROB.BASIC.INDP$md$, $md$条件概率与独立性$md$, 3, $md$MATH.PROB.BASIC$md$, $md$判断两事件是否独立，以及算「至少一次」型概率。
独立 ⇔ $P(AB)=P(A)P(B)$，与互斥没有关系；独立重复试验用对立事件 $1-(1-p)^{n}$。
条件概率的分母是条件事件本身，别和联合概率混。$md$, $md$["条件概率","独立性","相互独立","独立重复试验"]$md$),
    ($md$MATH.PROB.RV.NORMAL$md$, $md$正态分布的标准化$md$, 3, $md$MATH.PROB.RV$md$, $md$把任意 $N(\mu,\sigma^{2})$ 化为标准正态再查表求概率。
标准化分母是标准差 $\sigma$，不是方差 $\sigma^{2}$，这是最常见的错。
$P(a<X<b)=\Phi\left(\frac{b-\mu}{\sigma}\right)-\Phi\left(\frac{a-\mu}{\sigma}\right)$，配合对称性 $\Phi(-z)=1-\Phi(z)$。$md$, $md$["正态分布","标准化","标准正态分布","正态查表"]$md$),
    ($md$MATH.PROB.RV.FUNC$md$, $md$随机变量函数的分布$md$, 3, $md$MATH.PROB.RV$md$, $md$已知 $X$ 的分布，求 $Y=g(X)$ 的分布。
通用方法是分布函数法：先写 $F_Y(y)=P(g(X)\le y)$，把事件化成 $X$ 的区间，再对 $y$ 求导得密度。
$g$ 单调可导时才可用反函数公式 $f_Y(y)=f_X(h(y))|h'(y)|$，且必须写清 $y$ 的范围。$md$, $md$["随机变量函数","分布函数法","求密度函数","函数的分布"]$md$),
    ($md$MATH.PROB.NUM.EXPECT$md$, $md$期望与方差$md$, 3, $md$MATH.PROB.NUM$md$, $md$求随机变量的均值与波动程度。
求 $E(g(X))$ 直接用 $\sum g(x_i)p_i$ 或 $\int g(x)f(x)dx$，不必先求 $g(X)$ 的分布。
方差用 $D(X)=E(X^{2})-[E(X)]^{2}$，注意不是 $[E(X)]^{2}-E(X^{2})$。$md$, $md$["数学期望","期望","方差","随机变量数字特征"]$md$),
    ($md$MATH.PROB.NUM.COV$md$, $md$协方差与相关系数$md$, 3, $md$MATH.PROB.NUM$md$, $md$刻画两个随机变量的线性关联强度与方向。
$\mathrm{Cov}(X,Y)=E(XY)-E(X)E(Y)$，$\rho=\dfrac{\mathrm{Cov}(X,Y)}{\sqrt{D(X)D(Y)}}\in[-1,1]$。
$D(X\pm Y)=D(X)+D(Y)\pm 2\mathrm{Cov}(X,Y)$，交叉项最容易漏。$md$, $md$["协方差","相关系数","线性相关程度","covariance"]$md$)
  ) AS v(code, name, level, parent_code, description_md, aliases)
  JOIN knowledge_point p ON p.code = v.parent_code
ON CONFLICT (code) DO UPDATE
   SET name = EXCLUDED.name, parent_id = EXCLUDED.parent_id, level = EXCLUDED.level,
       description_md = EXCLUDED.description_md, aliases = EXCLUDED.aliases, is_active = true;

-- 4) 前置关系边：from_id 为前置知识点，to_id 为后继知识点（11 条，每章 3–5 条）
INSERT INTO knowledge_point_edge (from_id, to_id, relation, weight)
SELECT f.id, t.id, 'PREREQ', 1.00
  FROM (VALUES
    ($md$MATH.CALC.LIMIT.EQUIV$md$, $md$MATH.CALC.LIMIT.LHOSPITAL$md$),
    ($md$MATH.CALC.LIMIT.LHOSPITAL$md$, $md$MATH.CALC.LIMIT.ONEX$md$),
    ($md$MATH.CALC.DIFF.CHAIN$md$, $md$MATH.CALC.DIFF.MEAN$md$),
    ($md$MATH.CALC.INT.SUBN$md$, $md$MATH.CALC.INT.PARTS$md$),
    ($md$MATH.LINALG.MAT.DETCALC$md$, $md$MATH.LINALG.MAT.INVERSE$md$),
    ($md$MATH.LINALG.MAT.INVERSE$md$, $md$MATH.LINALG.SYS.SOLVE$md$),
    ($md$MATH.LINALG.SYS.SOLVE$md$, $md$MATH.LINALG.EIG.EIGVAL$md$),
    ($md$MATH.LINALG.EIG.EIGVAL$md$, $md$MATH.LINALG.EIG.QUADFORM$md$),
    ($md$MATH.PROB.BASIC.INDP$md$, $md$MATH.PROB.BASIC.BAYES$md$),
    ($md$MATH.PROB.RV.NORMAL$md$, $md$MATH.PROB.NUM.EXPECT$md$),
    ($md$MATH.PROB.RV.FUNC$md$, $md$MATH.PROB.NUM.COV$md$)
  ) AS e(from_code, to_code)
  JOIN knowledge_point f ON f.code = e.from_code
  JOIN knowledge_point t ON t.code = e.to_code
ON CONFLICT (from_id, to_id, relation) DO NOTHING;

-- 5) 标杆题（40 道）：CTE 承载内容，JOIN 知识点取 id，按 md5(stem_md) 判重后只补缺失行
WITH v(kp_code, stem_md, solution_md, answer, method_md, pitfalls_md, difficulty, provenance) AS (
  VALUES
  ($md$MATH.CALC.LIMIT.EQUIV$md$, $md$求极限 $\lim_{x\to 0}\dfrac{\tan x-\sin x}{x^{3}}$。$md$, $md$1. 差式先因式分解，化成乘积：$\tan x-\sin x=\tan x\,(1-\cos x)$。
2. 对每个乘积因子用等价无穷小：$x\to 0$ 时 $\tan x\sim x$，$1-\cos x\sim \dfrac{x^{2}}{2}$。
3. 相乘得 $\tan x-\sin x\sim \dfrac{x^{3}}{2}$。
4. 代回原式：$\lim_{x\to 0}\dfrac{x^{3}/2}{x^{3}}=\dfrac{1}{2}$。$md$, $md$$\dfrac{1}{2}$$md$, $md$两极小的差先提公因式化成乘积，再对乘积因子逐个做等价替换；等价替换只对乘除因子成立。$md$, $md$直接写 $\tan x-\sin x\sim x-x=0$ 是错的——加减项不能单独等价替换；$1-\cos x$ 常被误记成 $\sim x^{2}$。$md$, 2, '{"source":"同济大学数学系《高等数学》第七版 上册（高等教育出版社）第一章 §1.7 无穷小的比较","url":null,"page":null,"year":2014,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.CALC.LIMIT.EQUIV$md$, $md$求极限 $\lim_{x\to 0}\dfrac{\ln(1+x^{2})}{1-\cos x}$。$md$, $md$1. 判断型别：$x\to 0$ 时分子、分母都趋于 $0$，是 $0/0$ 型。
2. 分子：$\ln(1+u)\sim u$，取 $u=x^{2}$ 得 $\ln(1+x^{2})\sim x^{2}$。
3. 分母：$1-\cos x\sim \dfrac{x^{2}}{2}$。
4. 代入：$\lim_{x\to 0}\dfrac{x^{2}}{x^{2}/2}=2$。$md$, $md$$2$$md$, $md$上下都是标准等价形式的复合，直接整体替换即可，不必求导。$md$, $md$把 $\ln(1+x^{2})$ 误写成 $\sim 1+x^{2}$（应趋于 0 而不是 1）；分母漏掉系数 $\frac{1}{2}$ 得到答案 1。$md$, 2, '{"source":"同济大学数学系《高等数学》第七版 上册（高等教育出版社）第一章 §1.7 无穷小的比较","url":null,"page":null,"year":2014,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.CALC.LIMIT.LHOSPITAL$md$, $md$求极限 $\lim_{x\to 0}\dfrac{e^{x}-1-x}{x^{2}}$。$md$, $md$1. 型别：分子 $\to 0$、分母 $\to 0$，为 $0/0$ 型，可用洛必达。
2. 第一次：分子求导 $e^{x}-1$，分母求导 $2x$，得 $\lim_{x\to 0}\dfrac{e^{x}-1}{2x}$，仍是 $0/0$。
3. 第二次：得 $\lim_{x\to 0}\dfrac{e^{x}}{2}=\dfrac{1}{2}$。
4. 用泰勒展开校验：$e^{x}=1+x+\dfrac{x^{2}}{2}+o(x^{2})$，故极限为 $\dfrac{1}{2}$。$md$, $md$$\dfrac{1}{2}$$md$, $md$每次洛必达前重新验证型别；连续两次后仍不确定就用泰勒展开交叉验证。$md$, $md$只洛一次就代入 $x=0$（此时还是 $0/0$，代入无意义）；把 $e^{x}-1$ 的导数错写成 $e^{x}-1$。$md$, 3, '{"source":"同济大学数学系《高等数学》第七版 上册（高等教育出版社）第三章 §3.2 洛必达法则","url":null,"page":null,"year":2014,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.CALC.LIMIT.LHOSPITAL$md$, $md$求极限 $\lim_{x\to 0}\dfrac{x-\sin x}{x^{3}}$。$md$, $md$1. 型别：$0/0$。注意 $\sin x$ 是加减项，不能直接把 $\sin x$ 换成 $x$ 了事。
2. 第一次洛必达：$\lim_{x\to 0}\dfrac{1-\cos x}{3x^{2}}$，仍 $0/0$。
3. 第二次：$\lim_{x\to 0}\dfrac{\sin x}{6x}$，仍 $0/0$。
4. 第三次：$\lim_{x\to 0}\dfrac{\cos x}{6}=\dfrac{1}{6}$。
5. 或用麦克劳林展开：$\sin x=x-\dfrac{x^{3}}{6}+o(x^{3})$，一步得到 $\dfrac{1}{6}$。$md$, $md$$\dfrac{1}{6}$$md$, $md$$x-\sin x$ 型要洛三次，改用泰勒展开只算到 $x^{3}$ 项即可，考场上更快也更稳。$md$, $md$把 $\sin x$ 直接换成 $x$ 得到 0；第二次求导时 $\cos x$ 的符号写错；分母忘记每次都对 $x^{3}$ 求导得到 $6x$、$6$。$md$, 3, '{"source":"同济大学数学系《高等数学》第七版 上册（高等教育出版社）第三章 §3.2 洛必达法则","url":null,"page":null,"year":2014,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.CALC.LIMIT.ONEX$md$, $md$求极限 $\lim_{x\to\infty}\left(1+\dfrac{2}{x}\right)^{x}$。$md$, $md$1. 识别型别：底 $\to 1$、指数 $\to \infty$，是 $1^{\infty}$ 型。
2. 写成重要极限的结构：$\left(1+\dfrac{2}{x}\right)^{x}=\left[\left(1+\dfrac{2}{x}\right)^{x/2}\right]^{2}$。
3. 令 $t=\dfrac{x}{2}$，中括号内为 $\left(1+\dfrac{1}{t}\right)^{t}\to e$。
4. 故原式 $=e^{2}$。$md$, $md$$e^{2}$$md$, $md$凑成 $\left(1+\frac{1}{t}\right)^{t}$ 的结构，指数的倍数关系要一起凑；也可直接用 $\lim u^{v}=e^{\lim v(u-1)}$。$md$, $md$把指数 $x$ 与底里的 $\frac{2}{x}$ 配错，得到 $e$；忘记外层还有平方。$md$, 2, '{"source":"同济大学数学系《高等数学》第七版 上册（高等教育出版社）第一章 §1.6 两个重要极限","url":null,"page":null,"year":2014,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.CALC.LIMIT.ONEX$md$, $md$求极限 $\lim_{x\to 0}\left(\dfrac{\sin x}{x}\right)^{\frac{1}{x^{2}}}$。$md$, $md$1. 型别：底 $\to 1$、指数 $\to \infty$，是 $1^{\infty}$ 型。设 $L$ 为所求极限。
2. 取对数：$\ln L=\lim_{x\to 0}\dfrac{1}{x^{2}}\ln\dfrac{\sin x}{x}=\lim_{x\to 0}\dfrac{\ln\left(1+\left(\frac{\sin x}{x}-1\right)\right)}{x^{2}}$。
3. 用 $\ln(1+u)\sim u\ (u\to 0)$，得 $\ln L=\lim_{x\to 0}\dfrac{\frac{\sin x}{x}-1}{x^{2}}=\lim_{x\to 0}\dfrac{\sin x-x}{x^{3}}$。
4. 由 $\sin x=x-\dfrac{x^{3}}{6}+o(x^{3})$，得 $\ln L=-\dfrac{1}{6}$。
5. 故 $L=e^{-1/6}$。$md$, $md$$e^{-1/6}$$md$, $md$幂指型一律「取对数 → 把指数化成乘积极限 → 用 $\ln(1+u)\sim u$ 或泰勒」；$\ln\frac{\sin x}{x}$ 要先凑成 $\ln(1+u)$ 的形式。$md$, $md$直接对 $\frac{\sin x}{x}$ 用 $\sin x\sim x$ 得到 $1^{\infty}=1$；把 $\ln L$ 算成 $\frac{1}{6}$ 忘记负号；漏写 ln 与 e 的往返。$md$, 4, '{"source":"同济大学数学系《高等数学》第七版 上册（高等教育出版社）第一章 §1.6 两个重要极限（综合泰勒展开）","url":null,"page":null,"year":2014,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.CALC.DIFF.CHAIN$md$, $md$设 $y=\ln\left(x+\sqrt{x^{2}+1}\right)$，求 $y'$。$md$, $md$1. 外层为对数：$y'=\dfrac{1}{x+\sqrt{x^{2}+1}}\cdot\left(x+\sqrt{x^{2}+1}\right)'$。
2. 内层：$\left(x+\sqrt{x^{2}+1}\right)'=1+\dfrac{x}{\sqrt{x^{2}+1}}=\dfrac{\sqrt{x^{2}+1}+x}{\sqrt{x^{2}+1}}$。
3. 约去公因子 $x+\sqrt{x^{2}+1}$，得 $y'=\dfrac{1}{\sqrt{x^{2}+1}}$。$md$, $md$$y'=\dfrac{1}{\sqrt{x^{2}+1}}$$md$, $md$反双曲正弦型求导：外层导数与内层导数约分后结果异常简洁，算完应检查是否能约掉 $x+\sqrt{x^{2}+1}$。$md$, $md$$\left(\sqrt{x^{2}+1}\right)'$ 漏掉内层的 $2x$ 被 $2\sqrt{\cdot}$ 约掉后剩下的 $\frac{x}{\sqrt{x^{2}+1}}$；忘记外层 $\frac{1}{\cdot}$。$md$, 2, '{"source":"同济大学数学系《高等数学》第七版 上册（高等教育出版社）第二章 §2.3 复合函数的求导法则","url":null,"page":null,"year":2014,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.CALC.DIFF.CHAIN$md$, $md$由方程 $e^{y}+xy=e$ 确定 $y=y(x)$，求 $y'(0)$。$md$, $md$1. 先定该点：令 $x=0$，得 $e^{y}=e$，故 $y(0)=1$。
2. 方程两边对 $x$ 求导，注意 $y$ 是 $x$ 的函数：$e^{y}y'+y+xy'=0$。
3. 整理出 $y'$：$y'\left(e^{y}+x\right)=-y$，即 $y'=-\dfrac{y}{e^{y}+x}$。
4. 代入 $(x,y)=(0,1)$：$y'(0)=-\dfrac{1}{e+0}=-\dfrac{1}{e}$。$md$, $md$$y'(0)=-\dfrac{1}{e}$$md$, $md$隐函数求导三步：先由原方程求出该点的 $y$；两边对 $x$ 求导（含 $y$ 的项补 $y'$）；先整理成 $y'=$ 再代点。$md$, $md$把 $e^{y}$ 的导数写成 $e^{y}$ 漏掉 $y'$；把 $xy$ 的导数写成 $y$ 漏掉 $x y'$；先代点再求导（顺序反了会算错）。$md$, 3, '{"source":"同济大学数学系《高等数学》第七版 上册（高等教育出版社）第二章 §2.4 隐函数的求导法则","url":null,"page":null,"year":2014,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.CALC.DIFF.MEAN$md$, $md$求 $f(x)=x^{3}-3x$ 在 $[-2,2]$ 上的最大值与最小值，并指明取到最值的点。$md$, $md$1. 求导：$f'(x)=3x^{2}-3=3(x-1)(x+1)$，驻点为 $x=\pm 1$，均在区间内。
2. 算驻点值：$f(-1)=2$，$f(1)=-2$。
3. 算端点值：$f(-2)=-2$，$f(2)=2$。
4. 比较四个值：最大值为 $2$（在 $x=-1$ 与 $x=2$ 取到），最小值为 $-2$（在 $x=-2$ 与 $x=1$ 取到）。$md$, $md$最大值 $2$（$x=-1$ 或 $x=2$）；最小值 $-2$（$x=-2$ 或 $x=1$）$md$, $md$闭区间最值三步：求驻点 → 算驻点值 → 与端点值比较；最值可能在端点取到，必须比较。$md$, $md$只比较驻点值得到「最大 2、最小 -2」看似正确但漏掉端点才是巧合；开区间题不能代入端点；把「驻点」直接当「极值点」。$md$, 3, '{"source":"同济大学数学系《高等数学》第七版 上册（高等教育出版社）第三章 §3.5 函数的极值与最大值最小值","url":null,"page":null,"year":2014,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.CALC.DIFF.MEAN$md$, $md$证明：当 $0<a<b$ 时，$\dfrac{b-a}{b}<\ln\dfrac{b}{a}<\dfrac{b-a}{a}$。$md$, $md$1. 取 $f(t)=\ln t$，在 $[a,b]$ 上连续、在 $(a,b)$ 内可导，满足拉格朗日中值定理条件。
2. 存在 $\xi\in(a,b)$，使 $\ln b-\ln a=\dfrac{b-a}{\xi}$。
3. 由 $a<\xi<b$ 得 $\dfrac{1}{b}<\dfrac{1}{\xi}<\dfrac{1}{a}$。
4. 三边同乘正数 $b-a$，即得 $\dfrac{b-a}{b}<\ln\dfrac{b}{a}<\dfrac{b-a}{a}$。$md$, $md$由 $\ln\dfrac{b}{a}=\dfrac{b-a}{\xi}$ 与 $\dfrac{1}{b}<\dfrac{1}{\xi}<\dfrac{1}{a}$ 乘 $b-a$ 得证。$md$, $md$证不等式的不等式夹逼套路：把两边写成「函数差」，用中值定理换成 $(b-a)f'(\xi)$，再用 $\xi$ 的范围夹逼；关键是选定辅助函数与区间。$md$, $md$在 $[1,b]$ 而不是 $[a,b]$ 上用定理（区间选错，结论不成立）；忘记 $b-a>0$ 所以乘的时候不等号方向不变；把 $\ln\frac{b}{a}$ 写成 $\ln b-\ln a$ 后又把 $\xi$ 的范围取成 $[a,b]$ 的闭区间。$md$, 4, '{"source":"同济大学数学系《高等数学》第七版 上册（高等教育出版社）第三章 §3.1 微分中值定理","url":null,"page":null,"year":2014,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.CALC.INT.SUBN$md$, $md$求不定积分 $\displaystyle\int\dfrac{x}{1+x^{2}}\,dx$。$md$, $md$1. 凑微分：$x\,dx=\dfrac{1}{2}d(x^{2})$，故 $\dfrac{x}{1+x^{2}}dx=\dfrac{1}{2}\cdot\dfrac{d(1+x^{2})}{1+x^{2}}$。
2. 令 $u=1+x^{2}$，积分化为 $\dfrac{1}{2}\displaystyle\int\dfrac{du}{u}$。
3. 得 $\dfrac{1}{2}\ln|u|+C$，回代 $u=1+x^{2}>0$，即 $\dfrac{1}{2}\ln(1+x^{2})+C$。$md$, $md$$\dfrac{1}{2}\ln(1+x^{2})+C$$md$, $md$分母是 $1+x^{2}$、分子有 $x$ 时，直接凑 $d(1+x^{2})$；不定积分最后一定要回代并加 $C$。$md$, $md$漏掉系数 $\frac{1}{2}$；写成 $\ln|1+x^{2}|$ 虽不错但可去掉绝对值（恒正）；忘记加任意常数 $C$。$md$, 1, '{"source":"同济大学数学系《高等数学》第七版 上册（高等教育出版社）第四章 §4.2 换元积分法","url":null,"page":null,"year":2014,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.CALC.INT.SUBN$md$, $md$求定积分 $\displaystyle\int_{0}^{\pi/2}\sin^{3}x\,dx$。$md$, $md$1. 拆成奇次幂：$\sin^{3}x=\sin x\,(1-\cos^{2}x)$。
2. 令 $u=\cos x$，则 $du=-\sin x\,dx$；上下限由 $x=0\to u=1$、$x=\frac{\pi}{2}\to u=0$。
3. 代入：$\displaystyle\int_{1}^{0}-(1-u^{2})\,du=\int_{0}^{1}(1-u^{2})\,du$。
4. 计算：$\left[u-\dfrac{u^{3}}{3}\right]_{0}^{1}=1-\dfrac{1}{3}=\dfrac{2}{3}$。$md$, $md$$\dfrac{2}{3}$$md$, $md$正弦奇次幂：留一个 $\sin x$ 与 $dx$ 凑 $d(\cos x)$，其余用 $\sin^{2}=1-\cos^{2}$ 换成余弦；定积分换元必须同步改上下限。$md$, $md$换元后仍用 $x$ 的上下限（$0$ 到 $\frac{\pi}{2}$）代入；忘记负号导致结果变号；结果写成 $\frac{2}{3}$ 但没检查上下限翻转。$md$, 3, '{"source":"同济大学数学系《高等数学》第七版 上册（高等教育出版社）第四章 §4.2 换元积分法；第五章 §5.2 定积分的换元法","url":null,"page":null,"year":2014,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.CALC.INT.PARTS$md$, $md$求不定积分 $\displaystyle\int x e^{x}\,dx$。$md$, $md$1. 按「反对幂指三」，$x$ 是幂函数排在指数前，取 $u=x$、$dv=e^{x}dx$。
2. 则 $du=dx$、$v=e^{x}$，代入 $\int u\,dv=uv-\int v\,du$。
3. 得 $x e^{x}-\displaystyle\int e^{x}dx=x e^{x}-e^{x}+C$。
4. 整理：$e^{x}(x-1)+C$。$md$, $md$$e^{x}(x-1)+C$$md$, $md$多项式乘指数/正弦：多项式当 $u$（求导降次），指数/三角当 $dv$；一次分部即可。$md$, $md$把 $e^{x}$ 当 $u$、$x$ 当 $dv$（越积越复杂）；符号写成 $uv+\int v\,du$；漏加 $C$。$md$, 2, '{"source":"同济大学数学系《高等数学》第七版 上册（高等教育出版社）第四章 §4.3 分部积分法","url":null,"page":null,"year":2014,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.CALC.INT.PARTS$md$, $md$求定积分 $\displaystyle\int_{0}^{1}x\ln x\,dx$。$md$, $md$1. 这是瑕积分（$x\to 0^{+}$ 时 $\ln x\to-\infty$），先按 $\lim_{t\to 0^{+}}\int_{t}^{1}$ 理解。
2. 分部：取 $u=\ln x$、$dv=x\,dx$，则 $du=\dfrac{dx}{x}$、$v=\dfrac{x^{2}}{2}$。
3. 原函数：$\dfrac{x^{2}}{2}\ln x-\displaystyle\int\dfrac{x^{2}}{2}\cdot\dfrac{1}{x}dx=\dfrac{x^{2}}{2}\ln x-\dfrac{x^{2}}{4}$。
4. 下限处理：$x\to 0^{+}$ 时 $x^{2}\ln x\to 0$、$\dfrac{x^{2}}{4}\to 0$，故下限贡献为 $0$。
5. 上限：$x=1$ 代入得 $0-\dfrac{1}{4}=-\dfrac{1}{4}$。$md$, $md$$-\dfrac{1}{4}$$md$, $md$对数函数只能当 $u$；含对数的定积分在端点可能是瑕点，要用极限处理下限，不能直接代 $x=0$。$md$, $md$把 $\ln x$ 当 $dv$（无法积出初等函数）；直接代 $x=0$ 得出「无意义」；漏掉下限极限导致误判发散；符号漏负号。$md$, 4, '{"source":"同济大学数学系《高等数学》第七版 上册（高等教育出版社）第四章 §4.3 分部积分法；第五章 §5.4 反常积分","url":null,"page":null,"year":2014,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.CALC.INT.DEFBY$md$, $md$设 $F(x)=\displaystyle\int_{0}^{x^{2}}\sin t\,dt$，求 $F'(x)$。$md$, $md$1. 套变上限积分求导公式：$\dfrac{d}{dx}\displaystyle\int_{a}^{u(x)}f(t)dt=f(u(x))\,u'(x)$。
2. 这里 $u(x)=x^{2}$、$f(t)=\sin t$，故 $F'(x)=\sin(x^{2})\cdot(x^{2})'$。
3. 得 $F'(x)=2x\sin(x^{2})$。$md$, $md$$F'(x)=2x\sin(x^{2})$$md$, $md$上限是 $x$ 的函数时，先换上限再乘上限导数；下限是常数时不影响求导。$md$, $md$漏乘 $2x$（只写 $\sin(x^{2})$）；把上限 $x^{2}$ 代进 $t$ 的位置时写成 $\sin x$；对 $F$ 先积分再求导（白算一遍）。$md$, 2, '{"source":"同济大学数学系《高等数学》第七版 上册（高等教育出版社）第五章 §5.3 微积分基本公式","url":null,"page":null,"year":2014,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.CALC.INT.DEFBY$md$, $md$设 $F(x)=\displaystyle\int_{x}^{x^{2}}e^{t^{2}}\,dt$，求 $F'(x)$。$md$, $md$1. 上下限都含 $x$，先拆成两段：$F(x)=\displaystyle\int_{0}^{x^{2}}e^{t^{2}}dt-\int_{0}^{x}e^{t^{2}}dt$。
2. 对第一段求导：$e^{x^{4}}\cdot 2x$。
3. 对第二段求导：$e^{x^{2}}\cdot 1$。
4. 相减得 $F'(x)=2x e^{x^{4}}-e^{x^{2}}$。$md$, $md$$F'(x)=2x e^{x^{4}}-e^{x^{2}}$$md$, $md$上下限都含 $x$：拆成「上限积分 − 下限积分」，分别对上限/下限求导（下限要变号），再合并。$md$, $md$直接写 $e^{x^{4}}-e^{x^{2}}$（漏掉上限导数 $2x$）；忘记下限那一项要变号；$e^{t^{2}}$ 里把 $t$ 换成上限时写错。$md$, 3, '{"source":"同济大学数学系《高等数学》第七版 上册（高等教育出版社）第五章 §5.3 微积分基本公式","url":null,"page":null,"year":2014,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.CALC.INT.AREA$md$, $md$求曲线 $y=x^{2}$ 与直线 $y=x$ 所围图形的面积。$md$, $md$1. 求交点：由 $x^{2}=x$ 得 $x=0$ 与 $x=1$，积分区间为 $[0,1]$。
2. 判断上下：在 $(0,1)$ 内 $x>x^{2}$，故上曲线为 $y=x$、下曲线为 $y=x^{2}$。
3. 列式：$S=\displaystyle\int_{0}^{1}\left(x-x^{2}\right)dx$。
4. 计算：$\left[\dfrac{x^{2}}{2}-\dfrac{x^{3}}{3}\right]_{0}^{1}=\dfrac{1}{2}-\dfrac{1}{3}=\dfrac{1}{6}$。$md$, $md$$\dfrac{1}{6}$$md$, $md$面积＝「上减下」在交点区间上积分；先解交点定区间，再用区间内一点判断谁在上。$md$, $md$不先求交点，凭感觉取 $[-1,1]$；上下曲线判断反导致结果为负（面积必须为正）；把 $\int_0^1$ 的上下限写反。$md$, 2, '{"source":"同济大学数学系《高等数学》第七版 上册（高等教育出版社）第六章 §6.1 定积分的元素法；第六章 平面图形的面积","url":null,"page":null,"year":2014,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.CALC.INT.AREA$md$, $md$曲线 $y=\sqrt{x}$（$0\le x\le 1$）绕 $x$ 轴旋转一周，求所得旋转体的体积。$md$, $md$1. 绕 $x$ 轴用圆盘法：$V=\pi\displaystyle\int_{a}^{b}y^{2}\,dx$。
2. 代入 $y=\sqrt{x}$、区间 $[0,1]$：$V=\pi\displaystyle\int_{0}^{1}x\,dx$。
3. 计算：$\pi\cdot\dfrac{1}{2}=\dfrac{\pi}{2}$。
4. 校验：所围区域是抛物线下的曲边三角形，旋转后为「喇叭」形尖锥，体积 $\frac{\pi}{2}$ 略小于同高圆柱体积 $\pi$，合理。$md$, $md$$\dfrac{\pi}{2}$$md$, $md$绕 $x$ 轴先写 $y^{2}$ 再积分；绕 $y$ 轴则用柱壳 $2\pi\int xy\,dx$ 或圆盘 $\pi\int x^{2}dy$，两种写法可互换验证。$md$, $md$绕 $x$ 轴写成 $\pi\int x\,dy$（混用两种方法）；忘记乘 $\pi$；把 $y^{2}=x$ 写成 $y^{2}=x^{2}$。$md$, 3, '{"source":"同济大学数学系《高等数学》第七版 上册（高等教育出版社）第六章 §6.2 旋转体的体积","url":null,"page":null,"year":2014,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.LINALG.MAT.DETCALC$md$, $md$计算三阶行列式 $D=\begin{vmatrix}2&1&0\\1&2&1\\0&1&2\end{vmatrix}$。$md$, $md$1. 按第一行展开：$D=2\begin{vmatrix}2&1\\1&2\end{vmatrix}-1\begin{vmatrix}1&1\\0&2\end{vmatrix}+0$。
2. 算二阶行列式：$\begin{vmatrix}2&1\\1&2\end{vmatrix}=4-1=3$；$\begin{vmatrix}1&1\\0&2\end{vmatrix}=2-0=2$。
3. 代入：$D=2\times 3-1\times 2=4$。$md$, $md$$D=4$$md$, $md$三阶优先按含 0 最多的一行（列）展开，把三阶降成三个二阶；或用对角线法则交叉校验。$md$, $md$展开时漏乘符号因子 $(-1)^{i+j}$（第一行第二列应为负号）；二阶行列式写成「主对角和」而不是「主对角积减副对角积」。$md$, 2, '{"source":"同济大学数学系《工程数学·线性代数》（高等教育出版社）第一章 行列式 §1.2 行列式按行按列展开","url":null,"page":null,"year":null,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.LINALG.MAT.DETCALC$md$, $md$计算范德蒙德行列式 $D=\begin{vmatrix}1&1&1\\a&b&c\\a^{2}&b^{2}&c^{2}\end{vmatrix}$。$md$, $md$1. 识别结构：每一列是 $(1,x,x^{2})^{T}$，是 $3$ 阶范德蒙德行列式，对应 $x_1=a,\ x_2=b,\ x_3=c$。
2. 套公式 $D=\prod_{1\le i<j\le 3}(x_j-x_i)$。
3. 写出三个因子：$x_2-x_1=b-a$、$x_3-x_1=c-a$、$x_3-x_2=c-b$。
4. 相乘得 $D=(b-a)(c-a)(c-b)$。$md$, $md$$D=(b-a)(c-a)(c-b)$$md$, $md$范德蒙德型直接套 $prod_{i<j}(x_j-x_i)$；符号不确定时用 $a=1,b=2,c=3$ 代数值检验正负。$md$, $md$因子顺序写成 $(a-b)(a-c)(b-c)$（每个都反号，三因子共变号，结果差一个负号）；漏掉 $(c-b)$ 这一项。$md$, 3, '{"source":"同济大学数学系《工程数学·线性代数》（高等教育出版社）第一章 行列式 §1.4 行列式的性质；范德蒙德行列式","url":null,"page":null,"year":null,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.LINALG.MAT.INVERSE$md$, $md$设 $A=\begin{pmatrix}1&2\\3&4\end{pmatrix}$，求 $A^{-1}$。$md$, $md$1. 算行列式：$|A|=1\times 4-2\times 3=-2\ne 0$，故 $A$ 可逆。
2. 二阶专用公式：$\begin{pmatrix}a&b\\c&d\end{pmatrix}^{-1}=\dfrac{1}{ad-bc}\begin{pmatrix}d&-b\\-c&a\end{pmatrix}$。
3. 代入：$A^{-1}=\dfrac{1}{-2}\begin{pmatrix}4&-2\\-3&1\end{pmatrix}=\begin{pmatrix}-2&1\\ \dfrac{3}{2}&-\dfrac{1}{2}\end{pmatrix}$。
4. 校验：$A\cdot A^{-1}=E$。$md$, $md$$A^{-1}=\begin{pmatrix}-2&1\\ \dfrac{3}{2}&-\dfrac{1}{2}\end{pmatrix}$$md$, $md$二阶用「主对角互换、副对角变号、除以行列式」；算完一定做一次 $AA^{-1}=E$ 的校验。$md$, $md$主对角没有互换；副对角忘记变号；漏除行列式（直接写伴随矩阵）；把 $|A|$ 算成 $1\times 4+2\times 3=10$。$md$, 2, '{"source":"同济大学数学系《工程数学·线性代数》（高等教育出版社）第二章 矩阵 §2.3 逆矩阵","url":null,"page":null,"year":null,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.LINALG.MAT.INVERSE$md$, $md$设方阵 $A$ 满足 $A^{2}-A-2E=O$。证明 $A$ 可逆并求 $A^{-1}$。$md$, $md$1. 把方程移项因式分解：$A^{2}-A=2E$，即 $A(A-E)=2E$。
2. 两边同除 $2$：$A\cdot\dfrac{A-E}{2}=E$。
3. 由「$AB=E\Rightarrow B=A^{-1}$」，得 $A$ 可逆且 $A^{-1}=\dfrac{1}{2}(A-E)$。
4. 校验：$A\cdot\dfrac{1}{2}(A-E)=\dfrac{1}{2}(A^{2}-A)=\dfrac{1}{2}\cdot 2E=E$。$md$, $md$$A^{-1}=\dfrac{1}{2}(A-E)$$md$, $md$抽象矩阵求逆只用一个判据：把已知方程整理成 $A\cdot B=kE$（$k\ne 0$），则 $A^{-1}=\frac{1}{k}B$。$md$, $md$试图解出 $A$ 的数值（本题 $A$ 不唯一）；因式分解写成 $(A-2)(A+1)=O$ 然后得出 $A=2E$（这是错的：矩阵乘法不可这样分解）；忘记除以 $k$。$md$, 3, '{"source":"同济大学数学系《工程数学·线性代数》（高等教育出版社）第二章 矩阵 §2.3 逆矩阵（矩阵方程）","url":null,"page":null,"year":null,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.LINALG.SYS.SOLVE$md$, $md$解线性方程组 $\begin{cases}x_1+x_2+x_3=6\\ x_1+2x_2+3x_3=14\\ x_1+4x_2+9x_3=36\end{cases}$。$md$, $md$1. 写增广矩阵并做行变换：$\left(\begin{array}{ccc|c}1&1&1&6\\1&2&3&14\\1&4&9&36\end{array}\right)\to\left(\begin{array}{ccc|c}1&1&1&6\\0&1&2&8\\0&3&8&30\end{array}\right)$。
2. 继续消元：第三行减三倍第二行，得 $\left(\begin{array}{ccc|c}1&1&1&6\\0&1&2&8\\0&0&2&6\end{array}\right)$。
3. 由第三行 $2x_3=6$ 得 $x_3=3$；回代第二行 $x_2+2x_3=8$ 得 $x_2=2$；再由第一行得 $x_1=6-2-3=1$。
4. 因 $r(A)=r(A|b)=3$ 等于未知数个数，解唯一。$md$, $md$$x_1=1,\ x_2=2,\ x_3=3$$md$, $md$非齐次方程组：增广矩阵化阶梯形 → 比较 $r(A)$ 与 $r(A|b)$ → 有解时回代求唯一解或取自由变量写通解。$md$, $md$只化系数矩阵不化增广矩阵，无法判断无解；回代顺序从下往上写反；把系数行列式（本题为范德蒙德型，非零）当成「解不唯一」的依据。$md$, 3, '{"source":"同济大学数学系《工程数学·线性代数》（高等教育出版社）第三章 矩阵的初等变换与线性方程组 §3.4 线性方程组的解","url":null,"page":null,"year":null,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.LINALG.SYS.SOLVE$md$, $md$求齐次线性方程组 $\begin{cases}x_1+x_2-x_3=0\\ 2x_1+2x_2-2x_3=0\end{cases}$ 的一个基础解系，并写出通解。$md$, $md$1. 系数矩阵化行阶梯形：$\begin{pmatrix}1&1&-1\\2&2&-2\end{pmatrix}\to\begin{pmatrix}1&1&-1\\0&0&0\end{pmatrix}$。
2. 读秩：$r(A)=1$，未知数个数 $n=3$，基础解系含 $n-r=2$ 个向量。
3. 取自由变量为 $x_2,x_3$，由 $x_1=-x_2+x_3$：令 $(x_2,x_3)=(1,0)$ 得 $\xi_1=(-1,1,0)^{T}$；令 $(x_2,x_3)=(0,1)$ 得 $\xi_2=(1,0,1)^{T}$。
4. 通解 $x=k_1\xi_1+k_2\xi_2$（$k_1,k_2$ 为任意常数）。$md$, $md$基础解系 $\xi_1=(-1,1,0)^{T},\ \xi_2=(1,0,1)^{T}$；通解 $x=k_1\xi_1+k_2\xi_2$$md$, $md$齐次方程组：$r(A)$ 定自由变量个数（$n-r$ 个），逐个令自由变量取单位向量解出主变量，即得基础解系。$md$, $md$只给一个解向量（$n-r=2$ 时必须给两个）；把主元列选错导致 $\xi$ 不是解（代回原方程即可发现）；忘了写「任意常数」。$md$, 3, '{"source":"同济大学数学系《工程数学·线性代数》（高等教育出版社）第三章 §3.4 线性方程组的解（齐次方程组的基础解系）","url":null,"page":null,"year":null,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.LINALG.EIG.EIGVAL$md$, $md$求 $A=\begin{pmatrix}1&2\\2&1\end{pmatrix}$ 的特征值与对应的特征向量。$md$, $md$1. 特征方程：$|\lambda E-A|=\begin{vmatrix}\lambda-1&-2\\-2&\lambda-1\end{vmatrix}=(\lambda-1)^{2}-4=0$。
2. 解得 $\lambda_1=3,\ \lambda_2=-1$。
3. 校验：$\lambda_1+\lambda_2=2=\mathrm{tr}A$，$\lambda_1\lambda_2=-3=|A|=-3$，一致。
4. 对 $\lambda_1=3$：解 $(3E-A)x=0$，即 $\begin{pmatrix}2&-2\\-2&2\end{pmatrix}x=0$，得 $x_1=x_2$，取 $p_1=(1,1)^{T}$。
5. 对 $\lambda_2=-1$：解 $(-E-A)x=0$，即 $\begin{pmatrix}-2&-2\\-2&-2\end{pmatrix}x=0$，得 $x_1=-x_2$，取 $p_2=(1,-1)^{T}$。$md$, $md$$\lambda_1=3$ 对应 $p_1=(1,1)^{T}$；$\lambda_2=-1$ 对应 $p_2=(1,-1)^{T}$$md$, $md$先解特征方程得 $\lambda$，再对每个 $\lambda$ 解齐次方程组得特征向量；算完用「迹＝特征值和、行列式＝特征值积」校验。$md$, $md$特征向量写成行向量（应为列向量）；只求出一个特征值；求特征向量时把 $(\lambda E-A)$ 写成 $(A-\lambda E)$ 后忘记方程仍是齐次的（不影响结果但易写错）。$md$, 2, '{"source":"同济大学数学系《工程数学·线性代数》（高等教育出版社）第五章 相似矩阵及二次型 §5.2 方阵的特征值与特征向量","url":null,"page":null,"year":null,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.LINALG.EIG.EIGVAL$md$, $md$设三阶矩阵 $A$ 的特征值为 $1,2,3$，求 $|A^{*}+E|$（$A^{*}$ 为 $A$ 的伴随矩阵）。$md$, $md$1. 由特征值之积得 $|A|=1\times 2\times 3=6$。
2. 伴随矩阵的特征值：若 $\lambda$ 是 $A$ 的特征值，则 $A^{*}$ 的特征值为 $\dfrac{|A|}{\lambda}$（因 $A$ 可逆）。
3. 故 $A^{*}$ 的特征值为 $6,3,2$。
4. $A^{*}+E$ 的特征值为 $6+1,3+1,2+1$，即 $7,4,3$。
5. 行列式等于特征值之积：$|A^{*}+E|=7\times 4\times 3=84$。$md$, $md$$|A^{*}+E|=84$$md$, $md$「求 $f(A)$ 的行列式」的标准做法：先由 $|A|=\prod\lambda_i$ 与 $A^{*}=\frac{|A|}{\lambda}$ 得 $f(A)$ 的特征值，再相乘；不必真的求矩阵。$md$, $md$直接用 $A^{*}=|A|A^{-1}$ 算出矩阵再求行列式（计算量爆炸且易错）；$A^{*}$ 的特征值误写成 $|A|\lambda$；漏掉 $+E$ 的平移（应为 $\lambda_i+1$）。$md$, 4, '{"source":"同济大学数学系《工程数学·线性代数》（高等教育出版社）第五章 §5.3 相似矩阵（特征值的性质）；§2.3 伴随矩阵","url":null,"page":null,"year":null,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.LINALG.EIG.QUADFORM$md$, $md$判断二次型 $f=2x_1^{2}+2x_2^{2}+2x_3^{2}+2x_1x_2$ 是否正定。$md$, $md$1. 写对称矩阵：交叉项 $2x_1x_2$ 的系数为 $2$，故 $a_{12}=a_{21}=1$；其余交叉项系数为 $0$。得 $A=\begin{pmatrix}2&1&0\\1&2&0\\0&0&2\end{pmatrix}$。
2. 算顺序主子式：$\Delta_1=2>0$；$\Delta_2=\begin{vmatrix}2&1\\1&2\end{vmatrix}=3>0$；$\Delta_3=|A|=2\times 3=6>0$。
3. 三个顺序主子式全正，故 $f$ 正定。
4. 校验：$A$ 的特征值为 $3,1,2$，全正，结论一致。$md$, $md$正定（顺序主子式 $2,3,6$ 全正）$md$, $md$正定判定首选顺序主子式全正；用特征值或「配方成平方和」做交叉校验。$md$, $md$把交叉项系数 $2$ 直接写进矩阵元素（应为 $2/2=1$）；只检查 $\Delta_3$ 或只检查对角元；$\Delta_2$ 把行列式算成 $4+1=5$。$md$, 3, '{"source":"同济大学数学系《工程数学·线性代数》（高等教育出版社）第五章 §5.6 二次型及其标准形（正定二次型）","url":null,"page":null,"year":null,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.LINALG.EIG.QUADFORM$md$, $md$求参数 $a$ 的取值范围，使二次型 $f=x_1^{2}+ax_2^{2}+x_3^{2}+2x_1x_2$ 正定。$md$, $md$1. 写对称矩阵：$A=\begin{pmatrix}1&1&0\\1&a&0\\0&0&1\end{pmatrix}$（交叉项 $2x_1x_2$ 对应 $a_{12}=a_{21}=1$）。
2. 顺序主子式：$\Delta_1=1>0$；$\Delta_2=\begin{vmatrix}1&1\\1&a\end{vmatrix}=a-1$；$\Delta_3=|A|\cdot 1=a-1$。
3. 正定要求 $\Delta_2>0$ 且 $\Delta_3>0$，即 $a-1>0$。
4. 故 $a>1$。$md$, $md$$a>1$$md$, $md$含参数正定题：写出对称矩阵 → 逐个算顺序主子式 → 取交集解不等式组；注意 $\Delta_3$ 也要验证，别只解 $\Delta_2$。$md$, $md$漏掉 $\Delta_3$ 的验证（$a_{33}=1$ 使两者恰好相同，换个数就可能出现 $a$ 的额外限制）；交叉项系数不除 2；把结论写成 $a\ge 1$（$a=1$ 时 $|A|=0$ 半正定）。$md$, 3, '{"source":"同济大学数学系《工程数学·线性代数》（高等教育出版社）第五章 §5.6 二次型及其标准形（正定的判定）","url":null,"page":null,"year":null,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.PROB.BASIC.BAYES$md$, $md$某地区人群患病率为 $1\%$。一种检测手段对患病者呈阳性的概率为 $99\%$，对健康者呈阳性的概率为 $5\%$。若某人的检测结果为阳性，求他实际患病的概率。$md$, $md$1. 设 $A$＝患病，$B$＝检测阳性。已知 $P(A)=0.01$，$P(\bar A)=0.99$，$P(B|A)=0.99$，$P(B|\bar A)=0.05$。
2. 全概率公式求分母：$P(B)=0.01\times 0.99+0.99\times 0.05=0.0099+0.0495=0.0594$。
3. 贝叶斯公式：$P(A|B)=\dfrac{P(A)P(B|A)}{P(B)}=\dfrac{0.0099}{0.0594}$。
4. 化简：$\dfrac{0.0099}{0.0594}=\dfrac{1}{6}\approx 0.1667$。$md$, $md$$P(A|B)=\dfrac{1}{6}\approx 16.67\%$$md$, $md$先写完备事件组（患病/健康），用全概率算「阳性」的总概率当分母，再用贝叶斯算后验；此题是「基础率谬误」的经典反例。$md$, $md$直接把 $P(B|A)=0.99$ 当作 $P(A|B)$（本题真正的答案是 1/6，远小于 99%）；全概率漏掉健康者那一项；把 $1\%$ 写成 $0.1$。$md$, 4, '{"source":"盛骤等《概率论与数理统计》（高等教育出版社）第一章 概率论的基本概念 §1.5 条件概率（贝叶斯公式）","url":null,"page":null,"year":null,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.PROB.BASIC.BAYES$md$, $md$某厂三台机床加工同一种零件，产量占比分别为 $45\%$、$35\%$、$20\%$，废品率分别为 $4\%$、$2\%$、$5\%$。（1）求全厂废品率；（2）已知抽到一件废品，求它来自第三台机床的概率。$md$, $md$1. 设 $A_i$＝零件来自第 $i$ 台机床，$B$＝零件是废品。$P(A_1)=0.45,P(A_2)=0.35,P(A_3)=0.20$，且 $\sum P(A_i)=1$，构成完备事件组。
2. 全概率：$P(B)=0.45\times 0.04+0.35\times 0.02+0.20\times 0.05=0.018+0.007+0.010=0.035$。
3. 贝叶斯：$P(A_3|B)=\dfrac{P(A_3)P(B|A_3)}{P(B)}=\dfrac{0.010}{0.035}=\dfrac{2}{7}$。
4. 数值：$\dfrac{2}{7}\approx 0.2857$。$md$, $md$（1）$P(B)=0.035$；（2）$P(A_3|B)=\dfrac{2}{7}\approx 28.57\%$$md$, $md$「全厂废品率」是全概率公式的标准问法；「废品来自哪里」是贝叶斯公式的标准问法，两问往往连体出现，分母共用。$md$, $md$两问各算一遍分母（浪费且易算错）；$P(A_3|B)$ 写成 $P(B|A_3)=0.05$；占比不检查是否为 1，直接代入。$md$, 3, '{"source":"盛骤等《概率论与数理统计》（高等教育出版社）第一章 §1.5 条件概率（全概率公式与贝叶斯公式）","url":null,"page":null,"year":null,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.PROB.BASIC.INDP$md$, $md$已知 $P(A)=0.5,\ P(B)=0.4,\ P(AB)=0.2$。（1）求 $P(A\cup B)$；（2）判断 $A$ 与 $B$ 是否相互独立。$md$, $md$1. 加法公式：$P(A\cup B)=P(A)+P(B)-P(AB)=0.5+0.4-0.2=0.7$。
2. 独立判据：算 $P(A)P(B)=0.5\times 0.4=0.2$。
3. 与 $P(AB)=0.2$ 比较，二者相等，故 $A$ 与 $B$ 相互独立。$md$, $md$（1）$P(A\cup B)=0.7$；（2）$P(AB)=P(A)P(B)$，$A$ 与 $B$ 独立$md$, $md$加法公式用于「并」，独立判据用于「交」；判断独立只比较乘积，不需要求条件概率。$md$, $md$把独立与互斥混为一谈（互斥时 $P(AB)=0$，本题 $P(AB)=0.2\ne 0$，显然不互斥）；加法公式漏减 $P(AB)$。$md$, 1, '{"source":"盛骤等《概率论与数理统计》（高等教育出版社）第一章 §1.6 独立性","url":null,"page":null,"year":null,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.PROB.BASIC.INDP$md$, $md$某射手每次射击命中目标的概率为 $0.6$，各次射击相互独立。求他连续射击 $3$ 次至少命中 $1$ 次的概率。$md$, $md$1. 设 $A_i$＝第 $i$ 次命中，则 $A_1,A_2,A_3$ 相互独立，$P(\bar A_i)=0.4$。
2. 「至少命中一次」的对立事件是「三次全不中」，后者的概率为 $0.4^{3}=0.064$。
3. 所求 $P=1-0.064=0.936$。$md$, $md$$0.936$$md$, $md$「至少一次」一律走对立事件：$1-\prod P(\bar A_i)$；独立性是乘法能直接连乘的前提。$md$, $md$直接算 $3\times 0.6=1.8$（概率超过 1）；少算一次得 $3\times 0.6\times 0.4^{2}=0.288$（那是「恰有一次」）；把 $0.6^{3}$ 当成至少一次。$md$, 2, '{"source":"盛骤等《概率论与数理统计》（高等教育出版社）第一章 §1.6 独立性（伯努利试验）","url":null,"page":null,"year":null,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.PROB.RV.NORMAL$md$, $md$设 $X\sim N(2,4)$，求 $P(0<X<4)$。已知 $\Phi(1)=0.8413$。$md$, $md$1. 认清参数：$\mu=2$，方差 $\sigma^{2}=4$，故标准差 $\sigma=2$。
2. 标准化：$Z=\dfrac{X-2}{2}\sim N(0,1)$；$X=0$ 对应 $Z=-1$，$X=4$ 对应 $Z=1$。
3. 故 $P(0<X<4)=P(-1<Z<1)=\Phi(1)-\Phi(-1)$。
4. 用对称性 $\Phi(-1)=1-\Phi(1)$：$=2\Phi(1)-1=2\times 0.8413-1=0.6826$。$md$, $md$$P(0<X<4)=0.6826$$md$, $md$标准化三步：确认 $\sigma$（不是 $\sigma^{2}$）→ 端点同减 $\mu$ 再除 $\sigma$ → 用 $\Phi$ 与对称性求值。$md$, $md$把方差 $4$ 当标准差代入得到 $Z=\frac{X-2}{4}$；忘记 $\Phi(-1)$ 要换成正的 $\Phi(1)$；把区间写成 $P(X<4)-P(X<0)$ 后漏掉第二项。$md$, 2, '{"source":"盛骤等《概率论与数理统计》（高等教育出版社）第二章 随机变量及其分布 §2.4 连续型随机变量（正态分布）","url":null,"page":null,"year":null,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.PROB.RV.NORMAL$md$, $md$设 $X\sim N(1,4)$，且已知 $P(X>3)=0.1587$。求 $P(-1<X<3)$。$md$, $md$1. 标准化：$Z=\dfrac{X-1}{2}\sim N(0,1)$，于是 $X>3\Leftrightarrow Z>1$，得 $P(Z>1)=0.1587$。
2. 由对称性，$P(Z<-1)=P(Z>1)=0.1587$。
3. 所求 $P(-1<X<3)=P(-1<Z<1)=1-P(Z<-1)-P(Z>1)$。
4. 代入：$=1-0.1587-0.1587=0.6826$。$md$, $md$$P(-1<X<3)=0.6826$$md$, $md$已知单侧尾部概率时，先用对称性补齐另一侧，再用「1 减去两个尾部」得中间区间；本题两端点恰好是 $\mu\pm\sigma$。$md$, $md$只减一个尾部得 $0.8413$；忘记 $\sigma=2$ 导致端点算成 $\pm 4$；把 $P(X>3)$ 与 $P(X<3)$ 混淆。$md$, 3, '{"source":"盛骤等《概率论与数理统计》（高等教育出版社）第二章 §2.4 正态分布的性质（对称性）","url":null,"page":null,"year":null,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.PROB.RV.FUNC$md$, $md$设 $X\sim U(0,1)$，令 $Y=-2\ln X$，求 $Y$ 的概率密度函数。$md$, $md$1. 先定范围：$X\in(0,1)$ 时 $\ln X<0$，故 $Y=-2\ln X>0$。
2. 求分布函数：当 $y>0$ 时，$F_Y(y)=P(-2\ln X\le y)=P\left(\ln X\ge -\dfrac{y}{2}\right)=P\left(X\ge e^{-y/2}\right)$。
3. $X\sim U(0,1)$ 的分布函数为 $F_X(x)=x\ (0<x<1)$，故 $P\left(X\ge e^{-y/2}\right)=1-e^{-y/2}$。
4. 求导得密度：$f_Y(y)=\dfrac{d}{dy}\left(1-e^{-y/2}\right)=\dfrac{1}{2}e^{-y/2}\ (y>0)$。
5. 即 $Y$ 服从参数为 $\dfrac{1}{2}$ 的指数分布。$md$, $md$$f_Y(y)=\dfrac{1}{2}e^{-y/2}\ (y>0)$，即 $Y\sim E\left(\dfrac{1}{2}\right)$$md$, $md$分布函数法：写 $F_Y(y)=P(g(X)\le y)$ → 解出 $X$ 的范围（注意 $g$ 单调递减要变号）→ 用 $F_X$ 表示 → 求导。$md$, $md$漏写 $y>0$ 的范围；不等号方向没变（$\ln X\ge -y/2$ 易误写成 $\le$）；求导时漏乘链式因子 $\frac{1}{2}$；把参数写成 $2$（指数分布参数是 $\frac{1}{2}$）。$md$, 3, '{"source":"盛骤等《概率论与数理统计》（高等教育出版社）第二章 §2.5 随机变量的函数及其分布","url":null,"page":null,"year":null,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.PROB.RV.FUNC$md$, $md$设 $X$ 的概率密度为 $f_X(x)=2x\ (0<x<1)$，其余为 $0$。令 $Y=X^{2}$，求 $Y$ 的概率密度。$md$, $md$1. 定范围：$0<X<1\Rightarrow 0<Y<1$。
2. 求分布函数：当 $0<y<1$ 时，$F_Y(y)=P(X^{2}\le y)=P\left(X\le\sqrt{y}\right)$（$X>0$ 故取正根）。
3. 用 $f_X$ 积分：$F_Y(y)=\displaystyle\int_{0}^{\sqrt{y}}2x\,dx=\left[x^{2}\right]_{0}^{\sqrt{y}}=y$。
4. 求导：$f_Y(y)=1\ (0<y<1)$，其余为 $0$。即 $Y\sim U(0,1)$。$md$, $md$$f_Y(y)=1\ (0<y<1)$，$Y\sim U(0,1)$$md$, $md$分布函数法（也可用公式法：$g$ 在 $(0,1)$ 上单调，$f_Y(y)=f_X(\sqrt{y})\cdot\frac{1}{2\sqrt{y}}=2\sqrt{y}\cdot\frac{1}{2\sqrt{y}}=1$）。$md$, $md$漏写 $0<y<1$；用公式法但忘了 $|h'(y)|$ 的绝对值；若 $X$ 可取负值（如 $X$ 在 $(-1,1)$），$P(X^2\le y)$ 要拆成两段，直接取正根就错了。$md$, 3, '{"source":"盛骤等《概率论与数理统计》（高等教育出版社）第二章 §2.5 随机变量的函数及其分布","url":null,"page":null,"year":null,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.PROB.NUM.EXPECT$md$, $md$设随机变量 $X$ 的分布列为 $P(X=-1)=0.2,\ P(X=0)=0.5,\ P(X=1)=0.3$。求 $E(X)$ 与 $D(X)$。$md$, $md$1. 期望：$E(X)=(-1)\times 0.2+0\times 0.5+1\times 0.3=-0.2+0.3=0.1$。
2. 算 $E(X^{2})$：$E(X^{2})=1\times 0.2+0\times 0.5+1\times 0.3=0.5$。
3. 方差：$D(X)=E(X^{2})-[E(X)]^{2}=0.5-0.01=0.49$。$md$, $md$$E(X)=0.1$，$D(X)=0.49$$md$, $md$离散型：期望按分布列加权，方差用 $E(X^{2})-[E(X)]^{2}$；算完检查 $D(X)\ge 0$ 且 $D(X)=\sum(x_i-EX)^2p_i$ 一致。$md$, $md$把 $E(X^2)$ 当成 $(E X)^2=0.01$；方差写成 $[E(X)]^{2}-E(X^{2})$ 得负值；漏掉 $x=0$ 的那一项（不影响结果，但 $E(X^2)$ 易算错成 0.2）。$md$, 2, '{"source":"盛骤等《概率论与数理统计》（高等教育出版社）第四章 随机变量的数字特征 §4.1 数学期望；§4.2 方差","url":null,"page":null,"year":null,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.PROB.NUM.EXPECT$md$, $md$设连续型随机变量 $X$ 的概率密度为 $f(x)=2x\ (0<x<1)$，其余为 $0$。求 $E(X)$ 与 $D(X)$。$md$, $md$1. 期望：$E(X)=\displaystyle\int_{0}^{1}x\cdot 2x\,dx=2\int_{0}^{1}x^{2}dx=\dfrac{2}{3}$。
2. 二阶矩：$E(X^{2})=\displaystyle\int_{0}^{1}x^{2}\cdot 2x\,dx=2\int_{0}^{1}x^{3}dx=\dfrac{1}{2}$。
3. 方差：$D(X)=E(X^{2})-[E(X)]^{2}=\dfrac{1}{2}-\dfrac{4}{9}=\dfrac{1}{18}$。$md$, $md$$E(X)=\dfrac{2}{3}$，$D(X)=\dfrac{1}{18}$$md$, $md$连续型把求和换成积分，且只在密度的支撑集上积（区间外密度为 0）；二阶矩用 $\int x^2 f(x)dx$。$md$, $md$积分区间写成 $(-\infty,+\infty)$ 却不考虑密度为 0；把 $E(X^2)$ 写成 $\int 2x\,dx$（漏掉 $x^2$ 因子）；方差通分算错。$md$, 3, '{"source":"盛骤等《概率论与数理统计》（高等教育出版社）第四章 §4.1 数学期望（连续型）；§4.2 方差","url":null,"page":null,"year":null,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.PROB.NUM.COV$md$, $md$已知 $D(X)=4,\ D(Y)=9$，$X$ 与 $Y$ 的相关系数 $\rho_{XY}=0.5$。求 $\mathrm{Cov}(X,Y)$、$D(X+Y)$ 与 $D(X-Y)$。$md$, $md$1. 标准差：$\sigma_X=2,\ \sigma_Y=3$。
2. 由 $\rho=\dfrac{\mathrm{Cov}}{\sigma_X\sigma_Y}$ 得 $\mathrm{Cov}(X,Y)=0.5\times 2\times 3=3$。
3. 和的方差：$D(X+Y)=D(X)+D(Y)+2\mathrm{Cov}(X,Y)=4+9+6=19$。
4. 差的方差：$D(X-Y)=D(X)+D(Y)-2\mathrm{Cov}(X,Y)=4+9-6=7$。$md$, $md$$\mathrm{Cov}(X,Y)=3$，$D(X+Y)=19$，$D(X-Y)=7$$md$, $md$相关系数→协方差靠 $\mathrm{Cov}=\rho\sigma_X\sigma_Y$（注意用标准差）；和的方差公式里交叉项是 $+2\mathrm{Cov}$，差是 $-2\mathrm{Cov}$。$md$, $md$把 $D(X)=4$ 当标准差代入得 $\mathrm{Cov}=0.5\times4\times9=18$；$D(X-Y)$ 忘记交叉项变号写成 $4+9+6=19$；认为 $D(X-Y)=D(X)-D(Y)=5$。$md$, 3, '{"source":"盛骤等《概率论与数理统计》（高等教育出版社）第四章 §4.3 协方差及相关系数","url":null,"page":null,"year":null,"verifiedBy":"assumed"}'::jsonb),
  ($md$MATH.PROB.NUM.COV$md$, $md$设 $X\sim U(0,1)$，令 $Y=X^{2}$。求 $\mathrm{Cov}(X,Y)$ 与 $X,Y$ 的相关系数 $\rho_{XY}$。$md$, $md$1. 需要的矩：$E(X)=\dfrac{1}{2}$，$E(X^{2})=\dfrac{1}{3}$，$E(X^{3})=\dfrac{1}{4}$，$E(X^{4})=\dfrac{1}{5}$。
2. 协方差：$\mathrm{Cov}(X,Y)=E(XY)-E(X)E(Y)=E(X^{3})-E(X)E(X^{2})=\dfrac{1}{4}-\dfrac{1}{2}\cdot\dfrac{1}{3}=\dfrac{1}{12}$。
3. 方差：$D(X)=E(X^{2})-[E(X)]^{2}=\dfrac{1}{3}-\dfrac{1}{4}=\dfrac{1}{12}$；$D(Y)=D(X^{2})=E(X^{4})-[E(X^{2})]^{2}=\dfrac{1}{5}-\dfrac{1}{9}=\dfrac{4}{45}$。
4. 相关系数：$\rho=\dfrac{1/12}{\sqrt{\frac{1}{12}\cdot\frac{4}{45}}}=\dfrac{1/12}{\sqrt{\frac{1}{135}}}=\dfrac{\sqrt{15}}{4}\approx 0.968$。$md$, $md$$\mathrm{Cov}(X,Y)=\dfrac{1}{12}$，$\rho_{XY}=\dfrac{\sqrt{15}}{4}\approx 0.968$$md$, $md$先算 $E(X)$ 到 $E(X^{4})$ 的四个矩，再把 $D(Y)$ 当「$X^2$ 的方差」处理；相关系数接近 1 符合 $Y=X^2$ 在 $(0,1)$ 上近似线性递增的直觉。$md$, $md$把 $E(Y)$ 当成 $[E(X)]^{2}$（应为 $E(X^{2})=\frac{1}{3}$）；$D(Y)$ 用 $D(X)$ 的公式套（$Y=X^2$ 的方差要算 $E(X^4)$）；$\rho>1$ 说明某步算错，必须回查。$md$, 4, '{"source":"盛骤等《概率论与数理统计》（高等教育出版社）第四章 §4.3 协方差及相关系数（计算）","url":null,"page":null,"year":null,"verifiedBy":"assumed"}'::jsonb)
)
INSERT INTO public_question
  (knowledge_point_id, subject, stem_md, solution_md, answer, method_md, pitfalls_md, difficulty, provenance, is_active)
SELECT k.id, 'MATH', v.stem_md, v.solution_md, v.answer, v.method_md, v.pitfalls_md, v.difficulty, v.provenance, true
  FROM v
  JOIN knowledge_point k ON k.code = v.kp_code
 WHERE NOT EXISTS (
   SELECT 1 FROM public_question q
    WHERE q.knowledge_point_id = k.id
      AND md5(q.stem_md) = md5(v.stem_md)
 );

COMMIT;
