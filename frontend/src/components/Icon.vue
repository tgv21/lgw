<script setup lang="ts">
// An icon of the interface (lib/icons), as large and of the same color as the text next to it, which says the same
// thing: the screen readers skip it. In a sentence, its middle is at the middle of the letters. On the map, `at` places it in the drawing: its center, and its size.
import { ICONS, type IconName } from '../lib/icons'

defineProps<{ name: IconName; at?: { x: number; y: number; size: number } }>()
</script>

<template>
  <g v-if="at" :transform="`translate(${at.x - at.size / 2} ${at.y - at.size / 2}) scale(${at.size / 24})`" :data-icon="name" fill="currentColor">
    <path v-for="d in ICONS[name]" :key="d" :d="d" fill-rule="evenodd" />
  </g>
  <svg v-else viewBox="0 0 24 24" class="inline-block size-[1.1em] shrink-0 align-[-0.25em]" fill="currentColor" aria-hidden="true" :data-icon="name">
    <path v-for="d in ICONS[name]" :key="d" :d="d" fill-rule="evenodd" />
  </svg>
</template>
