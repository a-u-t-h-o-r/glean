<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { renderMarkdown } from '@/utils/markdown'
import { COPY } from '@/utils/copy'

const props = withDefaults(
  defineProps<{
    source: string
    /** 流式进行中：容器带 aria-busy，节流由渲染层统一处理 */
    streaming?: boolean
    placeholder?: string
    /**
     * 传入后启用「跳到最终答案」（B40）：`done` 之后在渲染好的标题里找以「最终答案」开头的那一个，
     * 给它挂稳定 id 并在右上角出现按钮。**只做可见性/定位，不抽取正文**（口径 40）。
     * 传 messageId 即可保证批量队列里每题锚点不冲突。
     */
    anchorKey?: string | number | null
  }>(),
  { streaming: false, placeholder: '', anchorKey: null },
)

const html = computed(() => renderMarkdown(props.source))
const body = ref<HTMLElement | null>(null)
const hasAnchor = ref(false)

const anchorId = computed(() => (props.anchorKey === null ? null : `answer-anchor-${props.anchorKey}`))

/** 当前挂上 id 的标题元素；重解同一题时要先清干净，避免重复 id */
let anchored: HTMLElement | null = null
let flashTimer: number | undefined

function resetAnchor(): void {
  if (anchored) {
    anchored.removeAttribute('id')
    anchored.classList.remove('answer-anchor--flash')
    anchored = null
  }
  hasAnchor.value = false
}

/** 只在非流式状态下跑一次：模型输出的小节结构是建议而非契约，找不到就什么也不做 */
function scan(): void {
  resetAnchor()
  const root = body.value
  const id = anchorId.value
  if (!root || !id) return
  const headings = Array.from(root.querySelectorAll<HTMLElement>('h1, h2, h3'))
  const target = headings.find((el) => (el.textContent ?? '').trim().startsWith(COPY.solve.finalAnswerHeading))
  if (!target) return
  target.id = id
  anchored = target
  hasAnchor.value = true
}

function reveal(): void {
  const target = anchored
  if (!target) return
  target.scrollIntoView({ block: 'center', behavior: 'smooth' })
  target.classList.add('answer-anchor--flash')
  window.clearTimeout(flashTimer)
  flashTimer = window.setTimeout(() => target.classList.remove('answer-anchor--flash'), 1200)
}

watch(
  [() => props.streaming, () => props.source, anchorId],
  async () => {
    if (props.streaming || anchorId.value === null) {
      resetAnchor()
      return
    }
    await nextTick()
    scan()
  },
  { flush: 'post' },
)

onMounted(async () => {
  if (props.streaming || anchorId.value === null) return
  await nextTick()
  scan()
})

onBeforeUnmount(() => {
  window.clearTimeout(flashTimer)
  resetAnchor()
})
</script>

<template>
  <div v-if="source" class="markdown-wrap">
    <button v-if="hasAnchor" type="button" class="markdown-jump" @click="reveal">
      {{ COPY.solve.jumpToAnswer }}
    </button>
    <div
      ref="body"
      class="markdown-body"
      :aria-busy="streaming ? 'true' : 'false'"
      aria-live="polite"
      v-html="html"
    />
  </div>
  <p v-else-if="placeholder" class="markdown-empty">{{ placeholder }}</p>
</template>

<style scoped>
.markdown-wrap {
  position: relative;
}

.markdown-jump {
  position: absolute;
  top: 0;
  right: 0;
  padding: 2px 8px;
  border: 1px solid var(--glean-border);
  border-radius: 999px;
  background: #fff;
  color: var(--glean-accent);
  font-size: 12px;
  line-height: 18px;
  cursor: pointer;
}

.markdown-jump:hover {
  border-color: var(--glean-accent);
}

.markdown-body {
  font-size: 14px;
  line-height: 1.7;
  color: var(--glean-text);
  overflow-wrap: anywhere;
}

.markdown-body :deep(p) {
  margin: 0 0 8px;
}

.markdown-body :deep(pre) {
  background: #f6f7fb;
  border-radius: 8px;
  padding: 12px;
  overflow-x: auto;
}

.markdown-body :deep(code) {
  font-family: 'JetBrains Mono', Consolas, monospace;
  font-size: 13px;
}

/* 跳转后的短暂高亮（1.2s 后由脚本移除 class） */
.markdown-body :deep(.answer-anchor--flash) {
  border-radius: 6px;
  background: #fff7e6;
  box-shadow: 0 0 0 6px #fff7e6;
  transition: background 0.2s ease;
}

.markdown-empty {
  margin: 0;
  color: var(--glean-text-muted);
  font-size: 13px;
}
</style>
