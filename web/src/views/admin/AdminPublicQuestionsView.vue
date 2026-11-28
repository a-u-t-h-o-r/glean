<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import {
  applyAdminImport,
  importErrorText,
  listAdminPublicQuestions,
  patchAdminPublicQuestion,
  previewAdminImport,
  rollbackAdminImport,
  type AdminImportApply,
  type AdminImportPreview,
  type AdminImportRollback,
  type AdminPublicQuestionQuery,
  type AdminPublicQuestionRow,
} from '@/api/admin'
import { ApiError } from '@/api/request'
import { useSubjects } from '@/composables/useSubjects'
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

/* 导入向导（B80，api-spec v1.27 §5.10 三端点）：选 CSV → 预检 → 执行 → 批次回滚 */
const importOpen = ref(false)
const importFile = ref<File | null>(null)
const importPreview = ref<AdminImportPreview | null>(null)
const importApplied = ref<AdminImportApply | null>(null)
const importRolledBack = ref<AdminImportRollback | null>(null)
const importBusy = ref(false)
const importError = ref<string | null>(null)
const importForceHint = ref<string | null>(null)
const fileInput = ref<HTMLInputElement | null>(null)

const { options: subjectOptions, load: loadSubjects } = useSubjects()
const filterSubject = ref<string>('')
const filterVerified = ref<string>('')
const filterActive = ref<string>('')
const keyword = ref('')

