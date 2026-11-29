<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { listQuestions } from '@/api/questions'
import { useSubjects } from '@/composables/useSubjects'
import { COPY } from '@/utils/copy'
import { summaryOf } from '@/utils/plain-math'
import type { Question } from '@/api/types'

/**
 * 消息内题目卡（B92 / 原 B59，api-spec §5.3）。
 *
 * 数据源是 `GET /api/questions?pageId=`，不是 `GET /api/pages/{id}`：
 * 这里只需要「这一页有哪些题、各自解到哪一步」，题目列表接口正好够用，
 * 也避免为了卡片去拉整页（含 detectNote 之类用不上的字段）。
 *
 * 不拿 pageId 猜题号、不配对 USER/ASSISTANT 两行（契约 §5.3 v1.33 双写同值）。
 */
const props = defineProps<{ pageId: number }>()

const { labelOrNull, load: loadSubjects } = useSubjects()

const questions = ref<Question[]>([])
const loading = ref(false)
const failed = ref(false)

/** 同一个 pageId 在会话里可能出现在多条消息上，按页缓存，避免来回切会话重复请求 */
const cache = new Map<number, Question[]>()

const hasRows = computed(() => questions.value.length > 0)

const SOLVE_STATE_KEY: Record<string, string> = {
  pending: COPY.workbench.statePending,
  running: COPY.workbench.stateRunning,
  done: COPY.workbench.stateDone,
  skipped: COPY.workbench.skip,
  failed: COPY.workbench.stateFailed,
  invalid: COPY.workbench.stateInvalid,
}

function stateLabel(state: Question['solveState']): string {
  return SOLVE_STATE_KEY[state] ?? state
}

function stemPreview(stemMd: string): string {
  return summaryOf(stemMd, 48)
}

async function load(force = false): Promise<void> {
  const cached = cache.get(props.pageId)
  if (cached && !force) {
    questions.value = cached
    return
  }
  loading.value = true
  failed.value = false
  try {
    const result = await listQuestions({ pageId: props.pageId, page: 1, size: 20 })
    questions.value = result.items
    cache.set(props.pageId, result.items)
  } catch {
    // 403/404 都走这里：显示一行文案，不留破图或空壳
    failed.value = true
    questions.value = []
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  void loadSubjects()
  void load()
})

watch(
  () => props.pageId,
  () => void load(),
)
</script>

<template>
  <section class="page-card" :data-page-id="pageId">
    <header class="page-card__head">
      <span class="page-card__title">{{ COPY.home.chatPageTitle }}</span>
      <span v-if="hasRows" class="page-card__count">{{ questions.length }}</span>
    </header>

    <p v-if="loading" class="page-card__hint">{{ COPY.common.loading }}</p>
    <p v-else-if="failed" class="page-card__hint">{{ COPY.home.chatPageFailed }}</p>
    <p v-else-if="!hasRows" class="page-card__hint">{{ COPY.home.chatPageEmpty }}</p>

    <ul v-else class="page-card__rows">
      <li v-for="item in questions" :key="item.id" class="page-card__row">
        <span class="page-card__index">#{{ item.orderIndex + 1 }}</span>
        <el-tag v-if="labelOrNull(item.subject)" size="small" type="info" effect="plain">
          {{ labelOrNull(item.subject) }}
        </el-tag>
        <span class="page-card__stem">{{ stemPreview(item.stemMd) }}</span>
        <span class="page-card__state">{{ stateLabel(item.solveState) }}</span>
        <router-link :to="`/questions/${item.id}`" class="page-card__link">{{ COPY.home.openQuestion }}</router-link>
      </li>
    </ul>
  </section>
</template>

<style scoped>
.page-card {
  margin-top: 8px;
  border: 1px solid var(--glean-border);
  border-radius: 8px;
  background: var(--el-bg-color, #fff);
  padding: 8px 12px 10px;
}

.page-card__head {
  display: flex;
  align-items: baseline;
  gap: 8px;
  margin-bottom: 6px;
}

.page-card__title {
  font-size: 13px;
  color: var(--glean-text-muted);
}

.page-card__count {
  font-size: 12px;
  color: var(--glean-text-muted);
  font-variant-numeric: tabular-nums;
}

.page-card__hint {
  margin: 0;
  font-size: 13px;
  color: var(--glean-text-muted);
}

.page-card__rows {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.page-card__row {
  display: grid;
  grid-template-columns: 36px auto minmax(0, 1fr) 64px 48px;
  align-items: center;
  gap: 8px;
  font-size: 13px;
}

.page-card__index {
  color: var(--glean-text-muted);
  font-variant-numeric: tabular-nums;
}

.page-card__stem {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.page-card__state {
  color: var(--glean-text-muted);
  font-size: 12px;
}

.page-card__link {
  color: var(--el-color-primary);
  text-decoration: none;
  font-size: 12px;
}

.page-card__link:hover {
  text-decoration: underline;
}

@media (max-width: 767px) {
  .page-card__row {
    grid-template-columns: 32px auto minmax(0, 1fr);
  }

  .page-card__state,
  .page-card__link {
    display: none;
  }
}
</style>
