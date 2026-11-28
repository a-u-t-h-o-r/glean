import { apiFetch } from './request'
import type { KnowledgePointDetail, LibraryTree, Subject } from './types'

/** `GET /api/library/tree`：公共骨架影子 + 用户自己的沉淀计数（api-spec §5.6） */
export function getLibraryTree(subject?: Subject): Promise<LibraryTree> {
  const query = subject === undefined ? '' : `?subject=${subject}`
  return apiFetch<LibraryTree>(`/library/tree${query}`)
}

/** `GET /api/library/knowledge-points/{id}`：知识点详情（错误走 GLEAN-6001） */
export function getKnowledgePoint(knowledgePointId: number): Promise<KnowledgePointDetail> {
  return apiFetch<KnowledgePointDetail>(`/library/knowledge-points/${knowledgePointId}`)
}
