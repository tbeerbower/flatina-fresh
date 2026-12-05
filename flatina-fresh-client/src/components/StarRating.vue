<script setup>
import { computed, ref } from 'vue'

/**
 * Five stars. Read-only by default, showing a value such as 4.3 (partly filled stars); with `editable` the stars are
 * buttons that set v-model to 1-5.
 */
const props = defineProps({
  modelValue: { type: Number, default: null },
  editable: { type: Boolean, default: false },
  size: { type: String, default: '1rem' },
})
const emit = defineEmits(['update:modelValue'])
const hover = ref(0)

const shown = computed(() => hover.value || props.modelValue || 0)
// How much of each star is filled, 0-100
const fills = computed(() => [1, 2, 3, 4, 5].map((n) => Math.round(Math.max(0, Math.min(1, shown.value - n + 1)) * 100)))
const label = computed(() => (props.modelValue ? `${Number(props.modelValue).toFixed(1).replace(/\.0$/, '')} out of 5 stars` : 'Not rated'))
</script>

<template>
  <span v-if="editable" class="stars editable" role="radiogroup" aria-label="Your rating" :style="{ fontSize: size }" @mouseleave="hover = 0">
    <button
      v-for="n in 5" :key="n" type="button" class="star" role="radio" :aria-checked="modelValue === n"
      :aria-label="`${n} star${n > 1 ? 's' : ''}`" @mouseenter="hover = n" @focus="hover = n" @blur="hover = 0"
      @click="emit('update:modelValue', n)"
    >
      <span class="star-bg">★</span><span class="star-fg" :style="{ width: fills[n - 1] + '%' }">★</span>
    </button>
  </span>
  <span v-else class="stars" role="img" :aria-label="label" :style="{ fontSize: size }">
    <span v-for="n in 5" :key="n" class="star">
      <span class="star-bg">★</span><span class="star-fg" :style="{ width: fills[n - 1] + '%' }">★</span>
    </span>
  </span>
</template>
