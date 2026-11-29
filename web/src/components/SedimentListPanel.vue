<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { listSediments } from '@/api/sediments'
import { ApiError } from '@/api/request'
import { useSubjects } from '@/composables/useSubjects'
import { loadLibraryTreeIndex, masteryOf, type LibraryTreeIndex } from '@/composables/useLibraryTree'
import { formatLocalDateTime } from '@/utils/datetime'
import { COPY } from '@/utils/copy'
import { summaryOf } from '@/utils/plain-math'
import type { SedimentStatus, SedimentSummary } from '@/api/types'

/**
 * B67–B69：个人库的「沉淀」视图，一条沉淀一行。
 *
 * 数据只用 `GET /api/sediments`（契约 §5.5 已支持 subject/status/knowledgePointId 过滤），
 * 不新增端点、不拼中文（状态文案在 `COPY.sediment.status*`）。
 *
 * 列表 DTO 不含 mastery（掌握度是**知识点维度**的数据，契约 §5.5 v1.34），
 * 所以这一列用 `GET /api/library/tree` 的 `mastery` 按 `knowledgePointIds` 取**最大值**映射上来；
 * 映射不到（没挂知识点 / 树里没有 / 掌握度为 null）才显示「—」，不猜、不补 0（todos-007 口径 27）。
 */
const props = defineProps<{
  subject?: string
  status?: string
  knowledgePointId?: number
  /** knowledgePointId → 名称（由 LibraryView 从知识点树里扁平化得到） */
  knowledgePointNames?: Record<number, string>
}>()

const PAGE_SIZE = 20
const rows = ref<SedimentSummary[]>([])
const total = ref(0)
const page = ref(1)
const loading = ref(false)
const error = ref<ApiError | null>(null)
/** 知识点树索引：一次加载，用于把 knowledgePointIds 映射成掌握度（B96） */
const treeIndex = ref<LibraryTreeIndex | null>(null)

const { labelOrNull } = useSubjects()

const hasRows = computed(() => rows.value.length > 0)

function statusLabelOf(status: SedimentStatus): string {
  switch (status) {
    case 'draft':
      return COPY.sediment.statusDraft
    case 'pending':
      return COPY.sediment.statusPending
    case 'confirmed':
      return COPY.sediment.statusConfirmed
    default:
      return status
  }
}

function statusTagType(status: SedimentStatus): 'info' | 'warning' | 'success' | 'primary' {
  switch (status) {
    case 'draft':
      return 'warning'
    case 'pending':
      return 'info'
    default:
      return 'success'
  }
}

/**
 * 题面摘要：列表里不渲染公式（一行内塞不下 KaTeX，也不该在这里渲染），
 * 所以把 $...$ 的定界符与 TeX 命令压成可读的纯文本：\frac{a}{b} → a/b，\lim_{x \to 0} → lim_x to 0。
 * 只服务于「扫一眼知道是哪道题」，详情页仍然是完整渲染。
 */
const SUMMARY_LIMIT = 60
function stemSummary(stemMd: string): string {
  return summaryOf(stemMd, SUMMARY_LIMIT)
}
function kpText(item: SedimentSummary): string {
  const names = (item.knowledgePointIds ?? [])
    .map((id) => props.knowledgePointNames?.[id])
    .filter((name): name is string => typeof name === 'string' && name.length > 0)
  if (names.length === 0) return COPY.library.kpUnknown
  if (names.length <= 2) return names.join(' · ')
  return `${names.slice(0, 2).join(' · ')} +${names.length - 2}${COPY.library.kpMoreSuffix}`
}

/** 掌握度文案：0..3 → 陌生/听过/会做/熟练；映射不到给「—」 */
function masteryLabelOf(item: SedimentSummary): string {
  const value = masteryOf(treeIndex.value, item.knowledgePointIds)
  if (value === null) return COPY.review.masteryNone
  return [COPY.review.mastery0, COPY.review.mastery1, COPY.review.mastery2, COPY.review.mastery3][value]
}

/** 「—」的原因只有一句真话：没挂知识点（或挂了但还没复习样本） */
function masteryTitleOf(item: SedimentSummary): string {
  const value = masteryOf(treeIndex.value, item.knowledgePointIds)
  return value === null ? COPY.library.masteryUnavailable : ''
}

function timeText(iso: string): string {
  return formatLocalDateTime(iso) ?? ''
}

