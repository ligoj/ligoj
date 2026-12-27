/**
 * Theme colour guard: a component stylesheet colouring text with a raw key colour (`color: rgb(var(--v-theme-warning))`)
 * instead of its readable `-text` token. Fills and borders keep the brand colour and are not flagged. Shared by the
 * host and the plug-ins (`@/__tests__/helpers/themeColorGuard.js` there).
 *
 * The fix: `color: rgb(var(--v-theme-warning-text, var(--v-theme-warning)))`, the fallback serving an older host.
 */
const RAW_TEXT = /(?<![\w-])color:\s*rgba?\(var\(--v-theme-(primary|secondary|warning|error|info|success)\)/g

/**
 * @param {Object<string, string>} sources The raw sources by path (`.vue` and `.css`).
 * @returns {string[]} One `path:line <key>` entry per raw text colour, empty when every text takes its token.
 */
export function rawTextColors(sources) {
  const found = []
  for (const [path, source] of Object.entries(sources)) {
    for (const m of source.matchAll(RAW_TEXT)) found.push(`${path}:${source.slice(0, m.index).split('\n').length} ${m[1]}`)
  }
  return found
}
