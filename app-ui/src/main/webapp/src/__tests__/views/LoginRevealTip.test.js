import { mount, flushPromises } from '@vue/test-utils'
import { describe, it, expect, beforeEach } from 'vitest'
import LoginApp from '@/LoginApp.vue'
import LoginApiKeyApp from '@/LoginApiKeyApp.vue'

// The reveal toggles of the login pages: no Vuetify there, so the rich tooltip is a CSS one, localized by the page
// dictionary and linked to the button as its description.
async function toggleOf(component) {
  const w = mount(component, { attachTo: document.body })
  await flushPromises()
  return { w, button: w.find('button.toggle') }
}

function tipOf(w, button) {
  const tip = w.find('.toggle-tip')
  const description = w.find(`#${button.attributes('aria-describedby')}`)
  return { role: tip.attributes('role'), title: tip.find('b').text(), description: description.text() }
}

describe('login reveal toggles', () => {
  beforeEach(() => { globalThis.fetch.mockResolvedValue({ ok: false, status: 401, json: async () => ({}) }) })

  it('describe the password toggle, by state', async () => {
    const { w, button } = await toggleOf(LoginApp)
    expect(button.attributes('aria-label')).toBe('Show password')
    expect(tipOf(w, button)).toEqual({ role: 'tooltip', title: 'Show password', description: 'Reveal the typed password.' })
    await button.trigger('click')
    expect(button.attributes('aria-label')).toBe('Hide password')
    expect(tipOf(w, button)).toMatchObject({ title: 'Hide password', description: 'Mask the typed password again.' })
    w.unmount()
  })

  it('describe the API key toggle, by state', async () => {
    const { w, button } = await toggleOf(LoginApiKeyApp)
    expect(button.attributes('aria-label')).toBe('Show the key')
    expect(tipOf(w, button)).toEqual({ role: 'tooltip', title: 'Show the key', description: 'Reveal the typed API key.' })
    await button.trigger('click')
    expect(tipOf(w, button)).toMatchObject({ title: 'Hide the key', description: 'Mask the typed API key again.' })
    w.unmount()
  })
})
