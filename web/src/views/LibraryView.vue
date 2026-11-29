<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import MarkdownView from '@/components/MarkdownView.vue'
import SedimentListPanel from '@/components/SedimentListPanel.vue'
import { getLibraryTree } from '@/api/library'
import { getPublicKnowledgePoint, listPublicKnowledgePoints } from '@/api/public'
import { ApiError } from '@/api/request'
import { useAdminStore } from '@/stores/admin'
import { BREAKPOINTS, useMediaQuery } from '@/composables/useBreakpoint'
import { COPY } from '@/utils/copy'
import { useSubjects } from '@/composables/useSubjects'
import type {
  LibraryNode,
  LibraryTree,
  PublicKnowledgePointDetail,
  PublicKnowledgePointSummary,
} from '@/api/types'

const tree = ref<LibraryTree | null>(null)
const loading = ref(false)
const error = ref<ApiError | null>(null)
const { options: subjectOptions, load: loadSubjects, defaultSubject } = useSubjects()
const subject = ref<string>(defaultSubject.value)

/* ===== B67–B70：视图切换 + 筛选条（全部写进 query，刷新/后退不炸） ===== */
const route = useRoute()
const router = useRouter()

type LibraryViewName = 'tree' | 'sediments'

const rawView = route.query.view
const view = ref<LibraryViewName>(rawView === 'sediments' ? 'sediments' : 'tree')
const statusFilter = ref<string>(typeof route.query.status === 'string' ? route.query.status : '')
const kpFilter = ref<number | null>(
  typeof route.query.kp === 'string' && Number.isFinite(Number(route.query.kp)) ? Number(route.query.kp) : null,
)
/** 知识点 id → 名称：整棵树（不限学科）扁平化，沉淀列表要用它把 id 翻成名字 */
const kpNames = ref<Record<number, string>>({})
const kpOptions = ref<{ id: number; name: string }[]>([])
/** 窄屏（<1024）把知识点树折起来，别让一棵大树占满首屏 */
const isNarrow = useMediaQuery(BREAKPOINTS.drawer)

const statusOptions = computed(() => [
  { value: '', label: COPY.library.allSubject },
  { value: 'draft', label: COPY.sediment.statusDraft },
  { value: 'pending', label: COPY.sediment.statusPending },
  { value: 'confirmed', label: COPY.sediment.statusConfirmed },
])

/** 把当前视图与筛选写回 URL（replace，不新增历史条目——与 /me 页签同一取舍） */
function syncQuery(): void {
  const query: Record<string, string> = {}
  if (view.value === 'sediments') {
    query.view = 'sediments'
    if (subject.value) query.subject = subject.value
    if (statusFilter.value) query.status = statusFilter.value
    if (kpFilter.value !== null) query.kp = String(kpFilter.value)
  }
  void router.replace({ query })
}

function setView(next: LibraryViewName): void {
  if (view.value === next) return
  view.value = next
  syncQuery()
  if (next === 'tree' && !tree.value) void load()
}

function onStatusChange(next: string): void {
  statusFilter.value = next
  syncQuery()
}

function onKpChange(next: number | null): void {
  kpFilter.value = next
  syncQuery()
}

function resetFilters(): void {
  statusFilter.value = ''
  kpFilter.value = null
  syncQuery()
}

/** 窄屏的「跳到知识点」筛选器：选中即进详情页 */
function openKnowledgePoint(value: string | number): void {
  const id = Number(value)
  if (!Number.isFinite(id)) return
  void router.push(`/library/${id}`)
}

function flatten(list: LibraryNode[], acc: { id: number; name: string }[]): void {
  for (const node of list) {
    acc.push({ id: node.knowledgePointId, name: node.name })
    if (node.children && node.children.length > 0) flatten(node.children, acc)
  }
}

/** 只为了拿 id→名称与筛选下拉，跟当前学科无关，所以不带 subject 参数 */
async function loadAllKnowledgePoints(): Promise<void> {
  try {
    const data = await getLibraryTree()
    const flat: { id: number; name: string }[] = []
    flatten(data.nodes, flat)
    kpOptions.value = flat
    const map: Record<number, string> = {}
    for (const item of flat) map[item.id] = item.name
    kpNames.value = map
  } catch {
    /* 名称拿不到不影响列表本身，只是知识点列显示「未挂知识点」 */
  }
}

/* 公共库（api-spec §5.8，只读；没有 tree 端点，客户端按 parentId 组树） */
const tab = ref<'mine' | 'public'>('mine')
const publicList = ref<PublicKnowledgePointSummary[]>([])
const publicLoading = ref(false)
const publicError = ref<ApiError | null>(null)
const publicDetailOpen = ref(false)
const publicDetail = ref<PublicKnowledgePointDetail | null>(null)

