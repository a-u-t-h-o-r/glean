import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { getAdminStats, isForbidden, type AdminStats } from '@/api/admin'
import { useAuthStore } from '@/stores/auth'

/**
 * 管理台能力探测与看板数据。
 *
 * 为什么要「探测」而不是读 `me.role`：`app_user.role` 落在 api-spec v1.28，
 * 当前后端没有该字段（`Me` 里 role 是可选的）。所以：
 *  1. 如果 `me.role === 'ADMIN'` → 直接判定为管理员；
 *  2. 否则用一次 `GET /api/admin/stats` 探测：403 → 非管理员、200 → 管理员；
 *  3. 其它错误（网络/500）→ 视为「未知」，不缓存，下次再试。
 */
export type AdminCapability = 'unknown' | 'admin' | 'denied'

export const useAdminStore = defineStore('admin', () => {
  const capability = ref<AdminCapability>('unknown')
  const stats = ref<AdminStats | null>(null)
  const loading = ref(false)
  const error = ref<string | null>(null)
  let probing: Promise<AdminCapability> | null = null

  const isAdmin = computed(() => capability.value === 'admin')

  function reset(): void {
    capability.value = 'unknown'
    stats.value = null
    error.value = null
  }

  async function ensure(): Promise<AdminCapability> {
    if (capability.value !== 'unknown') return capability.value
    if (probing) return probing
    const auth = useAuthStore()
    const role = auth.me?.role ?? null
    if (role === 'ADMIN') {
      capability.value = 'admin'
      return capability.value
    }
    probing = (async (): Promise<AdminCapability> => {
      try {
        const next = await getAdminStats()
        stats.value = next
        capability.value = 'admin'
      } catch (cause) {
        capability.value = isForbidden(cause) ? 'denied' : 'unknown'
      } finally {
        probing = null
      }
      return capability.value
    })()
    return probing
  }

  async function loadStats(): Promise<void> {
    loading.value = true
    error.value = null
    try {
      stats.value = await getAdminStats()
      capability.value = 'admin'
    } catch (cause) {
      if (isForbidden(cause)) {
        capability.value = 'denied'
        error.value = null
        return
      }
      error.value = cause instanceof Error ? cause.message : null
    } finally {
      loading.value = false
    }
  }

  return { capability, stats, loading, error, isAdmin, ensure, loadStats, reset }
})
