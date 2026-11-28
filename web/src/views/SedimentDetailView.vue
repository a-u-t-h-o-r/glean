<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useRouter } from 'vue-router'
import MarkdownView from '@/components/MarkdownView.vue'
import {
  confirmSediment,
  deleteSediment,
  getSediment,
  patchSediment,
  rejectSediment,
  type SedimentPatch,
} from '@/api/sediments'
import { getLibraryTree } from '@/api/library'
import { ApiError } from '@/api/request'
import { useLibraryStore } from '@/stores/library'
import { COPY } from '@/utils/copy'
import type { GateReportEntry, GateRule, LibraryNode, Sediment } from '@/api/types'

const props = defineProps<{ sedimentId: string }>()
const router = useRouter()
const library = useLibraryStore()

const sediment = ref<Sediment | null>(null)
const loading = ref(false)
const saving = ref(false)
const confirming = ref(false)
const error = ref<ApiError | null>(null)

/** 三个可编辑字段。保存前后各留一份快照，用于判断「用户是否做了人工修正」 */
interface EditableForm {
  methodMd: string
  pitfallsMd: string
  errorCauseMd: string
}

const form = ref<EditableForm>({ methodMd: '', pitfallsMd: '', errorCauseMd: '' })
const saved = ref<EditableForm>({ methodMd: '', pitfallsMd: '', errorCauseMd: '' })

/** 知识点 id → 名称（个人库树一次拉全量，几十个节点足够） */
const kpNames = ref<Record<number, string>>({})

const sedimentId = computed(() => Number(props.sedimentId))

/**
 * 前四条恒有；后四条是可选规则（v1.20 `solvability`/`answerUniqueness`、v1.22 `answerOptionConsistency`、
 * v1.23 `noSolutionClaim`）：后端条件不成立时整条不出现，**有就多一行、没有就照旧四行**，不补空行。
 */
const RULE_LABEL: Record<GateRule, string> = {
  confidence: COPY.pending.confidence,
  solutionDepth: COPY.pending.solutionDepth,
  methodPresent: COPY.pending.methodPresent,
  errorCauseEvidence: COPY.pending.errorCauseEvidence,
  solvability: COPY.sediment.gateSolvability,
  answerUniqueness: COPY.sediment.gateAnswerUniqueness,
  answerOptionConsistency: COPY.sediment.gateAnswerOptionConsistency,
  noSolutionClaim: COPY.sediment.gateNoSolutionClaim,
}

/**
 * 可选规则失败时的补充说明（api-spec §5.5）：
 * 指向**答案**的：answerUniqueness / answerOptionConsistency；指向**题面**的：solvability；
 * 需**人工确认**的：noSolutionClaim（与 solvability 语义不同：后者是「题面条件不足」）。
 */
function ruleHint(rule: string): string | null {
  if (rule === 'answerUniqueness') return COPY.sediment.gateAnswerUniquenessHint
  if (rule === 'solvability') return COPY.sediment.gateSolvabilityHint
  if (rule === 'answerOptionConsistency') return COPY.sediment.gateAnswerOptionConsistencyHint
  if (rule === 'noSolutionClaim') return COPY.sediment.gateNoSolutionClaimHint
  return null
}

const STATUS_LABEL: Record<string, string> = {
  draft: COPY.sediment.statusDraft,
  pending: COPY.sediment.statusPending,
  confirmed: COPY.sediment.statusConfirmed,
}

const gate = computed<GateReportEntry[]>(() => sediment.value?.gateReport ?? [])
const gateFailed = computed(() => gate.value.some((entry) => entry.result === 'fail'))
const statusText = computed(() => STATUS_LABEL[sediment.value?.status ?? ''] ?? sediment.value?.status ?? '')
const isConfirmed = computed(() => sediment.value?.status === 'confirmed')
const errorCauseLabel = computed(() =>
  sediment.value?.errorCauseSource === 'USER_EDIT' ? COPY.sediment.errorCauseUser : COPY.sediment.errorCauseSystem,
)
const confidenceText = computed(() => {
  const value = sediment.value?.confidence
  return typeof value === 'number' ? value.toFixed(2) : '—'
})
const kpList = computed(() =>
  (sediment.value?.knowledgePointIds ?? []).map((id) => ({ id, name: kpNames.value[id] ?? `#${id}` })),
)

