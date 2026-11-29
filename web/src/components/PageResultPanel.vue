<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import MarkdownView from './MarkdownView.vue'
import MethodRefsLine from './MethodRefsLine.vue'
import CropDialog from './CropDialog.vue'
import { solveStageLabel, useSolveQueue } from '@/composables/useSolveQueue'
import { useUploadStore } from '@/stores/upload'
import { useLibraryStore } from '@/stores/library'
import { cropPage, cropQuestion, getPage, mergeQuestions, reparsePage, splitQuestion, type CropBox } from '@/api/pages'
import { skipQuestion } from '@/api/questions'
import { ApiError } from '@/api/request'
import { COPY } from '@/utils/copy'
import type { CreatePageResult, PageQuestion } from '@/api/types'

const props = defineProps<{ page: CreatePageResult }>()

/** 纯文本页（source=PASTE 且无图）没有原图可框选：页级/题级 crop 都藏起来，避免点了必然失败 */
const hasPageImage = computed(() => Boolean(props.page.imageWidth && props.page.imageHeight))

const upload = useUploadStore()
const library = useLibraryStore()
const queue = useSolveQueue()

const selectedIds = ref<number[]>([])
const busy = ref(false)
/**
 * v1.23 `splitConfidence`：识图阶段该题的自评置信度。低于阈值只在题目卡上给一条轻提示，
 * 不阻塞、不改 solveState、不参与任何自动判定（closeout-001 §2.4 B51）。
 */
const LOW_SPLIT_CONFIDENCE = 0.6
function isLowSplitConfidence(question: PageQuestion): boolean {
  return question.splitConfidence !== null && question.splitConfidence < LOW_SPLIT_CONFIDENCE
}
const splitOpen = ref(false)
const splitText = ref('')
const splitTargetId = ref<number | null>(null)
const cropOpen = ref(false)
/**
 * 框选目标：`null` = 页级补题（`POST /pages/{id}/crop`，新增一道题，空页也用它）；
 * 具体 id = 题级换图（`POST /questions/{id}/crop`，**不新增题目**，只替换该题图片，api-spec §5.2 v1.8）。
 */
const cropTarget = ref<number | null>(null)
const reparseOpen = ref(false)
const reparseHint = ref('')
/** GLEAN-2004 的 details.suggest：后端给的重拆建议，原文直出（agent-todos-002 B11） */
const reparseSuggest = ref<string | null>(null)
/** GLEAN-2008：合并会丢解答，需要二次确认（agent-todos-002 B13） */
const mergeConfirmOpen = ref(false)
/** GLEAN-2009：框里认不出题面，让用户手输后再补一次（details.reason 原文直出） */
const stemFallbackOpen = ref(false)
const stemFallbackText = ref('')
const stemFallbackReason = ref<string | null>(null)
const pendingCropBox = ref<CropBox | null>(null)

// 契约保证 questions 一定是数组；这里仍然兜底，避免后端偶发缺字段时整页白屏
const questions = computed(() =>
  [...(props.page.questions ?? [])].sort((a, b) => a.orderIndex - b.orderIndex),
)
const canMerge = computed(() => selectedIds.value.length >= 2)
const showReviewBanner = computed(() => props.page.status === 'needs_review')

const queueById = computed(() => new Map(queue.items.value.map((item) => [item.questionId, item])))

/** 异步整理任务（jobId 轮询）的状态文案；没有 job 时返回 null，不渲染标签 */
function jobLabelOf(questionId: number): string | null {
  const status = queueById.value.get(questionId)?.jobStatus
  return status ? queue.jobLabel(status) : null
}

/** 整理任务标签配色：failed 标红、done 标绿、其余进行中 */
function jobTagOf(questionId: number): 'success' | 'danger' | 'warning' {
  const status = queueById.value.get(questionId)?.jobStatus
  if (status === 'failed') return 'danger'
  if (status === 'done') return 'success'
  return 'warning'
}

