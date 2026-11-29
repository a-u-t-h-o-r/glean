<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import MarkdownView from '@/components/MarkdownView.vue'
import AnswerIndexCard from '@/components/AnswerIndexCard.vue'
import MethodRefsLine from '@/components/MethodRefsLine.vue'
import {
  getQuestion,
  patchQuestionSubject,
  retryQuestion,
  skipQuestion,
  streamMessage,
  streamSolve,
} from '@/api/questions'
import { useSubjects } from '@/composables/useSubjects'
import { listMessages } from '@/api/sessions'
import { ApiError } from '@/api/request'
import type { Question, SessionMessage, SolveStage } from '@/api/types'
import { COPY } from '@/utils/copy'

const props = defineProps<{ questionId: string }>()

const router = useRouter()

const question = ref<Question | null>(null)
const messages = ref<SessionMessage[]>([])
const loading = ref(true)
const loadError = ref<string | null>(null)

const solving = ref(false)
const streaming = ref('')
const stage = ref<SolveStage | null>(null)
const solveError = ref<{ code: string; message: string } | null>(null)
let abort: AbortController | null = null

const questionId = computed(() => Number(props.questionId))

/** B87：学科下拉走词表；改学科成功后原地更新，不重算已完成的解答（api-spec v1.29 §5.2） */
const { options: subjectOptions, labelOf: subjectLabelOf, load: loadSubjects } = useSubjects()
const subjectOpen = ref(false)
const subjectDraft = ref('')
const subjectBusy = ref(false)

function openSubjectDialog(): void {
  subjectDraft.value = question.value?.subject ?? ''
  subjectOpen.value = true
}

async function submitSubject(): Promise<void> {
  const current = question.value
  if (!current || subjectBusy.value) return
  const next = subjectDraft.value
  if (!next || next === current.subject) {
    subjectOpen.value = false
    return
  }
  subjectBusy.value = true
  try {
    const result = await patchQuestionSubject(current.id, next)
    question.value = { ...current, subject: result.subject }
    ElMessage.success(COPY.workbench.changeSubjectDone)
    subjectOpen.value = false
  } catch (cause) {
    const code = cause instanceof ApiError ? cause.code : ''
    ElMessage.error(`${COPY.workbench.changeSubjectFailed} ${code}`.trim())
  } finally {
    subjectBusy.value = false
  }
}


const stateLabel = computed(() => {
  switch (question.value?.solveState) {
    case 'done':
      return COPY.workbench.stateDone
    case 'running':
      return COPY.workbench.stateRunning
    case 'failed':
      return COPY.workbench.stateFailed
    case 'skipped':
      return COPY.workbench.stateSkipped
    case 'invalid':
      return COPY.workbench.stateInvalid
    default:
      return COPY.workbench.statePending
  }
})

const stateTagType = computed(() => {
  switch (question.value?.solveState) {
    case 'done':
      return 'success'
    case 'failed':
      return 'danger'
    case 'skipped':
      return 'info'
    case 'invalid':
      return 'warning'
    case 'running':
      return 'warning'
    default:
      return 'primary'
  }
})

/** api-spec v1.16：`invalid` 不能直接解（重跑同一道残题只会再判一次无效） */
const isInvalid = computed(() => question.value?.solveState === 'invalid')

const canSolve = computed(
  () =>
    !solving.value &&
    question.value !== null &&
    question.value.solveState !== 'running' &&
    question.value.solveState !== 'invalid',
)

const stageLabel = computed(() => {
  switch (stage.value) {
    case 'retrieving':
      return COPY.solve.stageRetrieving
    case 'solving':
      return COPY.solve.stageSolving
    case 'selfcheck':
      return COPY.solve.stageSelfcheck
    default:
      return ''
  }
})

async function loadMessages(sessionId: number | null): Promise<void> {
  if (sessionId === null) {
    messages.value = []
    return
  }
  try {
    const page = await listMessages(sessionId, { size: 50 })
    messages.value = page.items
  } catch (cause) {
    // 历史消息拉不到不影响看题干与错误信息，给一行提示即可
    if (cause instanceof ApiError) solveError.value = { code: cause.code, message: cause.message }
  }
}

