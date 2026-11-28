<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { getMyStats, type MyStats } from '@/api/me'
import { COPY } from '@/utils/copy'

const auth = useAuthStore()
const router = useRouter()

const stats = ref<MyStats | null>(null)
const loading = ref(false)
const failed = ref(false)

/**
 * 「我的」页的六组数字**只来自 `GET /api/me/stats`**（api-spec v1.29 §5.9）。
 * 纪律：不许再用 5 个列表接口各自 count 拼算——那样既慢又会和主页面的口径打架。
 */
interface StatCard {
  key: string
  label: string
  value: string
  hint: string
}

const cards = computed<StatCard[]>(() => {
  const s = stats.value
  if (!s) return []
  return [
    {
      key: 'questions',
      label: COPY.me.questionsLabel,
      value: `${s.questions.total}`,
      hint: `${COPY.me.questionsHint} ${s.questions.solved}${COPY.me.unitSuffix}`,
    },
    {
      key: 'sediments',
      label: COPY.me.sedimentsLabel,
      value: `${s.sediments.total}`,
      hint: `${COPY.me.sedimentsHint} ${s.sediments.pending}${COPY.me.unitSuffix}`,
    },
    {
      key: 'cards',
      label: COPY.me.cardsLabel,
      value: `${s.cards.total}`,
      hint: COPY.me.cardUnitSuffix,
    },
    {
      key: 'reviews',
      label: COPY.me.reviewsLabel,
      value: `${s.reviews.dueToday}`,
      hint: `${COPY.me.reviewsCompleted} ${s.reviews.completed7d}${COPY.me.unitSuffix}`,
    },
    {
      key: 'mastery',
      label: COPY.me.masteryLabel,
      value: `${s.mastery.touched}`,
      hint: `${COPY.me.masteryHint} ${s.mastery.mastered}${COPY.me.unitSuffix}`,
    },
    {
      key: 'active',
      label: COPY.me.activeLabel,
      value: `${s.active.streakDays}`,
      hint: `${COPY.me.activeDays7d} ${s.active.days7d}${COPY.me.dayUnitSuffix}`,
    },
  ]
})

async function loadStats(): Promise<void> {
  loading.value = true
  failed.value = false
  try {
    stats.value = await getMyStats()
  } catch {
    // 500 / 断网都走这里：显示占位，绝不拿旧数字或 0 冒充真实值
    stats.value = null
    failed.value = true
  } finally {
    loading.value = false
  }
}

async function logout(): Promise<void> {
  await auth.logout()
  ElMessage.success(COPY.auth.logoutDone)
  await router.replace('/login')
}

onMounted(() => {
  void loadStats()
})
</script>

<template>
  <section class="glean-page profile">
    <h1 class="glean-h1" tabindex="-1">{{ COPY.titles.me }}</h1>

    <div class="glean-card profile-card">
      <dl class="profile-list">
        <div class="profile-row">
          <dt>{{ COPY.auth.displayName }}</dt>
          <dd>{{ auth.me?.displayName ?? '—' }}</dd>
        </div>
        <div class="profile-row">
          <dt>{{ COPY.auth.username }}</dt>
          <dd>{{ auth.me?.username ?? '—' }}</dd>
        </div>
      </dl>
      <ElButton :loading="auth.loadingMe" @click="logout">{{ COPY.auth.logout }}</ElButton>
    </div>

    <section class="profile-stats" aria-labelledby="profile-stats-title">
      <div class="profile-stats__head">
        <h2 id="profile-stats-title" class="profile-stats__title">{{ COPY.me.statsTitle }}</h2>
        <el-button
          v-if="failed"
          link
          size="small"
          :loading="loading"
          class="profile-stats__retry"
          @click="loadStats"
        >{{ COPY.me.statsRetry }}</el-button>
      </div>
      <p class="profile-stats__intro">{{ COPY.me.statsIntro }}</p>

      <el-alert v-if="failed" type="info" :closable="false" show-icon :title="COPY.me.statsLoadFailed" />

      <div v-else-if="cards.length > 0" class="profile-stats__grid">
        <article v-for="card in cards" :key="card.key" class="stat-card">
          <p class="stat-card__label">{{ card.label }}</p>
          <p class="stat-card__value">{{ card.value }}</p>
          <p class="stat-card__hint">{{ card.hint }}</p>
        </article>
      </div>
      <div v-else-if="loading" class="profile-stats__loading" role="status">{{ COPY.me.statsLoading }}</div>
    </section>
  </section>
</template>

<style scoped>
.profile {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.profile-card {
  display: flex;
  flex-direction: column;
  gap: 20px;
  padding: 24px;
}

.profile-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
  margin: 0;
}

.profile-row {
  display: grid;
  grid-template-columns: 88px minmax(0, 1fr);
  gap: 12px;
  font-size: 14px;
}

.profile-row dt {
  color: var(--glean-text-muted);
}

.profile-row dd {
  margin: 0;
}

.profile-stats {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.profile-stats__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.profile-stats__title {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
}

.profile-stats__intro {
  margin: 0;
  font-size: 13px;
  color: var(--glean-text-muted);
}

.profile-stats__grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
}

.profile-stats__loading {
  font-size: 13px;
  color: var(--glean-text-muted);
}

.stat-card {
  border: 1px solid var(--glean-border);
  border-radius: 10px;
  background: #fff;
  padding: 14px 16px;
}

.stat-card__label {
  margin: 0;
  font-size: 12px;
  color: var(--glean-text-muted);
}

.stat-card__value {
  margin: 6px 0 4px;
  font-size: 24px;
  font-weight: 600;
  line-height: 1.2;
}

.stat-card__hint {
  margin: 0;
  font-size: 12px;
  color: var(--glean-text-muted);
}

@media (max-width: 1023px) {
  .profile-stats__grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 767px) {
  .profile-stats__grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
