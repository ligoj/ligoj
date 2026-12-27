import { describe, it, expect } from 'vitest'
import { themes, MONO_LOGO, SIDEBAR_GROUND } from '@/plugins/vuetify.js'
import { contrastRatio, textSafe, hueOf } from '@/utils/contrast.js'
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const here = path.dirname(fileURLToPath(import.meta.url))
const overrides = fs.readFileSync(path.resolve(here, '../../assets/vuetify-overrides.css'), 'utf8')
const shell = fs.readFileSync(path.resolve(here, '../../App.vue'), 'utf8')

// Every key colour keeps its brand value for fills; its `-text` token is the readable variant for text, tonal chips
// and coloured icons (WCAG AA 4.5:1 on the theme surface and background).
const KEYS = ['primary', 'secondary', 'warning', 'error', 'info', 'success']

describe('contrastRatio()', () => {
  it('follows the WCAG formula', () => {
    expect(contrastRatio('#000000', '#ffffff')).toBeCloseTo(21, 1)
    expect(contrastRatio('#ffffff', '#ffffff')).toBe(1)
    expect(contrastRatio('#f9a825', '#ffffff')).toBeCloseTo(2.0, 1)
    expect(contrastRatio('#ffffff', '#f9a825')).toBe(contrastRatio('#f9a825', '#ffffff'))
  })
})

describe('textSafe()', () => {
  it('keeps a colour already readable on every ground', () => {
    expect(textSafe('#1a237e', ['#ffffff', '#fafafa'], false)).toBe('#1a237e')
  })

  it('darkens a colour on a light ground until readable, keeping its hue', () => {
    const safe = textSafe('#f9a825', ['#ffffff', '#fafafa'], false)
    expect(contrastRatio(safe, '#ffffff')).toBeGreaterThanOrEqual(4.5)
    expect(contrastRatio(safe, '#fafafa')).toBeGreaterThanOrEqual(4.5)
    expect(Math.abs(hueOf(safe) - hueOf('#f9a825'))).toBeLessThan(4)
  })

  it('lightens a colour on a dark ground until readable', () => {
    const safe = textSafe('#007acc', ['#252526', '#1e1e1e'], true)
    expect(contrastRatio(safe, '#252526')).toBeGreaterThanOrEqual(4.5)
    expect(contrastRatio(safe, '#1e1e1e')).toBeGreaterThanOrEqual(4.5)
  })
})

describe('theme text tokens', () => {
  for (const [name, theme] of Object.entries(themes)) {
    it(`${name}: a readable -text token per key colour, the brand colour itself when already readable`, () => {
      const grounds = [theme.colors.surface, theme.colors.background]
      for (const key of KEYS) {
        const base = theme.colors[key]
        const token = theme.colors[`${key}-text`]
        for (const ground of grounds) expect(contrastRatio(token, ground), `${key}-text on ${ground}`).toBeGreaterThanOrEqual(4.5)
        if (grounds.every((g) => contrastRatio(base, g) >= 4.5)) expect(token, key).toBe(base)
      }
    })
  }
})

describe('text utilities', () => {
  // Inside Vuetify's own text-* layer and without !important: they beat Vuetify's rule (higher specificity) and still
  // lose to any plain rule, as Vuetify's did (the Reforged style paints its chips teal with a white label).
  const layer = overrides.match(/@layer vuetify-utilities\.theme-foreground \{([\s\S]*?)\n\}/)?.[1] ?? ''

  it('colour text, tonal chips and icons with the -text token, in the theme-foreground layer', () => {
    for (const key of KEYS) expect(layer).toContain(`:root .text-${key} {\n    color: rgb(var(--v-theme-${key}-text));\n  }`)
  })

  it('never force the token over a plain rule, nor give it to a fill', () => {
    expect(overrides).not.toMatch(/-text\)\)\s*!important/)
    expect(overrides).not.toMatch(/\.bg-(primary|secondary|warning|error|info|success)\b[^{]*\{[^}]*-text/)
  })
})

describe('sidebar logo', () => {
  it('keeps the brand colours where its tall piece and its orange reach 3:1 on the sidebar, else takes one colour', () => {
    expect([...MONO_LOGO].sort()).toEqual(['githubLight', 'intellijLight', 'ligojClassic', 'ligojDark', 'oneDark', 'solarizedDark', 'solarizedLight', 'vscodeDark'])
    for (const name of ['ligojLight', 'md3Light', 'md3Dark']) {
      for (const piece of ['#4589ca', '#ff6900']) expect(contrastRatio(piece, SIDEBAR_GROUND(name)), `${name} ${piece}`).toBeGreaterThanOrEqual(3)
    }
  })

  it('knows the sidebar ground: the primary colour, but the fixed ones of the Material 3 and Reforged styles', () => {
    expect(SIDEBAR_GROUND('solarizedLight')).toBe(themes.solarizedLight.colors.primary)
    expect(shell).toContain(`[data-style="md3"] .sidebar {\n  background: linear-gradient(180deg, ${SIDEBAR_GROUND('md3Light')}`)
    expect(overrides).toContain(`[data-style="ligoj-classic"] .sidebar {\n  background: ${SIDEBAR_GROUND('ligojClassic')} !important;`)
    expect(shell).toContain('background: linear-gradient(180deg, var(--primary),')
  })
})
