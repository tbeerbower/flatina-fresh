<script setup>
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { api, auth, errorMessage, setUser, updateProfile } from '../api'
import Spinner from '../components/Spinner.vue'
import ReminderSettings from '../components/ReminderSettings.vue'

const route = useRoute()
const router = useRouter()

/** Accounts made before emails land here until they add one. */
const needsEmail = computed(() => !auth.user.email)

const name = ref(auth.user.displayName || auth.user.username)
const email = ref(auth.user.email || '')
const profileMessage = ref('')
const profileError = ref('')
const savingProfile = ref(false)

async function saveProfile() {
  profileError.value = ''
  profileMessage.value = ''
  savingProfile.value = true
  const wasMissing = needsEmail.value
  try {
    await updateProfile({ name: name.value.trim(), email: email.value.trim() })
    if (wasMissing) {
      router.replace(route.query.next || '/plan')
      return
    }
    profileMessage.value = 'Saved.'
  } catch (e) {
    profileError.value = errorMessage(e)
  } finally {
    savingProfile.value = false
  }
}

/** Accounts made with Google have no password until they set one; then they can sign in either way. */
const hasPassword = computed(() => auth.user.hasPassword !== false)
const currentPassword = ref('')
const newPassword = ref('')
const message = ref('')
const error = ref('')
const changingPassword = ref(false)

async function change() {
  error.value = ''
  message.value = ''
  changingPassword.value = true
  try {
    const setting = !hasPassword.value
    await api.put('/api/auth/password', setting
      ? { newPassword: newPassword.value }
      : { currentPassword: currentPassword.value, newPassword: newPassword.value })
    message.value = setting ? `Password set. You can now sign in with ${auth.user.email} and it, or with Google.` : 'Password changed.'
    if (setting) setUser({ ...auth.user, hasPassword: true })
    currentPassword.value = ''
    newPassword.value = ''
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    changingPassword.value = false
  }
}
</script>

<template>
  <h1>{{ auth.user.displayName || auth.user.username }}</h1>
  <p class="muted">
    <template v-if="auth.user.email">Signed in as {{ auth.user.email }}</template>
    <template v-else>Signed in</template>{{ auth.user.admin ? ' (admin)' : '' }}
    <template v-if="auth.user.googleLinked"> · Google sign-in on</template>
  </p>

  <form class="card" style="max-width: 420px" @submit.prevent="saveProfile">
    <h2 style="margin-top: 0">{{ needsEmail ? 'Add your email' : 'Your name and email' }}</h2>
    <p v-if="needsEmail" class="notice small">
      Flatina Fresh now signs you in with your email instead of a username. Add yours to keep going; next time, sign in
      with it and your same password.
    </p>
    <div class="field">
      <label for="acct-name">Name (what the app calls you)</label>
      <input id="acct-name" v-model="name" required maxlength="100" autocomplete="name" />
    </div>
    <div class="field">
      <label for="acct-email">Email (you sign in with it)</label>
      <input id="acct-email" v-model="email" type="email" required autocomplete="email" autocapitalize="none" />
    </div>
    <p v-if="profileError" class="error">{{ profileError }}</p>
    <p v-if="profileMessage" class="notice">{{ profileMessage }}</p>
    <button class="primary" type="submit" :disabled="savingProfile" :aria-busy="savingProfile"><Spinner v-if="savingProfile" />{{ needsEmail ? 'Save and continue' : 'Save' }}</button>
  </form>

  <ReminderSettings v-if="!needsEmail" />

  <form v-if="!needsEmail" class="card" style="max-width: 420px; margin-top: 1rem" @submit.prevent="change">
    <h2 style="margin-top: 0">{{ hasPassword ? 'Change password' : 'Set a password' }}</h2>
    <p v-if="!hasPassword" class="muted small">You sign in with Google. Set a password to also sign in with your email and a password.</p>
    <div v-if="hasPassword" class="field"><label>Current password</label><input v-model="currentPassword" type="password" required autocomplete="current-password" /></div>
    <div class="field"><label>{{ hasPassword ? 'New password' : 'Password' }} (8+ characters)</label><input v-model="newPassword" type="password" minlength="8" required autocomplete="new-password" /></div>
    <p v-if="error" class="error">{{ error }}</p>
    <p v-if="message" class="notice">{{ message }}</p>
    <button class="primary" type="submit" :disabled="changingPassword" :aria-busy="changingPassword"><Spinner v-if="changingPassword" />{{ hasPassword ? 'Change password' : 'Set password' }}</button>
  </form>
</template>
