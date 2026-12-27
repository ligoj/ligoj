/**
 * The application shell: the keyboard reaches the logo and the breadcrumb links, which are real links like the
 * sidebar entries (a plain click routes in place, a modified click opens a tab).
 */
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { createRouter, createMemoryHistory } from 'vue-router'
import { createVuetify } from 'vuetify'
import * as components from 'vuetify/components'
import * as directives from 'vuetify/directives'
import { createPinia, setActivePinia } from 'pinia'
import { useAuthStore } from '@/stores/auth.js'
import { useAppStore } from '@/stores/app.js'
import { useErrorStore } from '@/stores/error.js'
import registry from '@/plugins/registry.js'
import { themes } from '@/plugins/vuetify.js'

vi.mock('@/plugins/loader.js', () => ({ loadAllPlugins: vi.fn(), pluginIdFromKey: (key) => key.split(':')[1] }))

const vuetify = createVuetify({ components, directives })
const Blank = { template: '<div />' }

async function render(path = '/system/plugin', vuetifyPlugin = vuetify) {
  setActivePinia(createPinia())
  useAuthStore().session = { userName: 'jdoe', applicationSettings: { plugins: [] }, uiAuthorizations: ['.*'], apiAuthorizations: [] }
  const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/:p(.*)*', component: Blank }] })
  await router.push(path)
  const { default: App } = await import('@/App.vue')
  const wrapper = mount(App, { global: { plugins: [vuetifyPlugin, router] }, attachTo: document.body })
  await flushPromises()
  return { wrapper, router }
}

describe('application shell', () => {
  let wrapper
  beforeEach(() => { vi.stubGlobal('fetch', vi.fn(async () => new Response('null', { status: 200, headers: { 'content-type': 'application/json' } }))) })
  afterEach(() => { wrapper?.unmount(); document.body.innerHTML = ''; vi.unstubAllGlobals(); registry.remove('soon') })

  it('makes the logo a link to home: a plain click routes in place, a modified click is left to the browser', async () => {
    const r = await render()
    wrapper = r.wrapper
    const brand = wrapper.find('.brand')
    expect(brand.element.tagName).toBe('A')
    expect(brand.attributes('href')).toBe('#/')
    expect(brand.find('svg').attributes('aria-hidden')).toBe('true')

    const modified = new MouseEvent('click', { bubbles: true, cancelable: true, ctrlKey: true })
    brand.element.dispatchEvent(modified)
    expect(modified.defaultPrevented).toBe(false)

    const plain = new MouseEvent('click', { bubbles: true, cancelable: true, button: 0 })
    brand.element.dispatchEvent(plain)
    await flushPromises()
    expect(plain.defaultPrevented).toBe(true)
    expect(r.router.currentRoute.value.path).toBe('/')
  })

  it('draws the logo in one colour where its brand colours fade on the sidebar', async () => {
    const themed = (defaultTheme) => createVuetify({ components, directives, theme: { defaultTheme, themes } })
    wrapper = (await render('/', themed('solarizedLight'))).wrapper
    expect(wrapper.find('.brand-logo').classes()).toContain('mono')
    wrapper.unmount()
    wrapper = (await render('/', themed('ligojLight'))).wrapper
    expect(wrapper.find('.brand-logo').classes()).not.toContain('mono')
  })

  it('gives each breadcrumb link an address, and marks the current page', async () => {
    const r = await render()
    wrapper = r.wrapper
    useAppStore().setBreadcrumbs([{ title: 'System', to: '/system/information' }, { title: 'Plug-ins' }])
    await flushPromises()
    const link = wrapper.find('a.bc-chip.link')
    expect(link.attributes('href')).toBe('#/system/information')
    expect(wrapper.find('.bc-chip.cur').attributes('aria-current')).toBe('page')

    const plain = new MouseEvent('click', { bubbles: true, cancelable: true, button: 0 })
    link.element.dispatchEvent(plain)
    await flushPromises()
    expect(plain.defaultPrevented).toBe(true)
    expect(r.router.currentRoute.value.path).toBe('/system/information')
  })

  it('tells a menu entry without a page in the notification stack, the only one', async () => {
    registry.register('soon', {
      id: 'soon',
      install() {},
      feature(name) {
        if (name === 'renderNav') return [{ menu: 'nav.system', children: [{ id: 'soon', label: 'Reports', icon: 'mdi-chart-box' }] }]
        throw new Error(`no feature "${name}"`)
      },
    })
    const r = await render()
    wrapper = r.wrapper
    expect(wrapper.find('.toast').exists()).toBe(false)
    const entry = wrapper.findAll('a.sub-item').find((a) => a.text().includes('Reports'))
    await entry.trigger('click', { button: 0 })
    expect(useErrorStore().errors.map((e) => [e.severity, e.message])).toEqual([['info', 'This page is coming soon']])
    expect(r.router.currentRoute.value.path).toBe('/system/plugin')
  })
})
