<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { getReviewSession } from '@/api/reviews'
import { ApiError } from '@/api/request'
import { useReviewStore } from '@/stores/review'
import { COPY } from '@/utils/copy'
import type { ReviewSessionDetail } from '@/api/types'

const props = defineProps<{ sessionId: string }>()
const store = useReviewStore()

const detail = ref<ReviewSessionDetail | null>(null)
const loading = ref(false)
const error = ref<ApiError | null>(null)

const sessionId = computed(() => Number(props.sessionId))
const doneCount = computed(() => detail.value?.doneCount ?? store.currentIndex)
const itemCount = computed(() => detail.value?.itemCount ?? store.itemCount)
const endedText = computed(() => detail.value?.endedAt?.slice(0, 16).replace('T', ' ') ?? '—')

async function load(): Promise<void> {
  loading.value = true
  error.value = null
  try {
    detail.value = await getReviewSession(sessionId.value)
  } catch (cause) {
    error.value = cause instanceof ApiError ? cause : null
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  void load()
})
</script>

<template>
  <div class="glean-page review-result">
    <h1 class="glean-h1" tabindex="-1">{{ COPY.titles.reviewResult }}</h1>

    <el-alert v-if="error" type="error" :closable="false" show-icon :title="COPY.review.loadFailed">
      <p class="result-error">{{ error.message }} <code>{{ error.code }}</code></p>
    </el-alert>

    <div v-loading="loading" class="result-card">
      <p class="result-line">{{ COPY.review.sessionDone }}</p>
      <p class="result-count">
        {{ COPY.review.progressPrefix }} {{ doneCount }} / {{ itemCount }} {{ COPY.review.progressSuffix }}
      </p>
      <p class="result-ended">{{ COPY.review.nextDueAt }} {{ endedText }}</p>
      <div class="result-actions">
        <router-link to="/review">
          <el-button type="primary">{{ COPY.review.backHome }}</el-button>
        </router-link>
        <router-link to="/review/stats">
          <el-button text>{{ COPY.review.statsTitle }}</el-button>
        </router-link>
      </div>
    </div>
  </div>
</template>

<style scoped>
.result-error {
  margin: 4px 0 0;
  font-size: 13px;
}

.result-card {
  border: 1px solid var(--glean-border);
  border-radius: 10px;
  padding: 20px;
  background: #fff;
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-height: 80px;
}

.result-line {
  margin: 0;
  font-size: 16px;
}

.result-count {
  margin: 0;
  font-size: 14px;
  color: var(--glean-text);
}

.result-ended {
  margin: 0;
  font-size: 13px;
  color: var(--glean-text-muted);
}

.result-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 8px;
}
</style>