const STATE_LABEL: Record<string, string> = {
  pending: COPY.workbench.statePending,
  running: COPY.workbench.stateRunning,
  done: COPY.workbench.stateDone,
  failed: COPY.workbench.stateFailed,
  skipped: COPY.workbench.stateSkipped,
  invalid: COPY.workbench.stateInvalid,
}

function notifyError(cause: unknown): void {
  if (cause instanceof ApiError) {
    ElMessage.error(cause.message || COPY.workbench.errorTitle)
    return
  }
  ElMessage.error(cause instanceof Error ? cause.message : COPY.workbench.errorTitle)
}

/**
 * 3002 / 3003 不是失败，是状态不允许（todos-005 口径 18）：
 * 用黄色提示而不是红色报错，让用户知道「这题在解 / 这题解完了」而不是「出错了」。
 */
function isSoftError(code: string | undefined): boolean {
  return code === 'GLEAN-3002' || code === 'GLEAN-3003' || code === 'GLEAN-3006'
}

function syncQueue(next: PageQuestion[]): void {
  queue.load(next)
}

watch(
  () => props.page.pageId,
  () => {
    selectedIds.value = []
    syncQueue(questions.value)
  },
  { immediate: true },
)

watch(
  () => queue.phase.value,
  (phase) => {
    if (phase === 'done') void library.refreshPendingCount()
  },
)

function applyQuestions(next: PageQuestion[]): void {
  const sorted = [...next].sort((a, b) => a.orderIndex - b.orderIndex)
  upload.applyPage({ ...props.page, questions: sorted, questionCount: sorted.length })
  syncQueue(sorted)
  selectedIds.value = []
}

/** 纠错之后以服务端页面为准回填：status / questionCount 会被后端重算（api-spec §5.2） */
async function refreshPage(): Promise<void> {
  const fresh = await getPage(props.page.pageId)
  upload.applyPage({ ...fresh, replayed: false })
}

async function runMerge(confirmDiscard: boolean): Promise<void> {
  busy.value = true
  try {
    const result = await mergeQuestions(props.page.pageId, selectedIds.value, { confirmDiscard })
    const rest = questions.value.filter(
      (question) => !result.removedIds.includes(question.id) && question.id !== result.question.id,
    )
    applyQuestions([...rest, result.question])
    await refreshPage()
    mergeConfirmOpen.value = false
  } catch (cause) {
    // 2008 = 有题已解答，合并会丢弃解答：先弹二次确认，确认后带 confirmDiscard 重发
    if (cause instanceof ApiError && cause.code === 'GLEAN-2008' && !confirmDiscard) {
      mergeConfirmOpen.value = true
      return
    }
    notifyError(cause)
  } finally {
    busy.value = false
  }
}

async function mergeSelected(): Promise<void> {
  if (!canMerge.value) {
    ElMessage.warning(COPY.workbench.mergeHint)
    return
  }
  await runMerge(false)
}

function openSplit(question: PageQuestion): void {
  splitTargetId.value = question.id
  splitText.value = ''
  splitOpen.value = true
}

async function confirmSplit(): Promise<void> {
  if (splitTargetId.value === null) return
  const lines = splitText.value
    .split('\n')
    .map((line) => line.trim())
    .filter(Boolean)
  if (lines.length < 2) {
    ElMessage.warning(COPY.workbench.splitHint)
    return
  }
  busy.value = true
  try {
    const targetId = splitTargetId.value
    const result = await splitQuestion(targetId, lines.map((stemMd) => ({ stemMd })))
    const rest = questions.value.filter((question) => question.id !== targetId)
    applyQuestions([...rest, ...result.questions])
    await refreshPage()
    splitOpen.value = false
    splitTargetId.value = null
  } catch (cause) {
    notifyError(cause)
  } finally {
    busy.value = false
  }
}

