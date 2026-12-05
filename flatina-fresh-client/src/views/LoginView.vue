<script setup>
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { authConfig, login, loginWithGoogle, errorMessage, signup } from '../api'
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
// Open sign-up (an app admin setting): anyone may make an account here. Otherwise accounts come from invites.
const openSignup = ref(false)
const creating = ref(false)
const name = ref('')

onMounted(async () => {
  try {
    openSignup.value = (await authConfig()).openSignup
  } catch {
    // the sign-in form works without it
  }
})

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
    if (creating.value) {
      await signup({ email: email.value.trim(), username: name.value.trim(), password: password.value })
    } else {
      await login(email.value, password.value)
    }
    router.replace(route.query.next || '/plan')
  } catch (e) {
    error.value = errorMessage(e, creating.value ? 'Could not create your account' : 'Could not sign in')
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
      <div v-if="creating" class="field">
        <label for="n">Your name</label>
        <input id="n" v-model="name" autocomplete="name" required maxlength="100" />
      </div>
      <div class="field">
        <label for="u">Email</label>
        <!-- type=text, not email: accounts made before emails sign in with their username until they add one -->
        <input id="u" v-model="email" type="text" inputmode="email" autocomplete="username" autocapitalize="none" spellcheck="false" required />
      </div>
      <div class="field">
        <label for="p">{{ creating ? 'Password (8+ characters)' : 'Password' }}</label>
        <input
          id="p" v-model="password" type="password" :minlength="creating ? 8 : null"
          :autocomplete="creating ? 'new-password' : 'current-password'" required
        />
      </div>
      <p v-if="error" class="error">{{ error }}</p>
      <button class="primary" type="submit" :disabled="busy" :aria-busy="busy" style="width: 100%">
        <template v-if="creating"><Spinner v-if="busy" />{{ busy ? 'Creating your account…' : 'Create account' }}</template>
        <template v-else><Spinner v-if="busy" />{{ busy ? 'Signing in…' : 'Sign in' }}</template>
      </button>
      <WakingNotice inline />
    </form>
    <GoogleButton @credential="google" @error="(m) => (error = m)" />
    <p v-if="openSignup" class="muted small" style="text-align: center">
      <template v-if="creating">Already have an account? <button class="link" @click="creating = false; error = ''">Sign in</button></template>
      <template v-else>New here? <button class="link" @click="creating = true; error = ''">Create an account</button></template>
    </p>
    <p v-else class="muted small" style="text-align: center">New here? Flatina Fresh is invite-only for now: ask someone who uses it to invite you.</p>
  </div>
</template>
