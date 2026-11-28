import { apiFetch } from './request'

/**
 * 「我的」页统计（api-spec v1.29 §5.9 `GET /api/me/stats`）。
 *
 * 纪律：这是「我的」页**唯一**数据来源——不许在前端用列表接口自己拼算（会多打 5 个请求，
 * 且口径容易与后端漂移）。空账号后端返回全零对象，不返回 null、不 404。
 */
export interface MyStatsQuestions {
  total: number
  solved: number
}

export interface MyStatsSediments {
  total: number
  pending: number
  confirmed: number
}

export interface MyStatsCards {
  total: number
}

export interface MyStatsReviews {
  dueToday: number
  completed7d: number
}

export interface MyStatsMastery {
  touched: number
  mastered: number
}

export interface MyStatsActive {
  streakDays: number
  days7d: number
}

export interface MyStats {
  questions: MyStatsQuestions
  sediments: MyStatsSediments
  cards: MyStatsCards
  reviews: MyStatsReviews
  mastery: MyStatsMastery
  active: MyStatsActive
}

export function getMyStats(): Promise<MyStats> {
  return apiFetch<MyStats>('/me/stats')
}
