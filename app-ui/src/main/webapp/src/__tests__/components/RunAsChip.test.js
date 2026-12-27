import { mount } from '@vue/test-utils'
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest'
import { setActivePinia, createPinia } from 'pinia'
import { createVuetify } from 'vuetify'
import * as components from 'vuetify/components'
import * as directives from 'vuetify/directives'
import RunAsChip from '@/components/RunAsChip.vue'
import { useRunAsStore } from '@/stores/runAs.js'

// The app-bar run-as chip: the user and the countdown while acting as another user.
function render() {
  const vuetify = createVuetify({ components, directives })
  return mount(RunAsChip, {
    global: {
      plugins: [vuetify],
      stubs: { 'v-tooltip': { template: '<span class="tip"><slot /></span>' }, RunAsDialog: true },
    },
  })
}

function activate(store, remaining, restrictedMethods = ['DELETE', 'PUT']) {
  store.now = 1_000_000
  store.active = { user: 'alice', by: 'admin', expires: 9, deadline: 1_000_000 + remaining, restrictedMethods }
}

describe('<RunAsChip />', () => {
  beforeEach(() => { setActivePinia(createPinia()) })
  afterEach(() => { useRunAsStore().dispose() })

  it('renders nothing without run-as to start or to show', () => {
    const w = render()
    expect(w.find('.run-as-chip').exists()).toBe(false)
    expect(w.find('.run-as-open').exists()).toBe(false)
  })

  it('an available run-as has no entry in the app bar: it starts from the profile', () => {
    useRunAsStore().policy = { maxMinutes: 20, durations: [5, 10, 20], restrictedMethods: [] }
    const w = render()
    expect(w.find('.run-as-open').exists()).toBe(false)
    expect(w.findComponent({ name: 'RunAsDialog' }).exists()).toBe(false)
    expect(w.text()).toBe('')
  })

  it('an active run-as shows the user, the countdown and the restrictions', () => {
    activate(useRunAsStore(), 9 * 60_000 + 5_000)
    const w = render()
    const chip = w.find('.run-as-chip')
    expect(chip.text()).toContain('alice')
    expect(chip.text()).toContain('9:05')
    expect(chip.classes()).not.toContain('urgent')
    const tip = w.find('.tip').text()
    expect(tip).toContain('Acting as alice')
    expect(tip).toContain('Started by admin')
    expect(tip).toContain('DELETE, PUT')
    expect(w.find('.run-as-open').exists()).toBe(false)
  })

  it('the last minute is urgent, and an unrestricted run-as says so', () => {
    activate(useRunAsStore(), 42_000, [])
    const w = render()
    expect(w.find('.run-as-chip').text()).toContain('0:42')
    expect(w.find('.run-as-chip').classes()).toContain('urgent')
    expect(w.find('.tip').text()).toContain('No API method is restricted')
  })

  it('closing the chip stops the run-as', async () => {
    const store = useRunAsStore()
    activate(store, 60_000 * 5)
    store.stop = vi.fn()
    const w = render()
    await w.find('.run-as-chip .v-chip__close').trigger('click')
    expect(store.stop).toHaveBeenCalled()
  })
})
