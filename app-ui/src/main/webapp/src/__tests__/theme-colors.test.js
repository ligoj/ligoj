/**
 * Guard: component stylesheets colour text with the readable `-text` token of a key colour, never the raw brand colour
 * (see helpers/themeColorGuard.js and plugins/vuetify.js withTextTokens).
 */
import { describe, expect, it } from 'vitest'
import { rawTextColors } from './helpers/themeColorGuard.js'

const sources = import.meta.glob(['../**/*.{vue,css}', '!../__tests__/**'], { query: '?raw', import: 'default', eager: true })

describe('theme text colours', () => {
  it('flags a raw key colour as text, not as a fill or a border', () => {
    expect(rawTextColors({
      'A.vue': '.a { color: rgb(var(--v-theme-warning)); }\n.b { background-color: rgb(var(--v-theme-warning)); border-color: rgb(var(--v-theme-error)); }\n'
        + '.c { color: rgba(var(--v-theme-error), .8); }\n.d { color: rgb(var(--v-theme-warning-text, var(--v-theme-warning))); }',
    })).toEqual(['A.vue:1 warning', 'A.vue:3 error'])
  })

  it('has none in the host', () => {
    expect(rawTextColors(sources)).toEqual([])
  })
})
