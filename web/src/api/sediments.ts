import { apiFetch } from './request'
import type {
  GateReportEntry,
  Paged,
  Sediment,
  SedimentStatus,
  SedimentSummary,
  SimilarSediment,
  SubjectCode,
} from './types'

export interface ListSedimentsQuery {
  page?: number
  size?: number
  subject?: string
  status?: string
  knowledgePointId?: number
  q?: string
  sort?: string
}

/** `GET /api/sediments`：列表摘要（不含 solutionMd 全文，api-spec §5.5） */
export function listSediments(query: ListSedimentsQuery = {}): Promise<Paged<SedimentSummary>> {
  return apiFetch<Paged<SedimentSummary>>(`/sediments${toQuery(query as QueryParams)}`)
}

/**
 * `GET /api/sediments/pending` 的 items（api-spec §5.5 v1.13，CI-13 裁定后）：
 * **精简 DTO `SedimentPendingItem`，六个字段**，不是 `SedimentSummary`。
 * `version` / `errorCauseSource` / `knowledgePointIds` / `updatedAt` / `embedding` 一律不下发，
 * 要用请按 `id` 取详情（`getSediment`）。
 */
export interface PendingSediment {
  id: number
  stemMd: string
  status: SedimentStatus
  /** v1.13 起必填（待定区要显示科目标签）；后端 A46 落地前可能缺失，UI 侧按“缺就不显示”兜底 */
  subject: SubjectCode
  confidence: number | null
  gateReport: GateReportEntry[] | null
}

/** `GET /api/sediments/pending`：待定区（精简 DTO，见 `PendingSediment` 注释） */
export function listPendingSediments(query: { page?: number; size?: number } = {}): Promise<Paged<PendingSediment>> {
  return apiFetch<Paged<PendingSediment>>(`/sediments/pending${toQuery(query as QueryParams)}`)
}

/**
 * 待定区角标只要条数：用分页包里的 total，不额外造端点。
 * size 取 1，避免为了一个数字把整页数据拉下来。
 */
export async function getPendingCount(): Promise<number> {
  const page = await listPendingSediments({ page: 1, size: 1 })
  return page.total
}

type QueryParams = Record<string, string | number | undefined>

function toQuery(query: QueryParams): string {
  const params = new URLSearchParams()
  for (const [key, value] of Object.entries(query)) {
    if (value === undefined) continue
    params.set(key, String(value))
  }
  const text = params.toString()
  return text.length > 0 ? `?${text}` : ''
}

/**
 * `GET /api/sediments/{sedimentId}`：完整对象（含 `version` 与 `gateReport`）。
 * 列表摘要不含 `version`，所以 PATCH / confirm 之前必须先取详情（api-spec §5.5 v1.10、口径 21）。
 */
export function getSediment(sedimentId: number): Promise<Sediment> {
  return apiFetch<Sediment>(`/sediments/${sedimentId}`)
}

/** `PATCH /api/sediments/{sedimentId}` 允许的部分更新字段（api-spec §5.5） */
export interface SedimentPatch {
  methodMd?: string
  pitfallsMd?: string
  errorCauseMd?: string
  knowledgePointIds?: number[]
}

/**
 * `PATCH /api/sediments/{sedimentId}`：必须带详情里的 `version`。
 * 改 `errorCauseMd` 后服务端会把 `errorCauseSource` 强制置成 `USER_EDIT`（错因保护），响应体是完整对象。
 */
export function patchSediment(sedimentId: number, patch: SedimentPatch, version: number): Promise<Sediment> {
  return apiFetch<Sediment>(`/sediments/${sedimentId}`, {
    method: 'PATCH',
    body: JSON.stringify({ ...patch, version }),
  })
}

export interface ConfirmSedimentResult {
  id: number
  status: string
  version: number
  reviewItemId: number
}

/**
 * `POST /api/sediments/{sedimentId}/confirm`：闸门 4 条全 pass 才能直接确认；
 * 任一 fail 且用户没做人工修正 → `GLEAN-4007`（api-spec §5.5）。
 */
export function confirmSediment(
  sedimentId: number,
  patch: SedimentPatch,
  version: number,
): Promise<ConfirmSedimentResult> {
  return apiFetch<ConfirmSedimentResult>(`/sediments/${sedimentId}/confirm`, {
    method: 'POST',
    body: JSON.stringify({ patch, version }),
  })
}

/** `POST /api/sediments/{sedimentId}/reject`：软删除，204 */
export function rejectSediment(sedimentId: number, reason?: string): Promise<void> {
  return apiFetch<void>(`/sediments/${sedimentId}/reject`, {
    method: 'POST',
    body: JSON.stringify(reason === undefined ? {} : { reason }),
  })
}

/** `DELETE /api/sediments/{sedimentId}`：主动删除，204（级联清卡片成员与复习项） */
export function deleteSediment(sedimentId: number): Promise<void> {
  return apiFetch<void>(`/sediments/${sedimentId}`, { method: 'DELETE' })
}

/** `GET /api/sediments/{id}/similar`：未生成 embedding 时返回空数组（不是错误，api-spec §5.5） */
export async function getSimilarSediments(sedimentId: number, limit = 5): Promise<SimilarSediment[]> {
  const res = await apiFetch<{ items: SimilarSediment[] }>(`/sediments/${sedimentId}/similar?limit=${limit}`)
  return res.items
}