async function load(): Promise<void> {
  loading.value = true
  loadError.value = null
  try {
    const next = await getQuestion(questionId.value)
    question.value = next
    await loadMessages(next.latestSessionId)
  } catch (cause) {
    loadError.value = cause instanceof ApiError ? cause.message : COPY.solve.loadFailed
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  void loadSubjects()
  void load()
})

/** B60：追问 composer 的状态 */
const followupText = ref('')
const followupSending = ref(false)
const followupStream = ref('')
const followupError = ref<{ code: string; message: string } | null>(null)
const followupClarify = ref<string | null>(null)
let followupAbort: AbortController | null = null

const thread = computed(() =>
  messages.value.filter((item) => item.contentMd && (item.role === 'USER' || item.role === 'ASSISTANT')),
)

const canFollowup = computed(() => Boolean(question.value?.latestSessionId) && !followupSending.value)

const followupPlaceholderText = computed(() =>
  question.value?.latestSessionId ? COPY.solve.followupPlaceholder : COPY.solve.followupPlaceholderDisabled,
)

const composerHint = computed(() =>
  question.value?.latestSessionId ? COPY.solve.followupHint : COPY.solve.followupHintEmpty,
)

/** 追问要挂在当前的解题会话上；没有会话就先让用户解一次（契约：解题/追问会话由 solve 自动创建） */
function onFollowupKeydown(event: KeyboardEvent): void {
  if (event.key !== 'Enter' || event.shiftKey) return
  event.preventDefault()
  void sendFollowup()
}

async function reloadMessages(sessionId: number): Promise<void> {
  try {
    const page = await listMessages(sessionId, { size: 100 })
    messages.value = page.items
  } catch {
    // 历史拉取失败不影响刚完成的追问，保持现有内容
  }
}

async function sendFollowup(): Promise<void> {
  const current = question.value
  const content = followupText.value.trim()
  if (!current || !content || followupSending.value) return
  const sessionId = current.latestSessionId
  if (!sessionId) {
    followupError.value = { code: 'GLEAN-3001', message: COPY.solve.followupNeedSolve }
    return
  }
  followupSending.value = true
  followupError.value = null
  followupClarify.value = null
  followupStream.value = ''
  followupAbort = new AbortController()
  try {
    await streamMessage(
      sessionId,
      { content, anchors: { questionId: current.id, stepNo: null, quote: '' } },
      {
        onDelta: (payload) => {
          followupStream.value += payload.text
        },
        onNeedClarify: (payload) => {
          followupClarify.value = payload.question
        },
        onError: (payload) => {
          followupError.value = { code: payload.code, message: payload.message }
        },
      },
      { signal: followupAbort.signal },
    )
    followupText.value = ''
    await reloadMessages(sessionId)
  } catch (cause) {
    if (cause instanceof ApiError) {
      const message =
        cause.code === 'GLEAN-3002'
          ? COPY.solve.followupArchived
          : cause.code === 'GLEAN-3001'
            ? COPY.solve.followupMissing
            : cause.message || COPY.solve.followupFailed
      followupError.value = { code: cause.code, message }
    } else {
      followupError.value = { code: 'GLEAN-3008', message: COPY.solve.followupFailed }
    }
  } finally {
    followupAbort = null
    followupStream.value = ''
    followupSending.value = false
  }
}

onBeforeUnmount(() => {
  abort?.abort()
  followupAbort?.abort()
})

async function startSolve(): Promise<void> {
  const current = question.value
  if (!current || solving.value) return
  solving.value = true
  solveError.value = null
  streaming.value = ''
  stage.value = null
  abort = new AbortController()
  try {
    let sessionId = current.latestSessionId ?? undefined
    if (current.solveState === 'done') {
      // 已解完的题要重新求解，契约要求先 retry（GLEAN-3002，api-spec §7.3）
      const retried = await retryQuestion(current.id)
      sessionId = retried.sessionId
    }
    await streamSolve(
      current.id,
      { subject: current.subject, style: 'step_by_step', sessionId },
      {
        onStatus: (payload) => {
          stage.value = payload.stage
        },
        onDelta: (payload) => {
          streaming.value += payload.text
        },
        onDone: () => {
          streaming.value = ''
          void load()
        },
        onError: (payload) => {
          solveError.value = { code: payload.code, message: payload.message }
        },
      },
      { signal: abort.signal },
    )
  } catch (cause) {
    if (cause instanceof ApiError) {
      solveError.value = { code: cause.code, message: cause.message }
    } else if (!(cause instanceof DOMException && cause.name === 'AbortError')) {
      solveError.value = { code: 'GLEAN-3008', message: COPY.solve.streamBroken }
    }
  } finally {
    solving.value = false
    stage.value = null
    streaming.value = ''
    if (question.value) void load()
  }
}

