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

export interface SubjectPatchResult {
  id: number
  subject: string
  updatedAt: string
}

/**
 * `PATCH /api/questions/{questionId}/subject`（api-spec v1.29 §5.2）。
 *
 * 幂等：同值重复提交返回 200；`GLEAN-2009` 表示词表里没有/非 ACTIVE 的学科（`details.reason` 给提示）。
 * 只改 `question.subject`，**不重算已完成的解答**（学科只影响检索、分组与统计）。
 */
export const patchQuestionSubject = (
  questionId: number,
  subject: string,
): Promise<SubjectPatchResult> =>
  apiFetch<SubjectPatchResult>(`/questions/${questionId}/subject`, {
    method: 'PATCH',
    body: JSON.stringify({ subject }),
  })

export interface SolveInput {
  /** 学科码来自运行时词表（v1.29 §5.9） */
  subject: string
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
