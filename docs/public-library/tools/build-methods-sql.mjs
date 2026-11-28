// 生成「方法摘要补强」增量 SQL（A59 闸门 → P2 方法层注入的前置数据准备）
// 用法：node docs/public-library/tools/build-methods-sql.mjs
// 输入：docs/public-library/public_questions.csv（唯一权威源，正文不在此处手抄）
// 输出：docs/public-library/sql/methods-update-001.generated.sql
// 纪律：V5 已应用并冻结（A49），本文件只是增量，请后端包成新的版本号迁移（如 V7），不要改 V5。
import { readFileSync, writeFileSync, mkdirSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const HERE = dirname(fileURLToPath(import.meta.url));
const OUT = resolve(HERE, '..');                 // docs/public-library
const SQL_DIR = resolve(OUT, 'sql');
const SQL_OUT = resolve(SQL_DIR, 'methods-update-001.generated.sql');

// 本次改动的题（题号 = CSV 行序，与 README §4 的 Q-01…Q-40 一致）
const CHANGED = [
  { no: 2, fields: ['method_md'], why: '方法只有一句话，注入口径下信息量不足' },
  { no: 3, fields: ['method_md'], why: '同上：缺「识别条件 / 步骤 / 边界」三要素' },
  { no: 10, fields: ['pitfalls_md'], why: 'pitfalls 129 字，超出 120 字上限' },
  { no: 15, fields: ['method_md'], why: '方法只有一句话，未说明下限含 $x$ 的情形' },
  { no: 17, fields: ['method_md'], why: '方法只有一句话，缺分段与符号判据' },
  { no: 27, fields: ['method_md'], why: '方法只有一句话，缺「交叉项系数除以 2」与误判点' },
  { no: 31, fields: ['method_md'], why: '方法只有一句话，缺独立 ≠ 互斥的边界' },
];

const parseCsv = (text) => {
  const rows = [];
  let row = [];
  let field = '';
  let inQ = false;
  for (let i = 0; i < text.length; i++) {
    const ch = text[i];
    if (inQ) {
      if (ch === '"') {
        if (text[i + 1] === '"') { field += '"'; i++; } else { inQ = false; }
      } else field += ch;
    } else if (ch === '"') inQ = true;
    else if (ch === ',') { row.push(field); field = ''; }
    else if (ch === '\r') { /* 跳过 CR */ }
    else if (ch === '\n') { row.push(field); rows.push(row); row = []; field = ''; }
    else field += ch;
  }
  if (field.length || row.length) { row.push(field); rows.push(row); }
  const header = rows.shift();
  return rows.filter((r) => r.length > 1 || r[0] !== '').map((r) => {
    const o = {};
    header.forEach((h, i) => { o[h] = r[i] ?? ''; });
    return o;
  });
};

const TAG = '$md$';
const dq = (s) => {
  if (s.includes(TAG)) throw new Error('正文里出现了 dollar-quote 标签：' + s.slice(0, 40));
  return TAG + s + TAG;
};

const qs = parseCsv(readFileSync(resolve(OUT, 'public_questions.csv'), 'utf8'));
const pick = (no) => {
  const q = qs[no - 1];
  if (!q) throw new Error('题号越界：Q-' + no);
  return q;
};

const lines = [];
lines.push('-- methods-update-001：方法摘要补强（A59 闸门 · 方法层注入 P2 的数据前置）');
lines.push('-- 生成：docs/public-library/tools/build-methods-sql.mjs（正文取自 public_questions.csv，不手抄）');
lines.push('-- 覆盖：Q-02 / Q-03 / Q-10 / Q-15 / Q-17 / Q-27 / Q-31（共 7 题；其余 33 题本次未动）');
lines.push('-- 幂等：按 knowledge_point.code + md5(stem_md) 定位，仅在新值与原值不同时更新；重复执行 UPDATE 0 行');
lines.push('-- ⚠ V5__seed_public.sql 已应用并冻结（A49）。请把本文件内容包成新的版本号迁移（如 V7__methods_update_001.sql），');
lines.push('--   不要改写 V5，否则 Flyway 会报 Migration checksum mismatch。');
lines.push('');
lines.push('BEGIN;');
lines.push('');

for (const c of CHANGED) {
  const q = pick(c.no);
  const sets = c.fields.map((f) => {
    const v = q[f];
    if (!v || !v.trim()) throw new Error('Q-' + c.no + ' 的 ' + f + ' 为空，不能生成 UPDATE');
    return `${f} = ${dq(v)}`;
  });
  sets.push('updated_at = now()');
  lines.push(`-- Q-${String(c.no).padStart(2, '0')} ｜ ${q.knowledge_point_code} ｜ ${c.why}`);
  lines.push('UPDATE public_question q');
  lines.push('   SET ' + sets.join(',\n       '));
  lines.push('  FROM knowledge_point k');
  lines.push(' WHERE k.id = q.knowledge_point_id');
  lines.push(`   AND k.code = ${dq(q.knowledge_point_code)}`);
  lines.push(`   AND md5(q.stem_md) = md5(${dq(q.stem_md)})`);
  lines.push(`   AND q.${c.fields[0]} IS DISTINCT FROM ${dq(q[c.fields[0]])};`);
  lines.push('');
}

lines.push('COMMIT;');
lines.push('');

mkdirSync(SQL_DIR, { recursive: true });
const body = lines.join('\n');
writeFileSync(SQL_OUT, body, 'utf8');

const stmtCount = (body.match(/^UPDATE public_question q$/gm) ?? []).length;
if (stmtCount !== CHANGED.length) throw new Error(`UPDATE 语句 ${stmtCount} 条 ≠ CHANGED ${CHANGED.length} 条`);
console.log('[methods-sql] 题数 =', CHANGED.length, '｜UPDATE 语句 =', stmtCount);
console.log('[methods-sql] 覆盖知识点 =', [...new Set(CHANGED.map((c) => pick(c.no).knowledge_point_code))].join(', '));
console.log('[methods-sql] 写入 =', SQL_OUT);
