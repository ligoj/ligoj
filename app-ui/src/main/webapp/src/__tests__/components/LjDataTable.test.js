/*
 * LjDataTable header cells: an icon with its tooltip by default, or the content of a `header.<key>` slot, such as a
 * status badge summarizing the column.
 */
import { describe, it, expect, beforeEach } from 'vitest'
import { h } from 'vue'
import { setActivePinia, createPinia } from 'pinia'
import { mount } from '@vue/test-utils'
import LjDataTable from '@/components/LjDataTable.vue'

const stubs = {
  'v-icon': { template: '<i class="vicon"><slot /></i>' },
  'v-tooltip': { props: ['text'], template: '<span class="vtip">{{ text }}</span>' },
  'v-menu': true,
  'v-progress-circular': true,
}
const HEADERS = [
  { key: 'status', icon: 'mdi-heart-pulse', tooltip: 'Status', align: 'center', width: '64px' },
  { key: 'name', label: 'Name' },
]

function mountTable(slots = {}) {
  return mount(LjDataTable, {
    props: { headers: HEADERS, items: [{ id: 1, status: 'UP', name: 'A' }], itemsLength: 1, tools: false },
    slots,
    global: { stubs },
  })
}

beforeEach(() => { setActivePinia(createPinia()) })

describe('LjDataTable header cells', () => {
  it('render the icon and its tooltip by default', () => {
    const th = mountTable().findAll('th')[0]
    expect(th.find('.vicon').text()).toBe('mdi-heart-pulse')
    expect(th.find('.vtip').text()).toBe('Status')
  })

  it('render a header.<key> slot instead of the icon, the label and the tooltip', () => {
    const w = mountTable({ 'header.status': (scope) => h('b', { class: 'custom' }, scope.header.key) })
    const [status, name] = w.findAll('th')
    expect(status.find('.custom').text()).toBe('status')
    expect(status.find('.vicon').exists()).toBe(false)
    expect(status.find('.vtip').exists()).toBe(false)
    // The other headers keep their default rendering
    expect(name.text()).toContain('Name')
  })

  it('keep a header without label centered over its cells: the sort arrow stays out of the layout', () => {
    const headers = [{ ...HEADERS[0], sortable: true }, { key: 'type', icon: 'mdi-shape', label: 'Type', align: 'center', sortable: true }]
    const mountWith = (slots) => mount(LjDataTable, { props: { headers, items: [], itemsLength: 0, tools: false }, slots, global: { stubs } })
    // An icon alone, or a slot such as a status badge: the arrow hangs out of the centered content
    expect(mountWith({}).findAll('.th-in')[0].classes()).toContain('solo')
    expect(mountWith({ 'header.status': () => h('b', 'dot') }).findAll('.th-in')[0].classes()).toContain('solo')
    // An icon and a label: the arrow balances the icon, the label stays centered
    expect(mountWith({}).findAll('.th-in')[1].classes()).not.toContain('solo')
  })

  it('open the table tools from vertical dots in the last header', () => {
    const w = mount(LjDataTable, {
      props: { headers: HEADERS, items: [], itemsLength: 0 },
      global: { stubs: { ...stubs, 'v-menu': { template: '<div><slot name="activator" :props="{}" /></div>' } } },
    })
    expect(w.find('th.gear-col .vicon').text()).toBe('mdi-dots-vertical')
  })
})

describe('LjDataTable with the keyboard', () => {
  const ITEMS = [{ id: 1, name: 'A' }, { id: 2, name: 'B' }]
  // The table asks for its first page once mounted, without sort
  const sorts = (w) => w.emitted('update:options').flatMap(([o]) => o.sortBy)
  const press = (w, key) => w.trigger('keydown', { key })

  it('sorts from a focused header with Enter and Space, and tells the order', async () => {
    const w = mount(LjDataTable, { props: { headers: [{ key: 'name', label: 'Name', sortable: true }, { key: 'note', label: 'Note' }], items: ITEMS, itemsLength: 2, tools: false }, global: { stubs } })
    const [name, note] = w.findAll('th')
    expect(name.attributes('tabindex')).toBe('0')
    expect(name.attributes('aria-sort')).toBeUndefined()
    await press(name, 'Enter')
    expect(sorts(w)).toEqual([{ key: 'name', order: 'asc' }])
    expect(name.attributes('aria-sort')).toBe('ascending')
    await press(name, ' ')
    expect(sorts(w)).toEqual([{ key: 'name', order: 'asc' }, { key: 'name', order: 'desc' }])
    expect(name.attributes('aria-sort')).toBe('descending')
    // Not sortable: neither focused, nor sorted
    expect(note.attributes('tabindex')).toBeUndefined()
    await press(note, 'Enter')
    expect(sorts(w)).toHaveLength(2)
  })

  it('leaves the keys of a control inside a header to this control', async () => {
    const w = mount(LjDataTable, { props: { headers: [{ key: 'name', label: 'Name', sortable: true }], items: ITEMS, itemsLength: 2, tools: false }, slots: { 'header.name': () => h('button', 'Filter') }, global: { stubs } })
    await press(w.find('th button'), 'Enter')
    expect(sorts(w)).toEqual([])
  })

  it('opens a clickable row with Enter, not from a control of this row', async () => {
    const opened = []
    const w = mount(LjDataTable, { props: { headers: [{ key: 'name', label: 'Name' }], items: ITEMS, itemsLength: 2, tools: false, selectable: true, onRowClick: (item) => opened.push(item.id) }, global: { stubs } })
    const row = w.findAll('tbody tr')[1]
    expect(row.attributes('tabindex')).toBe('0')
    await press(row, 'Enter')
    expect(opened).toEqual([2])
    await press(row.find('.cbx'), 'Enter')
    expect(opened).toEqual([2])
    expect(w.emitted('update:modelValue')).toEqual([[[2]]])
  })

  it('does not focus the rows without action', async () => {
    const w = mount(LjDataTable, { props: { headers: [{ key: 'name', label: 'Name' }], items: ITEMS, itemsLength: 2, tools: false }, global: { stubs } })
    const row = w.find('tbody tr')
    expect(row.attributes('tabindex')).toBeUndefined()
    await press(row, 'Enter')
    expect(w.emitted('row-click')).toBeUndefined()
  })

  it('names the list of rows per page', () => {
    const labels = mountTable().find('.pg select').element.labels
    expect([...labels].map((l) => l.firstChild.textContent.trim())).toEqual(['Rows :'])
  })
})
