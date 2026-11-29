import { apiFetch } from './request'
import type { Paged, SessionMessage, SessionMode } from './types'

/** GET /api/sessions 的列表项（api-spec §5.4） */
export interface SessionSummary {
  id: number
  mode: SessionMode
  title: string | null
  questionId: number | null
  lastActiveAt: string
  messageCount: number
}

export interface ListSessionsQuery {
  page?: number
  size?: number
  mode?: SessionMode
  questionId?: number
}

/** POST /api/sessions 的返回（api-spec §5.4：仅用于纯闲聊，解题/追问由 solve/messages 自动建会话） */
export interface CreatedSession {
  id: number
  mode: SessionMode
  title: string | null
}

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

/** GET /api/sessions —— 会话列表（api-spec §5.4） */
export function listSessions(query: ListSessionsQuery = {}): Promise<Paged<SessionSummary>> {
  const params = new URLSearchParams()
  for (const [key, value] of Object.entries(query)) {
    if (value !== undefined && value !== null) params.set(key, String(value))
  }
  const search = params.toString()
  return apiFetch<Paged<SessionSummary>>(`/sessions${search ? `?${search}` : ''}`)
}

/**
 * POST /api/sessions —— 新建会话。
 * 契约 §5.4：只有纯闲聊用这个端点；解题/追问会话由 solve / messages 自动创建。
 */
export function createSession(input: {
  mode: SessionMode
  title?: string
}): Promise<CreatedSession> {
  return apiFetch<CreatedSession>('/sessions', {
    method: 'POST',
    body: JSON.stringify(input),
  })
}
