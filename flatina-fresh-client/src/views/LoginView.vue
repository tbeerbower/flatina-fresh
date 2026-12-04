<script setup>
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { login, loginWithGoogle, errorMessage } from '../api'
import pancakePals from '../assets/pancake-pals.webp'
import GoogleButton from '../components/GoogleButton.vue'
import Spinner from '../components/Spinner.vue'
import WakingNotice from '../components/WakingNotice.vue'

const router = useRouter()
const route = useRoute()
const email = ref('')
const password = ref('')
const error = ref('')
const busy = ref(false)

async function google(credential) {
  error.value = ''
  busy.value = true
  try {
    await loginWithGoogle(credential)
    router.replace(route.query.next || '/plan')
  } catch (e) {
    error.value = errorMessage(e, 'Could not sign in with Google')
  } finally {
    busy.value = false
  }
}

async function submit() {
  error.value = ''
  busy.value = true
  try {
    await login(email.value, password.value)
    router.replace(route.query.next || '/plan')
  } catch (e) {
    error.value = errorMessage(e, 'Could not sign in')
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div class="login card">
    <div style="text-align: center">
      <img :src="pancakePals" alt="Flatina Fresh: Your pancakes will be ready shortly, folks!" class="login-art" width="240" height="358" />
      <p class="muted">Home-cooked HelloFresh, planned for the week.</p>
    </div>
    <form @submit.prevent="submit">
      <div class="field">
        <label for="u">Email</label>
        <!-- type=text, not email: accounts made before emails sign in with their username until they add one -->
        <input id="u" v-model="email" type="text" inputmode="email" autocomplete="username" autocapitalize="none" spellcheck="false" required />
      </div>
      <div class="field">
        <label for="p">Password</label>
        <input id="p" v-model="password" type="password" autocomplete="current-password" required />
      </div>
      <p v-if="error" class="error">{{ error }}</p>
      <button class="primary" type="submit" :disabled="busy" :aria-busy="busy" style="width: 100%">
        <Spinner v-if="busy" />{{ busy ? 'Signing in…' : 'Sign in' }}
      </button>
      <WakingNotice inline />
    </form>
    <GoogleButton @credential="google" @error="(m) => (error = m)" />
  </div>
</template>
