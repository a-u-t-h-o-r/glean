<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { createCard, suggestCard } from '@/api/cards'
import { getLibraryTree } from '@/api/library'
import { listSediments } from '@/api/sediments'
import { ApiError } from '@/api/request'
import { COPY } from '@/utils/copy'
import type { CardSuggestion, LibraryNode, SedimentSummary } from '@/api/types'

const router = useRouter()

const title = ref('')
const summaryMd = ref('')
const knowledgePointId = ref<number | null>(null)
const sedimentIds = ref<number[]>([])
const sediments = ref<SedimentSummary[]>([])
const knowledgePoints = ref<{ id: number; label: string }[]>([])
const suggestion = ref<CardSuggestion | null>(null)
const loading = ref(false)
const submitting = ref(false)
const error = ref<ApiError | null>(null)

const canSubmit = computed(
  () => !submitting.value && title.value.trim().length > 0 && sedimentIds.value.length > 0,
)

function flatten(nodes: LibraryNode[], depth: number): { id: number; label: string }[] {
  return nodes.flatMap((node) => [
    { id: node.knowledgePointId, label: `${'· '.repeat(depth)}${node.name}` },
    ...flatten(node.children ?? [], depth + 1),
  ])
}

async function loadOptions(): Promise<void> {
  const [tree, paged] = await Promise.all([getLibraryTree(), listSediments({ status: 'confirmed', size: 50 })])
  knowledgePoints.value = flatten(tree.nodes, 0)
  sediments.value = paged.items
}

async function askSuggestion(): Promise<void> {
  if (knowledgePointId.value === null) return
  error.value = null
  try {
    const res = await suggestCard(knowledgePointId.value, 5)
    suggestion.value = res.suggestion
  } catch (cause) {
    error.value = cause instanceof ApiError ? cause : null
  }
}

function adoptSuggestion(): void {
  if (!suggestion.value) return
  title.value = suggestion.value.title
  summaryMd.value = suggestion.value.summaryMd
  sedimentIds.value = suggestion.value.items.map((item) => item.sedimentId)
}

async function submit(): Promise<void> {
  if (!canSubmit.value) return
  submitting.value = true
  error.value = null
  try {
    const created = await createCard({
      title: title.value.trim(),
      summaryMd: summaryMd.value.trim().length > 0 ? summaryMd.value.trim() : undefined,
      knowledgePointId: knowledgePointId.value ?? undefined,
      sedimentIds: sedimentIds.value,
    })
    await router.push(`/cards/${created.id}`)
  } catch (cause) {
    error.value = cause instanceof ApiError ? cause : null
  } finally {
    submitting.value = false
  }
}

onMounted(() => {
  loading.value = true
  void loadOptions()
    .catch((cause: unknown) => {
      error.value = cause instanceof ApiError ? cause : null
    })
    .finally(() => {
      loading.value = false
    })
})
</script>

<template>
  <div class="glean-page card-edit">
    <header class="edit-head">
      <h1 class="glean-h1" tabindex="-1">{{ COPY.cards.newCard }}</h1>
      <router-link to="/cards">
        <el-button size="small" text>{{ COPY.cards.backToList }}</el-button>
      </router-link>
    </header>

    <el-alert v-if="error" type="error" :closable="false" show-icon :title="COPY.cards.createFailed">
      <p class="edit-error">{{ error.message }} <code>{{ error.code }}</code></p>
    </el-alert>

    <div v-loading="loading" class="edit-form">
      <label class="edit-field">
        <span class="edit-field__label">{{ COPY.cards.titleLabel }}</span>
        <el-input v-model="title" :placeholder="COPY.cards.titlePlaceholder" maxlength="80" show-word-limit />
      </label>

      <label class="edit-field">
        <span class="edit-field__label">{{ COPY.cards.kpLabel }}</span>
        <el-select v-model="knowledgePointId" clearable :placeholder="COPY.cards.kpPlaceholder" class="edit-select">
          <el-option v-for="kp in knowledgePoints" :key="kp.id" :label="kp.label" :value="kp.id" />
        </el-select>
      </label>

      <label class="edit-field">
        <span class="edit-field__label">{{ COPY.cards.summaryLabel }}</span>
        <el-input
          v-model="summaryMd"
          type="textarea"
          :rows="3"
          :placeholder="COPY.cards.summaryPlaceholder"
          maxlength="500"
          show-word-limit
        />
      </label>

      <div class="edit-field">
        <span class="edit-field__label">{{ COPY.cards.sedimentsLabel }}</span>
        <el-select
          v-model="sedimentIds"
          multiple
          filterable
          :placeholder="sediments.length === 0 ? COPY.cards.sedimentEmpty : COPY.cards.sedimentsPlaceholder"
          class="edit-select"
        >
          <el-option v-for="item in sediments" :key="item.id" :label="`#${item.id} ${item.stemMd.slice(0, 40)}`" :value="item.id" />
        </el-select>
      </div>

      <div class="edit-actions">
        <el-button :loading="submitting" type="primary" :disabled="!canSubmit" @click="submit">
          {{ submitting ? COPY.cards.creating : COPY.cards.create }}
        </el-button>
        <el-button :disabled="knowledgePointId === null" @click="askSuggestion">{{ COPY.cards.suggest }}</el-button>
      </div>

      <section v-if="suggestion" class="edit-suggestion">
        <p class="edit-suggestion__title">{{ COPY.cards.suggestTitle }}</p>
        <p class="edit-suggestion__line">{{ suggestion.title }}</p>
        <p v-if="suggestion.items.length === 0" class="edit-muted">{{ COPY.cards.suggestEmpty }}</p>
        <ul v-else class="edit-suggestion__list">
          <li v-for="item in suggestion.items" :key="item.sedimentId" class="edit-suggestion__row">
            <el-tag size="small" type="info">
              {{ item.role === 'TYPICAL' ? COPY.cards.roleTypical : COPY.cards.roleDetail }}
            </el-tag>
            <span class="edit-suggestion__reason">{{ item.reason }}</span>
          </li>
        </ul>
        <p v-if="suggestion.mergeablePairs.length > 0" class="edit-suggestion__pairs">
          {{ COPY.cards.mergeableTitle }}：{{ suggestion.mergeablePairs.length }}
        </p>
        <el-button size="small" @click="adoptSuggestion">{{ COPY.cards.adopt }}</el-button>
      </section>
    </div>
  </div>
</template>

<style scoped>
.edit-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.edit-error {
  margin: 4px 0 0;
  font-size: 13px;
}

.edit-form {
  display: flex;
  flex-direction: column;
  gap: 14px;
  border: 1px solid var(--glean-border);
  border-radius: 10px;
  background: #fff;
  padding: 16px;
  min-height: 120px;
}

.edit-field {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.edit-field__label {
  font-size: 13px;
  color: var(--glean-text-muted);
}

.edit-select {
  width: 100%;
}

.edit-actions {
  display: flex;
  gap: 8px;
}

.edit-suggestion {
  border-top: 1px dashed var(--glean-border);
  padding-top: 12px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.edit-suggestion__title,
.edit-suggestion__pairs {
  margin: 0;
  font-size: 13px;
  color: var(--glean-text-muted);
}

.edit-suggestion__line {
  margin: 0;
  font-size: 14px;
}

.edit-suggestion__list {
  margin: 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.edit-suggestion__row {
  display: flex;
  align-items: baseline;
  gap: 8px;
  font-size: 13px;
}

.edit-suggestion__reason {
  color: var(--glean-text-muted);
}

.edit-muted {
  margin: 0;
  font-size: 13px;
  color: var(--glean-text-muted);
}
</style>
