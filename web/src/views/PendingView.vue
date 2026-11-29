<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import MarkdownView from '@/components/MarkdownView.vue'
import { listPendingSediments, type PendingSediment } from '@/api/sediments'
import { getMetaEnums, labelOf, type EnumLabels } from '@/api/meta'
import { ApiError } from '@/api/request'
import { useSubjects } from '@/composables/useSubjects'
import { COPY } from '@/utils/copy'
import type { GateReportEntry, GateRule } from '@/api/types'

const PAGE_SIZE = 20

const items = ref<PendingSediment[]>([])
const total = ref(0)
const loading = ref(false)
const error = ref<ApiError | null>(null)
const expanded = ref<number[]>([])

/** 学科徽标走词表（B88）：命中才显示 label；未命中不猜、不把原始 code 露给用户 */
const { labelOrNull, load: loadSubjects } = useSubjects()

/**
 * 中文标签集中映射，避免组件里散落中文字面量（agent-todos-003 C-18）。
 * 后四条是可选规则：v1.20 的 solvability / answerUniqueness、v1.22 的 answerOptionConsistency、
 * v1.23 的 noSolutionClaim；条件不成立时整条不出现。
 */
const RULE_LABEL: Record<GateRule, string> = {
  confidence: COPY.pending.confidence,
  solutionDepth: COPY.pending.solutionDepth,
  methodPresent: COPY.pending.methodPresent,
  errorCauseEvidence: COPY.pending.errorCauseEvidence,
  solvability: COPY.pending.solvability,
  answerUniqueness: COPY.pending.answerUniqueness,
  answerOptionConsistency: COPY.pending.answerOptionConsistency,
  noSolutionClaim: COPY.pending.noSolutionClaim,
}

/**
 * 可选规则失败时的补充说明（api-spec §5.5）：
 * 指向答案的：answerUniqueness / answerOptionConsistency；指向题面的：solvability；
 * 需人工确认的：noSolutionClaim。四者都落 draft，但用户动作不同。
 */
function ruleHint(rule: string): string | null {
  if (rule === 'answerUniqueness') return COPY.pending.answerUniquenessHint
  if (rule === 'answerOptionConsistency') return COPY.pending.answerOptionConsistencyHint
  if (rule === 'noSolutionClaim') return COPY.pending.noSolutionClaimHint
  return null
}

const hasItems = computed(() => items.value.length > 0)

/** 服务端 labels 是可选增强（api-spec §5.9 v1.8），拿到就用，拿不到用本地映射 */
const labels = ref<EnumLabels | null>(null)

function ruleLabel(rule: string): string {
  return labelOf(labels.value, 'gateRule', rule) ?? RULE_LABEL[rule as GateRule] ?? rule
}

function isExpanded(id: number): boolean {
  return expanded.value.includes(id)
}

function toggle(id: number): void {
  expanded.value = isExpanded(id) ? expanded.value.filter((item) => item !== id) : [...expanded.value, id]
}

function gateOf(item: PendingSediment): GateReportEntry[] {
  return item.gateReport ?? []
}

function confidenceText(item: PendingSediment): string {
  if (item.confidence === null) return '—'
  return item.confidence.toFixed(2)
}

/** 学科标签走词表（api-spec v1.29 §5.9）；词表没命中就不显示标签，避免把 code 当标签露出去 */
function subjectLabel(item: PendingSediment): string | null {
  return labelOrNull(item.subject)
}

async function load(): Promise<void> {
  loading.value = true
  error.value = null
  try {
    const page = await listPendingSediments({ page: 1, size: PAGE_SIZE })
    items.value = page.items
    total.value = page.total
  } catch (cause) {
    error.value = cause instanceof ApiError ? cause : null
  } finally {
    loading.value = false
  }
}

async function loadLabels(): Promise<void> {
  try {
    labels.value = (await getMetaEnums()).labels
  } catch {
    labels.value = null
  }
}

onMounted(() => {
  void load()
  void loadLabels()
  void loadSubjects()
})
</script>

