import { apiFetch } from './request'
import type { Paged, SessionMessage } from './types'

export interface ListMessagesQuery {
  /** 增量拉取：只取该 messageId 之后的消息（api-spec §5.3） */
  afterMessageId?: number
  page?: number
  size?: number
}

/** GET /api/sessions/{sessionId}/messages —— 历史消息分页（api-spec §5.3） */
export function listMessages(
  sessionId: number,
  query: ListMessagesQuery = {},
): Promise<Paged<SessionMessage>> {
  const params = new URLSearchParams()
  for (const [key, value] of Object.entries(query)) {
    if (value !== undefined && value !== null) params.set(key, String(value))
  }
  const search = params.toString()
  return apiFetch<Paged<SessionMessage>>(
    `/sessions/${sessionId}/messages${search ? `?${search}` : ''}`,
  )
}
