import { useAuthStore } from '@/stores/auth'
import { notifyAuthLost } from './session-events'
import type { ApiErrorBody, AuthTokens } from './types'

export class ApiError extends Error {
  constructor(
    readonly code: string,
    message: string,
    readonly details: Record<string, unknown> | null,
    readonly traceId: string,
    readonly status: number,
  ) {
    super(message)
    this.name = 'ApiError'
  }
}

const BASE: string = import.meta.env.VITE_API_BASE || '/api'

/** 单飞刷新：并发 GLEAN-1002 共享同一 Promise（api-spec §2.7 / frontend-guide §6） */
let refreshing: Promise<boolean> | null = null

export function refreshOnce(): Promise<boolean> {
  refreshing ??= (async () => {
    const auth = useAuthStore()
    const refreshToken = auth.refreshToken
    if (!refreshToken) return false
    try {
      const res = await fetch(`${BASE}/auth/refresh`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json; charset=utf-8' },
        body: JSON.stringify({ refreshToken }),
      })
      if (!res.ok) return false
      const data = (await res.json()) as AuthTokens
      auth.setTokens(data.accessToken, data.refreshToken) // 轮换：旧 refresh 立即失效
      return true
    } catch {
      return false
    }
  })().finally(() => {
    refreshing = null
  })
  return refreshing
}

export interface ApiFetchInit extends RequestInit {
  /** 是否允许在 1002 后刷新并重放；重放只做一次（guide §6） */
  retry?: boolean
}

export async function apiFetch<T>(path: string, init: ApiFetchInit = {}): Promise<T> {
  const { retry, ...rest } = init
  const headers = new Headers(rest.headers)
  if (rest.body != null && !(rest.body instanceof FormData) && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json; charset=utf-8')
  }
  const auth = useAuthStore()
  if (auth.accessToken) headers.set('Authorization', `Bearer ${auth.accessToken}`)

  const res = await fetch(withInject(path), { ...rest, headers })

  if (res.status === 204) return undefined as T
  if (res.ok) return (await res.json()) as T

  const body = (await res.json().catch(() => null)) as ApiErrorBody | null
  const err = new ApiError(
    body?.code ?? 'GLEAN-9002',
    body?.message ?? '',
    body?.details ?? null,
    body?.traceId ?? res.headers.get('X-Trace-Id') ?? '',
    res.status,
  )

  if (err.code === 'GLEAN-1002' && retry !== false) {
    if (await refreshOnce()) return apiFetch<T>(path, { ...init, retry: false })
    auth.clear()
    notifyAuthLost()
  } else if (err.code === 'GLEAN-1001' || err.code === 'GLEAN-1005') {
    auth.clear()
    notifyAuthLost()
  }

  throw err
}

/** 幂等键只用于 POST /api/pages（api-spec §2.6） */
export const newIdempotencyKey = (): string => crypto.randomUUID()

/**
 * mock 注入开关透传（frontend-guide §16.1）：页面 URL 带 ?inject=GLEAN-xxxx 时，
 * 每个接口请求自动带上同名参数；生产后端忽略未知参数，所以不是业务分支。
 */
export function withInject(path: string): string {
  const inject = new URLSearchParams(window.location.search).get('inject')
  if (!inject) return `${BASE}${path}`
  const separator = path.includes('?') ? '&' : '?'
  return `${BASE}${path}${separator}inject=${encodeURIComponent(inject)}`
}


export const apiBase = (): string => BASE
