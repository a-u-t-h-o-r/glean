// B1 构建脚本：从 data.mjs 生成两份 CSV 与 V5__seed_public.sql
// 用法：node docs/public-library/tools/build.mjs
import { writeFileSync, readFileSync, mkdirSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { chapters, sections, points, questions, edges } from './data.mjs';

const HERE = dirname(fileURLToPath(import.meta.url));
const OUT = resolve(HERE, '..');                        // docs/public-library
const REPO = resolve(HERE, '..', '..', '..');           // 仓库根
const SQL_OUT = resolve(REPO, 'demo/src/main/resources/db/migration/V5__seed_public.sql');

const TAG = '$md$';                                     // dollar-quoting 标签
const dq = (s) => {
  if (s.includes(TAG)) throw new Error('正文里出现了 dollar-quote 标签，换一个标签：' + s.slice(0, 40));
  return TAG + s + TAG;
};

// ── CSV ──────────────────────────────────────────────────────────────
const csvCell = (v) => {
  const s = v === null || v === undefined ? '' : String(v);
  return /[",\r\n]/.test(s) ? '"' + s.replaceAll('"', '""') + '"' : s;
};
const toCsv = (header, rows) =>
  [header.join(','), ...rows.map((r) => header.map((h) => csvCell(r[h])).join(','))].join('\r\n') + '\r\n';

const kpRows = [
  ...chapters.map((c) => ({
    code: c.code, name: c.name, subject: 'MATH', parent_code: '', level: 1,
    description_md: c.description, aliases: '[]', is_active: 'true',
  })),
  ...sections.map((s) => ({
    code: s.code, name: s.name, subject: 'MATH', parent_code: s.chapter, level: 2,
    description_md: s.description, aliases: '[]', is_active: 'true',
  })),
  ...points.map((p) => ({
    code: p.code, name: p.name, subject: 'MATH', parent_code: p.section, level: 3,
    description_md: p.description, aliases: JSON.stringify(p.aliases), is_active: 'true',
  })),
];

const kpHeader = ['code', 'name', 'subject', 'parent_code', 'level', 'description_md', 'aliases', 'is_active'];
const qHeader = [
  'knowledge_point_code', 'subject', 'stem_md', 'solution_md', 'answer',
  'method_md', 'pitfalls_md', 'difficulty', 'provenance', 'is_active',
];
const qRows = questions.map((q) => ({
  knowledge_point_code: q.kp,
  subject: 'MATH',
  stem_md: q.stem,
  solution_md: q.solution,
  answer: q.answer,
  method_md: q.method,
  pitfalls_md: q.pitfalls,
  difficulty: String(q.difficulty),
  provenance: JSON.stringify({
    source: q.prov.source, url: q.prov.url, page: q.prov.page,
    year: q.prov.year, verifiedBy: q.prov.verifiedBy,
  }),
  is_active: 'true',
}));

mkdirSync(OUT, { recursive: true });
writeFileSync(resolve(OUT, 'knowledge_points.csv'), toCsv(kpHeader, kpRows), 'utf8');
writeFileSync(resolve(OUT, 'public_questions.csv'), toCsv(qHeader, qRows), 'utf8');

// ── SQL ──────────────────────────────────────────────────────────────
const upsertTail =
  'ON CONFLICT (code) DO UPDATE\n   SET name = EXCLUDED.name, parent_id = EXCLUDED.parent_id, level = EXCLUDED.level,\n' +
  '       description_md = EXCLUDED.description_md, aliases = EXCLUDED.aliases, is_active = true;';

const parts = [];
parts.push('-- V5：公共库冷启动种子（B1 批次：20 个 MATH level-3 点 + 40 道标杆题 + 11 条 PREREQ 边）');
parts.push('-- 生成来源：docs/public-library/tools/build.mjs（数据在 data-calc/linalg/prob.mjs），');
parts.push('--          落地清单与待复核口径见 docs/public-library/README.md、verify.md。');
parts.push('-- 幂等：knowledge_point 按 code upsert；knowledge_point_edge 按 (from_id,to_id,relation) DO NOTHING；');
parts.push('--       public_question 按 (knowledge_point_id, md5(stem_md)) 判重后仅插入缺失行');
parts.push('--       （V3/V4 无该唯一索引，故用 WHERE NOT EXISTS 实现，见 docs/public-questions-001.md）。');
parts.push('-- 全部题目 provenance.verifiedBy = \'assumed\'（A47：出处可核、未经所有者签字），');
parts.push('-- 未签字前不得当作权威题解对外承诺；签字后由复核回写改为 \'verified\'。');
parts.push('');
parts.push('BEGIN;');
parts.push('');

// 1) 章（level=1）
parts.push('-- 1) level=1 章');
parts.push('INSERT INTO knowledge_point (code, name, subject, parent_id, level, description_md, aliases, is_active) VALUES');
parts.push(chapters.map((c) =>
  `  (${dq(c.code)}, ${dq(c.name)}, 'MATH', NULL, 1,\n   ${dq(c.description)}, '[]'::jsonb, true)`,
).join(',\n'));
parts.push('ON CONFLICT (code) DO UPDATE');
parts.push('   SET name = EXCLUDED.name, parent_id = EXCLUDED.parent_id, level = EXCLUDED.level,');
parts.push('       description_md = EXCLUDED.description_md, aliases = EXCLUDED.aliases, is_active = true;');
parts.push('');

// 2) 节（level=2）
const emitChildren = (rows, title) => {
  parts.push(title);
  parts.push('INSERT INTO knowledge_point (code, name, subject, parent_id, level, description_md, aliases, is_active)');
  parts.push("SELECT v.code, v.name, 'MATH', p.id, v.level, v.description_md, v.aliases::jsonb, true");
  parts.push('  FROM (VALUES');
  parts.push(rows.map((r) =>
    `    (${dq(r.code)}, ${dq(r.name)}, ${r.level}, ${dq(r.parent)}, ${dq(r.description)}, ${dq(r.aliasesJson)})`,
  ).join(',\n'));
  parts.push('  ) AS v(code, name, level, parent_code, description_md, aliases)');
  parts.push('  JOIN knowledge_point p ON p.code = v.parent_code');
  parts.push(upsertTail);
  parts.push('');
};

emitChildren(
  sections.map((s) => ({
    code: s.code, name: s.name, level: 2, parent: s.chapter, description: s.description, aliasesJson: '[]',
  })),
  '-- 2) level=2 节（parent_id 由父 code 子查询解析）',
);

emitChildren(
  points.map((p) => ({
    code: p.code, name: p.name, level: 3, parent: p.section,
    description: p.description, aliasesJson: JSON.stringify(p.aliases),
  })),
  '-- 3) level=3 点（20 个，subject 全部 MATH）',
);

// 4) 边（PREREQ，from 为前置、to 为后继）
parts.push('-- 4) 前置关系边：from_id 为前置知识点，to_id 为后继知识点（11 条，每章 3–5 条）');
parts.push('INSERT INTO knowledge_point_edge (from_id, to_id, relation, weight)');
parts.push("SELECT f.id, t.id, 'PREREQ', 1.00");
parts.push('  FROM (VALUES');
parts.push(edges.map(([a, b]) => `    (${dq(a)}, ${dq(b)})`).join(',\n'));
parts.push('  ) AS e(from_code, to_code)');
parts.push('  JOIN knowledge_point f ON f.code = e.from_code');
parts.push('  JOIN knowledge_point t ON t.code = e.to_code');
parts.push('ON CONFLICT (from_id, to_id, relation) DO NOTHING;');
parts.push('');

// 5) 题（40 道）
parts.push('-- 5) 标杆题（40 道）：CTE 承载内容，JOIN 知识点取 id，按 md5(stem_md) 判重后只补缺失行');
parts.push('WITH v(kp_code, stem_md, solution_md, answer, method_md, pitfalls_md, difficulty, provenance) AS (');
parts.push('  VALUES');
parts.push(questions.map((q) => {
  const prov = JSON.stringify({
    source: q.prov.source, url: q.prov.url, page: q.prov.page,
    year: q.prov.year, verifiedBy: q.prov.verifiedBy,
  }).replaceAll("'", "''");
  return `  (${dq(q.kp)}, ${dq(q.stem)}, ${dq(q.solution)}, ${dq(q.answer)}, ${dq(q.method)}, ${dq(q.pitfalls)}, ${q.difficulty}, '${prov}'::jsonb)`;
}).join(',\n'));
parts.push(')');
parts.push('INSERT INTO public_question');
parts.push('  (knowledge_point_id, subject, stem_md, solution_md, answer, method_md, pitfalls_md, difficulty, provenance, is_active)');
parts.push("SELECT k.id, 'MATH', v.stem_md, v.solution_md, v.answer, v.method_md, v.pitfalls_md, v.difficulty, v.provenance, true");
parts.push('  FROM v');
parts.push('  JOIN knowledge_point k ON k.code = v.kp_code');
parts.push(' WHERE NOT EXISTS (');
parts.push('   SELECT 1 FROM public_question q');
parts.push('    WHERE q.knowledge_point_id = k.id');
parts.push('      AND md5(q.stem_md) = md5(v.stem_md)');
parts.push(' );');
parts.push('');
parts.push('COMMIT;');
parts.push('');

const sqlBody = parts.join('\n');
const CSV_ONLY = process.argv.includes('--csv-only');

console.log('[build] knowledge_points.csv 行数 =', kpRows.length);
console.log('[build] public_questions.csv 行数 =', qRows.length);
console.log('[build] 边数 =', edges.length);

if (CSV_ONLY) {
  // --csv-only：只回写两份 CSV，不碰已应用的 V5 迁移（A49：V5 已应用、冻结；再改会 checksum mismatch）
  let oldSql = null;
  try { oldSql = readFileSync(SQL_OUT, 'utf8'); } catch { /* 文件不存在就无需比较 */ }
  if (oldSql !== null && oldSql !== sqlBody) {
    console.log('[build] 跳过 SQL 写入（--csv-only）；注意 V5 与 CSV 已有差异，增量需新版本号迁移，见 docs/public-library/sql/');
  } else {
    console.log('[build] 跳过 SQL 写入（--csv-only）；V5 与 CSV 无差异');
  }
} else {
  writeFileSync(SQL_OUT, sqlBody, 'utf8');
  console.log('[build] SQL 写入 =', SQL_OUT);
  console.log('[build] ⚠ V5 已应用并冻结（A49）：本次若内容有变，需改用 --csv-only + 新版本号增量迁移');
}
