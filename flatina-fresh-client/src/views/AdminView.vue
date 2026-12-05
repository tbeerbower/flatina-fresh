<script setup>
import { onMounted, ref } from 'vue'
import { api, auth, errorMessage } from '../api'
import AuthImage from '../components/AuthImage.vue'
import LoadingState from '../components/LoadingState.vue'
import Spinner from '../components/Spinner.vue'

const users = ref([])
const loadingUsers = ref(true)
const addingUser = ref(false)
const error = ref('')
const message = ref('')
const form = ref({ username: '', email: '', password: '', admin: false })

const importJson = ref(null)
const importImages = ref([])
const importing = ref(false)
const importResult = ref(null)

// Recipes waiting to go global, and the open sign-up setting
const requests = ref([])
const settings = ref(null)
const savingSettings = ref(false)

async function load() {
  try {
    const [u, r, s] = await Promise.all([
      api.get('/api/admin/users'), api.get('/api/admin/recipes/requests'), api.get('/api/admin/settings'),
    ])
    users.value = u.data
    requests.value = r.data
    settings.value = s.data
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    loadingUsers.value = false
  }
}

async function addUser() {
  error.value = ''
  message.value = ''
  addingUser.value = true
  try {
    const password = form.value.password || null
    await api.post('/api/admin/users', { ...form.value, password, email: form.value.email.trim(), username: form.value.username.trim() })
    message.value = password
      ? `Added ${form.value.username}. They sign in with ${form.value.email.trim()}; share the password with them, and they can change it under their name at the top right.`
      : `Added ${form.value.username}. They sign in with Google as ${form.value.email.trim()}, and can set a password under their name at the top right.`
    form.value = { username: '', email: '', password: '', admin: false }
    load()
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    addingUser.value = false
  }
}

async function resetPassword(user) {
  const password = window.prompt(`New password for ${user.displayName} (at least 8 characters):`)
  if (!password) return
  try {
    await api.put(`/api/admin/users/${user.id}`, { password })
    message.value = `Password for ${user.displayName} was changed.`
  } catch (e) {
    error.value = errorMessage(e)
  }
}

async function toggleAdmin(user) {
  try {
    await api.put(`/api/admin/users/${user.id}`, { admin: !user.admin })
    load()
  } catch (e) {
    error.value = errorMessage(e)
  }
}

async function remove(user) {
  if (!window.confirm(`Remove ${user.displayName}'s account? Their private recipes and own meal plan are deleted. Family and shared recipes they added stay.`)) return
  try {
    await api.delete(`/api/admin/users/${user.id}`)
    load()
  } catch (e) {
    error.value = errorMessage(e)
  }
}

async function setOpenSignup(open) {
  savingSettings.value = true
  try {
    settings.value = (await api.put('/api/admin/settings', { ...settings.value, openSignup: open })).data
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    savingSettings.value = false
  }
}

async function decide(request, approve) {
  error.value = ''
  message.value = ''
  try {
    await api.post(`/api/admin/recipes/requests/${request.id}/${approve ? 'approve' : 'decline'}`)
    message.value = approve ? `"${request.title}" is now a recipe everyone sees.` : `"${request.title}" stays as it was.`
    requests.value = requests.value.filter((r) => r.id !== request.id)
  } catch (e) {
    error.value = errorMessage(e)
  }
}

async function takeOutOfFamily(user) {
  if (!window.confirm(`Take ${user.displayName} out of ${user.familyName}? They go back to a plan of their own.`)) return
  try {
    await api.post(`/api/admin/users/${user.id}/leave-family`)
    load()
  } catch (e) {
    error.value = errorMessage(e)
  }
}

function when(timestamp) {
  return new Date(timestamp).toLocaleDateString(undefined, { month: 'short', day: 'numeric' })
}

async function runImport() {
  error.value = ''
  importResult.value = null
  if (!importJson.value) {
    error.value = 'Choose the recipes.json file.'
    return
  }
  const data = new FormData()
  data.append('recipes', importJson.value)
  for (const f of importImages.value) data.append('images', f)
  importing.value = true
  try {
    const res = await api.post('/api/admin/recipes/import', data, { timeout: 300000 })
    importResult.value = res.data
  } catch (e) {
    error.value = errorMessage(e, 'Import failed')
  } finally {
    importing.value = false
  }
}

onMounted(load)
</script>

