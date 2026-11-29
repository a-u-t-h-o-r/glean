<script setup lang="ts">
import { onMounted, type Component } from 'vue'
import { RouterLink } from 'vue-router'
import { Expand, Fold, Grid, Reading, Refresh, User, Warning } from '@element-plus/icons-vue'
import { COPY } from '@/utils/copy'
import { useLibraryStore } from '@/stores/library'

withDefaults(defineProps<{ collapsed: boolean }>(), { collapsed: false })
const emit = defineEmits<{ (e: 'toggle'): void }>()

// 待定区角标：只取条数（GET /api/sediments/pending 的 total），取不到就保留旧值
const library = useLibraryStore()
onMounted(() => {
  void library.refreshPendingCount()
})

interface NavItem {
  name: string
  path: string
  label: string
  icon: Component
}

/**
 * B73（refactor-consolidated-001 §3）：侧栏 6 项 → 5 项，卡片不再是独立入口。
 * 卡片列表并入「我的」的第二个页签，`/cards` 由路由重定向到 `/me?tab=cards`；
 * 这里删掉条目后仍有 `/cards/new`、`/cards/:cardId` 两个深链路由，所以 `COPY.nav.cards` 保留。
 */
const items: NavItem[] = [
  { name: 'workbench', path: '/workbench', label: COPY.nav.workbench, icon: Grid },
  { name: 'pending', path: '/pending', label: COPY.nav.pending, icon: Warning },
  { name: 'library', path: '/library', label: COPY.nav.library, icon: Reading },
  { name: 'review', path: '/review', label: COPY.nav.review, icon: Refresh },
  { name: 'me', path: '/me', label: COPY.nav.me, icon: User },
]
</script>

<template>
  <div class="sidebar">
    <div class="sidebar__brand">
      <span class="sidebar__brand-mark" aria-hidden="true">G</span>
      <span v-if="!collapsed" class="sidebar__brand-name">{{ COPY.appName }}</span>
    </div>

    <nav class="sidebar__nav">
      <RouterLink
        v-for="item in items"
        :key="item.name"
        :to="item.path"
        class="sidebar__link"
        :class="{ 'is-collapsed': collapsed }"
        :title="collapsed ? item.label : undefined"
      >
        <el-icon class="sidebar__icon"><component :is="item.icon" /></el-icon>
        <span v-if="!collapsed" class="sidebar__label">{{ item.label }}</span>
        <span v-else class="sr-only">{{ item.label }}</span>
        <span
          v-if="item.name === 'pending' && library.pendingCount > 0"
          class="sidebar__badge"
          :class="{ 'is-collapsed': collapsed }"
          :aria-label="`${COPY.nav.pending} ${library.pendingCount}`"
        >
          {{ library.pendingCount }}
        </span>
      </RouterLink>
    </nav>

    <button
      type="button"
      class="sidebar__toggle"
      :aria-label="collapsed ? COPY.shell.expandSidebar : COPY.shell.collapseSidebar"
      :title="collapsed ? COPY.shell.expandSidebar : COPY.shell.collapseSidebar"
      @click="emit('toggle')"
    >
      <el-icon><component :is="collapsed ? Expand : Fold" /></el-icon>
      <span v-if="!collapsed">{{ COPY.shell.collapseSidebar }}</span>
    </button>
  </div>
</template>

<style scoped>
.sidebar {
  display: flex;
  flex-direction: column;
  height: 100%;
  padding: 12px 8px;
  gap: 16px;
}

.sidebar__brand {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 4px 8px;
}

.sidebar__brand-mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border-radius: 8px;
  background: var(--glean-accent);
  color: #fff;
  font-weight: 700;
}

.sidebar__brand-name {
  font-size: 16px;
  font-weight: 600;
  letter-spacing: 0.01em;
}

.sidebar__nav {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.sidebar__link {
  position: relative;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 10px;
  border-radius: var(--glean-radius-sm);
  color: var(--glean-text-secondary);
  text-decoration: none;
  transition: background-color 0.15s ease, color 0.15s ease;
}

.sidebar__link:hover {
  background: var(--glean-surface-sunken);
  color: var(--glean-text);
}

.sidebar__link.router-link-active {
  background: var(--glean-accent-soft);
  color: var(--glean-accent);
  font-weight: 600;
}

.sidebar__link.is-collapsed {
  justify-content: center;
  padding: 8px 0;
}

.sidebar__icon {
  flex: none;
  font-size: 18px;
}

.sidebar__badge {
  margin-left: auto;
  min-width: 20px;
  padding: 0 6px;
  border-radius: 999px;
  background: var(--glean-accent);
  color: #fff;
  font-size: 12px;
  font-variant-numeric: tabular-nums;
  line-height: 20px;
  text-align: center;
}

.sidebar__badge.is-collapsed {
  position: absolute;
  top: 2px;
  right: 4px;
  margin-left: 0;
  min-width: 16px;
  padding: 0 4px;
  font-size: 11px;
  line-height: 16px;
}

.sidebar__toggle {
  display: flex;
  align-items: center;
  gap: 8px;
  justify-content: center;
  margin-top: auto;
  padding: 8px;
  border: 1px solid var(--glean-border);
  border-radius: var(--glean-radius-sm);
  background: var(--glean-surface);
  color: var(--glean-text-secondary);
  font-size: 13px;
  cursor: pointer;
}

.sidebar__toggle:hover {
  color: var(--glean-text);
  border-color: var(--glean-border-strong);
}
</style>
