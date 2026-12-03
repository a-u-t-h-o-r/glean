#!/usr/bin/env node
/**
 * 本地假上游（answers-001 §7 的 Q2 口径）：OpenAI 兼容，零依赖。
 * 用途：M1 没有真实 API Key 时让端到端跑通；生产配置不得出现任何 mock 分支，
 * 只是把 glean.ai.*.base-url 指向 http://127.0.0.1:8000/v1（见 application-local.yml）。
 *
 *   POST /v1/chat/completions   视觉分支（含 image_url）返回固定拆题 JSON；否则流式返回解法 Markdown
 *   POST /v1/embeddings         返回 1024 维常量向量
 *
 * 拆题模式（M1 验收需要）：请求文本里出现 __empty → 0 题；__toomany → 12 题；__badjson → 非 JSON 正文；__fail500 → 上游 500；__hang → 不响应；否则 3 题。
 * 启动：node demo/scripts/fake-upstream.mjs [--port 8000]
 */
import http from 'node:http';

const portArgIndex = process.argv.indexOf('--port');
const PORT = Number(portArgIndex > 0 ? process.argv[portArgIndex + 1] : process.env.FAKE_UPSTREAM_PORT || 8000);
const MODEL = 'fake-model';
const USAGE = { prompt_tokens: 128, completion_tokens: 64, total_tokens: 192 };

const QUESTION_TEMPLATES = [
  { stemMd: '求 $\\lim_{x\\to 0}\\frac{\\sin 3x}{x}$ 的值。', subject: 'MATH' },
  { stemMd: '已知 $a_n = 2n+1$，求前 $n$ 项和 $S_n$。', subject: 'MATH' },
  { stemMd: '在 $\\triangle ABC$ 中，$a=3,\\ b=4,\\ \\angle C=60^\\circ$，求边 $c$。', subject: 'MATH' },
];

// A62：可解性复核（SolvabilityChecker 的非流式调用）必须返回判定 JSON，否则第五行永不出现。
// FAKE_SOLVABLE=true 时判为「题面足够」（闸门追加 solvability=fail，用于验收 fail 分支）；
// 缺省判为「题面确实不足」（走 D2=B：题目 solveState=invalid、不入库）。
const SOLVABILITY_JSON = JSON.stringify({
  solvable: process.env.FAKE_SOLVABLE === 'true',
  reason: process.env.FAKE_SOLVABLE === 'true'
    ? '复核认为题面条件已足够，解答不应声称条件不足（测试替身）'
    : '复核确认题面条件确实不足：五种方向均无法推进（测试替身）',
  triedApproaches: ['构造辅助函数 $e^{-x}(f(x)+x+1)$ 失败', '罗尔定理端点不等值', '单调性无法保证', '放缩无界', '反证法无反例'],
});
// A62：FAKE_SOLVE_ESCAPE=1 时让 P2 正文声称条件不足，从而触发复核链路
const SOLVE_ANSWER_ESCAPE = [
  '这题条件不足，无法确定 $\\xi$ 的存在性。',
  '',
  '## 分步解析',
  '',
  '### 第一步：尝试构造辅助函数',
  '',
  '设 $F(x)=e^{-x}(f(x)+x+1)$，但题面未给出 $f(0)$ 的符号，无法判断端点等值。',
  '',
  '## 涉及的考点',
  '',
  '- 辅助函数构造',
  '',
  '## 最终答案',
  '',
  '**需要补充条件，当前题面无解**',
  '',
  '## 来源',
  '',
  '- [我的沉淀#7] 同类题经验',
].join('\n');