async function doCrop(box: CropBox, stemMd?: string): Promise<void> {
  busy.value = true
  try {
    // 页级 crop 补一道新题（空页唯一通道，原 CI-11）；题级 crop 只替换那一题的图片（不新增，v1.8）
    const result =
      cropTarget.value === null
        ? await cropPage(props.page.pageId, box, stemMd)
        : await cropQuestion(cropTarget.value, box, stemMd)
    // 题级 crop 不新增题目：返回同一 id，只替换裁切图与（可选）题面（api-spec §5.2 v1.8）；
    // 页级 crop 才补新题。所以这里按「已存在就替换、没有就追加」处理，不当作异常。
    const target = result.question
    const exists = questions.value.some((item) => item.id === target.id)
    if (exists) {
      applyQuestions(questions.value.map((item) => (item.id === target.id ? target : item)))
      ElMessage.success(COPY.workbench.cropUpdated)
    } else {
      applyQuestions([...questions.value, target])
      ElMessage.success(COPY.workbench.cropAdded)
    }
    await refreshPage()
    cropOpen.value = false
    stemFallbackOpen.value = false
    pendingCropBox.value = null
  } catch (cause) {
    // 框里是空白/无法识别的区域时后端拒绝（GLEAN-2009），此时必须让用户手输题面再补一次
    if (cause instanceof ApiError && cause.code === 'GLEAN-2009' && !stemMd) {
      const reason = cause.details?.reason
      stemFallbackReason.value = typeof reason === 'string' ? reason : cause.message
      pendingCropBox.value = box
      stemFallbackText.value = ''
      stemFallbackOpen.value = true
      return
    }
    notifyError(cause)
  } finally {
    busy.value = false
  }
}

async function onCropSubmit(box: CropBox): Promise<void> {
  await doCrop(box)
}

/** `questionId=null` → 页级补题；给 id → 只换那一题的图 */
function openCrop(questionId: number | null): void {
  cropTarget.value = questionId
  cropOpen.value = true
}

async function confirmStemFallback(): Promise<void> {
  const box = pendingCropBox.value
  const stem = stemFallbackText.value.trim()
  if (!box || stem.length === 0) return
  await doCrop(box, stem)
}

async function confirmReparse(): Promise<void> {
  busy.value = true
  reparseSuggest.value = null
  try {
    const page = await reparsePage(props.page.pageId, {
      hint: reparseHint.value.trim() || undefined,
      keepExisting: true,
    })
    upload.applyPage({ ...page, replayed: false })
    selectedIds.value = []
    reparseOpen.value = false
    reparseHint.value = ''
    syncQueue([...(page.questions ?? [])].sort((a, b) => a.orderIndex - b.orderIndex))
  } catch (cause) {
    // 2004 只可能来自重新拆题，页面已存在：保留页面，原样展示 details.suggest（api-spec §7.2）
    if (cause instanceof ApiError && cause.code === 'GLEAN-2004') {
      const suggest = cause.details?.suggest
      reparseSuggest.value = typeof suggest === 'string' ? suggest : cause.message
      return
    }
    notifyError(cause)
  } finally {
    busy.value = false
  }
}

async function skip(question: PageQuestion): Promise<void> {
  try {
    await skipQuestion(question.id)
    queue.markSkipped(question.id)
    const next = questions.value.map((entry) =>
      entry.id === question.id ? { ...entry, solveState: 'skipped' as const } : entry,
    )
    upload.applyPage({ ...props.page, questions: next })
  } catch (cause) {
    // 3002 / 3003 都不是失败，是状态不允许（api-spec §5.2 skip 特有错误 + todos-005 口径 18），
    // 不该弹红色错误框
    if (cause instanceof ApiError && cause.code === 'GLEAN-3002') {
      ElMessage.warning(COPY.workbench.skipDoneNeedsRetry)
      return
    }
    if (cause instanceof ApiError && cause.code === 'GLEAN-3003') {
      ElMessage.warning(COPY.workbench.skipRunning)
      return
    }
    notifyError(cause)
  }
}

function solveAll(): void {
  void queue.run(0)
}

function resumeQueue(): void {
  void queue.run(0)
}

function pauseQueue(): void {
  queue.pause()
}
</script>

