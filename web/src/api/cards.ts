import { apiFetch } from './request'
import type { CardDetail, CardItemRole, CardSummary, CardSuggestion, Paged } from './types'

export interface ListCardsQuery {
  page?: number
  size?: number
  knowledgePointId?: number
}

export function listCards(query: ListCardsQuery = {}): Promise<Paged<CardSummary>> {
  const params = new URLSearchParams()
  if (query.page !== undefined) params.set('page', String(query.page))
  if (query.size !== undefined) params.set('size', String(query.size))
  if (query.knowledgePointId !== undefined) params.set('knowledgePointId', String(query.knowledgePointId))
  const text = params.toString()
  return apiFetch<Paged<CardSummary>>(`/cards${text.length > 0 ? `?${text}` : ''}`)
}

export interface CreateCardInput {
  title: string
  knowledgePointId?: number
  summaryMd?: string
  sedimentIds?: number[]
}

/** `POST /api/cards`：4003 重名、4005 含非本人沉淀、6001 知识点不存在 */
export function createCard(input: CreateCardInput): Promise<{ id: number; title: string; sedimentCount: number }> {
  return apiFetch(`/cards`, { method: 'POST', body: JSON.stringify(input) })
}

export function getCard(cardId: number): Promise<CardDetail> {
  return apiFetch<CardDetail>(`/cards/${cardId}`)
}

export interface PatchCardInput {
  title?: string
  summaryMd?: string
  knowledgePointId?: number
}

export function patchCard(cardId: number, input: PatchCardInput): Promise<CardDetail> {
  return apiFetch<CardDetail>(`/cards/${cardId}`, { method: 'PATCH', body: JSON.stringify(input) })
}

/** 只删卡片，不删沉淀（铁律 4） */
export function deleteCard(cardId: number): Promise<void> {
  return apiFetch<void>(`/cards/${cardId}`, { method: 'DELETE' })
}

export interface AddSedimentsResult {
  cardId: number
  added: number[]
  skipped: number[]
}

/** `POST /api/cards/{id}/sediments`：4006 典型题超过 3 个、4005 非本人沉淀 */
export function addCardSediments(
  cardId: number,
  sedimentIds: number[],
  role: CardItemRole,
): Promise<AddSedimentsResult> {
  return apiFetch<AddSedimentsResult>(`/cards/${cardId}/sediments`, {
    method: 'POST',
    body: JSON.stringify({ sedimentIds, role }),
  })
}

export function removeCardSediment(cardId: number, sedimentId: number): Promise<void> {
  return apiFetch<void>(`/cards/${cardId}/sediments/${sedimentId}`, { method: 'DELETE' })
}

/** `POST /api/cards/suggest`：只给建议，不落库（先建议后确认，PRD §4-M10） */
export function suggestCard(knowledgePointId: number, limit = 5): Promise<{ suggestion: CardSuggestion }> {
  return apiFetch<{ suggestion: CardSuggestion }>(`/cards/suggest`, {
    method: 'POST',
    body: JSON.stringify({ knowledgePointId, limit }),
  })
}
