import { defineStore } from 'pinia'
import { ref, computed } from 'vue'
import { useApi, onApiResponse, setApiHeader } from '@/composables/useApi.js'
import { useAuthStore } from '@/stores/auth.js'
import { useErrorStore } from '@/stores/error.js'
import { useI18nStore } from '@/stores/i18n.js'

/** Run-as state of the HTTP session, held by the UI. */
export const RUN_AS_URL = 'rest/security/run-as'
/** Run-as policy of the API: longest browser run-as, durations, restricted methods. */
export const RUN_AS_POLICY_URL = 'rest/system/security/run-as'
/** Header of the API answers while a run-as is active, valued with its end. */
export const RUN_AS_HEADER = 'x-ligoj-run-as'
/**
 * Header of the requests, valued with the end of the run-as this tab shows, or `none`. The UI refuses a request whose
 * tab shows another identity than the session one, so a stale tab never acts as the wrong user.
 */
export const EXPECT_HEADER = 'X-Ligoj-Run-As-Expect'
/** A run-as seen ended this close to its known end is over, not stopped. */
const OVER_MS = 2_000
/** Session storage key of the notice shown after the reload of a run-as start, stop or end. */
export const NOTICE_KEY = 'ligoj-run-as-notice'
/** Time before the end of the run-as when the user is warned. */
export const WARNING_MS = 60_000

/**
 * Browser run-as: an administrator acts as another user for a limited time. The UI holds the run-as in the HTTP
 * session and its API proxy sends the requests as the user, via the administrator. Starting, stopping and the end of
 * the run-as reload the application, so no view keeps the data of the other identity; a notice left in the session
 * storage tells what happened after the reload.
 */
