/**
 * Guard: every icon and non-standard control of the host templates has a themed tooltip, never a native `title`
 * (see helpers/tooltipGuard.js for the rule and LjTip for the content).
 */
import { describe, expect, it } from 'vitest'
import { tooltipFindings } from './helpers/tooltipGuard.js'

const sources = import.meta.glob(['../**/*.vue', '!../__tests__/**'], { query: '?raw', import: 'default', eager: true })

describe('rich tooltips', () => {
  it('finds the templates', () => {
    expect(Object.keys(sources).length).toBeGreaterThan(10)
  })

  it('flags a native title and an icon-only control without a tooltip', () => {
    expect(tooltipFindings({
      'A.vue': '<template>\n<span :title="x">a</span>\n<button @click="go"><v-icon>mdi-x</v-icon></button>\n</template>',
    })).toEqual(['A.vue:2 native <span>', 'A.vue:3 missing <button>'])
  })

  it('accepts a v-tooltip, a labelled button, an iframe title and a component title prop', () => {
    expect(tooltipFindings({
      'B.vue': '<template><button><v-icon>mdi-x</v-icon><v-tooltip activator="parent"><LjTip title="X" /></v-tooltip></button>'
        + '<button><v-icon>mdi-x</v-icon>Close</button><iframe title="Map" /><LjDialog title="Edit" />'
        + '<v-btn icon="mdi-x" v-tooltip="tip" /></template>',
    })).toEqual([])
  })

  it('accepts a CSS tooltip, and a control whose content comes from a slot', () => {
    expect(tooltipFindings({
      'D.vue': '<template><button aria-describedby="t"><svg /><span role="tooltip"><b>Show</b></span></button>'
        + '<button class="lj-btn"><v-icon v-if="icon">{{ icon }}</v-icon><slot /></button></template>',
    })).toEqual([])
  })

  it('tells a tooltip activator from a menu activator', () => {
    expect(tooltipFindings({
      'E.vue': '<template>\n<v-menu><template #activator="{ props: p }"><v-btn v-bind="p" icon="mdi-dots-vertical" /></template></v-menu>\n'
        + '<v-tooltip><template #activator="{ props: p }"><v-btn v-bind="p" icon="mdi-x" /></template></v-tooltip>\n'
        + '<v-menu><template #activator="{ props: m }"><button v-bind="m"><v-icon>mdi-cog</v-icon><v-tooltip activator="parent" /></button></template></v-menu>\n</template>',
    })).toEqual(['E.vue:2 missing <v-btn>'])
  })

  it('flags a self-closing icon v-btn without a tooltip', () => {
    expect(tooltipFindings({ 'C.vue': '<template><v-btn icon="mdi-close" @click="x" /></template>' })).toEqual(['C.vue:1 missing <v-btn>'])
  })

  it('has no gap in the host', () => {
    expect(tooltipFindings(sources)).toEqual([])
  })
})
