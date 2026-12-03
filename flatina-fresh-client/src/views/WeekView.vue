<script setup>
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { api, errorMessage } from '../api'
import { addDays, formatRange, isIsoDate, isPastWeek, weekLabel, weekStart } from '../dates'
import RecipeCard from '../components/RecipeCard.vue'
import LoadingState from '../components/LoadingState.vue'
import WeekOrder from '../components/WeekOrder.vue'
import { emptyStatus, loadWeekStatus } from '../weekStatus'

/** The recipes planned for one week, as cards. Without a start date it shows the current week. */
const props = defineProps({ start: { type: String, default: null } })
const router = useRouter()
const monday = computed(() => weekStart(isIsoDate(props.start) ? props.start : undefined))
const end = computed(() => addDays(monday.value, 6))
const past = computed(() => isPastWeek(monday.value))
const entries = ref([])
const status = ref(null)
const loading = ref(true)
const error = ref('')

async function load() {
  loading.value = true
  try {
    status.value = null
    const [plan, week] = await Promise.all([
      api.get('/api/plan', { params: { start: monday.value, end: end.value } }),
      loadWeekStatus(monday.value).catch(() => emptyStatus(monday.value)),
    ])
    entries.value = plan.data
    status.value = week
    error.value = ''
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    loading.value = false
  }
}

watch(monday, load, { immediate: true })

function go(delta) {
  router.push(`/weeks/${addDays(monday.value, 7 * delta)}`)
}

async function setServings(entry, servings) {
  try {
    await api.put(`/api/plan/${entry.id}`, { date: entry.date, servings })
    entry.servings = servings
  } catch (e) {
    error.value = errorMessage(e)
  }
}

async function remove(entry) {
  try {
    await api.delete(`/api/plan/${entry.id}`)
    entries.value = entries.value.filter((e) => e.id !== entry.id)
  } catch (e) {
    error.value = errorMessage(e)
  }
}
</script>

<template>
  <div class="page-head">
    <div>
      <router-link :to="{ path: '/weeks', query: { week: monday } }" class="small">← All weeks</router-link>
      <h1>{{ weekLabel(monday) }}</h1>
      <p class="muted">
        {{ formatRange(monday, end) }}<template v-if="!loading"> · {{ entries.length }} meal{{ entries.length === 1 ? '' : 's' }}</template>
      </p>
    </div>
    <div class="actions">
      <button aria-label="Previous week" @click="go(-1)">←</button>
      <button aria-label="Next week" @click="go(1)">→</button>
      <router-link :to="{ path: '/shopping', query: { week: monday } }" class="button">Shopping list</router-link>
      <router-link v-if="!past" :to="`/weeks/${monday}/add`" class="button primary">+ Add meals</router-link>
    </div>
  </div>
  <p v-if="error" class="error">{{ error }}</p>
  <p v-if="past" class="muted small">This week is over, so its meals can't be changed.</p>
  <WeekOrder v-if="status && status.start === monday" :start="monday" :status="status" :past="past" @update="status = $event" />
  <p v-if="status && status.autoPicked && entries.length && !past" class="notice small">
    No meals were picked for this week by the start of the week before, so Flatina Fresh picked these for you. Swap or
    remove any of them; they won't be picked again.
  </p>

  <LoadingState v-if="loading && !entries.length" text="Loading this week's meals…" />
  <div v-else-if="!loading && !entries.length" class="empty-week card">
    <p>{{ past ? 'No meals were planned this week.' : 'No meals picked for this week yet.' }}</p>
    <router-link v-if="!past" :to="`/weeks/${monday}/add`" class="button primary">Choose recipes</router-link>
  </div>
  <div class="recipe-grid">
    <RecipeCard v-for="e in entries" :key="e.id" :recipe="e" :to="`/recipes/${e.recipeId}`">
      <span v-if="past" class="muted small">{{ e.servings }} servings</span>
      <template v-else>
        <select :value="e.servings" class="auto small-select" aria-label="Servings" @change="setServings(e, Number($event.target.value))">
          <option :value="2">2 servings</option>
          <option :value="4">4 servings</option>
        </select>
        <button class="small danger" title="Remove from this week" @click="remove(e)">Remove</button>
      </template>
    </RecipeCard>
  </div>
</template>
