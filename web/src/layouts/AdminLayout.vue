<script setup lang="ts">
import { nextTick, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ArrowRight, SwitchButton } from '@element-plus/icons-vue'
import { useAuthStore } from '@/stores/auth'
import { useAdminStore } from '@/stores/admin'
import { COPY } from '@/utils/copy'

/**
 * 管理台独立 layout（B76）。
 *
 * 三条纪律：
 *  1. **深色只作用于这里**：所有变量都挂在 `.admin-shell` 上，用 `data-theme="dark"` 标记，
 *     不写 `html.dark`、不动全局 `body`，主站配色不受影响。
 *  2. 与主应用完全隔离：自己的顶栏/侧栏，不复用 AppLayout 的 Grid。
 *  3. 焦点管理跟主站一致：路由切换后把焦点落到 `main h1`（键盘用户不必重新 Tab 一遍）。
 */

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const admin = useAdminStore()
const mainRef = ref<HTMLElement | null>(null)

const navItems = [
  { name: 'admin-dashboard', label: COPY.admin.navDashboard, to: '/admin/dashboard' },
  { name: 'admin-public-questions', label: COPY.admin.navPublicLibrary, to: '/admin/public-questions' },
]

watch(
  () => route.fullPath,
  async () => {
    await nextTick()
    mainRef.value?.querySelector<HTMLElement>('h1')?.focus()
  },
  { immediate: true },
)

async function logout(): Promise<void> {
  await auth.logout()
  admin.reset()
  ElMessage.success(COPY.auth.logoutDone)
  await router.replace('/login')
}
</script>

<template>
  <div class="admin-shell" data-theme="dark">
    <header class="admin-top">
      <span class="admin-top__brand">{{ COPY.admin.brand }}</span>
      <span class="admin-top__user">{{ auth.me?.displayName || auth.me?.username || '' }}</span>
      <router-link class="admin-top__link" to="/workbench">
        <span>{{ COPY.admin.backToApp }}</span>
        <el-icon><ArrowRight /></el-icon>
      </router-link>
      <el-button class="admin-top__logout" size="small" :icon="SwitchButton" text @click="logout">
        {{ COPY.admin.logout }}
      </el-button>
    </header>

    <div class="admin-body">
      <nav class="admin-nav" :aria-label="COPY.admin.navLabel">
        <router-link
          v-for="item in navItems"
          :key="item.name"
          class="admin-nav__item"
          :to="item.to"
          active-class="is-active"
        >
          {{ item.label }}
        </router-link>
      </nav>
      <main ref="mainRef" class="admin-main">
        <router-view />
      </main>
    </div>
  </div>
</template>

<style scoped>
.admin-shell {
  /* 深色令牌只在此作用域内生效 */
  --admin-bg: #0f1115;
  --admin-panel: #171a21;
  --admin-panel-2: #1d212a;
  --admin-border: #262b36;
  --admin-text: #e6e8ec;
  --admin-muted: #9aa4b2;
  --admin-accent: #5b8def;

  /* Element Plus 组件变量随作用域覆盖，不污染主站 */
  --el-bg-color: var(--admin-panel);
  --el-bg-color-overlay: var(--admin-panel-2);
  --el-text-color-primary: var(--admin-text);
  --el-text-color-regular: var(--admin-text);
  --el-text-color-secondary: var(--admin-muted);
  --el-border-color: var(--admin-border);
  --el-border-color-light: var(--admin-border);
  --el-fill-color-blank: var(--admin-panel);
  --el-color-primary: var(--admin-accent);
  /* 表格：默认主题会把行底刷成白色，深色壳里必须逐项覆盖（B78） */
  --el-table-bg-color: transparent;
  --el-table-tr-bg-color: transparent;
  --el-table-header-bg-color: var(--admin-panel-2);
  --el-table-header-text-color: var(--admin-muted);
  --el-table-text-color: var(--admin-text);
  --el-table-border-color: var(--admin-border);
  --el-table-row-hover-bg-color: var(--admin-panel-2);
  --el-fill-color-lighter: var(--admin-panel-2);
  --el-bg-color-page: var(--admin-bg);
  /* 加载遮罩：默认白色会把深色表格整块刷白（B78） */
  --el-mask-color: rgba(15, 17, 21, 0.72);

  min-height: 100vh;
  background: var(--admin-bg);
  color: var(--admin-text);
}

.admin-top {
  display: flex;
  align-items: center;
  gap: 16px;
  height: 56px;
  padding: 0 20px;
  border-bottom: 1px solid var(--admin-border);
  background: var(--admin-panel);
}

.admin-top__brand {
  font-weight: 600;
  letter-spacing: 0.2px;
}

.admin-top__user {
  margin-left: auto;
  color: var(--admin-muted);
  font-size: 13px;
}

.admin-top__link {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  color: var(--admin-accent);
  font-size: 13px;
  text-decoration: none;
}

.admin-top__logout {
  color: var(--admin-muted);
}

.admin-body {
  display: grid;
  grid-template-columns: 200px minmax(0, 1fr);
  min-height: calc(100vh - 56px);
}

.admin-nav {
  padding: 16px 12px;
  border-right: 1px solid var(--admin-border);
  background: var(--admin-panel);
}

.admin-nav__item {
  display: block;
  padding: 9px 12px;
  border-radius: 8px;
  color: var(--admin-muted);
  font-size: 14px;
  text-decoration: none;
}

.admin-nav__item:hover {
  color: var(--admin-text);
  background: var(--admin-panel-2);
}

.admin-nav__item.is-active {
  color: #fff;
  background: var(--admin-accent);
}

.admin-main {
  padding: 24px;
  min-width: 0;
}

@media (max-width: 1023px) {
  .admin-body {
    grid-template-columns: minmax(0, 1fr);
  }

  .admin-nav {
    display: flex;
    gap: 8px;
    padding: 10px 16px;
    border-right: 0;
    border-bottom: 1px solid var(--admin-border);
    overflow-x: auto;
  }

  .admin-main {
    padding: 16px;
  }
}
</style>
