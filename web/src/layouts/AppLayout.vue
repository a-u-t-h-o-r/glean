<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { RouterView, useRoute } from 'vue-router'
import { ElDrawer } from 'element-plus'
import { Expand } from '@element-plus/icons-vue'
import AppSidebar from '@/layouts/AppSidebar.vue'
import { BREAKPOINTS, useMediaQuery } from '@/composables/useBreakpoint'
import { COPY } from '@/utils/copy'

const route = useRoute()
const isDrawer = useMediaQuery(BREAKPOINTS.drawer)
const isMedium = useMediaQuery(BREAKPOINTS.medium)

const drawerOpen = ref(false)

/** 1024–1439 折叠为 64px 图标条（§14）；≥1440 恒展开——用户开关随「收起侧栏」按钮一并删除（033 D-3） */
const collapsed = computed(() => isMedium.value)

/** 路由切换后焦点落到 h1（§14 ②） */
watch(
  () => route.fullPath,
  async () => {
    drawerOpen.value = false
    await nextTick()
    const heading = document.querySelector<HTMLElement>('.glean-main h1')
    heading?.focus()
  },
)
</script>

<template>
  <div class="app-shell" :class="{ 'is-collapsed': collapsed && !isDrawer }">
    <aside v-if="!isDrawer" class="app-sidebar">
      <AppSidebar :collapsed="collapsed" />
    </aside>

    <ElDrawer
      v-else
      v-model="drawerOpen"
      direction="ltr"
      size="240px"
      :with-header="false"
      modal-class="app-drawer"
    >
      <AppSidebar :collapsed="false" />
    </ElDrawer>

    <div class="app-main-col">
      <header class="app-topbar">
        <button
          v-if="isDrawer"
          type="button"
          class="app-topbar__menu"
          :aria-label="COPY.shell.openMenu"
          @click="drawerOpen = true"
        >
          <el-icon><Expand /></el-icon>
        </button>
        <span class="app-topbar__brand">{{ COPY.appName }}</span>
        <span class="app-topbar__spacer" />
      </header>

      <main id="main-content" class="glean-main">
        <RouterView />
      </main>
    </div>
  </div>
</template>

<style scoped>
.app-shell {
  display: grid;
  grid-template-columns: var(--glean-sidebar-w) minmax(0, 1fr);
  min-height: 100vh;
}

.app-shell.is-collapsed {
  grid-template-columns: var(--glean-sidebar-collapsed-w) minmax(0, 1fr);
}

.app-sidebar {
  position: sticky;
  top: 0;
  height: 100vh;
  border-right: 1px solid var(--glean-border);
  background: var(--glean-surface);
}

.app-main-col {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.app-topbar {
  position: sticky;
  top: 0;
  z-index: 10;
  display: flex;
  align-items: center;
  gap: 12px;
  height: 56px;
  padding: 0 16px;
  border-bottom: 1px solid var(--glean-border);
  background: color-mix(in srgb, var(--glean-surface) 92%, transparent);
  backdrop-filter: blur(6px);
}

.app-topbar__brand {
  font-weight: 600;
  letter-spacing: 0.02em;
}

.app-topbar__spacer {
  flex: 1;
}

.app-topbar__menu {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border: 1px solid var(--glean-border);
  border-radius: var(--glean-radius-sm);
  background: var(--glean-surface);
  color: var(--glean-text);
  cursor: pointer;
}

.glean-main {
  flex: 1;
  min-width: 0;
  padding: var(--glean-page-pad);
}

/* 1024–1439：侧栏收成图标条（§14） */
@media (max-width: 1439px) {
  .app-shell,
  .app-shell.is-collapsed {
    grid-template-columns: var(--glean-sidebar-collapsed-w) minmax(0, 1fr);
  }
}

/* 768–1023：单列 + 侧栏抽屉（§14） */
@media (max-width: 1023px) {
  .app-shell,
  .app-shell.is-collapsed {
    grid-template-columns: minmax(0, 1fr);
  }

  .app-sidebar {
    display: none;
  }
}

/* <768：单列，主区 padding 16px（§14） */
@media (max-width: 767px) {
  .glean-main {
    padding: 16px;
  }
}
</style>
