import { mount } from '@vue/test-utils'
import { describe, it, expect, beforeEach } from 'vitest'
import { setActivePinia, createPinia } from 'pinia'
import { createVuetify } from 'vuetify'
import * as components from 'vuetify/components'
import * as directives from 'vuetify/directives'
import ProfileView from '@/views/ProfileView.vue'
import { useRunAsStore } from '@/stores/runAs.js'

// The browser run-as starts from the permissions card of the profile, for an administrator the policy allows.
const RunAsDialog = { name: 'RunAsDialog', props: ['modelValue'], template: '<div class="run-as-dialog" :data-open="modelValue" />' }

function render() {
  const vuetify = createVuetify({ components, directives })
  return mount(ProfileView, {
    global: {
      plugins: [vuetify],
      stubs: { 'v-tooltip': { template: '<span class="tip"><slot /></span>' }, RouterLink: true, ApiVerifyDialog: true, RunAsDialog },
    },
  })
}

const POLICY = { maxMinutes: 20, durations: [5, 10, 20], restrictedMethods: [] }

describe('ProfileView run-as', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    // The MFA status the view loads on mount: none here
    globalThis.fetch.mockResolvedValue({ ok: false, status: 404, headers: new Headers(), json: async () => ({}), text: async () => '' })
  })

  it('the permissions card opens the run-as dialog', async () => {
    useRunAsStore().policy = POLICY
    const w = render()
    const open = w.find('.pcard--perm .run-as-open')
    // A short label, the full one in a themed tooltip, never a native title
    expect(open.find('.v').text()).toBe('Run as')
    expect(open.find('.tip').text()).toBe('Run as another user')
    expect(open.attributes('title')).toBeUndefined()
    expect(w.find('.run-as-dialog').attributes('data-open')).toBe('false')
    await open.trigger('click')
    expect(w.find('.run-as-dialog').attributes('data-open')).toBe('true')
  })

  it('no run-as entry without a policy allowing it, nor while acting as another user', async () => {
    const store = useRunAsStore()
    const w = render()
    expect(w.find('.run-as-open').exists()).toBe(false)
    store.policy = { ...POLICY, maxMinutes: 0 }
    await w.vm.$nextTick()
    expect(w.find('.run-as-open').exists()).toBe(false)
    store.policy = POLICY
    store.active = { user: 'alice', by: 'admin', expires: 9, deadline: Date.now() + 60_000, restrictedMethods: [] }
    await w.vm.$nextTick()
    expect(w.find('.run-as-open').exists()).toBe(false)
    expect(w.find('.run-as-dialog').exists()).toBe(false)
  })
})
