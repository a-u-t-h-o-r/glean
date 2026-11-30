/**
 * 判断一段输入「像不像一道题」（A136，036 §2）。
 *
 * 为什么需要它：对话页现在既是闲聊也是解题入口。像题的输入要先建页（`POST /api/pages`，
 * `source=PASTE`）再用 `{"content":"","pageId":N}` 发消息，让整页走「拆题 + 逐题解答」；
 * 不像题的输入就是普通 CHAT 直答，绝不能顺手建页（否则每句「你好」都多一页垃圾数据）。
 *
 * 判定口径（命中任一强特征 + 长度 ≥ 12 字）：
 * - 出现 `$…$` 行内公式，或 `\lim` / `\frac` / `\int` / `\sum` 之类 LaTeX 命令；
 * - 出现题干词：求…/证明/设/计算/已知/解方程/求证；
 * - 出现 `A.` `B.` `C.` `D.` 选项行；
 * - 出现行首编号 `1.` / `（1）`。
 *
 * 误判成本（写进注释，方便以后调阈值）：判错成题会多花一次建页 + 一次拆题（文本切分），
 * 但不会污染已经入库的沉淀；页可删。判漏（明明是题却当闲聊）只是少拆一次，用户还能贴图。
 */

/** 太短的输入一定不是整题，避免「求」「设」这种单字触发建页 */
const MIN_LENGTH = 12

const LATEX_COMMAND = /\\(?:lim|frac|int|sum|sqrt|sin|cos|tan|log|ln|pi|alpha|beta|theta|left|right|cdot|times|div|pm)\b/
const INLINE_MATH = /\$[^$\n]+\$/
// copy-ignore 下面是「判定用关键词」，不是界面文案，不归 copy.ts 管
// 「求」「设」要求出现在分句开头（前一个字符是标点/空白/行首），否则「请求」「需求」「设计」会误判
const STEM_WORDS = /((?:^|[，。；：、,.;:\s])求|证明|求证|(?:^|[，。；：、,.;:\s])设|计算|已知|解方程|解不等式|化简|下列|选择题|填空题)/ // copy-ignore
// 用户手打时常常不写 TeX，直接写 lim / sin / dx 这类记号，同样是强特征
const PLAIN_MATH = /\b(?:lim|sin|cos|tan|log|ln|dx|dy|dt)\b/i
// copy-ignore 选项行与题号行同样只是语法特征
const OPTION_LINE = /(^|\n)\s*[A-DＡ-Ｄ]\s*[.．、)]\s*\S/ // copy-ignore
const NUMBERED_LINE = /(^|\n)\s*(?:\d+\s*[.．、)]|（\d+）)\s*\S/ // copy-ignore

export function looksLikeProblem(raw: string): boolean {
  const text = raw.trim()
  if (text.length < MIN_LENGTH) return false
  return (
    INLINE_MATH.test(text) ||
    LATEX_COMMAND.test(text) ||
    PLAIN_MATH.test(text) ||
    STEM_WORDS.test(text) ||
    OPTION_LINE.test(text) ||
    NUMBERED_LINE.test(text)
  )
}
