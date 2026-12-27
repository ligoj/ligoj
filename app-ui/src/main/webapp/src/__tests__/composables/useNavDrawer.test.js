import { describe, it, expect, afterEach, vi } from 'vitest'
import { effectScope } from 'vue'
import { useNavDrawer, NARROW_QUERY } from '@/composables/useNavDrawer.js'

// A controllable matchMedia: `narrow` drives `matches`, `fire()` notifies the listeners like a window resize.
function media(narrow) {
  const listeners = new Set()
  const mql = {
    get matches() { return narrow },
    addEventListener: (_type, fn) => listeners.add(fn),
    removeEventListener: (_type, fn) => listeners.delete(fn),
  }
  window.matchMedia = vi.fn(() => mql)
  return { listeners, set: (value) => { narrow = value; listeners.forEach((fn) => fn({ matches: value })) } }
}

function inScope(fn) {
  const scope = effectScope()
  const result = scope.run(fn)
  return { result, stop: () => scope.stop() }
}

describe('useNavDrawer()', () => {
  const original = window.matchMedia
  afterEach(() => { window.matchMedia = original })

  it('queries the same breakpoint as the shell CSS', () => {
    media(false)
    inScope(() => useNavDrawer()).stop()
    expect(window.matchMedia).toHaveBeenCalledWith(NARROW_QUERY)
    expect(NARROW_QUERY).toBe('(max-width: 900px)')
  })

  it('collapses and expands the pinned sidebar on a wide window', () => {
    media(false)
    const { result: nav, stop } = inScope(() => useNavDrawer())
    expect(nav.narrow.value).toBe(false)
    nav.toggle()
    expect(nav.collapsed.value).toBe(true)
    expect(nav.open.value).toBe(false)
    nav.toggle()
    expect(nav.collapsed.value).toBe(false)
    stop()
  })

  it('opens and closes the drawer on a narrow window, leaving the wide state alone', () => {
    media(true)
    const { result: nav, stop } = inScope(() => useNavDrawer())
    expect(nav.narrow.value).toBe(true)
    expect(nav.open.value).toBe(false)
    nav.toggle()
    expect(nav.open.value).toBe(true)
    expect(nav.collapsed.value).toBe(false)
    nav.close()
    expect(nav.open.value).toBe(false)
    stop()
  })

  it('closes the drawer when the window becomes wide', () => {
    const m = media(true)
    const { result: nav, stop } = inScope(() => useNavDrawer())
    nav.toggle()
    m.set(false)
    expect(nav.narrow.value).toBe(false)
    expect(nav.open.value).toBe(false)
    stop()
  })

  it('closes the open drawer on Escape, and only on Escape', () => {
    media(true)
    const { result: nav, stop } = inScope(() => useNavDrawer())
    nav.toggle()
    window.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }))
    expect(nav.open.value).toBe(true)
    window.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }))
    expect(nav.open.value).toBe(false)
    stop()
  })

  it('stops listening to the keyboard when its scope ends', () => {
    media(true)
    const remove = vi.spyOn(window, 'removeEventListener')
    inScope(() => useNavDrawer()).stop()
    expect(remove).toHaveBeenCalledWith('keydown', expect.any(Function))
    remove.mockRestore()
  })

  it('stops listening when its scope ends', () => {
    const m = media(false)
    const { stop } = inScope(() => useNavDrawer())
    expect(m.listeners.size).toBe(1)
    stop()
    expect(m.listeners.size).toBe(0)
  })

  it('works without matchMedia, as a wide window', () => {
    window.matchMedia = undefined
    const { result: nav, stop } = inScope(() => useNavDrawer())
    expect(nav.narrow.value).toBe(false)
    nav.toggle()
    expect(nav.collapsed.value).toBe(true)
    stop()
  })
})
