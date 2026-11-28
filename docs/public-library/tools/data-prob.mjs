// B1 批次·概率论与数理统计（MATH.PROB）知识点与标杆题草稿
// 口径：docs/public-library-spec.md v1.0 §2–§5；题解均按公开教材标准解法重写，
// verifiedBy = "assumed"（A47 / agent-todos-009 §4.3 / 冻结口径 35）：出处可核但未经所有者签字。

const BOOK_PROB = (chapterSection) => ({
  source: '盛骤等《概率论与数理统计》（高等教育出版社）' + chapterSection,
  url: null,
  page: null,
  year: null,
  verifiedBy: 'assumed',
});

export const sections = [
  {
    code: 'MATH.PROB.BASIC',
    name: '随机事件与概率',
    chapter: 'MATH.PROB',
    description: '事件的运算、条件概率、全概率与贝叶斯、独立性。这一节是概率部分所有应用题的建模入口。',
  },
  {
    code: 'MATH.PROB.RV',
    name: '随机变量及其分布',
    chapter: 'MATH.PROB',
    description: '分布函数、密度函数、常见分布（正态、均匀、指数、二项），以及随机变量函数的分布。',
  },
  {
    code: 'MATH.PROB.NUM',
    name: '随机变量的数字特征',
    chapter: 'MATH.PROB',
    description: '期望、方差、协方差与相关系数，以及组合随机变量的数字特征运算。',
  },
];

export const points = [
  {
    code: 'MATH.PROB.BASIC.BAYES',
    name: '全概率与贝叶斯公式',
    section: 'MATH.PROB.BASIC',
    aliases: ['贝叶斯公式', '全概率公式', '后验概率', '完备事件组'],
    description: '已知「原因→结果」的概率，反推「结果→原因」的条件概率。\n先设完备事件组 $A_1,\\dots,A_n$，用全概率公式算分母 $P(B)$，再用贝叶斯公式算后验 $P(A_i|B)$。\n列式前先画树状图，比分清 $P(B|A_i)$ 与 $P(A_i|B)$ 更省事。',
  },
  {
    code: 'MATH.PROB.BASIC.INDP',
    name: '条件概率与独立性',
    section: 'MATH.PROB.BASIC',
    aliases: ['条件概率', '独立性', '相互独立', '独立重复试验'],
    description: '判断两事件是否独立，以及算「至少一次」型概率。\n独立 ⇔ $P(AB)=P(A)P(B)$，与互斥没有关系；独立重复试验用对立事件 $1-(1-p)^{n}$。\n条件概率的分母是条件事件本身，别和联合概率混。',
  },
  {
    code: 'MATH.PROB.RV.NORMAL',
    name: '正态分布的标准化',
    section: 'MATH.PROB.RV',
    aliases: ['正态分布', '标准化', '标准正态分布', '正态查表'],
    description: '把任意 $N(\\mu,\\sigma^{2})$ 化为标准正态再查表求概率。\n标准化分母是标准差 $\\sigma$，不是方差 $\\sigma^{2}$，这是最常见的错。\n$P(a<X<b)=\\Phi\\left(\\frac{b-\\mu}{\\sigma}\\right)-\\Phi\\left(\\frac{a-\\mu}{\\sigma}\\right)$，配合对称性 $\\Phi(-z)=1-\\Phi(z)$。',
  },
  {
    code: 'MATH.PROB.RV.FUNC',
    name: '随机变量函数的分布',
    section: 'MATH.PROB.RV',
    aliases: ['随机变量函数', '分布函数法', '求密度函数', '函数的分布'],
    description: '已知 $X$ 的分布，求 $Y=g(X)$ 的分布。\n通用方法是分布函数法：先写 $F_Y(y)=P(g(X)\\le y)$，把事件化成 $X$ 的区间，再对 $y$ 求导得密度。\n$g$ 单调可导时才可用反函数公式 $f_Y(y)=f_X(h(y))|h\'(y)|$，且必须写清 $y$ 的范围。',
  },
  {
    code: 'MATH.PROB.NUM.EXPECT',
    name: '期望与方差',
    section: 'MATH.PROB.NUM',
    aliases: ['数学期望', '期望', '方差', '随机变量数字特征'],
    description: '求随机变量的均值与波动程度。\n求 $E(g(X))$ 直接用 $\\sum g(x_i)p_i$ 或 $\\int g(x)f(x)dx$，不必先求 $g(X)$ 的分布。\n方差用 $D(X)=E(X^{2})-[E(X)]^{2}$，注意不是 $[E(X)]^{2}-E(X^{2})$。',
  },
  {
    code: 'MATH.PROB.NUM.COV',
    name: '协方差与相关系数',
    section: 'MATH.PROB.NUM',
    aliases: ['协方差', '相关系数', '线性相关程度', 'covariance'],
    description: '刻画两个随机变量的线性关联强度与方向。\n$\\mathrm{Cov}(X,Y)=E(XY)-E(X)E(Y)$，$\\rho=\\dfrac{\\mathrm{Cov}(X,Y)}{\\sqrt{D(X)D(Y)}}\\in[-1,1]$。\n$D(X\\pm Y)=D(X)+D(Y)\\pm 2\\mathrm{Cov}(X,Y)$，交叉项最容易漏。',
  },
];