<template>
  <div class="glean-page pending-page">
    <header class="pending-head">
      <h1 class="glean-h1" tabindex="-1">{{ COPY.titles.pending }}</h1>
      <el-button size="small" :loading="loading" @click="load">{{ COPY.pending.refresh }}</el-button>
    </header>
    <p class="pending-intro">{{ COPY.pending.intro }}</p>
    <p v-if="hasItems" class="pending-count">{{ COPY.pending.countPrefix }} {{ total }} {{ COPY.pending.countSuffix }}</p>

    <el-alert
      v-if="error"
      type="error"
      :closable="false"
      show-icon
      :title="COPY.workbench.errorTitle"
      class="pending-error"
    >
      <p class="pending-error__body">
        {{ error.message }}
        <code>{{ error.code }}</code>
      </p>
    </el-alert>

    <div v-loading="loading && !hasItems" class="pending-list">
      <el-empty v-if="!loading && !hasItems && !error" :description="COPY.pending.empty" />
      <article v-for="item in items" :key="item.id" class="pending-item">
        <header class="pending-item__head">
          <span class="pending-item__id">#{{ item.id }}</span>
          <el-tag v-if="subjectLabel(item)" size="small" type="info" class="pending-item__subject">{{ subjectLabel(item) }}</el-tag>
          <el-tag size="small" type="warning">{{ COPY.pending.confidence }} {{ confidenceText(item) }}</el-tag>
          <span class="pending-item__spacer" />
          <el-button link size="small" @click="toggle(item.id)">
            {{ isExpanded(item.id) ? COPY.pending.expanded : COPY.pending.expand }}
          </el-button>
          <router-link :to="`/sediments/${item.id}`">
            <el-button link size="small" type="primary">{{ COPY.sediment.openDetail }}</el-button>
          </router-link>
        </header>
        <div class="pending-item__stem">
          <MarkdownView :source="item.stemMd" />
        </div>
        <div v-if="isExpanded(item.id)" class="pending-item__gate">
          <p class="pending-item__gate-title">{{ COPY.pending.gateTitle }}</p>
          <p v-if="gateOf(item).length === 0" class="pending-item__gate-empty">{{ COPY.pending.noGate }}</p>
          <ul v-else class="pending-item__gate-list">
            <li v-for="entry in gateOf(item)" :key="entry.rule" class="pending-item__gate-row">
              <el-tag size="small" :type="entry.result === 'pass' ? 'success' : 'danger'">
                {{ entry.result === 'pass' ? COPY.pending.gatePass : COPY.pending.gateFail }}
              </el-tag>
              <span class="pending-item__gate-rule">{{ ruleLabel(entry.rule) }}</span>
              <span class="pending-item__gate-reason">
                {{ entry.reason }}
                <span
                  v-if="entry.result === 'fail' && ruleHint(entry.rule)"
                  class="pending-item__gate-hint"
                >（{{ ruleHint(entry.rule) }}）</span>
              </span>
            </li>
          </ul>
        </div>
      </article>
    </div>
  </div>
</template>

<style scoped>
.pending-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 8px;
}

.pending-intro,
.pending-count {
  margin: 0 0 12px;
  font-size: 13px;
  color: var(--glean-text-muted);
}

.pending-error {
  margin-bottom: 12px;
}

.pending-error__body {
  margin: 4px 0 0;
  font-size: 13px;
}

.pending-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-height: 80px;
}

.pending-item {
  border: 1px solid var(--glean-border);
  border-radius: 10px;
  padding: 12px;
  background: #fff;
}

.pending-item__head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}

.pending-item__id {
  font-size: 12px;
  color: var(--glean-text-muted);
}

.pending-item__spacer {
  flex: 1;
}

.pending-item__gate {
  border-top: 1px dashed var(--glean-border);
  padding-top: 8px;
  margin-top: 8px;
}

.pending-item__gate-title {
  margin: 0 0 6px;
  font-size: 13px;
  font-weight: 500;
}

.pending-item__gate-empty {
  margin: 0;
  font-size: 13px;
  color: var(--glean-text-muted);
}

.pending-item__gate-list {
  margin: 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.pending-item__gate-row {
  display: flex;
  align-items: baseline;
  gap: 8px;
  font-size: 13px;
}

.pending-item__gate-rule {
  min-width: 76px;
  color: var(--glean-text);
}

.pending-item__gate-reason {
  flex: 1;
  color: var(--glean-text-muted);
}

.pending-item__gate-hint {
  color: var(--el-color-warning);
}
</style>