/** 只把改过的字段发出去，避免无谓覆盖 */
function changedPatch(): SedimentPatch {
  const patch: SedimentPatch = {}
  if (form.value.methodMd !== saved.value.methodMd) patch.methodMd = form.value.methodMd
  if (form.value.pitfallsMd !== saved.value.pitfallsMd) patch.pitfallsMd = form.value.pitfallsMd
  if (form.value.errorCauseMd !== saved.value.errorCauseMd) patch.errorCauseMd = form.value.errorCauseMd
  return patch
}

const dirty = computed(() => Object.keys(changedPatch()).length > 0)

/**
 * 闸门任一规则 fail 且用户没做人工修正时，确认按钮禁用并说明原因（api-spec §5.5 GLEAN-4007）。
 * 人工修正 = 三个可编辑字段里有未保存或已保存的改动。
 */
const confirmBlocked = computed(() => gateFailed.value && !dirty.value && !editedOnce.value)
const editedOnce = ref(false)

function applySediment(next: Sediment): void {
  sediment.value = next
  const snapshot: EditableForm = {
    methodMd: next.methodMd ?? '',
    pitfallsMd: next.pitfallsMd ?? '',
    errorCauseMd: next.errorCauseMd ?? '',
  }
  form.value = { ...snapshot }
  saved.value = { ...snapshot }
}

async function load(): Promise<void> {
  loading.value = true
  error.value = null
  try {
    applySediment(await getSediment(sedimentId.value))
    editedOnce.value = false
  } catch (cause) {
    error.value = cause instanceof ApiError ? cause : null
  } finally {
    loading.value = false
  }
}

async function loadKpNames(): Promise<void> {
  try {
    const tree = await getLibraryTree()
    const map: Record<number, string> = {}
    const walk = (nodes: LibraryNode[]): void => {
      for (const node of nodes) {
        map[node.knowledgePointId] = node.name
        walk(node.children ?? [])
      }
    }
    walk(tree.nodes)
    kpNames.value = map
  } catch {
    kpNames.value = {}
  }
}

/** 9003 = 版本冲突：服务端已改，重新拉最新内容让用户再来一次（api-spec §5.5、口径 21） */
async function handleVersionConflict(cause: ApiError): Promise<void> {
  if (cause.code !== 'GLEAN-9003') return
  ElMessage.warning(COPY.sediment.versionConflict)
  await load()
}

async function save(): Promise<void> {
  if (!sediment.value || !dirty.value) return
  saving.value = true
  error.value = null
  try {
    const next = await patchSediment(sedimentId.value, changedPatch(), sediment.value.version)
    applySediment(next)
    editedOnce.value = true
    ElMessage.success(COPY.sediment.saved)
  } catch (cause) {
    if (cause instanceof ApiError) {
      error.value = cause
      await handleVersionConflict(cause)
    }
  } finally {
    saving.value = false
  }
}

async function confirm(): Promise<void> {
  if (!sediment.value || confirmBlocked.value) return
  confirming.value = true
  error.value = null
  try {
    await confirmSediment(sedimentId.value, changedPatch(), sediment.value.version)
    ElMessage.success(COPY.sediment.confirmed)
    editedOnce.value = false
    await load()
    void library.refreshPendingCount()
  } catch (cause) {
    if (cause instanceof ApiError) {
      error.value = cause
      if (cause.code === 'GLEAN-4007') {
        ElMessage.warning(COPY.sediment.gateBlocked)
      } else {
        await handleVersionConflict(cause)
      }
    }
  } finally {
    confirming.value = false
  }
}

async function reject(): Promise<void> {
  try {
    await ElMessageBox.confirm(COPY.sediment.rejectConfirm, COPY.sediment.rejectTitle, { type: 'warning' })
  } catch {
    return
  }
  try {
    await rejectSediment(sedimentId.value)
    ElMessage.success(COPY.sediment.rejected)
    void library.refreshPendingCount()
    void router.push('/pending')
  } catch (cause) {
    if (cause instanceof ApiError) error.value = cause
  }
}

