// B1 批次·线性代数（MATH.LINALG）知识点与标杆题草稿
// 口径：docs/public-library-spec.md v1.0 §2–§5；题解均按公开教材标准解法重写，
// verifiedBy = "assumed"（A47 / agent-todos-009 §4.3 / 冻结口径 35）：出处可核但未经所有者签字。

const BOOK_LA = (chapterSection) => ({
  source: '同济大学数学系《工程数学·线性代数》（高等教育出版社）' + chapterSection,
  url: null,
  page: null,
  year: null,
  verifiedBy: 'assumed',
});

export const sections = [
  {
    code: 'MATH.LINALG.MAT',
    name: '矩阵与行列式',
    chapter: 'MATH.LINALG',
    description: '行列式的计算与矩阵运算：行列式计算、逆矩阵与伴随矩阵。线代的全部后续内容都建立在这一节的运算能力上。',
  },
  {
    code: 'MATH.LINALG.SYS',
    name: '向量组与线性方程组',
    chapter: 'MATH.LINALG',
    description: '用秩统一处理「方程组有没有解、有多少解」，以及基础解系与通解的写法。',
  },
  {
    code: 'MATH.LINALG.EIG',
    name: '特征值与二次型',
    chapter: 'MATH.LINALG',
    description: '特征值/特征向量、矩阵对角化、二次型的正定性。是线代压轴题（二次型化标准形）的入口。',
  },
];

export const points = [
  {
    code: 'MATH.LINALG.MAT.DETCALC',
    name: '行列式的计算',
    section: 'MATH.LINALG.MAT',
    aliases: ['行列式', '行列式计算', '范德蒙德行列式', 'det'],
    description: '行列式是判定矩阵可逆、求特征值、算体积的统一工具。\n三阶以内用对角线法则或按行（列）展开；更高阶先做初等变换制造 0 再降阶。\n特殊结构（范德蒙德、爪型、各行元素和相等）直接套结论最快。',
  },
  {
    code: 'MATH.LINALG.MAT.INVERSE',
    name: '逆矩阵与伴随矩阵',
    section: 'MATH.LINALG.MAT',
    aliases: ['逆矩阵', '伴随矩阵', '矩阵求逆', 'adjugate'],
    description: '解决求逆与解矩阵方程 $AX=B$。\n数值矩阵用 $A^{-1}=\\dfrac{1}{|A|}A^{*}$；抽象矩阵满足矩阵方程时，用凑 $AB=kE$ 的办法。\n二阶矩阵有专用公式，不必硬算伴随矩阵。',
  },
  {
    code: 'MATH.LINALG.SYS.SOLVE',
    name: '线性方程组解的结构',
    section: 'MATH.LINALG.SYS',
    aliases: ['线性方程组', '基础解系', '齐次方程组', '非齐次方程组'],
    description: '判断方程组有唯一解、无穷多解还是无解，并写出通解。\n对增广矩阵做行变换化阶梯形，比较 $r(A)$ 与 $r(A|b)$；齐次时基础解系含 $n-r(A)$ 个向量。\n通解 = 一个特解 + 齐次通解。',
  },
  {
    code: 'MATH.LINALG.EIG.EIGVAL',
    name: '特征值与特征向量',
    section: 'MATH.LINALG.EIG',
    aliases: ['特征值', '特征向量', '特征方程', 'eigenvalue'],
    description: '解特征方程 $|\\lambda E-A|=0$ 得特征值，再解 $(\\lambda E-A)x=0$ 得特征向量。\n用迹与行列式快速校验：$\\sum\\lambda_i=\\mathrm{tr}A$，$\\prod\\lambda_i=|A|$。\n求 $f(A)$ 的行列式时，只需求出 $f(\\lambda_i)$ 再相乘。',
  },
  {
    code: 'MATH.LINALG.EIG.QUADFORM',
    name: '二次型与正定性',
    section: 'MATH.LINALG.EIG',
    aliases: ['二次型', '正定矩阵', '顺序主子式', '正定性'],
    description: '把二次型写成对称矩阵，再用顺序主子式或特征值判定正定。\n交叉项 $2a_{ij}x_ix_j$ 的系数要除以 2 才是矩阵元素，这是最常见的错。\n含参数的正定问题＝解一族顺序主子式 $>0$ 的不等式。',
  },
];

