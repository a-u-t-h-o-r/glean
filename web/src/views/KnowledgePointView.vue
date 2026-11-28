<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import MarkdownView from '@/components/MarkdownView.vue'
import { getKnowledgePoint } from '@/api/library'
import { getPublicQuestion } from '@/api/public'
import { getSimilarSediments } from '@/api/sediments'
import { ApiError } from '@/api/request'
import { COPY } from '@/utils/copy'
import type { KnowledgePointDetail, PublicQuestion, SimilarSediment } from '@/api/types'

const props = defineProps<{ knowledgePointId: string }>()

const detail = ref<KnowledgePointDetail | null>(null)
const loading = ref(false)
const error = ref<ApiError | null>(null)
const similarOpenFor = ref<number | null>(null)
const similarMap = ref<Record<number, SimilarSediment[]>>({})
const publicDialogOpen = ref(false)
const publicQuestion = ref<PublicQuestion | null>(null)
const publicLoading = ref(false)
/** 引用已下架（GLEAN-6001）的公共题 id：显示灰态「未挂载」，不弹红错（B21 验收） */
const unmountedIds = ref<number[]>([])

const knowledgePointId = computed(() => Number(props.knowledgePointId))

function isUnmounted(publicQuestionId: number): boolean {
  return unmountedIds.value.includes(publicQuestionId)
}

/** 只对「非 verified」的题加灰色「待复核」小标（todos-005 口径 20） */
function isUnverified(question: PublicQuestion): boolean {
  const verified = question.provenance?.verifiedBy
  return verified !== null && verified !== undefined && verified !== 'verified'
}

/** 公共题只读：能取到就弹详情，`GLEAN-6001` 只标未挂载，其他错误才落红条 */
async function openPublicQuestion(publicQuestionId: number): Promise<void> {
  if (isUnmounted(publicQuestionId)) return
  publicLoading.value = true
  try {
    publicQuestion.value = await getPublicQuestion(publicQuestionId)
    publicDialogOpen.value = true
  } catch (cause) {
    if (cause instanceof ApiError && cause.code === 'GLEAN-6001') {
      unmountedIds.value = [...unmountedIds.value, publicQuestionId]
      return
    }
    error.value = cause instanceof ApiError ? cause : null
  } finally {
    publicLoading.value = false
  }
}

/** mastery=null 表示还没有复习样本，显示「—」，不能显示成 0 或「陌生」（todos-007 口径 27） */
const masteryText = computed(() => {
  const value = detail.value?.mastery
  if (value === null || value === undefined) return COPY.review.masteryNone
  return [COPY.review.mastery0, COPY.review.mastery1, COPY.review.mastery2, COPY.review.mastery3][value] ?? COPY.review.masteryNone
})

async function load(): Promise<void> {
  loading.value = true
  error.value = null
  try {
    detail.value = await getKnowledgePoint(knowledgePointId.value)
  } catch (cause) {
    error.value = cause instanceof ApiError ? cause : null
  } finally {
    loading.value = false
  }
}

/** 相似沉淀：无向量时后端回空数组，整块直接不渲染（B22 验收） */
async function toggleSimilar(sedimentId: number): Promise<void> {
  if (similarOpenFor.value === sedimentId) {
    similarOpenFor.value = null
    return
  }
  similarOpenFor.value = sedimentId
  if (similarMap.value[sedimentId]) return
  try {
    const list = await getSimilarSediments(sedimentId, 5)
    similarMap.value = { ...similarMap.value, [sedimentId]: list }
  } catch {
    similarMap.value = { ...similarMap.value, [sedimentId]: [] }
  }
}

function similarList(sedimentId: number): SimilarSediment[] {
  return similarMap.value[sedimentId] ?? []
}

onMounted(() => {
  void load()
})
</script>

