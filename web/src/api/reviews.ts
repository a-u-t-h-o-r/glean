import { apiFetch } from './request'
import type {
  ReviewDueItem,
  ReviewDueResponse,
  ReviewRecordOutcome,
  ReviewResult,
  ReviewSessionDetail,
  ReviewStats,
  SubjectCode,
} from './types'

export interface ListDueQuery {
  limit?: number
  subject?: SubjectCode
}

/** `GET /api/reviews/due`：零沉淀时 items=[]、totalDue=0，不是错误（api-spec §5.7） */
export function listDue(query: ListDueQuery = {}): Promise<ReviewDueResponse> {
  const params = new URLSearchParams()
  if (query.limit !== undefined) params.set('limit', String(query.limit))
  if (query.subject !== undefined) params.set('subject', query.subject)
  const text = params.toString()
  return apiFetch<ReviewDueResponse>(`/reviews/due${text.length > 0 ? `?${text}` : ''}`)
}

export interface CreateSessionInput {
  limit?: number
  subject?: SubjectCode
}

/** `POST /api/reviews/sessions`：会话开始时快照题目集合 */
export function createReviewSession(input: CreateSessionInput = {}): Promise<{
  id: number
  itemCount: number
  items: ReviewDueItem[]
}> {
  return apiFetch(`/reviews/sessions`, { method: 'POST', body: JSON.stringify(input) })
}

/** `POST /api/reviews/sessions/{id}/records`：5001 复习项不存在、5002 result 非法、5003 会话已结束 */
export function recordReview(
  sessionId: number,
  reviewItemId: number,
  result: ReviewResult,
  elapsedMs: number,
): Promise<ReviewRecordOutcome> {
  return apiFetch<ReviewRecordOutcome>(`/reviews/sessions/${sessionId}/records`, {
    method: 'POST',
    body: JSON.stringify({ reviewItemId, result, elapsedMs }),
  })
}

export function getReviewSession(sessionId: number): Promise<ReviewSessionDetail> {
  return apiFetch<ReviewSessionDetail>(`/reviews/sessions/${sessionId}`)
}

export function getReviewStats(): Promise<ReviewStats> {
  return apiFetch<ReviewStats>(`/reviews/stats`)
}
