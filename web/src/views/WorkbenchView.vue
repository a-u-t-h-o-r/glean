<script setup lang="ts">
import { onBeforeUnmount, onMounted, watch } from 'vue'
import UploadPanel from '@/components/UploadPanel.vue'
import PageResultPanel from '@/components/PageResultPanel.vue'
import { useUploadStore } from '@/stores/upload'
import { getPage } from '@/api/pages'
import { pickClipboardImage } from '@/utils/image'
import { storage } from '@/utils/storage'
import { COPY } from '@/utils/copy'

const upload = useUploadStore()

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
    <UploadPanel />
    <PageResultPanel v-if="upload.page" :page="upload.page" />
    <p v-else class="workbench-empty">{{ COPY.workbench.empty }}</p>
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
</style>