<template>
  <div class="glean-page kp-page">
    <header class="kp-head">
      <h1 class="glean-h1" tabindex="-1">
        {{ detail?.name ?? COPY.titles.knowledgePoint }}
      </h1>
      <router-link to="/library">
        <el-button size="small" text>{{ COPY.library.backToTree }}</el-button>
      </router-link>
    </header>

    <el-alert v-if="error" type="error" :closable="false" show-icon :title="COPY.library.detailLoadFailed">
      <p class="kp-error">{{ error.message }} <code>{{ error.code }}</code></p>
    </el-alert>

    <div v-loading="loading" class="kp-body">
      <template v-if="detail">
        <div class="kp-meta">
          <el-tag size="small" type="info">{{ detail.code }}</el-tag>
          <!-- 掌握度是关键指标，用正文色文字而不是浅灰标签，避免「—」看不清（todos-007 B36） -->
          <span class="kp-mastery">{{ COPY.library.masteryTitle }} {{ masteryText }}</span>
          <span class="kp-samples">
            {{ COPY.library.samplesPrefix }} {{ detail.sampleCount }} {{ COPY.library.samplesSuffix }}
          </span>
        </div>

        <section class="kp-card">
          <p v-if="detail.descriptionMd" class="kp-desc">
            <MarkdownView :source="detail.descriptionMd" />
          </p>
          <p v-else class="kp-muted">{{ COPY.library.descriptionEmpty }}</p>
        </section>

        <section class="kp-card">
          <h2 class="kp-card__title">{{ COPY.library.mySediments }}</h2>
          <p v-if="detail.sediments.length === 0" class="kp-muted">{{ COPY.library.noSediments }}</p>
          <ul v-else class="kp-list">
            <li v-for="item in detail.sediments" :key="item.id" class="kp-item">
              <div class="kp-item__head">
                <span class="kp-item__id">#{{ item.id }}</span>
                <span class="kp-item__spacer" />
                <router-link :to="`/sediments/${item.id}`">
                  <el-button link size="small" type="primary">{{ COPY.sediment.openDetail }}</el-button>
                </router-link>
                <el-button link size="small" @click="toggleSimilar(item.id)">
                  {{ COPY.workbench.viewDetail }}
                </el-button>
              </div>
              <MarkdownView :source="item.stemMd" />
              <p v-if="item.methodMd" class="kp-item__method">{{ item.methodMd }}</p>
              <div v-if="similarOpenFor === item.id && similarList(item.id).length > 0" class="kp-similar">
                <p class="kp-similar__title">{{ COPY.library.mySediments }}</p>
                <ul class="kp-similar__list">
                  <li v-for="sim in similarList(item.id)" :key="sim.sedimentId" class="kp-similar__row">
                    <span class="kp-similar__score">{{ sim.similarity.toFixed(2) }}</span>
                    <span class="kp-similar__stem">{{ sim.stemMd }}</span>
                  </li>
                </ul>
              </div>
            </li>
          </ul>
        </section>

        <section class="kp-card">
          <h2 class="kp-card__title">{{ COPY.library.publicQuestions }}</h2>
          <p v-if="detail.publicQuestions.length === 0" class="kp-muted">{{ COPY.library.noPublicQuestions }}</p>
          <ul v-else class="kp-list">
            <li v-for="question in detail.publicQuestions" :key="question.id" class="kp-item">
              <div class="kp-item__head">
                <span class="kp-item__id">#{{ question.id }}</span>
                <el-tag size="small" type="info">
                  {{ COPY.library.difficultyPrefix }} {{ question.difficulty }}
                </el-tag>
                <el-tag v-if="isUnmounted(question.id)" size="small" type="info" effect="plain">
                  {{ COPY.library.unmounted }}
                </el-tag>
                <span class="kp-item__spacer" />
                <el-button
                  link
                  size="small"
                  :loading="publicLoading"
                  :disabled="isUnmounted(question.id)"
                  @click="openPublicQuestion(question.id)"
                >
                  {{ COPY.library.viewPublic }}
                </el-button>
              </div>
              <MarkdownView :source="question.stemMd" />
            </li>
          </ul>
        </section>
      </template>
    </div>

    <el-dialog
      v-model="publicDialogOpen"
      :title="COPY.library.publicDetailTitle"
      width="640px"
      append-to-body
    >
      <div v-if="publicQuestion" class="kp-public">
        <div class="kp-meta">
          <el-tag size="small" type="info">#{{ publicQuestion.id }}</el-tag>
          <el-tag size="small" type="info">
            {{ COPY.library.difficultyPrefix }} {{ publicQuestion.difficulty }}
          </el-tag>
          <el-tag v-if="publicQuestion.provenance?.source" size="small" type="info" effect="plain">
            {{ COPY.library.publicProvenanceLabel }} {{ publicQuestion.provenance.source }}
          </el-tag>
          <!-- 尚未人工复核的题只加灰色小标，不阻断阅读（todos-005 口径 20） -->
          <el-tag
            v-if="isUnverified(publicQuestion)"
            size="small"
            type="info"
            effect="plain"
            class="kp-unverified"
          >
            {{ COPY.library.unverified }}
          </el-tag>
        </div>
        <section class="kp-public__block">
          <MarkdownView :source="publicQuestion.stemMd" />
        </section>
        <section v-if="publicQuestion.methodMd" class="kp-public__block">
          <p class="kp-public__label">{{ COPY.library.publicMethodLabel }}</p>
          <MarkdownView :source="publicQuestion.methodMd" />
        </section>
        <section v-if="publicQuestion.solutionMd" class="kp-public__block">
          <p class="kp-public__label">{{ COPY.library.publicSolutionLabel }}</p>
          <MarkdownView :source="publicQuestion.solutionMd" />
        </section>
        <section class="kp-public__block">
          <p class="kp-public__label">{{ COPY.library.publicAnswerLabel }}</p>
          <MarkdownView v-if="publicQuestion.answer" :source="publicQuestion.answer" />
          <p v-else class="kp-muted">{{ COPY.library.publicEmptyField }}</p>
        </section>
        <section class="kp-public__block">
          <p class="kp-public__label">{{ COPY.library.publicPitfallsLabel }}</p>
          <MarkdownView v-if="publicQuestion.pitfallsMd" :source="publicQuestion.pitfallsMd" />
          <p v-else class="kp-muted">{{ COPY.library.publicEmptyField }}</p>
        </section>
      </div>
      <template #footer>
        <el-button size="small" @click="publicDialogOpen = false">{{ COPY.library.publicClose }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.kp-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.kp-error {
  margin: 4px 0 0;
  font-size: 13px;
}

.kp-body {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-height: 100px;
}

.kp-meta {
  display: flex;
  align-items: center;
  gap: 8px;
}

.kp-mastery {
  font-size: 13px;
  color: var(--glean-text);
}

.kp-samples {
  font-size: 13px;
  color: var(--glean-text-muted);
}

.kp-card {
  border: 1px solid var(--glean-border);
  border-radius: 10px;
  padding: 12px;
  background: #fff;
}

.kp-card__title {
  margin: 0 0 8px;
  font-size: 14px;
  font-weight: 500;
}

.kp-desc {
  margin: 0;
}

.kp-muted {
  margin: 0;
  font-size: 13px;
  color: var(--glean-text-muted);
}

.kp-list {
  margin: 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.kp-item {
  border-top: 1px dashed var(--glean-border);
  padding-top: 8px;
}

.kp-item:first-child {
  border-top: none;
  padding-top: 0;
}

.kp-item__head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
}

.kp-item__id {
  font-size: 12px;
  color: var(--glean-text-muted);
}

.kp-item__spacer {
  flex: 1;
}

.kp-item__method {
  margin: 6px 0 0;
  font-size: 13px;
  color: var(--glean-text-muted);
}

.kp-similar {
  margin-top: 8px;
  border-top: 1px dashed var(--glean-border);
  padding-top: 8px;
}

.kp-similar__title {
  margin: 0 0 6px;
  font-size: 12px;
  color: var(--glean-text-muted);
}

.kp-similar__list {
  margin: 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.kp-similar__row {
  display: flex;
  gap: 8px;
  font-size: 13px;
}

.kp-similar__score {
  min-width: 40px;
  color: var(--glean-accent);
}

.kp-similar__stem {
  flex: 1;
  color: var(--glean-text);
}

.kp-public {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.kp-public__block {
  border-top: 1px dashed var(--glean-border);
  padding-top: 8px;
}

.kp-public__block:first-of-type {
  border-top: none;
  padding-top: 0;
}

.kp-public__label {
  margin: 0 0 6px;
  font-size: 12px;
  color: var(--glean-text-muted);
}

.kp-public__answer {
  margin: 0;
  font-size: 14px;
}

.kp-unverified {
  margin-left: 4px;
}
</style>
