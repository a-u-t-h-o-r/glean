<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { COPY } from '@/utils/copy'
import type { MessageRef } from '@/api/types'
import {
  loadMethodRefs,
  methodRefsFromMessageRefs,
  type MethodRef,
} from '@/composables/useMethodRefs'

const props = defineProps<{
  /** SSE done.messageId；没有 messageId 就不请求、不渲染 */
  messageId: number | null
  /**
   * 消息自带的 refs（详情页已有）。传了数组就**只信它**：
   * 空数组 = 这道题没有方法层来源，不发请求；`undefined` = 不知道，才去请求 trace。
   */
  refs?: MessageRef[] | null
}>()

const items = ref<MethodRef[]>([])
let alive = true

function applyLocal(): boolean {
  if (props.refs === undefined) return false
  items.value = methodRefsFromMessageRefs(props.refs)
  return true
}

async function resolve(): Promise<void> {
  if (applyLocal()) return
  const messageId = props.messageId
  if (messageId === null) {
    items.value = []
    return
  }
  const next = await loadMethodRefs(messageId)
  if (!alive) return
  items.value = next
}

watch(
  () => [props.messageId, props.refs] as const,
  () => {
    void resolve()
  },
  { immediate: true },
)

/** code 末段更像人话（MATH.CALC.DIFF.CHAIN → CHAIN），但完整 code 仍放在 title 里可查 */
const display = computed(() =>
  items.value.map((item) => ({
    full: item.code,
    short: item.code.split('.').filter(Boolean).pop() ?? item.code,
  })),
)

const visible = computed(() => display.value.length > 0)
</script>

<template>
  <p v-if="visible" class="method-refs">
    {{ COPY.workbench.methodRefsPrefix }}
    <template v-for="(item, index) in display" :key="item.full">
      <span v-if="index > 0">{{ COPY.workbench.methodRefsSep }}</span>
      <span class="method-refs__item" :title="item.full">{{ item.short }}</span>
    </template>
    <span class="method-refs__flag">{{ COPY.workbench.methodRefsSuffix }}</span>
  </p>
</template>

<style scoped>
.method-refs {
  margin: 10px 0 0;
  font-size: 13px;
  color: var(--glean-text-muted, #6b7280);
}

.method-refs__item {
  color: var(--glean-text, #1f2328);
  border-bottom: 1px dashed var(--glean-border, #d0d7de);
  cursor: help;
}

.method-refs__flag {
  margin-left: 2px;
}
</style>