export const useRunAsStore = defineStore('runAs', () => {
  const api = useApi()
  /** Active run-as: `{ user, by, expires, deadline, restrictedMethods }`, `deadline` on the browser clock. */
  const active = ref(null)
  const policy = ref(null)
  const now = ref(Date.now())
  const initialized = ref(false)
  let timer = null
  let warned = false
  let checking = null
  let unobserve = null

  const remaining = computed(() => (active.value ? Math.max(0, active.value.deadline - now.value) : 0))
  const available = computed(() => !active.value && (policy.value?.maxMinutes ?? 0) > 0)
  const endTime = computed(() => (active.value
    ? new Date(active.value.deadline).toLocaleTimeString(useI18nStore().locale, { hour: '2-digit', minute: '2-digit' })
    : ''))

  function isRestricted(method) {
    return !!active.value && active.value.restrictedMethods.includes(String(method).toUpperCase())
  }

  function stopTimer() {
    clearInterval(timer)
    timer = null
  }

  function apply(state) {
    const left = Number(state.remaining) || 0
    active.value = {
      user: state.user, by: state.by, expires: state.expires, deadline: Date.now() + left,
      restrictedMethods: state.restrictedMethods || [],
    }
    now.value = Date.now()
    setApiHeader(EXPECT_HEADER, state.expires)
    if (left > WARNING_MS) warned = false
    useAuthStore().restrictedMethods = active.value.restrictedMethods
    timer ??= setInterval(tick, 1000)
  }

  function clear() {
    active.value = null
    setApiHeader(EXPECT_HEADER, 'none')
    useAuthStore().restrictedMethods = []
    stopTimer()
  }

  /** Read the run-as of the session. Concurrent calls share the same request. A network failure keeps the known state. */
  function load() {
    checking ??= api.request(RUN_AS_URL, { raw: true, silent: true })
      .then(async (response) => {
        if (response.status === 200) apply(await response.json())
        else clear()
        return active.value
      })
      .catch(() => active.value)
      .finally(() => { checking = null })
    return checking
  }

  async function loadPolicy() {
    const auth = useAuthStore()
    if (active.value || !auth.isAdmin || !auth.isAllowedApi(RUN_AS_POLICY_URL, 'POST')) return
    policy.value = await api.get(RUN_AS_POLICY_URL, { silent: true })
  }

  function push(severity, title, message) {
    useErrorStore().push({ severity, title, message, timeout: 10_000 })
  }

  /** Tell what the reload was for. */
  function notify() {
    let notice = null
    try {
      notice = JSON.parse(sessionStorage.getItem(NOTICE_KEY))
    } catch { /* ignore a broken notice */ }
    sessionStorage.removeItem(NOTICE_KEY)
    const i18n = useI18nStore()
    if (notice?.notice === 'started' && active.value) {
      push('info', i18n.t('runAs.started', { user: active.value.user }), i18n.t('runAs.startedDetails', { time: endTime.value }))
    } else if (notice?.notice === 'expired') {
      push('warning', i18n.t('runAs.expired'), i18n.t('runAs.expiredDetails', { user: notice.user }))
    } else if (notice?.notice === 'stopped') {
      push('info', i18n.t('runAs.stopped'), i18n.t('runAs.stoppedDetails', { user: notice.user }))
    }
  }

  /** Restore the run-as of the session, then watch the API answers for a run-as started or ended elsewhere. */
  async function init() {
    await load()
    notify()
    await loadPolicy()
    unobserve ??= onApiResponse(observe)
    initialized.value = true
  }

  function reloadWith(notice, user) {
    try {
      sessionStorage.setItem(NOTICE_KEY, JSON.stringify({ notice, user }))
    } catch { /* the reload still restores the right identity */ }
    stopTimer()
    window.location.assign(import.meta.env.BASE_URL || '/')
  }

  /**
   * Start a run-as. The refusals are shown by the error store: validation errors on the dialog fields, forbidden.
   *
   * @returns {Promise<boolean>} `true` when started, the application then reloads.
   */
  async function start(user, minutes) {
    const response = await api.request(RUN_AS_URL, { method: 'POST', body: JSON.stringify({ user, minutes }), raw: true })
    if (!response.ok) return false
    reloadWith('started', (await response.json()).user)
    return true
  }

  async function stop() {
    const user = active.value?.user
    await api.request(RUN_AS_URL, { method: 'DELETE', raw: true, silent: true }).catch(() => null)
    reloadWith('stopped', user)
  }

  async function tick() {
    now.value = Date.now()
    if (!active.value) return
    const left = remaining.value
    const i18n = useI18nStore()
    if (left > 0 && left <= WARNING_MS && !warned) {
      warned = true
      push('warning', i18n.t('runAs.ending'), i18n.t('runAs.endingDetails', { user: active.value.user }))
    }
    if (left === 0) {
      const user = active.value.user
      stopTimer()
      // The UI is the reference: it may hold the run-as a little longer than this browser clock. Without its answer,
      // the time is over anyway: the UI no longer runs the requests as the user.
      if (!(await load()) || remaining.value === 0) reloadWith('expired', user)
    }
  }

  function isProxied(url) {
    const path = String(url ?? '')
    return path.startsWith('rest/') && !path.startsWith(RUN_AS_URL)
  }

  /** An API answer whose run-as header differs from the known run-as tells it started or ended in another tab. */
  async function observe(response, url) {
    if (!initialized.value || !isProxied(url)) return
    const header = response?.headers?.get?.(RUN_AS_HEADER) ?? null
    const known = active.value
    if (header === (known ? String(known.expires) : null)) return
    const state = await load()
    // The same run-as, such as an error answered by the UI itself while the API is down: nothing changed
    if ((state?.expires ?? null) === (known?.expires ?? null)) return
    if (state) reloadWith('started', state.user)
    else reloadWith(known.deadline - Date.now() <= OVER_MS ? 'expired' : 'stopped', known.user)
  }

  /** Users suggested for a run-as, from the identity plug-in when there is one: the first ones for an empty query. */
  async function searchUsers(query) {
    const q = String(query ?? '').trim()
    const data = await api.get(`rest/service/id/user?search[value]=${encodeURIComponent(q)}&rows=10&page=1`, { silent: true })
    return (data?.data || []).map((u) => {
      const name = [u.firstName, u.lastName].filter(Boolean).join(' ')
      return { value: u.id, title: name ? `${name} (${u.id})` : u.id }
    })
  }

  /** Stop the timer and the observation. */
  function dispose() {
    stopTimer()
    setApiHeader(EXPECT_HEADER, null)
    unobserve?.()
    unobserve = null
  }

  return {
    active, policy, now, initialized, remaining, available, endTime,
    isRestricted, init, load, loadPolicy, start, stop, observe, searchUsers, dispose,
  }
})
