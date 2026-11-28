#!/usr/bin/env node
/**
 * M1 端到端冒烟：直接打真后端（默认 http://127.0.0.1:8080），零依赖。
 * 替代 web/scripts/smoke-mock.mjs（那份是给 mock 自己用的，见 docs/backend-questions-001.md Q1）。
 *
 * 前置：
 *   1) 数据库已起（docker compose up -d db，宿主 15432）+ 假上游已起（node demo/scripts/fake-upstream.mjs）
 *   2) 后端已起：.\mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=local
 *   3) demo/scripts/fixtures/ 下放一张真实题目截图（jpg/png）
 *
 * 用法：node demo/scripts/smoke-m1.mjs [http://127.0.0.1:8080]
 */
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const BASE = (process.argv[2] || process.env.M1_BASE || 'http://127.0.0.1:8080').replace(/\/+$/, '');
const HERE = path.dirname(fileURLToPath(import.meta.url));
const FIXTURES = path.join(HERE, 'fixtures');
const stamp = Date.now().toString(36);

let passed = 0;
const failures = [];

function ok(name, extra = '') {
  passed += 1;
  console.log(`  ✓ ${name}${extra ? ` — ${extra}` : ''}`);
}

function assert(cond, name, extra = '') {
  if (cond) {
    ok(name, extra);
    return;
  }
  failures.push(name);
  console.log(`  ✗ ${name}${extra ? ` — ${extra}` : ''}`);
}

function assertEq(actual, expected, name) {
  assert(actual === expected, name, `期望 ${JSON.stringify(expected)}，实际 ${JSON.stringify(actual)}`);
}

function findFixture() {
  if (!fs.existsSync(FIXTURES)) {
    throw new Error(`缺少目录 ${FIXTURES}`);
  }
  const file = fs
    .readdirSync(FIXTURES)
    .find((name) => /\.(jpe?g|png|webp)$/i.test(name));
  if (!file) {
    throw new Error(`请先把一张真实题目截图放进 ${FIXTURES}（jpg/png/webp）`);
  }
  return path.join(FIXTURES, file);
}

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

async function call(method, url, { token, body, headers = {}, form } = {}) {
  const init = { method, headers: { ...headers } };
  if (token) {
    init.headers.Authorization = `Bearer ${token}`;
  }
  if (form) {
    init.body = form;
  } else if (body !== undefined) {
    init.headers['Content-Type'] = 'application/json';
    init.body = JSON.stringify(body);
  }
  const res = await fetch(`${BASE}${url}`, init);
  const text = await res.text();
  let json = null;
  try {
    json = text ? JSON.parse(text) : null;
  } catch {
    json = null;
  }
  return { res, status: res.status, json, text };
}

async function readSse(res, onEvent) {
  const reader = res.body.getReader();
  const decoder = new TextDecoder();
  let buffer = '';
  for (;;) {
    const { done, value } = await reader.read();
    if (done) {
      break;
    }
    buffer += decoder.decode(value, { stream: true });
    let index = buffer.indexOf('\n\n');
    while (index >= 0) {
      const frame = buffer.slice(0, index);
      buffer = buffer.slice(index + 2);
      const event = { event: 'message', data: null };
      for (const line of frame.split('\n')) {
        if (line.startsWith('event:')) {
          event.event = line.slice(6).trim();
        } else if (line.startsWith('data:')) {
          const raw = line.slice(5).trim();
          try {
            event.data = JSON.parse(raw);
          } catch {
            event.data = raw;
          }
        }
      }
      if (frame.startsWith(':')) {
        continue;
      }
      onEvent(event);
      index = buffer.indexOf('\n\n');
    }
  }
}

