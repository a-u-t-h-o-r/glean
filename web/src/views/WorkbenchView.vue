<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import UploadPanel from '@/components/UploadPanel.vue'
import PageResultPanel from '@/components/PageResultPanel.vue'
import { useUploadStore } from '@/stores/upload'
import { getPage } from '@/api/pages'
import { pickClipboardImage } from '@/utils/image'
import { storage } from '@/utils/storage'
import { COPY } from '@/utils/copy'

const TEXT_LIMIT = 4000

const upload = useUploadStore()
const textOpen = ref(false)
const textDraft = ref('')
const textBusy = ref(false)

const textLength = computed(() => textDraft.value.trim().length)
const textTooLong = computed(() => textLength.value > TEXT_LIMIT)
const textCanSubmit = computed(
  () => !textBusy.value && !upload.busy && textLength.value > 0 && !textTooLong.value,
)
const textCounter = computed(
  () => `${COPY.workbench.textCountPrefix}${textLength.value}${COPY.workbench.textCountMid}`,
)

function openText(): void {
  if (!upload.canStart) return
  textDraft.value = ''
  textOpen.value = true
}

async function submitText(): Promise<void> {
  if (!textCanSubmit.value) return
  textBusy.value = true
  try {
    await upload.startText(textDraft.value.trim())
    if (upload.page) textOpen.value = false
  } finally {
    textBusy.value = false
  }
}

/** 刷新后按上次的 pageId 恢复拆题结果，不重新上传（frontend-guide §9 恢复口径） */
async function restoreLastPage(): Promise<void> {
  const lastPageId = storage.getLastPageId()
  if (!lastPageId || upload.page) return
  try {
    const page = await getPage(lastPageId)
    upload.applyPage({ ...page, replayed: false })
  } catch {
    storage.setLastPageId(null)
  }
}

function onPaste(event: ClipboardEvent): void {
  if (upload.busy) return
  const target = event.target as HTMLElement | null
  const tag = target?.tagName ?? ''
  if (tag === 'INPUT' || tag === 'TEXTAREA' || target?.isContentEditable) return
  const file = pickClipboardImage(event)
  if (!file) return
  event.preventDefault()
  void upload.start(file, 'PASTE')
}

watch(
  () => upload.page?.pageId ?? null,
  (pageId) => storage.setLastPageId(pageId),
)

onMounted(() => {
  window.addEventListener('paste', onPaste)
  void restoreLastPage()
})

onBeforeUnmount(() => {
  window.removeEventListener('paste', onPaste)
})
</script>

<template>
  <div class="glean-page workbench">
    <h1 class="glean-h1" tabindex="-1">{{ COPY.titles.workbench }}</h1>
    <div class="workbench-actions">
      <el-button class="text-entry" link type="primary" :disabled="!upload.canStart" @click="openText">
        {{ COPY.workbench.textEntry }}
      </el-button>
    </div>
    <UploadPanel />
    <PageResultPanel v-if="upload.page" :page="upload.page" />
    <p v-else class="workbench-empty">{{ COPY.workbench.empty }}</p>

    <el-dialog v-model="textOpen" :title="COPY.workbench.textTitle" width="560px" append-to-body>
      <p class="text-dialog__hint">{{ COPY.workbench.textHint }}</p>
      <el-input
        v-model="textDraft"
        class="text-dialog__input"
        type="textarea"
        :rows="8"
        :placeholder="COPY.workbench.textPlaceholder"
        :maxlength="TEXT_LIMIT"
        show-word-limit
      />
      <p class="text-dialog__counter" :class="{ 'is-over': textTooLong }" role="status">{{ textCounter }}</p>
      <p v-if="upload.error" class="text-dialog__error" role="alert">
        {{ upload.error.message }}
      </p>
      <template #footer>
        <el-button :disabled="textBusy" @click="textOpen = false">{{ COPY.common.close }}</el-button>
        <el-button class="text-dialog__submit" type="primary" :loading="textBusy" :disabled="!textCanSubmit" @click="submitText">
          {{ textBusy ? COPY.workbench.textSubmitting : COPY.workbench.textSubmit }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.workbench {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.workbench-empty {
  margin: 0;
  color: var(--glean-text-muted);
  font-size: 13px;
}

.workbench-actions {
  display: flex;
  justify-content: flex-end;
  margin-bottom: -8px;
}

.text-dialog__hint {
  margin: 0 0 8px;
  font-size: 13px;
  color: var(--glean-text-muted);
}

.text-dialog__counter {
  margin: 6px 0 0;
  font-size: 12px;
  color: var(--glean-text-muted);
}

.text-dialog__counter.is-over {
  color: var(--el-color-danger);
}

.text-dialog__error {
  margin: 8px 0 0;
  font-size: 13px;
  color: var(--el-color-danger);
}
</style>