async function remove(): Promise<void> {
  try {
    await ElMessageBox.confirm(COPY.sediment.deleteConfirm, COPY.sediment.deleteTitle, { type: 'warning' })
  } catch {
    return
  }
  try {
    await deleteSediment(sedimentId.value)
    ElMessage.success(COPY.sediment.deleted)
    void router.push('/library')
  } catch (cause) {
    if (cause instanceof ApiError) error.value = cause
  }
}

onMounted(() => {
  void load()
  void loadKpNames()
})
</script>

<template>
  <div class="glean-page sediment-detail">
    <div class="sediment-head">
      <h1 class="glean-h1" tabindex="-1">
        {{ COPY.titles.sediment }} #{{ sedimentId }}
      </h1>
      <div class="sediment-head__actions">
        <router-link :to="isConfirmed ? '/library' : '/pending'">
          <el-button text>{{ isConfirmed ? COPY.sediment.backLibrary : COPY.sediment.backPending }}</el-button>
        </router-link>
      </div>
    </div>

    <el-alert v-if="error" type="error" :closable="false" show-icon :title="COPY.sediment.loadFailed">
      <p class="sediment-error">{{ error.message }} <code>{{ error.code }}</code></p>
    </el-alert>

    <div v-loading="loading" class="sediment-body">
      <template v-if="sediment">
        <p class="sediment-meta">
          <el-tag size="small" :type="isConfirmed ? 'success' : 'warning'">{{ statusText }}</el-tag>
          <span>{{ COPY.sediment.confidenceLabel }} {{ confidenceText }}</span>
          <span>{{ COPY.sediment.errorCauseTitle }}：{{ errorCauseLabel }}</span>
        </p>

        <section class="sediment-card">
          <h2 class="sediment-card__title">{{ COPY.sediment.gateTitle }}</h2>
          <p v-if="gate.length === 0" class="sediment-muted">{{ COPY.sediment.gateNoReport }}</p>
          <template v-else>
            <p class="sediment-muted">{{ gateFailed ? COPY.sediment.gateSummaryFail : COPY.sediment.gateSummaryPass }}</p>
            <ul class="sediment-gate">
              <li v-for="entry in gate" :key="entry.rule" class="sediment-gate__row">
                <span class="sediment-gate__rule">{{ RULE_LABEL[entry.rule] ?? entry.rule }}</span>
                <el-tag size="small" :type="entry.result === 'pass' ? 'success' : 'danger'" effect="plain">
                  {{ entry.result === 'pass' ? COPY.pending.gatePass : COPY.pending.gateFail }}
                </el-tag>
                <span class="sediment-gate__reason">
                  {{ entry.reason }}
                  <span
                    v-if="entry.result === 'fail' && ruleHint(entry.rule)"
                    class="sediment-gate__hint"
                  >（{{ ruleHint(entry.rule) }}）</span>
                </span>
              </li>
            </ul>
          </template>
        </section>

        <section class="sediment-card">
          <h2 class="sediment-card__title">{{ COPY.sediment.stemTitle }}</h2>
          <MarkdownView :source="sediment.stemMd" />
          <template v-if="sediment.finalAnswer">
            <h3 class="sediment-card__sub">{{ COPY.sediment.answerTitle }}</h3>
            <MarkdownView :source="sediment.finalAnswer" />
          </template>
        </section>

        <section v-if="sediment.solutionMd" class="sediment-card">
          <h2 class="sediment-card__title">{{ COPY.sediment.solutionTitle }}</h2>
          <MarkdownView :source="sediment.solutionMd" />
        </section>

        <section class="sediment-card">
          <h2 class="sediment-card__title">{{ COPY.sediment.methodTitle }}</h2>
          <p class="sediment-muted">{{ COPY.sediment.methodHint }}</p>
          <el-input v-model="form.methodMd" type="textarea" :rows="3" :disabled="confirming" />

          <h3 class="sediment-card__sub">{{ COPY.sediment.pitfallsTitle }}</h3>
          <p class="sediment-muted">{{ COPY.sediment.pitfallsHint }}</p>
          <el-input v-model="form.pitfallsMd" type="textarea" :rows="3" :disabled="confirming" />

          <h3 class="sediment-card__sub">
            {{ COPY.sediment.errorCauseTitle }}
            <el-tag size="small" type="info" effect="plain">{{ errorCauseLabel }}</el-tag>
          </h3>
          <p class="sediment-muted">{{ COPY.sediment.errorCauseHint }}</p>
          <el-input v-model="form.errorCauseMd" type="textarea" :rows="3" :disabled="confirming" />
        </section>

        <section class="sediment-card">
          <h2 class="sediment-card__title">{{ COPY.sediment.knowledgePointsTitle }}</h2>
          <p v-if="kpList.length === 0" class="sediment-muted">{{ COPY.sediment.noKnowledgePoints }}</p>
          <p v-else class="sediment-kps">
            <el-tag v-for="kp in kpList" :key="kp.id" size="small" effect="plain">{{ kp.name }}</el-tag>
          </p>
        </section>

        <div class="sediment-actions">
          <el-button type="primary" :loading="saving" :disabled="!dirty || confirming" @click="save">
            {{ saving ? COPY.sediment.saving : COPY.sediment.save }}
          </el-button>
          <el-button
            v-if="!isConfirmed"
            type="success"
            :loading="confirming"
            :disabled="confirmBlocked || saving"
            :title="confirmBlocked ? COPY.sediment.confirmBlocked : ''"
            @click="confirm"
          >
            {{ confirming ? COPY.sediment.confirming : COPY.sediment.confirm }}
          </el-button>
          <el-button v-if="!isConfirmed" text type="danger" @click="reject">{{ COPY.sediment.reject }}</el-button>
          <el-button v-if="isConfirmed" text type="danger" @click="remove">{{ COPY.sediment.delete }}</el-button>
          <span v-if="confirmBlocked" class="sediment-blocked">{{ COPY.sediment.confirmBlocked }}</span>
        </div>
      </template>
    </div>
  </div>
