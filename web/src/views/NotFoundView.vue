<script setup lang="ts">
import { RouterLink } from 'vue-router'
import { COPY } from '@/utils/copy'
</script>

<template>
  <div class="notfound">
    <h1 class="glean-h1" tabindex="-1">{{ COPY.titles.notFound }}</h1>
    <p class="glean-muted">{{ COPY.common.notFoundHint }}</p>
    <RouterLink to="/workbench" class="notfound-link">{{ COPY.common.backToWorkbench }}</RouterLink>
  </div>
</template>

<style scoped>
.notfound {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  min-height: 100vh;
  padding: 24px;
  text-align: center;
}

.notfound-link {
  color: var(--glean-accent);
}
</style>
