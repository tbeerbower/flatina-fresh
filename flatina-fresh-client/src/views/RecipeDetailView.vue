<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { api, auth, errorMessage, imageUrl } from '../api'
import { formatAmount } from '../format'
import { addDays, weekLabel, weekStart } from '../dates'
import AuthImage from '../components/AuthImage.vue'
import LoadingState from '../components/LoadingState.vue'
import StarRating from '../components/StarRating.vue'
import { proteinInfo } from '../recipes'

const props = defineProps({ id: { type: String, required: true } })
const router = useRouter()
const recipe = ref(null)
const error = ref('')
const servings = ref(2)
const thisMonday = weekStart()
const weekOptions = [0, 1, 2, 3].map((n) => addDays(thisMonday, 7 * n))
const planWeek = ref(thisMonday)
const planServings = ref(2)
const planned = ref('')
const zoomed = ref(null)
const ratings = ref(null)
const myStars = ref(null)
const myComment = ref('')
const savingRating = ref(false)
const ratingSaved = ref('')

const shared = ref('')

const protein = computed(() => recipe.value && proteinInfo(recipe.value.protein))
const visibilityText = computed(() => {
  const r = recipe.value
  const by = r.ownerName ? ` Added by ${r.ownerName}.` : ''
  if (r.visibility === 'GLOBAL') return { title: '🌎 Everyone', detail: `Every Flatina Fresh member sees this recipe; only app admins change it.${by}` }
  if (r.visibility === 'FAMILY') return { title: '👪 Family', detail: `Only your family sees this recipe, and anyone in it can change it.${by}` }
  return { title: '🔒 Just me', detail: r.canEdit ? 'Only you see this recipe, unless you share it or put it on your plan.' : `A private recipe that's on your plan.${by}` }
})
const boxItems = computed(() => (recipe.value ? recipe.value.ingredients.filter((i) => !i.pantry) : []))
const pantryItems = computed(() => (recipe.value ? recipe.value.ingredients.filter((i) => i.pantry) : []))
const noteLines = computed(() => (recipe.value && recipe.value.notes ? recipe.value.notes.split('\n').filter(Boolean) : []))

function amount(i) {
  return formatAmount(servings.value === 4 ? i.quantity4 : i.quantity2, i.unit)
}

const others = computed(() => (ratings.value ? ratings.value.ratings.filter((r) => !r.mine) : []))
const ratingChanged = computed(() => {
  const mine = ratings.value && ratings.value.mine
  return myStars.value !== (mine ? mine.stars : null) || (myComment.value || '').trim() !== ((mine && mine.comment) || '')
})

function showRatings(data) {
  ratings.value = data
  myStars.value = data.mine ? data.mine.stars : null
  myComment.value = data.mine && data.mine.comment ? data.mine.comment : ''
}

function stars(value) {
  return Number(value).toFixed(1)
}

function plural(n, word) {
  return `${n} ${word}${n === 1 ? '' : 's'}`
}

function when(timestamp) {
  return timestamp ? new Date(timestamp).toLocaleDateString(undefined, { month: 'short', day: 'numeric', year: 'numeric' }) : ''
}

onMounted(async () => {
  try {
    const [r, rt] = await Promise.all([api.get(`/api/recipes/${props.id}`), api.get(`/api/recipes/${props.id}/ratings`)])
    recipe.value = r.data
    showRatings(rt.data)
  } catch (e) {
    error.value = errorMessage(e)
  }
})

async function saveRating() {
  if (!myStars.value) return
  savingRating.value = true
  ratingSaved.value = ''
  try {
    const { data } = await api.put(`/api/recipes/${props.id}/ratings/mine`, { stars: myStars.value, comment: myComment.value })
    showRatings(data)
    ratingSaved.value = 'Saved.'
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    savingRating.value = false
  }
}

async function removeRating() {
  if (!window.confirm('Remove your rating and comment?')) return
  try {
    const { data } = await api.delete(`/api/recipes/${props.id}/ratings/mine`)
    showRatings(data)
    ratingSaved.value = ''
  } catch (e) {
    error.value = errorMessage(e)
  }
}

async function addToPlan() {
  planned.value = ''
  try {
    // Meals are planned per week for now, on the week's Monday
    await api.post('/api/plan', { date: planWeek.value, recipeId: recipe.value.id, servings: planServings.value })
    planned.value = `Added to ${weekLabel(planWeek.value).toLowerCase()}.`
  } catch (e) {
    error.value = errorMessage(e)
  }
}

