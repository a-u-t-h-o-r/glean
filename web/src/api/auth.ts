import { apiFetch } from './request'
import type { AuthSessionResult, Me } from './types'

export interface LoginPayload {
  username: string
  password: string
}

export interface RegisterPayload extends LoginPayload {
  displayName: string
}

/** api-spec §5.1（5 个端点） */
export const authApi = {
  register: (payload: RegisterPayload): Promise<AuthSessionResult> =>
    apiFetch('/auth/register', { method: 'POST', body: JSON.stringify(payload) }),

  login: (payload: LoginPayload): Promise<AuthSessionResult> =>
    apiFetch('/auth/login', { method: 'POST', body: JSON.stringify(payload) }),

  logout: (refreshToken: string | null): Promise<void> =>
    apiFetch('/auth/logout', { method: 'POST', body: JSON.stringify({ refreshToken }), retry: false }),

  me: (): Promise<Me> => apiFetch('/auth/me'),
}
