<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { getMyStats, type MyStats } from '@/api/me'
import { COPY } from '@/utils/copy'
import { formatLocalDateTime } from '@/utils/datetime'
import CardListPanel from '@/components/CardListPanel.vue'

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()

const stats = ref<MyStats | null>(null)
const loading = ref(false)
const failed = ref(false)

/**
 * B72/B73：卡片列表并入本页，`/cards` 重定向到 `/me?tab=cards`。
 * 页签状态与 URL 双向同步，刷新/回退都停在同一个页签。
 */
type TabName = 'stats' | 'cards'
const tab = ref<TabName>(route.query.tab === 'cards' ? 'cards' : 'stats')

watch(tab, (next) => {
  void router.replace({
    query: { ...route.query, tab: next === 'cards' ? 'cards' : undefined },
  })
})

watch(
  () => route.query.tab,
  (query) => {
    const next: TabName = query === 'cards' ? 'cards' : 'stats'
    if (next !== tab.value) tab.value = next
  },
)

/**
 * 账号区展示（agent-todos-028 B91）：`GET /api/auth/me` 已有 `createdAt` 与 `role`，不需要新端点。
 * - 注册时间按**浏览器本地时区**渲染成 `YYYY-MM-DD HH:mm`，不直接甩 UTC 原文；
 * - `role` 只用于展示：仅 ADMIN 显示徽标，USER 不显示（管理台准入仍以 `/api/admin/**` 的 403 为准）。
 */
const createdAtText = computed(() => formatLocalDateTime(auth.me?.createdAt) ?? COPY.me.createdAtUnknown)
const isAdmin = computed(() => auth.me?.role === 'ADMIN')

/**
 * 统计数字**只来自 `GET /api/me/stats`**（api-spec v1.29 §5.9）。
 * 纪律：不许用 5 个列表接口各自 count 拼算——既慢又会和别处口径打架。
 * B75：取不到时一律显示「—」，不拿 0 或旧值冒充。
 */
interface StatItem {
  key: string
  label: string
  value: string
  hint: string
}

const unavailable = COPY.me.statsUnavailable

const items = computed<StatItem[]>(() => {
  const s = stats.value
  const show = (value: string | number): string => (s ? `${value}` : unavailable)
  return [
    {
      key: 'questions',
      label: COPY.me.questionsLabel,
      value: show(s?.questions.total ?? 0),
      hint: COPY.me.totalQuestionsHint,
    },
    {
      key: 'solved',
      label: COPY.me.solvedLabel,
      value: show(s?.questions.solved ?? 0),
      hint: COPY.me.solvedHint,
    },
    {
      key: 'sediments',
      label: COPY.me.sedimentsLabel,
      value: show(s?.sediments.total ?? 0),
      hint: COPY.me.totalSedimentsHint,
    },
    {
      key: 'pending',
      label: COPY.me.pendingLabel,
      value: show(s?.sediments.pending ?? 0),
      hint: COPY.me.pendingHint,
    },
    {
      key: 'cards',
      label: COPY.me.cardsLabel,
      value: show(s?.cards.total ?? 0),
      hint: COPY.me.cardsHint,
    },
    {
      key: 'due',
      label: COPY.me.dueLabel,
      value: show(s?.reviews.dueToday ?? 0),
      hint: COPY.me.dueHint,
    },
    {
      key: 'mastered',
      label: COPY.me.masteredLabel,
      value: show(s?.mastery.mastered ?? 0),
      hint: COPY.me.masteredHint,
    },
    {
      key: 'streak',
      label: COPY.me.streakLabel,
      value: show(s?.active.streakDays ?? 0),
      hint: COPY.me.streakHint,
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
      <div class="profile-card__head">
        <h2 class="profile-card__title">{{ COPY.me.accountTitle }}</h2>
        <el-tag v-if="isAdmin" type="warning" effect="plain" class="profile-card__role">
          {{ COPY.me.roleBadgeAdmin }}
        </el-tag>
      </div>
      <dl class="profile-list">
        <div class="profile-row">
          <dt>{{ COPY.auth.displayName }}</dt>
          <dd>{{ auth.me?.displayName ?? '—' }}</dd>
        </div>
        <div class="profile-row">
          <dt>{{ COPY.auth.username }}</dt>
          <dd>{{ auth.me?.username ?? '—' }}</dd>
        </div>
        <div class="profile-row">
          <dt>{{ COPY.me.createdAtLabel }}</dt>
          <dd class="profile-row__created">{{ createdAtText }}</dd>
        </div>
      </dl>
      <el-button :loading="auth.loadingMe" @click="logout">{{ COPY.auth.logout }}</el-button>
    </div>

    <el-tabs v-model="tab" class="profile-tabs">
      <el-tab-pane :label="COPY.me.tabStats" name="stats">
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

          <div class="profile-stats__grid">
            <article v-for="item in items" :key="item.key" class="stat-card">
              <p class="stat-card__label">{{ item.label }}</p>
              <p class="stat-card__value">{{ item.value }}</p>
              <p class="stat-card__hint">{{ item.hint }}</p>
            </article>
          </div>
          <div v-if="loading && !stats" class="profile-stats__loading" role="status">
            {{ COPY.me.statsLoading }}
          </div>
        </section>
      </el-tab-pane>

      <el-tab-pane :label="COPY.me.tabCards" name="cards">
        <section class="profile-cards">
          <div class="profile-cards__head">
            <p class="profile-cards__intro">{{ COPY.cards.intro }}</p>
            <router-link to="/cards/new">
              <el-button type="primary" size="small">{{ COPY.me.cardsTabNew }}</el-button>
            </router-link>
          </div>
          <CardListPanel />
        </section>
      </el-tab-pane>
    </el-tabs>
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

.profile-card__head {
  display: flex;
  align-items: center;
  gap: 8px;
}

.profile-card__title {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
}

.profile-card__role {
  font-size: 12px;
}

.profile-row__created {
  font-variant-numeric: tabular-nums;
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

.profile-tabs :deep(.el-tabs__nav-wrap)::after {
  height: 1px;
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
  grid-template-columns: repeat(4, minmax(0, 1fr));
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
  font-variant-numeric: tabular-nums;
}

.stat-card__hint {
  margin: 0;
  font-size: 12px;
  color: var(--glean-text-muted);
}

.profile-cards {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.profile-cards__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.profile-cards__intro {
  margin: 0;
  font-size: 13px;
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

  .profile-cards__head {
    flex-wrap: wrap;
  }
}
</style>
