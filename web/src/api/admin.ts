import type { Paged } from './types'
import { ApiError, apiFetch } from './request'

/**
 * 管理台接口（A107，已落地）：响应形状照抄后端
 * `demo/src/main/java/com/glean/domain/dto/admin/AdminStatsResponse.java`：
 * `range / totalCalls / totalTokensIn / totalTokensOut / estimatedCostCny / costNote / byPurpose / byDay / users`。
 *
 * 契约 `api-spec.md` 尚未收录 admin 章节（登记为 CONTRACT-ISSUE ci-admin-stats-shape），
 * 所以本文件是唯一承载该形状的地方——v1.28 定稿后只改这里。
 */

export interface AdminStatsDateRange {
  from: string | null
  to: string | null
}

export interface AdminStatsPurposeSlice {
  purpose: string
  calls: number
  tokensIn: number
  tokensOut: number
  estimatedCostCny: number
}

export interface AdminStatsDayPoint {
  date: string
  calls: number
  tokensIn: number
  tokensOut: number
  estimatedCostCny: number
}

export interface AdminStatsUserSummary {
  total: number
  activeLast7d: number
}

export interface AdminStats {
  range: AdminStatsDateRange | null
  totalCalls: number
  totalTokensIn: number
  totalTokensOut: number
  estimatedCostCny: number
  /** 后端给的说明文案（当前恒为「估算·价目未校准」一类），前端不自己拼这句 */
  costNote: string | null
  byPurpose: AdminStatsPurposeSlice[]
  byDay: AdminStatsDayPoint[]
  users: AdminStatsUserSummary | null
}

/** `GET /api/admin/stats`（A107）；A108 起 `/api/admin/**` 仅 ADMIN，普通用户得 403 GLEAN-1006 */
export function getAdminStats(): Promise<AdminStats> {
  return apiFetch<AdminStats>('/admin/stats')
}

/** 403 = 不是管理员；其余错误原样抛出，交给调用方决定是否提示 */
export function isForbidden(cause: unknown): boolean {
  return cause instanceof ApiError && (cause.code === 'GLEAN-1006' || cause.status === 403)
}

/**
 * 管理台「公共库」列表行（A109），字段照抄后端
 * `demo/src/main/java/com/glean/domain/dto/admin/AdminPublicQuestionRow.java`。
 *
 * 契约 `api-spec.md` 尚未收录 admin 章节（CONTRACT-ISSUE ci-admin-stats-shape 的同类问题），
 * 所以形状只在这里定义一次。
 */
export interface AdminPublicQuestionRow {
  id: number
  knowledgePointId: number | null
  knowledgePointCode: string | null
  subject: string
  stemMd: string
  finalAnswer: string | null
  difficulty: number | null
  /** 停用 = false：只改 is_active，后端不做物理删除（A109） */
  isActive: boolean
  verifiedBy: string | null
  provenance: string | null
  /** 被沉淀引用次数；> 0 时前端不允许「认为可以删」，只能停用 */
  sedimentRefCount: number
  updatedAt: string | null
}

export interface AdminPublicQuestionQuery {
  page?: number
  size?: number
  subject?: string
  knowledgePointId?: number
  q?: string
  isActive?: boolean
  verifiedBy?: string
}

/** `GET /api/admin/public-questions`（A109） */
export function listAdminPublicQuestions(
  query: AdminPublicQuestionQuery = {},
): Promise<Paged<AdminPublicQuestionRow>> {
  const search = new URLSearchParams()
  const put = (key: string, value: string | number | boolean | undefined): void => {
    if (value === undefined || value === '') return
    search.set(key, String(value))
  }
  put('page', query.page)
  put('size', query.size)
  put('subject', query.subject)
  put('knowledgePointId', query.knowledgePointId)
  put('q', query.q)
  put('isActive', query.isActive)
  put('verifiedBy', query.verifiedBy)
  const tail = search.toString()
  return apiFetch<Paged<AdminPublicQuestionRow>>(
    `/admin/public-questions${tail ? `?${tail}` : ''}`,
  )
}

/** `PATCH /api/admin/public-questions/{id}`（A109）：只切 is_active，不做物理删除 */
export function patchAdminPublicQuestion(
  publicQuestionId: number,
  isActive: boolean,
): Promise<AdminPublicQuestionRow> {
  return apiFetch<AdminPublicQuestionRow>(`/admin/public-questions/${publicQuestionId}`, {
    method: 'PATCH',
    body: JSON.stringify({ isActive }),
  })
}
