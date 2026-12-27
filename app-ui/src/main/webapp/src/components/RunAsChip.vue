<!--
  RunAsChip — the app-bar chip of the browser run-as, started from the profile
  permissions card. While acting as another user, it shows the user and the
  countdown, turning red in the last minute; its tooltip names the
  administrator, the end time and the API methods restricted during the
  run-as. Closing the chip stops the run-as.
-->
<template>
  <span class="run-as">
    <v-chip
      v-if="runAs.active"
      class="run-as-chip"
      :class="{ urgent }"
      size="small"
      variant="flat"
      :color="urgent ? 'error' : 'warning'"
      prepend-icon="mdi-account-switch"
      closable
      :close-label="i18n.t('runAs.stop')"
      @click:close="runAs.stop()"
    >
      {{ i18n.t('runAs.chip', { user: runAs.active.user, time: countdown }) }}
      <v-tooltip activator="parent" location="bottom" max-width="360">
        <div class="run-as-tip">
          <div>{{ i18n.t('runAs.tipUser', { user: runAs.active.user }) }}</div>
          <div>{{ i18n.t('runAs.tipBy', { by: runAs.active.by }) }}</div>
          <div>{{ i18n.t('runAs.tipEnds', { time: runAs.endTime }) }}</div>
          <div>{{ restrictions }}</div>
          <div>{{ i18n.t('runAs.tipStop') }}</div>
        </div>
      </v-tooltip>
    </v-chip>
  </span>
</template>

<script setup>
import { computed } from 'vue'
import { useRunAsStore, WARNING_MS } from '@/stores/runAs.js'
import { useI18nStore } from '@/stores/i18n.js'

const runAs = useRunAsStore()
const i18n = useI18nStore()

const urgent = computed(() => runAs.remaining <= WARNING_MS)
const countdown = computed(() => {
  const seconds = Math.ceil(runAs.remaining / 1000)
  return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`
})
const restrictions = computed(() => {
  const methods = runAs.active?.restrictedMethods || []
  return methods.length ? i18n.t('runAs.restricted', { methods: methods.join(', ') }) : i18n.t('runAs.unrestricted')
})
</script>

<style scoped>
.run-as {
  display: contents;
}

.run-as-chip {
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}


.run-as-tip > div + div {
  margin-top: 2px;
}
</style>
