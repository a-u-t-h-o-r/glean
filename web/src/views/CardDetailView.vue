<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessageBox } from 'element-plus'
import MarkdownView from '@/components/MarkdownView.vue'
import { addCardSediments, deleteCard, getCard, patchCard, removeCardSediment } from '@/api/cards'
import { listSediments } from '@/api/sediments'
import { ApiError } from '@/api/request'
import { COPY } from '@/utils/copy'
import type { CardDetail, CardItemRole, SedimentSummary } from '@/api/types'

const props = defineProps<{ cardId: string }>()
const router = useRouter()

const card = ref<CardDetail | null>(null)
const candidates = ref<SedimentSummary[]>([])
const loading = ref(false)
const busy = ref(false)
const error = ref<ApiError | null>(null)
const roleReason = ref<string | null>(null)
const titleDraft = ref('')
const summaryDraft = ref('')
const editing = ref(false)

const cardId = computed(() => Number(props.cardId))
const typicals = computed(() => card.value?.items.filter((item) => item.role === 'TYPICAL') ?? [])
const details = computed(() => card.value?.items.filter((item) => item.role === 'DETAIL') ?? [])

/** card.origin（§4.1；v1.33 增 AUTO），缺省按手动创建兜底 */
const originLabel = computed(() => {
  switch (card.value?.origin) {
    case 'SEDIMENT':
      return COPY.cards.originSediment
    case 'SUGGEST':
      return COPY.cards.originSuggest
    case 'AUTO':
      return COPY.cards.originAuto
    default:
      return COPY.cards.originManual
  }
})

async function load(): Promise<void> {
  loading.value = true
  error.value = null
  try {
    card.value = await getCard(cardId.value)
    titleDraft.value = card.value.title
    summaryDraft.value = card.value.summaryMd ?? ''
    const paged = await listSediments({ status: 'confirmed', size: 50 })
    const existing = new Set(card.value.items.map((item) => item.sedimentId))
    candidates.value = paged.items.filter((item) => !existing.has(item.id))
  } catch (cause) {
    error.value = cause instanceof ApiError ? cause : null
  } finally {
    loading.value = false
  }
}

function itemLabel(sedimentId: number): string {
  const found = card.value?.items.find((item) => item.sedimentId === sedimentId)
  return `#${sedimentId} ${(found?.stemMd ?? '').slice(0, 40)}`
}

async function addSediment(sedimentId: number, role: CardItemRole): Promise<void> {
  busy.value = true
  error.value = null
  roleReason.value = null
  try {
    const res = await addCardSediments(cardId.value, [sedimentId], role)
    if (res.skipped.includes(sedimentId)) {
      roleReason.value = COPY.cards.roleLimitReason
    }
    await load()
  } catch (cause) {
    if (cause instanceof ApiError && cause.code === 'GLEAN-4006') {
      // 第 4 个典型题：后端 details.reason 原文直出（B19 验收）
      const reason = cause.details?.reason
      roleReason.value = typeof reason === 'string' ? reason : cause.message
      return
    }
    error.value = cause instanceof ApiError ? cause : null
  } finally {
    busy.value = false
  }
}

async function removeSediment(sedimentId: number): Promise<void> {
  busy.value = true
  error.value = null
  try {
    await removeCardSediment(cardId.value, sedimentId)
    await load()
  } catch (cause) {
    error.value = cause instanceof ApiError ? cause : null
  } finally {
    busy.value = false
  }
}

async function saveEdits(): Promise<void> {
  busy.value = true
  error.value = null
  try {
    card.value = await patchCard(cardId.value, {
      title: titleDraft.value.trim(),
      summaryMd: summaryDraft.value.trim(),
    })
    editing.value = false
  } catch (cause) {
    error.value = cause instanceof ApiError ? cause : null
  } finally {
    busy.value = false
  }
}

async function removeCard(): Promise<void> {
  try {
    await ElMessageBox.confirm(COPY.cards.deleteConfirm, COPY.cards.deleteTitle, {
      confirmButtonText: COPY.cards.delete,
      cancelButtonText: COPY.common.cancel,
      type: 'warning',
    })
  } catch {
    return
  }
  busy.value = true
  try {
    await deleteCard(cardId.value)
    await router.push('/cards')
  } catch (cause) {
    error.value = cause instanceof ApiError ? cause : null
    busy.value = false
  }
}

onMounted(() => {
  void load()
})
</script>

