<script setup>
import { loading } from '../loading'

/** Says the server is starting up when a call has been waiting a while. */
defineProps({ inline: { type: Boolean, default: false } })
</script>

<template>
  <Transition name="fade">
    <div v-if="loading.slow" class="waking" :class="{ inline }" role="status" aria-live="polite">
      <span class="waking-icon" aria-hidden="true">🥞</span>
      <span><strong>Waking up the server…</strong> After a quiet spell it can take up to a minute to get going.</span>
    </div>
  </Transition>
</template>
