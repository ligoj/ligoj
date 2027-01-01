import { mount, flushPromises } from '@vue/test-utils'
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest'
import { setActivePinia, createPinia } from 'pinia'
import { createVuetify } from 'vuetify'
import * as components from 'vuetify/components'
import * as directives from 'vuetify/directives'
import RunAsDialog from '@/components/RunAsDialog.vue'
import { useRunAsStore } from '@/stores/runAs.js'

// The dialog starting a browser run-as: user, duration among the policy ones,
// and the restricted API methods notice.
const UserField = {
  props: ['modelValue', 'items', 'loading', 'noFilter', 'hideNoData', 'noDataText'],
  emits: ['update:modelValue', 'update:search'],
  template: '<input class="user-field" :value="modelValue" @input="$emit(\'update:search\', $event.target.value); $emit(\'update:modelValue\', $event.target.value)" />',
}

function render(policy, users = []) {
  const store = useRunAsStore()
  store.policy = policy
  store.searchUsers = vi.fn().mockResolvedValue(users)
  const vuetify = createVuetify({ components, directives })
  return mount(RunAsDialog, {
    props: { modelValue: true },
    attachTo: document.body,
    global: { plugins: [vuetify], stubs: { LigojCombobox: UserField } },
  })
}

const POLICY = { maxMinutes: 20, durations: [5, 10, 20], restrictedMethods: ['DELETE'] }
const ALICE = { value: 'alice', title: 'Alice Doe (alice)' }

function type(text) {
  const input = document.querySelector('.user-field')
  input.value = text
  input.dispatchEvent(new Event('input'))
}

function deferred() {
  let resolve
  const promise = new Promise((r) => { resolve = r })
  return { promise, resolve }
}

describe('<RunAsDialog />', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    document.body.innerHTML = ''
  })
  afterEach(() => { vi.useRealTimers() })

  it('lists the first users as soon as it opens, before any typing', async () => {
    const w = render(POLICY, [ALICE])
    await flushPromises()
    expect(useRunAsStore().searchUsers).toHaveBeenCalledWith('')
    const field = w.findComponent(UserField)
    expect(field.props('items')).toEqual([ALICE])
    // The server already filtered them: the field shows them all
    expect(field.props('noFilter')).toBe(true)
    w.unmount()
  })

  it('suggests nobody when the search fails', async () => {
    const w = render(POLICY, [ALICE])
    await flushPromises()
    const field = w.findComponent(UserField)
    expect(field.props('items')).toEqual([ALICE])
    const failed = vi.fn().mockRejectedValue(new TypeError('Failed to fetch'))
    useRunAsStore().searchUsers = failed
    await w.setProps({ modelValue: false })
    await w.setProps({ modelValue: true })
    await flushPromises()
    expect(failed).toHaveBeenCalledWith('')
    expect(field.props('items')).toEqual([])
    expect(field.props('loading')).toBe(false)
    w.unmount()
  })

  it('searches from the first typed character, once the typing pauses, and keeps the latest answer only', async () => {
    vi.useFakeTimers()
    const w = render(POLICY)
    const store = useRunAsStore()
    await flushPromises()
    const late = deferred()
    store.searchUsers = vi.fn((q) => (q === 'a' ? late.promise : Promise.resolve([ALICE])))
    type('a')
    await vi.advanceTimersByTimeAsync(300)
    type('al')
    type('ali')
    await vi.advanceTimersByTimeAsync(300)
    expect(store.searchUsers.mock.calls.map(([q]) => q)).toEqual(['a', 'ali'])
    late.resolve([{ value: 'bob', title: 'bob' }])
    await flushPromises()
    expect(w.findComponent(UserField).props('items')).toEqual([ALICE])
    w.unmount()
  })

  it('tells when no user matches, once the search is over', async () => {
    vi.useFakeTimers()
    const w = render(POLICY)
    const store = useRunAsStore()
    await flushPromises()
    const field = w.findComponent(UserField)
    expect(field.props('noDataText')).toBe('No user found')
    expect(field.props('hideNoData')).toBe(false)
    const pending = deferred()
    store.searchUsers = vi.fn(() => pending.promise)
    type('zz')
    await vi.advanceTimersByTimeAsync(300)
    expect(field.props('loading')).toBe(true)
    expect(field.props('hideNoData')).toBe(true)
    pending.resolve([])
    await flushPromises()
    expect(field.props('loading')).toBe(false)
    expect(field.props('hideNoData')).toBe(false)
    w.unmount()
  })

  it('a picked user is not searched again', async () => {
    vi.useFakeTimers()
    const w = render(POLICY, [ALICE])
    const store = useRunAsStore()
    await flushPromises()
    store.searchUsers.mockClear()
    // Picking a suggestion shows its title in the field
    w.findComponent(UserField).vm.$emit('update:modelValue', 'alice')
    w.findComponent(UserField).vm.$emit('update:search', ALICE.title)
    await vi.advanceTimersByTimeAsync(300)
    expect(store.searchUsers).not.toHaveBeenCalled()
    expect(document.querySelector('.run-as-start').disabled).toBe(false)
    w.unmount()
  })

  it('offers the policy durations, the shortest first selected', async () => {
    render(POLICY)
    await flushPromises()
    const options = [...document.querySelectorAll('.run-as-duration button')]
    expect(options.map((o) => o.textContent.trim())).toEqual(['5 min', '10 min', '20 min'])
    expect(options[0].classList.contains('on')).toBe(true)
  })

  it('tells the restricted API methods, or that none is', async () => {
    render(POLICY)
    await flushPromises()
    expect(document.querySelector('.run-as-restricted').textContent).toContain('DELETE')
    document.body.innerHTML = ''
    render({ ...POLICY, restrictedMethods: [] })
    await flushPromises()
    expect(document.querySelector('.run-as-restricted').textContent).toContain('No API method is restricted')
  })

  it('starts the run-as of the typed user for the chosen duration', async () => {
    vi.useFakeTimers()
    const w = render(POLICY, [ALICE])
    const store = useRunAsStore()
    store.start = vi.fn().mockResolvedValue(true)
    await flushPromises()
    const start = () => document.querySelector('.run-as-start')
    expect(start().disabled).toBe(true)
    type('alic')
    await vi.advanceTimersByTimeAsync(300)
    expect(store.searchUsers).toHaveBeenCalledWith('alic')
    type('alice')
    document.querySelectorAll('.run-as-duration button')[1].click()
    await flushPromises()
    expect(start().disabled).toBe(false)
    start().click()
    await flushPromises()
    expect(store.start).toHaveBeenCalledWith('alice', 10)
    w.unmount()
  })

  it('a refused start keeps the dialog open', async () => {
    const w = render(POLICY)
    const store = useRunAsStore()
    store.start = vi.fn().mockResolvedValue(false)
    await flushPromises()
    type('bob')
    await flushPromises()
    document.querySelector('.run-as-start').click()
    await flushPromises()
    expect(store.start).toHaveBeenCalledWith('bob', 5)
    expect(w.emitted('update:modelValue')).toBeUndefined()
    w.unmount()
  })
})
