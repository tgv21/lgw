<script setup lang="ts">
// The sky over the map: the sun by day, the moon at night, crosses it from left to right as the phase goes by, and
// sets when it ends. The time left is also written under it.
import { computed } from 'vue'
import type { Phase } from '../api/types'
import { FIR_PATH } from '../lib/scenery'

const props = defineProps<{
  phase: Phase
  /** How much of the phase went by, from 0 to 1. */
  progress: number
}>()

const place = computed(() => {
  const p = Math.max(0, Math.min(1, props.progress))
  return { left: `${4 + p * 92}%`, top: `${74 - Math.sin(Math.PI * p) * 46}%` }
})

/** The horizon: firs of uneven sizes. */
const firs = Array.from({ length: 54 }, (_, i) => ({ x: i * 24 + ((i * 7) % 11), scale: 0.42 + ((i * 5) % 7) * 0.05 }))
</script>

<template>
  <div class="sky relative h-20 overflow-hidden sm:h-24" aria-hidden="true" data-test="sky">
    <div class="absolute size-10 -translate-1/2" :style="place" data-test="sky-body">
      <svg v-if="phase === 'DAY'" viewBox="-24 -24 48 48" class="size-full overflow-visible">
        <path v-for="i in 12" :key="i" d="M-2.600 -16 0 -24 2.600 -16Z" fill="#d9362b" :transform="`rotate(${i * 30})`" />
        <circle r="14" fill="#f4c443" stroke="#12283a" stroke-width="1.500" />
      </svg>
      <svg v-else viewBox="0 0 32 32" class="size-full">
        <path fill="#ffe9a6" d="M20.500 3.500A13 13 0 1 0 28.500 22a11 11 0 0 1-8-18.500z" />
      </svg>
    </div>
    <svg viewBox="0 0 1280 40" preserveAspectRatio="xMidYMax slice" class="absolute inset-x-0 bottom-0 h-8 w-full">
      <path d="M0 40V30Q320 22 640 30T1280 28V40Z" fill="var(--map-fir)" />
      <path v-for="fir in firs" :key="fir.x" :d="FIR_PATH" :transform="`translate(${fir.x} 34) scale(${fir.scale})`" fill="var(--map-fir)" />
    </svg>
  </div>
</template>

<style scoped>
.sky {
  background: linear-gradient(var(--sky-high), var(--sky-low));
}
</style>
