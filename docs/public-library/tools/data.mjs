// B1 批次数据汇总：章（level=1）+ 各模块节（level=2）与点（level=3）+ 标杆题
import * as calc from './data-calc.mjs';
import * as linalg from './data-linalg.mjs';
import * as prob from './data-prob.mjs';

// level=1：三个章（subject 全部 MATH）
export const chapters = [
  {
    code: 'MATH.CALC',
    name: '高等数学',
    description: '一元函数微积分为主干：极限与连续、导数与微分、一元积分及其应用。B1 只覆盖一元部分，级数与微分方程留待后续批次。',
  },
  {
    code: 'MATH.LINALG',
    name: '线性代数',
    description: '从行列式与矩阵运算出发，经向量组与线性方程组，落到特征值、对角化与二次型。',
  },
  {
    code: 'MATH.PROB',
    name: '概率论与数理统计',
    description: '事件与概率、随机变量及其分布、数字特征三块。B1 只覆盖概率部分，数理统计留待后续批次。',
  },
];

// level=2：9 个节
export const sections = [...calc.sections, ...linalg.sections, ...prob.sections];

// level=3：20 个点
export const points = [...calc.points, ...linalg.points, ...prob.points];

// 标杆题：40 道
export const questions = [...calc.questions, ...linalg.questions, ...prob.questions];

// PREREQ 边（每章 3–5 条，spec §1.2）
export const edges = [
  ['MATH.CALC.LIMIT.EQUIV', 'MATH.CALC.LIMIT.LHOSPITAL'],
  ['MATH.CALC.LIMIT.LHOSPITAL', 'MATH.CALC.LIMIT.ONEX'],
  ['MATH.CALC.DIFF.CHAIN', 'MATH.CALC.DIFF.MEAN'],
  ['MATH.CALC.INT.SUBN', 'MATH.CALC.INT.PARTS'],
  ['MATH.LINALG.MAT.DETCALC', 'MATH.LINALG.MAT.INVERSE'],
  ['MATH.LINALG.MAT.INVERSE', 'MATH.LINALG.SYS.SOLVE'],
  ['MATH.LINALG.SYS.SOLVE', 'MATH.LINALG.EIG.EIGVAL'],
  ['MATH.LINALG.EIG.EIGVAL', 'MATH.LINALG.EIG.QUADFORM'],
  ['MATH.PROB.BASIC.INDP', 'MATH.PROB.BASIC.BAYES'],
  ['MATH.PROB.RV.NORMAL', 'MATH.PROB.NUM.EXPECT'],
  ['MATH.PROB.RV.FUNC', 'MATH.PROB.NUM.COV'],
];
