// B1 批次·高等数学（MATH.CALC）知识点与标杆题草稿
// 口径：docs/public-library-spec.md v1.0 §2–§5；题解均为按公开教材标准解法重写，
// verifiedBy = "assumed"（A47 / agent-todos-009 §4.3 / 冻结口径 35）：出处可核但未经所有者签字。

const BOOK_CALC = (chapterSection) => ({
  source: '同济大学数学系《高等数学》第七版 上册（高等教育出版社）' + chapterSection,
  url: null,
  page: null,
  year: 2014,
  verifiedBy: 'assumed',
});

export const sections = [
  {
    code: 'MATH.CALC.LIMIT',
    name: '极限与连续',
    chapter: 'MATH.CALC',
    description: '函数极限的计算与连续性的判定：等价无穷小、洛必达、幂指型极限、间断点。这一节决定后面所有章节的运算基础。',
  },
  {
    code: 'MATH.CALC.DIFF',
    name: '导数与微分',
    chapter: 'MATH.CALC',
    description: '复合与隐函数求导、中值定理、单调性与极值。导数一章既是计算题主战场，也是证明题（中值定理）的入口。',
  },
  {
    code: 'MATH.CALC.INT',
    name: '一元积分及其应用',
    chapter: 'MATH.CALC',
    description: '不定积分的换元与分部、定积分与变上限积分、面积与旋转体体积。把「求原函数」和「用积分求几何量」分开练。',
  },
];

export const points = [
  {
    code: 'MATH.CALC.LIMIT.EQUIV',
    name: '等价无穷小替换',
    section: 'MATH.CALC.LIMIT',
    aliases: ['等价无穷小', '等价替换', '无穷小比较', 'equivalent infinitesimal'],
    description: '解决 0/0 型极限算得慢的问题。把趋零因子换成等价的简单无穷小（$\\sin x\\sim x$、$\\ln(1+x)\\sim x$、$1-\\cos x\\sim \\frac{x^{2}}{2}$），一步降阶。\n只对乘除因子整体替换；遇到加减项要先化成乘积再替换，否则会算出错误结果。',
  },
  {
    code: 'MATH.CALC.LIMIT.LHOSPITAL',
    name: '洛必达法则',
    section: 'MATH.CALC.LIMIT',
    aliases: ['洛必达', '洛必达法则', '未定式', "L'Hopital"],
    description: '0/0、∞/∞ 型极限的标准手段：分子分母分别求导再取极限。\n用前先确认型别；能等价化简就先化简，避免越洛越复杂。求导次数多时改用泰勒展开更快。',
  },
  {
    code: 'MATH.CALC.LIMIT.ONEX',
    name: '幂指型极限 1^∞',
    section: 'MATH.CALC.LIMIT',
    aliases: ['1的无穷次方', '幂指函数极限', '取对数求极限', '重要极限'],
    description: '专治 $1^{\\infty}$ 型幂指函数极限，如 $\\left(1+\\frac{2}{x}\\right)^{x}$。\n统一套路：取对数把指数变成乘积，或用 $u^{v}=e^{v\\ln u}$。\n识别口诀：底趋于 1、指数趋于无穷才是 $1^{\\infty}$，别和 $0^{0}$、$\\infty^{0}$ 混。',
  },
  {
    code: 'MATH.CALC.DIFF.CHAIN',
    name: '复合与隐函数求导',
    section: 'MATH.CALC.DIFF',
    aliases: ['复合函数求导', '链式法则', '隐函数求导', 'chain rule'],
    description: '解决「函数套函数」和「y 藏在方程里」的求导问题。\n复合函数由外向内逐层乘内层导数；隐函数对方程两边同时对 $x$ 求导，再解出 $y\'$。\n求某点导数值时，先用原方程算出该点的 $y$，不要直接代入导数式。',
  },
  {
    code: 'MATH.CALC.DIFF.MEAN',
    name: '中值定理与极值判定',
    section: 'MATH.CALC.DIFF',
    aliases: ['中值定理', '拉格朗日中值定理', '极值判定', '罗尔定理'],
    description: '罗尔、拉格朗日、柯西中值定理把「函数差」换成「某点导数」，是证不等式和存在性的主力。\n极值判定看导数变号（或二阶导符号）；闭区间最值必须和端点值比较。',
  },
  {
    code: 'MATH.CALC.INT.SUBN',
    name: '换元积分法',
    section: 'MATH.CALC.INT',
    aliases: ['换元积分', '凑微分', '变量代换', 'substitution'],
    description: '解决被积函数是复合形式的积分：把内层整体设成 $u$，凑出 $du$。\n定积分换元要同步改上下限，换完不必回代。\n常见凑法：$x\\,dx=\\frac{1}{2}d(x^{2})$、$\\frac{dx}{x}=d(\\ln x)$。',
  },
  {
    code: 'MATH.CALC.INT.PARTS',
    name: '分部积分法',
    section: 'MATH.CALC.INT',
    aliases: ['分部积分', '反对幂指三', 'integration by parts'],
    description: '处理两类函数相乘的积分，如 $x e^{x}$、$x\\ln x$。\n口诀「反对幂指三」决定谁当 $u$（求导变简单），另一个当 $dv$。\n必要时连续分部两次，或用循环法处理 $\\int e^{x}\\sin x\\,dx$ 这类。',
  },
  {
    code: 'MATH.CALC.INT.DEFBY',
    name: '变上限积分求导',
    section: 'MATH.CALC.INT',
    aliases: ['变上限积分', '积分上限函数', '变限积分求导', '牛顿莱布尼茨'],
    description: '解决积分里带上限变量的求导，如 $\\frac{d}{dx}\\int_{0}^{x^{2}}\\sin t\\,dt$。\n公式：把被积函数的 $t$ 换成上限，再乘上限的导数。\n上下限都含 $x$ 时拆成两段相减；被积函数里含 $x$ 要先换元把它挪出去。',
  },
  {
    code: 'MATH.CALC.INT.AREA',
    name: '定积分求面积与体积',
    section: 'MATH.CALC.INT',
    aliases: ['定积分求面积', '旋转体体积', '面积计算', '曲线围成面积'],
    description: '把图形面积、旋转体体积化成定积分。\n面积＝上减下对 $x$ 积分（或右减左对 $y$ 积分），积分区间由交点确定。\n旋转体：绕 $x$ 轴 $V=\\pi\\int y^{2}dx$；绕 $y$ 轴用柱壳 $2\\pi\\int xy\\,dx$ 或圆盘 $\\pi\\int x^{2}dy$。',
  },
];