const nodes = computed<LibraryNode[]>(() => tree.value?.nodes ?? [])
const unmountedCount = computed(() => tree.value?.unmountedCount ?? 0)
const hasNodes = computed(() => nodes.value.length > 0)

/**
 * B71：公共库页签与 `/api/public/**` 都只对管理员开放（后端 A108 已把该族收紧为 ADMIN）。
 * A113（`me.role`）未落前用 stores/admin.ts 的能力探测；登录页通常已探测过，这里只在 unknown 时补一次。
 */
const admin = useAdminStore()
const isAdmin = computed(() => admin.isAdmin)

const padded = (children: LibraryNode[], level: number): LibraryNode[] =>
  children.map((child) => ({ ...child, children: padded(child.children ?? [], level + 1) }))

function treeProps(): { children: string; label: string } {
  return { children: 'children', label: 'name' }
}

/** sedimentCount=0 的节点仍然可见（公共骨架影子），标「陌生」 */
function isStrange(node: LibraryNode): boolean {
  return node.sedimentCount === 0
}

async function load(): Promise<void> {
  loading.value = true
  error.value = null
  try {
    const data = await getLibraryTree(subject.value)
    tree.value = { ...data, nodes: padded(data.nodes, 0) }
  } catch (cause) {
    error.value = cause instanceof ApiError ? cause : null
  } finally {
    loading.value = false
  }
}

function switchSubject(next: string): void {
  if (subject.value === next) return
  subject.value = next
  // 沉淀视图的学科筛选也走这里：只同步 URL，列表由 SedimentListPanel 的 watch 自己重拉
  if (view.value === 'sediments') syncQuery()
  else void load()
}

/**
 * 公共库没有 tree 端点（api-spec §5.8 只有 3 个只读端点），
 * 所以一次取全量（size 上限 100）再按 parentId 在客户端组树（todos-005 口径 19）。
 */
const PUBLIC_PAGE_SIZE = 100

async function loadPublic(): Promise<void> {
  // B71：非管理员既看不到页签，也不许在后台偷偷发请求（/api/public/** 已收紧为 ADMIN 专用）
  if (!admin.isAdmin) return
  publicLoading.value = true
  publicError.value = null
  try {
    const data = await listPublicKnowledgePoints({ subject: subject.value, page: 1, size: PUBLIC_PAGE_SIZE })
    publicList.value = data.items
  } catch (cause) {
    publicError.value = cause instanceof ApiError ? cause : null
  } finally {
    publicLoading.value = false
  }
}

interface PublicNode extends PublicKnowledgePointSummary {
  children: PublicNode[]
}

/** parentId 组树：找不到父节点的（父不在本页/已下架）挂到根上，保证不丢数据 */
const publicTree = computed<PublicNode[]>(() => {
  const nodes = new Map<number, PublicNode>()
  for (const item of publicList.value) nodes.set(item.id, { ...item, children: [] })
  const roots: PublicNode[] = []
  for (const node of nodes.values()) {
    const parent = node.parentId === null ? null : nodes.get(node.parentId)
    if (parent) parent.children.push(node)
    else roots.push(node)
  }
  const byLevel = (a: PublicNode, b: PublicNode): number => a.level - b.level || a.id - b.id
  roots.sort(byLevel)
  for (const node of nodes.values()) node.children.sort(byLevel)
  return roots
})

/** 只读查看：公共库没有任何写入口（api-spec 铁律 5） */
async function openPublicDetail(knowledgePointId: number): Promise<void> {
  publicError.value = null
  try {
    publicDetail.value = await getPublicKnowledgePoint(knowledgePointId)
    publicDetailOpen.value = true
  } catch (cause) {
    publicError.value = cause instanceof ApiError ? cause : null
  }
}

onMounted(async () => {
  // 先取学科词表：默认学科取词表首项（v1.29 §5.9）；词表拿不到就保持空串，不凭空造 MATH
  await loadSubjects()
  const querySubject = typeof route.query.subject === 'string' ? route.query.subject : ''
  const nextDefault = querySubject || defaultSubject.value
  if (nextDefault !== subject.value) {
    subject.value = nextDefault
    void load()
  } else {
    void load()
  }
  // B71：登录页通常已探测过能力；只有在 unknown（例如直接刷新 /library）时补一次，
  // 拿到 denied 后不再重试，因此这条路径不会产生 403 请求。
  if (admin.capability === 'unknown') await admin.ensure()
  if (admin.isAdmin) void loadPublic()
  else tab.value = 'mine'
  // 知识点名称（沉淀列表要把 id 翻成名字）：与学科无关，整棵树取一次
  void loadAllKnowledgePoints()
})

