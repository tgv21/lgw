<script setup>
import { computed } from 'vue'
import { initials, playerHue } from '../lib/game.js'

const props = defineProps({
  id: { type: String, required: true },
  name: { type: String, default: '' },
  avatarUrl: { type: String, default: null },
  size: { type: String, default: 'md' },
  dead: { type: Boolean, default: false },
})

const sizes = { sm: 'h-7 w-7 text-[0.65rem]', md: 'h-9 w-9 text-xs', lg: 'h-12 w-12 text-sm' }
const style = computed(() => ({ backgroundColor: `hsl(${playerHue(props.id)} 45% 38%)` }))
</script>

<template>
  <span
    class="inline-flex shrink-0 items-center justify-center overflow-hidden rounded-full font-bold text-white ring-2 ring-night-950"
    :class="[sizes[size], dead && 'opacity-40 grayscale']"
    :style="avatarUrl ? null : style"
    :title="name"
  >
    <img v-if="avatarUrl" :src="avatarUrl" :alt="name" class="h-full w-full object-cover" />
    <span v-else>{{ initials(name || id) }}</span>
  </span>
</template>