<template>
  <h1>Admin</h1>
  <p v-if="error" class="error">{{ error }}</p>
  <p v-if="message" class="notice">{{ message }}</p>

  <h2>Recipes waiting to be shared with everyone</h2>
  <div class="card">
    <p v-if="!requests.length" class="muted small" style="margin: 0">None right now. When someone asks to share one of their recipes with everyone, it shows up here.</p>
    <div v-else class="family-list">
      <div v-for="r in requests" :key="r.id" class="family-row">
        <div style="display: flex; gap: 0.75rem; align-items: center">
          <AuthImage v-if="r.coverImageId" :recipe-id="r.id" :image-id="r.coverImageId" alt="" style="width: 64px; height: 44px; object-fit: cover; border-radius: 6px" />
          <div>
            <router-link :to="`/recipes/${r.id}`"><strong>{{ r.title }}</strong></router-link>
            <div class="muted small">
              Asked by {{ r.requestedBy || 'a former member' }} on {{ when(r.requestedAt) }}<template v-if="r.ownerName && r.ownerName !== r.requestedBy"> · added by {{ r.ownerName }}</template>
              · now {{ r.visibility === 'FAMILY' ? 'a family recipe' : 'private' }}
            </div>
          </div>
        </div>
        <div class="actions">
          <button class="small primary" @click="decide(r, true)">Share with everyone</button>
          <button class="small" @click="decide(r, false)">Decline</button>
        </div>
      </div>
    </div>
  </div>

  <h2>Sign-up</h2>
  <div class="card">
    <label class="inline-check">
      <input type="checkbox" :checked="settings && settings.openSignup" :disabled="!settings || savingSettings" @change="setOpenSignup($event.target.checked)" />
      Anyone can create an account from the sign-in page
    </label>
    <p class="muted small" style="margin-bottom: 0">
      Off: Flatina Fresh is invite-only, and people join with an invite from someone who uses it (or you add them below).
      On: the sign-in page also offers "Create an account", and Google sign-in makes an account for a new email.
      New accounts start with a plan of their own, in no family.
    </p>
  </div>

  <h2>Users</h2>
  <LoadingState v-if="loadingUsers && !users.length" text="Loading users…" />
  <table v-else class="card stack-table">
    <thead><tr><th>Name</th><th>Email</th><th>Family</th><th>Role</th><th></th></tr></thead>
    <tbody>
      <tr v-for="u in users" :key="u.id">
        <td data-label="Name">{{ u.displayName }}</td>
        <td data-label="Email">{{ u.email || '(not added yet)' }}<span v-if="u.googleLinked" class="muted small"> · Google</span></td>
        <td data-label="Family">{{ u.familyName || '—' }}<span v-if="u.familyAdmin" class="muted small"> · family admin</span></td>
        <td data-label="Role">{{ u.admin ? 'Admin' : 'Member' }}</td>
        <td class="actions row-actions">
          <button class="small" @click="resetPassword(u)">{{ u.hasPassword === false ? 'Set password' : 'Reset password' }}</button>
          <template v-if="u.id !== auth.user.id">
            <button class="small" @click="toggleAdmin(u)">{{ u.admin ? 'Make member' : 'Make admin' }}</button>
            <button v-if="u.familyName" class="small" @click="takeOutOfFamily(u)">Take out of family</button>
            <button class="small danger" @click="remove(u)">Remove</button>
          </template>
        </td>
      </tr>
    </tbody>
  </table>

  <h3>Add a user</h3>
  <p class="muted small">Added here, someone starts with a plan of their own, in no family. Anyone can also invite people from the Family page.</p>
  <form class="card" @submit.prevent="addUser">
    <div class="row wide-fields">
      <div class="field"><label>Name</label><input v-model="form.username" required maxlength="100" autocomplete="off" /></div>
      <div class="field"><label>Email (they sign in with it)</label><input v-model="form.email" type="email" required autocomplete="off" /></div>
      <div class="field"><label>Password (8+ characters; blank = Google only)</label><input v-model="form.password" type="password" minlength="8" autocomplete="new-password" /></div>
    </div>
    <label style="display: flex; gap: 0.4rem; align-items: center"><input v-model="form.admin" type="checkbox" style="width: auto" /> App admin (can manage users, import recipes, and approve recipes for everyone)</label>
    <button class="primary" type="submit" :disabled="addingUser" :aria-busy="addingUser" style="margin-top: 0.5rem"><Spinner v-if="addingUser" />Add user</button>
  </form>

  <h2>Import recipes</h2>
  <div class="card">
    <p class="muted small" style="margin-top: 0">
      Choose a <code>recipes.json</code> bundle and the card images it lists. Imported recipes are shared with everyone. Recipes whose title one of those already has are skipped, so importing the same bundle twice is safe.
    </p>
    <div class="row wide-fields">
      <div class="field"><label>recipes.json</label><input type="file" accept="application/json,.json" @change="importJson = $event.target.files[0]" /></div>
      <div class="field"><label>Card images</label><input type="file" accept="image/jpeg,image/png" multiple @change="importImages = Array.from($event.target.files)" /></div>
    </div>
    <button class="primary" :disabled="importing" :aria-busy="importing" @click="runImport"><Spinner v-if="importing" />{{ importing ? 'Importing…' : 'Import' }}</button>
    <div v-if="importResult" class="notice">
      Imported {{ importResult.imported.length }}<span v-if="importResult.imported.length">: {{ importResult.imported.join(', ') }}</span>.
      <span v-if="importResult.skipped.length"> Skipped (already there): {{ importResult.skipped.join(', ') }}.</span>
      <span v-if="importResult.missingImages.length"> Images not uploaded: {{ importResult.missingImages.join(', ') }}.</span>
    </div>
  </div>
</template>
