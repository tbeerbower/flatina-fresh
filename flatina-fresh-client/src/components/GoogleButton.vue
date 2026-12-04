<script setup>
import { nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { authConfig } from '../api'

/**
 * Google's "Sign in with Google" button (Google Identity Services). Shows nothing when the server has no Google
 * client ID. Emits `credential` with the ID token, which the server checks.
 */
const props = defineProps({ text: { type: String, default: 'signin_with' } })
const emit = defineEmits(['credential', 'error'])
const el = ref(null)
const shown = ref(false)
let gone = false

const SCRIPT = 'https://accounts.google.com/gsi/client'

function loadScript() {
  if (window.google && window.google.accounts && window.google.accounts.id) return Promise.resolve()
  return new Promise((resolve, reject) => {
    let script = document.querySelector(`script[src="${SCRIPT}"]`)
    if (!script) {
      script = document.createElement('script')
      script.src = SCRIPT
      script.async = true
      document.head.appendChild(script)
    }
    script.addEventListener('load', () => resolve())
    script.addEventListener('error', () => reject(new Error("Couldn't load Google sign-in")))
  })
}

onMounted(async () => {
  let clientId
  try {
    clientId = (await authConfig()).googleClientId
  } catch {
    return // The password form shows the server's trouble (and the waking notice); no button for now
  }
  if (!clientId || gone) return
  try {
    await loadScript()
  } catch (e) {
    emit('error', e.message)
    return
  }
  if (gone) return
  window.google.accounts.id.initialize({
    client_id: clientId,
    callback: (response) => emit('credential', response.credential),
  })
  shown.value = true
  await nextTick()
  const width = Math.min(360, Math.max(200, Math.floor(el.value.getBoundingClientRect().width) || 320))
  window.google.accounts.id.renderButton(el.value, {
    theme: 'outline', size: 'large', shape: 'pill', text: props.text, width,
  })
})

onBeforeUnmount(() => { gone = true })
</script>

<template>
  <div v-show="shown" class="google-signin">
    <div class="or"><span>or</span></div>
    <div ref="el" class="google-button" />
  </div>
</template>
