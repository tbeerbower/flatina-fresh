<script setup>
import { computed, onMounted, ref } from 'vue'
import { api, auth, errorMessage } from '../api'
import { formatDay, toIso } from '../dates'
import { joinWarning, leaveWarning } from '../family'
import LoadingState from '../components/LoadingState.vue'
import Spinner from '../components/Spinner.vue'

/**
 * Your family, or your own plan if you're in none: start a family, accept or turn down family invites, invite people
 * (to your family, or to make an account of their own), and, for the family admin, rename, remove members and hand
 * the admin role on.
 */
const family = ref(null)
const invitations = ref({ sent: [], received: [] })
const error = ref('')
const message = ref('')
const name = ref('')
const editingName = ref(false)
const newFamilyName = ref('')
const starting = ref(false)
const inviteEmail = ref('')
const inviteToFamily = ref(true)
const inviting = ref(false)
const lastInvite = ref(null)
const copied = ref(false)

const isAdmin = computed(() => family.value && family.value.youAreAdmin)
const canManage = computed(() => isAdmin.value || (auth.user && auth.user.admin))
const others = computed(() => (family.value ? family.value.members.filter((m) => !m.you) : []))
/** Invites I sent to make an account (family invites show in the family's list). */
const independentSent = computed(() => invitations.value.sent.filter((i) => i.kind === 'INDEPENDENT'))

function expires(invite) {
  return formatDay(toIso(new Date(invite.expiresAt)), { weekday: 'short', month: 'short', day: 'numeric' })
}

async function load() {
  try {
    const [f, i] = await Promise.all([api.get('/api/family'), api.get('/api/invitations')])
    family.value = f.data
    invitations.value = i.data
    name.value = f.data.name || ''
    if (f.data.independent) inviteToFamily.value = false
    error.value = ''
  } catch (e) {
    error.value = errorMessage(e)
  }
}

async function act(fn, done) {
  error.value = ''
  message.value = ''
  try {
    await fn()
    if (done) message.value = done
    await load()
  } catch (e) {
    error.value = errorMessage(e)
  }
}

async function startFamily() {
  starting.value = true
  await act(() => api.post('/api/family', { name: newFamilyName.value.trim() }),
    `You started ${newFamilyName.value.trim()}. Invite the people you plan meals with below.`)
  starting.value = false
  newFamilyName.value = ''
}

function rename() {
  act(async () => {
    await api.put('/api/family', { name: name.value.trim() })
    editingName.value = false
  })
}

function leave() {
  if (!window.confirm(`Leave ${family.value.name}?\n\n${leaveWarning(family.value)}`)) return
  act(() => api.post('/api/family/leave'), `You left ${family.value.name}. This is your own plan now.`)
}

function removeMember(m) {
  if (!window.confirm(`Take ${m.displayName} out of ${family.value.name}? They keep their account and go back to a plan of their own.`)) return
  act(() => api.delete(`/api/family/members/${m.id}`), `${m.displayName} is no longer in the family.`)
}

function makeAdmin(m) {
  if (!window.confirm(`Make ${m.displayName} the family admin? You'll no longer be able to rename the family or remove people.`)) return
  act(() => api.put('/api/family/admin', { userId: m.id }), `${m.displayName} is the family admin now.`)
}

function join(inv) {
  if (!window.confirm(`Join ${inv.familyName}?\n\n${joinWarning(family.value, inv.familyName)}`)) return
  act(() => api.post(`/api/invites/${encodeURIComponent(inv.token)}/join`), `Welcome to ${inv.familyName}!`)
}

function decline(inv) {
  act(() => api.post(`/api/invites/${encodeURIComponent(inv.token)}/decline`))
}

async function invite() {
  error.value = ''
  message.value = ''
  copied.value = false
  inviting.value = true
  try {
    const { data } = await api.post('/api/invitations', { email: inviteEmail.value.trim(), family: inviteToFamily.value })
    lastInvite.value = data
    inviteEmail.value = ''
    await load()
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    inviting.value = false
  }
}

async function copy(link) {
  try {
    await navigator.clipboard.writeText(link)
    copied.value = link
  } catch {
    window.prompt('Copy this link:', link)
  }
}

async function share(inv) {
  if (navigator.share) {
    try {
      await navigator.share({
        title: inv.familyName ? `Join ${inv.familyName} on Flatina Fresh` : 'Join me on Flatina Fresh',
        url: inv.link,
      })
      return
    } catch {
      // cancelled or unavailable: fall back to copying
    }
  }
  copy(inv.link)
}

function revoke(inv) {
  if (lastInvite.value && lastInvite.value.id === inv.id) lastInvite.value = null
  act(() => api.delete(`/api/invitations/${inv.id}`))
}

function mayCancel(inv) {
  return canManage.value || (auth.user && inv.createdById === auth.user.id)
}

onMounted(load)
</script>

