<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { getReviewStats } from '@/api/reviews'
import { ApiError } from '@/api/request'
import { COPY } from '@/utils/copy'
import type { ReviewStats } from '@/api/types'

const stats = ref<ReviewStats | null>(null)
const loading = ref(false)
const error = ref<ApiError | null>(null)

const distribution = computed(() => {
  const raw = stats.value?.masteryDistribution ?? {}
  return [
    { key: '0', label: COPY.review.mastery0, count: raw['0'] ?? 0 },
    { key: '1', label: COPY.review.mastery1, count: raw['1'] ?? 0 },
    { key: '2', label: COPY.review.mastery2, count: raw['2'] ?? 0 },
    { key: '3', label: COPY.review.mastery3, count: raw['3'] ?? 0 },
  ]
})

const nextDueText = computed(() => stats.value?.nextDueAt?.slice(0, 16).replace('T', ' ') ?? COPY.review.noNextDue)

async function load(): Promise<void> {
  loading.value = true
  error.value = null
  try {
    stats.value = await getReviewStats()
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
  <div class="glean-page review-stats">
    <header class="stats-head">
      <h1 class="glean-h1" tabindex="-1">{{ COPY.titles.reviewStats }}</h1>
      <router-link to="/review">
        <el-button size="small" text>{{ COPY.review.backHome }}</el-button>
      </router-link>
    </header>

    <el-alert v-if="error" type="error" :closable="false" show-icon :title="COPY.review.loadFailed">
      <p class="stats-error">{{ error.message }} <code>{{ error.code }}</code></p>
    </el-alert>

    <div v-loading="loading" class="stats-grid">
      <div class="stats-cell">
        <span class="stats-cell__label">{{ COPY.review.dueToday }}</span>
        <span class="stats-cell__value">{{ stats?.dueToday ?? 0 }}</span>
      </div>
      <div class="stats-cell">
        <span class="stats-cell__label">{{ COPY.review.learnedTotal }}</span>
        <span class="stats-cell__value">{{ stats?.learnedTotal ?? 0 }}</span>
      </div>
      <div class="stats-cell">
        <span class="stats-cell__label">{{ COPY.review.streakDays }}</span>
        <span class="stats-cell__value">{{ stats?.streakDays ?? 0 }}</span>
      </div>
      <div class="stats-cell">
        <span class="stats-cell__label">{{ COPY.review.nextDueAt }}</span>
        <span class="stats-cell__value stats-cell__value--text">{{ nextDueText }}</span>
      </div>
    </div>

    <div class="stats-dist">
      <p class="stats-dist__title">{{ COPY.review.masteryDist }}</p>
      <ul class="stats-dist__list">
        <li v-for="row in distribution" :key="row.key" class="stats-dist__row">
          <span class="stats-dist__label">{{ row.label }}</span>
          <span class="stats-dist__bar">
            <span class="stats-dist__fill" :style="{ width: `${Math.min(100, row.count * 10)}%` }" />
          </span>
          <span class="stats-dist__count">{{ row.count }}</span>
        </li>
      </ul>
    </div>
  </div>
</template>

<style scoped>
.stats-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.stats-error {
  margin: 4px 0 0;
  font-size: 13px;
}

.stats-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
  min-height: 60px;
}

.stats-cell {
  border: 1px solid var(--glean-border);
  border-radius: 10px;
  padding: 12px;
  background: #fff;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.stats-cell__label {
  font-size: 13px;
  color: var(--glean-text-muted);
}

.stats-cell__value {
  font-size: 22px;
  font-weight: 500;
  color: var(--glean-text);
}

.stats-cell__value--text {
  font-size: 14px;
}

.stats-dist {
  margin-top: 12px;
  border: 1px solid var(--glean-border);
  border-radius: 10px;
  padding: 12px;
  background: #fff;
}

.stats-dist__title {
  margin: 0 0 8px;
  font-size: 13px;
  color: var(--glean-text-muted);
}

.stats-dist__list {
  margin: 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.stats-dist__row {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
}

.stats-dist__label {
  min-width: 48px;
  color: var(--glean-text);
}

.stats-dist__bar {
  flex: 1;
  height: 8px;
  border-radius: 999px;
  background: var(--glean-border);
  overflow: hidden;
}

.stats-dist__fill {
  display: block;
  height: 100%;
  background: var(--glean-accent);
}

.stats-dist__count {
  min-width: 32px;
  text-align: right;
  color: var(--glean-text-muted);
}
</style>