// M2：P4 沉淀抽取（非视觉、非流式）必须返回 JSON 草稿，否则沉淀任务会降级失败
const SEDIMENT_JSON = JSON.stringify({
  stemMd: '求 $\\lim_{x\\to 0}\\frac{\\sin x}{x}$',
  // A80：FAKE_NO_SOLUTION_CLAIM=1 时结论段声称「无解」，供 noSolutionClaim 走 fail 路径
  solutionMd: process.env.FAKE_NO_SOLUTION_CLAIM === '1'
    ? '## 分步解析\n\n先按定义域、可导性与端点条件逐项核对；试过罗尔定理、拉格朗日中值定理与构造辅助函数三条路径，' +
      '均无法同时满足题面给出的等值条件。再核对题面是否漏抄条件，把端点代入后与积分约束互相矛盾，' +
      '两条线索都指向题面本身不自洽。\n\n## 涉及的考点\n- 罗尔定理\n\n' +
      '## 最终答案\n\n在给定条件下本题无解，题面条件自相矛盾。'
    : '先观察题型：分子分母同时趋于 0，属于 $\\frac{0}{0}$ 型未定式，可凑成重要极限。' +
    '令 $t=\\sin x$，则当 $x\\to 0$ 时 $t\\to 0$，原式化为 $\\lim_{t\\to 0}\\frac{t}{x}$；' +
    '由 $\\sin x\\sim x$ 可知 $t\\sim x$，故 $\\lim_{x\\to 0}\\frac{\\sin x}{x}=1$。' +
    '若改为 $\\sin 3x$，只需在指数位置乘以 3 再除以 3，得到极限为 3。' +
    '最后验算：用洛必达对 $\\frac{\\sin x}{x}$ 上下求导，得 $\\frac{\\cos x}{1}\\to 1$，与重要极限结论一致。' +
    // A135：FAKE_ANSWER_SECTION_MISMATCH=1 复现实测缺陷 —— 正文算出 3、答案段落成畸形 LaTeX，
    // 而 finalAnswer 仍是 1；此时 answerBodyConsistency 必须 fail（沉淀落 draft、short_answer 清空）
    (process.env.FAKE_ANSWER_SECTION_MISMATCH === '1' ? '\n\n## 最终答案\n\n极限值为 \\$。' : '') +
    // todos-040：FAKE_ANSWER_SECTION_MATCH=1 让答案段与 finalAnswer（'1'）一致，
    // 供真机验证「(A)$1$ 这类版式的选择题，short_answer 只给选项字母」走通
    (process.env.FAKE_ANSWER_SECTION_MATCH === '1' ? '\n\n## 最终答案\n\n1' : ''),
  // A68：FAKE_OPTION_DOUBLE=1 时沉淀答案也给两个字母，让 answerUniqueness=fail（选项唯一性）
  // A76：FAKE_ANSWER_MISMATCH=1 时答案字母与原文不符（抄的是 B 的原文却选 C），供 answerOptionConsistency 走 fail 路径
  finalAnswer: process.env.FAKE_OPTION_DOUBLE === '1'
    ? '正确的是 **(B)、(D)**。'
    : process.env.FAKE_ANSWER_MISMATCH === '1'
      ? '选 **C**：$M = b, m = c$'
      : '1',
  // A38：FAKE_SEDIMENT_WEAK=1 时故意压低质量，让闸门 fail → 产出一条 status=draft 样本供前端走查待定区
  methodMd: process.env.FAKE_SEDIMENT_WEAK === '1' ? null : '直接用重要极限，或洛必达验证一次。',
  pitfallsMd: '分母为 0 时不能直接代入，需先判型。',
  errorCauseMd: null,
  knowledgePointNames: process.env.FAKE_KP_UNMATCHED === '1' ? ['不存在的知识点甲', '不存在的知识点乙'] : ['链式法则', '中值定理', '复合函数求导'],
  confidence: process.env.FAKE_SEDIMENT_WEAK === '1' ? 0.3 : 0.88,
});
const SOLVE_ANSWER = [
  '**答案：$\\frac{1}{2}$**',
  '',
  '## 分步解析',
  '',
  '### 第一步：识别极限类型',
  '',
  '当 $x\\to 0$ 时分子分母同时趋于 0，属于 $\\frac{0}{0}$ 型，可用重要极限 $\\lim_{t\\to 0}\\frac{\\sin t}{t}=1$。',
  '',
  '### 第二步：凑成标准形式',
  '',
  '令 $t=3x$，则 $\\frac{\\sin 3x}{x}=3\\cdot\\frac{\\sin 3x}{3x}$，于是极限为 $3\\times 1=3$。',
  '',
  '## 涉及的考点',
  '',
  '- 重要极限 $\\lim_{t\\to0}\\frac{\\sin t}{t}=1$',
  '- 极限的乘积法则',
  '',
  '## 最终答案',
  '',
  // todos-040：FAKE_ANSWER_SECTION_MATCH=1 让 P2 正文的答案段写成可读的最终答案 '1'，
  // 供真机验证「(A)$1$ 这类版式的选择题 short_answer 只给选项字母」走通（默认仍是畸形 LaTeX）
  process.env.FAKE_ANSWER_SECTION_MATCH === '1' ? '1' : '极限值为 \\$。',
  '',
  '## 来源',
  '',
  '- [公共题#12] 同类极限题',
  '- [联网·未核验] 常见等价无穷小',
].join('\n');

