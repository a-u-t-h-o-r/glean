-- V8 方法摘要补强（A49 纪律：不改已冻结的 V5，增量走新版本）
-- 正文逐字来自 docs/public-library/sql/methods-update-001.generated.sql（由 build-methods-sql.mjs 生成）
-- 幂等：按 knowledge_point.code + md5(stem_md) 定位，仅在新值与原值不同时更新；重复执行 UPDATE 0 行
-- 覆盖 7 题：Q-02/Q-03/Q-10/Q-15/Q-17/Q-27/Q-31
-- methods-update-001：方法摘要补强（A59 闸门 · 方法层注入 P2 的数据前置）
-- 生成：docs/public-library/tools/build-methods-sql.mjs（正文取自 public_questions.csv，不手抄）
-- 覆盖：Q-02 / Q-03 / Q-10 / Q-15 / Q-17 / Q-27 / Q-31（共 7 题；其余 33 题本次未动）
-- 幂等：按 knowledge_point.code + md5(stem_md) 定位，仅在新值与原值不同时更新；重复执行 UPDATE 0 行
-- ⚠ V5__seed_public.sql 已应用并冻结（A49）。请把本文件内容包成新的版本号迁移（如 V7__methods_update_001.sql），
--   不要改写 V5，否则 Flyway 会报 Migration checksum mismatch。


-- Q-02 ｜ MATH.CALC.LIMIT.EQUIV ｜ 方法只有一句话，注入口径下信息量不足
UPDATE public_question q
   SET method_md = $md$识别：分子分母都趋 0，且每个因子能对上标准等价（$\ln(1+u)\sim u$、$1-\cos u\sim \dfrac{u^{2}}{2}$、$\sin u\sim u$）。步骤：先看型别，再把每个因子整体换成等价无穷小，系数（如 $\dfrac{1}{2}$）跟着保留，最后约分。边界：只对乘除因子整体替换；遇到加减先提公因式化成乘积，否则差项会被算错。$md$,
       updated_at = now()
  FROM knowledge_point k
 WHERE k.id = q.knowledge_point_id
   AND k.code = $md$MATH.CALC.LIMIT.EQUIV$md$
   AND md5(q.stem_md) = md5($md$求极限 $\lim_{x\to 0}\dfrac{\ln(1+x^{2})}{1-\cos x}$。$md$)
   AND q.method_md IS DISTINCT FROM $md$识别：分子分母都趋 0，且每个因子能对上标准等价（$\ln(1+u)\sim u$、$1-\cos u\sim \dfrac{u^{2}}{2}$、$\sin u\sim u$）。步骤：先看型别，再把每个因子整体换成等价无穷小，系数（如 $\dfrac{1}{2}$）跟着保留，最后约分。边界：只对乘除因子整体替换；遇到加减先提公因式化成乘积，否则差项会被算错。$md$;

-- Q-03 ｜ MATH.CALC.LIMIT.LHOSPITAL ｜ 同上：缺「识别条件 / 步骤 / 边界」三要素
UPDATE public_question q
   SET method_md = $md$识别：先确认是 $0/0$ 或 $\infty/\infty$ 型，否则不能洛。步骤：分子分母分别求导，再代点；一次没成型就再洛一次，每次都要重新验型。边界：若洛后反而变复杂（或需洛三次以上），改用泰勒展开交叉验证，通常更快也更稳。$md$,
       updated_at = now()
  FROM knowledge_point k
 WHERE k.id = q.knowledge_point_id
   AND k.code = $md$MATH.CALC.LIMIT.LHOSPITAL$md$
   AND md5(q.stem_md) = md5($md$求极限 $\lim_{x\to 0}\dfrac{e^{x}-1-x}{x^{2}}$。$md$)
   AND q.method_md IS DISTINCT FROM $md$识别：先确认是 $0/0$ 或 $\infty/\infty$ 型，否则不能洛。步骤：分子分母分别求导，再代点；一次没成型就再洛一次，每次都要重新验型。边界：若洛后反而变复杂（或需洛三次以上），改用泰勒展开交叉验证，通常更快也更稳。$md$;

-- Q-10 ｜ MATH.CALC.DIFF.MEAN ｜ pitfalls 129 字，超出 120 字上限
UPDATE public_question q
   SET pitfalls_md = $md$辅助函数与区间选错（如用 $[1,b]$ 代替 $[a,b]$，结论不成立）；忘了 $b-a>0$，两边同除时不等号方向不变；把 $\xi$ 的开区间 $(a,b)$ 当成可代端点的闭区间。$md$,
       updated_at = now()
  FROM knowledge_point k
 WHERE k.id = q.knowledge_point_id
   AND k.code = $md$MATH.CALC.DIFF.MEAN$md$
   AND md5(q.stem_md) = md5($md$证明：当 $0<a<b$ 时，$\dfrac{b-a}{b}<\ln\dfrac{b}{a}<\dfrac{b-a}{a}$。$md$)
   AND q.pitfalls_md IS DISTINCT FROM $md$辅助函数与区间选错（如用 $[1,b]$ 代替 $[a,b]$，结论不成立）；忘了 $b-a>0$，两边同除时不等号方向不变；把 $\xi$ 的开区间 $(a,b)$ 当成可代端点的闭区间。$md$;

