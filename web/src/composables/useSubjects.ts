import { computed, ref } from 'vue'
import { getSubjects, refreshSubjects, type SubjectEntry } from '@/api/meta'
import { COPY } from '@/utils/copy'

/**
 * 学科词表的唯一入口（api-spec v1.29 §5.9 `GET /api/meta/subjects`）。
 *
 * 纪律：下拉选项**不得写死**——管理员在词表里加一项，前端手刷就该出现。
 * 状态放在模块级，多处下拉共享同一次请求；`刷新学科` 走 `refreshSubjects()`（清缓存再拉）。
 */

const entries = ref<SubjectEntry[]>([])
const loading = ref(false)
const failed = ref(false)
let inflight: Promise<void> | null = null

/** 词表拿不到时的兜底标签：只覆盖契约里的两个已知码，其余原样显示 code */
function fallbackLabel(code: string): string {
  if (code === 'MATH') return COPY.workbench.subjectMath
  if (code === 'NETWORK') return COPY.workbench.subjectNetwork
  return code
}

async function load(force = false): Promise<void> {
  if (inflight !== null) return inflight
  loading.value = true
  const request = (force ? refreshSubjects() : getSubjects())
    .then((rows) => {
      entries.value = rows
      failed.value = false
    })
    .catch(() => {
      failed.value = true
      entries.value = []
    })
    .finally(() => {
      loading.value = false
      inflight = null
    })
  inflight = request
  return request
}

export function useSubjects() {
  const options = computed(() => entries.value.map((entry) => ({ code: entry.code, label: entry.label })))

  const hasOptions = computed(() => options.value.length > 0)

  /**
   * 第一个学科码（词表按 sortOrder 排序，所以这就是「默认学科」）；词表空则空串。
   * 不写死 `'MATH'`——词表里没有的码不该被前端凭空造出来。
   */
  const defaultSubject = computed(() => entries.value[0]?.code ?? '')

  function labelOf(code: string): string {
    const hit = entries.value.find((entry) => entry.code === code)
    return hit ? hit.label : fallbackLabel(code)
  }

  /**
   * 严格取标签：词表命中才返回 label，否则 `null`。
   * 用于「宁可不出徽标，也不把原始 code 露给用户」的位置（如待定区卡片徽标）。
   */
  function labelOrNull(code: string): string | null {
    const hit = entries.value.find((entry) => entry.code === code)
    return hit ? hit.label : null
  }

  return {
    entries,
    options,
    hasOptions,
    loading,
    failed,
    defaultSubject,
    labelOf,
    labelOrNull,
    load,
    refresh: () => load(true),
  }
}