export const questions = [
  // ── 1. 等价无穷小替换 ─────────────────────────────────────────
  {
    kp: 'MATH.CALC.LIMIT.EQUIV',
    difficulty: 2,
    stem: '求极限 $\\lim_{x\\to 0}\\dfrac{\\tan x-\\sin x}{x^{3}}$。',
    solution: '1. 差式先因式分解，化成乘积：$\\tan x-\\sin x=\\tan x\\,(1-\\cos x)$。\n2. 对每个乘积因子用等价无穷小：$x\\to 0$ 时 $\\tan x\\sim x$，$1-\\cos x\\sim \\dfrac{x^{2}}{2}$。\n3. 相乘得 $\\tan x-\\sin x\\sim \\dfrac{x^{3}}{2}$。\n4. 代回原式：$\\lim_{x\\to 0}\\dfrac{x^{3}/2}{x^{3}}=\\dfrac{1}{2}$。',
    answer: '$\\dfrac{1}{2}$',
    method: '两极小的差先提公因式化成乘积，再对乘积因子逐个做等价替换；等价替换只对乘除因子成立。',
    pitfalls: '直接写 $\\tan x-\\sin x\\sim x-x=0$ 是错的——加减项不能单独等价替换；$1-\\cos x$ 常被误记成 $\\sim x^{2}$。',
    prov: BOOK_CALC('第一章 §1.7 无穷小的比较'),
  },
  {
    kp: 'MATH.CALC.LIMIT.EQUIV',
    difficulty: 2,
    stem: '求极限 $\\lim_{x\\to 0}\\dfrac{\\ln(1+x^{2})}{1-\\cos x}$。',
    solution: '1. 判断型别：$x\\to 0$ 时分子、分母都趋于 $0$，是 $0/0$ 型。\n2. 分子：$\\ln(1+u)\\sim u$，取 $u=x^{2}$ 得 $\\ln(1+x^{2})\\sim x^{2}$。\n3. 分母：$1-\\cos x\\sim \\dfrac{x^{2}}{2}$。\n4. 代入：$\\lim_{x\\to 0}\\dfrac{x^{2}}{x^{2}/2}=2$。',
    answer: '$2$',
    method: '识别：分子分母都趋 0，且每个因子能对上标准等价（$\\ln(1+u)\\sim u$、$1-\\cos u\\sim \\dfrac{u^{2}}{2}$、$\\sin u\\sim u$）。步骤：先看型别，再把每个因子整体换成等价无穷小，系数（如 $\\dfrac{1}{2}$）跟着保留，最后约分。边界：只对乘除因子整体替换；遇到加减先提公因式化成乘积，否则差项会被算错。',
    pitfalls: '把 $\\ln(1+x^{2})$ 误写成 $\\sim 1+x^{2}$（应趋于 0 而不是 1）；分母漏掉系数 $\\frac{1}{2}$ 得到答案 1。',
    prov: BOOK_CALC('第一章 §1.7 无穷小的比较'),
  },

  // ── 2. 洛必达法则 ─────────────────────────────────────────────
  {
    kp: 'MATH.CALC.LIMIT.LHOSPITAL',
    difficulty: 3,
    stem: '求极限 $\\lim_{x\\to 0}\\dfrac{e^{x}-1-x}{x^{2}}$。',
    solution: '1. 型别：分子 $\\to 0$、分母 $\\to 0$，为 $0/0$ 型，可用洛必达。\n2. 第一次：分子求导 $e^{x}-1$，分母求导 $2x$，得 $\\lim_{x\\to 0}\\dfrac{e^{x}-1}{2x}$，仍是 $0/0$。\n3. 第二次：得 $\\lim_{x\\to 0}\\dfrac{e^{x}}{2}=\\dfrac{1}{2}$。\n4. 用泰勒展开校验：$e^{x}=1+x+\\dfrac{x^{2}}{2}+o(x^{2})$，故极限为 $\\dfrac{1}{2}$。',
    answer: '$\\dfrac{1}{2}$',
    method: '识别：先确认是 $0/0$ 或 $\\infty/\\infty$ 型，否则不能洛。步骤：分子分母分别求导，再代点；一次没成型就再洛一次，每次都要重新验型。边界：若洛后反而变复杂（或需洛三次以上），改用泰勒展开交叉验证，通常更快也更稳。',
    pitfalls: '只洛一次就代入 $x=0$（此时还是 $0/0$，代入无意义）；把 $e^{x}-1$ 的导数错写成 $e^{x}-1$。',
    prov: BOOK_CALC('第三章 §3.2 洛必达法则'),
  },
  {
    kp: 'MATH.CALC.LIMIT.LHOSPITAL',
    difficulty: 3,
    stem: '求极限 $\\lim_{x\\to 0}\\dfrac{x-\\sin x}{x^{3}}$。',
    solution: '1. 型别：$0/0$。注意 $\\sin x$ 是加减项，不能直接把 $\\sin x$ 换成 $x$ 了事。\n2. 第一次洛必达：$\\lim_{x\\to 0}\\dfrac{1-\\cos x}{3x^{2}}$，仍 $0/0$。\n3. 第二次：$\\lim_{x\\to 0}\\dfrac{\\sin x}{6x}$，仍 $0/0$。\n4. 第三次：$\\lim_{x\\to 0}\\dfrac{\\cos x}{6}=\\dfrac{1}{6}$。\n5. 或用麦克劳林展开：$\\sin x=x-\\dfrac{x^{3}}{6}+o(x^{3})$，一步得到 $\\dfrac{1}{6}$。',
    answer: '$\\dfrac{1}{6}$',
    method: '$x-\\sin x$ 型要洛三次，改用泰勒展开只算到 $x^{3}$ 项即可，考场上更快也更稳。',
    pitfalls: '把 $\\sin x$ 直接换成 $x$ 得到 0；第二次求导时 $\\cos x$ 的符号写错；分母忘记每次都对 $x^{3}$ 求导得到 $6x$、$6$。',
    prov: BOOK_CALC('第三章 §3.2 洛必达法则'),
  },

  // ── 3. 幂指型极限 1^∞ ────────────────────────────────────────
  {
    kp: 'MATH.CALC.LIMIT.ONEX',
    difficulty: 2,
    stem: '求极限 $\\lim_{x\\to\\infty}\\left(1+\\dfrac{2}{x}\\right)^{x}$。',
    solution: '1. 识别型别：底 $\\to 1$、指数 $\\to \\infty$，是 $1^{\\infty}$ 型。\n2. 写成重要极限的结构：$\\left(1+\\dfrac{2}{x}\\right)^{x}=\\left[\\left(1+\\dfrac{2}{x}\\right)^{x/2}\\right]^{2}$。\n3. 令 $t=\\dfrac{x}{2}$，中括号内为 $\\left(1+\\dfrac{1}{t}\\right)^{t}\\to e$。\n4. 故原式 $=e^{2}$。',
    answer: '$e^{2}$',
    method: '凑成 $\\left(1+\\frac{1}{t}\\right)^{t}$ 的结构，指数的倍数关系要一起凑；也可直接用 $\\lim u^{v}=e^{\\lim v(u-1)}$。',
    pitfalls: '把指数 $x$ 与底里的 $\\frac{2}{x}$ 配错，得到 $e$；忘记外层还有平方。',
    prov: BOOK_CALC('第一章 §1.6 两个重要极限'),
  },
  {
    kp: 'MATH.CALC.LIMIT.ONEX',
    difficulty: 4,
    stem: '求极限 $\\lim_{x\\to 0}\\left(\\dfrac{\\sin x}{x}\\right)^{\\frac{1}{x^{2}}}$。',
    solution: '1. 型别：底 $\\to 1$、指数 $\\to \\infty$，是 $1^{\\infty}$ 型。设 $L$ 为所求极限。\n2. 取对数：$\\ln L=\\lim_{x\\to 0}\\dfrac{1}{x^{2}}\\ln\\dfrac{\\sin x}{x}=\\lim_{x\\to 0}\\dfrac{\\ln\\left(1+\\left(\\frac{\\sin x}{x}-1\\right)\\right)}{x^{2}}$。\n3. 用 $\\ln(1+u)\\sim u\\ (u\\to 0)$，得 $\\ln L=\\lim_{x\\to 0}\\dfrac{\\frac{\\sin x}{x}-1}{x^{2}}=\\lim_{x\\to 0}\\dfrac{\\sin x-x}{x^{3}}$。\n4. 由 $\\sin x=x-\\dfrac{x^{3}}{6}+o(x^{3})$，得 $\\ln L=-\\dfrac{1}{6}$。\n5. 故 $L=e^{-1/6}$。',
    answer: '$e^{-1/6}$',
    method: '幂指型一律「取对数 → 把指数化成乘积极限 → 用 $\\ln(1+u)\\sim u$ 或泰勒」；$\\ln\\frac{\\sin x}{x}$ 要先凑成 $\\ln(1+u)$ 的形式。',
    pitfalls: '直接对 $\\frac{\\sin x}{x}$ 用 $\\sin x\\sim x$ 得到 $1^{\\infty}=1$；把 $\\ln L$ 算成 $\\frac{1}{6}$ 忘记负号；漏写 ln 与 e 的往返。',
    prov: BOOK_CALC('第一章 §1.6 两个重要极限（综合泰勒展开）'),
  },

  // ── 4. 复合与隐函数求导 ──────────────────────────────────────
  {
    kp: 'MATH.CALC.DIFF.CHAIN',
    difficulty: 2,
    stem: '设 $y=\\ln\\left(x+\\sqrt{x^{2}+1}\\right)$，求 $y\'$。',
    solution: '1. 外层为对数：$y\'=\\dfrac{1}{x+\\sqrt{x^{2}+1}}\\cdot\\left(x+\\sqrt{x^{2}+1}\\right)\'$。\n2. 内层：$\\left(x+\\sqrt{x^{2}+1}\\right)\'=1+\\dfrac{x}{\\sqrt{x^{2}+1}}=\\dfrac{\\sqrt{x^{2}+1}+x}{\\sqrt{x^{2}+1}}$。\n3. 约去公因子 $x+\\sqrt{x^{2}+1}$，得 $y\'=\\dfrac{1}{\\sqrt{x^{2}+1}}$。',
    answer: '$y\'=\\dfrac{1}{\\sqrt{x^{2}+1}}$',
    method: '反双曲正弦型求导：外层导数与内层导数约分后结果异常简洁，算完应检查是否能约掉 $x+\\sqrt{x^{2}+1}$。',
    pitfalls: '$\\left(\\sqrt{x^{2}+1}\\right)\'$ 漏掉内层的 $2x$ 被 $2\\sqrt{\\cdot}$ 约掉后剩下的 $\\frac{x}{\\sqrt{x^{2}+1}}$；忘记外层 $\\frac{1}{\\cdot}$。',
    prov: BOOK_CALC('第二章 §2.3 复合函数的求导法则'),
  },
  {
    kp: 'MATH.CALC.DIFF.CHAIN',
    difficulty: 3,
    stem: '由方程 $e^{y}+xy=e$ 确定 $y=y(x)$，求 $y\'(0)$。',
    solution: '1. 先定该点：令 $x=0$，得 $e^{y}=e$，故 $y(0)=1$。\n2. 方程两边对 $x$ 求导，注意 $y$ 是 $x$ 的函数：$e^{y}y\'+y+xy\'=0$。\n3. 整理出 $y\'$：$y\'\\left(e^{y}+x\\right)=-y$，即 $y\'=-\\dfrac{y}{e^{y}+x}$。\n4. 代入 $(x,y)=(0,1)$：$y\'(0)=-\\dfrac{1}{e+0}=-\\dfrac{1}{e}$。',
    answer: '$y\'(0)=-\\dfrac{1}{e}$',
    method: '隐函数求导三步：先由原方程求出该点的 $y$；两边对 $x$ 求导（含 $y$ 的项补 $y\'$）；先整理成 $y\'=$ 再代点。',
    pitfalls: '把 $e^{y}$ 的导数写成 $e^{y}$ 漏掉 $y\'$；把 $xy$ 的导数写成 $y$ 漏掉 $x y\'$；先代点再求导（顺序反了会算错）。',
    prov: BOOK_CALC('第二章 §2.4 隐函数的求导法则'),
  },

  // ── 5. 中值定理与极值判定 ────────────────────────────────────
  {
    kp: 'MATH.CALC.DIFF.MEAN',
    difficulty: 3,
    stem: '求 $f(x)=x^{3}-3x$ 在 $[-2,2]$ 上的最大值与最小值，并指明取到最值的点。',
    solution: '1. 求导：$f\'(x)=3x^{2}-3=3(x-1)(x+1)$，驻点为 $x=\\pm 1$，均在区间内。\n2. 算驻点值：$f(-1)=2$，$f(1)=-2$。\n3. 算端点值：$f(-2)=-2$，$f(2)=2$。\n4. 比较四个值：最大值为 $2$（在 $x=-1$ 与 $x=2$ 取到），最小值为 $-2$（在 $x=-2$ 与 $x=1$ 取到）。',
    answer: '最大值 $2$（$x=-1$ 或 $x=2$）；最小值 $-2$（$x=-2$ 或 $x=1$）',
    method: '闭区间最值三步：求驻点 → 算驻点值 → 与端点值比较；最值可能在端点取到，必须比较。',
    pitfalls: '只比较驻点值得到「最大 2、最小 -2」看似正确但漏掉端点才是巧合；开区间题不能代入端点；把「驻点」直接当「极值点」。',
    prov: BOOK_CALC('第三章 §3.5 函数的极值与最大值最小值'),
  },
  {
    kp: 'MATH.CALC.DIFF.MEAN',
    difficulty: 4,
    stem: '证明：当 $0<a<b$ 时，$\\dfrac{b-a}{b}<\\ln\\dfrac{b}{a}<\\dfrac{b-a}{a}$。',
    solution: '1. 取 $f(t)=\\ln t$，在 $[a,b]$ 上连续、在 $(a,b)$ 内可导，满足拉格朗日中值定理条件。\n2. 存在 $\\xi\\in(a,b)$，使 $\\ln b-\\ln a=\\dfrac{b-a}{\\xi}$。\n3. 由 $a<\\xi<b$ 得 $\\dfrac{1}{b}<\\dfrac{1}{\\xi}<\\dfrac{1}{a}$。\n4. 三边同乘正数 $b-a$，即得 $\\dfrac{b-a}{b}<\\ln\\dfrac{b}{a}<\\dfrac{b-a}{a}$。',
    answer: '由 $\\ln\\dfrac{b}{a}=\\dfrac{b-a}{\\xi}$ 与 $\\dfrac{1}{b}<\\dfrac{1}{\\xi}<\\dfrac{1}{a}$ 乘 $b-a$ 得证。',
    method: '证不等式的不等式夹逼套路：把两边写成「函数差」，用中值定理换成 $(b-a)f\'(\\xi)$，再用 $\\xi$ 的范围夹逼；关键是选定辅助函数与区间。',
    pitfalls: '辅助函数与区间选错（如用 $[1,b]$ 代替 $[a,b]$，结论不成立）；忘了 $b-a>0$，两边同除时不等号方向不变；把 $\\xi$ 的开区间 $(a,b)$ 当成可代端点的闭区间。',
    prov: BOOK_CALC('第三章 §3.1 微分中值定理'),
  },

  // ── 6. 换元积分法 ─────────────────────────────────────────────
  {
    kp: 'MATH.CALC.INT.SUBN',
    difficulty: 1,
    stem: '求不定积分 $\\displaystyle\\int\\dfrac{x}{1+x^{2}}\\,dx$。',
    solution: '1. 凑微分：$x\\,dx=\\dfrac{1}{2}d(x^{2})$，故 $\\dfrac{x}{1+x^{2}}dx=\\dfrac{1}{2}\\cdot\\dfrac{d(1+x^{2})}{1+x^{2}}$。\n2. 令 $u=1+x^{2}$，积分化为 $\\dfrac{1}{2}\\displaystyle\\int\\dfrac{du}{u}$。\n3. 得 $\\dfrac{1}{2}\\ln|u|+C$，回代 $u=1+x^{2}>0$，即 $\\dfrac{1}{2}\\ln(1+x^{2})+C$。',
    answer: '$\\dfrac{1}{2}\\ln(1+x^{2})+C$',
    method: '分母是 $1+x^{2}$、分子有 $x$ 时，直接凑 $d(1+x^{2})$；不定积分最后一定要回代并加 $C$。',
    pitfalls: '漏掉系数 $\\frac{1}{2}$；写成 $\\ln|1+x^{2}|$ 虽不错但可去掉绝对值（恒正）；忘记加任意常数 $C$。',
    prov: BOOK_CALC('第四章 §4.2 换元积分法'),
  },
  {
    kp: 'MATH.CALC.INT.SUBN',
    difficulty: 3,
    stem: '求定积分 $\\displaystyle\\int_{0}^{\\pi/2}\\sin^{3}x\\,dx$。',
    solution: '1. 拆成奇次幂：$\\sin^{3}x=\\sin x\\,(1-\\cos^{2}x)$。\n2. 令 $u=\\cos x$，则 $du=-\\sin x\\,dx$；上下限由 $x=0\\to u=1$、$x=\\frac{\\pi}{2}\\to u=0$。\n3. 代入：$\\displaystyle\\int_{1}^{0}-(1-u^{2})\\,du=\\int_{0}^{1}(1-u^{2})\\,du$。\n4. 计算：$\\left[u-\\dfrac{u^{3}}{3}\\right]_{0}^{1}=1-\\dfrac{1}{3}=\\dfrac{2}{3}$。',
    answer: '$\\dfrac{2}{3}$',
    method: '正弦奇次幂：留一个 $\\sin x$ 与 $dx$ 凑 $d(\\cos x)$，其余用 $\\sin^{2}=1-\\cos^{2}$ 换成余弦；定积分换元必须同步改上下限。',
    pitfalls: '换元后仍用 $x$ 的上下限（$0$ 到 $\\frac{\\pi}{2}$）代入；忘记负号导致结果变号；结果写成 $\\frac{2}{3}$ 但没检查上下限翻转。',
    prov: BOOK_CALC('第四章 §4.2 换元积分法；第五章 §5.2 定积分的换元法'),
  },

  // ── 7. 分部积分法 ────────────────────────────────────────────
  {
    kp: 'MATH.CALC.INT.PARTS',
    difficulty: 2,
    stem: '求不定积分 $\\displaystyle\\int x e^{x}\\,dx$。',
    solution: '1. 按「反对幂指三」，$x$ 是幂函数排在指数前，取 $u=x$、$dv=e^{x}dx$。\n2. 则 $du=dx$、$v=e^{x}$，代入 $\\int u\\,dv=uv-\\int v\\,du$。\n3. 得 $x e^{x}-\\displaystyle\\int e^{x}dx=x e^{x}-e^{x}+C$。\n4. 整理：$e^{x}(x-1)+C$。',
    answer: '$e^{x}(x-1)+C$',
    method: '多项式乘指数/正弦：多项式当 $u$（求导降次），指数/三角当 $dv$；一次分部即可。',
    pitfalls: '把 $e^{x}$ 当 $u$、$x$ 当 $dv$（越积越复杂）；符号写成 $uv+\\int v\\,du$；漏加 $C$。',
    prov: BOOK_CALC('第四章 §4.3 分部积分法'),
  },
  {
    kp: 'MATH.CALC.INT.PARTS',
    difficulty: 4,
    stem: '求定积分 $\\displaystyle\\int_{0}^{1}x\\ln x\\,dx$。',
    solution: '1. 这是瑕积分（$x\\to 0^{+}$ 时 $\\ln x\\to-\\infty$），先按 $\\lim_{t\\to 0^{+}}\\int_{t}^{1}$ 理解。\n2. 分部：取 $u=\\ln x$、$dv=x\\,dx$，则 $du=\\dfrac{dx}{x}$、$v=\\dfrac{x^{2}}{2}$。\n3. 原函数：$\\dfrac{x^{2}}{2}\\ln x-\\displaystyle\\int\\dfrac{x^{2}}{2}\\cdot\\dfrac{1}{x}dx=\\dfrac{x^{2}}{2}\\ln x-\\dfrac{x^{2}}{4}$。\n4. 下限处理：$x\\to 0^{+}$ 时 $x^{2}\\ln x\\to 0$、$\\dfrac{x^{2}}{4}\\to 0$，故下限贡献为 $0$。\n5. 上限：$x=1$ 代入得 $0-\\dfrac{1}{4}=-\\dfrac{1}{4}$。',
    answer: '$-\\dfrac{1}{4}$',
    method: '对数函数只能当 $u$；含对数的定积分在端点可能是瑕点，要用极限处理下限，不能直接代 $x=0$。',
    pitfalls: '把 $\\ln x$ 当 $dv$（无法积出初等函数）；直接代 $x=0$ 得出「无意义」；漏掉下限极限导致误判发散；符号漏负号。',
    prov: BOOK_CALC('第四章 §4.3 分部积分法；第五章 §5.4 反常积分'),
  },

  // ── 8. 变上限积分求导 ────────────────────────────────────────
  {
    kp: 'MATH.CALC.INT.DEFBY',
    difficulty: 2,
    stem: '设 $F(x)=\\displaystyle\\int_{0}^{x^{2}}\\sin t\\,dt$，求 $F\'(x)$。',
    solution: '1. 套变上限积分求导公式：$\\dfrac{d}{dx}\\displaystyle\\int_{a}^{u(x)}f(t)dt=f(u(x))\\,u\'(x)$。\n2. 这里 $u(x)=x^{2}$、$f(t)=\\sin t$，故 $F\'(x)=\\sin(x^{2})\\cdot(x^{2})\'$。\n3. 得 $F\'(x)=2x\\sin(x^{2})$。',
    answer: '$F\'(x)=2x\\sin(x^{2})$',
    method: '识别：积分限里含有 $x$（上限或下限是 $x$ 的函数）。步骤：先把上限代入被积函数，再乘上限的导数；下限是常数时贡献为零；下限含 $x$ 时同样代入但带负号，并乘其导数。边界：上下限都含 $x$ 时拆成两段分别求导；不要先求原函数再求导，慢且易错。',
    pitfalls: '漏乘 $2x$（只写 $\\sin(x^{2})$）；把上限 $x^{2}$ 代进 $t$ 的位置时写成 $\\sin x$；对 $F$ 先积分再求导（白算一遍）。',
    prov: BOOK_CALC('第五章 §5.3 微积分基本公式'),
  },
  {
    kp: 'MATH.CALC.INT.DEFBY',
    difficulty: 3,
    stem: '设 $F(x)=\\displaystyle\\int_{x}^{x^{2}}e^{t^{2}}\\,dt$，求 $F\'(x)$。',
    solution: '1. 上下限都含 $x$，先拆成两段：$F(x)=\\displaystyle\\int_{0}^{x^{2}}e^{t^{2}}dt-\\int_{0}^{x}e^{t^{2}}dt$。\n2. 对第一段求导：$e^{x^{4}}\\cdot 2x$。\n3. 对第二段求导：$e^{x^{2}}\\cdot 1$。\n4. 相减得 $F\'(x)=2x e^{x^{4}}-e^{x^{2}}$。',
    answer: '$F\'(x)=2x e^{x^{4}}-e^{x^{2}}$',
    method: '上下限都含 $x$：拆成「上限积分 − 下限积分」，分别对上限/下限求导（下限要变号），再合并。',
    pitfalls: '直接写 $e^{x^{4}}-e^{x^{2}}$（漏掉上限导数 $2x$）；忘记下限那一项要变号；$e^{t^{2}}$ 里把 $t$ 换成上限时写错。',
    prov: BOOK_CALC('第五章 §5.3 微积分基本公式'),
  },

  // ── 9. 定积分求面积与体积 ────────────────────────────────────
  {
    kp: 'MATH.CALC.INT.AREA',
    difficulty: 2,
    stem: '求曲线 $y=x^{2}$ 与直线 $y=x$ 所围图形的面积。',
    solution: '1. 求交点：由 $x^{2}=x$ 得 $x=0$ 与 $x=1$，积分区间为 $[0,1]$。\n2. 判断上下：在 $(0,1)$ 内 $x>x^{2}$，故上曲线为 $y=x$、下曲线为 $y=x^{2}$。\n3. 列式：$S=\\displaystyle\\int_{0}^{1}\\left(x-x^{2}\\right)dx$。\n4. 计算：$\\left[\\dfrac{x^{2}}{2}-\\dfrac{x^{3}}{3}\\right]_{0}^{1}=\\dfrac{1}{2}-\\dfrac{1}{3}=\\dfrac{1}{6}$。',
    answer: '$\\dfrac{1}{6}$',
    method: '识别：求两曲线围成图形的面积。步骤：联立求交点 → 用交点分区 → 在每个区间内取一点比较函数值、定出谁在上 → 按「上减下」列定积分 → 取正值。边界：交点可能不止两个，需分段积分；上下判反只会让结果变负，面积答案必须为正。',
    pitfalls: '不先求交点，凭感觉取 $[-1,1]$；上下曲线判断反导致结果为负（面积必须为正）；把 $\\int_0^1$ 的上下限写反。',
    prov: BOOK_CALC('第六章 §6.1 定积分的元素法；第六章 平面图形的面积'),
  },
  {
    kp: 'MATH.CALC.INT.AREA',
    difficulty: 3,
    stem: '曲线 $y=\\sqrt{x}$（$0\\le x\\le 1$）绕 $x$ 轴旋转一周，求所得旋转体的体积。',
    solution: '1. 绕 $x$ 轴用圆盘法：$V=\\pi\\displaystyle\\int_{a}^{b}y^{2}\\,dx$。\n2. 代入 $y=\\sqrt{x}$、区间 $[0,1]$：$V=\\pi\\displaystyle\\int_{0}^{1}x\\,dx$。\n3. 计算：$\\pi\\cdot\\dfrac{1}{2}=\\dfrac{\\pi}{2}$。\n4. 校验：所围区域是抛物线下的曲边三角形，旋转后为「喇叭」形尖锥，体积 $\\frac{\\pi}{2}$ 略小于同高圆柱体积 $\\pi$，合理。',
    answer: '$\\dfrac{\\pi}{2}$',
    method: '绕 $x$ 轴先写 $y^{2}$ 再积分；绕 $y$ 轴则用柱壳 $2\\pi\\int xy\\,dx$ 或圆盘 $\\pi\\int x^{2}dy$，两种写法可互换验证。',
    pitfalls: '绕 $x$ 轴写成 $\\pi\\int x\\,dy$（混用两种方法）；忘记乘 $\\pi$；把 $y^{2}=x$ 写成 $y^{2}=x^{2}$。',
    prov: BOOK_CALC('第六章 §6.2 旋转体的体积'),
  },
];
