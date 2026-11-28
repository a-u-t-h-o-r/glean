import MarkdownIt from 'markdown-it'
import katex from 'katex'
// 只引 core + 少数语言：全量 highlight.js 会多带近 1MB 语言包，而题库里几乎没有代码块。
// 未注册的语言走下面的 `getLanguage` 判断，直接不 highlight（原文照出）。
import hljs from 'highlight.js/lib/core'
import bash from 'highlight.js/lib/languages/bash'
import json from 'highlight.js/lib/languages/json'
import javascript from 'highlight.js/lib/languages/javascript'
import typescript from 'highlight.js/lib/languages/typescript'
import python from 'highlight.js/lib/languages/python'
import sql from 'highlight.js/lib/languages/sql'

hljs.registerLanguage('bash', bash)
hljs.registerLanguage('shell', bash)
hljs.registerLanguage('json', json)
hljs.registerLanguage('javascript', javascript)
hljs.registerLanguage('js', javascript)
hljs.registerLanguage('typescript', typescript)
hljs.registerLanguage('ts', typescript)
hljs.registerLanguage('python', python)
hljs.registerLanguage('sql', sql)

const md = new MarkdownIt({
  html: false,
  linkify: true,
  breaks: true,
  highlight: (code, lang) =>
    lang && hljs.getLanguage(lang)
      ? `<pre class="hljs"><code>${hljs.highlight(code, { language: lang }).value}</code></pre>`
      : '',
})

const MATH = /\$\$([\s\S]+?)\$\$|\\\[([\s\S]+?)\\\]|\\\(([\s\S]+?)\\\)|\$([^$\n]+?)\$/g

/**
 * 流式渲染时补全未闭合的标记（frontend-guide §12.1 确定值规则）：
 * `$$` 奇数补 `$$`；行内 `$`、`**`、反引号各计奇数则末尾补一个；
 * 真上游正文里行内/块级公式常写 `\(...\)`、`\[...\]`，流到一半时同样要补闭合符，
 * 否则每帧都会闪一下裸 `\(x^2`。补齐必须在公式占位之前完成，否则占位符索引会错位。
 */
export function closeOpenMarks(src: string): string {
  const count = (token: string): number => src.split(token).length - 1
  let result = src
  for (const token of ['$', '**', '`']) {
    if (token === '$') {
      if (count('$$') % 2 === 1) result += '$$'
      const single = result.split('$$').join('').split('$').length - 1
      if (single % 2 === 1) result += '$'
      continue
    }
    if (count(token) % 2 === 1) result += token
  }
  if (result.split('\\(').length !== result.split('\\)').length) result += '\\)'
  if (result.split('\\[').length !== result.split('\\]').length) result += '\\]'
  return result
}

/**
 * 公式渲染失败降级为原文，不抛错、不中断流。
 *
 * 注意顺序：KaTeX 产出的是一段 HTML，而 markdown-it 以 `html: false` 运行（合同要求正文化里
 * 的裸 HTML 必须被转义）。所以先用占位符把公式抽出来，等 markdown-it 渲染完再把 KaTeX HTML
 * 塞回去；否则用户会在界面上看到 `class="katex"` 这类原始标记。
 */
export function renderMarkdown(src: string): string {
  const maths: string[] = []
  const MARK = '\u0001'
  const protectedSrc = closeOpenMarks(src).replace(MATH, (raw, block, bracket, paren, inline) => {
    // 捕获组顺序与 MATH 一致：$$..$$ 与 \[..\] 是块级（displayMode），\(..\) 与 $..$ 是行内
    const tex = block ?? bracket ?? paren ?? inline
    const display = Boolean(block ?? bracket)
    let rendered = raw
    try {
      rendered = katex.renderToString(tex, { displayMode: display, throwOnError: false })
    } catch {
      rendered = raw
    }
    maths.push(rendered)
    return `${MARK}${maths.length - 1}${MARK}`
  })
  return md
    .render(protectedSrc)
    .replace(/\u0001(\d+)\u0001/g, (_match, index: string) => maths[Number(index)] ?? '')
}
