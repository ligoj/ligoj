import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest'
import { setActivePinia, createPinia } from 'pinia'
import { useRunAsStore, RUN_AS_URL, RUN_AS_POLICY_URL, NOTICE_KEY } from '@/stores/runAs.js'
import { useAuthStore } from '@/stores/auth.js'
import { useErrorStore } from '@/stores/error.js'
import { useApi } from '@/composables/useApi.js'

const base = import.meta.env.BASE_URL || '/'

function response({ status = 200, body = null, headers = {} } = {}) {
  const all = { ...(body == null ? {} : { 'content-type': 'application/json' }), ...headers }
  return {
    ok: status < 400, status,
    headers: { get: (k) => all[String(k).toLowerCase()] ?? null },
    json: () => Promise.resolve(body),
    text: () => Promise.resolve(body == null ? '' : JSON.stringify(body)),
  }
}

/** Route the fetch calls: `routes` maps "METHOD url" to a response or a function returning one. */
function routeFetch(routes) {
  globalThis.fetch = vi.fn((url, opts = {}) => {
    const r = routes[`${opts.method || 'GET'} ${url}`]
    return Promise.resolve(typeof r === 'function' ? r(opts) : (r || response({ status: 404 })))
  })
}

const STATE = { user: 'alice', by: 'admin', expires: 1_900_000_000_000, remaining: 600_000, restrictedMethods: ['DELETE'] }

function admin() {
  const auth = useAuthStore()
  auth.session = { userName: 'admin', roles: ['ADMIN'], admin: true }
  return auth
}

