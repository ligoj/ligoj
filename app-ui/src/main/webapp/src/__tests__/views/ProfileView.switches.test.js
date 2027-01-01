import { mount } from '@vue/test-utils'
import { describe, it, expect, beforeEach } from 'vitest'
import { setActivePinia, createPinia } from 'pinia'
import { createVuetify } from 'vuetify'
import * as components from 'vuetify/components'
import * as directives from 'vuetify/directives'
import ProfileView from '@/views/ProfileView.vue'
import { useAuthStore } from '@/stores/auth.js'

// The preference switches are buttons: reached and toggled with the keyboard, and named by their label.
describe('ProfileView preference switches', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    localStorage.clear()
    // The MFA status the view loads on mount: none here
    globalThis.fetch.mockResolvedValue({ ok: false, status: 404, headers: new Headers(), json: async () => ({}), text: async () => '' })
  })

  it('are named buttons, telling their state', async () => {
    useAuthStore().session = { userName: 'junit', admin: true }
    const vuetify = createVuetify({ components, directives })
    const w = mount(ProfileView, { global: { plugins: [vuetify], stubs: { 'v-tooltip': true, RouterLink: true, ApiVerifyDialog: true } } })
    const switches = w.findAll('[role="switch"]')
    expect(switches.map((s) => [s.element.tagName, s.attributes('type'), s.attributes('aria-label')])).toEqual([
      ['BUTTON', 'button', 'Skip leave confirmation'],
      ['BUTTON', 'button', 'Compact mode'],
      ['BUTTON', 'button', 'Reduce motion'],
      ['BUTTON', 'button', 'Demo mode'],
    ])
    for (const s of switches) {
      const before = s.attributes('aria-checked')
      await s.trigger('click')
      expect(s.attributes('aria-checked')).toBe(before === 'true' ? 'false' : 'true')
      await s.trigger('click')
      expect(s.attributes('aria-checked')).toBe(before)
    }
  })
})
