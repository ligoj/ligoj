import { describe, it, expect, beforeEach, afterEach } from 'vitest'
import { mount } from '@vue/test-utils'
import { nodeIcon } from '@/components/NodeIcon.vue'
import NodeIcon from '@/components/NodeIcon.vue'
import { setActivePinia, createPinia } from 'pinia'
import { createVuetify } from 'vuetify'
import * as components from 'vuetify/components'
import { useAuthStore } from '@/stores/auth.js'

const vuetify = createVuetify({ components })
// The rich tooltip of the placeholder: never a native title
const placeholderTip = (w) => w.findComponent({ name: 'LjTip' }).props()
const MISSING_TIP = { title: 'Plugin unavailable', text: 'Its plug-in is disabled, removed or unavailable.' }

/**
 * The helper returns VNode shapes; for assertions we mount it inside a
 * tiny render-function host so we can inspect the rendered DOM.
 */
function renderHost(node) {
  return mount({
    props: { n: { type: [Object, String], default: null } },
    render() { return nodeIcon(this.n) },
  }, { props: { n: node }, global: { plugins: [vuetify] } })
}

describe('nodeIcon() for an unavailable plug-in', () => {
  // A fresh store per test and none left behind: the other suites render without any session
  beforeEach(() => { setActivePinia(createPinia()) })
  afterEach(() => { setActivePinia(createPinia()) })

  it('requests no icon file when the node is disabled: inline placeholder, never a network URL', () => {
    const w = renderHost({ id: 'service:scm:gitlab:local', enabled: false, refined: { id: 'service:scm:gitlab', uiClasses: 'fab fa-gitlab' } })
    const img = w.find('img')
    expect(img.attributes('src').startsWith('data:image/svg+xml')).toBe(true)
    expect(img.classes()).toContain('missing')
    expect(img.attributes('title')).toBeUndefined()
    expect(img.attributes('alt')).toBe('Plugin unavailable')
    expect(placeholderTip(w)).toMatchObject(MISSING_TIP)
  })

  it('treats a tool absent from the session plug-ins as unavailable, and a listed one as available', () => {
    setActivePinia(createPinia())
    useAuthStore().session = { applicationSettings: { plugins: ['service:build', 'service:build:jenkins'] } }
    expect(renderHost('service:prov:azure:local').find('img').attributes('src').startsWith('data:')).toBe(true)
    expect(renderHost('service:build:jenkins:local').find('img').attributes('src')).toMatch(/main\/service\/build\/jenkins\/img\/jenkins\.svg$/)
  })
})

describe('nodeIcon()', () => {
  it('renders the tool icon FILE (svg-first) for a 3+ fragment node, ignoring uiClasses', () => {
    // uiClasses is present but must be ignored — the icon file wins for tools.
    const w = renderHost({ id: 'service:scm:git', uiClasses: 'mdi-git' })
    expect(w.find('i').exists()).toBe(false)
    const img = w.find('img')
    expect(img.exists()).toBe(true)
    expect(img.attributes('src')).toMatch(/main\/service\/scm\/git\/img\/git\.svg$/)
  })

  it('renders an instance node with its tool icon file', () => {
    const w = renderHost({ id: 'service:scm:git:server-1' })
    const img = w.find('img')
    expect(img.exists()).toBe(true)
    expect(img.attributes('src')).toMatch(/main\/service\/scm\/git\/img\/git\.svg$/)
  })

  it('falls back to .png on svg load error, then to the explicit placeholder', async () => {
    const w = renderHost({ id: 'service:scm:git:server-1' })
    expect(w.findComponent({ name: 'LjTip' }).exists()).toBe(false)
    await w.find('img').trigger('error') // svg missing → swap to .png
    expect(w.find('img').attributes('src')).toMatch(/main\/service\/scm\/git\/img\/git\.png$/)
    await w.find('img').trigger('error') // png missing too → explicit inline placeholder, never a broken image
    const img = w.find('img')
    expect(img.attributes('src')).toMatch(/^data:image\/svg\+xml,/)
    expect(img.classes()).toContain('missing')
    expect(img.attributes('title')).toBeUndefined()
    expect(placeholderTip(w)).toMatchObject(MISSING_TIP)
    await img.trigger('error') // placeholder is terminal: no further mutation
    expect(w.find('img').attributes('src')).toMatch(/^data:image\/svg\+xml,/)
  })

  it('renders an explicit mdi-* uiClasses for a service-level node', () => {
    const w = renderHost({ id: 'service:id', uiClasses: 'mdi-account-group' })
    const i = w.find('i')
    expect(i.classes()).toContain('mdi')
    expect(i.classes()).toContain('mdi-account-group')
    expect(i.classes()).toContain('fa-fw')
  })

  it('maps a legacy fa-* uiClasses to mdi for a service-level node', () => {
    const w = renderHost({ id: 'service:id', uiClasses: 'far fa-id-badge' })
    expect(w.find('i').classes()).toContain('mdi-badge-account-outline')
  })

  it('renders a "$Foo" uiClasses as a text badge (service-level)', () => {
    const w = renderHost({ id: 'service:foo', uiClasses: '$F1' })
    const span = w.find('.icon-text')
    expect(span.exists()).toBe(true)
    expect(span.text()).toBe('F1')
  })

  it('falls back to a wrench for a short id with no uiClasses', () => {
    const w = renderHost({ id: 'service:scm' })
    expect(w.find('i').classes()).toContain('mdi-wrench')
  })

  it('handles a string node (id only) just like an object with that id', () => {
    const w = renderHost('service:scm')
    expect(w.find('i').classes()).toContain('mdi-wrench')
  })
})

describe('<NodeIcon /> component', () => {
  it('renders uiClasses for a service-level node', () => {
    const w = mount(NodeIcon, { props: { node: { id: 'service:id', uiClasses: 'mdi-account' } } })
    expect(w.find('i').classes()).toContain('mdi-account')
  })

  it('reacts to prop changes', async () => {
    const w = mount(NodeIcon, { props: { node: { id: 'service:scm', uiClasses: '' } } })
    expect(w.find('i').classes()).toContain('mdi-wrench')
    await w.setProps({ node: { id: 'service:bt:jira:i1', uiClasses: 'mdi-jira' } })
    // Tool/instance nodes render the icon FILE now, not the uiClasses font.
    const img = w.find('img')
    expect(img.exists()).toBe(true)
    expect(img.attributes('src')).toMatch(/main\/service\/bt\/jira\/img\/jira\.svg$/)
  })
})