export const questions = [
  // ── 15. 全概率与贝叶斯公式 ──────────────────────────────────
  {
    kp: 'MATH.PROB.BASIC.BAYES',
    difficulty: 4,
    stem: '某地区人群患病率为 $1\\%$。一种检测手段对患病者呈阳性的概率为 $99\\%$，对健康者呈阳性的概率为 $5\\%$。若某人的检测结果为阳性，求他实际患病的概率。',
    solution: '1. 设 $A$＝患病，$B$＝检测阳性。已知 $P(A)=0.01$，$P(\\bar A)=0.99$，$P(B|A)=0.99$，$P(B|\\bar A)=0.05$。\n2. 全概率公式求分母：$P(B)=0.01\\times 0.99+0.99\\times 0.05=0.0099+0.0495=0.0594$。\n3. 贝叶斯公式：$P(A|B)=\\dfrac{P(A)P(B|A)}{P(B)}=\\dfrac{0.0099}{0.0594}$。\n4. 化简：$\\dfrac{0.0099}{0.0594}=\\dfrac{1}{6}\\approx 0.1667$。',
    answer: '$P(A|B)=\\dfrac{1}{6}\\approx 16.67\\%$',
    method: '先写完备事件组（患病/健康），用全概率算「阳性」的总概率当分母，再用贝叶斯算后验；此题是「基础率谬误」的经典反例。',
    pitfalls: '直接把 $P(B|A)=0.99$ 当作 $P(A|B)$（本题真正的答案是 1/6，远小于 99%）；全概率漏掉健康者那一项；把 $1\\%$ 写成 $0.1$。',
    prov: BOOK_PROB('第一章 概率论的基本概念 §1.5 条件概率（贝叶斯公式）'),
  },
  {
    kp: 'MATH.PROB.BASIC.BAYES',
    difficulty: 3,
    stem: '某厂三台机床加工同一种零件，产量占比分别为 $45\\%$、$35\\%$、$20\\%$，废品率分别为 $4\\%$、$2\\%$、$5\\%$。（1）求全厂废品率；（2）已知抽到一件废品，求它来自第三台机床的概率。',
    solution: '1. 设 $A_i$＝零件来自第 $i$ 台机床，$B$＝零件是废品。$P(A_1)=0.45,P(A_2)=0.35,P(A_3)=0.20$，且 $\\sum P(A_i)=1$，构成完备事件组。\n2. 全概率：$P(B)=0.45\\times 0.04+0.35\\times 0.02+0.20\\times 0.05=0.018+0.007+0.010=0.035$。\n3. 贝叶斯：$P(A_3|B)=\\dfrac{P(A_3)P(B|A_3)}{P(B)}=\\dfrac{0.010}{0.035}=\\dfrac{2}{7}$。\n4. 数值：$\\dfrac{2}{7}\\approx 0.2857$。',
    answer: '（1）$P(B)=0.035$；（2）$P(A_3|B)=\\dfrac{2}{7}\\approx 28.57\\%$',
    method: '「全厂废品率」是全概率公式的标准问法；「废品来自哪里」是贝叶斯公式的标准问法，两问往往连体出现，分母共用。',
    pitfalls: '两问各算一遍分母（浪费且易算错）；$P(A_3|B)$ 写成 $P(B|A_3)=0.05$；占比不检查是否为 1，直接代入。',
    prov: BOOK_PROB('第一章 §1.5 条件概率（全概率公式与贝叶斯公式）'),
  },

  // ── 16. 条件概率与独立性 ────────────────────────────────────
  {
    kp: 'MATH.PROB.BASIC.INDP',
    difficulty: 1,
    stem: '已知 $P(A)=0.5,\\ P(B)=0.4,\\ P(AB)=0.2$。（1）求 $P(A\\cup B)$；（2）判断 $A$ 与 $B$ 是否相互独立。',
    solution: '1. 加法公式：$P(A\\cup B)=P(A)+P(B)-P(AB)=0.5+0.4-0.2=0.7$。\n2. 独立判据：算 $P(A)P(B)=0.5\\times 0.4=0.2$。\n3. 与 $P(AB)=0.2$ 比较，二者相等，故 $A$ 与 $B$ 相互独立。',
    answer: '（1）$P(A\\cup B)=0.7$；（2）$P(AB)=P(A)P(B)$，$A$ 与 $B$ 独立',
    method: '识别：给 $P(A),P(B),P(AB)$，要求「至少一个」或判独立。步骤：求并用加法公式 $P(A\\cup B)=P(A)+P(B)-P(AB)$；判独立只比较 $P(AB)$ 与 $P(A)P(B)$ 是否相等，不必求条件概率。边界：独立 ≠ 互斥（互斥时 $P(AB)=0$），独立也不必 $P(A)=P(B)$。',
    pitfalls: '把独立与互斥混为一谈（互斥时 $P(AB)=0$，本题 $P(AB)=0.2\\ne 0$，显然不互斥）；加法公式漏减 $P(AB)$。',
    prov: BOOK_PROB('第一章 §1.6 独立性'),
  },
  {
    kp: 'MATH.PROB.BASIC.INDP',
    difficulty: 2,
    stem: '某射手每次射击命中目标的概率为 $0.6$，各次射击相互独立。求他连续射击 $3$ 次至少命中 $1$ 次的概率。',
    solution: '1. 设 $A_i$＝第 $i$ 次命中，则 $A_1,A_2,A_3$ 相互独立，$P(\\bar A_i)=0.4$。\n2. 「至少命中一次」的对立事件是「三次全不中」，后者的概率为 $0.4^{3}=0.064$。\n3. 所求 $P=1-0.064=0.936$。',
    answer: '$0.936$',
    method: '「至少一次」一律走对立事件：$1-\\prod P(\\bar A_i)$；独立性是乘法能直接连乘的前提。',
    pitfalls: '直接算 $3\\times 0.6=1.8$（概率超过 1）；少算一次得 $3\\times 0.6\\times 0.4^{2}=0.288$（那是「恰有一次」）；把 $0.6^{3}$ 当成至少一次。',
    prov: BOOK_PROB('第一章 §1.6 独立性（伯努利试验）'),
  },

  // ── 17. 正态分布的标准化 ────────────────────────────────────
  {
    kp: 'MATH.PROB.RV.NORMAL',
    difficulty: 2,
    stem: '设 $X\\sim N(2,4)$，求 $P(0<X<4)$。已知 $\\Phi(1)=0.8413$。',
    solution: '1. 认清参数：$\\mu=2$，方差 $\\sigma^{2}=4$，故标准差 $\\sigma=2$。\n2. 标准化：$Z=\\dfrac{X-2}{2}\\sim N(0,1)$；$X=0$ 对应 $Z=-1$，$X=4$ 对应 $Z=1$。\n3. 故 $P(0<X<4)=P(-1<Z<1)=\\Phi(1)-\\Phi(-1)$。\n4. 用对称性 $\\Phi(-1)=1-\\Phi(1)$：$=2\\Phi(1)-1=2\\times 0.8413-1=0.6826$。',
    answer: '$P(0<X<4)=0.6826$',
    method: '标准化三步：确认 $\\sigma$（不是 $\\sigma^{2}$）→ 端点同减 $\\mu$ 再除 $\\sigma$ → 用 $\\Phi$ 与对称性求值。',
    pitfalls: '把方差 $4$ 当标准差代入得到 $Z=\\frac{X-2}{4}$；忘记 $\\Phi(-1)$ 要换成正的 $\\Phi(1)$；把区间写成 $P(X<4)-P(X<0)$ 后漏掉第二项。',
    prov: BOOK_PROB('第二章 随机变量及其分布 §2.4 连续型随机变量（正态分布）'),
  },
  {
    kp: 'MATH.PROB.RV.NORMAL',
    difficulty: 3,
    stem: '设 $X\\sim N(1,4)$，且已知 $P(X>3)=0.1587$。求 $P(-1<X<3)$。',
    solution: '1. 标准化：$Z=\\dfrac{X-1}{2}\\sim N(0,1)$，于是 $X>3\\Leftrightarrow Z>1$，得 $P(Z>1)=0.1587$。\n2. 由对称性，$P(Z<-1)=P(Z>1)=0.1587$。\n3. 所求 $P(-1<X<3)=P(-1<Z<1)=1-P(Z<-1)-P(Z>1)$。\n4. 代入：$=1-0.1587-0.1587=0.6826$。',
    answer: '$P(-1<X<3)=0.6826$',
    method: '已知单侧尾部概率时，先用对称性补齐另一侧，再用「1 减去两个尾部」得中间区间；本题两端点恰好是 $\\mu\\pm\\sigma$。',
    pitfalls: '只减一个尾部得 $0.8413$；忘记 $\\sigma=2$ 导致端点算成 $\\pm 4$；把 $P(X>3)$ 与 $P(X<3)$ 混淆。',
    prov: BOOK_PROB('第二章 §2.4 正态分布的性质（对称性）'),
  },

  // ── 18. 随机变量函数的分布 ──────────────────────────────────
  {
    kp: 'MATH.PROB.RV.FUNC',
    difficulty: 3,
    stem: '设 $X\\sim U(0,1)$，令 $Y=-2\\ln X$，求 $Y$ 的概率密度函数。',
    solution: '1. 先定范围：$X\\in(0,1)$ 时 $\\ln X<0$，故 $Y=-2\\ln X>0$。\n2. 求分布函数：当 $y>0$ 时，$F_Y(y)=P(-2\\ln X\\le y)=P\\left(\\ln X\\ge -\\dfrac{y}{2}\\right)=P\\left(X\\ge e^{-y/2}\\right)$。\n3. $X\\sim U(0,1)$ 的分布函数为 $F_X(x)=x\\ (0<x<1)$，故 $P\\left(X\\ge e^{-y/2}\\right)=1-e^{-y/2}$。\n4. 求导得密度：$f_Y(y)=\\dfrac{d}{dy}\\left(1-e^{-y/2}\\right)=\\dfrac{1}{2}e^{-y/2}\\ (y>0)$。\n5. 即 $Y$ 服从参数为 $\\dfrac{1}{2}$ 的指数分布。',
    answer: '$f_Y(y)=\\dfrac{1}{2}e^{-y/2}\\ (y>0)$，即 $Y\\sim E\\left(\\dfrac{1}{2}\\right)$',
    method: '分布函数法：写 $F_Y(y)=P(g(X)\\le y)$ → 解出 $X$ 的范围（注意 $g$ 单调递减要变号）→ 用 $F_X$ 表示 → 求导。',
    pitfalls: '漏写 $y>0$ 的范围；不等号方向没变（$\\ln X\\ge -y/2$ 易误写成 $\\le$）；求导时漏乘链式因子 $\\frac{1}{2}$；把参数写成 $2$（指数分布参数是 $\\frac{1}{2}$）。',
    prov: BOOK_PROB('第二章 §2.5 随机变量的函数及其分布'),
  },
  {
    kp: 'MATH.PROB.RV.FUNC',
    difficulty: 3,
    stem: '设 $X$ 的概率密度为 $f_X(x)=2x\\ (0<x<1)$，其余为 $0$。令 $Y=X^{2}$，求 $Y$ 的概率密度。',
    solution: '1. 定范围：$0<X<1\\Rightarrow 0<Y<1$。\n2. 求分布函数：当 $0<y<1$ 时，$F_Y(y)=P(X^{2}\\le y)=P\\left(X\\le\\sqrt{y}\\right)$（$X>0$ 故取正根）。\n3. 用 $f_X$ 积分：$F_Y(y)=\\displaystyle\\int_{0}^{\\sqrt{y}}2x\\,dx=\\left[x^{2}\\right]_{0}^{\\sqrt{y}}=y$。\n4. 求导：$f_Y(y)=1\\ (0<y<1)$，其余为 $0$。即 $Y\\sim U(0,1)$。',
    answer: '$f_Y(y)=1\\ (0<y<1)$，$Y\\sim U(0,1)$',
    method: '分布函数法（也可用公式法：$g$ 在 $(0,1)$ 上单调，$f_Y(y)=f_X(\\sqrt{y})\\cdot\\frac{1}{2\\sqrt{y}}=2\\sqrt{y}\\cdot\\frac{1}{2\\sqrt{y}}=1$）。',
    pitfalls: '漏写 $0<y<1$；用公式法但忘了 $|h\'(y)|$ 的绝对值；若 $X$ 可取负值（如 $X$ 在 $(-1,1)$），$P(X^2\\le y)$ 要拆成两段，直接取正根就错了。',
    prov: BOOK_PROB('第二章 §2.5 随机变量的函数及其分布'),
  },

  // ── 19. 期望与方差 ─────────────────────────────────────────
  {
    kp: 'MATH.PROB.NUM.EXPECT',
    difficulty: 2,
    stem: '设随机变量 $X$ 的分布列为 $P(X=-1)=0.2,\\ P(X=0)=0.5,\\ P(X=1)=0.3$。求 $E(X)$ 与 $D(X)$。',
    solution: '1. 期望：$E(X)=(-1)\\times 0.2+0\\times 0.5+1\\times 0.3=-0.2+0.3=0.1$。\n2. 算 $E(X^{2})$：$E(X^{2})=1\\times 0.2+0\\times 0.5+1\\times 0.3=0.5$。\n3. 方差：$D(X)=E(X^{2})-[E(X)]^{2}=0.5-0.01=0.49$。',
    answer: '$E(X)=0.1$，$D(X)=0.49$',
    method: '离散型：期望按分布列加权，方差用 $E(X^{2})-[E(X)]^{2}$；算完检查 $D(X)\\ge 0$ 且 $D(X)=\\sum(x_i-EX)^2p_i$ 一致。',
    pitfalls: '把 $E(X^2)$ 当成 $(E X)^2=0.01$；方差写成 $[E(X)]^{2}-E(X^{2})$ 得负值；漏掉 $x=0$ 的那一项（不影响结果，但 $E(X^2)$ 易算错成 0.2）。',
    prov: BOOK_PROB('第四章 随机变量的数字特征 §4.1 数学期望；§4.2 方差'),
  },
  {
    kp: 'MATH.PROB.NUM.EXPECT',
    difficulty: 3,
    stem: '设连续型随机变量 $X$ 的概率密度为 $f(x)=2x\\ (0<x<1)$，其余为 $0$。求 $E(X)$ 与 $D(X)$。',
    solution: '1. 期望：$E(X)=\\displaystyle\\int_{0}^{1}x\\cdot 2x\\,dx=2\\int_{0}^{1}x^{2}dx=\\dfrac{2}{3}$。\n2. 二阶矩：$E(X^{2})=\\displaystyle\\int_{0}^{1}x^{2}\\cdot 2x\\,dx=2\\int_{0}^{1}x^{3}dx=\\dfrac{1}{2}$。\n3. 方差：$D(X)=E(X^{2})-[E(X)]^{2}=\\dfrac{1}{2}-\\dfrac{4}{9}=\\dfrac{1}{18}$。',
    answer: '$E(X)=\\dfrac{2}{3}$，$D(X)=\\dfrac{1}{18}$',
    method: '连续型把求和换成积分，且只在密度的支撑集上积（区间外密度为 0）；二阶矩用 $\\int x^2 f(x)dx$。',
    pitfalls: '积分区间写成 $(-\\infty,+\\infty)$ 却不考虑密度为 0；把 $E(X^2)$ 写成 $\\int 2x\\,dx$（漏掉 $x^2$ 因子）；方差通分算错。',
    prov: BOOK_PROB('第四章 §4.1 数学期望（连续型）；§4.2 方差'),
  },

  // ── 20. 协方差与相关系数 ───────────────────────────────────
  {
    kp: 'MATH.PROB.NUM.COV',
    difficulty: 3,
    stem: '已知 $D(X)=4,\\ D(Y)=9$，$X$ 与 $Y$ 的相关系数 $\\rho_{XY}=0.5$。求 $\\mathrm{Cov}(X,Y)$、$D(X+Y)$ 与 $D(X-Y)$。',
    solution: '1. 标准差：$\\sigma_X=2,\\ \\sigma_Y=3$。\n2. 由 $\\rho=\\dfrac{\\mathrm{Cov}}{\\sigma_X\\sigma_Y}$ 得 $\\mathrm{Cov}(X,Y)=0.5\\times 2\\times 3=3$。\n3. 和的方差：$D(X+Y)=D(X)+D(Y)+2\\mathrm{Cov}(X,Y)=4+9+6=19$。\n4. 差的方差：$D(X-Y)=D(X)+D(Y)-2\\mathrm{Cov}(X,Y)=4+9-6=7$。',
    answer: '$\\mathrm{Cov}(X,Y)=3$，$D(X+Y)=19$，$D(X-Y)=7$',
    method: '相关系数→协方差靠 $\\mathrm{Cov}=\\rho\\sigma_X\\sigma_Y$（注意用标准差）；和的方差公式里交叉项是 $+2\\mathrm{Cov}$，差是 $-2\\mathrm{Cov}$。',
    pitfalls: '把 $D(X)=4$ 当标准差代入得 $\\mathrm{Cov}=0.5\\times4\\times9=18$；$D(X-Y)$ 忘记交叉项变号写成 $4+9+6=19$；认为 $D(X-Y)=D(X)-D(Y)=5$。',
    prov: BOOK_PROB('第四章 §4.3 协方差及相关系数'),
  },
  {
    kp: 'MATH.PROB.NUM.COV',
    difficulty: 4,
    stem: '设 $X\\sim U(0,1)$，令 $Y=X^{2}$。求 $\\mathrm{Cov}(X,Y)$ 与 $X,Y$ 的相关系数 $\\rho_{XY}$。',
    solution: '1. 需要的矩：$E(X)=\\dfrac{1}{2}$，$E(X^{2})=\\dfrac{1}{3}$，$E(X^{3})=\\dfrac{1}{4}$，$E(X^{4})=\\dfrac{1}{5}$。\n2. 协方差：$\\mathrm{Cov}(X,Y)=E(XY)-E(X)E(Y)=E(X^{3})-E(X)E(X^{2})=\\dfrac{1}{4}-\\dfrac{1}{2}\\cdot\\dfrac{1}{3}=\\dfrac{1}{12}$。\n3. 方差：$D(X)=E(X^{2})-[E(X)]^{2}=\\dfrac{1}{3}-\\dfrac{1}{4}=\\dfrac{1}{12}$；$D(Y)=D(X^{2})=E(X^{4})-[E(X^{2})]^{2}=\\dfrac{1}{5}-\\dfrac{1}{9}=\\dfrac{4}{45}$。\n4. 相关系数：$\\rho=\\dfrac{1/12}{\\sqrt{\\frac{1}{12}\\cdot\\frac{4}{45}}}=\\dfrac{1/12}{\\sqrt{\\frac{1}{135}}}=\\dfrac{\\sqrt{15}}{4}\\approx 0.968$。',
    answer: '$\\mathrm{Cov}(X,Y)=\\dfrac{1}{12}$，$\\rho_{XY}=\\dfrac{\\sqrt{15}}{4}\\approx 0.968$',
    method: '先算 $E(X)$ 到 $E(X^{4})$ 的四个矩，再把 $D(Y)$ 当「$X^2$ 的方差」处理；相关系数接近 1 符合 $Y=X^2$ 在 $(0,1)$ 上近似线性递增的直觉。',
    pitfalls: '把 $E(Y)$ 当成 $[E(X)]^{2}$（应为 $E(X^{2})=\\frac{1}{3}$）；$D(Y)$ 用 $D(X)$ 的公式套（$Y=X^2$ 的方差要算 $E(X^4)$）；$\\rho>1$ 说明某步算错，必须回查。',
    prov: BOOK_PROB('第四章 §4.3 协方差及相关系数（计算）'),
  },
];
