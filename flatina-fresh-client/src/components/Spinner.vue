<script setup>
/** A small spinning ring in the current text color, for buttons and loading messages. */
defineProps({ large: { type: Boolean, default: false } })
</script>

<template>
  <span class="spinner" :class="{ large }" aria-hidden="true"></span>
</template>
