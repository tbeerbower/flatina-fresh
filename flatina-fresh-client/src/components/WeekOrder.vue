<script setup>
import { computed, reactive, ref } from 'vue'
import { api, errorMessage } from '../api'
import { orderFacts, placedText } from '../weekStatus'
import Spinner from './Spinner.vue'

/**
 * A week's grocery order: mark it placed (with optional details), undo that, or skip the week. Past weeks can still
 * record an order but can't be skipped. Emits 'update' with the new status.
 */
const props = defineProps({
  start: { type: String, required: true },
  status: { type: Object, required: true },
  past: { type: Boolean, default: false },
})
const emit = defineEmits(['update'])

const editing = ref(false)
const busy = ref('')
const error = ref('')
const form = reactive({ store: '', orderNumber: '', total: '', expected: '', notes: '' })

const order = computed(() => props.status.order)
const facts = computed(() => orderFacts(order.value))
const state = computed(() => (props.status.skipped ? 'skipped' : order.value ? 'placed' : 'open'))

function openForm() {
  const o = order.value || {}
  form.store = o.store || ''
  form.orderNumber = o.orderNumber || ''
  form.total = o.total ?? ''
  form.expected = o.expected || ''
  form.notes = o.notes || ''
  error.value = ''
  editing.value = true
}

async function call(kind, request) {
  busy.value = kind
  error.value = ''
  try {
    const { data } = await request()
    emit('update', data)
    return true
  } catch (e) {
    error.value = errorMessage(e)
    return false
  } finally {
    busy.value = ''
  }
}

async function save() {
  const body = {
    store: form.store,
    orderNumber: form.orderNumber,
    total: form.total === '' ? null : Number(form.total),
    expected: form.expected || null,
    notes: form.notes,
  }
  if (await call('save', () => api.put(`/api/weeks/${props.start}/order`, body))) editing.value = false
}

const unplace = () => call('unplace', () => api.delete(`/api/weeks/${props.start}/order`))
const setSkipped = (skipped) => call('skip', () => api.put(`/api/weeks/${props.start}/skip`, { skipped }))
</script>

<template>
  <section class="card week-order" :class="state">
    <div class="week-order-head">
      <div class="week-order-title">
        <strong>Grocery order</strong>
        <span v-if="state === 'skipped'" class="status-pill skipped">Skipped</span>
        <span v-else-if="state === 'placed'" class="status-pill placed">✓ Placed</span>
        <span v-else class="status-pill open">Not placed yet</span>
      </div>
      <div v-if="!editing" class="actions">
        <template v-if="state === 'skipped'">
          <button :disabled="!!busy" @click="setSkipped(false)"><Spinner v-if="busy === 'skip'" />Don't skip</button>
        </template>
        <template v-else-if="state === 'placed'">
          <button @click="openForm">Edit details</button>
          <button class="danger" :disabled="!!busy" @click="unplace"><Spinner v-if="busy === 'unplace'" />Not placed</button>
        </template>
        <template v-else>
          <button class="primary" @click="openForm">Mark order placed</button>
          <button v-if="!past" :disabled="!!busy" title="Going away or taking a break" @click="setSkipped(true)"><Spinner v-if="busy === 'skip'" />Skip this week</button>
        </template>
      </div>
    </div>

    <p v-if="state === 'skipped'" class="muted small week-order-text">
      No meals get picked automatically and no order reminders go out for this week.
      <template v-if="order"> Order: {{ placedText(order) }}.</template>
    </p>
    <div v-else-if="state === 'placed' && !editing" class="week-order-text">
      <div class="small">{{ placedText(order) }}<template v-for="f in facts" :key="f"> · {{ f }}</template></div>
      <div v-if="order.notes" class="small muted order-notes">{{ order.notes }}</div>
    </div>
    <p v-else-if="!editing" class="muted small week-order-text">
      Once you've sent the order, mark it placed to stop this week's reminders.
    </p>

    <form v-if="editing" class="order-form" @submit.prevent="save">
      <p class="muted small" style="margin-top: 0">All optional.</p>
      <div class="row">
        <div class="field"><label for="order-store">From</label><input id="order-store" v-model="form.store" maxlength="200" placeholder="Giant, Whole Foods…" /></div>
        <div class="field"><label for="order-number">Order number</label><input id="order-number" v-model="form.orderNumber" maxlength="200" /></div>
      </div>
      <div class="row">
        <div class="field"><label for="order-total">Total ($)</label><input id="order-total" v-model="form.total" type="number" min="0" step="0.01" inputmode="decimal" /></div>
        <div class="field"><label for="order-expected">Expected</label><input id="order-expected" v-model="form.expected" type="date" /></div>
      </div>
      <div class="field"><label for="order-notes">Notes</label><textarea id="order-notes" v-model="form.notes" rows="2" maxlength="1000" placeholder="Delivery window, substitutions…"></textarea></div>
      <div class="actions">
        <button class="primary" type="submit" :disabled="!!busy"><Spinner v-if="busy === 'save'" />{{ order ? 'Save' : 'Mark placed' }}</button>
        <button type="button" @click="editing = false">Cancel</button>
      </div>
    </form>
    <p v-if="error" class="error">{{ error }}</p>
  </section>
</template>