<template>
  <LoadingState v-if="!family && !error" text="Loading your family…" />
  <p v-else-if="!family" class="error">{{ error }}</p>
  <div v-if="family">
    <!-- Header -->
    <div class="page-head">
      <div>
        <template v-if="family.independent">
          <h1>Family</h1>
          <p class="muted">You're not in a family. Your meal plan, shopping list and products are yours alone.</p>
        </template>
        <template v-else>
          <h1 v-if="!editingName">{{ family.name }}</h1>
          <form v-else class="actions" @submit.prevent="rename">
            <input v-model="name" maxlength="200" required aria-label="Family name" />
            <button class="primary" type="submit">Save</button>
            <button type="button" @click="editingName = false; name = family.name">Cancel</button>
          </form>
          <p class="muted">Everyone in your family shares the meal plan, shopping list and family recipes, and can change this week and the weeks ahead.</p>
        </template>
      </div>
      <div v-if="!family.independent && !editingName && canManage" class="actions">
        <button @click="editingName = true">Rename</button>
      </div>
    </div>
    <p v-if="error" class="error">{{ error }}</p>
    <p v-if="message" class="notice">{{ message }}</p>

    <!-- Invites to me -->
    <template v-if="invitations.received.length">
      <h2>Invites for you</h2>
      <div class="card family-list">
        <div v-for="inv in invitations.received" :key="inv.id" class="family-row">
          <div>
            <strong>{{ inv.createdBy || 'Someone' }}</strong> invited you to join <strong>{{ inv.familyName }}</strong>
            <div class="muted small">Expires {{ expires(inv) }}</div>
          </div>
          <div class="actions">
            <button class="small primary" @click="join(inv)">Join</button>
            <button class="small" @click="decline(inv)">No thanks</button>
          </div>
        </div>
      </div>
    </template>

    <!-- Start a family (independent) -->
    <template v-if="family.independent">
      <h2>Start a family</h2>
      <form class="card" @submit.prevent="startFamily">
        <p class="muted small" style="margin-top: 0">
          Plan meals with the people you live with. You'll be the family admin, and your meal plan, shopping list and
          products become the family's.
        </p>
        <div class="invite-link" style="margin-top: 0">
          <input v-model="newFamilyName" maxlength="200" required placeholder="e.g. The Smiths" aria-label="Family name" />
          <button class="primary" type="submit" :disabled="starting" :aria-busy="starting"><Spinner v-if="starting" />Start family</button>
        </div>
      </form>
    </template>

    <!-- Members -->
    <template v-else>
      <h2>Members</h2>
      <div class="card family-list">
        <div v-for="m in family.members" :key="m.id" class="family-row">
          <div>
            <strong>{{ m.displayName }}</strong>
            <span v-if="m.you" class="pill" style="margin-left: 0.4rem">You</span>
            <span v-if="m.admin" class="pill">Family admin</span>
            <div v-if="m.email" class="muted small">{{ m.email }}</div>
          </div>
          <div v-if="canManage && !m.you" class="actions">
            <button v-if="!m.admin" class="small" @click="makeAdmin(m)">Make admin</button>
            <button class="small danger" @click="removeMember(m)">Remove</button>
          </div>
        </div>
      </div>
    </template>

    <!-- Invite -->
    <h2>Invite someone</h2>
    <form class="card" @submit.prevent="invite">
      <fieldset v-if="!family.independent" class="invite-kind">
        <legend class="sr-only">What to invite them to</legend>
        <label class="inline-check"><input v-model="inviteToFamily" type="radio" :value="true" /> To join {{ family.name }}</label>
        <label class="inline-check"><input v-model="inviteToFamily" type="radio" :value="false" /> As an independent member, with a plan of their own</label>
      </fieldset>
      <p class="muted small" style="margin-top: 0">
        <template v-if="inviteToFamily">
          If they already use Flatina Fresh, the invite shows up for them here, and joining moves them out of any family
          they're in. If not, the link makes their account in {{ family.name }}.
        </template>
        <template v-else>
          The link makes them an account with no family. They can start one, or join one later by invite.
        </template>
        Each link works once and expires after 7 days.
      </p>
      <div class="invite-link" style="margin-top: 0">
        <input v-model="inviteEmail" type="email" required autocapitalize="none" placeholder="Their email" aria-label="Their email" />
        <button class="primary" type="submit" :disabled="inviting" :aria-busy="inviting"><Spinner v-if="inviting" />Invite</button>
      </div>
      <div v-if="lastInvite" class="notice">
        <template v-if="lastInvite.emailed">We emailed the invite to {{ lastInvite.email }}. You can also send them the link yourself:</template>
        <template v-else>Send this link to {{ lastInvite.email }}:</template>
        <div class="invite-link">
          <input :value="lastInvite.link" readonly aria-label="Invite link" @focus="$event.target.select()" />
          <button type="button" @click="share(lastInvite)">Share</button>
          <button type="button" @click="copy(lastInvite.link)">{{ copied === lastInvite.link ? '✓ Copied' : 'Copy' }}</button>
        </div>
      </div>
    </form>

    <!-- Open invites -->
    <template v-if="family.invites.length || independentSent.length">
      <h3>Open invites</h3>
      <div class="card family-list">
        <div v-for="inv in [...family.invites, ...independentSent]" :key="inv.id" class="family-row">
          <div class="small">
            <strong>{{ inv.email || 'Anyone with the link' }}</strong>
            <span v-if="inv.kind === 'INDEPENDENT'" class="pill" style="margin-left: 0.4rem">Own account</span>
            <div class="muted">Sent by {{ inv.createdBy || 'a former member' }} · expires {{ expires(inv) }}</div>
          </div>
          <div class="actions">
            <button class="small" @click="copy(inv.link)">{{ copied === inv.link ? '✓ Copied' : 'Copy link' }}</button>
            <button v-if="mayCancel(inv)" class="small danger" @click="revoke(inv)">Cancel</button>
          </div>
        </div>
      </div>
    </template>

    <!-- Leave -->
    <template v-if="!family.independent">
      <h2>Leave the family</h2>
      <div class="card">
        <p class="muted small" style="margin-top: 0">{{ leaveWarning(family) }}</p>
        <button class="danger" @click="leave">Leave {{ family.name }}</button>
        <span v-if="others.length === 0" class="muted small" style="margin-left: 0.5rem">You're its only member.</span>
      </div>
    </template>
  </div>
</template>
