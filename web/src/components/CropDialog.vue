<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { isExpiredImage, loadFileBlobUrl, type BlobUrlHandle } from '@/api/files'
import { isUsableBox, normalizeBox } from '@/utils/image'
import { COPY } from '@/utils/copy'
import type { CropBox } from '@/api/pages'

const props = defineProps<{
  modelValue: boolean
  pageId: number
  /**
   * `null` → 页级补题（`POST /pages/{id}/crop`，新增一道题，空页唯一通道）；
   * 给 id → 题级换图（`POST /questions/{id}/crop`，**不新增题目**，只替换该题图片，api-spec §5.2 v1.8）
   */
  questionId: number | null
}>()

const emit = defineEmits<{
  'update:modelValue': [value: boolean]
  submit: [box: CropBox]
}>()

const visible = computed({
  get: () => props.modelValue,
  set: (value: boolean) => emit('update:modelValue', value),
})

const imageEl = ref<HTMLImageElement | null>(null)
const imageUrl = ref('')
const loading = ref(false)
const failed = ref(false)
/** 原图已过期（GLEAN-2001 + details.expired）：只提示，不提供重试 */
const expired = ref(false)
/** 图片 onload 之后 rect 才等于真实显示尺寸，之前禁止拖框 */
const imageReady = ref(false)
/** 弹窗入场动画结束（@opened）前坐标系不稳，之前禁止拖框 */
const settled = ref(false)
const box = ref<CropBox | null>(null)
const dragging = ref(false)
const origin = ref<{ x: number; y: number } | null>(null)

let handle: BlobUrlHandle | null = null

/** 只有连 pageId 都没有时才禁用；空页也能框（页级 crop） */
const disabled = computed(() => props.pageId <= 0)
/** 给 id 是换这一题的图（不新增题），不给 id 是页级补一道新题（api-spec §5.2 v1.8） */
const targetHint = computed(() =>
  props.questionId === null ? COPY.workbench.cropHint : COPY.workbench.cropReplaceHint,
)
const canSubmit = computed(() => box.value !== null && isUsableBox(box.value))

const boxStyle = computed(() => {
  if (!box.value) return {}
  return {
    left: `${box.value.x * 100}%`,
    top: `${box.value.y * 100}%`,
    width: `${box.value.w * 100}%`,
    height: `${box.value.h * 100}%`,
  }
})

function releaseImage(): void {
  handle?.revoke()
  handle = null
  imageUrl.value = ''
  imageReady.value = false
}

/** 图片真正解码完成之前，getBoundingClientRect 还不代表图片尺寸，不能框 */
function onImageLoad(): void {
  imageReady.value = true
}

async function loadImage(): Promise<void> {
  if (!props.modelValue) return
  loading.value = true
  failed.value = false
  expired.value = false
  try {
    releaseImage()
    const next = await loadFileBlobUrl('page', props.pageId)
    handle = next
    imageUrl.value = next.url
  } catch (cause) {
    failed.value = true
    expired.value = isExpiredImage(cause)
  } finally {
    loading.value = false
  }
}

watch(() => props.modelValue, (open) => {
  if (open) {
    box.value = null
    settled.value = false
    void loadImage()
  } else {
    settled.value = false
    releaseImage()
  }
})

/** 入场动画结束后坐标系才稳定，此前不允许拖框（否则框会随动画位移错开鼠标） */
function onOpened(): void {
  settled.value = true
}

function onClosed(): void {
  settled.value = false
}

onBeforeUnmount(releaseImage)

function relative(event: PointerEvent): { x: number; y: number } {
  const el = imageEl.value
  if (!el) return { x: 0, y: 0 }
  const rect = el.getBoundingClientRect()
  return {
    x: Math.min(1, Math.max(0, (event.clientX - rect.left) / rect.width)),
    y: Math.min(1, Math.max(0, (event.clientY - rect.top) / rect.height)),
  }
}

