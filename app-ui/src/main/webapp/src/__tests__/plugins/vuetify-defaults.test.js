import { describe, it, expect } from 'vitest'
import vuetify from '@/plugins/vuetify.js'

// Every v-tooltip of the host and the plug-ins shares the rich tooltip timing and width (see components/LjTip.vue).
describe('Vuetify defaults', () => {
  it('open tooltips after a short hover and keep them narrow enough to read', () => {
    expect(vuetify.defaults.value.VTooltip).toEqual({ openDelay: 400, maxWidth: 320 })
  })
})
