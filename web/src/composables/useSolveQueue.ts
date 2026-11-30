import { computed, ref } from 'vue'
import { retryQuestion, streamSolve } from '@/api/questions'
import { pollJob } from '@/api/jobs'
import { ApiError } from '@/api/request'
import { COPY } from '@/utils/copy'
import type { SolveStage, SolveState, SubjectCode } from '@/api/types'

/** api-spec §9 / frontend-guide §9 的队列状态机 */
export type QueuePhase = 'idle' | 'running' | 'paused' | 'done'

/**
 * 队列只关心这几列：它不渲染题面细节，也不碰 bbox/置信度。
 * 收窄到这个形状后，GET /api/pages 的 questions 与 GET /api/questions 的 items 都能直接喂进来
 * （两者共用 PageQuestion/Question 两个 DTO，字段是超集）。
 */
export interface QueueQuestion {
  id: number
  orderIndex: number
  subject: SubjectCode
  stemMd: string
  solveState: SolveState
}
export type QuestionQueueState =
  | 'pending'
  | 'running'
  | 'done'
  | 'failed'
  | 'skipped'
  /** api-spec v1.16：题面经复核确认不足 → 本题作废，批量队列跳过它 */
  | 'invalid'

export interface QueueItem {
  questionId: number
  orderIndex: number
  subject: SubjectCode
  stemMd: string
  state: QuestionQueueState
  stage: SolveStage | null
  answerText: string
  sessionId: number | null
  error: { code: string; message: string } | null
  /** done 事件里的异步任务 id（M1 为沉淀抽取 stub，可为 null 但后端会返回真实 job） */
  jobId: number | null
  /** 轮询 GET /api/jobs/{id} 得到的任务状态，仅用于展示，不阻塞解答 */
  jobStatus: string | null
  /** SSE done.messageId：用于按消息取方法层来源（失败静默） */
  messageId: number | null
  /** GLEAN-3003 的 details.retryAfter：到点前禁用该题的「重试」，不禁整个界面 */
  retryAvailableAt: number | null
  /**
   * `need_clarify` 事件里的追问原文。
   * 指代不明**不是错误**：契约 v1.9 明确它不发错误包、随后照常 `done`（todos-005 口径 16），
   * 所以这里只留一句提示，不要编造 `GLEAN-3004` 这个永不下发的码。
   */
  clarify: string | null
  /** 本次求解是否刚走过 `POST /retry`——只有这时才把 sessionId 传给 solve（口径 17） */
  useRetriedSession: boolean
}

const STAGE_LABEL: Record<SolveStage, string> = {
  retrieving: COPY.solve.stageRetrieving,
  solving: COPY.solve.stageSolving,
  selfcheck: COPY.solve.stageSelfcheck,
}

export const solveStageLabel = (stage: SolveStage | null): string => (stage ? STAGE_LABEL[stage] : '')

function toQueueError(cause: unknown): { code: string; message: string } {
  if (cause instanceof ApiError) {
    return { code: cause.code, message: cause.message || COPY.solve.failed }
  }
  return { code: 'GLEAN-9002', message: cause instanceof Error ? cause.message : COPY.solve.failed }
}

function retryAfterSeconds(error: { code: string; message: string }, details?: Record<string, unknown> | null): number | null {
  // 3003：这题正在被别人（或上一次请求）解，按 details.retryAfter 倒计时
  // 3006：上游限流，契约规定退避 5s（api-spec §7.3）
  if (error.code === 'GLEAN-3006') return 5
  if (error.code !== 'GLEAN-3003') return null
  const raw = details?.retryAfter
  return typeof raw === 'number' && raw > 0 ? raw : 5
}

const JOB_LABEL: Record<string, string> = {
  queued: COPY.solve.jobQueued,
  running: COPY.solve.jobRunning,
  done: COPY.solve.jobDone,
  failed: COPY.solve.jobFailed,
}

const jobLabel = (status: string): string => JOB_LABEL[status] ?? COPY.solve.jobUnknown

