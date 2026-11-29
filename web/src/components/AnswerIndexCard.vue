<script setup lang="ts">
import { computed } from 'vue'
import { COPY } from '@/utils/copy'

/**
 * 答案索引卡（B63）。
 *
 * 只做两件事：把答案里的**二级标题**列成一行可点的锚点、点了滚过去。
 * 不解析正文语义、不抽取章节内容（口径 40：前端不解读解答正文）。
 * 标题 id 由 `MarkdownView` 的 `sectionKey` 统一挂载（`md-section-{key}-{i}`），
 * 这里按同样的顺序算出来，两边序号必须一致——所以两个组件必须同时用同一个 key。
 */

const props = defineProps<{
  source: string
  /** 必须与同名 `MarkdownView` 的 `sectionKey` 相同 */
  sectionKey: string | number
}>()

const HEADING_RE = /^(#{1,3})\s+(.+?)\s*#*\s*$/gm
const MIN_LENGTH = 200

const sections = computed<{ id: string; label: string }[]>(() => {
  const source = props.source ?? ''
  // 短答案不需要索引，列出来只会干扰
  if (source.length < MIN_LENGTH) return []

  const items: { id: string; label: string }[] = []
  let index = 0
  HEADING_RE.lastIndex = 0
  let match: RegExpExecArray | null
  while ((match = HEADING_RE.exec(source)) !== null) {
    const level = match[1].length
    const text = match[2]
    if (level === 2) items.push({ id: `md-section-${props.sectionKey}-${index}`, label: text })
    index += 1
  }
  return items.length >= 2 ? items : []
})

function labelOf(text: string): string {
  return text.replace(/[*`]/g, '')
}

function jump(id: string): void {
  const target = document.getElementById(id)
  if (!target) return
  target.scrollIntoView({ block: 'start', behavior: 'smooth' })
  target.classList.add('answer-anchor--flash')
  window.setTimeout(() => target.classList.remove('answer-anchor--flash'), 1200)
}
</script>

<template>
  <nav v-if="sections.length" class="answer-index" :aria-label="COPY.solve.indexTitle">
    <span class="answer-index__title">{{ COPY.solve.indexTitle }}</span>
    <button
      v-for="section in sections"
      :key="section.id"
      type="button"
      class="answer-index__item"
      @click="jump(section.id)"
    >
      {{ labelOf(section.label) }}
    </button>
  </nav>
</template>

<style scoped>
.answer-index {
  position: sticky;
  top: 0;
  z-index: 1;
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  /* 吸顶时盖住下面滚过去的正文，需要自己的底色与内边距 */
  padding: 6px 0;
  margin-bottom: 4px;
  background: var(--el-bg-color, #fff);
}

.answer-index__title {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.answer-index__item {
  padding: 2px 10px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 999px;
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
  font-size: 12px;
  line-height: 20px;
  cursor: pointer;
}

.answer-index__item:hover {
  border-color: var(--el-color-primary);
}
</style>
