import { apiFetch } from './request'

/** 枚举键 → 值 → 中文标签（api-spec §5.9 v1.8：服务端**可**返回，缺失时前端回退本地映射） */
export type EnumLabels = Record<string, Record<string, string>>

export interface MetaEnums {
  /** 未知枚举位一律宽松读，只有 labels 参与渲染 */
  [key: string]: unknown
  labels: EnumLabels | null
}

let cached: Promise<MetaEnums> | null = null

/**
 * `GET /api/meta/enums`。全站只要一份，失败后允许重试（清缓存）。
 * labels 是可选增强：调用方必须准备本地兜底，不能因为缺 labels 就渲染成裸枚举键。
 */
export function getMetaEnums(): Promise<MetaEnums> {
  if (cached === null) {
    const request = apiFetch<MetaEnums>('/meta/enums').then((data) => ({
      ...data,
      labels: data.labels ?? null,
    }))
    cached = request
    request.catch(() => {
      cached = null
    })
  }
  return cached
}

/** 某个枚举值的服务端标签；没有就返回 null，由调用方回退本地文案 */
export function labelOf(labels: EnumLabels | null, enumKey: string, value: string): string | null {
  const text = labels?.[enumKey]?.[value]
  return typeof text === 'string' && text.length > 0 ? text : null
}

/** 学科词表条目（api-spec v1.29 §5.9 `GET /api/meta/subjects`，只回 ACTIVE、按 sortOrder 升序） */
export interface SubjectEntry {
  code: string
  label: string
  questionCount: number
  sortOrder: number
}

let subjectsCache: Promise<SubjectEntry[]> | null = null

/**
 * `GET /api/meta/subjects`：建页下拉与「改学科」下拉的**唯一**数据源。
 *
 * 纪律（v1.26 起）：前端不得写死学科列表——管理员加一个词条，前端手刷就该出现。
 * 会话内缓存一份；`refreshSubjects()` 用于「手刷」按钮。
 */
export function getSubjects(): Promise<SubjectEntry[]> {
  if (subjectsCache === null) {
    const request = apiFetch<SubjectEntry[]>('/meta/subjects').then((rows) =>
      [...rows].sort((a, b) => a.sortOrder - b.sortOrder || a.code.localeCompare(b.code)),
    )
    subjectsCache = request
    request.catch(() => {
      subjectsCache = null
    })
  }
  return subjectsCache
}

/** 丢掉缓存，下次 `getSubjects()` 重新拉（失败也允许重试） */
export function refreshSubjects(): Promise<SubjectEntry[]> {
  subjectsCache = null
  return getSubjects()
}

