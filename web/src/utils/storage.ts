import type { Me } from '@/api/types'

const ACCESS_TOKEN = 'glean.accessToken'
const REFRESH_TOKEN = 'glean.refreshToken'
const SIDEBAR_COLLAPSED = 'glean.sidebarCollapsed'
const PROFILE_HINT_DISMISSED = 'glean.profileHintDismissed'
const IDEMPOTENCY_KEY = 'glean.idempotencyKey'
const LAST_PAGE_ID = 'glean.lastPageId'

export const storage = {
  getAccessToken: (): string | null => localStorage.getItem(ACCESS_TOKEN),
  setAccessToken: (token: string | null): void => {
    if (token === null) localStorage.removeItem(ACCESS_TOKEN)
    else localStorage.setItem(ACCESS_TOKEN, token)
  },
  getRefreshToken: (): string | null => localStorage.getItem(REFRESH_TOKEN),
  setRefreshToken: (token: string | null): void => {
    if (token === null) localStorage.removeItem(REFRESH_TOKEN)
    else localStorage.setItem(REFRESH_TOKEN, token)
  },
  getSidebarCollapsed: (): boolean => localStorage.getItem(SIDEBAR_COLLAPSED) === '1',
  setSidebarCollapsed: (collapsed: boolean): void => {
    localStorage.setItem(SIDEBAR_COLLAPSED, collapsed ? '1' : '0')
  },
  isProfileHintDismissed: (): boolean => localStorage.getItem(PROFILE_HINT_DISMISSED) === '1',
  dismissProfileHint: (): void => localStorage.setItem(PROFILE_HINT_DISMISSED, '1'),
  getLastPageId: (): number | null => {
    const raw = localStorage.getItem(LAST_PAGE_ID)
    if (!raw) return null
    const value = Number.parseInt(raw, 10)
    return Number.isFinite(value) ? value : null
  },
  setLastPageId: (pageId: number | null): void => {
    if (pageId === null) localStorage.removeItem(LAST_PAGE_ID)
    else localStorage.setItem(LAST_PAGE_ID, String(pageId))
  },
  getIdempotencyKey: (): string | null => localStorage.getItem(IDEMPOTENCY_KEY),
  setIdempotencyKey: (key: string | null): void => {
    if (key === null) localStorage.removeItem(IDEMPOTENCY_KEY)
    else localStorage.setItem(IDEMPOTENCY_KEY, key)
  },
}

/**
 * 只持久化「username 之外不得持久化身份信息」（api-spec §5.1）。
 * 这里不缓存 Me 对象，避免把 profile 落到 localStorage。
 */
export type PersistedIdentity = Pick<Me, 'id' | 'username' | 'displayName'> | null
