import { apiFetch } from './request'
import type { Paged, PublicKnowledgePointDetail, PublicKnowledgePointSummary, PublicQuestion } from './types'

export interface ListPublicKnowledgePointsQuery {
  /** 学科码来自运行时词表（v1.29 §5.9） */
  subject?: string
  level?: number
  parentId?: number
  page?: number
  size?: number
}

type QueryParams = Record<string, string | number | undefined>

function toQuery(params: QueryParams): string {
  const search = new URLSearchParams()
  for (const [key, value] of Object.entries(params)) {
    if (value === undefined || value === '') continue
    search.set(key, String(value))
  }
  const text = search.toString()
  return text.length > 0 ? `?${text}` : ''
}

/** 公共库全部只读（api-spec 铁律 5、§5.8），没有任何写端点 */
export function listPublicKnowledgePoints(
  query: ListPublicKnowledgePointsQuery = {},
): Promise<Paged<PublicKnowledgePointSummary>> {
  return apiFetch<Paged<PublicKnowledgePointSummary>>(
    `/public/knowledge-points${toQuery({
      subject: query.subject,
      level: query.level,
      parentId: query.parentId,
      page: query.page,
      size: query.size,
    })}`,
  )
}

/** 不存在时后端回 `GLEAN-6001`，调用方按「未挂载」灰态处理，不弹红错 */
export function getPublicKnowledgePoint(knowledgePointId: number): Promise<PublicKnowledgePointDetail> {
  return apiFetch<PublicKnowledgePointDetail>(`/public/knowledge-points/${knowledgePointId}`)
}

/** 引用已下架时回 `GLEAN-6001`（B21 验收：灰态「未挂载」，不弹红错） */
export function getPublicQuestion(publicQuestionId: number): Promise<PublicQuestion> {
  return apiFetch<PublicQuestion>(`/public/questions/${publicQuestionId}`)
}
