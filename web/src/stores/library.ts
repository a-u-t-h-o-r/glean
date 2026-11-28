import { ref } from 'vue'
import { defineStore } from 'pinia'
import { getPendingCount } from '@/api/sediments'

/** 侧栏待定区角标：只要条数（GET /api/sediments/pending 的 total） */
export const useLibraryStore = defineStore('library', () => {
  const pendingCount = ref(0)
  const loading = ref(false)

  async function refreshPendingCount(): Promise<void> {
    if (loading.value) return
    loading.value = true
    try {
      pendingCount.value = await getPendingCount()
    } catch {
      /* 角标失败不影响主流程，保持上一次的值 */
    } finally {
      loading.value = false
    }
  }

  return { pendingCount, loading, refreshPendingCount }
})
