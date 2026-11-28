import { apiFetch } from './request'
import type { KnowledgePointDetail, LibraryTree } from './types'

/** `GET /api/library/tree`：公共骨架影子 + 用户自己的沉淀计数（api-spec §5.6） */
/** subject 是运行时词表里的学科码（v1.29 §5.9），不写死枚举 */
export function getLibraryTree(subject?: string): Promise<LibraryTree> {
  const query = subject === undefined ? '' : `?subject=${subject}`
  return apiFetch<LibraryTree>(`/library/tree${query}`)
}

/** `GET /api/library/knowledge-points/{id}`：知识点详情（错误走 GLEAN-6001） */
export function getKnowledgePoint(knowledgePointId: number): Promise<KnowledgePointDetail> {
  return apiFetch<KnowledgePointDetail>(`/library/knowledge-points/${knowledgePointId}`)
}
