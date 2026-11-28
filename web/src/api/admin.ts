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

/**
 * 导入向导（api-spec **v1.27 §5.10** 三端点，A110–A112 已落地）。
 *
 * 语义要点：
 *  - `preview` 只写审计表，**不动公共库**；同 `sha256` 已有 `applied` 批次时 `reused=true` 并返回旧批次；
 *  - `apply` 单事务，**必须以响应里的 `batchId` 为准**（同 `sha256` 会复用旧批次，可能不等于请求值）；
 *  - `rollback` 只对 `applied` 生效，超过 24 小时需 `force=true`；
 *    `partial=true` 表示期间有沉淀引用过这些题，此时是**停用**而不是物理删除。
 */
export interface AdminImportSummary {
  new: number
  update: number
  /**
   * 契约（api-spec §5.10 示例）写的是 `skip`，但后端当前返回的是 `unchanged` + `conflict`
   * （`error` 是否已含 conflict 亦不一致）——先按「都可选」读取，见 CONTRACT-ISSUE ci-import-summary-keys。
   */
  skip?: number
  unchanged?: number
  conflict?: number
  error: number
}

export interface AdminImportRow {
  lineNo: number
  action: string
  kpCode: string | null
  questionId: number | null
  message: string | null
}

export interface AdminImportPreview {
  batchId: number
  filename: string
  sha256: string
  totalRows: number
  summary: AdminImportSummary
  rows: AdminImportRow[]
  status: string
  appliedAt: string | null
  reused: boolean
}

export interface AdminImportApply {
  batchId: number
  status: string
  inserted: number
  updated: number
  skipped: number
  errors: number
  appliedAt: string | null
}

export interface AdminImportRollback {
  batchId: number
  status: string
  deleted: number
  deactivated: number
  restored: number
  partial: boolean
}

/** `POST /api/admin/public-questions/import/preview`：multipart，字段名固定 `file` */
export function previewAdminImport(file: File): Promise<AdminImportPreview> {
  const body = new FormData()
  body.append('file', file)
  return apiFetch<AdminImportPreview>('/admin/public-questions/import/preview', {
    method: 'POST',
    body,
  })
}

/** `POST /api/admin/public-questions/import` */
export function applyAdminImport(batchId: number): Promise<AdminImportApply> {
  return apiFetch<AdminImportApply>('/admin/public-questions/import', {
    method: 'POST',
    body: JSON.stringify({ batchId }),
  })
}

/** `POST /api/admin/public-questions/import/{batchId}/rollback`；超 24h 需 force=true */
export function rollbackAdminImport(
  batchId: number,
  force = false,
): Promise<AdminImportRollback> {
  const query = force ? '?force=true' : ''
  return apiFetch<AdminImportRollback>(
    `/admin/public-questions/import/${batchId}/rollback${query}`,
    { method: 'POST' },
  )
}

/**
 * 导入相关错误优先显示 `details.reason`（A114 未落时后端把导入错误复用 `GLEAN-2009`，
 * 它的 `message` 是「拆分或框选参数非法」，在管理台语义不贴）。
 */
export function importErrorText(cause: unknown): string {
  if (cause instanceof ApiError) {
    const reason = cause.details?.reason
    if (typeof reason === 'string' && reason.length > 0) return reason
    return cause.message
  }
  return cause instanceof Error ? cause.message : ''
}
