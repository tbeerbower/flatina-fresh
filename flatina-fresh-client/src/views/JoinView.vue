<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { acceptInvite, acceptInviteWithGoogle, api, auth, errorMessage, logout } from '../api'
import { joinWarning } from '../family'
import pancakePals from '../assets/pancake-pals.webp'
import GoogleButton from '../components/GoogleButton.vue'
import LoadingState from '../components/LoadingState.vue'
import Spinner from '../components/Spinner.vue'

/**
 * Where an invite link lands. Someone new makes an account (in the inviting family, or with no family); someone signed
 * in accepts a family invite into their account.
 */
const props = defineProps({ token: { type: String, required: true } })
const router = useRouter()
const invite = ref(null)
const current = ref(null)
const loadError = ref('')
const form = ref({ username: '', email: '', password: '' })
const error = ref('')
const busy = ref(false)
const signedIn = ref(!!auth.token)

const forFamily = computed(() => invite.value && invite.value.kind === 'FAMILY')
const title = computed(() => (forFamily.value ? `Join ${invite.value.familyName}` : 'Join Flatina Fresh'))
const loginLink = computed(() => ({ path: '/login', query: { next: `/join/${props.token}` } }))

onMounted(async () => {
  try {
    const { data } = await api.get(`/api/invites/${encodeURIComponent(props.token)}`)
    invite.value = data
    form.value.email = data.email || ''
    if (signedIn.value) current.value = (await api.get('/api/family')).data
  } catch (e) {
    loadError.value = errorMessage(e, 'This invite link does not work.')
  }
})

function signOut() {
  logout()
  signedIn.value = false
}

/** Joins with Google: its email signs you in, no password. The name field, if filled, is used; else Google's name. */
async function google(credential) {
  error.value = ''
  busy.value = true
  try {
    await acceptInviteWithGoogle(props.token, credential, form.value.username.trim() || null)
    router.replace('/plan')
  } catch (e) {
    error.value = errorMessage(e, 'Could not create your account')
  } finally {
    busy.value = false
  }
}

async function submit() {
  error.value = ''
  busy.value = true
  try {
    await acceptInvite(props.token, { ...form.value, email: form.value.email.trim(), username: form.value.username.trim() })
    router.replace('/plan')
  } catch (e) {
    error.value = errorMessage(e, 'Could not create your account')
  } finally {
    busy.value = false
  }
}

async function joinFamily() {
  error.value = ''
  busy.value = true
  try {
    await api.post(`/api/invites/${encodeURIComponent(props.token)}/join`)
    router.replace('/plan')
  } catch (e) {
    error.value = errorMessage(e, 'Could not join')
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div class="login card">
    <div style="text-align: center">
      <img :src="pancakePals" alt="Flatina Fresh" class="login-art" width="240" height="358" />
    </div>
    <p v-if="loadError" class="error">{{ loadError }}</p>
    <LoadingState v-else-if="!invite" text="Opening your invite…" />
    <template v-else-if="invite">
      <h2 style="margin-top: 0">{{ title }}</h2>
      <p class="muted">
        <template v-if="invite.invitedBy">{{ invite.invitedBy }} invited you</template><template v-else>You're invited</template>
        <template v-if="forFamily"> to plan meals together.</template>
        <template v-else> to plan your meals and shopping on Flatina Fresh.</template>
      </p>

      <!-- Signed in: accept into this account -->
      <template v-if="signedIn">
        <template v-if="forFamily">
          <p v-if="current && current.id && invite.familyName === current.name" class="notice small">You're already in {{ current.name }}.</p>
          <p v-else-if="current" class="notice small">{{ joinWarning(current, invite.familyName) }}</p>
          <p v-if="error" class="error">{{ error }}</p>
          <button class="primary" :disabled="busy" :aria-busy="busy" style="width: 100%" @click="joinFamily">
            <Spinner v-if="busy" />{{ busy ? 'Joining…' : `Join ${invite.familyName}` }}
          </button>
        </template>
        <p v-else class="notice small">
          This invite is for making an account, and you already have one. <router-link to="/plan">Go to your plan</router-link>
        </p>
        <p class="muted small">
          Signed in as {{ auth.user && (auth.user.displayName || auth.user.username) }}.
          Not you? <button class="link" @click="signOut">Sign out</button>
        </p>
      </template>

      <!-- The invited email has an account: sign in to accept -->
      <template v-else-if="invite.accountExists">
        <p class="notice small">
          There's already an account for {{ invite.email }}.
          <template v-if="forFamily">Sign in, and you'll come back here to join.</template>
          <template v-else>Just sign in.</template>
        </p>
        <router-link :to="loginLink" class="button primary" style="width: 100%; text-align: center">Sign in</router-link>
      </template>

      <!-- Someone new: make an account -->
      <template v-else>
        <form @submit.prevent="submit">
          <div class="field">
            <label for="n">Your name</label>
            <input id="n" v-model="form.username" autocomplete="name" required maxlength="100" />
          </div>
          <div class="field">
            <label for="e">Email (you'll sign in with it)</label>
            <input id="e" v-model="form.email" type="email" autocomplete="email" autocapitalize="none" required />
          </div>
          <div class="field">
            <label for="p">Password (8+ characters)</label>
            <input id="p" v-model="form.password" type="password" minlength="8" autocomplete="new-password" required />
          </div>
          <p v-if="error" class="error">{{ error }}</p>
          <button class="primary" type="submit" :disabled="busy" :aria-busy="busy" style="width: 100%">
            <Spinner v-if="busy" />{{ busy ? 'Creating your account…' : forFamily ? 'Create account and join' : 'Create account' }}
          </button>
        </form>
        <GoogleButton text="signup_with" @credential="google" @error="(m) => (error = m)" />
        <p class="muted small">Already use Flatina Fresh? <router-link :to="loginLink">Sign in</router-link><template v-if="forFamily"> to join with your account</template>.</p>
      </template>
    </template>
  </div>
</template>
