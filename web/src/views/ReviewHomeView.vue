<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import MarkdownView from '@/components/MarkdownView.vue'
import { createReviewSession, listDue } from '@/api/reviews'
import { ApiError } from '@/api/request'
import { COPY } from '@/utils/copy'
import type { ReviewDueItem } from '@/api/types'

const router = useRouter()

const items = ref<ReviewDueItem[]>([])
const totalDue = ref(0)
const loading = ref(false)
const starting = ref(false)
const error = ref<ApiError | null>(null)
const expanded = ref<number[]>([])

const hasItems = computed(() => items.value.length > 0)

function isExpanded(reviewItemId: number): boolean {
  return expanded.value.includes(reviewItemId)
}

function toggle(reviewItemId: number): void {
  expanded.value = isExpanded(reviewItemId)
    ? expanded.value.filter((id) => id !== reviewItemId)
    : [...expanded.value, reviewItemId]
}

async function load(): Promise<void> {
  loading.value = true
  error.value = null
  try {
    const due = await listDue({ limit: 20 })
    items.value = due.items
    totalDue.value = due.totalDue
  } catch (cause) {
    error.value = cause instanceof ApiError ? cause : null
  } finally {
    loading.value = false
  }
}

async function startSession(): Promise<void> {
  starting.value = true
  error.value = null
  try {
    const session = await createReviewSession({ limit: 20 })
    if (session.itemCount === 0) {
      await load()
      return
    }
    await router.push(`/review/${session.id}`)
  } catch (cause) {
    error.value = cause instanceof ApiError ? cause : null
  } finally {
    starting.value = false
  }
}

onMounted(() => {
  void load()
})
</script>

<template>
  <div class="glean-page review-home">
    <header class="review-head">
      <h1 class="glean-h1" tabindex="-1">{{ COPY.titles.review }}</h1>
      <div class="review-head__actions">
        <el-button size="small" :loading="loading" @click="load">{{ COPY.review.refresh }}</el-button>
        <router-link to="/review/stats">
          <el-button size="small" text>{{ COPY.review.statsTitle }}</el-button>
        </router-link>
      </div>
    </header>
    <p class="review-intro">{{ COPY.review.homeIntro }}</p>

    <el-alert v-if="error" type="error" :closable="false" show-icon :title="COPY.review.loadFailed">
      <p class="review-error">{{ error.message }} <code>{{ error.code }}</code></p>
    </el-alert>

    <div v-if="hasItems" class="review-summary">
      <span class="review-summary__count">{{ COPY.review.totalPrefix }} {{ totalDue }} {{ COPY.review.totalSuffix }}</span>
      <el-button type="primary" :loading="starting" @click="startSession">{{ COPY.review.start }}</el-button>
    </div>

    <div v-loading="loading && !hasItems" class="review-list">
      <div v-if="!loading && !hasItems && !error" class="review-empty">
        <el-empty :description="COPY.review.empty" />
        <p class="review-empty__hint">{{ COPY.review.emptyHint }}</p>
        <router-link to="/workbench">
          <el-button>{{ COPY.review.goSolve }}</el-button>
        </router-link>
      </div>

      <article v-for="item in items" :key="item.reviewItemId" class="review-item">
        <header class="review-item__head">
          <el-tag size="small" type="info">{{ item.intervalDays }}d</el-tag>
          <span class="review-item__due">{{ item.dueAt.slice(0, 10) }}</span>
          <el-tag v-if="!item.imageAvailable" size="small" type="warning">
            {{ COPY.review.imageUnavailable }}
          </el-tag>
          <span class="review-item__spacer" />
          <el-button link size="small" @click="toggle(item.reviewItemId)">
            {{ isExpanded(item.reviewItemId) ? COPY.review.hideAnswer : COPY.review.showAnswer }}
          </el-button>
        </header>
        <div class="review-item__stem">
          <MarkdownView :source="item.stemMd" />
        </div>
        <div v-if="isExpanded(item.reviewItemId)" class="review-item__method">
          <MarkdownView v-if="item.methodMd" :source="item.methodMd" />
          <p v-else class="review-item__missing">{{ COPY.review.answerMissing }}</p>
        </div>
      </article>
    </div>
  </div>
</template>

<style scoped>
.review-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.review-head__actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.review-intro {
  margin: 4px 0 12px;
  font-size: 13px;
  color: var(--glean-text-muted);
}

.review-error {
  margin: 4px 0 0;
  font-size: 13px;
}

.review-summary {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px;
  margin-bottom: 12px;
  border: 1px solid var(--glean-border);
  border-radius: 10px;
  background: #fff;
}

.review-summary__count {
  font-size: 14px;
}

.review-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-height: 80px;
}

.review-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
}

.review-empty__hint {
  margin: 0 0 8px;
  font-size: 13px;
  color: var(--glean-text-muted);
}

.review-item {
  border: 1px solid var(--glean-border);
  border-radius: 10px;
  padding: 12px;
  background: #fff;
}

.review-item__head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}

.review-item__due {
  font-size: 12px;
  color: var(--glean-text-muted);
}

.review-item__spacer {
  flex: 1;
}

.review-item__method {
  border-top: 1px dashed var(--glean-border);
  margin-top: 8px;
  padding-top: 8px;
}

.review-item__missing {
  margin: 0;
  font-size: 13px;
  color: var(--glean-text-muted);
}
</style>
