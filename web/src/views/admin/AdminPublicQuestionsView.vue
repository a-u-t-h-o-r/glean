<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import {
  listAdminPublicQuestions,
  patchAdminPublicQuestion,
  type AdminPublicQuestionQuery,
  type AdminPublicQuestionRow,
} from '@/api/admin'
import { COPY } from '@/utils/copy'

/**
 * 管理台「公共库」页签（B78）。
 *
 * 本轮只做 **A109 已落地** 的两件事：列表（筛选/分页/引用计数）与停用开关。
 * 导入向导（选文件 → 预检 → 执行 → 批次回滚）依赖后端 A110–A112，尚未落地，
 * 按「不自造端点」的纪律只留一个禁用入口，落地后接 `POST .../import/preview` 三条即可。
 *
 * 纪律：停用改的是 `is_active`，**后端不做物理删除**（A109 明确「只改 is_active」），
 * 所以界面文案写「停用 / 恢复」，不写「删除」。
 */

const rows = ref<AdminPublicQuestionRow[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(20)
const loading = ref(false)
const error = ref<string | null>(null)
const pendingId = ref<number | null>(null)

const filterSubject = ref<string>('')
const filterVerified = ref<string>('')
const filterActive = ref<string>('')
const keyword = ref('')

const hasRows = computed(() => rows.value.length > 0)

const VERIFIED_OPTIONS = computed(() => [
  { value: '', label: COPY.admin.filterAll },
  { value: 'pending', label: COPY.admin.verifiedPending },
  { value: 'assumed', label: COPY.admin.verifiedAssumed },
  { value: 'verified', label: COPY.admin.verifiedVerified },
])

const ACTIVE_OPTIONS = computed(() => [
  { value: '', label: COPY.admin.filterAll },
  { value: 'true', label: COPY.admin.statusEnabled },
  { value: 'false', label: COPY.admin.statusDisabled },
])

function buildQuery(): AdminPublicQuestionQuery {
  const query: AdminPublicQuestionQuery = { page: page.value, size: size.value }
  if (filterSubject.value) query.subject = filterSubject.value
  if (filterVerified.value) query.verifiedBy = filterVerified.value
  if (filterActive.value) query.isActive = filterActive.value === 'true'
  const q = keyword.value.trim()
  if (q) query.q = q
  return query
}

async function load(): Promise<void> {
  loading.value = true
  error.value = null
  try {
    const result = await listAdminPublicQuestions(buildQuery())
    rows.value = result.items
    total.value = result.total
  } catch (cause) {
    error.value = cause instanceof Error ? cause.message : COPY.admin.publicLoadFailed
    rows.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

async function toggleActive(row: AdminPublicQuestionRow): Promise<void> {
  const next = !row.isActive
  pendingId.value = row.id
  try {
    const updated = await patchAdminPublicQuestion(row.id, next)
    const index = rows.value.findIndex((item) => item.id === row.id)
    if (index >= 0) rows.value[index] = updated
    ElMessage.success(next ? COPY.admin.statusEnabledDone : COPY.admin.statusDisabledDone)
  } catch (cause) {
    ElMessage.error(cause instanceof Error ? cause.message : COPY.admin.statusUpdateFailed)
  } finally {
    pendingId.value = null
  }
}

function search(): void {
  page.value = 1
  void load()
}

function reset(): void {
  filterSubject.value = ''
  filterVerified.value = ''
  filterActive.value = ''
  keyword.value = ''
  page.value = 1
  void load()
}

function changePage(next: number): void {
  page.value = next
  void load()
}

function changeSize(next: number): void {
  size.value = next
  page.value = 1
  void load()
}

function stemPreview(text: string): string {
  const flat = text.replace(/\s+/g, ' ').trim()
  return flat.length > 60 ? `${flat.slice(0, 60)}…` : flat
}

onMounted(() => {
  void load()
})
</script>

<template>
  <section class="admin-page">
    <header class="admin-head">
      <div>
        <h1 class="admin-title" tabindex="-1">{{ COPY.admin.publicTitle }}</h1>
        <p class="admin-intro">{{ COPY.admin.publicIntro }}</p>
      </div>
      <div class="admin-head__actions">
        <el-tooltip :content="COPY.admin.importDisabledHint" placement="bottom">
          <span>
            <el-button size="small" disabled>{{ COPY.admin.importButton }}</el-button>
          </span>
        </el-tooltip>
        <el-button size="small" :loading="loading" @click="load">{{ COPY.admin.refresh }}</el-button>
      </div>
    </header>

    <div class="admin-filters">
      <el-select v-model="filterSubject" class="admin-filter" :placeholder="COPY.admin.filterSubject" @change="search">
        <el-option value="" :label="COPY.admin.filterAll" />
        <el-option value="MATH" :label="COPY.admin.subjectMath" />
        <el-option value="NETWORK" :label="COPY.admin.subjectNetwork" />
      </el-select>
      <el-select v-model="filterVerified" class="admin-filter" :placeholder="COPY.admin.filterVerified" @change="search">
        <el-option v-for="option in VERIFIED_OPTIONS" :key="option.value" :value="option.value" :label="option.label" />
      </el-select>
      <el-select v-model="filterActive" class="admin-filter" :placeholder="COPY.admin.filterStatus" @change="search">
        <el-option v-for="option in ACTIVE_OPTIONS" :key="option.value" :value="option.value" :label="option.label" />
      </el-select>
      <el-input
        v-model="keyword"
        class="admin-filter admin-filter--wide"
        :placeholder="COPY.admin.searchPlaceholder"
        clearable
        @keyup.enter="search"
      />
      <el-button size="small" type="primary" @click="search">{{ COPY.admin.searchButton }}</el-button>
      <el-button size="small" text @click="reset">{{ COPY.admin.resetButton }}</el-button>
    </div>

    <el-alert v-if="error" class="admin-alert" type="error" :closable="false" show-icon :title="error" />

    <div class="admin-table" v-loading="loading">
      <el-table :data="rows" size="small" row-key="id" empty-text=" ">
        <el-table-column :label="COPY.admin.colId" width="80">
          <template #default="{ row }">#{{ row.id }}</template>
        </el-table-column>
        <el-table-column :label="COPY.admin.colKnowledgePoint" min-width="150">
          <template #default="{ row }">
            <span class="admin-mono">{{ row.knowledgePointCode || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column :label="COPY.admin.colStem" min-width="280">
          <template #default="{ row }">
            <span class="admin-stem" :title="row.stemMd">{{ stemPreview(row.stemMd) }}</span>
          </template>
        </el-table-column>
        <el-table-column :label="COPY.admin.colDifficulty" width="90">
          <template #default="{ row }">
            {{ row.difficulty === null ? '—' : `${COPY.admin.difficultyPrefix}${row.difficulty}` }}
          </template>
        </el-table-column>
        <el-table-column :label="COPY.admin.colVerified" width="110">
          <template #default="{ row }">
            <el-tag v-if="row.verifiedBy" size="small" effect="plain" type="info">{{ row.verifiedBy }}</el-tag>
            <span v-else>—</span>
          </template>
        </el-table-column>
        <el-table-column :label="COPY.admin.colRefCount" width="120">
          <template #default="{ row }">
            <span :class="['admin-ref', row.sedimentRefCount > 0 ? 'is-referenced' : '']">
              {{ row.sedimentRefCount > 0 ? `${COPY.admin.refPrefix}${row.sedimentRefCount}` : COPY.admin.refNone }}
            </span>
          </template>
        </el-table-column>
        <el-table-column :label="COPY.admin.colStatus" width="150">
          <template #default="{ row }">
            <span class="admin-status">
              <el-tag :type="row.isActive ? 'success' : 'info'" size="small" effect="plain">
                {{ row.isActive ? COPY.admin.statusEnabled : COPY.admin.statusDisabled }}
              </el-tag>
              <el-switch
                :model-value="row.isActive"
                :loading="pendingId === row.id"
                :aria-label="row.isActive ? COPY.admin.statusEnabled : COPY.admin.statusDisabled"
                @change="toggleActive(row)"
              />
            </span>
          </template>
        </el-table-column>
      </el-table>

      <p v-if="!hasRows && !loading && !error" class="admin-empty">{{ COPY.admin.publicEmpty }}</p>
    </div>

    <div class="admin-pager">
      <span class="admin-pager__total">{{ COPY.admin.totalPrefix }}{{ total }}{{ COPY.admin.totalSuffix }}</span>
      <el-pagination
        v-if="total > size"
        small
        background
        layout="prev, pager, next, sizes"
        :current-page="page"
        :page-size="size"
        :total="total"
        :page-sizes="[20, 50, 100]"
        @current-change="changePage"
        @size-change="changeSize"
      />
    </div>
  </section>
</template>

<style scoped>
.admin-page {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.admin-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.admin-title {
  margin: 0 0 6px;
  font-size: 20px;
  font-weight: 600;
  color: var(--admin-text);
}

.admin-title:focus {
  outline: none;
}

.admin-intro {
  margin: 0;
  font-size: 13px;
  color: var(--admin-muted);
}

.admin-head__actions {
  display: flex;
  gap: 8px;
}

.admin-filters {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.admin-filter {
  width: 150px;
}

.admin-filter--wide {
  width: 240px;
}

.admin-table {
  border: 1px solid var(--admin-border);
  border-radius: 10px;
  background: var(--admin-panel);
  padding: 4px 8px;
}

.admin-status {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.admin-mono {
  font-family: var(--glean-font-mono, ui-monospace, SFMono-Regular, Menlo, monospace);
  font-size: 12px;
  color: var(--admin-muted);
}

.admin-stem {
  display: inline-block;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--admin-text);
}

.admin-ref {
  font-size: 12px;
  color: var(--admin-muted);
}

.admin-ref.is-referenced {
  color: var(--admin-accent);
}

.admin-empty {
  margin: 16px 0;
  text-align: center;
  font-size: 13px;
  color: var(--admin-muted);
}

.admin-pager {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.admin-pager__total {
  font-size: 12px;
  color: var(--admin-muted);
}

.admin-alert {
  margin: 0;
}

@media (max-width: 1023px) {
  .admin-filter {
    width: 100%;
  }

  .admin-filter--wide {
    width: 100%;
  }
}
</style>
