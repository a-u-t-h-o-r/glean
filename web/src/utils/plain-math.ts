/**
 * 把一段 Markdown/TeX 压成「列表里能扫一眼」的纯文本。
 *
 * 只服务于列表/卡片这类**不渲染公式**的位置：一行里塞 KaTeX 会把行高撑开、
 * 又不会真的比纯文本好读。详情页与解答正文仍然走 `MarkdownView` 完整渲染。
 *
 * 不做真正的 TeX 解析——只是把最常见的命令换成等价字符，剩下的命令名丢掉，
 * 保证「不会出现裸 LaTeX」而不是「保证公式正确」。
 */
const MATH_WORDS: Record<string, string> = {
  '\\lim': 'lim',
  '\\sin': 'sin',
  '\\cos': 'cos',
  '\\tan': 'tan',
  '\\ln': 'ln',
  '\\log': 'log',
  '\\to': '→',
  '\\cdot': '·',
  '\\times': '×',
  '\\leq': '≤',
  '\\geq': '≥',
  '\\infty': '∞',
  '\\sqrt': '√',
  '\\alpha': 'α',
  '\\beta': 'β',
  '\\pi': 'π',
}

export function plainMath(source: string): string {
  let text = source
  for (const [command, word] of Object.entries(MATH_WORDS)) {
    text = text.split(command).join(word)
  }
  return text
    .replace(/\\frac\{([^{}]*)\}\{([^{}]*)\}/g, '$1/$2')
    .replace(/\\frac\{([^{}]*)\}\{([^{}]*)\}/g, '$1/$2')
    .replace(/\\[a-zA-Z]+/g, ' ')
    .replace(/[{}]/g, '')
    .replace(/\$+/g, '')
}

/** 列表行摘要：先压公式，再折叠空白并截断 */
export function summaryOf(source: string, limit = 60): string {
  const flat = plainMath(source).replace(/\s+/g, ' ').trim()
  return flat.length > limit ? `${flat.slice(0, limit)}…` : flat
}
