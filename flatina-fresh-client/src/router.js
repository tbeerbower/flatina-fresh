import { createRouter, createWebHistory } from 'vue-router'
import { auth } from './api'

const routes = [
  { path: '/login', component: () => import('./views/LoginView.vue'), meta: { public: true } },
  { path: '/join/:token', component: () => import('./views/JoinView.vue'), props: true, meta: { public: true } },
  { path: '/', redirect: '/plan' },
  { path: '/recipes', component: () => import('./views/RecipesView.vue') },
  { path: '/recipes/new', component: () => import('./views/RecipeEditView.vue') },
  { path: '/recipes/scan', component: () => import('./views/ScanView.vue') },
  { path: '/recipes/:id', component: () => import('./views/RecipeDetailView.vue'), props: true },
  { path: '/recipes/:id/edit', component: () => import('./views/RecipeEditView.vue'), props: true },
  { path: '/plan', component: () => import('./views/WeekView.vue'), props: (r) => ({ start: r.query.week || null }) },
  { path: '/weeks', component: () => import('./views/WeeksView.vue') },
  { path: '/weeks/:start', component: () => import('./views/WeekView.vue'), props: true },
  { path: '/weeks/:start/add', component: () => import('./views/RecipePickerView.vue'), props: true },
  { path: '/shopping', component: () => import('./views/ShoppingListView.vue') },
  { path: '/products', component: () => import('./views/ProductsView.vue') },
  { path: '/account', component: () => import('./views/AccountView.vue') },
  { path: '/family', component: () => import('./views/FamilyView.vue') },
  { path: '/admin', component: () => import('./views/AdminView.vue'), meta: { admin: true } },
  { path: '/:pathMatch(.*)*', redirect: '/plan' },
]

const router = createRouter({ history: createWebHistory(), routes })

router.beforeEach((to) => {
  if (!to.meta.public && !auth.token) return { path: '/login', query: { next: to.fullPath } }
  // Accounts made before emails add one before going anywhere else
  if (!to.meta.public && auth.user && !auth.user.email && to.path !== '/account') {
    return { path: '/account', query: { next: to.fullPath } }
  }
  if (to.meta.admin && !(auth.user && auth.user.admin)) return '/plan'
  return true
})

// After a deploy, a page opened earlier still asks for the old build's files, which are gone (404).
// Load the new version of the page instead of leaving the old one stuck. Once per minute, to avoid a reload loop.
const RELOADED_AT = 'flatina-reloaded-at'
function reloadForNewVersion(path) {
  const last = Number(sessionStorage.getItem(RELOADED_AT) || 0)
  if (Date.now() - last < 60_000) return false
  sessionStorage.setItem(RELOADED_AT, String(Date.now()))
  window.location.assign(path || window.location.href)
  return true
}
const isStaleChunk = (e) => /dynamically imported module|Importing a module script failed|Failed to fetch|error loading dynamically/i
  .test(String(e && e.message))

router.onError((error, to) => {
  if (isStaleChunk(error)) reloadForNewVersion(to && to.fullPath)
})

export default router