<template>
  <section class="glean-card result-panel">
    <header class="result-head">
      <h2 class="result-head__title">
        <span>{{ COPY.workbench.questionCountPrefix }}</span>
        <strong>{{ questions.length }}</strong>
        <span>{{ COPY.workbench.questionCountSuffix }}</span>
      </h2>
      <div class="result-head__actions">
        <!-- 进度按「非 invalid 题数」计（api-spec v1.16）：作废题不进分母 -->
        <span v-if="queue.solvableCount.value > 0" class="result-head__progress">
          {{ queue.finishedCount.value }}/{{ queue.solvableCount.value }}
        </span>
        <el-button
          type="primary"
          :disabled="questions.length === 0 || queue.phase.value === 'running'"
          @click="solveAll"
        >
          {{ COPY.workbench.solveAll }}
        </el-button>
        <el-button v-if="queue.phase.value === 'running'" @click="pauseQueue">
          {{ COPY.workbench.pause }}
        </el-button>
        <el-button v-else-if="queue.phase.value === 'paused'" @click="resumeQueue">
          {{ COPY.workbench.resume }}
        </el-button>
        <el-button :disabled="!canMerge || busy" @click="mergeSelected">
          {{ COPY.workbench.mergeSelected }}
        </el-button>
        <!-- 空页（needs_review / questionCount=0）也能框选：走页级 crop（api-spec §5.2）；纯文本页无图可框 -->
        <el-button v-if="hasPageImage" :disabled="busy" @click="openCrop(null)">
          {{ COPY.workbench.crop }}
        </el-button>
        <el-button :disabled="busy" @click="reparseOpen = true">
          {{ COPY.workbench.reparse }}
        </el-button>
      </div>
    </header>

    <el-alert
      v-if="showReviewBanner"
      type="warning"
      show-icon
      :closable="false"
      :title="COPY.workbench.needsReviewTitle"
      :description="page.detectNote || COPY.workbench.needsReviewTitle"
    />

    <p v-if="questions.length === 0" class="result-empty">{{ COPY.workbench.noQuestions }}</p>

    <el-checkbox-group v-model="selectedIds" class="question-list">
      <article v-for="question in questions" :key="question.id" class="question-item">
        <div class="question-item__head">
          <el-checkbox :value="question.id" :aria-label="COPY.workbench.mergeSelected" />
          <span class="question-item__index">#{{ question.orderIndex + 1 }}</span>
          <el-tag size="small" type="info">{{ question.subject }}</el-tag>
          <el-tag
            v-if="isLowSplitConfidence(question)"
            class="question-item__low-confidence"
            size="small"
            type="warning"
            effect="plain"
            :title="COPY.workbench.lowSplitConfidenceHint"
          >
            {{ COPY.workbench.lowSplitConfidence }}
          </el-tag>
          <el-tag
            v-if="queueById.get(question.id)"
            size="small"
            :type="
              queueById.get(question.id)?.state === 'failed'
                ? 'danger'
                : queueById.get(question.id)?.state === 'done'
                  ? 'success'
                  : queueById.get(question.id)?.state === 'invalid'
                    ? 'warning'
                    : 'info'
            "
          >
            {{ STATE_LABEL[queueById.get(question.id)?.state ?? 'pending'] }}
          </el-tag>
          <el-tag
            v-if="jobLabelOf(question.id)"
            size="small"
            :type="jobTagOf(question.id)"
            :title="jobTagOf(question.id) === 'danger' ? COPY.solve.jobFailedRetry : undefined"
          >
            {{ jobLabelOf(question.id) }}
          </el-tag>
          <span class="question-item__spacer" />
          <el-button
            v-if="queueById.get(question.id)?.state !== 'invalid'"
            link
            size="small"
            @click="openSplit(question)"
          >
            {{ COPY.workbench.split }}
          </el-button>
          <el-button
            v-if="hasPageImage || queueById.get(question.id)?.state === 'invalid'"
            link
            size="small"
            @click="openCrop(question.id)"
          >
            {{
              queueById.get(question.id)?.state === 'invalid'
                ? COPY.workbench.replaceStem
                : COPY.workbench.cropQuestion
            }}
          </el-button>
          <el-button link size="small" @click="skip(question)">
            {{
              queueById.get(question.id)?.state === 'invalid'
                ? COPY.workbench.giveUp
                : COPY.workbench.skip
            }}
          </el-button>
          <router-link class="question-item__link" :to="`/questions/${question.id}`">
            {{ COPY.workbench.viewDetail }}
          </router-link>
        </div>

        <MarkdownView :source="question.stemMd" class="question-item__stem" />

        <p
          v-if="queueById.get(question.id)?.state === 'invalid'"
          class="question-item__invalid"
          role="status"
        >
          {{ COPY.workbench.invalidNote }}
        </p>

        <div
          v-if="queueById.get(question.id) && (queueById.get(question.id)?.answerText || queueById.get(question.id)?.state === 'running')"
          class="question-item__answer"
        >
          <p class="question-item__stage" role="status">
            {{ solveStageLabel(queueById.get(question.id)?.stage ?? null) }}
            <span
              v-if="queueById.get(question.id)?.state === 'running'"
              class="question-item__stage-hint"
            >{{ COPY.solve.solvingHint }}</span>
          </p>
          <MarkdownView
            :source="queueById.get(question.id)?.answerText ?? ''"
            :streaming="queueById.get(question.id)?.state === 'running'"
            :anchor-key="
              queueById.get(question.id)?.state === 'done'
                ? (queueById.get(question.id)?.messageId ?? null)
                : null
            "
            :placeholder="COPY.workbench.answerEmpty"
          />
          <MethodRefsLine
            v-if="queueById.get(question.id)?.state === 'done'"
            :message-id="queueById.get(question.id)?.messageId ?? null"
          />
        </div>

        <div v-if="queueById.get(question.id)?.clarify" class="question-item__clarify" role="status">
          <span>{{ COPY.workbench.clarifyPrefix }}{{ queueById.get(question.id)?.clarify }}</span>
        </div>

        <div
          v-if="queueById.get(question.id)?.error"
          class="question-item__error"
          :class="{ 'is-soft': isSoftError(queueById.get(question.id)?.error?.code) }"
          role="alert"
        >
          <span>{{ queueById.get(question.id)?.error?.message }}</span>
          <code>{{ queueById.get(question.id)?.error?.code }}</code>
          <el-button size="small" @click="queue.retryOne(question.id)">
            {{ COPY.common.retry }}
          </el-button>
        </div>
      </article>
    </el-checkbox-group>

    <el-dialog v-model="splitOpen" :title="COPY.workbench.splitTitle" width="560px" append-to-body>
      <p class="dialog-hint">{{ COPY.workbench.splitHint }}</p>
      <el-input v-model="splitText" type="textarea" :rows="8" />
      <template #footer>
        <el-button @click="splitOpen = false">{{ COPY.common.cancel }}</el-button>
        <el-button type="primary" :disabled="busy" @click="confirmSplit">
          {{ COPY.common.confirm }}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="reparseOpen" :title="COPY.workbench.reparse" width="520px" append-to-body>
      <el-input v-model="reparseHint" type="textarea" :rows="3" :placeholder="COPY.workbench.reparseHint" />
      <p v-if="reparseSuggest" class="dialog-hint dialog-hint--warn" role="alert">
        {{ COPY.workbench.reparseSuggestPrefix }}{{ reparseSuggest }}
      </p>
      <template #footer>
        <el-button @click="reparseOpen = false">{{ COPY.common.cancel }}</el-button>
        <el-button type="primary" :disabled="busy" @click="confirmReparse">
          {{ COPY.workbench.reparse }}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="mergeConfirmOpen"
      :title="COPY.workbench.mergeDiscardTitle"
      width="480px"
      append-to-body
    >
      <p class="dialog-hint">{{ COPY.workbench.mergeDiscardBody }}</p>
      <template #footer>
        <el-button @click="mergeConfirmOpen = false">{{ COPY.workbench.mergeDiscardCancel }}</el-button>
        <el-button type="primary" :disabled="busy" @click="runMerge(true)">
          {{ COPY.workbench.mergeDiscardConfirm }}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="stemFallbackOpen"
      :title="COPY.workbench.stemFallbackTitle"
      width="520px"
      append-to-body
    >
      <p class="dialog-hint">{{ COPY.workbench.stemFallbackHint }}</p>
      <p v-if="stemFallbackReason" class="dialog-hint dialog-hint--warn" role="alert">
        {{ stemFallbackReason }}
      </p>
      <el-input
        v-model="stemFallbackText"
        type="textarea"
        :rows="4"
        :placeholder="COPY.workbench.stemFallbackPlaceholder"
      />
      <template #footer>
        <el-button @click="stemFallbackOpen = false">{{ COPY.common.cancel }}</el-button>
        <el-button
          type="primary"
          :disabled="busy || stemFallbackText.trim().length === 0"
          @click="confirmStemFallback"
        >
          {{ COPY.workbench.stemFallbackConfirm }}
        </el-button>
      </template>
    </el-dialog>

    <CropDialog
      v-model="cropOpen"
      :page-id="page.pageId"
      :question-id="cropTarget"
      @submit="onCropSubmit"
    />
  </section>
