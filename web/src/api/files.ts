import { useAuthStore } from '@/stores/auth'
import { ApiError, withInject } from './request'

export type FileKind = 'page' | 'crop'

export interface BlobUrlHandle {
  url: string
  revoke: () => void
}

interface ErrorBody {
  code?: string
  message?: string
  details?: Record<string, unknown> | null
  traceId?: string | null
}

/**
 * 图片端点要带 Authorization，<img src> 无法加头，所以先 fetch 成 blob 再 createObjectURL（frontend-guide §11），
 * 用完必须 revoke，避免内存泄漏。
 *
 * 失败时抛 ApiError，调用方按 code 分流：`GLEAN-2001` 且 `details.expired=true` = 原图已过期，
 * 标「原图不可用」并**不重试**（api-spec §7.2 v1.4 双义、agent-todos-002 B12）。
 */
export async function loadFileBlobUrl(kind: FileKind, id: number): Promise<BlobUrlHandle> {
  const headers = new Headers()
  const auth = useAuthStore()
  if (auth.accessToken) headers.set('Authorization', `Bearer ${auth.accessToken}`)
  // withInject 内部会拼上 BASE，这里只传相对路径，否则会变成 /api/api/files/...
  const res = await fetch(withInject(`/files/${kind}/${id}`), { headers })
  if (!res.ok) {
    let body: ErrorBody | null = null
    try {
      body = (await res.json()) as ErrorBody
    } catch {
      body = null
    }
    throw new ApiError(
      body?.code ?? 'GLEAN-9002',
      body?.message ?? `load ${kind} ${id} failed: ${res.status}`,
      body?.details ?? null,
      body?.traceId ?? res.headers.get('X-Trace-Id') ?? '',
      res.status,
    )
  }
  const blob = await res.blob()
  const url = URL.createObjectURL(blob)
  return { url, revoke: () => URL.revokeObjectURL(url) }
}

/** 原图已过期（`GLEAN-2001` + `details.expired=true`）：只提示，不重试 */
export function isExpiredImage(cause: unknown): boolean {
  return cause instanceof ApiError && cause.code === 'GLEAN-2001' && cause.details?.expired === true
}
