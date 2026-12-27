/*
 * useNavDrawer — the state of the shell sidebar.
 *
 * On a wide window the sidebar is pinned: the Menu button collapses and expands it (`collapsed`). Under the
 * NARROW_QUERY breakpoint it is hidden by the CSS and the Menu button opens it as an overlay drawer instead (`open`),
 * closed by its scrim, Esc, a navigation, or the window becoming wide again. The two states are kept apart so a
 * narrow detour never changes the user's wide-window choice.
 */
import { ref, onScopeDispose } from 'vue'

/** The breakpoint of the shell CSS (App.vue `@media (max-width: 900px)`): keep both in step. */
export const NARROW_QUERY = '(max-width: 900px)'

export function useNavDrawer() {
  const collapsed = ref(false)
  const open = ref(false)
  const mql = typeof window.matchMedia === 'function' ? window.matchMedia(NARROW_QUERY) : null
  const narrow = ref(!!mql?.matches)

  const onChange = (e) => {
    narrow.value = e.matches
    if (!e.matches) open.value = false
  }
  // Esc closes the open drawer, wherever the focus is
  const onKey = (e) => {
    if (e.key === 'Escape' && open.value) open.value = false
  }
  mql?.addEventListener('change', onChange)
  window.addEventListener('keydown', onKey)
  onScopeDispose(() => {
    mql?.removeEventListener('change', onChange)
    window.removeEventListener('keydown', onKey)
  })

  /** The Menu button: the drawer on a narrow window, the pinned sidebar otherwise. */
  function toggle() {
    if (narrow.value) open.value = !open.value
    else collapsed.value = !collapsed.value
  }

  /** Close the drawer: scrim click, Esc, navigation. No effect on the pinned sidebar. */
  function close() {
    open.value = false
  }

  return { collapsed, open, narrow, toggle, close }
}
