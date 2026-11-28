<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import MarkdownView from '@/components/MarkdownView.vue'
import { getReviewSession, listDue, recordReview } from '@/api/reviews'
import { ApiError } from '@/api/request'
import { useReviewStore } from '@/stores/review'
import { COPY } from '@/utils/copy'
import type { ReviewResult } from '@/api/types'

const props = defineProps<{ sessionId: string }>()
const router = useRouter()
const store = useReviewStore()

const loading = ref(false)
const submitting = ref(false)
const error = ref<ApiError | null>(null)
const answerOpen = ref(false)
const elapsedTick = ref(0)
let tickTimer: number | undefined

const sessionId = computed(() => Number(props.sessionId))
const item = computed(() => store.current)
const progress = computed(() => ({
  index: Math.min(store.currentIndex + 1, store.itemCount),
  total: store.itemCount,
}))
const elapsedText = computed(() => {
  // elapsedTick 只是为了让「用时」每秒重算
  void elapsedTick.value
  const seconds = Math.max(0, Math.round(store.elapsedMs() / 1000))
  const mm = String(Math.floor(seconds / 60)).padStart(2, '0')
  const ss = String(seconds % 60).padStart(2, '0')
  return `${mm}:${ss}`
})

const choices: { result: ReviewResult; label: string; hint: string; type: 'danger' | 'warning' | 'primary' | 'success' }[] = [
  { result: 'AGAIN', label: COPY.review.resultAgain, hint: COPY.review.resultAgainHint, type: 'danger' },
  { result: 'HARD', label: COPY.review.resultHard, hint: COPY.review.resultHardHint, type: 'warning' },
  { result: 'GOOD', label: COPY.review.resultGood, hint: COPY.review.resultGoodHint, type: 'primary' },
  { result: 'EASY', label: COPY.review.resultEasy, hint: COPY.review.resultEasyHint, type: 'success' },
]

async function bootstrap(): Promise<void> {
  loading.value = true
  error.value = null
  try {
    const detail = await getReviewSession(sessionId.value)
    if (store.sessionId !== sessionId.value) {
      // F5 或直接进场：尝试用到期列表还原题干（已评过的题不会出现，缺的只能跳过）
      let snapshot = store.items
      if (snapshot.length !== detail.itemCount) {
        const due = await listDue({ limit: 50 })
        snapshot = due.items
      }
      store.resume(sessionId.value, detail.itemCount, detail.doneCount, snapshot)
    }
    if (store.itemCount > 0 && store.currentIndex >= store.itemCount) {
      await router.replace(`/review/${sessionId.value}/result`)
    }
  } catch (cause) {
    error.value = cause instanceof ApiError ? cause : null
  } finally {
    loading.value = false
  }
}

async function rate(result: ReviewResult): Promise<void> {
  if (!item.value || submitting.value) return
  submitting.value = true
  error.value = null
  try {
    await recordReview(sessionId.value, item.value.reviewItemId, result, store.elapsedMs())
    store.advance()
    answerOpen.value = false
    if (store.currentIndex >= store.itemCount) {
      await router.push(`/review/${sessionId.value}/result`)
    }
  } catch (cause) {
    error.value = cause instanceof ApiError ? cause : null
  } finally {
    submitting.value = false
  }
}

onMounted(() => {
  void bootstrap()
  tickTimer = window.setInterval(() => {
    elapsedTick.value += 1
  }, 1000)
})

onBeforeUnmount(() => {
  if (tickTimer !== undefined) window.clearInterval(tickTimer)
})
</script>

<template>
  <div class="glean-page review-session">
    <header class="session-head">
      <h1 class="glean-h1" tabindex="-1">{{ COPY.titles.reviewSession }}</h1>
      <p class="session-progress">
        {{ COPY.review.progressPrefix }} {{ progress.index }} {{ COPY.review.progressMiddle }} {{ progress.total }}
        {{ COPY.review.progressSuffix }}
        <span class="session-elapsed">{{ COPY.review.elapsedLabel }} {{ elapsedText }}</span>
      </p>
    </header>

    <el-alert v-if="error" type="error" :closable="false" show-icon :title="COPY.review.recordFailed">
      <p class="session-error">{{ error.message }} <code>{{ error.code }}</code></p>
    </el-alert>

    <div v-loading="loading" class="session-body">
      <p v-if="!item && !loading" class="session-missing">{{ COPY.review.empty }}</p>

      <template v-if="item">
        <el-tag v-if="!item.imageAvailable" size="small" type="warning" class="session-flag">
          {{ COPY.review.imageUnavailable }}
        </el-tag>
        <div class="session-stem">
          <MarkdownView :source="item.stemMd" />
        </div>
        <div class="session-answer">
          <el-button size="small" @click="answerOpen = !answerOpen">
            {{ answerOpen ? COPY.review.hideAnswer : COPY.review.showAnswer }}
          </el-button>
          <div v-if="answerOpen" class="session-answer__body">
            <MarkdownView v-if="item.methodMd" :source="item.methodMd" />
            <p v-else class="session-missing">{{ COPY.review.answerMissing }}</p>
          </div>
        </div>

        <p class="session-rate-label">{{ COPY.review.submit }}</p>
        <div class="session-rate">
          <el-button
            v-for="choice in choices"
            :key="choice.result"
            :type="choice.type"
            :loading="submitting"
            @click="rate(choice.result)"
          >
            {{ choice.label }}
            <span class="session-rate__hint">{{ choice.hint }}</span>
          </el-button>
        </div>
      </template>
    </div>
  </div>
</template>

<style scoped>
.session-head {
  margin-bottom: 12px;
}

.session-progress {
  margin: 4px 0 0;
  font-size: 13px;
  color: var(--glean-text-muted);
}

.session-elapsed {
  margin-left: 12px;
}

.session-error {
  margin: 4px 0 0;
  font-size: 13px;
}

.session-body {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-height: 120px;
}

.session-missing {
  margin: 0;
  font-size: 13px;
  color: var(--glean-text-muted);
}

.session-flag {
  align-self: flex-start;
}

.session-stem,
.session-answer,
.session-rate {
  border: 1px solid var(--glean-border);
  border-radius: 10px;
  padding: 12px;
  background: #fff;
}

.session-answer__body {
  margin-top: 8px;
  border-top: 1px dashed var(--glean-border);
  padding-top: 8px;
}

.session-rate-label {
  margin: 0;
  font-size: 13px;
  color: var(--glean-text-muted);
}

.session-rate {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

.session-rate__hint {
  margin-left: 6px;
  font-size: 12px;
  opacity: 0.8;
}
</style>
