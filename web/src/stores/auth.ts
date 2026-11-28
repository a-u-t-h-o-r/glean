import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { authApi, type LoginPayload, type RegisterPayload } from '@/api/auth'
import type { AuthSessionResult, Me } from '@/api/types'
import { storage } from '@/utils/storage'

export const useAuthStore = defineStore('auth', () => {
  const accessToken = ref<string | null>(storage.getAccessToken())
  const refreshToken = ref<string | null>(storage.getRefreshToken())
  const me = ref<Me | null>(null)
  const loadingMe = ref(false)
  const profileDrawerOpen = ref(false)

  const isAuthed = computed(() => accessToken.value !== null)
  const profileCompleted = computed(() => me.value?.profileCompleted ?? false)

  function setTokens(nextAccessToken: string, nextRefreshToken: string): void {
    accessToken.value = nextAccessToken
    refreshToken.value = nextRefreshToken
    storage.setAccessToken(nextAccessToken)
    storage.setRefreshToken(nextRefreshToken)
  }

  function clear(): void {
    accessToken.value = null
    refreshToken.value = null
    me.value = null
    storage.setAccessToken(null)
    storage.setRefreshToken(null)
  }

  async function fetchMe(): Promise<Me> {
    loadingMe.value = true
    try {
      const result = await authApi.me()
      me.value = result
      return result
    } finally {
      loadingMe.value = false
    }
  }

  async function applySession(result: AuthSessionResult): Promise<void> {
    setTokens(result.accessToken, result.refreshToken)
    await fetchMe()
  }

  async function login(payload: LoginPayload): Promise<void> {
    await applySession(await authApi.login(payload))
  }

  async function register(payload: RegisterPayload): Promise<void> {
    await applySession(await authApi.register(payload))
  }

  async function logout(): Promise<void> {
    try {
      await authApi.logout(refreshToken.value)
    } catch {
      // 登出失败不阻塞本地清态（api-spec §5.1）
    }
    clear()
  }

  function openProfileDrawer(): void {
    profileDrawerOpen.value = true
  }

  function closeProfileDrawer(): void {
    profileDrawerOpen.value = false
  }

  return {
    accessToken,
    refreshToken,
    me,
    loadingMe,
    isAuthed,
    profileCompleted,
    profileDrawerOpen,
    setTokens,
    clear,
    fetchMe,
    login,
    register,
    logout,
    openProfileDrawer,
    closeProfileDrawer,
  }
})