</template>

<style scoped>
.result-panel {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.result-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.result-head__title {
  margin: 0;
  font-size: 15px;
  font-weight: 500;
  color: var(--glean-text);
  display: flex;
  gap: 4px;
  align-items: baseline;
}

.result-head__actions {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

.result-head__progress {
  font-size: 12px;
  color: var(--glean-text-muted);
  align-self: center;
}

.result-empty {
  margin: 0;
  color: var(--glean-text-muted);
  font-size: 13px;
}

.question-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
  /*
   * Element Plus 给 el-checkbox-group 塞了 font-size:0 / line-height:0，
   * 子元素会继承成 0 高（「查看详情」这类文字链点不到），必须显式还原。
   */
  font-size: var(--el-font-size-base, 14px);
  line-height: 1.6;
}

.question-item {
  border: 1px solid var(--glean-border);
  border-radius: 10px;
  padding: 12px;
  background: #fff;
}

.question-item__head {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 8px;
}

.question-item__index {
  font-size: 12px;
  color: var(--glean-text-muted);
}

.question-item__low-confidence {
  /* 轻提示：只给一眼可见的标记，不抢状态标签的注意力 */
  opacity: 0.9;
}

.question-item__spacer {
  flex: 1;
}

.question-item__link {
  display: inline-block;
  font-size: 12px;
  color: var(--glean-accent);
  text-decoration: none;
}

.question-item__stem {
  margin-bottom: 8px;
}

.question-item__answer {
  border-top: 1px dashed var(--glean-border);
  padding-top: 8px;
}

.question-item__stage {
  margin: 0 0 6px;
  font-size: 12px;
  color: var(--glean-accent);
}

.question-item__stage-hint {
  margin-left: 8px;
  color: var(--glean-text-muted);
}

.question-item__error {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 8px;
  font-size: 12px;
  color: var(--el-color-danger);
  flex-wrap: wrap;
}

.question-item__error.is-soft {
  color: #b88230;
  background: #fdf6ec;
  border-radius: 6px;
  padding: 6px 8px;
}

.question-item__clarify {
  margin-top: 8px;
  font-size: 12px;
  color: #b88230;
  background: #fdf6ec;
  border-radius: 6px;
  padding: 6px 8px;
}

.question-item__invalid {
  margin: 0 0 8px;
  font-size: 12px;
  color: #b88230;
  background: #fdf6ec;
  border-radius: 6px;
  padding: 6px 8px;
}

.dialog-hint {
  margin: 0 0 8px;
  font-size: 13px;
  color: var(--glean-text-muted);
}

.dialog-hint--warn {
  margin-top: 10px;
  color: var(--el-color-warning);
}
</style>