async function load(): Promise<void> {
  loading.value = true
  error.value = null
  try {
    const data = await listSediments({
      page: page.value,
      size: PAGE_SIZE,
      subject: props.subject,
      status: props.status,
      knowledgePointId: props.knowledgePointId,
    })
    rows.value = data.items
    total.value = data.total
  } catch (cause) {
    error.value = cause instanceof ApiError ? cause : null
    rows.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function onPageChange(next: number): void {
  page.value = next
  void load()
}

watch(
  () => [props.subject, props.status, props.knowledgePointId],
  () => {
    page.value = 1
    void load()
  },
)

onMounted(() => {
  void load()
  // 树只拉一次（模块级缓存），失败也只会降级成「—」，不影响列表本身
  void loadLibraryTreeIndex().then((index) => {
    treeIndex.value = index
  })
})

defineExpose({ reload: load })
</script>

<template>
  <section class="sediment-panel">
    <el-alert v-if="error" type="error" :closable="false" show-icon :title="COPY.library.sedimentLoadFailed">
      <p class="sediment-panel__error">{{ error.message }} <code>{{ error.code }}</code></p>
    </el-alert>

    <div v-loading="loading" class="sediment-panel__body">
      <el-empty v-if="!loading && !hasRows && !error" :description="COPY.library.sedimentsEmpty">
        <p class="sediment-panel__hint">{{ COPY.library.sedimentsEmptyHint }}</p>
      </el-empty>

      <div v-if="hasRows" class="sediment-rows__head">
        <span class="sediment-row__id">{{ COPY.library.colId }}</span>
        <span>{{ COPY.library.colSubject }}</span>
        <span>{{ COPY.library.colStatus }}</span>
        <span>{{ COPY.library.colStem }}</span>
        <span>{{ COPY.library.colKp }}</span>
        <span>{{ COPY.library.colMastery }}</span>
        <span>{{ COPY.library.colTime }}</span>
      </div>

      <ul v-if="hasRows" class="sediment-rows">
        <li v-for="item in rows" :key="item.id" class="sediment-row">
          <router-link :to="`/sediments/${item.id}`" class="sediment-row__main">
            <span class="sediment-row__id">#{{ item.id }}</span>
            <el-tag v-if="labelOrNull(item.subject)" size="small" type="info" effect="plain" class="sediment-row__subject">
              {{ labelOrNull(item.subject) }}
            </el-tag>
            <el-tag size="small" :type="statusTagType(item.status)" effect="plain" class="sediment-row__status">
              {{ statusLabelOf(item.status) }}
            </el-tag>
            <span class="sediment-row__stem">{{ stemSummary(item.stemMd) }}</span>
            <span class="sediment-row__kp">{{ kpText(item) }}</span>
            <span class="sediment-row__mastery" :title="masteryTitleOf(item)">{{ masteryLabelOf(item) }}</span>
            <span class="sediment-row__time">{{ timeText(item.updatedAt) }}</span>
          </router-link>
        </li>
      </ul>
    </div>

    <div v-if="total > PAGE_SIZE" class="sediment-panel__pager">
      <el-pagination
        layout="prev, pager, next"
        :current-page="page"
        :page-size="PAGE_SIZE"
        :total="total"
        background
        small
        @current-change="onPageChange"
      />
    </div>
  </section>
</template>

<style scoped>
.sediment-panel__body {
  min-height: 120px;
}

.sediment-panel__hint,
.sediment-panel__error {
  font-size: 13px;
  color: var(--glean-text-muted);
  margin: 6px 0 0;
}

.sediment-rows__head {
  display: grid;
  grid-template-columns: 56px 96px 76px minmax(0, 1fr) 180px 64px 130px;
  align-items: center;
  gap: 10px;
  padding: 4px 8px 6px;
  border-bottom: 1px solid var(--glean-border);
  font-size: 12px;
  color: var(--glean-text-muted);
}

@media (max-width: 1023px) {
  .sediment-rows__head {
    display: none;
  }
}

.sediment-rows {
  list-style: none;
  margin: 0;
  padding: 0;
}

.sediment-row + .sediment-row {
  border-top: 1px solid var(--glean-border);
}

.sediment-row__main {
  display: grid;
  grid-template-columns: 56px 96px 76px minmax(0, 1fr) 180px 64px 130px;
  align-items: center;
  gap: 10px;
  padding: 10px 4px;
  text-decoration: none;
  color: inherit;
}

.sediment-row__main:hover {
  background: #f7f9ff;
}

.sediment-row__id {
  font-size: 12px;
  color: var(--glean-text-muted);
  font-variant-numeric: tabular-nums;
}

.sediment-row__stem {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.sediment-row__kp,
.sediment-row__time,
.sediment-row__subject,
.sediment-row__status {
  justify-self: start;
}

.sediment-row__mastery {
  font-size: 12px;
  color: var(--glean-text-muted);
}

.sediment-row__kp {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.sediment-row__time {
  text-align: right;
  font-variant-numeric: tabular-nums;
}

.sediment-panel__pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 12px;
}

/* 窄屏：一行放不下就折成两行，仍然一条沉淀一个块 */
@media (max-width: 1023px) {
  .sediment-row__main {
    grid-template-columns: 48px auto auto minmax(0, 1fr) auto;
    row-gap: 4px;
  }

  .sediment-row__kp {
    grid-column: 1 / span 5;
  }

  .sediment-row__time {
    grid-column: 1 / span 5;
    text-align: left;
  }
}
</style>