watch(tab, (next) => {
  if (next !== 'public') return
  if (!admin.isAdmin) {
    tab.value = 'mine'
    return
  }
  if (publicList.value.length === 0 && !publicLoading.value) void loadPublic()
})
</script>

<template>
  <div class="glean-page library-page">
    <header class="library-head">
      <h1 class="glean-h1" tabindex="-1">{{ COPY.titles.library }}</h1>
      <div class="library-head__actions">
        <el-radio-group class="library-subject" :model-value="subject" size="small" @change="switchSubject($event as string)">
          <el-radio-button v-for="item in subjectOptions" :key="item.code" :value="item.code">
            {{ item.label }}
          </el-radio-button>
        </el-radio-group>
        <el-button size="small" :loading="loading" @click="load">{{ COPY.library.refresh }}</el-button>
      </div>
    </header>
    <el-tabs v-model="tab" class="library-tabs">
      <el-tab-pane :label="COPY.titles.library" name="mine">
        <div class="library-view">
          <el-radio-group class="library-view__switch" :model-value="view" size="small" @change="setView($event as LibraryViewName)">
            <el-radio-button value="tree">{{ COPY.library.viewTree }}</el-radio-button>
            <el-radio-button value="sediments">{{ COPY.library.viewSediments }}</el-radio-button>
          </el-radio-group>
        </div>

        <div v-if="view === 'sediments'" class="library-filters">
          <el-select
            class="library-filters__select library-filter-status"
            :model-value="statusFilter"
            size="small"
            :placeholder="COPY.library.filterStatus"
            @change="onStatusChange($event as string)"
          >
            <el-option v-for="item in statusOptions" :key="item.value" :label="item.label" :value="item.value" />
          </el-select>
          <el-select
            class="library-filters__select library-filter-kp"
            :model-value="kpFilter ?? ''"
            size="small"
            :placeholder="COPY.library.filterKp"
            clearable
            @change="onKpChange($event === '' || $event === null ? null : Number($event))"
          >
            <el-option :label="COPY.library.allSubject" :value="''" />
            <el-option v-for="item in kpOptions" :key="item.id" :label="item.name" :value="String(item.id)" />
          </el-select>
          <el-button link size="small" @click="resetFilters">{{ COPY.library.filterReset }}</el-button>
        </div>

        <template v-if="view === 'tree'">
          <p class="library-intro">{{ COPY.library.intro }}</p>
          <p v-if="unmountedCount > 0" class="library-unmounted">
            {{ COPY.library.unmountedPrefix }} {{ unmountedCount }} {{ COPY.library.unmountedSuffix }}
          </p>

          <el-alert v-if="error" type="error" :closable="false" show-icon :title="COPY.library.loadFailed">
            <p class="library-error">{{ error.message }} <code>{{ error.code }}</code></p>
          </el-alert>

          <!-- B70：窄屏不铺一棵大树，降级成一个「跳到知识点」的折叠筛选器 -->
          <div v-if="isNarrow" class="library-body library-body--narrow">
            <el-select
              class="library-narrow-kp"
              :model-value="kpFilter ?? ''"
              size="small"
              :placeholder="COPY.library.filterKp"
              filterable
              @change="openKnowledgePoint($event)"
            >
              <el-option v-for="item in kpOptions" :key="item.id" :label="item.name" :value="String(item.id)" />
            </el-select>
            <p class="library-empty-hint">{{ COPY.library.narrowTreeHint }}</p>
          </div>

          <div v-else v-loading="loading" class="library-body">
            <el-empty v-if="!loading && !hasNodes && !error" :description="COPY.library.empty">
              <p class="library-empty-hint">{{ COPY.library.emptyHint }}</p>
            </el-empty>

            <el-tree
              v-else
              :data="nodes"
              :props="treeProps()"
              node-key="knowledgePointId"
              :default-expand-all="true"
              :expand-on-click-node="false"
              class="library-tree"
            >
              <template #default="{ data }">
                <router-link :to="`/library/${data.knowledgePointId}`" class="library-node">
                  <span class="library-node__name">{{ data.name }}</span>
                  <el-tag v-if="isStrange(data)" size="small" type="info">{{ COPY.library.strange }}</el-tag>
                  <el-tag v-else size="small" type="success">
                    {{ data.sedimentCount }} {{ COPY.library.sedimentSuffix }}
                  </el-tag>
                </router-link>
              </template>
            </el-tree>
          </div>
        </template>

        <template v-else>
          <p class="library-intro">{{ COPY.library.sedimentsIntro }}</p>
          <SedimentListPanel
            :subject="subject"
            :status="statusFilter"
            :knowledge-point-id="kpFilter ?? undefined"
            :knowledge-point-names="kpNames"
          />
        </template>
      </el-tab-pane>
      <el-tab-pane v-if="isAdmin" :label="COPY.library.publicTab" name="public">
        <p class="library-intro">{{ COPY.library.publicIntro }}</p>

        <el-alert
          v-if="publicError"
          type="error"
          :closable="false"
          show-icon
          :title="COPY.library.publicLoadFailedList"
        >
          <p class="library-error">{{ publicError.message }} <code>{{ publicError.code }}</code></p>
        </el-alert>

        <div v-loading="publicLoading" class="library-body">
          <el-empty v-if="!publicLoading && publicTree.length === 0 && !publicError" :description="COPY.library.publicEmpty" />
          <el-tree
            v-else
            class="public-tree"
            :data="publicTree"
            node-key="id"
            :props="{ label: 'name', children: 'children' }"
            default-expand-all
            :expand-on-click-node="false"
          >
            <template #default="{ data }">
              <button type="button" class="public-item__main" @click="openPublicDetail((data as PublicNode).id)">
                <span class="public-item__name">{{ (data as PublicNode).name }}</span>
                <el-tag size="small" type="info">{{ (data as PublicNode).code }}</el-tag>
                <el-tag size="small" type="info" effect="plain">
                  {{ COPY.library.publicLevelPrefix }} {{ (data as PublicNode).level }}
                </el-tag>
              </button>
            </template>
          </el-tree>
        </div>
      </el-tab-pane>
    </el-tabs>

    <el-dialog v-model="publicDetailOpen" :title="COPY.library.detailTitle" width="560px" append-to-body>
      <div v-if="publicDetail" class="public-detail">
        <div class="public-detail__meta">
          <el-tag size="small" type="info">{{ publicDetail.code }}</el-tag>
          <el-tag size="small" type="info">
            {{ COPY.library.publicQuestionCountPrefix }} {{ publicDetail.publicQuestionCount }}
            {{ COPY.library.publicQuestionCountSuffix }}
          </el-tag>
        </div>
        <MarkdownView v-if="publicDetail.descriptionMd" :source="publicDetail.descriptionMd" />
        <p v-else class="library-empty-hint">{{ COPY.library.descriptionEmpty }}</p>
        <p v-if="publicDetail.aliases && publicDetail.aliases.length > 0" class="public-detail__line">
          {{ COPY.library.publicAliasesPrefix }}：{{ publicDetail.aliases.join(' / ') }}
        </p>
        <p v-if="publicDetail.prereqIds.length > 0" class="public-detail__line">
          {{ COPY.library.publicPrereqPrefix }}：#{{ publicDetail.prereqIds.join('、#') }}
        </p>
        <p v-if="publicDetail.relatedIds.length > 0" class="public-detail__line">
          {{ COPY.library.publicRelatedPrefix }}：#{{ publicDetail.relatedIds.join('、#') }}
        </p>
      </div>
      <template #footer>
        <el-button size="small" @click="publicDetailOpen = false">{{ COPY.library.publicClose }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.library-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.library-head__actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.library-intro,
.library-unmounted {
  margin: 4px 0 8px;
  font-size: 13px;
  color: var(--glean-text-muted);
}

.library-error {
  margin: 4px 0 0;
  font-size: 13px;
}

.library-body {
  border: 1px solid var(--glean-border);
  border-radius: 10px;
  background: #fff;
  padding: 8px;
  min-height: 120px;
}

.library-empty-hint {
  margin: 8px 0 0;
  font-size: 13px;
  color: var(--glean-text-muted);
}

.library-node {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  color: var(--glean-text);
  text-decoration: none;
}

.library-node:hover .library-node__name {
  color: var(--glean-accent);
}

.library-view {
  display: flex;
  align-items: center;
  gap: 12px;
  margin: 2px 0 8px;
}

.library-view__switch :deep(.el-radio-button__inner) {
  padding: 5px 12px;
}

.library-filters {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 8px;
}

.library-filters__select {
  width: 180px;
}

.library-body--narrow {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.library-narrow-kp {
  width: 100%;
  max-width: 320px;
}

.library-tabs {
  margin-top: 4px;
}

.public-item__main {
  width: 100%;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px;
  border: none;
  border-radius: 8px;
  background: transparent;
  text-align: left;
  cursor: pointer;
  font: inherit;
  color: var(--glean-text);
}

.public-item__main:hover,
.public-item__main:focus-visible {
  background: var(--el-fill-color-light);
}

.public-item__name {
  font-size: 14px;
}

.public-detail {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.public-detail__meta {
  display: flex;
  align-items: center;
  gap: 8px;
}

.public-detail__line {
  margin: 0;
  font-size: 13px;
  color: var(--glean-text-muted);
}
</style>