async function uploadPage(token, { hint, key, source = 'UPLOAD', subject = 'MATH' } = {}) {
  const file = findFixture();
  const bytes = fs.readFileSync(file);
  const form = new FormData();
  form.append('file', new Blob([bytes], { type: 'image/jpeg' }), path.basename(file));
  form.append('source', source);
  if (subject) {
    form.append('subject', subject);
  }
  if (hint) {
    form.append('hint', hint);
  }
  const headers = {};
  if (key) {
    headers['Idempotency-Key'] = key;
  }
  return call('POST', '/api/pages', { token, form, headers });
}

async function main() {
  console.log(`\n[smoke-m1] base=${BASE}\n`);

  console.log('1) 健康检查');
  const health = await call('GET', '/actuator/health');
  assertEq(health.status, 200, 'GET /actuator/health 200');

  console.log('2) 认证（register/login/me/refresh）');
  const username = `alice${stamp}`;
  const registered = await call('POST', '/api/auth/register', {
    body: { username, password: 'glean1234', displayName: 'Alice' },
  });
  assertEq(registered.status, 201, 'POST /api/auth/register 201');
  assertEq(registered.json?.expiresIn, 7200, 'register expiresIn=7200');
  assert(typeof registered.json?.accessToken === 'string' && registered.json.accessToken.length > 20, 'register 返回 accessToken');
  const login = await call('POST', '/api/auth/login', { body: { username, password: 'glean1234' } });
  assertEq(login.status, 200, 'POST /api/auth/login 200');
  const token = login.json.accessToken;
  const me = await call('GET', '/api/auth/me', { token });
  assertEq(me.status, 200, 'GET /api/auth/me 200');
  assertEq(me.json?.username, username, 'me.username 与注册一致');
  const meAnonymous = await call('GET', '/api/auth/me');
  assertEq(meAnonymous.status, 401, '未登录 GET /api/auth/me 401');
  assertEq(meAnonymous.json?.code, 'GLEAN-1001', '未登录错误码 GLEAN-1001');
  const badLogin = await call('POST', '/api/auth/login', { body: { username, password: 'wrong-password' } });
  assertEq(badLogin.json?.code, 'GLEAN-1003', '密码错误 GLEAN-1003');
  const refreshed = await call('POST', '/api/auth/refresh', { body: { refreshToken: login.json.refreshToken } });
  assertEq(refreshed.status, 200, 'POST /api/auth/refresh 200');
  assert(refreshed.json?.refreshToken !== login.json.refreshToken, 'refresh 轮换出新 refreshToken');

  console.log('3) 建页（3 题）+ 幂等重放');
  const key = `smoke-${stamp}`;
  const created = await uploadPage(token, { key });
  assertEq(created.status, 201, 'POST /api/pages 201');
  const pageId = created.json?.pageId;
  assertEq(created.json?.questionCount, 3, 'questionCount=3');
  assertEq(created.json?.status, 'parsed', 'status=parsed');
  assertEq(created.json?.detectNote, null, 'detectNote=null');
  assertEq(created.json?.replayed, false, '首次 replayed=false');
  assert(
    JSON.stringify(created.json?.questions?.map((q) => q.orderIndex)) === '[0,1,2]',
    'questions orderIndex 0/1/2',
    JSON.stringify(created.json?.questions?.map((q) => q.orderIndex)),
  );
  const questionId = created.json.questions[0].id;

  const replay = await uploadPage(token, { key });
  assertEq(replay.status, 201, '同 Idempotency-Key 重放 201');
  assertEq(replay.json?.replayed, true, '重放 replayed=true');
  assertEq(replay.json?.pageId, pageId, '重放复用同一 pageId');

  console.log('4) 取页面 / 取题目');
  const page = await call('GET', `/api/pages/${pageId}`, { token });
  assertEq(page.status, 200, 'GET /api/pages/{id} 200');
  assert(!('replayed' in (page.json ?? {})), 'GET 页不含 replayed 键');
  assertEq(page.json?.questionCount, 3, 'GET 页 questionCount=3');

  const question = await call('GET', `/api/questions/${questionId}`, { token });
  assertEq(question.status, 200, 'GET /api/questions/{id} 200');
  const expectedKeys = [
    'id', 'pageId', 'orderIndex', 'subject', 'stemMd', 'stemBlocks', 'solveState',
    'errorMessage', 'createSource', 'mergedFrom', 'latestSessionId', 'sedimentId', 'createdAt',
  ];
  assert(
    expectedKeys.every((k) => k in (question.json ?? {})),
    '题目详情键齐全',
    expectedKeys.filter((k) => !(k in (question.json ?? {}))).join(','),
  );
  assertEq(question.json?.createSource, 'AUTO_SPLIT', 'createSource=AUTO_SPLIT');
  assertEq(question.json?.solveState, 'pending', 'solveState=pending');

  console.log('5) 文件端点');
  const file = await call('GET', `/api/files/page/${pageId}`, { token });
  assertEq(file.status, 200, 'GET /api/files/page/{id} 200');
  // 契约只规定两条指令（private + max-age=86400），不规定顺序；Spring 实际输出 "max-age=86400, private"。
  const cc = (file.res.headers.get('cache-control') || '').toLowerCase();
  assert(cc.includes('private') && cc.includes('max-age=86400'), 'files Cache-Control=private+max-age=86400', cc);
  assertEq(file.res.headers.get('content-type'), 'image/jpeg', 'files Content-Type=image/jpeg');
  const fileAnon = await call('GET', `/api/files/page/${pageId}`);
  assertEq(fileAnon.status, 401, '未登录取文件 401');

  const anonQuestions = await call('GET', `/api/questions/${questionId}`);
  assertEq(anonQuestions.status, 401, '未登录 GET /api/questions/{id} 401');

  console.log('6) 越权访问');
  const bobName = `bob${stamp}`;
  const bob = await call('POST', '/api/auth/register', {
    body: { username: bobName, password: 'glean1234', displayName: 'Bob' },
  });
  const foreign = await call('GET', `/api/questions/${questionId}`, { token: bob.json.accessToken });
  assertEq(foreign.status, 403, '他人题目 403');
  assertEq(foreign.json?.code, 'GLEAN-1006', '他人题目 GLEAN-1006');

  console.log('7) SSE 求解（事件序 + usage + jobId）');
  const solveRes = await fetch(`${BASE}/api/questions/${questionId}/solve`, {
    method: 'POST',
    headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
    body: JSON.stringify({ subject: 'MATH', style: 'step_by_step' }),
  });
  assertEq(solveRes.status, 200, 'POST solve 200');
  assert(
    (solveRes.headers.get('content-type') || '').startsWith('text/event-stream'),
    'solve Content-Type=text/event-stream',
  );
  assertEq(solveRes.headers.get('x-accel-buffering'), 'no', 'solve X-Accel-Buffering=no');
  const events = [];
  await readSse(solveRes, (event) => events.push(event));
  const names = events.map((e) => e.event);
  assertEq(names[0], 'meta', 'SSE 首帧 meta');
  assertEq(events[0].data?.intent, 'NEW_SOLVE', 'meta.intent=NEW_SOLVE');
  assertEq(names[1], 'status', 'SSE 第二帧 status');
  assertEq(events[1].data?.stage, 'retrieving', 'status.stage=retrieving');
  const stages = events.filter((e) => e.event === 'status').map((e) => e.data?.stage);
  assertEq(stages.join(','), 'retrieving,solving,selfcheck', 'status 阶段序 retrieving→solving→selfcheck');
  const deltas = events.filter((e) => e.event === 'delta');
  assert(deltas.length >= 2, 'delta 至少 2 帧', `${deltas.length} 帧`);
  const answer = deltas.map((e) => e.data?.text ?? '').join('');
  assert(answer.includes('## 分步解析'), 'delta 拼起来含分步解析');
  assert(answer.includes('[公共题#12]'), 'delta 原样保留来源标记 [公共题#12]');
  const done = events[events.length - 1];
  assertEq(done.event, 'done', 'SSE 末帧 done');
  assert(typeof done.data?.usage?.tokensIn === 'number' && done.data.usage.tokensIn > 0, 'done.usage.tokensIn 有值');
  assert(typeof done.data?.usage?.tokensOut === 'number' && done.data.usage.tokensOut > 0, 'done.usage.tokensOut 有值');
  const jobId = done.data?.jobId;
  assert(typeof jobId === 'number', 'done.jobId 是数字');

  const solved = await call('GET', `/api/questions/${questionId}`, { token });
  assertEq(solved.json?.solveState, 'done', '求解后 solveState=done');
  assert(typeof solved.json?.latestSessionId === 'number', 'latestSessionId 已回填');

  console.log('8) GET /api/jobs/{id}');
  // M2 起 job 是真异步任务（queued→running→done），按契约轮询到终态再断言
  let job = await call('GET', `/api/jobs/${jobId}`, { token });
  for (let i = 0; i < 40 && !['done', 'failed'].includes(job.json?.status); i += 1) {
    await sleep(500);
    job = await call('GET', `/api/jobs/${jobId}`, { token });
  }
  assertEq(job.status, 200, 'GET /api/jobs/{id} 200');
  const jobKeys = ['id', 'type', 'status', 'result', 'errorMessage', 'attempts', 'createdAt', 'finishedAt'];
  assert(
    jobKeys.every((k) => k in (job.json ?? {})),
    'job 响应键齐全',
    jobKeys.filter((k) => !(k in (job.json ?? {}))).join(','),
  );
  assertEq(job.json?.status, 'done', 'job.status=done');
  const jobMissing = await call('GET', `/api/jobs/99999`, { token });
  assertEq(jobMissing.status, 404, '不存在的 job 404');
  assertEq(jobMissing.json?.code, 'GLEAN-2006', '不存在的 job GLEAN-2006');
  const jobForeign = await call('GET', `/api/jobs/${jobId}`, { token: bob.json.accessToken });
  assertEq(jobForeign.json?.code, 'GLEAN-1006', '他人 job GLEAN-1006');

  console.log('9) 已解答题再求解 → GLEAN-3002');
  const again = await call('POST', `/api/questions/${questionId}/solve`, {
    token,
    body: { subject: 'MATH', style: 'step_by_step' },
  });
  assertEq(again.status, 409, '已 done 题目再求解 409');
  assertEq(again.json?.code, 'GLEAN-3002', '已 done 题目 GLEAN-3002');

  console.log('10) 并发第二个求解 → GLEAN-3003');
  const otherQuestionId = created.json.questions[1].id;
  const controller = new AbortController();
  const first = await fetch(`${BASE}/api/questions/${otherQuestionId}/solve`, {
    method: 'POST',
    headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
    body: JSON.stringify({ subject: 'MATH', style: 'step_by_step' }),
    signal: controller.signal,
  });
  assertEq(first.status, 200, '并发测试第一路求解 200');
  const reader = first.body.getReader();
  await reader.read();
  const second = await call('POST', `/api/questions/${created.json.questions[2].id}/solve`, {
    token,
    body: { subject: 'MATH', style: 'step_by_step' },
  });
  assertEq(second.status, 429, '并发第二路 429');
  assertEq(second.json?.code, 'GLEAN-3003', '并发第二路 GLEAN-3003');
  assert(typeof second.json?.details?.retryAfter === 'number', 'details.retryAfter 是数字');
  assert((second.res.headers.get('retry-after') || '').length > 0, '带 Retry-After 头');
  controller.abort();
  await new Promise((r) => setTimeout(r, 800));
  const afterAbort = await call('GET', `/api/questions/${otherQuestionId}`, { token });
  assertEq(afterAbort.json?.solveState, 'failed', '断流后 solveState 与实际一致（failed）');

  console.log('11) 0 题软降级 + 页级 crop 补题（验收 ⑥）');
  const emptyPage = await uploadPage(token, { hint: '__empty', key: `smoke-empty-${stamp}` });
  assertEq(emptyPage.status, 201, '0 题页仍 201');
  assertEq(emptyPage.json?.status, 'needs_review', '0 题页 status=needs_review');
  assertEq(emptyPage.json?.questionCount, 0, '0 题页 questionCount=0');
  assertEq(emptyPage.json?.detectNote, '未识别到题目', '0 题页 detectNote=未识别到题目');
  const cropRes = await call('POST', `/api/pages/${emptyPage.json.pageId}/crop`, {
    token,
    body: { box: { x: 0.1, y: 0.1, w: 0.8, h: 0.2 } },
  });
  assertEq(cropRes.status, 201, 'POST /api/pages/{id}/crop 201');
  assertEq(cropRes.json?.question?.createSource, 'MANUAL_CROP', 'crop 出的题 createSource=MANUAL_CROP');
  assertEq(cropRes.json?.question?.orderIndex, 0, 'crop 首题 orderIndex=0');
  const emptyAfter = await call('GET', `/api/pages/${emptyPage.json.pageId}`, { token });
  assertEq(emptyAfter.json?.status, 'parsed', '补充首题后页 status 转 parsed');
  assertEq(emptyAfter.json?.questionCount, 1, '补充首题后 questionCount=1');

  console.log('12) 超 10 题软降级');
  const tooMany = await uploadPage(token, { hint: '__toomany', key: `smoke-many-${stamp}` });
  assertEq(tooMany.status, 201, '超 10 题仍 201');
  assertEq(tooMany.json?.questionCount, 10, '只保留前 10 题');
  assertEq(tooMany.json?.status, 'needs_review', '超 10 题 status=needs_review');
  const note = tooMany.json?.detectNote ?? '';
  assert(
    note === '已识别 12 题，超过 10 题上限，请框选前 10 题'
      || note === '已识别 10 题以上，超过 10 题上限，请框选前 10 题',
    'detectNote 文案符合 §7.2.1',
    note,
  );

  console.log('13) 合并两题');
  const three = await uploadPage(token, { key: `smoke-merge-${stamp}` });
  const ids = three.json.questions.map((q) => q.id);
  const merged = await call('POST', `/api/pages/${three.json.pageId}/questions/merge`, {
    token,
    body: { questionIds: [ids[0], ids[1]], strategy: 'concat', keepOrder: true },
  });
  assertEq(merged.status, 200, 'merge 200');
  assert(Array.isArray(merged.json?.removedIds) && merged.json.removedIds.length === 2, 'merge 返回 removedIds 2 条');
  assertEq(merged.json?.question?.createSource, 'MANUAL_SPLIT', 'merge 产物 createSource=MANUAL_SPLIT');
  assert(Array.isArray(merged.json?.question?.mergedFrom) && merged.json.question.mergedFrom.length === 2, 'mergedFrom 保留原题 id');

  console.log('14) 重新拆题（reparse）');
  const reparsed = await call('POST', `/api/pages/${three.json.pageId}/reparse`, {
    token,
    body: { keepExisting: false },
  });
  assertEq(reparsed.status, 200, 'reparse 200');
  assert(typeof reparsed.json?.questionCount === 'number', 'reparse 返回页结构');

  console.log(`\n[smoke-m1] 通过 ${passed} 条，失败 ${failures.length} 条`);
  if (failures.length > 0) {
    console.log('失败项：');
    for (const name of failures) {
      console.log(`  - ${name}`);
    }
    process.exitCode = 1;
  }
}

main().catch((error) => {
  console.error(`\n[smoke-m1] 执行失败：${error.message}`);
  process.exitCode = 1;
});
