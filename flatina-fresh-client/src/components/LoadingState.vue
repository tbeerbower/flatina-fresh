<script setup>
import Spinner from './Spinner.vue'

/** Stands in for a page's content while it loads. */
defineProps({ text: { type: String, default: 'Loading…' } })
</script>

<template>
  <div class="loading-state" role="status" aria-live="polite">
    <Spinner large />
    <span>{{ text }}</span>
  </div>
</template>
