import { apiFetch } from './request'
import type { CreatePageResult, PageDetail, PageQuestion, PageSource, Subject } from './types'

export interface CreatePageInput {
  file: Blob
  filename: string
  source: PageSource
  subject: Subject
  hint?: string
}

/**
 * POST /api/pages
 * 201 是唯一正常结果；2003/2005/模型拆题失败都是 201 软降级（api-spec §5.2 v1.1），
 * 所以这里不做 201/422 二选一，调用方只看 page.status。
 */
export function createPage(input: CreatePageInput, idempotencyKey: string): Promise<CreatePageResult> {
  const form = new FormData()
  form.append('file', input.file, input.filename)
  form.append('source', input.source)
  form.append('subject', input.subject)
  if (input.hint) form.append('hint', input.hint)
  return apiFetch<CreatePageResult>('/pages', {
    method: 'POST',
    body: form,
    headers: { 'Idempotency-Key': idempotencyKey },
  })
}

export const getPage = (pageId: number): Promise<PageDetail> => apiFetch<PageDetail>(`/pages/${pageId}`)

export interface ReparseInput {
  hint?: string
  keepExisting?: boolean
}

/** 纠错动作 1：重新拆题（GLEAN-2004 只可能来自这里，页面已存在） */
export const reparsePage = (pageId: number, input: ReparseInput = {}): Promise<PageDetail> =>
  apiFetch<PageDetail>(`/pages/${pageId}/reparse`, { method: 'POST', body: JSON.stringify(input) })

export interface MergeResult {
  question: PageQuestion
  removedIds: number[]
}

export interface MergeOptions {
  keepOrder?: boolean
  /**
   * 任一原题已 done 时合并会丢弃解答，契约要求显式确认（api-spec §5.2 v1.4）；
   * 缺省/false → 409 GLEAN-2008，不静默丢解答。
   */
  confirmDiscard?: boolean
}

/** 纠错动作 2：合并多题（strategy 目前只有 concat） */
export const mergeQuestions = (
  pageId: number,
  questionIds: number[],
  options: MergeOptions = {},
): Promise<MergeResult> =>
  apiFetch<MergeResult>(`/pages/${pageId}/questions/merge`, {
    method: 'POST',
    body: JSON.stringify({
      questionIds,
      strategy: 'concat',
      ...(options.keepOrder === undefined ? {} : { keepOrder: options.keepOrder }),
      ...(options.confirmDiscard === undefined ? {} : { confirmDiscard: options.confirmDiscard }),
    }),
  })

export interface SplitResult {
  questions: PageQuestion[]
}

export const splitQuestion = (
  questionId: number,
  splits: { stemMd: string }[],
): Promise<SplitResult> =>
  apiFetch<SplitResult>(`/questions/${questionId}/split`, {
    method: 'POST',
    body: JSON.stringify({ splits }),
  })

/** 相对原图的比例框，0–1（api-spec §5.2 crop） */
export interface CropBox {
  x: number
  y: number
  w: number
  h: number
}

export const cropQuestion = (
  questionId: number,
  box: CropBox,
  stemMd?: string,
): Promise<{ question: PageQuestion }> =>
  apiFetch<{ question: PageQuestion }>(`/questions/${questionId}/crop`, {
    method: 'POST',
    body: JSON.stringify({ box, ...(stemMd ? { stemMd } : {}) }),
  })

/**
 * 纠错动作 3（空页专用）：页级框选补题（api-spec §5.2 v1.2，来源 CI-11）。
 * `questionCount=0` / `needs_review` 的空页没有任何 questionId，只有这条通道可用。
 */
export const cropPage = (
  pageId: number,
  box: CropBox,
  stemMd?: string,
): Promise<{ question: PageQuestion }> =>
  apiFetch<{ question: PageQuestion }>(`/pages/${pageId}/crop`, {
    method: 'POST',
    body: JSON.stringify({ box, ...(stemMd ? { stemMd } : {}) }),
  })