</template>

<style scoped>
.sediment-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.sediment-meta {
  display: flex;
  align-items: center;
  gap: 12px;
  margin: 4px 0 12px;
  color: var(--glean-text-muted, #64748b);
  font-size: 13px;
}

.sediment-card {
  margin-bottom: 12px;
  padding: 16px 18px;
  border: 1px solid var(--glean-border, #e5e7eb);
  border-radius: 10px;
  background: #fff;
}

.sediment-card__title {
  margin: 0 0 8px;
  font-size: 15px;
  font-weight: 600;
}

.sediment-card__sub {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 16px 0 6px;
  font-size: 14px;
  font-weight: 600;
}

.sediment-muted {
  margin: 0 0 8px;
  color: var(--glean-text-muted, #64748b);
  font-size: 13px;
}

.sediment-gate {
  margin: 8px 0 0;
  padding: 0;
  list-style: none;
}

.sediment-gate__row {
  display: flex;
  align-items: baseline;
  gap: 10px;
  padding: 6px 0;
  border-top: 1px dashed var(--glean-border, #e5e7eb);
}

.sediment-gate__rule {
  min-width: 88px;
  font-weight: 500;
}

.sediment-gate__reason {
  color: var(--glean-text-muted, #64748b);
  font-size: 13px;
}

.sediment-gate__hint {
  color: var(--el-color-warning);
}

.sediment-kps {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin: 0;
}

.sediment-actions {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 4px 0 24px;
}

.sediment-blocked {
  color: var(--el-color-warning);
  font-size: 13px;
}

.sediment-error {
  margin: 4px 0 0;
}

@media (max-width: 1023px) {
  .sediment-head {
    flex-direction: column;
    align-items: flex-start;
  }
}

@media (max-width: 767px) {
  .sediment-card {
    padding: 12px;
  }

  .sediment-actions {
    flex-wrap: wrap;
  }
}
</style>
