<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { listCards } from '@/api/cards'
import { ApiError } from '@/api/request'
import { COPY } from '@/utils/copy'
import type { CardSummary } from '@/api/types'

const router = useRouter()

const items = ref<CardSummary[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(20)
const loading = ref(false)
const error = ref<ApiError | null>(null)

const hasItems = computed(() => items.value.length > 0)

/** card.origin（v1.29 §4.1）：缺省按「手动创建」兜底，老数据不报错 */
function originLabelOf(origin: CardSummary['origin']): string {
  switch (origin) {
    case 'SEDIMENT':
      return COPY.cards.originSediment
    case 'SUGGEST':
      return COPY.cards.originSuggest
    default:
      return COPY.cards.originManual
  }
}

async function load(): Promise<void> {
  loading.value = true
  error.value = null
  try {
    const paged = await listCards({ page: page.value, size: size.value })
    items.value = paged.items
    total.value = paged.total
  } catch (cause) {
    error.value = cause instanceof ApiError ? cause : null
  } finally {
    loading.value = false
  }
}

function onPageChange(next: number): void {
  page.value = next
  void load()
}

function openCard(cardId: number): void {
  void router.push(`/cards/${cardId}`)
}

onMounted(() => {
  void load()
})
</script>

<template>
  <div class="glean-page card-list">
    <header class="card-head">
      <h1 class="glean-h1" tabindex="-1">{{ COPY.titles.cards }}</h1>
      <router-link to="/cards/new">
        <el-button type="primary" size="small">{{ COPY.cards.newCard }}</el-button>
      </router-link>
    </header>
    <p class="card-intro">{{ COPY.cards.intro }}</p>

    <el-alert v-if="error" type="error" :closable="false" show-icon :title="COPY.cards.loadFailed">
      <p class="card-error">{{ error.message }} <code>{{ error.code }}</code></p>
    </el-alert>

    <div v-loading="loading" class="card-body">
      <div v-if="!loading && !hasItems && !error" class="card-empty">
        <el-empty :description="COPY.cards.empty" />
        <p class="card-empty__hint">{{ COPY.cards.emptyHint }}</p>
      </div>

      <ul v-else class="card-items">
        <li v-for="item in items" :key="item.id" class="card-item">
          <button type="button" class="card-item__main" @click="openCard(item.id)">
            <span class="card-item__title">{{ item.title }}</span>
            <span class="card-item__meta">
              <el-tag size="small" type="info" effect="plain" class="card-item__origin">
                {{ originLabelOf(item.origin) }}
              </el-tag>
              {{ item.sedimentCount }} {{ COPY.cards.countSuffix }}
              <span class="card-item__date">{{ item.updatedAt.slice(0, 10) }}</span>
            </span>
          </button>
        </li>
      </ul>

      <el-pagination
        v-if="total > size"
        class="card-pager"
        layout="prev, pager, next"
        :current-page="page"
        :page-size="size"
        :total="total"
        @current-change="onPageChange"
      />
    </div>
  </div>
</template>

<style scoped>
.card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.card-intro {
  margin: 4px 0 12px;
  font-size: 13px;
  color: var(--glean-text-muted);
}

.card-error {
  margin: 4px 0 0;
  font-size: 13px;
}

.card-body {
  min-height: 100px;
}

.card-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
}

.card-empty__hint {
  margin: 8px 0 0;
  font-size: 13px;
  color: var(--glean-text-muted);
}

.card-items {
  margin: 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.card-item {
  border: 1px solid var(--glean-border);
  border-radius: 10px;
  background: #fff;
}

.card-item__main {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px;
  border: none;
  background: transparent;
  cursor: pointer;
  text-align: left;
  font: inherit;
}

.card-item__main:focus-visible {
  outline: 2px solid var(--glean-accent);
  outline-offset: 2px;
}

.card-item__title {
  font-size: 14px;
  color: var(--glean-text);
}

.card-item__meta {
  font-size: 12px;
  color: var(--glean-text-muted);
}

.card-item__date {
  margin-left: 8px;
}

.card-pager {
  margin-top: 12px;
  justify-content: center;
}
</style>