function backToWorkbench(): void {
  void router.push('/workbench')
}

/** 作废题的第二条出路：skip 对 invalid 是幂等成功（api-spec v1.16 §5.2） */
const skipping = ref(false)

async function giveUp(): Promise<void> {
  if (!question.value || skipping.value) return
  skipping.value = true
  try {
    await skipQuestion(question.value.id)
    await load()
  } catch (cause) {
    solveError.value =
      cause instanceof ApiError
        ? { code: cause.code, message: cause.message }
        : { code: 'GLEAN-9002', message: COPY.solve.failed }
  } finally {
    skipping.value = false
  }
}
</script>

<template>
  <section class="glean-page solve-page">
    <div class="solve-head">
      <h1 class="glean-h1" tabindex="-1">
        {{ COPY.solve.questionTitlePrefix }}
        <span v-if="question">#{{ question.orderIndex + 1 }}</span>
      </h1>
      <div class="solve-head__meta">
        <el-tag v-if="question" class="solve-subject" size="small" effect="plain">{{ subjectLabelOf(question.subject) }}</el-tag>
        <el-button v-if="question" class="solve-subject-change" link size="small" @click="openSubjectDialog">{{ COPY.workbench.changeSubject }}</el-button>
        <el-tag size="small" :type="stateTagType">{{ stateLabel }}</el-tag>
        <el-button v-if="canSolve" size="small" type="primary" @click="startSolve">
          {{ COPY.solve.startSolve }}
        </el-button>
      </div>
    </div>

    <div v-if="loading" class="glean-card solve-note">{{ COPY.common.loading }}</div>

    <div v-else-if="loadError" class="glean-card solve-note">
      <p>{{ loadError }}</p>
      <p class="solve-note__hint">{{ COPY.common.notFoundHint }}</p>
      <el-button size="small" @click="backToWorkbench">{{ COPY.common.backToWorkbench }}</el-button>
    </div>

    <template v-else-if="question">
      <article class="glean-card solve-stem">
        <MarkdownView :source="question.stemMd" />
      </article>

      <!-- api-spec v1.16：题面经复核确认不足 → 本题作废，两条出路：换题面 / 放弃 -->
      <div v-if="isInvalid" class="glean-card solve-invalid" role="status">
        <p class="solve-invalid__text">{{ COPY.workbench.invalidNote }}</p>
        <div class="solve-invalid__actions">
          <el-button size="small" type="primary" @click="backToWorkbench">
            {{ COPY.workbench.replaceStem }}
          </el-button>
          <el-button size="small" :loading="skipping" @click="giveUp">
            {{ COPY.workbench.giveUp }}
          </el-button>
        </div>
      </div>

      <el-alert
        v-if="question.errorMessage"
        class="solve-alert"
        type="error"
        :closable="false"
        :title="COPY.solve.failed"
        :description="question.errorMessage"
      />

      <el-alert
        v-if="solveError"
        class="solve-alert"
        type="error"
        :closable="false"
        :title="solveError.message"
        :description="`${COPY.workbench.errorCode} ${solveError.code}`"
      />

      <article v-if="thread.length === 0 && !streaming && !solving" class="glean-card solve-note">
        <p>{{ COPY.workbench.answerEmpty }}</p>
        <p class="solve-note__hint">{{ COPY.solve.noSession }}</p>
      </article>

      <template v-for="item in thread" :key="item.id">
        <article v-if="item.role === 'USER'" class="solve-bubble">
          <span class="solve-bubble__who">{{ COPY.solve.youPrefix }}</span>
          <p class="solve-bubble__text">{{ item.contentMd }}</p>
        </article>
        <article v-else class="glean-card solve-answer">
          <AnswerIndexCard :source="item.contentMd ?? ''" :section-key="item.id" />
          <MarkdownView :source="item.contentMd ?? ''" :anchor-key="item.id" :section-key="item.id" />
          <MethodRefsLine :message-id="item.id" :refs="item.refs" />
        </article>
      </template>

      <article v-if="solving" class="glean-card solve-answer">
        <p v-if="stageLabel" class="solve-answer__stage">{{ stageLabel }}</p>
        <MarkdownView :source="streaming" streaming :placeholder="COPY.solve.solvingHint" />
      </article>

      <article v-if="followupStream" class="glean-card solve-answer">
        <MarkdownView :source="followupStream" streaming />
      </article>

      <el-alert
        v-if="followupClarify"
        class="solve-alert"
        type="warning"
        :closable="false"
        :title="``"
      />

      <el-alert
        v-if="followupError"
        class="solve-alert"
        type="error"
        :closable="false"
        :title="followupError.message"
        :description="` `"
      />

      <section class="solve-composer" :class="{ 'is-busy': followupSending }">
        <label class="sr-only" for="solve-followup">{{ COPY.solve.followupPlaceholder }}</label>
        <el-input
          id="solve-followup"
          v-model="followupText"
          type="textarea"
          :rows="2"
          resize="none"
          :placeholder="followupPlaceholderText"
          :disabled="followupSending || !question?.latestSessionId"
          @keydown="onFollowupKeydown"
        />
        <div class="solve-composer__bar">
          <span class="solve-composer__hint">{{ composerHint }}</span>
          <el-button
            type="primary"
            size="small"
            :loading="followupSending"
            :disabled="!canFollowup || followupText.trim().length === 0"
            @click="sendFollowup"
          >
            {{ followupSending ? COPY.solve.followupSending : COPY.solve.followupSend }}
          </el-button>
        </div>
      </section>
    </template>

    <el-dialog v-model="subjectOpen" class="subject-dialog" :title="COPY.workbench.changeSubjectTitle" width="420px" append-to-body>
      <el-select v-model="subjectDraft" :placeholder="COPY.workbench.subjectLabel" style="width: 100%">
        <el-option v-for="item in subjectOptions" :key="item.code" :value="item.code" :label="item.label" />
      </el-select>
      <template #footer>
        <el-button :disabled="subjectBusy" @click="subjectOpen = false">{{ COPY.common.cancel }}</el-button>
        <el-button type="primary" :loading="subjectBusy" @click="submitSubject">
          {{ COPY.workbench.changeSubject }}
        </el-button>
      </template>
    </el-dialog>
  </section>
