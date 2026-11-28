/**
 * 认证失效的「出口」：request.ts 不能直接 import router（会形成 init 期循环），
 * 由 router 装配后注册回调（frontend-guide §6 的 toLogin()）。
 */
type AuthLostHandler = () => void

let handler: AuthLostHandler | null = null

export function setAuthLostHandler(next: AuthLostHandler): void {
  handler = next
}

export function notifyAuthLost(): void {
  handler?.()
}
