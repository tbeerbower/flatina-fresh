import { reactive } from 'vue'

/** After this long, a request is probably waiting on a server that's starting up after sitting idle. */
export const SLOW_MS = 4000

/**
 * How many API calls are in flight, and whether any has been waiting long enough to say so.
 * A request made with `{ quiet: true }` (such as a card image) isn't counted.
 */
export const loading = reactive({ count: 0, slow: false })

let slowCount = 0

function start(config) {
  if (config.quiet) return config
  loading.count++
  config.tracking = { slow: false, done: false }
  config.tracking.timer = setTimeout(() => {
    config.tracking.slow = true
    slowCount++
    loading.slow = true
  }, SLOW_MS)
  return config
}

function finish(config) {
  const t = config && config.tracking
  if (!t || t.done) return
  t.done = true
  clearTimeout(t.timer)
  loading.count--
  if (t.slow) {
    slowCount--
    loading.slow = slowCount > 0
  }
}

/** Counts the calls an axios instance makes. */
export function trackLoading(instance) {
  instance.interceptors.request.use(start)
  instance.interceptors.response.use(
    (response) => {
      finish(response.config)
      return response
    },
    (error) => {
      finish(error && error.config)
      return Promise.reject(error)
    },
  )
}