function onPointerDown(event: PointerEvent): void {
  // 弹窗入场动画期间图片位置还在动，此时起框必然对不上鼠标 → 等 opened 再允许拖
  if (disabled.value || !imageReady.value || !settled.value) return
  const el = imageEl.value
  if (!el) return
  const rect = el.getBoundingClientRect()
  // 点在图片外的留白上不算起框，否则会得到贴在边上的怪框
  if (
    event.clientX < rect.left ||
    event.clientX > rect.right ||
    event.clientY < rect.top ||
    event.clientY > rect.bottom
  ) {
    return
  }
  const point = relative(event)
  dragging.value = true
  origin.value = point
  box.value = { x: point.x, y: point.y, w: 0, h: 0 }
  ;(event.currentTarget as HTMLElement).setPointerCapture?.(event.pointerId)
}

function onPointerMove(event: PointerEvent): void {
  if (!dragging.value || !origin.value) return
  const point = relative(event)
  box.value = normalizeBox({
    x: origin.value.x,
    y: origin.value.y,
    w: point.x - origin.value.x,
    h: point.y - origin.value.y,
  })
}

function onPointerUp(event: PointerEvent): void {
  dragging.value = false
  origin.value = null
  ;(event.currentTarget as HTMLElement).releasePointerCapture?.(event.pointerId)
}

function submit(): void {
  if (!box.value) return
  if (!isUsableBox(box.value)) return
  emit('submit', box.value)
}
</script>

<template>
  <el-dialog
    v-model="visible"
    :title="COPY.workbench.cropTitle"
    width="720px"
    append-to-body
    @opened="onOpened"
    @closed="onClosed"
  >
    <p class="crop-hint">
      {{ disabled ? COPY.workbench.cropUnavailable : targetHint }}
    </p>
    <div v-if="failed" class="crop-empty">
      {{ expired ? COPY.workbench.expiredImage : COPY.workbench.noQuestions }}
    </div>
    <div v-else-if="loading" class="crop-empty">{{ COPY.common.loading }}</div>
    <div
      v-else
      class="crop-stage"
      :class="{ 'is-disabled': disabled }"
      @pointerdown="onPointerDown"
      @pointermove="onPointerMove"
      @pointerup="onPointerUp"
      @pointercancel="onPointerUp"
    >
      <!-- 画布层与图片同尺寸：框的百分比必须相对图片，不能相对滚动容器（否则长图会画出错位的框） -->
      <div class="crop-canvas">
        <img ref="imageEl" :src="imageUrl" alt="" draggable="false" @load="onImageLoad" />
        <div v-if="box" class="crop-box" :style="boxStyle" />
      </div>
    </div>
    <template #footer>
      <el-button @click="visible = false">{{ COPY.common.cancel }}</el-button>
      <el-button type="primary" :disabled="!canSubmit" @click="submit">
        {{ COPY.workbench.cropConfirm }}
      </el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.crop-hint {
  margin: 0 0 10px;
  font-size: 13px;
  color: var(--glean-text-muted);
}

.crop-stage {
  display: flex;
  align-items: center;
  justify-content: center;
  height: 60vh;
  overflow: hidden;
  background: var(--glean-surface-alt, #f5f6f8);
  border: 1px solid var(--glean-border);
  border-radius: 8px;
  touch-action: none;
  cursor: crosshair;
  user-select: none;
}

.crop-stage.is-disabled {
  cursor: not-allowed;
  opacity: 0.6;
}

/* 画布与被缩放后的图片完全重合，框的百分比才有意义 */
.crop-canvas {
  position: relative;
  display: inline-block;
  line-height: 0;
}

.crop-canvas img {
  display: block;
  max-width: 100%;
  max-height: 60vh;
  width: auto;
  height: auto;
}

.crop-box {
  position: absolute;
  border: 2px solid var(--glean-accent);
  background: rgba(59, 91, 219, 0.12);
  pointer-events: none;
}

.crop-empty {
  padding: 40px 0;
  text-align: center;
  color: var(--glean-text-muted);
  font-size: 13px;
}
</style>