<template>
  <div class="glean-page card-detail">
    <header class="detail-head">
      <h1 class="glean-h1" tabindex="-1">
        {{ card?.title ?? COPY.cards.detailTitle }}
        <el-tag v-if="card" size="small" type="info" effect="plain" class="detail-head__origin">
          {{ originLabel }}
        </el-tag>
      </h1>
      <div class="detail-head__actions">
        <router-link to="/cards">
          <el-button size="small" text>{{ COPY.cards.backToList }}</el-button>
        </router-link>
        <el-button size="small" :disabled="busy" @click="editing = !editing">
          {{ editing ? COPY.common.cancel : COPY.cards.save }}
        </el-button>
        <el-button size="small" type="danger" plain :disabled="busy" @click="removeCard">
          {{ COPY.cards.delete }}
        </el-button>
      </div>
    </header>

    <el-alert v-if="error" type="error" :closable="false" show-icon :title="COPY.cards.loadFailed">
      <p class="detail-error">{{ error.message }} <code>{{ error.code }}</code></p>
    </el-alert>
    <el-alert
      v-if="roleReason"
      type="warning"
      :closable="false"
      show-icon
      :title="roleReason"
      class="detail-warn"
    />

    <div v-loading="loading" class="detail-body">
      <template v-if="card">
        <section v-if="editing" class="detail-card">
          <label class="detail-field">
            <span class="detail-field__label">{{ COPY.cards.titleLabel }}</span>
            <el-input v-model="titleDraft" maxlength="80" />
          </label>
          <label class="detail-field">
            <span class="detail-field__label">{{ COPY.cards.summaryLabel }}</span>
            <el-input v-model="summaryDraft" type="textarea" :rows="3" maxlength="500" />
          </label>
          <el-button type="primary" size="small" :loading="busy" @click="saveEdits">
            {{ COPY.cards.save }}
          </el-button>
        </section>

        <section v-else-if="card.summaryMd" class="detail-card">
          <MarkdownView :source="card.summaryMd" />
        </section>

        <section class="detail-card">
          <h2 class="detail-card__title">{{ COPY.cards.itemsTitle }}</h2>
          <p v-if="card.items.length === 0" class="detail-muted">{{ COPY.cards.itemsEmpty }}</p>

          <div v-if="typicals.length > 0" class="detail-group">
            <p class="detail-group__title">{{ COPY.cards.roleTypical }}</p>
            <ul class="detail-list">
              <li v-for="item in typicals" :key="item.sedimentId" class="detail-item">
                <div class="detail-item__head">
                  <span class="detail-item__id">#{{ item.sedimentId }}</span>
                  <span class="detail-item__spacer" />
                  <el-button link size="small" :disabled="busy" @click="removeSediment(item.sedimentId)">
                    {{ COPY.cards.remove }}
                  </el-button>
                </div>
                <MarkdownView :source="item.stemMd" />
              </li>
            </ul>
          </div>

          <div v-if="details.length > 0" class="detail-group">
            <p class="detail-group__title">{{ COPY.cards.roleDetail }}</p>
            <ul class="detail-list">
              <li v-for="item in details" :key="item.sedimentId" class="detail-item">
                <div class="detail-item__head">
                  <span class="detail-item__id">#{{ item.sedimentId }}</span>
                  <span class="detail-item__spacer" />
                  <el-button link size="small" :disabled="busy" @click="removeSediment(item.sedimentId)">
                    {{ COPY.cards.remove }}
                  </el-button>
                </div>
                <MarkdownView :source="item.stemMd" />
              </li>
            </ul>
          </div>
        </section>

        <section class="detail-card">
          <h2 class="detail-card__title">{{ COPY.cards.sedimentsLabel }}</h2>
          <p v-if="candidates.length === 0" class="detail-muted">{{ COPY.cards.sedimentEmpty }}</p>
          <ul v-else class="detail-list">
            <li v-for="item in candidates" :key="item.id" class="detail-item">
              <div class="detail-item__head">
                <span class="detail-item__id">{{ itemLabel(item.id) || item.stemMd.slice(0, 30) }}</span>
                <span class="detail-item__spacer" />
                <el-button link size="small" :disabled="busy" @click="addSediment(item.id, 'TYPICAL')">
                  {{ COPY.cards.addTypical }}
                </el-button>
                <el-button link size="small" :disabled="busy" @click="addSediment(item.id, 'DETAIL')">
                  {{ COPY.cards.addDetail }}
                </el-button>
              </div>
              <MarkdownView :source="item.stemMd" />
            </li>
          </ul>
        </section>
      </template>
    </div>
  </div>
</template>

<style scoped>
.detail-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.detail-head__origin {
  margin-left: 8px;
  vertical-align: middle;
}

.detail-head__actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.detail-error,
.detail-warn {
  margin-bottom: 8px;
}

.detail-error {
  margin: 4px 0 0;
  font-size: 13px;
}

.detail-body {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-height: 100px;
}

.detail-card {
  border: 1px solid var(--glean-border);
  border-radius: 10px;
  padding: 12px;
  background: #fff;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.detail-card__title {
  margin: 0;
  font-size: 14px;
  font-weight: 500;
}

.detail-field {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.detail-field__label {
  font-size: 13px;
  color: var(--glean-text-muted);
}

.detail-muted {
  margin: 0;
  font-size: 13px;
  color: var(--glean-text-muted);
}

.detail-group__title {
  margin: 8px 0 6px;
  font-size: 13px;
  color: var(--glean-text-muted);
}

.detail-list {
  margin: 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.detail-item {
  border-top: 1px dashed var(--glean-border);
  padding-top: 8px;
}

.detail-item:first-child {
  border-top: none;
  padding-top: 0;
}

.detail-item__head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
}

.detail-item__id {
  font-size: 12px;
  color: var(--glean-text-muted);
}

.detail-item__spacer {
  flex: 1;
}
</style>
