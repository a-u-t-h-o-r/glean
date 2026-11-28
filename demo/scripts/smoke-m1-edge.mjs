// Glean M1 边界与负面路径验收（需先起 demo/scripts/fake-upstream.mjs，它提供 __badjson / __fail500 等失败模式）
// 覆盖 smoke-m1.mjs 没覆盖的：第三种 detectNote 文案、reparse 2004、files 过期 2001+expired、
// 非图片 2001、超大 2002、页不存在 2006、他人页 1006、建页限流 9004。
// 用法：node demo/scripts/smoke-m1-edge.mjs   （图片取自 demo/scripts/fixtures/）
import fs from 'node:fs';
import path from 'node:path';

const BASE = process.env.MOCK_BASE || 'http://127.0.0.1:8080';
const HERE = path.dirname(new URL(import.meta.url).pathname.replace(/^\/([A-Za-z]:)/, '$1'));
const FIXTURES = path.join(HERE, 'fixtures');
const IMG = path.join(
  FIXTURES,
  fs.readdirSync(FIXTURES).find((name) => /\.(jpe?g|png|webp)$/i.test(name)) ?? '',
);
if (!IMG || !fs.existsSync(IMG)) {
  throw new Error(`请先把一张真实题目截图放进 ${FIXTURES}（jpg/png/webp）`);
}

const results = [];
function check(name, ok, detail = '') {
  results.push({ name, ok, detail });
  console.log(`${ok ? '  ✓' : '  ✗'} ${name}${detail ? ` — ${detail}` : ''}`);
}

async function api(method, url, { token, body, raw, headers = {} } = {}) {
  const h = { ...headers };
  if (token) h.Authorization = `Bearer ${token}`;
  if (body !== undefined) h['Content-Type'] = 'application/json';
  const res = await fetch(BASE + url, {
    method,
    headers: h,
    body: raw !== undefined ? raw : body !== undefined ? JSON.stringify(body) : undefined,
  });
  const text = await res.text();
  let json = null;
  try {
    json = JSON.parse(text);
  } catch {
    /* 二进制或空 */
  }
  return { status: res.status, headers: res.headers, json, text, res };
}

async function register(suffix) {
  const username = `edge_${suffix}_${Date.now().toString(36)}`;
  const r = await api('POST', '/api/auth/register', {
    body: { username, password: 'glean1234', displayName: suffix },
  });
  return r.json;
}

function pageForm(hint, bytes = fs.readFileSync(IMG), filename = 'q.jpg') {
  const form = new FormData();
  form.append('file', new Blob([bytes], { type: 'image/jpeg' }), filename);
  form.append('source', 'UPLOAD');
  if (hint) form.append('hint', hint);
  return form;
}