async function remove() {
  if (!window.confirm(`Delete "${recipe.value.title}"? This also removes it from your plans.`)) return
  try {
    await api.delete(`/api/recipes/${recipe.value.id}`)
    router.push('/recipes')
  } catch (e) {
    error.value = errorMessage(e)
  }
}

async function share(to) {
  const question = to === 'FAMILY'
    ? 'Share this recipe with your family? Everyone in it will see and be able to change it, and it stays with the family if you leave.'
    : auth.user && auth.user.admin
      ? 'Share this recipe with everyone? From then on only app admins can change or delete it.'
      : 'Ask an app admin to share this recipe with everyone? Once shared, only app admins can change or delete it.'
  if (!window.confirm(question)) return
  error.value = ''
  try {
    recipe.value = (await api.post(`/api/recipes/${recipe.value.id}/share`, { to })).data
    shared.value = to === 'FAMILY' ? 'Shared with your family.'
      : recipe.value.visibility === 'GLOBAL' ? 'Shared with everyone.' : 'Sent to the app admins.'
  } catch (e) {
    error.value = errorMessage(e)
  }
}

async function withdraw() {
  try {
    recipe.value = (await api.delete(`/api/recipes/${recipe.value.id}/share`)).data
    shared.value = ''
  } catch (e) {
    error.value = errorMessage(e)
  }
}

async function zoom(imageId) {
  zoomed.value = await imageUrl(recipe.value.id, imageId)
}
</script>