describe('useRunAsStore', () => {
  let assign
  beforeEach(() => {
    setActivePinia(createPinia())
    sessionStorage.clear()
    assign = vi.fn()
    Object.defineProperty(window, 'location', {
      configurable: true, writable: true, value: { ...window.location, assign, href: '' },
    })
  })
  afterEach(() => {
    useRunAsStore().dispose()
    vi.useRealTimers()
  })

  it('init restores the active run-as of the session, without the policy', async () => {
    routeFetch({ [`GET ${RUN_AS_URL}`]: response({ body: STATE }) })
    admin()
    const store = useRunAsStore()
    const before = Date.now()
    await store.init()
    expect(store.active.user).toBe('alice')
    expect(store.active.by).toBe('admin')
    expect(store.active.restrictedMethods).toEqual(['DELETE'])
    expect(store.active.deadline).toBeGreaterThanOrEqual(before + 600_000)
    expect(store.remaining).toBeGreaterThan(590_000)
    expect(store.available).toBe(false)
    expect(globalThis.fetch).not.toHaveBeenCalledWith(RUN_AS_POLICY_URL, expect.anything())
  })

  it('init loads the policy of an administrator without run-as', async () => {
    routeFetch({
      [`GET ${RUN_AS_URL}`]: response({ status: 204 }),
      [`GET ${RUN_AS_POLICY_URL}`]: response({ body: { maxMinutes: 20, durations: [5, 10, 20], restrictedMethods: [] } }),
    })
    admin()
    const store = useRunAsStore()
    await store.init()
    expect(store.active).toBeNull()
    expect(store.policy.durations).toEqual([5, 10, 20])
    expect(store.available).toBe(true)
  })

  it('a disabled policy offers nothing', async () => {
    routeFetch({
      [`GET ${RUN_AS_URL}`]: response({ status: 204 }),
      [`GET ${RUN_AS_POLICY_URL}`]: response({ body: { maxMinutes: 0, durations: [], restrictedMethods: [] } }),
    })
    admin()
    const store = useRunAsStore()
    await store.init()
    expect(store.available).toBe(false)
  })

  it('a user who is not an administrator never asks for the policy', async () => {
    routeFetch({ [`GET ${RUN_AS_URL}`]: response({ status: 204 }) })
    const store = useRunAsStore()
    await store.init()
    expect(store.policy).toBeNull()
    expect(globalThis.fetch).toHaveBeenCalledTimes(1)
  })

  it('start asks the UI, then reloads the application as the user', async () => {
    routeFetch({ [`POST ${RUN_AS_URL}`]: response({ body: STATE }) })
    const store = useRunAsStore()
    expect(await store.start('alice', 10)).toBe(true)
    const [, opts] = globalThis.fetch.mock.calls[0]
    expect(JSON.parse(opts.body)).toEqual({ user: 'alice', minutes: 10 })
    expect(opts.headers['Content-Type']).toBe('application/json')
    expect(JSON.parse(sessionStorage.getItem(NOTICE_KEY))).toEqual({ notice: 'started', user: 'alice' })
    expect(assign).toHaveBeenCalledWith(base)
  })

  it('a refused start keeps the administrator view', async () => {
    routeFetch({ [`POST ${RUN_AS_URL}`]: response({ status: 400, body: { errors: { user: [{ rule: 'unknown-id' }] } } }) })
    const store = useRunAsStore()
    expect(await store.start('bob', 10)).toBe(false)
    expect(assign).not.toHaveBeenCalled()
    expect(sessionStorage.getItem(NOTICE_KEY)).toBeNull()
  })

  it('stop ends the run-as and reloads the administrator view', async () => {
    routeFetch({ [`GET ${RUN_AS_URL}`]: response({ body: STATE }), [`DELETE ${RUN_AS_URL}`]: response({ status: 204 }) })
    const store = useRunAsStore()
    await store.init()
    await store.stop()
    expect(globalThis.fetch).toHaveBeenCalledWith(RUN_AS_URL, expect.objectContaining({ method: 'DELETE' }))
    expect(JSON.parse(sessionStorage.getItem(NOTICE_KEY))).toEqual({ notice: 'stopped', user: 'alice' })
    expect(assign).toHaveBeenCalledWith(base)
  })

  it('the notice left before the reload becomes a toast', async () => {
    routeFetch({ [`GET ${RUN_AS_URL}`]: response({ body: STATE }) })
    sessionStorage.setItem(NOTICE_KEY, JSON.stringify({ notice: 'started', user: 'alice' }))
    const store = useRunAsStore()
    await store.init()
    const errors = useErrorStore().errors
    expect(errors).toHaveLength(1)
    expect(errors[0].severity).toBe('info')
    expect(errors[0].title).toContain('alice')
    expect(sessionStorage.getItem(NOTICE_KEY)).toBeNull()
  })

  it('stopped and expired notices', async () => {
    routeFetch({ [`GET ${RUN_AS_URL}`]: response({ status: 204 }) })
    sessionStorage.setItem(NOTICE_KEY, JSON.stringify({ notice: 'expired', user: 'alice' }))
    await useRunAsStore().init()
    expect(useErrorStore().errors[0].severity).toBe('warning')
    expect(useErrorStore().errors[0].message).toContain('alice')

    setActivePinia(createPinia())
    sessionStorage.setItem(NOTICE_KEY, JSON.stringify({ notice: 'stopped', user: 'alice' }))
    await useRunAsStore().init()
    expect(useErrorStore().errors[0].severity).toBe('info')

    setActivePinia(createPinia())
    sessionStorage.setItem(NOTICE_KEY, '{broken')
    await useRunAsStore().init()
    expect(useErrorStore().errors).toHaveLength(0)
  })

  it('warns one minute before the end, then reloads the administrator view at the end', async () => {
    vi.useFakeTimers()
    let state = { ...STATE, remaining: 61_000 }
    routeFetch({ [`GET ${RUN_AS_URL}`]: () => (state ? response({ body: state }) : response({ status: 204 })) })
    const store = useRunAsStore()
    await store.init()
    await vi.advanceTimersByTimeAsync(1_500)
    expect(useErrorStore().errors.filter((e) => e.severity === 'warning')).toHaveLength(1)
    await vi.advanceTimersByTimeAsync(5_000)
    expect(useErrorStore().errors.filter((e) => e.severity === 'warning')).toHaveLength(1)
    state = null
    await vi.advanceTimersByTimeAsync(60_000)
    expect(JSON.parse(sessionStorage.getItem(NOTICE_KEY))).toEqual({ notice: 'expired', user: 'alice' })
    expect(assign).toHaveBeenCalledWith(base)
  })

  it('at the end, a run-as the UI still holds continues', async () => {
    vi.useFakeTimers()
    routeFetch({ [`GET ${RUN_AS_URL}`]: response({ body: { ...STATE, remaining: 1_000 } }) })
    const store = useRunAsStore()
    await store.init()
    await vi.advanceTimersByTimeAsync(1_500)
    expect(assign).not.toHaveBeenCalled()
    expect(store.active.user).toBe('alice')
  })

  it('a run-as started in another tab reloads this one', async () => {
    let state = null
    routeFetch({ [`GET ${RUN_AS_URL}`]: () => (state ? response({ body: state }) : response({ status: 204 })) })
    const store = useRunAsStore()
    await store.init()
    state = STATE
    await store.observe(response({ headers: { 'x-ligoj-run-as': String(STATE.expires) } }), 'rest/project')
    expect(JSON.parse(sessionStorage.getItem(NOTICE_KEY))).toEqual({ notice: 'started', user: 'alice' })
    expect(assign).toHaveBeenCalledWith(base)
  })

  it('a run-as stopped in another tab reloads this one', async () => {
    let state = STATE
    routeFetch({ [`GET ${RUN_AS_URL}`]: () => (state ? response({ body: state }) : response({ status: 204 })) })
    const store = useRunAsStore()
    await store.init()
    await store.observe(response({ headers: { 'x-ligoj-run-as': String(STATE.expires) } }), 'rest/project')
    expect(assign).not.toHaveBeenCalled()
    state = null
    await store.observe(response(), 'rest/project')
    expect(JSON.parse(sessionStorage.getItem(NOTICE_KEY))).toEqual({ notice: 'stopped', user: 'alice' })
    expect(assign).toHaveBeenCalledWith(base)
  })

  it('observes the API answers only, once initialized', async () => {
    routeFetch({ [`GET ${RUN_AS_URL}`]: response({ status: 204 }) })
    const store = useRunAsStore()
    const signal = response({ headers: { 'x-ligoj-run-as': '1' } })
    await store.observe(signal, 'rest/project')
    expect(globalThis.fetch).not.toHaveBeenCalled()
    await store.init()
    await store.observe(signal, RUN_AS_URL)
    await store.observe(signal, 'main/plugin.js')
    await store.observe(signal, 'https://elsewhere/rest/x')
    expect(globalThis.fetch).toHaveBeenCalledTimes(1)
  })

  it('a restricted method is not allowed during the run-as, even for an administrator', async () => {
    routeFetch({ [`GET ${RUN_AS_URL}`]: response({ body: STATE }) })
    const auth = admin()
    expect(auth.isAllowedApi('rest/project/1', 'DELETE')).toBe(true)
    const store = useRunAsStore()
    await store.init()
    expect(store.isRestricted('delete')).toBe(true)
    expect(store.isRestricted('GET')).toBe(false)
    expect(auth.isAllowedApi('rest/project/1', 'DELETE')).toBe(false)
    expect(auth.isAllowedApi('rest/project/1', 'delete')).toBe(false)
    expect(auth.isAllowedApi('rest/project/1', 'GET')).toBe(true)
    expect(auth.isAllowedApi('rest/project/1')).toBe(true)
  })

  it('suggests the users of the identity plug-in, when there is one', async () => {
    routeFetch({
      'GET rest/service/id/user?search[value]=al%20i&rows=10&page=1': response({ body: { data: [
        { id: 'alice', firstName: 'Alice', lastName: 'Doe' }, { id: 'alix' }] } }),
      'GET rest/service/id/user?search[value]=bo&rows=10&page=1': response({ status: 404 }),
    })
    const store = useRunAsStore()
    expect(await store.searchUsers('al i')).toEqual([
      { value: 'alice', title: 'Alice Doe (alice)' }, { value: 'alix', title: 'alix' }])
    expect(await store.searchUsers('bo')).toEqual([])
    expect(globalThis.fetch).toHaveBeenCalledTimes(2)
    expect(useErrorStore().errors).toHaveLength(0)
  })

  it('suggests the first users before any typing, then searches from the first character', async () => {
    routeFetch({
      'GET rest/service/id/user?search[value]=&rows=10&page=1': response({ body: { data: [{ id: 'alice' }, { id: 'bob' }] } }),
      'GET rest/service/id/user?search[value]=b&rows=10&page=1': response({ body: { data: [{ id: 'bob' }] } }),
    })
    const store = useRunAsStore()
    expect(await store.searchUsers(null)).toEqual([{ value: 'alice', title: 'alice' }, { value: 'bob', title: 'bob' }])
    expect(await store.searchUsers('  ')).toHaveLength(2)
    expect(await store.searchUsers(' b ')).toEqual([{ value: 'bob', title: 'bob' }])
  })

  it('a network failure keeps the known state, and ends a run-as whose time is over', async () => {
    vi.useFakeTimers()
    let fail = true
    globalThis.fetch = vi.fn(() => (fail ? Promise.reject(new TypeError('network')) : Promise.resolve(response({ body: { ...STATE, remaining: 1_000 } }))))
    const store = useRunAsStore()
    await store.init()
    expect(store.active).toBeNull()
    expect(store.initialized).toBe(true)
    fail = false
    await store.load()
    expect(store.active.user).toBe('alice')
    fail = true
    await vi.advanceTimersByTimeAsync(1_500)
    expect(JSON.parse(sessionStorage.getItem(NOTICE_KEY))).toEqual({ notice: 'expired', user: 'alice' })
    expect(assign).toHaveBeenCalledWith(base)
  })

  it('tells the UI which run-as this tab shows, once known, so that a stale tab is refused', async () => {
    let state = STATE
    routeFetch({
      [`GET ${RUN_AS_URL}`]: () => (state ? response({ body: state }) : response({ status: 204 })),
      'GET rest/project': response({ status: 204, headers: { 'x-ligoj-run-as': String(STATE.expires) } }),
    })
    const expected = () => globalThis.fetch.mock.calls.at(-1)[1].headers['X-Ligoj-Run-As-Expect']
    const store = useRunAsStore()
    await useApi().get('rest/project')
    expect(expected()).toBeUndefined()
    await store.init()
    await useApi().get('rest/project')
    expect(expected()).toBe(String(STATE.expires))
    state = null
    await store.load()
    await useApi().get('rest/project', { silent: true })
    expect(expected()).toBe('none')
    store.dispose()
    await useApi().get('rest/project', { silent: true })
    expect(expected()).toBeUndefined()
  })

  it('an answer without the run-as header keeps an unchanged run-as, such as during an API outage', async () => {
    routeFetch({ [`GET ${RUN_AS_URL}`]: response({ body: STATE }) })
    const store = useRunAsStore()
    await store.init()
    await store.observe(response({ status: 503, body: { code: 'business-down' } }), 'rest/project')
    expect(assign).not.toHaveBeenCalled()
    expect(store.active.user).toBe('alice')
  })

  it('a run-as over, seen through an API answer, ends with the over notice', async () => {
    let state = { ...STATE, remaining: 1_000 }
    routeFetch({ [`GET ${RUN_AS_URL}`]: () => (state ? response({ body: state }) : response({ status: 204 })) })
    const store = useRunAsStore()
    await store.init()
    state = null
    await store.observe(response({ status: 409, body: { code: 'run-as-changed' } }), 'rest/project')
    expect(JSON.parse(sessionStorage.getItem(NOTICE_KEY))).toEqual({ notice: 'expired', user: 'alice' })
  })
})
