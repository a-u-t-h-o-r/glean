import { apiFetch } from './request'
import { postSse } from './sse'
import type { SseHandlers, SseRequestOptions } from './sse'
import type { Paged, Question, SolveState, Subject } from './types'

export interface ListQuestionsQuery {
  page?: number
  size?: number
  subject?: Subject
  solveState?: SolveState
  pageId?: number
  sort?: 'createdAt_desc' | 'createdAt_asc'
}

export function listQuestions(query: ListQuestionsQuery = {}): Promise<Paged<Question>> {
  const params = new URLSearchParams()
  for (const [key, value] of Object.entries(query)) {
    if (value !== undefined && value !== null) params.set(key, String(value))
  }
  const search = params.toString()
  return apiFetch<Paged<Question>>(`/questions${search ? `?${search}` : ''}`)
}

export const getQuestion = (questionId: number): Promise<Question> =>
  apiFetch<Question>(`/questions/${questionId}`)

export interface SkipResult {
  id: number
  solveState: SolveState
}

export const skipQuestion = (questionId: number): Promise<SkipResult> =>
  apiFetch<SkipResult>(`/questions/${questionId}/skip`, { method: 'POST', body: '{}' })

export interface RetryResult {
  questionId: number
  solveState: SolveState
  sessionId: number
}

export const retryQuestion = (questionId: number, hint?: string): Promise<RetryResult> =>
  apiFetch<RetryResult>(`/questions/${questionId}/retry`, {
    method: 'POST',
    body: JSON.stringify(hint ? { hint } : {}),
  })

export interface SolveInput {
  subject: Subject
  style: 'step_by_step'
  hint?: string
  sessionId?: number
}

/** POST /api/questions/{id}/solve —— SSE 流式求解（api-spec §5.3 / §6） */
export const streamSolve = (
  questionId: number,
  input: SolveInput,
  handlers: SseHandlers,
  options: SseRequestOptions = {},
): Promise<import('./types').SseDonePayload | null> =>
  postSse(`/questions/${questionId}/solve`, input, handlers, options)

/** POST /api/sessions/{id}/messages —— 追问 / 闲聊同样走 SSE */
export const streamMessage = (
  sessionId: number,
  input: { content: string; anchors?: { questionId: number; stepNo: number | null; quote: string } },
  handlers: SseHandlers,
  options: SseRequestOptions = {},
): Promise<import('./types').SseDonePayload | null> =>
  postSse(`/sessions/${sessionId}/messages`, input, handlers, options)