<template>
  <p v-if="error" class="error">{{ error }}</p>
  <LoadingState v-if="!recipe && !error" text="Loading recipe…" />
  <div v-if="recipe">
    <div class="page-head">
      <div>
        <router-link to="/recipes" class="small">← Recipes</router-link>
        <h1>{{ recipe.title }}</h1>
        <div v-if="recipe.subtitle" class="muted">{{ recipe.subtitle }}</div>
        <div class="small muted" style="margin-top: 0.4rem">
          <span v-if="recipe.prepMinutes">Prep {{ recipe.prepMinutes }} min · </span>
          <span v-if="recipe.totalMinutes">Total {{ recipe.totalMinutes }} min · </span>
          <span v-if="recipe.calories">{{ recipe.calories }} calories</span>
        </div>
        <div v-if="protein" class="small" style="margin-top: 0.3rem">{{ protein.icon }} {{ protein.label }}</div>
        <a v-if="ratings && ratings.count" href="#ratings" class="rating-line small" style="margin-top: 0.3rem; color: inherit; text-decoration: none">
          <StarRating :model-value="ratings.average" />
          <strong>{{ stars(ratings.average) }}</strong>
          <span class="muted">({{ plural(ratings.count, 'rating') }}<template v-if="ratings.familyCount && ratings.familyCount < ratings.count"> · your family {{ stars(ratings.familyAverage) }}</template>)</span>
        </a>
        <div v-if="recipe.tags" style="margin-top: 0.4rem">
          <span v-for="t in recipe.tags.split(',')" :key="t" class="pill">{{ t.trim() }}</span>
        </div>
      </div>
      <div v-if="recipe.canEdit || recipe.canDelete" class="actions no-print">
        <router-link v-if="recipe.canEdit" :to="`/recipes/${recipe.id}/edit`" class="button">Edit</router-link>
        <button v-if="recipe.canDelete" class="danger" @click="remove">Delete</button>
      </div>
    </div>

    <div class="card no-print share-box" style="margin: 0 0 1rem">
      <div><strong>{{ visibilityText.title }}</strong> <span class="muted small">{{ visibilityText.detail }}</span></div>
      <p v-if="recipe.globalRequested" class="small" style="margin: 0.4rem 0 0">
        Waiting for an app admin to share it with everyone.
        <button v-if="recipe.canEdit || recipe.visibility !== 'GLOBAL'" class="link" @click="withdraw">Withdraw the request</button>
      </p>
      <div v-if="recipe.canShareWithFamily || recipe.canShareGlobally" class="actions">
        <button v-if="recipe.canShareWithFamily" class="small" @click="share('FAMILY')">Share with my family</button>
        <button v-if="recipe.canShareGlobally" class="small" @click="share('GLOBAL')">
          {{ auth.user && auth.user.admin ? 'Share with everyone' : 'Ask to share with everyone' }}
        </button>
      </div>
      <p v-if="shared" class="muted small" style="margin: 0.4rem 0 0">{{ shared }}</p>
    </div>

    <div class="card no-print" style="margin-bottom: 1rem">
      <div class="actions add-to-plan">
        <strong>Add to plan</strong>
        <select v-model="planWeek" style="width: auto" aria-label="Week">
          <option v-for="w in weekOptions" :key="w" :value="w">{{ weekLabel(w) }}</option>
        </select>
        <select v-model.number="planServings" style="width: auto">
          <option :value="2">2 servings</option>
          <option :value="4">4 servings</option>
        </select>
        <button class="primary" @click="addToPlan">Add</button>
        <span v-if="planned" class="muted">{{ planned }} <router-link :to="`/weeks/${planWeek}`">See week</router-link></span>
      </div>
    </div>

    <div v-if="recipe.imageIds.length" class="gallery no-print">
      <AuthImage v-for="img in recipe.imageIds" :key="img" :recipe-id="recipe.id" :image-id="img" :alt="recipe.title" @click="zoom(img)" />
    </div>
    <p v-if="recipe.description" style="margin-top: 1rem">{{ recipe.description }}</p>

    <h2>Ingredients</h2>
    <div class="actions no-print" style="margin-bottom: 0.5rem">
      <button :class="{ primary: servings === 2 }" class="small" @click="servings = 2">2 person</button>
      <button :class="{ primary: servings === 4 }" class="small" @click="servings = 4">4 person</button>
    </div>
    <table>
      <tbody>
        <tr v-for="i in boxItems" :key="i.id">
          <td class="amount-col">{{ amount(i) }}</td>
          <td>{{ i.name }} <span v-if="i.allergens" class="muted small">(contains {{ i.allergens }})</span></td>
        </tr>
      </tbody>
    </table>
    <template v-if="pantryItems.length">
      <h3>From your pantry</h3>
      <table>
        <tbody>
          <tr v-for="i in pantryItems" :key="i.id">
            <td class="amount-col">{{ amount(i) }}</td>
            <td>{{ i.name }}</td>
          </tr>
        </tbody>
      </table>
    </template>
    <p v-if="recipe.equipment" class="small"><strong>Bust out:</strong> {{ recipe.equipment }}</p>

    <h2>Steps</h2>
    <ol class="steps">
      <li v-for="s in recipe.steps" :key="s.id">
        <strong v-if="s.title">{{ s.title }}</strong>
        <div>{{ s.instructions }}</div>
      </li>
    </ol>

    <template v-if="noteLines.length">
      <h2>Notes</h2>
      <ul>
        <li v-for="(n, idx) in noteLines" :key="idx">{{ n }}</li>
      </ul>
    </template>

    <section v-if="ratings" id="ratings" class="ratings-section no-print">
      <h2>Ratings &amp; comments</h2>
      <div class="card my-rating">
        <div class="rating-line">
          <strong>{{ ratings.mine ? 'Your rating' : 'Rate this recipe' }}</strong>
          <StarRating v-model="myStars" editable size="1.9rem" />
        </div>
        <textarea v-model="myComment" maxlength="2000" rows="3" placeholder="How did it turn out? Anything you'd change next time? (optional)" aria-label="Your comment"></textarea>
        <div class="actions">
          <button class="primary" :disabled="!myStars || savingRating || !ratingChanged" @click="saveRating">
            {{ ratings.mine ? 'Update rating' : 'Save rating' }}
          </button>
          <button v-if="ratings.mine" class="link small" @click="removeRating">Remove my rating</button>
          <span v-if="!myStars" class="muted small">Pick 1 to 5 stars.</span>
          <span v-else-if="ratingSaved && !ratingChanged" class="muted small">{{ ratingSaved }}</span>
        </div>
        <p class="small muted" style="margin: 0">Higher-rated recipes are more likely to come up when meals are picked for you.</p>
      </div>
      <ul v-if="others.length" class="rating-list">
        <li v-for="r in others" :key="r.userId">
          <div class="who">
            <strong>{{ r.name }}</strong>
            <StarRating :model-value="r.stars" size="0.9rem" />
            <span class="muted small">{{ when(r.updatedAt) }}</span>
          </div>
          <div v-if="r.comment" class="comment">{{ r.comment }}</div>
        </li>
      </ul>
      <p v-else-if="!ratings.mine" class="muted small">No one has rated this yet.</p>
    </section>
  </div>
  <div v-if="zoomed" class="lightbox" @click="zoomed = null"><img :src="zoomed" alt="" /></div>
</template>
