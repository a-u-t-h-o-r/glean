<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { useAdminStore } from '@/stores/admin'
import { ApiError } from '@/api/request'
import { COPY } from '@/utils/copy'

const auth = useAuthStore()
const admin = useAdminStore()
const route = useRoute()
const router = useRouter()

const mode = ref<'login' | 'register'>('login')
const submitting = ref(false)
const formRef = ref<FormInstance>()

const form = reactive({ username: '', password: '', displayName: '' })

const rules = computed<FormRules>(() => ({
  username: [
    { required: true, message: COPY.auth.usernameHint, trigger: 'blur' },
    { min: 3, max: 50, message: COPY.auth.usernameHint, trigger: 'blur' },
  ],
  password: [
    { required: true, message: COPY.auth.passwordHint, trigger: 'blur' },
    { min: 8, message: COPY.auth.passwordHint, trigger: 'blur' },
  ],
  displayName:
    mode.value === 'register'
      ? [{ required: true, max: 50, message: COPY.auth.displayName, trigger: 'blur' }]
      : [],
}))

const submitLabel = computed(() =>
  mode.value === 'login' ? COPY.auth.submitLogin : COPY.auth.submitRegister,
)

async function submit(): Promise<void> {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  submitting.value = true
  try {
    if (mode.value === 'login') {
      await auth.login({ username: form.username, password: form.password })
    } else {
      await auth.register({
        username: form.username,
        password: form.password,
        displayName: form.displayName,
      })
    }
    // 双入口分流（B76）：管理员直接进管理台；显式 redirect 优先
    const explicit = typeof route.query.redirect === 'string' ? route.query.redirect : null
    const capability = await admin.ensure()
    const redirect = explicit ?? (capability === 'admin' ? '/admin/dashboard' : '/workbench')
    await router.replace(redirect)
  } catch (error) {
    const message = error instanceof ApiError ? error.message : COPY.common.retry
    ElMessage.error(message)
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div class="login-page">
    <section class="login-card">
      <h1 class="glean-h1" tabindex="-1">{{ COPY.appName }}</h1>
      <p class="login-tagline">{{ COPY.auth.portalTagline }}</p>

      <div class="login-tabs" role="tablist">
        <button
          type="button"
          role="tab"
          :aria-selected="mode === 'login'"
          class="login-tab"
          :class="{ 'is-active': mode === 'login' }"
          @click="mode = 'login'"
        >
          {{ COPY.auth.loginTab }}
        </button>
        <button
          type="button"
          role="tab"
          :aria-selected="mode === 'register'"
          class="login-tab"
          :class="{ 'is-active': mode === 'register' }"
          @click="mode = 'register'"
        >
          {{ COPY.auth.registerTab }}
        </button>
      </div>

      <ElForm ref="formRef" :model="form" :rules="rules" label-position="top" @submit.prevent="submit">
        <ElFormItem :label="COPY.auth.username" prop="username">
          <ElInput v-model="form.username" autocomplete="username" />
        </ElFormItem>
        <ElFormItem :label="COPY.auth.password" prop="password">
          <ElInput v-model="form.password" type="password" show-password autocomplete="current-password" />
        </ElFormItem>
        <ElFormItem v-if="mode === 'register'" :label="COPY.auth.displayName" prop="displayName">
          <ElInput v-model="form.displayName" />
        </ElFormItem>
        <ElButton type="primary" native-type="submit" :loading="submitting" class="login-submit">
          {{ submitLabel }}
        </ElButton>
      </ElForm>
    </section>
  </div>
</template>

<style scoped>
.login-page {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 100vh;
  padding: 24px;
  background: var(--glean-surface-sunken);
}

.login-card {
  width: 360px;
  max-width: 100%;
  padding: 32px;
  border: 1px solid var(--glean-border);
  border-radius: var(--glean-radius);
  background: var(--glean-surface);
  box-shadow: 0 8px 24px rgb(15 23 42 / 6%);
}

.login-tagline {
  margin: 4px 0 24px;
  color: var(--glean-text-muted);
  font-size: 13px;
}

.login-tabs {
  display: flex;
  gap: 4px;
  margin-bottom: 16px;
  padding: 3px;
  border-radius: var(--glean-radius-sm);
  background: var(--glean-surface-sunken);
}

.login-tab {
  flex: 1;
  padding: 7px 0;
  border: 0;
  border-radius: 6px;
  background: transparent;
  color: var(--glean-text-secondary);
  font-size: 14px;
  cursor: pointer;
}

.login-tab.is-active {
  background: var(--glean-surface);
  color: var(--glean-text);
  font-weight: 600;
  box-shadow: 0 1px 2px rgb(15 23 42 / 8%);
}

.login-submit {
  width: 100%;
  margin-top: 8px;
}
</style>
