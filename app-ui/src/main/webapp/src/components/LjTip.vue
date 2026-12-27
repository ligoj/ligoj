<!--
  LjTip — the content of a rich tooltip: a bold title, a description, an optional full value (`code`, for a cell that
  cuts its text off) and an optional meta line (a state, a scope). One line per `\n` of the description; a line
  starting with `• ` is a list item and a part between backticks is a sample value, shown as code. Text only, never
  HTML.

  Registered globally by the host, so a plug-in template uses it without an import:
    <button :aria-label="t('x')"><v-icon>mdi-x</v-icon><v-tooltip activator="parent"><LjTip :title="t('x')" :text="t('x-tip')" /></v-tooltip></button>
  A plug-in render function keeps a plain `title: 'Title\nDescription'`: promoteTitleToTooltip renders it through LjTip.
-->
<template>
  <div class="lj-tip">
    <div v-if="title" class="lj-tip-title">{{ title }}</div>
    <div v-for="(line, i) in lines" :key="i" class="lj-tip-line" :class="{ 'lj-tip-item': line.item }">
      <template v-for="(part, j) in line.parts" :key="j"><code v-if="j % 2">{{ part }}</code><template v-else>{{ part }}</template></template>
    </div>
    <code v-if="code" class="lj-tip-code">{{ code }}</code>
    <div v-if="meta" class="lj-tip-meta">{{ meta }}</div>
  </div>
</template>

<script setup>
import { computed } from 'vue'

const props = defineProps({
  /** The label of the control: the same words as its aria-label. */
  title: { type: String, default: null },
  /** What happens, in one sentence. `\n` splits lines. */
  text: { type: String, default: '' },
  /** Optional full value, verbatim in mono: the text a cell cuts off (a class name, a command, a URL). */
  code: { type: String, default: null },
  /** Optional state or scope, shown last and muted. */
  meta: { type: String, default: null },
})
const lines = computed(() => (props.text ? props.text.split('\n') : []).map((l) => ({ item: l.startsWith('• '), parts: l.split('`') })))
</script>

<style scoped>
.lj-tip { display: flex; flex-direction: column; gap: 3px; }
.lj-tip-title { font-weight: 600; }
.lj-tip-line { opacity: .88; }
.lj-tip-item { padding-left: 10px; }
.lj-tip-meta { margin-top: 2px; font-size: .86em; opacity: .72; }
.lj-tip-code { align-self: flex-start; white-space: pre-wrap; }
.lj-tip code {
  font-family: var(--lj-mono, ui-monospace, monospace);
  font-size: .92em;
  padding: 0 4px;
  border-radius: 3px;
  background: color-mix(in srgb, currentColor 16%, transparent);
  overflow-wrap: anywhere;
}
</style>
