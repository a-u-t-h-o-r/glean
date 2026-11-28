<script setup lang="ts">
import { COPY } from '@/utils/copy'

withDefaults(defineProps<{ title: string; note?: string }>(), { note: COPY.common.notReady })
</script>

<template>
  <section class="glean-page">
    <h1 class="glean-h1" tabindex="-1">{{ title }}</h1>
    <div class="glean-card placeholder">
      <p class="glean-muted">{{ note }}</p>
    </div>
  </section>
</template>

<style scoped>
.placeholder {
  padding: 32px;
  text-align: center;
}

.placeholder p {
  margin: 0;
}
</style>
