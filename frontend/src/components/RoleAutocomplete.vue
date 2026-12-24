<script setup lang="ts">
// A text field to name a role (the notebook of Kira): what is typed is matched against the labels of the roles,
// accents and case ignored, and the matches are suggested below; a suggestion is chosen with a click, or with the
// arrows and Enter. The model is the name of the chosen role ('' while none is chosen).
import { computed, ref, watch } from 'vue'

import { roleLabel } from '../lib/game'

const props = withDefaults(defineProps<{ roles: string[]; placeholder?: string; label?: string }>(), {
  placeholder: 'Rôle…',
  label: 'Rôle',
})
const model = defineModel<string>({ default: '' })

/** "Loup-Garou Blanc" → "loup garou blanc": to compare what is typed with the labels. */
function normalize(text: string): string {
  return text
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, ' ')
    .trim()
}

const query = ref(model.value ? roleLabel(model.value) : '')
const open = ref(false)
const active = ref(0)

/** The roles whose label matches what is typed: those that start with it first. */
const matches = computed(() => {
  const typed = normalize(query.value)
  const all = props.roles.map((role) => ({ role, label: roleLabel(role), key: normalize(roleLabel(role)) }))
  if (!typed) return all
  const words = typed.split(' ')
  return all
    .filter((entry) => words.every((word) => entry.key.split(' ').some((part) => part.startsWith(word)) || entry.key.includes(word)))
    .sort((a, b) => Number(!a.key.startsWith(typed)) - Number(!b.key.startsWith(typed)))
})

watch(matches, () => {
  active.value = 0
})

// Cleared from outside (e.g. after the guess was written): the field follows.
watch(model, (role) => {
  if (!role) {
    if (props.roles.some((r) => roleLabel(r) === query.value)) query.value = ''
  } else if (roleLabel(role) !== query.value) {
    query.value = roleLabel(role)
  }
})

function onInput(event: Event) {
  query.value = (event.target as HTMLInputElement).value
  open.value = true
  // What is typed is a role only once it is exactly one of the labels.
  const exact = props.roles.find((role) => normalize(roleLabel(role)) === normalize(query.value))
  model.value = exact ?? ''
}

function choose(role: string) {
  model.value = role
  query.value = roleLabel(role)
  open.value = false
}

function onKeydown(event: KeyboardEvent) {
  if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
    event.preventDefault()
    open.value = true
    const count = matches.value.length
    if (count) active.value = (active.value + (event.key === 'ArrowDown' ? 1 : count - 1)) % count
  } else if (event.key === 'Enter' && open.value && matches.value.length) {
    // Enter picks the highlighted suggestion; once a role is chosen, it submits the form.
    event.preventDefault()
    choose(matches.value[active.value]!.role)
  } else if (event.key === 'Escape') {
    open.value = false
  }
}
</script>

<template>
  <div class="relative min-w-0 flex-1">
    <input
      :value="query"
      type="text"
      class="input w-full py-1.5 text-sm"
      :class="model ? 'text-violet-200' : ''"
      :placeholder="placeholder"
      :aria-label="label"
      autocomplete="off"
      role="combobox"
      :aria-expanded="open && matches.length > 0"
      data-test="role-input"
      @input="onInput"
      @focus="open = true"
      @blur="open = false"
      @keydown="onKeydown"
    />
    <ul
      v-if="open && matches.length"
      class="absolute z-20 mt-1 max-h-48 w-full overflow-y-auto rounded-lg border border-night-600 bg-night-800 py-1 text-sm shadow-xl"
      role="listbox"
      data-test="role-suggestions"
    >
      <li
        v-for="(entry, index) in matches"
        :key="entry.role"
        role="option"
        :aria-selected="index === active"
        class="cursor-pointer px-3 py-1"
        :class="index === active ? 'bg-violet-500/20 text-violet-100' : 'text-slate-300'"
        :data-role="entry.role"
        @mousedown.prevent="choose(entry.role)"
        @mouseenter="active = index"
      >
        {{ entry.label }}
      </li>
    </ul>
    <p v-else-if="open && query && !matches.length" class="absolute z-20 mt-1 w-full rounded-lg border border-night-600 bg-night-800 px-3 py-1 text-sm text-slate-400" data-test="role-none">
      Aucun rôle ne correspond.
    </p>
  </div>
</template>
