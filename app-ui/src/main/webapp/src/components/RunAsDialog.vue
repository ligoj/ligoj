<!--
  RunAsDialog — starts a browser run-as: the user to act as, suggested by the
  identity plug-in when there is one, the first users as soon as it opens, then
  searched as the user types, and a duration among those of the policy, the
  shortest first. It tells how the run-as is logged and ends, and
  which API methods the policy restricts. Starting reloads the application as
  the user; a refusal keeps the dialog open with the field errors.
-->
<template>
  <LjDialog :model-value="modelValue" :title="i18n.t('runAs.title')" icon="mdi-account-switch" :max-width="520" @update:model-value="(v) => emit('update:modelValue', v)">
    <p class="run-as-intro">{{ i18n.t('runAs.notice') }}</p>
    <LigojCombobox
      v-model="user"
      :items="suggestions"
      item-title="title"
      item-value="value"
      :return-object="false"
      :label="i18n.t('runAs.user')"
      :hint="i18n.t('runAs.userHint')"
      persistent-hint
      :error-messages="userErrors"
      :loading="loading"
      :no-filter="true"
      :hide-no-data="loading"
      :no-data-text="i18n.t('runAs.noUser')"
      variant="outlined"
      density="comfortable"
      prepend-inner-icon="mdi-account-search"
      @update:search="search"
    />
    <div class="run-as-label">{{ i18n.t('runAs.duration') }}</div>
    <LjSegmented v-model="minutes" class="run-as-duration" :options="durationOptions" />
    <div v-if="minutesErrors.length" class="run-as-error">{{ minutesErrors.join(' ') }}</div>
    <v-alert class="run-as-restricted" type="info" variant="tonal" density="compact">{{ restrictions }}</v-alert>
    <template #footer="{ close }">
      <LjButton variant="ghost" @click="close">{{ i18n.t('common.cancel') }}</LjButton>
      <LjButton class="run-as-start" icon="mdi-account-switch" :disabled="!userId" :loading="starting" @click="start">{{ i18n.t('runAs.start') }}</LjButton>
    </template>
  </LjDialog>
</template>

<script setup>
import { ref, computed, watch, onBeforeUnmount } from 'vue'
import { useRunAsStore } from '@/stores/runAs.js'
import { useErrorStore } from '@/stores/error.js'
import { useI18nStore } from '@/stores/i18n.js'
import LjDialog from '@/components/LjDialog.vue'
import LjButton from '@/components/LjButton.vue'
import LjSegmented from '@/components/LjSegmented.vue'
import LigojCombobox from '@/components/LigojCombobox.vue'

const props = defineProps({ modelValue: { type: Boolean, default: false } })
const emit = defineEmits(['update:modelValue'])

const runAs = useRunAsStore()
const errors = useErrorStore()
const i18n = useI18nStore()

const durations = computed(() => runAs.policy?.durations || [])
const user = ref('')
const minutes = ref(durations.value[0] ?? null)
const suggestions = ref([])
const loading = ref(false)
const starting = ref(false)
const userErrors = errors.errorsFor('user')
const minutesErrors = errors.errorsFor('minutes')

const userId = computed(() => String((typeof user.value === 'object' ? user.value?.value : user.value) ?? '').trim())
const durationOptions = computed(() => durations.value.map((n) => ({ value: n, label: i18n.t('runAs.minutes', { n }) })))
const restrictions = computed(() => {
  const methods = runAs.policy?.restrictedMethods || []
  return methods.length ? i18n.t('runAs.restricted', { methods: methods.join(', ') }) : i18n.t('runAs.unrestricted')
})

// A search waits for a pause in the typing
const DEBOUNCE = 250
let timer = null
let latest = null
onBeforeUnmount(() => clearTimeout(timer))

// Each opening starts afresh, with the first users and the shortest duration
watch(() => props.modelValue, (open) => {
  if (!open) return
  user.value = ''
  suggestions.value = []
  minutes.value = durations.value[0] ?? null
  errors.clearValidationErrors()
  void load('')
}, { immediate: true })

function search(query) {
  const term = String(query ?? '').trim()
  // A picked suggestion shows its title in the field: nothing to search
  if (term && suggestions.value.some((s) => s.title === term)) return
  clearTimeout(timer)
  timer = setTimeout(() => load(term), DEBOUNCE)
}

// Only the latest search updates the list
async function load(term) {
  const token = Symbol('search')
  latest = token
  loading.value = true
  try {
    const users = await runAs.searchUsers(term)
    if (latest === token) suggestions.value = users
  } catch {
    // Network failure: nobody to suggest, the user can still be typed
    if (latest === token) suggestions.value = []
  } finally {
    if (latest === token) loading.value = false
  }
}

async function start() {
  starting.value = true
  try {
    if (await runAs.start(userId.value, minutes.value)) emit('update:modelValue', false)
  } finally {
    starting.value = false
  }
}
</script>

<style scoped>
.run-as-intro {
  margin: 0 0 14px;
  color: var(--ink-2, inherit);
}

.run-as-label {
  margin: 16px 0 6px;
  font-weight: 600;
}

.run-as-error {
  margin-top: 4px;
  color: rgb(var(--v-theme-error-text));
  font-size: .85em;
}

.run-as-restricted {
  margin-top: 16px;
}
</style>