export const questions = [
  // ── 10. 行列式的计算 ─────────────────────────────────────────
  {
    kp: 'MATH.LINALG.MAT.DETCALC',
    difficulty: 2,
    stem: '计算三阶行列式 $D=\\begin{vmatrix}2&1&0\\\\1&2&1\\\\0&1&2\\end{vmatrix}$。',
    solution: '1. 按第一行展开：$D=2\\begin{vmatrix}2&1\\\\1&2\\end{vmatrix}-1\\begin{vmatrix}1&1\\\\0&2\\end{vmatrix}+0$。\n2. 算二阶行列式：$\\begin{vmatrix}2&1\\\\1&2\\end{vmatrix}=4-1=3$；$\\begin{vmatrix}1&1\\\\0&2\\end{vmatrix}=2-0=2$。\n3. 代入：$D=2\\times 3-1\\times 2=4$。',
    answer: '$D=4$',
    method: '三阶优先按含 0 最多的一行（列）展开，把三阶降成三个二阶；或用对角线法则交叉校验。',
    pitfalls: '展开时漏乘符号因子 $(-1)^{i+j}$（第一行第二列应为负号）；二阶行列式写成「主对角和」而不是「主对角积减副对角积」。',
    prov: BOOK_LA('第一章 行列式 §1.2 行列式按行按列展开'),
  },
  {
    kp: 'MATH.LINALG.MAT.DETCALC',
    difficulty: 3,
    stem: '计算范德蒙德行列式 $D=\\begin{vmatrix}1&1&1\\\\a&b&c\\\\a^{2}&b^{2}&c^{2}\\end{vmatrix}$。',
    solution: '1. 识别结构：每一列是 $(1,x,x^{2})^{T}$，是 $3$ 阶范德蒙德行列式，对应 $x_1=a,\\ x_2=b,\\ x_3=c$。\n2. 套公式 $D=\\prod_{1\\le i<j\\le 3}(x_j-x_i)$。\n3. 写出三个因子：$x_2-x_1=b-a$、$x_3-x_1=c-a$、$x_3-x_2=c-b$。\n4. 相乘得 $D=(b-a)(c-a)(c-b)$。',
    answer: '$D=(b-a)(c-a)(c-b)$',
    method: '范德蒙德型直接套 $\prod_{i<j}(x_j-x_i)$；符号不确定时用 $a=1,b=2,c=3$ 代数值检验正负。',
    pitfalls: '因子顺序写成 $(a-b)(a-c)(b-c)$（每个都反号，三因子共变号，结果差一个负号）；漏掉 $(c-b)$ 这一项。',
    prov: BOOK_LA('第一章 行列式 §1.4 行列式的性质；范德蒙德行列式'),
  },

  // ── 11. 逆矩阵与伴随矩阵 ────────────────────────────────────
  {
    kp: 'MATH.LINALG.MAT.INVERSE',
    difficulty: 2,
    stem: '设 $A=\\begin{pmatrix}1&2\\\\3&4\\end{pmatrix}$，求 $A^{-1}$。',
    solution: '1. 算行列式：$|A|=1\\times 4-2\\times 3=-2\\ne 0$，故 $A$ 可逆。\n2. 二阶专用公式：$\\begin{pmatrix}a&b\\\\c&d\\end{pmatrix}^{-1}=\\dfrac{1}{ad-bc}\\begin{pmatrix}d&-b\\\\-c&a\\end{pmatrix}$。\n3. 代入：$A^{-1}=\\dfrac{1}{-2}\\begin{pmatrix}4&-2\\\\-3&1\\end{pmatrix}=\\begin{pmatrix}-2&1\\\\ \\dfrac{3}{2}&-\\dfrac{1}{2}\\end{pmatrix}$。\n4. 校验：$A\\cdot A^{-1}=E$。',
    answer: '$A^{-1}=\\begin{pmatrix}-2&1\\\\ \\dfrac{3}{2}&-\\dfrac{1}{2}\\end{pmatrix}$',
    method: '二阶用「主对角互换、副对角变号、除以行列式」；算完一定做一次 $AA^{-1}=E$ 的校验。',
    pitfalls: '主对角没有互换；副对角忘记变号；漏除行列式（直接写伴随矩阵）；把 $|A|$ 算成 $1\\times 4+2\\times 3=10$。',
    prov: BOOK_LA('第二章 矩阵 §2.3 逆矩阵'),
  },
  {
    kp: 'MATH.LINALG.MAT.INVERSE',
    difficulty: 3,
    stem: '设方阵 $A$ 满足 $A^{2}-A-2E=O$。证明 $A$ 可逆并求 $A^{-1}$。',
    solution: '1. 把方程移项因式分解：$A^{2}-A=2E$，即 $A(A-E)=2E$。\n2. 两边同除 $2$：$A\\cdot\\dfrac{A-E}{2}=E$。\n3. 由「$AB=E\\Rightarrow B=A^{-1}$」，得 $A$ 可逆且 $A^{-1}=\\dfrac{1}{2}(A-E)$。\n4. 校验：$A\\cdot\\dfrac{1}{2}(A-E)=\\dfrac{1}{2}(A^{2}-A)=\\dfrac{1}{2}\\cdot 2E=E$。',
    answer: '$A^{-1}=\\dfrac{1}{2}(A-E)$',
    method: '抽象矩阵求逆只用一个判据：把已知方程整理成 $A\\cdot B=kE$（$k\\ne 0$），则 $A^{-1}=\\frac{1}{k}B$。',
    pitfalls: '试图解出 $A$ 的数值（本题 $A$ 不唯一）；因式分解写成 $(A-2)(A+1)=O$ 然后得出 $A=2E$（这是错的：矩阵乘法不可这样分解）；忘记除以 $k$。',
    prov: BOOK_LA('第二章 矩阵 §2.3 逆矩阵（矩阵方程）'),
  },

  // ── 12. 线性方程组解的结构 ──────────────────────────────────
  {
    kp: 'MATH.LINALG.SYS.SOLVE',
    difficulty: 3,
    stem: '解线性方程组 $\\begin{cases}x_1+x_2+x_3=6\\\\ x_1+2x_2+3x_3=14\\\\ x_1+4x_2+9x_3=36\\end{cases}$。',
    solution: '1. 写增广矩阵并做行变换：$\\left(\\begin{array}{ccc|c}1&1&1&6\\\\1&2&3&14\\\\1&4&9&36\\end{array}\\right)\\to\\left(\\begin{array}{ccc|c}1&1&1&6\\\\0&1&2&8\\\\0&3&8&30\\end{array}\\right)$。\n2. 继续消元：第三行减三倍第二行，得 $\\left(\\begin{array}{ccc|c}1&1&1&6\\\\0&1&2&8\\\\0&0&2&6\\end{array}\\right)$。\n3. 由第三行 $2x_3=6$ 得 $x_3=3$；回代第二行 $x_2+2x_3=8$ 得 $x_2=2$；再由第一行得 $x_1=6-2-3=1$。\n4. 因 $r(A)=r(A|b)=3$ 等于未知数个数，解唯一。',
    answer: '$x_1=1,\\ x_2=2,\\ x_3=3$',
    method: '非齐次方程组：增广矩阵化阶梯形 → 比较 $r(A)$ 与 $r(A|b)$ → 有解时回代求唯一解或取自由变量写通解。',
    pitfalls: '只化系数矩阵不化增广矩阵，无法判断无解；回代顺序从下往上写反；把系数行列式（本题为范德蒙德型，非零）当成「解不唯一」的依据。',
    prov: BOOK_LA('第三章 矩阵的初等变换与线性方程组 §3.4 线性方程组的解'),
  },
  {
    kp: 'MATH.LINALG.SYS.SOLVE',
    difficulty: 3,
    stem: '求齐次线性方程组 $\\begin{cases}x_1+x_2-x_3=0\\\\ 2x_1+2x_2-2x_3=0\\end{cases}$ 的一个基础解系，并写出通解。',
    solution: '1. 系数矩阵化行阶梯形：$\\begin{pmatrix}1&1&-1\\\\2&2&-2\\end{pmatrix}\\to\\begin{pmatrix}1&1&-1\\\\0&0&0\\end{pmatrix}$。\n2. 读秩：$r(A)=1$，未知数个数 $n=3$，基础解系含 $n-r=2$ 个向量。\n3. 取自由变量为 $x_2,x_3$，由 $x_1=-x_2+x_3$：令 $(x_2,x_3)=(1,0)$ 得 $\\xi_1=(-1,1,0)^{T}$；令 $(x_2,x_3)=(0,1)$ 得 $\\xi_2=(1,0,1)^{T}$。\n4. 通解 $x=k_1\\xi_1+k_2\\xi_2$（$k_1,k_2$ 为任意常数）。',
    answer: '基础解系 $\\xi_1=(-1,1,0)^{T},\\ \\xi_2=(1,0,1)^{T}$；通解 $x=k_1\\xi_1+k_2\\xi_2$',
    method: '齐次方程组：$r(A)$ 定自由变量个数（$n-r$ 个），逐个令自由变量取单位向量解出主变量，即得基础解系。',
    pitfalls: '只给一个解向量（$n-r=2$ 时必须给两个）；把主元列选错导致 $\\xi$ 不是解（代回原方程即可发现）；忘了写「任意常数」。',
    prov: BOOK_LA('第三章 §3.4 线性方程组的解（齐次方程组的基础解系）'),
  },

  // ── 13. 特征值与特征向量 ────────────────────────────────────
  {
    kp: 'MATH.LINALG.EIG.EIGVAL',
    difficulty: 2,
    stem: '求 $A=\\begin{pmatrix}1&2\\\\2&1\\end{pmatrix}$ 的特征值与对应的特征向量。',
    solution: '1. 特征方程：$|\\lambda E-A|=\\begin{vmatrix}\\lambda-1&-2\\\\-2&\\lambda-1\\end{vmatrix}=(\\lambda-1)^{2}-4=0$。\n2. 解得 $\\lambda_1=3,\\ \\lambda_2=-1$。\n3. 校验：$\\lambda_1+\\lambda_2=2=\\mathrm{tr}A$，$\\lambda_1\\lambda_2=-3=|A|=-3$，一致。\n4. 对 $\\lambda_1=3$：解 $(3E-A)x=0$，即 $\\begin{pmatrix}2&-2\\\\-2&2\\end{pmatrix}x=0$，得 $x_1=x_2$，取 $p_1=(1,1)^{T}$。\n5. 对 $\\lambda_2=-1$：解 $(-E-A)x=0$，即 $\\begin{pmatrix}-2&-2\\\\-2&-2\\end{pmatrix}x=0$，得 $x_1=-x_2$，取 $p_2=(1,-1)^{T}$。',
    answer: '$\\lambda_1=3$ 对应 $p_1=(1,1)^{T}$；$\\lambda_2=-1$ 对应 $p_2=(1,-1)^{T}$',
    method: '先解特征方程得 $\\lambda$，再对每个 $\\lambda$ 解齐次方程组得特征向量；算完用「迹＝特征值和、行列式＝特征值积」校验。',
    pitfalls: '特征向量写成行向量（应为列向量）；只求出一个特征值；求特征向量时把 $(\\lambda E-A)$ 写成 $(A-\\lambda E)$ 后忘记方程仍是齐次的（不影响结果但易写错）。',
    prov: BOOK_LA('第五章 相似矩阵及二次型 §5.2 方阵的特征值与特征向量'),
  },
  {
    kp: 'MATH.LINALG.EIG.EIGVAL',
    difficulty: 4,
    stem: '设三阶矩阵 $A$ 的特征值为 $1,2,3$，求 $|A^{*}+E|$（$A^{*}$ 为 $A$ 的伴随矩阵）。',
    solution: '1. 由特征值之积得 $|A|=1\\times 2\\times 3=6$。\n2. 伴随矩阵的特征值：若 $\\lambda$ 是 $A$ 的特征值，则 $A^{*}$ 的特征值为 $\\dfrac{|A|}{\\lambda}$（因 $A$ 可逆）。\n3. 故 $A^{*}$ 的特征值为 $6,3,2$。\n4. $A^{*}+E$ 的特征值为 $6+1,3+1,2+1$，即 $7,4,3$。\n5. 行列式等于特征值之积：$|A^{*}+E|=7\\times 4\\times 3=84$。',
    answer: '$|A^{*}+E|=84$',
    method: '「求 $f(A)$ 的行列式」的标准做法：先由 $|A|=\\prod\\lambda_i$ 与 $A^{*}=\\frac{|A|}{\\lambda}$ 得 $f(A)$ 的特征值，再相乘；不必真的求矩阵。',
    pitfalls: '直接用 $A^{*}=|A|A^{-1}$ 算出矩阵再求行列式（计算量爆炸且易错）；$A^{*}$ 的特征值误写成 $|A|\\lambda$；漏掉 $+E$ 的平移（应为 $\\lambda_i+1$）。',
    prov: BOOK_LA('第五章 §5.3 相似矩阵（特征值的性质）；§2.3 伴随矩阵'),
  },

  // ── 14. 二次型与正定性 ──────────────────────────────────────
  {
    kp: 'MATH.LINALG.EIG.QUADFORM',
    difficulty: 3,
    stem: '判断二次型 $f=2x_1^{2}+2x_2^{2}+2x_3^{2}+2x_1x_2$ 是否正定。',
    solution: '1. 写对称矩阵：交叉项 $2x_1x_2$ 的系数为 $2$，故 $a_{12}=a_{21}=1$；其余交叉项系数为 $0$。得 $A=\\begin{pmatrix}2&1&0\\\\1&2&0\\\\0&0&2\\end{pmatrix}$。\n2. 算顺序主子式：$\\Delta_1=2>0$；$\\Delta_2=\\begin{vmatrix}2&1\\\\1&2\\end{vmatrix}=3>0$；$\\Delta_3=|A|=2\\times 3=6>0$。\n3. 三个顺序主子式全正，故 $f$ 正定。\n4. 校验：$A$ 的特征值为 $3,1,2$，全正，结论一致。',
    answer: '正定（顺序主子式 $2,3,6$ 全正）',
    method: '识别：二次型矩阵对称，判正定。步骤：先按「交叉项系数除以 2」写出矩阵；首选逐个顺序主子式 $\\Delta_1,\\dots,\\Delta_n$ 全正；再用特征值全正或配方成平方和交叉校验。边界：只查对角元或只查 $\\Delta_n$ 都会误判，必须逐个顺序主子式都不小于零且尾项为正。',
    pitfalls: '把交叉项系数 $2$ 直接写进矩阵元素（应为 $2/2=1$）；只检查 $\\Delta_3$ 或只检查对角元；$\\Delta_2$ 把行列式算成 $4+1=5$。',
    prov: BOOK_LA('第五章 §5.6 二次型及其标准形（正定二次型）'),
  },
  {
    kp: 'MATH.LINALG.EIG.QUADFORM',
    difficulty: 3,
    stem: '求参数 $a$ 的取值范围，使二次型 $f=x_1^{2}+ax_2^{2}+x_3^{2}+2x_1x_2$ 正定。',
    solution: '1. 写对称矩阵：$A=\\begin{pmatrix}1&1&0\\\\1&a&0\\\\0&0&1\\end{pmatrix}$（交叉项 $2x_1x_2$ 对应 $a_{12}=a_{21}=1$）。\n2. 顺序主子式：$\\Delta_1=1>0$；$\\Delta_2=\\begin{vmatrix}1&1\\\\1&a\\end{vmatrix}=a-1$；$\\Delta_3=|A|\\cdot 1=a-1$。\n3. 正定要求 $\\Delta_2>0$ 且 $\\Delta_3>0$，即 $a-1>0$。\n4. 故 $a>1$。',
    answer: '$a>1$',
    method: '含参数正定题：写出对称矩阵 → 逐个算顺序主子式 → 取交集解不等式组；注意 $\\Delta_3$ 也要验证，别只解 $\\Delta_2$。',
    pitfalls: '漏掉 $\\Delta_3$ 的验证（$a_{33}=1$ 使两者恰好相同，换个数就可能出现 $a$ 的额外限制）；交叉项系数不除 2；把结论写成 $a\\ge 1$（$a=1$ 时 $|A|=0$ 半正定）。',
    prov: BOOK_LA('第五章 §5.6 二次型及其标准形（正定的判定）'),
  },
];
