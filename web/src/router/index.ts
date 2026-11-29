import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import AppLayout from '@/layouts/AppLayout.vue'
import { useAuthStore } from '@/stores/auth'
import { useAdminStore } from '@/stores/admin'
import { setAuthLostHandler } from '@/api/session-events'
import { storage } from '@/utils/storage'
import { COPY } from '@/utils/copy'

declare module 'vue-router' {
  interface RouteMeta {
    /** 公开页（登录/注册/404），不进守卫 */
    public?: boolean
    /** 需要轻画像（可跳过）：profileCompleted=false 时打开抽屉而不跳转（frontend-guide §4） */
    needsProfile?: boolean
    /** 管理台（B76）：非管理员一律打回主站 */
    requiresAdmin?: boolean
    title?: string
  }
}

const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/LoginView.vue'),
    meta: { public: true, title: COPY.titles.login },
  },
  {
    path: '/',
    component: AppLayout,
    children: [
      {
        /**
         * 收束页（B58 形态降级）：`/` 不再直接跳工作台。
         * 这里只是「贴题入口 + 最近记录」，不是会话；真会话语义等契约 v1.32。
         */
        path: '',
        name: 'home',
        component: () => import('@/views/HomeView.vue'),
        meta: { needsProfile: true, title: COPY.titles.home },
      },
      {
        path: 'workbench',
        name: 'workbench',
        component: () => import('@/views/WorkbenchView.vue'),
        meta: { needsProfile: true, title: COPY.titles.workbench },
      },
      {
        path: 'questions/:questionId',
        name: 'solve',
        component: () => import('@/views/SolveView.vue'),
        props: true,
        meta: { title: COPY.titles.solve },
      },
      {
        path: 'pending',
        name: 'pending',
        component: () => import('@/views/PendingView.vue'),
        meta: { title: COPY.titles.pending },
      },
      {
        path: 'library',
        name: 'library',
        component: () => import('@/views/LibraryView.vue'),
        meta: { title: COPY.titles.library },
      },
      {
        path: 'library/:knowledgePointId',
        name: 'knowledge-point',
        component: () => import('@/views/KnowledgePointView.vue'),
        props: true,
        meta: { title: COPY.titles.knowledgePoint },
      },
      {
        path: 'sediments/:sedimentId',
        name: 'sediment-detail',
        component: () => import('@/views/SedimentDetailView.vue'),
        props: true,
        meta: { title: COPY.titles.sediment },
      },
      {
        // B73：卡片列表不再是独立页面，统一收进「我的」页的卡片 tab
        path: 'cards',
        name: 'cards',
        redirect: { path: '/me', query: { tab: 'cards' } },
        meta: { title: COPY.titles.cards },
      },
      {
        path: 'cards/new',
        name: 'card-new',
        component: () => import('@/views/CardEditView.vue'),
        meta: { title: COPY.titles.cards },
      },
      {
        path: 'cards/:cardId',
        name: 'card-detail',
        component: () => import('@/views/CardDetailView.vue'),
        props: true,
        meta: { title: COPY.titles.cards },
      },
      {
        path: 'review',
        name: 'review-home',
        component: () => import('@/views/ReviewHomeView.vue'),
        meta: { title: COPY.titles.review },
      },
      {
        path: 'review/stats',
        name: 'review-stats',
        component: () => import('@/views/ReviewStatsView.vue'),
        meta: { title: COPY.titles.reviewStats },
      },
      {
        path: 'review/:sessionId',
        name: 'review-session',
        component: () => import('@/views/ReviewSessionView.vue'),
        props: true,
        meta: { title: COPY.titles.reviewSession },
      },
      {
        path: 'review/:sessionId/result',
        name: 'review-result',
        component: () => import('@/views/ReviewResultView.vue'),
        props: true,
        meta: { title: COPY.titles.reviewResult },
      },
      {
        path: 'me',
        name: 'me',
        component: () => import('@/views/ProfileView.vue'),
        meta: { title: COPY.titles.me },
      },
    ],
  },
  {
    path: '/admin',
    component: () => import('@/layouts/AdminLayout.vue'),
    redirect: '/admin/dashboard',
    meta: { requiresAdmin: true },
    children: [
      {
        path: 'dashboard',
        name: 'admin-dashboard',
        component: () => import('@/views/admin/AdminDashboardView.vue'),
        meta: { requiresAdmin: true, title: COPY.titles.adminDashboard },
      },
      {
        path: 'public-questions',
        name: 'admin-public-questions',
        component: () => import('@/views/admin/AdminPublicQuestionsView.vue'),
        meta: { requiresAdmin: true, title: COPY.admin.publicTitle },
      },
    ],
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'not-found',
    component: () => import('@/views/NotFoundView.vue'),
    meta: { public: true, title: COPY.titles.notFound },
  },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
  scrollBehavior: () => ({ top: 0 }),
})

/**
 * 管理台能力探测（B76）。
 *
 * 为什么不直接读 `me.role`：`app_user.role` 要到 api-spec v1.28 才落，当前后端不返回该字段。
 * 所以优先用 `me.role === 'ADMIN'`，缺省时用一次 `/api/admin/stats` 探测（403 = 非管理员）。
 * 结果按会话缓存（`stores/admin.ts`），不会每次导航都打一次。
 */
function validateAdminAccess(): Promise<string> {
  return useAdminStore().ensure()
}

/**
 * 守卫三条（frontend-guide §4）：无 token → /login?redirect=…；me 为空先取一次；
 * profileCompleted=false 且目标路由需要画像 → 打开抽屉，不阻断导航。
 * GLEAN-1002/1005 的跳转只在 request.ts 内处理，这里不重复判断。
 */
router.beforeEach(async (to) => {
  if (to.meta.public) return true
  const auth = useAuthStore()
  if (!auth.accessToken) return { path: '/login', query: { redirect: to.fullPath } }
  if (!auth.me) {
    try {
      await auth.fetchMe()
    } catch {
      // 1002 刷新失败会由 request.ts 触发跳登录；此处不重复处理
    }
  }
  if (to.meta.needsProfile && auth.me && !auth.me.profileCompleted && !storage.isProfileHintDismissed()) {
    auth.openProfileDrawer()
  }
  // 管理台（B76）：能力探测一次；非管理员打回主站，不弹红错（403 是预期分支）
  if (to.matched.some((record) => record.meta.requiresAdmin)) {
    const capability = await validateAdminAccess()
    if (capability !== 'admin') return { path: '/workbench' }
  }
  return true
})

router.afterEach((to) => {
  document.title = to.meta.title ? `${to.meta.title} · ${COPY.appName}` : COPY.appName
})

setAuthLostHandler(() => {
  const current = router.currentRoute.value
  if (current.path === '/login') return
  void router.replace({ path: '/login', query: { redirect: current.fullPath } })
})

export default router
