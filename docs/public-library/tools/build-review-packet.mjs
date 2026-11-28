// 生成复核包 docs/public-library/review-packet.md（严格按 docs/public-library-review-workflow.md §3）
// 用法：node docs/public-library/tools/build-review-packet.mjs
// 边界：只读 CSV；不改题干/答案/出处；不预勾；不写 SQL；40 条一条不少、题号与 CSV 行序一致。
import { readFileSync, writeFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const HERE = dirname(fileURLToPath(import.meta.url));
const OUT = resolve(HERE, '..');                        // docs/public-library
const REPO = resolve(HERE, '..', '..', '..');           // 仓库根

// ── CSV 解析（RFC4180，与 verify.mjs 同规则）───────────────────────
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

const kps = parseCsv(readFileSync(resolve(OUT, 'knowledge_points.csv'), 'utf8'));
const qs = parseCsv(readFileSync(resolve(OUT, 'public_questions.csv'), 'utf8'));
const kpBy = new Map(kps.map((k) => [k.code, k]));

// 题号绑定 CSV 行序（Q-01 起，与 README §4 待复核表一致）
const items = qs.map((q, i) => ({
  no: 'Q-' + String(i + 1).padStart(2, '0'),
  row: 2 + i,                       // CSV 里的物理行号（表头占第 1 行）
  point: q.knowledge_point_code,
  name: kpBy.get(q.knowledge_point_code)?.name ?? '（未知知识点）',
  stem: q.stem_md,
  answer: q.answer,
  prov: JSON.parse(q.provenance),
  difficulty: q.difficulty,
}));

// 分组：按 knowledge_points.csv 里 level-3 点的出现顺序（= 章→节→点，即教材顺序），
// 不按 code 字典序——字典序会把 LIMIT 排到 INT 之后，与先修顺序相反。
const groups = [];
for (const k of kps.filter((kp) => kp.level === '3')) {
  const list = items.filter((it) => it.point === k.code);
  if (list.length) groups.push({ code: k.code, name: k.name, list });
}

// ── 统计（包首部）─────────────────────────────────────────────────
const countByOrigin = { book: 0, web: 0, none: 0 };
for (const it of items) {
  if (it.prov.url) countByOrigin.web++;
  else if (it.prov.source) countByOrigin.book++;
  else countByOrigin.none++;
}
const noUrl = items.filter((it) => !it.prov.url).length;
const noPage = items.filter((it) => it.prov.page === null || it.prov.page === '' || it.prov.page === 'null').length;
const crossSection = items.filter((it) => it.prov.source.includes('；'));
const yearNull = items.filter((it) => it.prov.year === null || it.prov.year === '' || it.prov.year === 'null').length;

// ── 排序规则冲突检测：§3 要求组内按 stem_md 排序，§6 要求题号与 CSV 一致 ──
const orderConflicts = [];
for (const g of groups) {
  const byCsv = g.list.map((it) => it.stem);
  const byStem = [...byCsv].sort();
  if (JSON.stringify(byCsv) !== JSON.stringify(byStem)) orderConflicts.push(g.code);
}

// ── 生成正文 ─────────────────────────────────────────────────────
const L = [];
const dash = (v) => (v === null || v === undefined || v === '' || v === 'null' ? '—' : String(v));

L.push('# 公共库复核包（review-packet）');
L.push('');
L.push('> 生成方式：`node docs/public-library/tools/build-review-packet.mjs`，**只读** `docs/public-library/public_questions.csv`。');
L.push('> 格式依据：`docs/public-library-review-workflow.md` §3。题号与 CSV 行序一一对应（`Q-01` = 表头下第 1 行）。');
L.push('> 本包**不预勾、不建议、不含解法**；勾选由所有者逐条完成，回写按 workflow §4 执行。');
L.push('');
L.push(`## 首部｜规模与出处构成`);
L.push('');
L.push(`- 总题数：**${items.length}** 条（${groups.length} 个 level-3 知识点，每题 1 块，无合并、无删减）`);
L.push(`- 出处类型计数：**教材 ${countByOrigin.book}** 条 ／ **网上 ${countByOrigin.web}** 条 ／ **无出处 ${countByOrigin.none}** 条`);
L.push(`- 本轮只需勾 ${items.length} 行（每行三选一），预计 **20–30 分钟**`);
L.push('');
L.push('**包内客观事实（供勾选时判断「出处敢不敢署名」，不是结论）**');
L.push('');
L.push('| 事实 | 计数 | 涉及 |');
L.push('| --- | --- | --- |');
L.push(`| \`provenance.url\` 为 null | ${noUrl}/${items.length} | 全部条目；无一条带可点开的链接 |`);
L.push(`| \`provenance.page\` 为 null | ${noPage}/${items.length} | 全部条目；无一条给到页码 |`);
L.push(`| \`provenance.year\` 为 null | ${yearNull}/${items.length} | 线代、概率两本教材未核到版次（高数为 2014） |`);
L.push(`| 出处写成「两节并列」（source 内含「；」） | ${crossSection.length}/${items.length} | ${crossSection.map((it) => it.no).join('、')} |`);
L.push('');
L.push('**排序说明（§3 与 §6 在本数据上有一处冲突，此处如实标注）**');
L.push('');
L.push('- 分组顺序 = `knowledge_points.csv` 中 level-3 点的出现顺序（章 → 节 → 点，即教材先修顺序；**未**按 `code` 字典序，字典序会把 LIMIT 排到 INT 之后）。');
L.push('- 组内顺序 = CSV 行序；因此全包题号 `Q-01` → `Q-40` 连续升序，满足 §6「题号顺序与 CSV 一致」。');
L.push('- §3 另要求「组内按 `stem_md` 顺序」，这一条与本包采用的 CSV 行序在下列组里不一致——若按 `stem_md` 重排，这些组的块会互换先后，题号将不再连续。');
const conflictList = orderConflicts.length ? orderConflicts.map((c) => '`' + c + '`').join('、') : '无';
L.push('- 与之冲突的组共 ' + orderConflicts.length + ' 个：' + conflictList + '——这些组内按「stem_md 排序」会改变块的先后，需流程所有者裁定按哪条；本包未擅自重排。');
L.push('');
L.push('---');
L.push('');

for (const g of groups) {
  L.push(`## ${g.code} ｜ ${g.name}`);
  L.push('');
  for (const it of g.list) {
    L.push(`### ${it.no} ｜ ${g.code} ｜ ${g.name}`);
    L.push(`- 题干：${it.stem}`);
    L.push(`- 答案：${it.answer}`);
    L.push(`- 出处：${it.prov.source}｜页 ${dash(it.prov.page)}｜年 ${dash(it.prov.year)}｜${it.prov.url ? it.prov.url : '无'}`);
    L.push('- 勾选：☐ 通过　☐ 存疑　☐ 不通过');
    L.push('- 备注：____（存疑/不通过必填一句）');
    L.push('');
  }
}

L.push('---');
L.push('');
L.push('## 尾部｜自查与出处速览');
L.push('');
L.push(`- 块数：${groups.reduce((n, g) => n + g.list.length, 0)}（应等于 CSV 行数 ${qs.length}）`);
L.push(`- 题号连续性：${items[0].no} → ${items[items.length - 1].no}，共 ${items.length} 个，无跳号`);
L.push(`- 生成脚本会在写盘前断言上面两条，并逐条比对包内题干/答案与 CSV 完全一致；任何一条不符则不写文件。`);
L.push('');
L.push('出处分布（60 秒速览，帮助决定勾选顺序；不含任何建议）');
L.push('');
L.push('| 出处（教材 + 章节） | 条目 |');
L.push('| --- | --- |');
const bySource = new Map();
for (const it of items) {
  if (!bySource.has(it.prov.source)) bySource.set(it.prov.source, []);
  bySource.get(it.prov.source).push(it.no);
}
for (const [src, nos] of bySource) L.push(`| ${src} | ${nos.join('、')} |`);
L.push('');

// ── 写盘前断言 ────────────────────────────────────────────────────
const body = L.join('\n');
const blockCount = (body.match(/^### Q-\d{2} ｜ /gm) ?? []).length;
if (blockCount !== qs.length) throw new Error(`块数 ${blockCount} ≠ CSV ${qs.length}`);
for (const it of items) {
  if (!body.includes(`- 题干：${it.stem}\n`)) throw new Error(`${it.no} 题干与 CSV 不一致`);
  if (!body.includes(`- 答案：${it.answer}\n`)) throw new Error(`${it.no} 答案与 CSV 不一致`);
  if (!body.includes(`- 出处：${it.prov.source}｜`)) throw new Error(`${it.no} 出处与 CSV 不一致`);
}
const emitted = groups.flatMap((g) => g.list);
if (emitted.map((it) => it.no).join(',') !== items.map((it) => it.no).join(','))
  throw new Error('块发出顺序与 CSV 行序不一致（题号将出现跳序）');
const nos = items.map((it) => it.no);
for (let i = 0; i < nos.length; i++) if (nos[i] !== 'Q-' + String(i + 1).padStart(2, '0')) throw new Error('题号不连续');

writeFileSync(resolve(OUT, 'review-packet.md'), body, 'utf8');
console.log('[packet] 题数 =', items.length, '｜分组 =', groups.length);
console.log('[packet] 出处：教材', countByOrigin.book, '/ 网上', countByOrigin.web, '/ 无出处', countByOrigin.none);
console.log('[packet] url=null', noUrl, '｜page=null', noPage, '｜year=null', yearNull, '｜两节并列', crossSection.length);
console.log('[packet] 排序规则冲突组 =', orderConflicts.length, orderConflicts.join(','));
console.log('[packet] 写入 =', resolve(OUT, 'review-packet.md'));
