<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { useUploadStore } from '@/stores/upload'
import { useSubjects } from '@/composables/useSubjects'
import { ACCEPT_IMAGE } from '@/utils/image'
import { COPY } from '@/utils/copy'
import type { PageSource } from '@/api/types'

const store = useUploadStore()
const pickInput = ref<HTMLInputElement | null>(null)
const captureInput = ref<HTMLInputElement | null>(null)

// 学科下拉走词表（api-spec v1.29 §5.9），不写死
const { options: subjectOptions, refresh: refreshSubjects, defaultSubject } = useSubjects()
onMounted(async () => {
  await useSubjects().load()
  // 词表到手后填首项；用户已经选过就不覆盖
  if (!store.subject) store.subject = defaultSubject.value
})

/** 四段映射见 frontend-guide §5.1：压缩 0–40、上传 40–70、识别 70–95、完成 100 */
const STAGES = computed(() => [
  COPY.workbench.stageCompress,
  COPY.workbench.stageUpload,
  COPY.workbench.stageParse,
  COPY.workbench.stageDone,
])

const stageIndex = computed(() => {
  switch (store.stage) {
    case 'compressing':
      return 0
    case 'uploading':
      return 1
    case 'parsing':
      return 2
    case 'ready':
      return 3
    default:
      return -1
  }
})

/** 等待态文案按 20–30s 体感设计：只在上传/识别途中给一句安抚，不承诺秒数 */
const waitingHint = computed(() => {
  if (store.stage === 'uploading') return COPY.workbench.stageUploadingHint
  if (store.stage === 'parsing') return COPY.workbench.stageParsingHint
  return ''
})

async function accept(file: File | undefined | null, source: PageSource): Promise<void> {
  if (!file) return
  // 9004 倒计时期间只锁上传入口，页面其它部分照常可用（agent-todos-002 B9）
  if (!store.canStart) {
    ElMessage.warning(`${COPY.workbench.rateLimitedPrefix}${store.retryAfter}${COPY.workbench.rateLimitedSuffix}`)
    return
  }
  if (!file.type.startsWith('image/')) {
    ElMessage.error(COPY.workbench.notImage)
    return
  }
  await store.start(file, source)
}

function openPicker(): void {
  if (!store.canStart) return
  pickInput.value?.click()
}

function openCapture(): void {
  if (!store.canStart) return
  captureInput.value?.click()
}

function onPicked(event: Event): void {
  const input = event.target as HTMLInputElement
  void accept(input.files?.[0], 'UPLOAD')
  input.value = ''
}

function onCaptured(event: Event): void {
  const input = event.target as HTMLInputElement
  void accept(input.files?.[0], 'CAPTURE')
  input.value = ''
}

function onDrop(event: DragEvent): void {
  void accept(event.dataTransfer?.files?.[0], 'UPLOAD')
}
</script>

