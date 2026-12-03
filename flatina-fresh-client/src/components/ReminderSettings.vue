<script setup>
import { computed, onMounted, ref } from 'vue'
import { api, errorMessage } from '../api'
import Spinner from './Spinner.vue'

/** The signed-in user's grocery order reminder emails: which days, and from what time. */
const DAYS = [
  ['MONDAY', 'Mon'], ['TUESDAY', 'Tue'], ['WEDNESDAY', 'Wed'], ['THURSDAY', 'Thu'],
  ['FRIDAY', 'Fri'], ['SATURDAY', 'Sat'], ['SUNDAY', 'Sun'],
]
const HOURS = Array.from({ length: 24 }, (_, h) => ({
  value: h,
  label: new Date(2000, 0, 1, h).toLocaleTimeString(undefined, { hour: 'numeric' }),
}))
const browserZone = Intl.DateTimeFormat().resolvedOptions().timeZone

const loaded = ref(false)
const days = ref([])
const hour = ref(9)
const zone = ref('')
const emailEnabled = ref(true)
const saving = ref(false)
const testing = ref(false)
const message = ref('')
const error = ref('')

const zoneChanged = computed(() => browserZone && zone.value && zone.value !== browserZone)

function apply(data) {
  days.value = data.days
  hour.value = data.hour
  zone.value = data.timeZone
  emailEnabled.value = data.emailEnabled
}

onMounted(async () => {
  try {
    const { data } = await api.get('/api/reminders')
    apply(data)
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    loaded.value = true
  }
})

async function save() {
  saving.value = true
  error.value = ''
  message.value = ''
  try {
    const { data } = await api.put('/api/reminders', { days: days.value, hour: hour.value, timeZone: browserZone || zone.value })
    apply(data)
    message.value = data.days.length ? 'Saved.' : 'Saved. Reminders are off.'
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    saving.value = false
  }
}

async function test() {
  testing.value = true
  error.value = ''
  message.value = ''
  try {
    await api.post('/api/reminders/test')
    message.value = 'Sent. Check your inbox (and spam folder).'
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    testing.value = false
  }
}
</script>

<template>
  <form class="card" style="max-width: 520px; margin-top: 1rem" @submit.prevent="save">
    <h2 style="margin-top: 0">Order reminders</h2>
    <p class="muted small">
      On the days you pick, you get an email to place the grocery order for the week starting the next Monday
      (on a Monday, for that week). If this week's order isn't marked placed yet, it says so too. Weeks that are
      ordered or skipped don't get reminders, and no email goes out when nothing's left to order.
    </p>
    <p v-if="loaded && !emailEnabled" class="error small">
      Email isn't set up on the server yet, so reminders won't be sent. You can still choose your days.
    </p>
    <fieldset class="day-picks" :disabled="!loaded" aria-label="Reminder days">
      <label v-for="[value, label] in DAYS" :key="value">
        <input v-model="days" type="checkbox" :value="value" />
        <span>{{ label }}</span>
      </label>
    </fieldset>
    <div class="field" style="max-width: 220px">
      <label for="reminder-hour">From</label>
      <select id="reminder-hour" v-model.number="hour" :disabled="!loaded">
        <option v-for="h in HOURS" :key="h.value" :value="h.value">{{ h.label }}</option>
      </select>
    </div>
    <p class="muted small">
      Times are in {{ zoneChanged ? browserZone : zone || browserZone }}.<template v-if="zoneChanged"> (Saving switches from {{ zone }}.)</template>
    </p>
    <p v-if="error" class="error">{{ error }}</p>
    <p v-if="message" class="notice">{{ message }}</p>
    <div class="actions">
      <button class="primary" type="submit" :disabled="saving || !loaded" :aria-busy="saving"><Spinner v-if="saving" />Save reminders</button>
      <button type="button" :disabled="testing || !loaded || !emailEnabled" :aria-busy="testing" @click="test"><Spinner v-if="testing" />Send me a test</button>
    </div>
  </form>
</template>
