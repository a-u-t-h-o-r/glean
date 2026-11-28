import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { getAdminStats, isForbidden, type AdminStats } from '@/api/admin'
import { useAuthStore } from '@/stores/auth'

/**
 * 管理台能力判定与看板数据。
 *
 * `app_user.role` 自 api-spec **v1.26** 起就在 `GET /api/auth/me` 返回（A113），
 * 所以正常路径**不需要任何额外请求**：
 *  1. `me.role` 有值 → 直接定性（`ADMIN` → admin，其它 → denied）；
 *  2. 只有「还没拿到 `me`」才保持 `unknown`，此时用一次 `GET /api/admin/stats` 兜底探测；
 *     403 → denied、200 → admin；
 *  3. 探测遇到其它错误（网络/500）→ 继续 `unknown`，不缓存错误结论。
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
    // B79：role 有值就定性（USER 也是结论，直接 denied），只有「还没拿到 me」才去探测，
    // 否则普通用户每次硬刷新都会白吃一次 403。
    if (role) {
      capability.value = role === 'ADMIN' ? 'admin' : 'denied'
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