<template>
  <section class="glean-card upload-panel">
    <div class="upload-meta">
      <div class="upload-meta__row upload-meta__row--subject">
        <span class="upload-meta__label">{{ COPY.workbench.subject }}</span>
        <el-select
          v-model="store.subject"
          size="small"
          class="upload-meta__select subject-select"
          :disabled="store.busy"
          :placeholder="COPY.workbench.subjectLabel"
        >
          <el-option v-for="item in subjectOptions" :key="item.code" :label="item.label" :value="item.code" />
        </el-select>
        <el-button link size="small" :disabled="store.busy" @click="refreshSubjects()">
          {{ COPY.workbench.subjectRefresh }}
        </el-button>
      </div>
      <el-input
        v-model="store.hint"
        class="upload-meta__hint"
        size="small"
        maxlength="200"
        :disabled="store.busy"
        :placeholder="COPY.workbench.hintPlaceholder"
      />
    </div>

    <div
      class="dropzone"
      :class="{ 'is-busy': store.busy }"
      role="button"
      :aria-disabled="store.busy ? 'true' : 'false'"
      tabindex="0"
      @click="openPicker"
      @keydown.enter.prevent="openPicker"
      @keydown.space.prevent="openPicker"
      @dragover.prevent
      @drop.prevent="onDrop"
    >
      <p class="dropzone__title">{{ COPY.workbench.dropTitle }}</p>
      <p class="dropzone__hint">{{ COPY.workbench.dropHint }}</p>
    </div>

    <div class="upload-actions">
      <el-button type="primary" :disabled="!store.canStart" @click="openPicker">
        {{ COPY.workbench.pick }}
      </el-button>
      <el-button :disabled="!store.canStart" @click="openCapture">
        {{ COPY.workbench.capture }}
      </el-button>
      <el-button v-if="store.stage === 'ready'" text @click="store.reset()">
        {{ COPY.workbench.reset }}
      </el-button>
      <slot name="actions" />
    </div>

    <div v-if="store.busy || store.stage === 'ready'" class="upload-progress" role="status">
      <el-progress
        :percentage="store.percent"
        :striped="store.indeterminate"
        :stroke-width="6"
        :show-text="false"
      />
      <div class="upload-progress__meta">
        <span>{{ store.stepLabel }}</span>
        <ol class="upload-steps">
          <li
            v-for="(label, index) in STAGES"
            :key="label"
            :class="{ 'is-active': index === stageIndex, 'is-done': index < stageIndex }"
          >
            {{ label }}
          </li>
        </ol>
      </div>
      <p v-if="waitingHint" class="upload-progress__hint">{{ waitingHint }}</p>
    </div>

    <el-alert
      v-if="store.error"
      class="upload-error"
      type="error"
      show-icon
      :closable="false"
      :title="store.error.message"
    >
      <template #default>
        <p class="upload-error__meta">
          <span>{{ COPY.workbench.errorCode }}</span>
          <code>{{ store.error.code }}</code>
          <span v-if="store.retryAfter > 0" class="upload-error__countdown" role="timer">
            {{ COPY.workbench.rateLimitedPrefix }}{{ store.retryAfter }}{{ COPY.workbench.rateLimitedSuffix }}
          </span>
        </p>
        <el-button
          v-if="store.error.code !== 'GLEAN-9004'"
          size="small"
          @click="store.retry()"
        >
          {{ COPY.workbench.retryUpload }}
        </el-button>
      </template>
    </el-alert>

    <input
      ref="pickInput"
      class="sr-only"
      type="file"
      :accept="ACCEPT_IMAGE"
      @change="onPicked"
    />
    <input
      ref="captureInput"
      class="sr-only"
      type="file"
      :accept="ACCEPT_IMAGE"
      capture="environment"
      @change="onCaptured"
    />
  </section>
</template>

<style scoped>
.upload-panel {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.upload-meta {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.upload-meta__row {
  display: flex;
  align-items: center;
  gap: 8px;
}

/* 学科行宽度固定，避免被 hint 输入框挤压（label 换行、下拉只剩 47px） */
.upload-meta__row--subject {
  flex: 0 0 auto;
  white-space: nowrap;
}

.upload-meta__label {
  font-size: 13px;
  color: var(--glean-text-muted);
  white-space: nowrap;
  flex: 0 0 auto;
}

.upload-meta__select {
  flex: 0 0 auto;
  width: 150px;
}

.upload-meta__hint {
  flex: 1 1 240px;
  min-width: 200px;
}

.dropzone {
  border: 1px dashed var(--glean-border);
  border-radius: 10px;
  padding: 28px 16px;
  text-align: center;
  cursor: pointer;
  background: #fafbff;
  transition: border-color 0.2s ease, background 0.2s ease;
}

.dropzone:hover,
.dropzone:focus-visible {
  border-color: var(--glean-accent);
  background: #f4f7ff;
  outline: none;
}

.dropzone.is-busy {
  cursor: default;
  opacity: 0.7;
}

.dropzone__title {
  margin: 0 0 6px;
  font-size: 15px;
  color: var(--glean-text);
}

.dropzone__hint {
  margin: 0;
  font-size: 13px;
  color: var(--glean-text-muted);
}

.upload-actions {
  display: flex;
  gap: 8px;
}

.upload-progress__meta {
  margin-top: 8px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  font-size: 12px;
  color: var(--glean-text-muted);
}

.upload-progress__hint {
  margin: 6px 0 0;
  font-size: 12px;
  color: var(--glean-text-muted);
}

.upload-steps {
  display: flex;
  gap: 10px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.upload-steps li.is-active {
  color: var(--glean-accent);
  font-weight: 600;
}

.upload-steps li.is-done {
  color: var(--glean-text);
}

.upload-error__meta {
  display: flex;
  gap: 6px;
  align-items: center;
  margin: 4px 0 8px;
  font-size: 12px;
}

.upload-error__countdown {
  color: var(--el-color-warning);
}
</style>