/** 只为 B82 的分支判定服务：拿到错误码，其余一律走 importErrorText */
function errorCodeOf(cause: unknown): string | null {
  return cause instanceof ApiError ? cause.code : null
}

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
}function reset(): void {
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

/* ---------- 导入向导（B80） ---------- */

const importCanApply = computed<boolean>(() => {
  const preview = importPreview.value
  if (preview === null || importApplied.value !== null) return false
  const busyRows = preview.summary.error + preview.summary.conflict
  return busyRows === 0
})

interface ImportSummaryPart {
  label: string
  value: number
  danger?: boolean
}

const importSummaryParts = computed<ImportSummaryPart[]>(() => {
  const summary = importPreview.value?.summary
  if (!summary) return []
  return [
    { label: COPY.admin.importSummaryNew, value: summary.new },
    { label: COPY.admin.importSummaryUpdate, value: summary.update },
    { label: COPY.admin.importSummaryUnchanged, value: summary.unchanged },
    { label: COPY.admin.importSummaryConflict, value: summary.conflict, danger: summary.conflict > 0 },
    { label: COPY.admin.importSummaryError, value: summary.error, danger: summary.error > 0 },
  ]
})

function resetImport(): void {
  importFile.value = null
  importPreview.value = null
  importApplied.value = null
  importRolledBack.value = null
  importError.value = null
  importForceHint.value = null
  importBusy.value = false
  if (fileInput.value) fileInput.value.value = ''
}

function openImport(): void {
  resetImport()
  importOpen.value = true
}

function pickImportFile(): void {
  if (importBusy.value) return
  fileInput.value?.click()
}

async function onImportFileChange(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement
  const picked = input.files?.[0] ?? null
  if (!picked) return
  importFile.value = picked
  importPreview.value = null
  importApplied.value = null
  importRolledBack.value = null
  importForceHint.value = null
  importError.value = null
  importBusy.value = true
  try {
    importPreview.value = await previewAdminImport(picked)
  } catch (cause) {
    // B82：GLEAN-2010 文件本身非法 → 弹窗留着，只把选中文件清掉，方便重选
    if (errorCodeOf(cause) === 'GLEAN-2010') {
      importFile.value = null
      importPreview.value = null
      input.value = ''
    }
    importError.value = importErrorText(cause) || COPY.admin.importFailed
  } finally {
    importBusy.value = false
  }
}

async function runImport(): Promise<void> {
  const preview = importPreview.value
  if (!preview || importBusy.value || preview.summary.error > 0) return
  importBusy.value = true
  importError.value = null
  try {
    // 必须以响应里的 batchId 为准：同 sha256 会复用旧批次，可能不等于请求值
    importApplied.value = await applyAdminImport(preview.batchId)
    void load()
  } catch (cause) {
    // B82：GLEAN-2011 批次状态不允许 → 关弹窗并把当前文件重新预检一次，不给重试按钮
    if (errorCodeOf(cause) === 'GLEAN-2011') {
      const file = importFile.value
      importOpen.value = false
      importApplied.value = null
      ElMessage.info(COPY.admin.importRevalidateNotice)
      if (file) {
        try {
          importPreview.value = await previewAdminImport(file)
        } catch {
          importPreview.value = null
        }
      }
      return
    }
    importError.value = importErrorText(cause) || COPY.admin.importFailed
  } finally {
    importBusy.value = false
  }
}

async function runRollback(force = false): Promise<void> {
  const applied = importApplied.value
  if (!applied || importBusy.value) return
  importBusy.value = true
  importError.value = null
  importForceHint.value = null
  try {
    const result = await rollbackAdminImport(applied.batchId, force)
    importRolledBack.value = result
    if (result.partial) ElMessage.warning(COPY.admin.importPartialNotice)
    else ElMessage.success(COPY.admin.importRolledBackDone)
    void load()
  } catch (cause) {
    const text = importErrorText(cause) || COPY.admin.importFailed
    importError.value = text
    // 超 24 小时需 force=true（契约 §5.10）：此时把「强制回滚」入口露出来
    importForceHint.value = text
  } finally {
    importBusy.value = false
  }
}

onMounted(() => {
  void loadSubjects()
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
        <el-button size="small" :loading="importBusy" @click="openImport">{{ COPY.admin.importButton }}</el-button>
        <el-button size="small" :loading="loading" @click="load">{{ COPY.admin.refresh }}</el-button>
      </div>
    </header>

    <div class="admin-filters">
      <el-select v-model="filterSubject" class="admin-filter" :placeholder="COPY.admin.filterSubject" @change="search">
        <el-option value="" :label="COPY.admin.filterAll" />
        <el-option v-for="item in subjectOptions" :key="item.code" :value="item.code" :label="item.label" />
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

    <el-dialog
      v-model="importOpen"
      class="admin-dialog"
      :title="COPY.admin.importTitle"
      width="720px"
      append-to-body
      @closed="resetImport"
    >
      <p class="import-intro">{{ COPY.admin.importIntro }}</p>

      <input ref="fileInput" class="sr-only" type="file" accept=".csv,text/csv" @change="onImportFileChange" />

      <div class="import-pick">
        <el-button size="small" :loading="importBusy" @click="pickImportFile">
          {{ importFile ? COPY.admin.importRepick : COPY.admin.importPick }}
        </el-button>
        <span class="import-file">{{ importFile ? importFile.name : '' }}</span>
      </div>
      <p class="import-hint">{{ COPY.admin.importFileHint }}</p>

      <el-alert v-if="importError" class="admin-alert" type="error" :closable="false" show-icon :title="importError" />

      <template v-if="importPreview">
        <h3 class="import-subtitle">{{ COPY.admin.importPreviewTitle }}</h3>
        <div class="import-summary">
          <span
            v-for="part in importSummaryParts"
            :key="part.label"
            class="import-summary__item"
            :class="{ 'is-danger': part.danger }"
          >
            {{ part.label }} {{ part.value }}
          </span>
        </div>
        <el-alert
          v-if="importPreview.reused"
          class="admin-alert"
          type="info"
          :closable="false"
          show-icon
          :title="COPY.admin.importReusedNotice"
        />

        <h3 class="import-subtitle">{{ COPY.admin.importRowTitle }}</h3>
        <div class="import-rows">
          <el-table :data="importPreview.rows" size="small" max-height="260">
            <el-table-column prop="lineNo" :label="COPY.admin.importColLine" width="72" />
            <el-table-column prop="action" :label="COPY.admin.importColAction" width="110" />
            <el-table-column prop="kpCode" :label="COPY.admin.importColKp" width="220" />
            <el-table-column prop="message" :label="COPY.admin.importColMessage" min-width="180" />
          </el-table>
        </div>
      </template>

      <template v-if="importApplied">
        <h3 class="import-subtitle">{{ COPY.admin.importAppliedTitle }}</h3>
        <p class="import-result">
          {{ COPY.admin.importAppliedInserted }}{{ importApplied.inserted }}{{ COPY.admin.importAppliedUpdated
          }}{{ importApplied.updated }}{{ COPY.admin.importAppliedSkipped }}{{ importApplied.skipped
          }}{{ COPY.admin.importAppliedErrors }}{{ importApplied.errors }}
        </p>
      </template>

      <template v-if="importRolledBack">
        <h3 class="import-subtitle">{{ COPY.admin.importRolledBackTitle }}</h3>
        <p class="import-result">
          {{ COPY.admin.importRolledBackDeleted }}{{ importRolledBack.deleted
          }}{{ COPY.admin.importRolledBackDeactivated }}{{ importRolledBack.deactivated
          }}{{ COPY.admin.importRolledBackRestored }}{{ importRolledBack.restored }}
        </p>
      </template>

      <template #footer>
        <el-button size="small" @click="importOpen = false">{{ COPY.admin.importClose }}</el-button>
        <el-button
          v-if="importForceHint && importApplied && !importRolledBack"
          size="small"
          type="warning"
          :loading="importBusy"
          @click="runRollback(true)"
        >
          {{ COPY.admin.importForceRollback }}
        </el-button>
        <el-button
          v-if="importApplied && !importRolledBack"
          size="small"
          type="danger"
          :loading="importBusy"
          @click="runRollback()"
        >
          {{ COPY.admin.importRollback }}
        </el-button>
        <el-button
          v-else-if="!importApplied"
          size="small"
          type="primary"
          :loading="importBusy"
          :disabled="!importCanApply"
          @click="runImport"
        >
          {{ importBusy ? COPY.admin.importApplying : COPY.admin.importApply }}
        </el-button>
      </template>
    </el-dialog>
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

.import-intro {
  margin: 0 0 12px;
  font-size: 13px;
  color: var(--admin-muted);
}

.import-pick {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.import-file {
  font-size: 13px;
  color: var(--admin-text);
  word-break: break-all;
}

.import-hint {
  margin: 8px 0 12px;
  font-size: 12px;
  color: var(--admin-muted);
  word-break: break-all;
}

.import-subtitle {
  margin: 14px 0 8px;
  font-size: 13px;
  font-weight: 600;
  color: var(--admin-text);
}

.import-summary {
  display: flex;
  gap: 14px;
  flex-wrap: wrap;
  margin-bottom: 8px;
  font-size: 13px;
  color: var(--admin-text);
}

.import-summary__item.is-danger {
  color: var(--el-color-danger);
}

.import-rows {
  border: 1px solid var(--admin-border);
  border-radius: 8px;
  overflow: hidden;
}

.import-result {
  margin: 0;
  font-size: 13px;
  color: var(--admin-text);
}

/* 弹窗被 append-to-body 挂到 body 上，拿不到 .admin-shell 的深色令牌，所以单独覆盖一次 */
:global(.admin-dialog) {
  --el-bg-color: #171a21;
  --el-bg-color-overlay: #171a21;
  --el-text-color-primary: #e6e8ec;
  --el-text-color-regular: #e6e8ec;
  --el-border-color: #262b36;
  --el-border-color-light: #262b36;
  --el-border-color-lighter: #262b36;
  --el-fill-color-blank: #171a21;
  --el-fill-color-lighter: #1d212a;
  --el-fill-color-light: #1d212a;
  background: #171a21;
  border-radius: 10px;
}

:global(.admin-dialog .el-dialog__title) {
  color: #e6e8ec;
}

:global(.admin-dialog .el-dialog__headerbtn .el-dialog__close) {
  color: #9aa4b2;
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
