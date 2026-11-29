import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { createPage } from '@/api/pages'
import { ApiError, newIdempotencyKey } from '@/api/request'
import type { CreatePageResult, PageSource, UploadStage } from '@/api/types'
import { COPY } from '@/utils/copy'
import { prepareImage, type PreparedImage } from '@/utils/image'

export interface UploadError {
  code: string
  message: string
  details: Record<string, unknown> | null
}

/** 同一个 File 实例的重试沿用同一个 Idempotency-Key（api-spec §2.6），换文件才换 key */
const idempotencyKeys = new WeakMap<File, string>()

export const useUploadStore = defineStore('upload', () => {
  const stage = ref<UploadStage>('idle')
  const percent = ref(0)
  const indeterminate = ref(false)
  // 学科码来自运行时词表（api-spec v1.29 §5.9）：初值空串，词表加载后由组件填首项。
  // 不预置 'MATH'——词表里没有的码不该由前端凭空造出来（v1.33 §5.9）。
  const subject = ref<string>('')
  const hint = ref('')
  const source = ref<PageSource>('UPLOAD')
  const file = ref<File | null>(null)
  const prepared = ref<PreparedImage | null>(null)
  const page = ref<CreatePageResult | null>(null)
  const error = ref<UploadError | null>(null)
  /** GLEAN-9004 / GLEAN-3003 的剩余秒数：只禁当前按钮，不禁整个界面（api-spec §7.9） */
  const retryAfter = ref(0)

  let parseTimer: number | undefined
  let rateTimer: number | undefined

  const busy = computed(() => stage.value === 'compressing' || stage.value === 'uploading' || stage.value === 'parsing')
  /** 429 退避期内只禁「选择图片 / 换一张 / 重新上传」，其他操作照常 */
  const canStart = computed(() => !busy.value && retryAfter.value === 0)
  const needsReview = computed(() => page.value?.status === 'needs_review')
  const hasQuestions = computed(() => (page.value?.questions.length ?? 0) > 0)
  /** CI-11：空页（questionCount=0）没有任何 questionId，crop 端点用不了 */
  const canCrop = computed(() => hasQuestions.value)

  const stepLabel = computed(() => {
    switch (stage.value) {
      case 'compressing':
        return COPY.workbench.stageCompressing
      case 'uploading':
        return COPY.workbench.stageUploading
      case 'parsing':
        return COPY.workbench.stageParsing
      case 'ready':
        return COPY.workbench.stageReady
      default:
        return ''
    }
  })

  function clearParseTimer(): void {
    if (parseTimer !== undefined) {
      window.clearTimeout(parseTimer)
      parseTimer = undefined
    }
  }

  function clearRateTimer(): void {
    if (rateTimer !== undefined) {
      window.clearInterval(rateTimer)
      rateTimer = undefined
    }
  }

  /** 429 退避：只倒计时禁用上传按钮，其余界面照常可点（api-spec §7.9 9004 / §7.3 3003） */
  function startRateCountdown(seconds: number): void {
    clearRateTimer()
    retryAfter.value = Math.max(1, Math.round(seconds))
    rateTimer = window.setInterval(() => {
      retryAfter.value = Math.max(0, retryAfter.value - 1)
      if (retryAfter.value === 0) clearRateTimer()
    }, 1000)
  }

  function reset(): void {
    clearParseTimer()
    clearRateTimer()
    retryAfter.value = 0
    stage.value = 'idle'
    percent.value = 0
    indeterminate.value = false
    file.value = null
    prepared.value = null
    page.value = null
    error.value = null
  }

  function toUploadError(cause: unknown): UploadError {
    if (cause instanceof ApiError) {
      return { code: cause.code, message: cause.message || COPY.image.uploadFailed, details: cause.details }
    }
    const text = cause instanceof Error ? cause.message : COPY.image.uploadFailed
    return { code: 'GLEAN-9002', message: text || COPY.image.uploadFailed, details: null }
  }

  async function start(nextFile: File, nextSource: PageSource): Promise<void> {
    clearParseTimer()
    page.value = null
    error.value = null
    file.value = nextFile
    source.value = nextSource
    stage.value = 'compressing'
    percent.value = 0
    indeterminate.value = false

    try {
      const compressed = await prepareImage(nextFile, (ratio) => {
        percent.value = Math.min(40, Math.round(ratio * 40))
      })
      prepared.value = compressed

      stage.value = 'uploading'
      percent.value = 40
      indeterminate.value = true

      let key = idempotencyKeys.get(nextFile)
      if (!key) {
        key = newIdempotencyKey()
        idempotencyKeys.set(nextFile, key)
      }

      // fetch 不暴露上传字节进度，也无法区分「传完了在等拆题」，用一个短定时器切到拆题段
      parseTimer = window.setTimeout(() => {
        if (stage.value === 'uploading') {
          stage.value = 'parsing'
          percent.value = 70
        }
      }, 800)

      const result = await createPage(
        {
          file: compressed.blob,
          filename: compressed.filename,
          source: nextSource,
          subject: subject.value,
          hint: hint.value.trim() || undefined,
        },
        key,
      )

      clearParseTimer()
      indeterminate.value = false
      page.value = result
      percent.value = 100
      stage.value = 'ready'
    } catch (cause) {
      clearParseTimer()
      indeterminate.value = false
      percent.value = 0
      stage.value = 'idle'
      error.value = toUploadError(cause)
      if (error.value.code === 'GLEAN-9004') {
        const raw = error.value.details?.retryAfter
        startRateCountdown(typeof raw === 'number' && raw > 0 ? raw : 5)
      }
    }
  }

  /**
   * 纯文本建页（api-spec v1.29 §5.2 `text` 形态，B84）。
   * 没有本地压缩阶段，所以直接从「上传」段开始；后续 pageId 流程与图片完全一致。
   */
  async function startText(nextText: string): Promise<void> {
    clearParseTimer()
    page.value = null
    error.value = null
    file.value = null
    prepared.value = null
    source.value = 'PASTE'
    stage.value = 'uploading'
    percent.value = 40
    indeterminate.value = true

    try {
      parseTimer = window.setTimeout(() => {
        if (stage.value === 'uploading') {
          stage.value = 'parsing'
          percent.value = 70
        }
      }, 300)

      const result = await createPage(
        {
          text: nextText,
          subject: subject.value,
          hint: hint.value.trim() || undefined,
        },
        newIdempotencyKey(),
      )

      clearParseTimer()
      indeterminate.value = false
      page.value = result
      percent.value = 100
      stage.value = 'ready'
    } catch (cause) {
      clearParseTimer()
      indeterminate.value = false
      percent.value = 0
      stage.value = 'idle'
      error.value = toUploadError(cause)
      if (error.value.code === 'GLEAN-9004') {
        const raw = error.value.details?.retryAfter
        startRateCountdown(typeof raw === 'number' && raw > 0 ? raw : 5)
      }
    }
  }

  /** 失败重试：同文件同 key，服务端 30 分钟内会返回首次结果（replayed=true） */
  async function retry(): Promise<void> {
    if (!file.value) return
    await start(file.value, source.value)
  }

  /** 纠错之后回填新的页面数据（reparse / merge / split / crop 的响应） */
  function applyPage(next: CreatePageResult): void {
    page.value = next
  }

  return {
    stage,
    percent,
    indeterminate,
    subject,
    hint,
    source,
    file,
    prepared,
    page,
    error,
    retryAfter,
    busy,
    canStart,
    needsReview,
    hasQuestions,
    canCrop,
    stepLabel,
    reset,
    start,
    startText,
    retry,
    applyPage,
  }
})
