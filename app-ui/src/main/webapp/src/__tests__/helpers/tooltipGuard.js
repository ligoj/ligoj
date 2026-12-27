/**
 * Tooltip guard: the controls of Vue templates that need a rich tooltip and lack one. Shared by the guard test of the
 * host and of each plug-in (`@/__tests__/helpers/tooltipGuard.js` there), so the rule is defined once.
 *
 *  - `native`: a native `title` attribute on an HTML element, or on a Vuetify component that passes it to the DOM. The
 *    browser shows it unthemed, late, and never on keyboard focus. Use a `v-tooltip` with LjTip instead.
 *  - `missing`: an icon-only control (button, link, v-btn, LjButton, clickable icon or span) with no tooltip at all. A
 *    page without Vuetify (the login pages) uses a CSS tooltip: an element with `role="tooltip"`.
 *
 * An `<iframe>` title is its accessible name, not a tooltip: allowed. Plug-in render functions are out of scope: their
 * plain `title:` is promoted by the host (utils/promoteTitleToTooltip.js).
 */

/** Vuetify components whose `title` attribute falls through to the DOM as a native tooltip. */
const PASS_THROUGH = new Set(['v-btn', 'v-icon', 'v-chip', 'v-avatar', 'v-img', 'v-badge'])
const NOT_ELEMENTS = new Set(['template', 'slot', 'component', 'iframe'])
const TAG = /<([A-Za-z][\w-]*)((?:\s+(?:"[^"]*"|'[^']*'|[^\s>"'/=]+(?:\s*=\s*(?:"[^"]*"|'[^']*'|[^\s>]+))?))*)\s*(\/?)>/gs
const TITLE = /(?:^|\s)(?::|v-bind:)?title\s*=\s*("[^"]*"|'[^']*')/
const ICON_ATTR = /(?:^|\s):?icon(?:\s*=\s*("[^"]*"|'[^']*'))?(?=\s|$)/

/** The template block of a SFC, with its offset; null without one. */
function templateOf(source) {
  const start = source.indexOf('<template')
  const end = source.lastIndexOf('</template>')
  return start < 0 || end < 0 ? null : { tpl: source.slice(start, end), base: start }
}

/** The inner markup of the `tag` element opened just before `after`, nesting of the same tag included. */
function innerOf(tpl, tag, after) {
  const open = new RegExp(`<${tag}[\\s>/]`, 'g')
  const close = new RegExp(`</${tag}\\s*>`, 'g')
  let depth = 1
  let i = after
  while (depth && i < tpl.length) {
    open.lastIndex = i
    close.lastIndex = i
    const o = open.exec(tpl)
    const c = close.exec(tpl)
    if (!c) return tpl.slice(after, after + 600)
    if (o && o.index < c.index) {
      depth++
      i = o.index + o[0].length
    } else {
      depth--
      if (!depth) return tpl.slice(after, c.index)
      i = c.index + c[0].length
    }
  }
  return tpl.slice(after, i)
}

/** The text a user reads in the control, icons and tooltips left out. */
function visibleText(inner) {
  return inner
    .replace(/<v-tooltip[\s\S]*?<\/v-tooltip>/g, '')
    .replace(/<v-tooltip[^>]*\/>/g, '')
    .replace(/<v-icon[^>]*>[\s\S]*?<\/v-icon>/g, '')
    .replace(/<(LigojIcon|NodeIcon|v-progress-circular)[^>]*\/>/g, '')
    .replace(/<svg[\s\S]*?<\/svg>/g, '')
    .replace(/<!--[\s\S]*?-->/g, '')
    .replace(/<[^>]+>/g, '')
    .trim()
}

const hasIcon = (inner, attrs) => /<(v-icon|LigojIcon|NodeIcon|svg)\b/.test(inner) || ICON_ATTR.test(attrs)
const OVERLAY = /<(v-tooltip|v-menu|v-dialog|v-overlay|v-bottom-sheet)\b[^>]*?(\/?)>/g

/**
 * Whether the control at `index` binds the activator props of an open v-tooltip: the closest overlay still open
 * before it is a tooltip (a menu activator is no tooltip), or the props are merged (`mergeProps(tooltip, menu)`).
 */
function bindsTooltip(tpl, index, attrs) {
  if (!/(?:^|\s)v-bind="/.test(attrs)) return false
  if (/v-bind="mergeProps\(/.test(attrs)) return true
  const before = tpl.slice(0, index)
  const open = [...before.matchAll(OVERLAY)].reverse()
    .find((o) => !o[2] && !new RegExp(`</${o[1]}\\s*>`).test(before.slice(o.index)))
  return open?.[1] === 'v-tooltip'
}

/** A v-tooltip (child, directive or activator binding), or a CSS one (`role="tooltip"`) where Vuetify is not loaded. */
const hasTooltip = (inner, attrs, tpl, index) => /(?:^|\s)v-tooltip\b/.test(attrs) || /<v-tooltip\b|role="tooltip"/.test(inner)
  || bindsTooltip(tpl, index, attrs)

/**
 * The tooltip findings of SFC sources.
 *
 * @param {Object<string, string>} sources The raw SFC sources by path, as `import.meta.glob(..., { query: '?raw' })` gives them.
 * @returns {string[]} One `path:line kind <tag>` entry per finding, empty when every control is covered.
 */
export function tooltipFindings(sources) {
  const found = []
  for (const [path, source] of Object.entries(sources)) {
    const t = templateOf(source)
    if (!t) continue
    const lineOf = (pos) => source.slice(0, t.base + pos).split('\n').length
    for (const m of t.tpl.matchAll(TAG)) {
      const [, tag, attrs = '', selfClose] = m
      const low = tag.toLowerCase()
      const element = /^[a-z][a-z0-9]*$/.test(tag) && !NOT_ELEMENTS.has(low)
      const native = TITLE.test(attrs) && (element || PASS_THROUGH.has(low))
      if (native) found.push(`${path}:${lineOf(m.index)} native <${tag}>`)
      const control = ['button', 'v-btn', 'ljbutton', 'lj-button'].includes(low) || (low === 'a' && /\shref|:href/.test(attrs))
        || (['v-icon', 'span', 'div'].includes(low) && /@click/.test(attrs))
      if (!control || native) continue
      if (selfClose) {
        if (['v-btn', 'ljbutton', 'lj-button'].includes(low) && ICON_ATTR.test(attrs) && !hasTooltip('', attrs, t.tpl, m.index)) {
          found.push(`${path}:${lineOf(m.index)} missing <${tag}>`)
        }
        continue
      }
      const inner = innerOf(t.tpl, tag, m.index + m[0].length)
      // A slot: the caller's content, checked where the caller uses it
      if (hasTooltip(inner, attrs, t.tpl, m.index) || /<slot\b/.test(inner) || visibleText(inner) || (!hasIcon(inner, attrs) && low !== 'v-icon')) continue
      found.push(`${path}:${lineOf(m.index)} missing <${tag}>`)
    }
  }
  return found
}