async function main() {
  const alice = await register('alice');
  const bob = await register('bob');

  // 1) 上游返回非 JSON → 软降级：detectNote 第三条文案
  const badJson = await api('POST', '/api/pages', {
    token: alice.accessToken,
    raw: pageForm('__badjson'),
    headers: { 'Idempotency-Key': `edge-badjson-${Date.now()}` },
  });
  check('上游非 JSON → 仍 201', badJson.status === 201, `实际 ${badJson.status}`);
  check(
    '上游非 JSON → status=needs_review',
    badJson.json?.status === 'needs_review',
    String(badJson.json?.status),
  );
  check(
    '上游非 JSON → detectNote=解析服务暂不可用…',
    badJson.json?.detectNote === '解析服务暂不可用，请手动框选或重新拆题',
    String(badJson.json?.detectNote),
  );
  check('上游非 JSON → questionCount=0', badJson.json?.questionCount === 0, String(badJson.json?.questionCount));

  // 2) 对同一页 reparse（仍非 JSON）→ 422 GLEAN-2004 + details.suggest
  const reparse = await api('POST', `/api/pages/${badJson.json.pageId}/reparse`, {
    token: alice.accessToken,
    body: { hint: '__badjson', keepExisting: false },
  });
  check('reparse 仍失败 → 422', reparse.status === 422, `实际 ${reparse.status}`);
  check('reparse 仍失败 → GLEAN-2004', reparse.json?.code === 'GLEAN-2004', String(reparse.json?.code));
  check('reparse 仍失败 → 有 details.suggest', typeof reparse.json?.details?.suggest === 'string', String(reparse.json?.details?.suggest));

  // 3) 上游 500 → 同样软降级（不吐 5xx）
  const fail = await api('POST', '/api/pages', {
    token: alice.accessToken,
    raw: pageForm('__fail500'),
    headers: { 'Idempotency-Key': `edge-fail-${Date.now()}` },
  });
  check('上游 500 → 仍 201 软降级', fail.status === 201 && fail.json?.status === 'needs_review', `${fail.status}/${fail.json?.status}`);

  // 4) 非图片（GIF 头）→ 2001
  const gif = Buffer.from('GIF89a' + '\u0000'.repeat(64), 'binary');
  const badFile = await api('POST', '/api/pages', {
    token: alice.accessToken,
    raw: pageForm(null, gif, 'a.gif'),
    headers: { 'Idempotency-Key': `edge-gif-${Date.now()}` },
  });
  check('GIF 上传 → 400', badFile.status === 400, `实际 ${badFile.status}`);
  check('GIF 上传 → GLEAN-2001', badFile.json?.code === 'GLEAN-2001', String(badFile.json?.code));

  // 5) 超大（>10MB）→ 2002 413
  const big = Buffer.concat([fs.readFileSync(IMG), Buffer.alloc(11 * 1024 * 1024)]);
  const tooBig = await api('POST', '/api/pages', {
    token: alice.accessToken,
    raw: pageForm(null, big),
    headers: { 'Idempotency-Key': `edge-big-${Date.now()}` },
  });
  check('超大图 → 413', tooBig.status === 413, `实际 ${tooBig.status}`);
  check('超大图 → GLEAN-2002', tooBig.json?.code === 'GLEAN-2002', String(tooBig.json?.code));

  // 6) 页不存在 2006 / 他人页 1006
  const missing = await api('GET', '/api/pages/99999999', { token: alice.accessToken });
  check('不存在页 → 404', missing.status === 404, `实际 ${missing.status}`);
  check('不存在页 → GLEAN-2006', missing.json?.code === 'GLEAN-2006', String(missing.json?.code));

  const okPage = await api('POST', '/api/pages', {
    token: alice.accessToken,
    raw: pageForm(),
    headers: { 'Idempotency-Key': `edge-ok-${Date.now()}` },
  });
  const foreign = await api('GET', `/api/pages/${okPage.json.pageId}`, { token: bob.accessToken });
  check('他人页 → 403', foreign.status === 403, `实际 ${foreign.status}`);
  check('他人页 → GLEAN-1006', foreign.json?.code === 'GLEAN-1006', String(foreign.json?.code));

  // 7) 原图被清理（删文件）→ 2001 + details.expired=true
  const rel = okPage.json.pageId;
  const month = new Date().toISOString().slice(0, 7).replace('-', '');
  const candidates = [
    path.join(HERE, '..', 'data', 'upload', month, `${rel}.jpg`),
    path.join(HERE, '..', 'data', 'upload', `${month}`, `${rel}.jpg`),
  ];
  const target = candidates.find((p) => fs.existsSync(p));
  if (target) {
    fs.unlinkSync(target);
    const expired = await api('GET', `/api/files/page/${rel}`, { token: alice.accessToken });
    check('原图已删 → 400', expired.status === 400, `实际 ${expired.status}`);
    check('原图已删 → GLEAN-2001', expired.json?.code === 'GLEAN-2001', String(expired.json?.code));
    check('原图已删 → details.expired=true', expired.json?.details?.expired === true, String(expired.json?.details?.expired));
  } else {
    check('原图已删 → 找到落盘文件', false, `未在 ${candidates.join(' | ')} 找到`);
  }

  // 8) 建页限流 10 次/分钟/用户 → 9004 + Retry-After（这条会耗尽该用户额度，放最后）
  const carol = await register('carol');
  let limited = null;
  for (let i = 0; i < 11; i += 1) {
    const r = await api('POST', '/api/pages', {
      token: carol.accessToken,
      raw: pageForm(),
      headers: { 'Idempotency-Key': `edge-limit-${Date.now()}-${i}` },
    });
    if (r.status === 429) {
      limited = r;
      break;
    }
  }
  check('建页第 11 次 → 429', limited?.status === 429, `实际 ${limited?.status ?? '未限流'}`);
  check('建页限流 → GLEAN-9004', limited?.json?.code === 'GLEAN-9004', String(limited?.json?.code));
  check('建页限流 → 带 Retry-After 头', !!limited?.headers?.get('retry-after'), String(limited?.headers?.get('retry-after')));

  // 9) 契约 v1.5：POST /api/pages 的 Idempotency-Key 必带（缺失/空串 → 9001 + details.fields）
  const dave = await register('dave');
  const noKey = await api('POST', '/api/pages', { token: dave.accessToken, raw: pageForm() });
  check('建页缺 Idempotency-Key → 400', noKey.status === 400, `实际 ${noKey.status}`);
  check('建页缺 Idempotency-Key → GLEAN-9001', noKey.json?.code === 'GLEAN-9001', String(noKey.json?.code));
  check(
    '建页缺 Idempotency-Key → details.fields 指出该头',
    noKey.json?.details?.fields?.['Idempotency-Key'] === '该请求头必填',
    JSON.stringify(noKey.json?.details ?? null),
  );
  const blankKey = await api('POST', '/api/pages', {
    token: dave.accessToken,
    raw: pageForm(),
    headers: { 'Idempotency-Key': '   ' },
  });
  check('建页空串 Idempotency-Key → GLEAN-9001', blankKey.json?.code === 'GLEAN-9001', String(blankKey.json?.code));
  const withKey = await api('POST', '/api/pages', {
    token: dave.accessToken,
    raw: pageForm(),
    headers: { 'Idempotency-Key': `edge-key-${Date.now()}` },
  });
  check('建页带 Idempotency-Key → 仍 201', withKey.status === 201, `实际 ${withKey.status}`);

  const passed = results.filter((r) => r.ok).length;
  const failed = results.filter((r) => !r.ok);
  console.log(`\n[smoke-m1-edge] 通过 ${passed} 条，失败 ${failed.length} 条`);
  if (failed.length) {
    console.log('失败项：');
    for (const f of failed) console.log(`  - ${f.name} ${f.detail}`);
    process.exitCode = 1;
  }
}

main().catch((e) => {
  console.error('[smoke-m1-edge] 执行失败：', e);
  process.exitCode = 1;
});