-- Q-15 ｜ MATH.CALC.INT.DEFBY ｜ 方法只有一句话，未说明下限含 $x$ 的情形
UPDATE public_question q
   SET method_md = $md$识别：积分限里含有 $x$（上限或下限是 $x$ 的函数）。步骤：先把上限代入被积函数，再乘上限的导数；下限是常数时贡献为零；下限含 $x$ 时同样代入但带负号，并乘其导数。边界：上下限都含 $x$ 时拆成两段分别求导；不要先求原函数再求导，慢且易错。$md$,
       updated_at = now()
  FROM knowledge_point k
 WHERE k.id = q.knowledge_point_id
   AND k.code = $md$MATH.CALC.INT.DEFBY$md$
   AND md5(q.stem_md) = md5($md$设 $F(x)=\displaystyle\int_{0}^{x^{2}}\sin t\,dt$，求 $F'(x)$。$md$)
   AND q.method_md IS DISTINCT FROM $md$识别：积分限里含有 $x$（上限或下限是 $x$ 的函数）。步骤：先把上限代入被积函数，再乘上限的导数；下限是常数时贡献为零；下限含 $x$ 时同样代入但带负号，并乘其导数。边界：上下限都含 $x$ 时拆成两段分别求导；不要先求原函数再求导，慢且易错。$md$;

-- Q-17 ｜ MATH.CALC.INT.AREA ｜ 方法只有一句话，缺分段与符号判据
UPDATE public_question q
   SET method_md = $md$识别：求两曲线围成图形的面积。步骤：联立求交点 → 用交点分区 → 在每个区间内取一点比较函数值、定出谁在上 → 按「上减下」列定积分 → 取正值。边界：交点可能不止两个，需分段积分；上下判反只会让结果变负，面积答案必须为正。$md$,
       updated_at = now()
  FROM knowledge_point k
 WHERE k.id = q.knowledge_point_id
   AND k.code = $md$MATH.CALC.INT.AREA$md$
   AND md5(q.stem_md) = md5($md$求曲线 $y=x^{2}$ 与直线 $y=x$ 所围图形的面积。$md$)
   AND q.method_md IS DISTINCT FROM $md$识别：求两曲线围成图形的面积。步骤：联立求交点 → 用交点分区 → 在每个区间内取一点比较函数值、定出谁在上 → 按「上减下」列定积分 → 取正值。边界：交点可能不止两个，需分段积分；上下判反只会让结果变负，面积答案必须为正。$md$;

-- Q-27 ｜ MATH.LINALG.EIG.QUADFORM ｜ 方法只有一句话，缺「交叉项系数除以 2」与误判点
UPDATE public_question q
   SET method_md = $md$识别：二次型矩阵对称，判正定。步骤：先按「交叉项系数除以 2」写出矩阵；首选逐个顺序主子式 $\Delta_1,\dots,\Delta_n$ 全正；再用特征值全正或配方成平方和交叉校验。边界：只查对角元或只查 $\Delta_n$ 都会误判，必须逐个顺序主子式都不小于零且尾项为正。$md$,
       updated_at = now()
  FROM knowledge_point k
 WHERE k.id = q.knowledge_point_id
   AND k.code = $md$MATH.LINALG.EIG.QUADFORM$md$
   AND md5(q.stem_md) = md5($md$判断二次型 $f=2x_1^{2}+2x_2^{2}+2x_3^{2}+2x_1x_2$ 是否正定。$md$)
   AND q.method_md IS DISTINCT FROM $md$识别：二次型矩阵对称，判正定。步骤：先按「交叉项系数除以 2」写出矩阵；首选逐个顺序主子式 $\Delta_1,\dots,\Delta_n$ 全正；再用特征值全正或配方成平方和交叉校验。边界：只查对角元或只查 $\Delta_n$ 都会误判，必须逐个顺序主子式都不小于零且尾项为正。$md$;

-- Q-31 ｜ MATH.PROB.BASIC.INDP ｜ 方法只有一句话，缺独立 ≠ 互斥的边界
UPDATE public_question q
   SET method_md = $md$识别：给 $P(A),P(B),P(AB)$，要求「至少一个」或判独立。步骤：求并用加法公式 $P(A\cup B)=P(A)+P(B)-P(AB)$；判独立只比较 $P(AB)$ 与 $P(A)P(B)$ 是否相等，不必求条件概率。边界：独立 ≠ 互斥（互斥时 $P(AB)=0$），独立也不必 $P(A)=P(B)$。$md$,
       updated_at = now()
  FROM knowledge_point k
 WHERE k.id = q.knowledge_point_id
   AND k.code = $md$MATH.PROB.BASIC.INDP$md$
   AND md5(q.stem_md) = md5($md$已知 $P(A)=0.5,\ P(B)=0.4,\ P(AB)=0.2$。（1）求 $P(A\cup B)$；（2）判断 $A$ 与 $B$ 是否相互独立。$md$)
   AND q.method_md IS DISTINCT FROM $md$识别：给 $P(A),P(B),P(AB)$，要求「至少一个」或判独立。步骤：求并用加法公式 $P(A\cup B)=P(A)+P(B)-P(AB)$；判独立只比较 $P(AB)$ 与 $P(A)P(B)$ 是否相等，不必求条件概率。边界：独立 ≠ 互斥（互斥时 $P(AB)=0$），独立也不必 $P(A)=P(B)$。$md$;

