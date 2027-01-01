import { mount, flushPromises } from '@vue/test-utils'
import { describe, it, expect } from 'vitest'
import LoginApp from '@/LoginApp.vue'

// The captcha field of the password recovery is named by its label, like the other fields.
describe('login captcha', () => {
  it('links the field to its label', async () => {
    globalThis.fetch.mockResolvedValue({ ok: false, status: 401, json: async () => ({}) })
    const w = mount(LoginApp, { attachTo: document.body })
    await flushPromises()
    await w.find('button.link').trigger('click')
    const labels = w.find('.captcha-field input').element.labels
    expect([...labels].map((l) => l.textContent)).toEqual([w.find('.captcha-field .label').text()])
    w.unmount()
  })
})
