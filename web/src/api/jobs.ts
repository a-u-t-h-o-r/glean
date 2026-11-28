import { apiFetch } from './request'
import type { JobStatus, JobType } from './types'

/**
 * 沉淀抽取结果（api-spec §5.8）。
 * `GET /api/jobs/{id}` 是**真异步任务**：`queued → running → done|failed`（agent-todos-003 §C-16/§C-17）。
 * `sedimentId === null` 只剩一种含义：任务 `failed`（闸门未过但抽取成功时仍会给 id）→ 必须展示
 * 「整理失败，可重试」，不许当设计如此静默吞掉。
 */
export interface AsyncJobResult {
  sedimentId: number | null
  status?: string
  gatePassed?: boolean
}

export interface AsyncJob {
  id: number
  type: JobType
  status: JobStatus
  result: AsyncJobResult | null
  errorMessage: string | null
  attempts: number
  createdAt: string
  finishedAt: string | null
}

/** GET /api/jobs/{jobId}（api-spec §5.8）：404 用 GLEAN-2006 */
export const getJob = (jobId: number): Promise<AsyncJob> => apiFetch<AsyncJob>(`/jobs/${jobId}`)

export interface PollJobOptions {
  /** 契约规定轮询间隔 1s */
  intervalMs?: number
  /** 契约规定总上限 90s；超时视为抽取失败，但不影响已完成的解答 */
  timeoutMs?: number
  signal?: AbortSignal
  onUpdate?: (job: AsyncJob) => void
}

/** 轮询异步任务直到 done / failed（api-spec §5.8 说明） */
export async function pollJob(jobId: number, options: PollJobOptions = {}): Promise<AsyncJob> {
  const intervalMs = options.intervalMs ?? 1000
  const deadline = Date.now() + (options.timeoutMs ?? 90000)
  let last: AsyncJob | null = null
  for (;;) {
    last = await getJob(jobId)
    options.onUpdate?.(last)
    if (last.status === 'done' || last.status === 'failed') return last
    if (Date.now() >= deadline) return last
    await new Promise<void>((resolve, reject) => {
      const timer = window.setTimeout(resolve, intervalMs)
      options.signal?.addEventListener(
        'abort',
        () => {
          window.clearTimeout(timer)
          reject(new DOMException('aborted', 'AbortError'))
        },
        { once: true },
      )
    })
  }
}
