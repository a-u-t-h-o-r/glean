/**
 * 时间展示工具（frontend-guide §15：中文界面统一用本地时区，不直接甩 ISO 原文）。
 *
 * 为什么不用 `toLocaleString()`：不同浏览器/语言环境的回退格式不稳定（有的带「上午」、
 * 有的用 `/` 分隔），同一条数据在两个浏览器上长得不一样。这里按本地时区的年月日时分
 * 明确拼装，格式固定为 `YYYY-MM-DD HH:mm`。
 */

function pad2(value: number): string {
  return value.toString().padStart(2, '0')
}

/**
 * 把 ISO 8601 字符串渲染成本地时区的 `YYYY-MM-DD HH:mm`。
 *
 * @param iso 后端下发的 ISO 8601（一般带 `Z` 或 `+08:00`）
 * @returns 无法解析时返回 `null`，由调用方决定占位文案（不要在这里写中文）
 */
export function formatLocalDateTime(iso: string | null | undefined): string | null {
  if (!iso) return null
  const date = new Date(iso)
  if (Number.isNaN(date.getTime())) return null
  const ymd = `${date.getFullYear()}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())}`
  return `${ymd} ${pad2(date.getHours())}:${pad2(date.getMinutes())}`
}
