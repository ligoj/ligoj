<template>
  <v-menu location="bottom end">
    <template #activator="{ props: activatorProps }">
      <v-btn
        v-bind="activatorProps"
        icon
        size="small"
        variant="text"
        class="no-row-edit"
        :aria-label="label || t('common.actions')"
        @click.stop
      >
        <v-icon size="small">{{ icon }}</v-icon>
        <v-tooltip activator="parent" location="top"><LjTip :title="label || t('common.actions')" :text="t('common.rowActionsTip')" /></v-tooltip>
      </v-btn>
    </template>
    <v-list density="compact" min-width="160">
      <v-list-item
        v-for="a in actions"
        :key="a.key"
        :disabled="a.disabled"
        :base-color="a.color"
        @click="$emit('select', a.key)"
      >
        <template #prepend>
          <v-icon size="small" :color="a.color">{{ a.icon }}</v-icon>
        </template>
        <v-list-item-title>{{ a.title }}</v-list-item-title>
        <!-- Optional info chip (e.g. the network in/out link counts of the row) -->
        <template v-if="a.chip?.length" #append>
          <v-chip size="x-small" variant="tonal" class="ram-chip">
            <span v-for="(part, pi) in a.chip" :key="pi" class="ram-chip-part">
              <v-icon size="10">{{ part.icon }}</v-icon>{{ part.text }}
            </span>
            <v-tooltip v-if="a.chipTooltip" activator="parent" location="top" max-width="300" :text="a.chipTooltip" />
          </v-chip>
        </template>
      </v-list-item>
    </v-list>
  </v-menu>
</template>

<script setup>
/**
 * RowActionsMenu — the standard per-row actions menu for Ligoj tables.
 *
 * Groups every row action (edit / duplicate / delete / …) behind a single
 * vertical dots button, mirroring the header TableToolsMenu so a table reads as one system.
 * Pass an `actions` array and handle `select` with the chosen action key:
 *
 *   <RowActionsMenu
 *     :actions="[
 *       { key: 'edit',   title: t('common.edit'),   icon: 'mdi-pencil' },
 *       { key: 'delete', title: t('common.delete'), icon: 'mdi-delete', color: 'error' },
 *     ]"
 *     @select="onRowAction(item, $event)"
 *   />
 *
 * The activator carries `.no-row-edit` + `@click.stop` so a table wired
 * with `@click:row` (row-click-to-edit) does not fire when the menu is used.
 */
import { useI18nStore, LjTip } from '@ligoj/host'

defineProps({
  /** [{ key, title, icon, color?, disabled?, chip?: [{ icon, text }], chipTooltip? }] */
  actions: { type: Array, default: () => [] },
  icon:    { type: String, default: 'mdi-dots-vertical' },
  /** The button label and tooltip title; "Actions" by default. */
  label:   { type: String, default: null },
})
const { t } = useI18nStore()
defineEmits(['select'])
</script>

<style scoped>
.ram-chip { margin-left: 12px; }
.ram-chip-part { display: inline-flex; align-items: center; gap: 2px; }
.ram-chip-part + .ram-chip-part { margin-left: 5px; }
</style>