// A68：FAKE_OPTION_DOUBLE=1 时让「## 最终答案」段给出两个选项字母，
// 用于在真链路上造一条 answerUniqueness=fail（单选题却答两项）的沉淀。
const SOLVE_ANSWER_OPTION_DOUBLE = SOLVE_ANSWER
  + '\n\n## 最终答案\n\n正确的是 **(B)、(D)**。';

// A131：FAKE_CLARIFY=1 时，带题面的追问提示词（followup.md 路径）回澄清 JSON，
// 用来证明「旧路径会被反问、chat.md 路径不会」；CHAT 提示词不含【追问原文】，永不走这条分支。
const CLARIFY_JSON = JSON.stringify({
  clarify: true,
  question: '你问的是第几步？',
  options: ['第一步构造辅助函数', '第二步应用罗尔定理', '最后一步取极限'],
});

function questions(mode) {
  if (mode === 'empty') {
    return { json: { subject: 'MATH', detectNote: '未识别到题目', questions: [] } };
  }
  if (mode === 'toomany') {
    const list = [];
    for (let i = 0; i < 12; i += 1) {
      list.push({
        orderIndex: i,
        stemMd: `第 ${i + 1} 题：求 $${i + 1}+${i + 2}$ 的值。`,
        confidence: 0.9,
        bbox: { x: 0.1, y: Math.min(0.05 * i, 0.9), w: 0.8, h: 0.05 },
      });
    }
    return { json: { subject: 'MATH', detectNote: '已识别 12 题，超过 10 题上限，请框选前 10 题', questions: list } };
  }
  return {
    json: {
      subject: 'MATH',
      detectNote: null,
      questions: QUESTION_TEMPLATES.map((item, index) => ({
        orderIndex: index,
        stemMd: item.stemMd,
        confidence: 0.92,
        bbox: { x: 0.08, y: 0.1 + index * 0.25, w: 0.84, h: 0.2 },
      })),
    },
  };
}

function flattenText(message) {
  if (!message) {
    return '';
  }
  const content = message.content;
  if (typeof content === 'string') {
    return content;
  }
  if (Array.isArray(content)) {
    return content
      .map((part) => {
        if (typeof part === 'string') {
          return part;
        }
        if (part && part.type === 'text') {
          return part.text || '';
        }
        return '';
      })
      .join('\n');
  }
  return '';
}

function hasImage(message) {
  if (!message || !Array.isArray(message.content)) {
    return false;
  }
  return message.content.some((part) => part && part.type === 'image_url');
}

function readBody(req) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    req.on('data', (chunk) => chunks.push(chunk));
    req.on('end', () => resolve(Buffer.concat(chunks).toString('utf8')));
    req.on('error', reject);
  });
}

function chatChunk(content, finishReason) {
  return {
    id: 'chatcmpl-fake',
    object: 'chat.completion.chunk',
    created: Math.floor(Date.now() / 1000),
    model: MODEL,
    choices: [{ index: 0, delta: content ? { content } : {}, finish_reason: finishReason }],
  };
}

function splitIntoChunks(text, size = 24) {
  const pieces = [];
  for (let i = 0; i < text.length; i += size) {
    pieces.push(text.slice(i, i + size));
  }
  return pieces;
}

function sendJson(res, status, payload) {
  const body = JSON.stringify(payload);
  res.writeHead(status, { 'Content-Type': 'application/json', 'Content-Length': Buffer.byteLength(body) });
  res.end(body);
}

