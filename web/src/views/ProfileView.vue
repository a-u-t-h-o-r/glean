<script setup lang="ts">
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { COPY } from '@/utils/copy'

const auth = useAuthStore()
const router = useRouter()

async function logout(): Promise<void> {
  await auth.logout()
  ElMessage.success(COPY.auth.logoutDone)
  await router.replace('/login')
}
</script>

<template>
  <section class="glean-page">
    <h1 class="glean-h1" tabindex="-1">{{ COPY.titles.me }}</h1>
    <div class="glean-card profile-card">
      <dl class="profile-list">
        <div class="profile-row">
          <dt>{{ COPY.auth.displayName }}</dt>
          <dd>{{ auth.me?.displayName ?? '—' }}</dd>
        </div>
        <div class="profile-row">
          <dt>{{ COPY.auth.username }}</dt>
          <dd>{{ auth.me?.username ?? '—' }}</dd>
        </div>
      </dl>
      <ElButton :loading="auth.loadingMe" @click="logout">{{ COPY.auth.logout }}</ElButton>
    </div>
  </section>
</template>

<style scoped>
.profile-card {
  display: flex;
  flex-direction: column;
  gap: 20px;
  padding: 24px;
}

.profile-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
  margin: 0;
}

.profile-row {
  display: grid;
  grid-template-columns: 88px minmax(0, 1fr);
  gap: 12px;
  font-size: 14px;
}

.profile-row dt {
  color: var(--glean-text-muted);
}

.profile-row dd {
  margin: 0;
}
</style>
