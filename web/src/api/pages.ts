import { apiFetch } from './request'
import type { CreatePageResult, PageDetail, PageQuestion, PageSource } from './types'

export interface CreatePageImageInput {
  file: Blob
  filename: string
  source: PageSource
  /** 学科码来自 `GET /api/meta/subjects`（v1.29 运行时词表），不是写死的枚举 */
  subject?: string
  hint?: string
}

/** v1.29：纯文本建页（`text` 与 `file` 二选一，无图时 `source` 必须是 `PASTE`） */
export interface CreatePageTextInput {
  text: string
  subject?: string
  hint?: string
}

export type CreatePageInput = CreatePageImageInput | CreatePageTextInput

function isTextInput(input: CreatePageInput): input is CreatePageTextInput {
  return 'text' in input
}

/**
 * POST /api/pages
 * 201 是唯一正常结果；2003/2005/模型拆题失败都是 201 软降级（api-spec §5.2 v1.1），
 * 所以这里不做 201/422 二选一，调用方只看 page.status。
 *
 * v1.29 起支持纯文本：`text` 与 `file` 二选一，前端**不允许**两者同时传（契约 §5.2 `GLEAN-2009`），
 * 所以这里用两个入参形态把它们在类型层就分开，调用方不可能传错。
 */
export function createPage(input: CreatePageInput, idempotencyKey: string): Promise<CreatePageResult> {
  const form = new FormData()
  if (isTextInput(input)) {
    form.append('text', input.text)
    form.append('source', 'PASTE')
  } else {
    form.append('file', input.file, input.filename)
    form.append('source', input.source)
  }
  if (input.subject) form.append('subject', input.subject)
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