async function handleChat(req, res) {
  const raw = await readBody(req);
  let body = {};
  try {
    body = JSON.parse(raw || '{}');
  } catch {
    sendJson(res, 400, { error: { message: 'invalid json' } });
    return;
  }
  const messages = Array.isArray(body.messages) ? body.messages : [];
  const last = messages[messages.length - 1];
  const text = messages.map(flattenText).join('\n');
  const vision = messages.some(hasImage);

  // 失败模式（只给视觉拆题用，模拟上游崩溃/超时/返回非 JSON，供 M1 软降级与 reparse 2004 验收）：
  // __fail500 → 上游 500；__hang → 永不响应（客户端超时）；__badjson → 200 但正文不是 JSON。
  if (vision && text.includes('__fail500')) {
    sendJson(res, 500, { error: { message: 'fake upstream boom', type: 'server_error' } });
    return;
  }
  if (vision && text.includes('__hang')) {
    return;
  }

  let content;
  if (!vision && text.includes('解题复核员')) {
    // A62：可解性复核（SolvabilityChecker）
    content = SOLVABILITY_JSON;
  } else if (!vision && (text.includes('stemMd') || text.includes('knowledgePointNames'))) {
    content = SEDIMENT_JSON;
  } else if (vision) {
    const mode = text.includes('__toomany') ? 'toomany' : text.includes('__empty') ? 'empty' : 'normal';
    content = text.includes('__badjson') ? '抱歉，我无法识别这张图片中的题目。' : JSON.stringify(questions(mode).json);
  } else {
    // A62：FAKE_SOLVE_ESCAPE=1 让 P2 正文声称「条件不足」，触发复核链路
    // A68：FAKE_OPTION_DOUBLE=1 让最终答案给出两个选项字母，造 answerUniqueness=fail
    // A131：FAKE_CLARIFY=1 让「带题面的追问提示词」（含【追问原文】）回 clarify JSON，
    //       而 CHAT 提示词（含【学习者原话】）始终正常作答 —— 用来证明 CHAT 不再被反问。
    if (process.env.FAKE_CLARIFY === '1' && text.includes('【追问原文】')) {
      content = CLARIFY_JSON;
    } else if (process.env.FAKE_SOLVE_ESCAPE === '1') {
      content = SOLVE_ANSWER_ESCAPE;
    } else if (process.env.FAKE_OPTION_DOUBLE === '1') {
      content = SOLVE_ANSWER_OPTION_DOUBLE;
    } else {
      content = SOLVE_ANSWER;
    }
  }

  if (!body.stream) {
    sendJson(res, 200, {
      id: 'chatcmpl-fake',
      object: 'chat.completion',
      created: Math.floor(Date.now() / 1000),
      model: MODEL,
      choices: [{ index: 0, message: { role: 'assistant', content }, finish_reason: 'stop' }],
      usage: USAGE,
    });
    return;
  }

  res.writeHead(200, {
    'Content-Type': 'text/event-stream; charset=utf-8',
    'Cache-Control': 'no-cache',
    Connection: 'keep-alive',
  });
  const pieces = splitIntoChunks(content);
  let index = 0;
  const timer = setInterval(() => {
    if (index < pieces.length) {
      res.write(`data: ${JSON.stringify(chatChunk(pieces[index], null))}\n\n`);
      index += 1;
      return;
    }
    clearInterval(timer);
    const finalChunk = chatChunk('', 'stop');
    finalChunk.usage = USAGE;
    res.write(`data: ${JSON.stringify(finalChunk)}\n\n`);
    res.write(
      `data: ${JSON.stringify({
        id: 'chatcmpl-fake',
        object: 'chat.completion.chunk',
        created: Math.floor(Date.now() / 1000),
        model: MODEL,
        choices: [],
        usage: USAGE,
      })}\n\n`,
    );
    res.write('data: [DONE]\n\n');
    res.end();
  }, 40);
  req.on('close', () => clearInterval(timer));
  void last;
}

async function handleEmbeddings(req, res) {
  const raw = await readBody(req);
  let body = {};
  try {
    body = JSON.parse(raw || '{}');
  } catch {
    sendJson(res, 400, { error: { message: 'invalid json' } });
    return;
  }
  const input = body.input;
  const count = Array.isArray(input) ? input.length : 1;
  const data = [];
  for (let i = 0; i < count; i += 1) {
    data.push({ object: 'embedding', index: i, embedding: new Array(1024).fill(0.01) });
  }
  sendJson(res, 200, {
    object: 'list',
    data,
    model: body.model || 'text-embedding-v3',
    usage: { prompt_tokens: 8, total_tokens: 8 },
  });
}

const server = http.createServer((req, res) => {
  const url = (req.url || '').split('?')[0];
  if (req.method === 'POST' && url.endsWith('/chat/completions')) {
    handleChat(req, res).catch((e) => sendJson(res, 500, { error: { message: String(e) } }));
    return;
  }
  if (req.method === 'POST' && url.endsWith('/embeddings')) {
    handleEmbeddings(req, res).catch((e) => sendJson(res, 500, { error: { message: String(e) } }));
    return;
  }
  if (req.method === 'GET' && (url === '/health' || url.endsWith('/models'))) {
    sendJson(res, 200, { object: 'list', data: [{ id: MODEL, object: 'model' }] });
    return;
  }
  sendJson(res, 404, { error: { message: `not found: ${req.method} ${url}` } });
});

server.listen(PORT, '127.0.0.1', () => {
  console.log(`[fake-upstream] listening on http://127.0.0.1:${PORT}/v1`);
});
