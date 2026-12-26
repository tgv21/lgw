<script setup lang="ts">
// The switch of the dimmed colors, between a sun (bright days) and a moon (dimmed days, darker nights).
import { dim, toggleDim } from '../composables/useDim'
import Icon from './Icon.vue'
</script>

<template>
  <button
    type="button"
    role="switch"
    :aria-checked="dim"
    aria-label="Couleurs tamisées"
    class="flex items-center gap-1.5 rounded-md p-1.5"
    data-test="dim"
    @click="toggleDim"
  >
    <Icon name="sun" :class="dim ? 'text-ink-soft' : 'text-accent'" />
    <span class="flex h-5 w-9 items-center rounded-full bg-line p-0.5">
      <span class="size-4 rounded-full bg-glow duration-200 motion-safe:transition-transform" :class="dim && 'translate-x-4'" />
    </span>
    <Icon name="moon" :class="dim ? 'text-accent' : 'text-ink-soft'" />
  </button>
</template>