/**
 * 逐题串行 SSE 队列（一次只跑一道，失败的题不中断整队）。
 * 刷新后按 solveState 恢复：done/skipped 直接标记完成，不重复求解（frontend-guide §9）。
 */
export function useSolveQueue() {
  const items = ref<QueueItem[]>([])
  const phase = ref<QueuePhase>('idle')
  const now = ref(Date.now())

  let controller: AbortController | null = null
  let ticker: number | undefined

  const activeItem = computed(() => items.value.find((item) => item.state === 'running') ?? null)
  /** 待解答题数口径（api-spec v1.16）：`invalid` 题不计入分母 */
  const solvableCount = computed(() => items.value.filter((item) => item.state !== 'invalid').length)
  const finishedCount = computed(
    () => items.value.filter((item) => item.state === 'done' || item.state === 'skipped').length,
  )
  const failedCount = computed(() => items.value.filter((item) => item.state === 'failed').length)

  function syncTicker(): void {
    const waiting = items.value.some((item) => item.retryAvailableAt !== null)
    if (waiting && ticker === undefined) {
      ticker = window.setInterval(() => {
        now.value = Date.now()
        if (!items.value.some((item) => item.retryAvailableAt !== null)) stopTicker()
      }, 500)
    } else if (!waiting) {
      stopTicker()
    }
  }

  function stopTicker(): void {
    if (ticker !== undefined) {
      window.clearInterval(ticker)
      ticker = undefined
    }
  }

  function load(questions: QueueQuestion[]): void {
    stopQueue()
    items.value = [...questions]
      .sort((a, b) => a.orderIndex - b.orderIndex)
      .map((question) => ({
        questionId: question.id,
        orderIndex: question.orderIndex,
        subject: question.subject,
        stemMd: question.stemMd,
        state:
          question.solveState === 'done'
            ? 'done'
            : question.solveState === 'skipped'
              ? 'skipped'
              : question.solveState === 'invalid'
                ? 'invalid'
                : 'pending',
        stage: null,
        answerText: '',
        sessionId: null,
        jobId: null,
        jobStatus: null,
        messageId: null,
        error: null,
        retryAvailableAt: null,
        clarify: null,
        useRetriedSession: false,
      }))
    phase.value = 'idle'
  }

  function reset(): void {
    stopQueue()
    items.value = []
    phase.value = 'idle'
  }

  /** done 之后异步跟进沉淀抽取任务：只更新展示状态，不阻塞下一题（api-spec §5.8） */
  async function trackJob(item: QueueItem, jobId: number): Promise<void> {
    item.jobStatus = 'queued'
    try {
      const job = await pollJob(jobId, {
        onUpdate: (next) => {
          item.jobStatus = next.status
        },
      })
      item.jobStatus = job.status
    } catch {
      item.jobStatus = 'unknown'
    }
  }

  async function solveOne(item: QueueItem): Promise<void> {
    item.state = 'running'
    item.stage = null
    item.answerText = ''
    item.error = null
    item.clarify = null
    controller = new AbortController()

    // 只有刚走过 POST /retry 才把新 sessionId 带进 solve（todos-005 口径 17）：
    // 其余情况下 sessionId 是上一轮遗留的，带过去会续到旧会话上。
    const sessionId = item.useRetriedSession ? (item.sessionId ?? undefined) : undefined
    item.useRetriedSession = false

    try {
      await streamSolve(
        item.questionId,
        { subject: item.subject, style: 'step_by_step', sessionId },
        {
          onMeta: (payload) => {
            item.sessionId = payload.sessionId
          },
          onStatus: (payload) => {
            item.stage = payload.stage
          },
          onDelta: (payload) => {
            item.answerText += payload.text
          },
          onNeedClarify: (payload) => {
            // 指代不明不是错误（api-spec v1.9 §5.3、todos-005 口径 16）：只记提示，等随后的 done
            item.clarify = payload.question
          },
          onError: (payload) => {
            item.state = 'failed'
            item.error = payload
            if (payload.code === 'GLEAN-3006') item.retryAvailableAt = Date.now() + 5000
          },
          onDone: (payload) => {
            item.state = 'done'
            item.stage = null
            item.messageId = payload.messageId
            item.jobId = payload.jobId
            if (payload.jobId !== null) void trackJob(item, payload.jobId)
          },
        },
        { signal: controller.signal },
      )
      if (item.state === 'running') {
        // 没有 done / error 就断了：保留已收到的 delta，标记失败（§6.5 不续传）
        item.state = 'failed'
        item.error = { code: 'GLEAN-3008', message: COPY.solve.streamBroken }
      }
    } catch (cause) {
      if (cause instanceof DOMException && cause.name === 'AbortError') {
        item.state = 'pending'
        item.stage = null
        return
      }
      item.state = 'failed'
      item.error = toQueueError(cause)
      if (cause instanceof ApiError) {
        const seconds = retryAfterSeconds(item.error, cause.details)
        if (seconds !== null) item.retryAvailableAt = Date.now() + seconds * 1000
      }
    } finally {
      controller = null
      syncTicker()
    }
  }

  /** 从指定位置开始串行跑；已在运行时直接返回 */
  async function run(fromIndex = 0): Promise<void> {
    if (phase.value === 'running') return
    phase.value = 'running'
    for (let index = fromIndex; index < items.value.length; index += 1) {
      if (phase.value !== 'running') return
      const item = items.value[index]
      // 作废题（solveState=invalid）批量队列直接跳过：重跑还是同一道残题（api-spec v1.16）
      if (item.state === 'done' || item.state === 'skipped' || item.state === 'invalid') continue
      await solveOne(item)
      if (item.state === 'failed' && item.error?.code === 'GLEAN-3003') {
        // 服务端说这题正在解：停在这里，等倒计时结束后用户再点继续
        phase.value = 'paused'
        return
      }
    }
    if (phase.value === 'running') phase.value = 'done'
  }

  /** 暂停：中断当前 SSE，当前题回到 pending，已解完的保留 */
  function pause(): void {
    if (phase.value !== 'running') return
    phase.value = 'paused'
    controller?.abort()
  }

  function stopQueue(): void {
    controller?.abort()
    controller = null
    stopTicker()
    phase.value = 'idle'
  }

  function markSkipped(questionId: number): void {
    const item = items.value.find((entry) => entry.questionId === questionId)
    if (item) {
      item.state = 'skipped'
      item.stage = null
    }
  }

  /** 单题重试；GLEAN-3002 说明题目已结束，先 POST retry 再重新拉流 */
  async function retryOne(questionId: number): Promise<void> {
    const item = items.value.find((entry) => entry.questionId === questionId)
    if (!item) return
    if (item.state === 'invalid') {
      // 作废题不可 retry（api-spec v1.16：重跑同一道残题只会再判一次无效），只能换题面或放弃
      item.error = { code: 'GLEAN-3002', message: COPY.workbench.invalidRetryHint }
      return
    }
    item.retryAvailableAt = null
    item.jobId = null
    item.jobStatus = null
    item.messageId = null
    const ended = item.error?.code === 'GLEAN-3002'
    item.error = null
    if (ended) {
      try {
        const result = await retryQuestion(item.questionId)
        item.sessionId = result.sessionId
        // retry 一定新建会话（口径 17），后续 solve 必须带上这个新 id
        item.useRetriedSession = true
      } catch (cause) {
        item.state = 'failed'
        item.error = toQueueError(cause)
        return
      }
    }
    if (phase.value === 'running') {
      item.state = 'pending'
      return
    }
    phase.value = 'running'
    await solveOne(item)
    if (phase.value === 'running' && item.state === 'done') {
      const rest = items.value.some((entry) => entry.state === 'pending')
      if (!rest) phase.value = 'done'
    }
  }

  return {
    items,
    phase,
    now,
    activeItem,
    solvableCount,
    finishedCount,
    failedCount,
    jobLabel,
    load,
    reset,
    run,
    pause,
    markSkipped,
    retryOne,
  }
}
