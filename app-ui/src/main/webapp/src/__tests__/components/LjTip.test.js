import { mount } from '@vue/test-utils'
import { describe, it, expect } from 'vitest'
import LjTip from '@/components/LjTip.vue'

// The content of a rich tooltip: a bold title, a description and an optional meta line.
describe('<LjTip />', () => {
  it('renders the title then one line per line of the description', () => {
    const w = mount(LjTip, { props: { title: 'Refresh', text: 'Reload the data.\nYour filters stay.' } })
    expect(w.find('.lj-tip-title').text()).toBe('Refresh')
    expect(w.findAll('.lj-tip-line').map((l) => l.text())).toEqual(['Reload the data.', 'Your filters stay.'])
  })

  it('renders without a title', () => {
    const w = mount(LjTip, { props: { text: 'Only a description' } })
    expect(w.find('.lj-tip-title').exists()).toBe(false)
    expect(w.find('.lj-tip-line').text()).toBe('Only a description')
  })

  it('renders a title alone, without an empty description line', () => {
    const w = mount(LjTip, { props: { title: 'Close' } })
    expect(w.findAll('.lj-tip-line')).toHaveLength(0)
  })

  it('shows a part between backticks as code, never as HTML', () => {
    const w = mount(LjTip, { props: { text: 'Login `<b>admin</b>` here' } })
    expect(w.find('code').text()).toBe('<b>admin</b>')
    expect(w.find('b').exists()).toBe(false)
  })

  it('marks a line starting with a bullet as a list item', () => {
    const w = mount(LjTip, { props: { text: 'Sources:\n• Vault\n• Plain' } })
    expect(w.findAll('.lj-tip-item').map((l) => l.text())).toEqual(['• Vault', '• Plain'])
  })

  it('renders the meta line, for a state or a value', () => {
    const w = mount(LjTip, { props: { title: 'Wrap lines', text: 'Fold long lines.', meta: 'Off' } })
    expect(w.find('.lj-tip-meta').text()).toBe('Off')
  })

  it('shows a cut-off value verbatim in mono, backticks and markup included', () => {
    const w = mount(LjTip, { props: { title: 'Handler', code: 'a.B#c(`x`) <i>' } })
    expect(w.find('.lj-tip-code').text()).toBe('a.B#c(`x`) <i>')
    expect(w.find('i').exists()).toBe(false)
  })

  it('has no code block by default', () => {
    expect(mount(LjTip, { props: { title: 'Close' } }).find('.lj-tip-code').exists()).toBe(false)
  })

  it('has no meta line by default', () => {
    expect(mount(LjTip, { props: { title: 'Close' } }).find('.lj-tip-meta').exists()).toBe(false)
  })
})