</template>

<style scoped>
.solve-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.solve-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.solve-head__meta {
  display: flex;
  align-items: center;
  gap: 8px;
}

.solve-stem,
.solve-answer {
  padding: 16px 18px;
}

.solve-answer__stage {
  margin: 0 0 8px;
  font-size: 12px;
  color: var(--glean-text-muted);
}

.solve-note {
  padding: 20px;
  text-align: center;
  color: var(--glean-text-muted);
}

.solve-note__hint {
  margin: 6px 0 0;
  font-size: 12px;
}

.solve-alert {
  margin: 0;
}

.solve-invalid {
  padding: 16px 18px;
  border-left: 3px solid var(--el-color-warning);
}

.solve-invalid__text {
  margin: 0 0 10px;
  font-size: 13px;
  color: #b88230;
}

.solve-invalid__actions {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

.solve-bubble {
  align-self: flex-end;
  max-width: 72%;
  padding: 10px 14px;
  border-radius: 12px 12px 4px 12px;
  background: var(--glean-accent-soft, #eef2ff);
}

.solve-bubble__who {
  display: block;
  margin-bottom: 4px;
  font-size: 12px;
  color: var(--glean-text-muted);
}

.solve-bubble__text {
  margin: 0;
  white-space: pre-wrap;
  word-break: break-word;
}

.solve-composer {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 12px;
  border: 1px solid var(--glean-border, #e4e7ec);
  border-radius: 12px;
  background: #fff;
}

.solve-composer.is-busy {
  opacity: 0.9;
}

.solve-composer__bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.solve-composer__hint {
  font-size: 12px;
  color: var(--glean-text-muted);
}
</style>
