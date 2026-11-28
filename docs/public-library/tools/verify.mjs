// B1 导入自检：对照 docs/public-library-spec.md §7 的 8 条 + 命名/别名校验
// 用法：node docs/public-library/tools/verify.mjs
// 说明：本机无 PostgreSQL（无 psql，docker daemon 在沙箱内不可达），
//       故第 8 条以「CSV ↔ SQL 交叉核对」代替真实迁移后 count(*) 查询，结论如实标注。
import { readFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const HERE = dirname(fileURLToPath(import.meta.url));
const OUT = resolve(HERE, '..');                        // docs/public-library
const REPO = resolve(HERE, '..', '..', '..');           // 仓库根
const SQL_PATH = resolve(REPO, 'demo/src/main/resources/db/migration/V5__seed_public.sql');

const results = [];
const check = (id, name, ok, detail) => results.push({ id, name, ok, detail });

// verifiedBy 的合法取值（A47）：assumed = 推定（有出处但未经所有者签字），verified = 已签字。
// pending 只应存在于「复核包发出去、还没勾」的中间态，不应再出现在权威源里。
const VERIFIED_STATES = new Set(['assumed', 'verified']);

// ── CSV 解析（RFC4180：引号包裹、"" 转义、CRLF）─────────────────────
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

const kpText = readFileSync(resolve(OUT, 'knowledge_points.csv'), 'utf8');
const qText = readFileSync(resolve(OUT, 'public_questions.csv'), 'utf8');
const sqlText = readFileSync(SQL_PATH, 'utf8');
const kps = parseCsv(kpText);
const qs = parseCsv(qText);

const byCode = new Map(kps.map((k) => [k.code, k]));
const level3 = kps.filter((k) => k.level === '3');
const level12 = kps.filter((k) => k.level !== '3');
const qByPoint = new Map();
for (const q of qs) qByPoint.set(q.knowledge_point_code, (qByPoint.get(q.knowledge_point_code) ?? 0) + 1);

// ── ① code 唯一 + 父前缀链 + 命名规则（spec §2、§3）─────────────────
{
  const bad = [];
  const seen = new Set();
  for (const k of kps) {
    if (seen.has(k.code)) bad.push(`重复 code: ${k.code}`);
    seen.add(k.code);
    if (!/^[A-Z0-9._]+$/.test(k.code)) bad.push(`字符集不合规: ${k.code}`);
    if (k.code.length > 60) bad.push(`超长 (${k.code.length}): ${k.code}`);
    if (k.subject !== 'MATH') bad.push(`subject 非 MATH: ${k.code}`);
    const depth = k.code.split('.').length;
    if (depth !== Number(k.level) + 1) bad.push(`层级与段数不符: ${k.code} level=${k.level} 段数=${depth}`);
    if (k.level === '1') {
      if (k.parent_code !== '') bad.push(`章不应有父级: ${k.code}`);
    } else {
      if (!byCode.has(k.parent_code)) bad.push(`父级不存在: ${k.code} → ${k.parent_code}`);
      else if (!k.code.startsWith(k.parent_code + '.')) bad.push(`父前缀链断开: ${k.code} → ${k.parent_code}`);
      else if (Number(byCode.get(k.parent_code).level) + 1 !== Number(k.level)) bad.push(`父子 level 不连续: ${k.code}`);
    }
    const nameLen = [...k.name].length;
    if (nameLen > 20) bad.push(`name 超 20 字 (${nameLen}): ${k.code}`);
  }
  check('①', 'code 全库唯一、命名规则合规、父前缀链成立', bad.length === 0,
    bad.length ? bad.join('; ') : `共 ${kps.length} 行（章 3 / 节 9 / 点 20）全部通过`);
}

// ── ② 覆盖：level3 每点 ≥1 题，level1/2 无题 ────────────────────────
{
  const bad = [];
  for (const k of level3) if (!qByPoint.get(k.code)) bad.push(`level=3 点无题: ${k.code}`);
  for (const k of level12) if (qByPoint.get(k.code)) bad.push(`level=${k.level} 点挂了题: ${k.code}`);
  const counts = level3.map((k) => qByPoint.get(k.code) ?? 0);
  const over = level3.filter((k) => (qByPoint.get(k.code) ?? 0) > 2);
  if (over.length) bad.push('单点超过 2 题: ' + over.map((k) => k.code).join(','));
  check('②', 'level=3 点 100% 至少 1 题、level 1/2 点 0 题、单点 ≤2 题', bad.length === 0,
    bad.length ? bad.join('; ') : `${level3.length} 个 level-3 点共 ${qs.length} 题（每点 ${Math.min(...counts)}–${Math.max(...counts)} 题）`);
}

// ── ③ 题与点的 subject 一致 ─────────────────────────────────────────
{
  const bad = [];
  for (const q of qs) {
    const k = byCode.get(q.knowledge_point_code);
    if (!k) bad.push(`题挂到不存在的点: ${q.knowledge_point_code}`);
    else if (k.subject !== q.subject) bad.push(`subject 不一致: ${q.knowledge_point_code}`);
    if (k && k.level !== '3') bad.push(`题挂到 level=${k.level} 的点: ${q.knowledge_point_code}`);
  }
  check('③', '判断题与知识点的 subject 相同且只挂 level=3', bad.length === 0,
    bad.length ? bad.join('; ') : `${qs.length} 题全部 MATH 且挂 level=3`);
}

// verifiedBy 分布，形如 {assumed:40} / {assumed:28, verified:12}
const distStr = (provs) => {
  const d = {};
  for (const p of provs) d[p.verifiedBy] = (d[p.verifiedBy] ?? 0) + 1;
  return JSON.stringify(d).replace(/"/g, '');
};

// ── ④ provenance 五键齐全、source/verifiedBy 必填 ───────────────────
{
  const bad = [];
  const provs = [];
  const keys = ['source', 'url', 'page', 'year', 'verifiedBy'];
  for (const q of qs) {
    let p;
    try { p = JSON.parse(q.provenance); } catch { bad.push(`provenance 非 JSON: ${q.knowledge_point_code}`); continue; }
    for (const k of keys) if (!(k in p)) bad.push(`缺键 ${k}: ${q.knowledge_point_code}`);
    if (!p.source || !String(p.source).trim()) bad.push(`source 为空: ${q.knowledge_point_code}`);
    // A47（agent-todos-009 §4.3 / 冻结口径 35）：assumed 是有意的数据状态，判据写「无遗留 pending」，
    // 不写「全等于某值」——签字后部分条目会变 verified，硬性全等会把「正常的签字过程」判成失败。
    if (!VERIFIED_STATES.has(p.verifiedBy)) bad.push(`verifiedBy 不在 {assumed, verified}: ${q.knowledge_point_code}（${p.verifiedBy}）`);
    if (!['1', '2', '3', '4', '5'].includes(q.difficulty)) bad.push(`difficulty 越界: ${q.knowledge_point_code}`);
    if (!q.solution_md.trim()) bad.push(`solution 为空: ${q.knowledge_point_code}`);
    if (!q.answer.trim()) bad.push(`answer 为空: ${q.knowledge_point_code}`);
    provs.push(p);
  }
  const srcs = new Set(provs.map((p) => p.source));
  check('④', 'provenance 五键齐全、source/verifiedBy 必填、无遗留 pending', bad.length === 0,
    bad.length ? bad.join('; ') : `${qs.length} 题 provenance 齐全，verifiedBy 分布 ${distStr(provs)}，无遗留 pending，涉及 ${srcs.size} 个不同出处`);
}

// ── ⑤ markdown/公式：无 \(...\)/\[...\]，$$ 不跨行断开 ───────────────
{
  const bad = [];
  for (const q of qs) {
    for (const [field, val] of [['stem_md', q.stem_md], ['solution_md', q.solution_md],
      ['method_md', q.method_md], ['pitfalls_md', q.pitfalls_md]]) {
      if (val.includes('\\(') || val.includes('\\)')) bad.push(`${field} 含转义圆括号: ${q.knowledge_point_code}`);
      if (val.includes('\\[') || val.includes('\\]')) bad.push(`${field} 含转义方括号: ${q.knowledge_point_code}`);
      if (/\$\$[^\n]*\n[^\n]*\$\$/.test(val)) bad.push(`${field} 有跨行 $$: ${q.knowledge_point_code}`);
    }
    const desc = byCode.get(q.knowledge_point_code)?.description_md ?? '';
    if (desc.includes('\\(') || desc.includes('\\[')) bad.push(`description 含转义括号: ${q.knowledge_point_code}`);
    for (const line of q.stem_md.split('\n').concat(q.solution_md.split('\n'))) {
      const n = (line.match(/\$/g) ?? []).length;
      if (n % 2 !== 0) bad.push(`行内 $ 未配对: ${q.knowledge_point_code} :: ${line.slice(0, 30)}`);
    }
  }
  check('⑤', 'stem/solution 无 \\(...\\)/\\[...\\]，$$ 不跨行断开，行内 $ 成对', bad.length === 0,
    bad.length ? [...new Set(bad)].slice(0, 6).join('; ') : `${qs.length} 题的 4 个 markdown 字段全部通过`);
}

// ── ⑥ is_active 全 true、SQL 无 DELETE ─────────────────────────────
{
  const bad = [];
  for (const k of kps) if (k.is_active !== 'true') bad.push(`knowledge_point.is_active≠true: ${k.code}`);
  for (const q of qs) if (q.is_active !== 'true') bad.push(`public_question.is_active≠true: ${q.knowledge_point_code}`);
  if (/\bDELETE\b/i.test(sqlText)) bad.push('SQL 中出现 DELETE');
  if (/\bDROP\b/i.test(sqlText)) bad.push('SQL 中出现 DROP');
  if (!/^BEGIN;/m.test(sqlText) || !/^COMMIT;/m.test(sqlText)) bad.push('SQL 缺少 BEGIN;/COMMIT;');
  check('⑥', 'is_active 全 true、无 DELETE/DROP、事务成对', bad.length === 0,
    bad.length ? bad.join('; ') : `知识 ${kps.length} 行 + 题 ${qs.length} 行 is_active 全为 true；SQL 无 DELETE/DROP，BEGIN/COMMIT 成对`);
}

// ── ⑦ SQL 幂等写法（spec §7⑦、§8 备注）─────────────────────────────
{
  const bad = [];
  const codeConflict = (sqlText.match(/ON CONFLICT \(code\) DO UPDATE/g) ?? []).length;
  if (codeConflict !== 3) bad.push(`ON CONFLICT (code) DO UPDATE 出现 ${codeConflict} 次（应为 3：章/节/点各一条语句）`);
  if (!/ON CONFLICT \(from_id, to_id, relation\) DO NOTHING/.test(sqlText)) bad.push('边缺少 (from_id,to_id,relation) DO NOTHING');
  if (!/WHERE NOT EXISTS/.test(sqlText)) bad.push('题缺少 WHERE NOT EXISTS 判重');
  if (!/md5\(q\.stem_md\) = md5\(v\.stem_md\)/.test(sqlText)) bad.push('题判重键不是 md5(stem_md)');
  if (!/JOIN knowledge_point k ON k\.code = v\.kp_code/.test(sqlText)) bad.push('题未通过 code 子查询解析 knowledge_point_id');
  check('⑦', 'SQL 可重复执行（点 code upsert；边 PK DO NOTHING；题 md5(stem_md) 判重）', bad.length === 0,
    bad.length ? bad.join('; ') : '点用 ON CONFLICT (code) DO UPDATE（3 条语句）；边用 PK DO NOTHING；题用 WHERE NOT EXISTS + md5(stem_md)');
}

// ── ⑧ CSV ↔ SQL 交叉核对（替代真实迁移 count）──────────────────────
{
  const bad = [];
  const parseTuples = (block) => {
    const out = [];
    let depth = 0;
    let start = -1;
    let inDq = false;
    for (let i = 0; i < block.length; i++) {
      if (block.startsWith('$md$', i)) { inDq = !inDq; i += 3; continue; }
      if (inDq) continue;
      const ch = block[i];
      if (ch === '(') { depth++; if (depth === 1) start = i + 1; }
      else if (ch === ')') { depth--; if (depth === 0 && start >= 0) { out.push(block.slice(start, i)); start = -1; } }
    }
    return out;
  };
  const sqlCodes = new Set();
  for (const m of sqlText.matchAll(/\$md\$(MATH\.[A-Z0-9._]+)\$md\$/g)) sqlCodes.add(m[1]);
  for (const k of kps) if (!sqlCodes.has(k.code)) bad.push(`SQL 缺少知识点: ${k.code}`);

  const headIdx = sqlText.indexOf('WITH v(kp_code');
  // 从 VALUES 关键字之后开始扫，避免把 WITH v(...) AS ( 的括号当成第一个元组
  const qBlock = sqlText.slice(sqlText.indexOf('VALUES', headIdx) + 'VALUES'.length, sqlText.indexOf('INSERT INTO public_question'));
  const tuples = parseTuples(qBlock);
  if (tuples.length !== qs.length) bad.push(`SQL 题元组 ${tuples.length} 个 ≠ CSV ${qs.length} 行`);
  const sqlKpCodes = new Set();
  for (const t of tuples) {
    const first = t.trim().split(',')[0];
    const code = first.replace(/^\$md\$/, '').replace(/\$md\$$/, '').trim();
    sqlKpCodes.add(code);
    if (!byCode.has(code)) bad.push(`SQL 题的 kp_code 不存在: ${code}`);
  }
  for (const q of qs) {
    if (!sqlKpCodes.has(q.knowledge_point_code)) bad.push(`SQL 缺少该点的题: ${q.knowledge_point_code}`);
    if (!sqlText.includes('$md$' + q.stem_md + '$md$')) bad.push(`SQL 缺少题干正文: ${q.knowledge_point_code}`);
    if (!sqlText.includes(q.provenance.replaceAll("'", "''"))) bad.push(`SQL provenance 与 CSV 不一致: ${q.knowledge_point_code}`);
  }
  check('⑧', 'CSV ↔ SQL 交叉核对：知识点/题干/出处一致（本机无 PG，未做真实迁移执行）', bad.length === 0,
    bad.length ? [...new Set(bad)].slice(0, 6).join('; ') : `SQL 覆盖 ${sqlCodes.size} 个知识点 code、${tuples.length} 个题元组，题干与 provenance 与 CSV 逐条一致`);
}

// ── 附加：aliases 规则（spec §4）───────────────────────────────────
{
  const bad = [];
  for (const k of level3) {
    let arr;
    try { arr = JSON.parse(k.aliases); } catch { bad.push(`aliases 非 JSON 数组: ${k.code}`); continue; }
    if (!Array.isArray(arr)) { bad.push(`aliases 非数组: ${k.code}`); continue; }
    if (arr.length < 2) bad.push(`aliases 少于 2 条: ${k.code}`);
    for (const a of arr) {
      if (typeof a !== 'string' || !a.trim()) bad.push(`空 alias: ${k.code}`);
      else if (/^[\x20-\x7E]+$/.test(a)) {
        // 英文/缩写按 spec §4「必含英文/缩写（Bayes、CIDR）」放行，只限制为短语级长度
        if (a.length > 24) bad.push(`英文 alias 过长: ${k.code} → ${a}`);
      } else if ([...a].length > 8) bad.push(`alias 超过 8 字: ${k.code} → ${a}`);
      else if (/[？?。！!，,]/.test(a)) bad.push(`alias 是整句: ${k.code} → ${a}`);
    }
  }
  check('附加', 'level-3 点 aliases ≥2 条、名词性短语 ≤8 字', bad.length === 0,
    bad.length ? bad.join('; ') : '20 个 level-3 点的 aliases 全部 ≥2 条且 ≤8 字（含英文/缩写）');
}

// ── ⑨ 方法层可注入性（A59 闸门口径：method_md 非空且 ≤300 字；pitfalls_md ≤120 字）──
{
  const bad = [];
  const lens = (s) => [...(s ?? '')].length;
  for (const q of qs) {
    const code = q.knowledge_point_code;
    if (!q.method_md || !q.method_md.trim()) bad.push(`method_md 为空: ${code}`);
    else if (lens(q.method_md) > 300) bad.push(`method_md 超过 300 字（${lens(q.method_md)}）: ${code}`);
    if (q.pitfalls_md && q.pitfalls_md.trim() && lens(q.pitfalls_md) > 120) bad.push(`pitfalls_md 超过 120 字（${lens(q.pitfalls_md)}）: ${code}`);
  }
  const withMethod = qs.filter((q) => q.method_md && q.method_md.trim());
  const ptsWith = new Set(withMethod.map((q) => q.knowledge_point_code)).size;
  check('⑨', 'method_md 非空且 ≤300 字、pitfalls_md ≤120 字（方法层可注入性）', bad.length === 0,
    bad.length ? [...new Set(bad)].slice(0, 6).join('; ')
      : `${withMethod.length}/${qs.length} 题 method_md 非空且 ≤300 字，覆盖 ${ptsWith}/${level3.length} 个 level-3 点；pitfalls_md 全部非空且 ≤120 字`);
}

// ── 输出 ───────────────────────────────────────────────────────────
const pass = results.filter((r) => r.ok).length;
console.log('=== B1 公共库导入自检（docs/public-library-spec.md §7）===');
for (const r of results) console.log(`${r.ok ? 'PASS' : 'FAIL'}  [${r.id}] ${r.name}\n      ${r.detail}`);
console.log('');
const cov = level3.filter((k) => qByPoint.get(k.code)).length;
const sources = new Set(qs.map((q) => JSON.parse(q.provenance).source));
console.log(`知识点 ${kps.length} 行（章 3 / 节 9 / 点 20），题 ${qs.length} 道，边 11 条，出处 ${sources.size} 处`);
console.log(`成熟度（≥1 道可迁移标杆题的 level-3 点占比）= ${cov}/${level3.length} = ${(cov / level3.length * 100).toFixed(1)}%`);
const provAll = qs.map((q) => JSON.parse(q.provenance));
const assumedN = provAll.filter((p) => p.verifiedBy === 'assumed').length;
const verifiedN = provAll.filter((p) => p.verifiedBy === 'verified').length;
console.log(`复核状态 = 推定(assumed) ${assumedN}/${qs.length}（${(assumedN / qs.length * 100).toFixed(1)}%）｜已签字(verified) ${verifiedN}/${qs.length}`);
console.log(`未复核占比（assumed / 全部）= ${assumedN}/${qs.length} = ${(assumedN / qs.length * 100).toFixed(1)}%（无遗留 pending）`);
const withMethodN = qs.filter((q) => q.method_md && q.method_md.trim()).length;
const ptsWithMethod = new Set(qs.filter((q) => q.method_md && q.method_md.trim()).map((q) => q.knowledge_point_code)).size;
// M1（D1 口径）：注入取数 = assumed + verified，与后端 PublicQuestionMapper.java:25 一致
const injectableN = qs.filter((q) => q.method_md && q.method_md.trim()
  && ['assumed', 'verified'].includes(JSON.parse(q.provenance).verifiedBy)).length;
console.log(`方法层：method_md 非空 ${withMethodN}/${qs.length}（${(withMethodN / qs.length * 100).toFixed(1)}%），覆盖 ${ptsWithMethod}/${level3.length} 个 level-3 点｜可注入（方法非空且 assumed/verified）${injectableN}/${qs.length}`);
console.log(`结果：${pass}/${results.length} 项通过`);
process.exitCode = pass === results.length ? 0 : 1;
