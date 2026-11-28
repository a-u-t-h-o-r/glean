import { useAuthStore } from '@/stores/auth'
import { COPY } from '@/utils/copy'
import { ApiError, refreshOnce, withInject } from './request'
import type {
  SseDeltaPayload,
  SseDonePayload,
  SseErrorPayload,
  SseEventName,
  SseMetaPayload,
  SseNeedClarifyPayload,
  SseStatusPayload,
} from './types'

/** 6 个事件回调，与 api-spec §6.2 一一对应 */
export interface SseHandlers {
  onMeta?: (payload: SseMetaPayload) => void
  onStatus?: (payload: SseStatusPayload) => void
  onDelta?: (payload: SseDeltaPayload) => void
  onNeedClarify?: (payload: SseNeedClarifyPayload) => void
  onDone?: (payload: SseDonePayload) => void
  onError?: (payload: SseErrorPayload) => void
}

export interface SseRequestOptions {
  signal?: AbortSignal
  /** 1002 后是否允许刷新并重放一次（api-spec §2.7） */
  retry?: boolean
}

/** 事件白名单：只认这 6 个，其余（含 `: ping`）一律丢弃 */
const EVENT_NAMES: readonly SseEventName[] = ['meta', 'status', 'delta', 'need_clarify', 'done', 'error']

/** 终止帧：收到任一即主动关流（api-spec §6.7 第 5 条） */
const TERMINAL_EVENTS: readonly SseEventName[] = ['done', 'need_clarify', 'error']

const isEventName = (value: string): value is SseEventName => (EVENT_NAMES as readonly string[]).includes(value)

interface RawFrame {
  event: string
  data: string
}

function parseFrame(frame: string): RawFrame | null {
  let event = 'message'
  const dataLines: string[] = []
  for (const line of frame.split('\n')) {
    if (!line || line.startsWith(':')) continue
    if (line.startsWith('event:')) event = line.slice(6).trim()
    else if (line.startsWith('data:')) dataLines.push(line.slice(5).trim())
  }
  if (!dataLines.length) return null
  return { event, data: dataLines.join('\n') }
}

/**
 * POST + SSE（必须 fetch + ReadableStream：EventSource 不支持 POST 与自定义头）
 * 解析规则逐条对齐 api-spec §6.7。
 */
export async function postSse(
  path: string,
  body: unknown,
  handlers: SseHandlers,
  options: SseRequestOptions = {},
): Promise<SseDonePayload | null> {
  const headers = new Headers({
    'Content-Type': 'application/json; charset=utf-8',
    Accept: 'text/event-stream',
  })
  const auth = useAuthStore()
  if (auth.accessToken) headers.set('Authorization', `Bearer ${auth.accessToken}`)

  const res = await fetch(withInject(path), {
    method: 'POST',
    headers,
    body: JSON.stringify(body),
    signal: options.signal,
  })

  // §6.4：首字节之前的错误仍是普通 HTTP 错误包
  if (!res.ok) {
    const payload = (await res.json().catch(() => null)) as
      | { code?: string; message?: string; details?: Record<string, unknown> | null; traceId?: string }
      | null
    const code = payload?.code ?? 'GLEAN-9002'
    if (code === 'GLEAN-1002' && options.retry !== false && (await refreshOnce())) {
      return postSse(path, body, handlers, { ...options, retry: false })
    }
    throw new ApiError(code, payload?.message ?? '', payload?.details ?? null, payload?.traceId ?? '', res.status)
  }

  const reader = res.body?.getReader()
  if (!reader) throw new ApiError('GLEAN-9002', COPY.common.streamUnreadable, null, '', 500)

  const decoder = new TextDecoder()
  let buffer = ''
  let donePayload: SseDonePayload | null = null
  let terminated = false

  const dispatch = (frame: RawFrame): void => {
    if (!isEventName(frame.event)) return
    let payload: unknown
    try {
      payload = JSON.parse(frame.data)
    } catch {
      return // 坏帧丢弃，不中断整条流（§6.7 第 4 条）
    }
    switch (frame.event) {
      case 'meta':
        handlers.onMeta?.(payload as SseMetaPayload)
        break
      case 'status':
        handlers.onStatus?.(payload as SseStatusPayload)
        break
      case 'delta':
        handlers.onDelta?.(payload as SseDeltaPayload)
        break
      case 'need_clarify':
        handlers.onNeedClarify?.(payload as SseNeedClarifyPayload)
        break
      case 'done':
        donePayload = payload as SseDonePayload
        handlers.onDone?.(donePayload)
        break
      case 'error':
        handlers.onError?.(payload as SseErrorPayload)
        break
    }
    if (TERMINAL_EVENTS.includes(frame.event)) terminated = true
  }

  try {
    for (;;) {
      const { value, done } = await reader.read()
      if (done) break
      buffer += decoder.decode(value, { stream: true })
      buffer = buffer.replace(/\r\n\r\n/g, '\n\n')
      let index = buffer.indexOf('\n\n')
      while (index !== -1) {
        const frame = parseFrame(buffer.slice(0, index))
        buffer = buffer.slice(index + 2)
        if (frame) dispatch(frame)
        if (terminated) break
        index = buffer.indexOf('\n\n')
      }
      if (terminated) break
    }
  } finally {
    void reader.cancel().catch(() => undefined)
  }

  return donePayload as SseDonePayload | null
}
