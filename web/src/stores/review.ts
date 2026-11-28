import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import type { ReviewDueItem } from '@/api/types'

/**
 * 复习会话的本地快照（frontend-guide §13 允许的四个 store 之一）。
 * `POST /api/reviews/sessions` 返回的 items 只在创建时给一次，`GET /api/reviews/sessions/{id}`
 * 只回摘要与 records，所以刷题过程中靠这里保存题面；F5 之后退化为按 records 对齐的尽力恢复。
 */
export const useReviewStore = defineStore('review', () => {
  const sessionId = ref<number | null>(null)
  const itemCount = ref(0)
  const items = ref<ReviewDueItem[]>([])
  const currentIndex = ref(0)
  const startedAt = ref<number>(0)

  const current = computed<ReviewDueItem | null>(() => items.value[currentIndex.value] ?? null)
  const finished = computed(() => itemCount.value > 0 && currentIndex.value >= itemCount.value)

  function begin(id: number, snapshot: ReviewDueItem[]): void {
    sessionId.value = id
    items.value = snapshot
    itemCount.value = snapshot.length
    currentIndex.value = 0
    startedAt.value = Date.now()
  }

  /** 进入已存在的会话（F5 或从结果页返回）：只回填摘要，题干靠 items 是否还在 */
  function resume(id: number, count: number, doneCount: number, snapshot: ReviewDueItem[]): void {
    sessionId.value = id
    itemCount.value = count
    currentIndex.value = Math.min(doneCount, count)
    items.value = snapshot
    if (startedAt.value === 0) startedAt.value = Date.now()
  }

  function advance(): void {
    currentIndex.value += 1
  }

  function elapsedMs(): number {
    return startedAt.value === 0 ? 0 : Date.now() - startedAt.value
  }

  function clear(): void {
    sessionId.value = null
    itemCount.value = 0
    items.value = []
    currentIndex.value = 0
    startedAt.value = 0
  }

  return { sessionId, itemCount, items, currentIndex, startedAt, current, finished, begin, resume, advance, elapsedMs, clear }
})
