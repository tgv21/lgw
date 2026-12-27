<script setup lang="ts">
// The sky over the map: the sun by day, the moon at night, crosses it from left to right as the phase goes by, and
// sets when it ends. The time left is also written under it.
import { computed, ref, watch } from 'vue'
import type { Phase } from '../api/types'
import { FIR_PATH } from '../lib/scenery'

const props = withDefaults(defineProps<{
  phase: Phase
  /** End of the phase (ISO date), and its length; without them the sun or the moon stays at its highest. */
  endsAt?: string | null
  durationMs?: number
  /** What to add to the clock of the browser to get the one of the server, in ms (see lib/clock). */
  clockOffset?: number
}>(), { endsAt: null, durationMs: undefined, clockOffset: 0 })

/** When the animation of the current phase started on this page. */
const shownAt = ref(Date.now())
watch(() => props.phase, () => (shownAt.value = Date.now()), { flush: 'sync' })

/**
 * The course is one CSS animation as long as the phase, entered where the phase is now (a negative delay): the browser
 * moves it at each frame, without waiting for the clock of the page.
 */
const course = computed(() => {
  const end = props.endsAt ? Date.parse(props.endsAt) : NaN
  if (Number.isNaN(end) || !props.durationMs) {
    return { animationDuration: '2s', animationDelay: '-1s', animationPlayState: 'paused' }
  }
  return { animationDuration: `${props.durationMs}ms`, animationDelay: `${Math.round(end - props.durationMs - (shownAt.value + props.clockOffset))}ms` }
})

/** The horizon: firs of uneven sizes. */
const firs = Array.from({ length: 54 }, (_, i) => ({ x: i * 24 + ((i * 7) % 11), scale: 0.42 + ((i * 5) % 7) * 0.05 }))
</script>

<template>
  <div class="sky relative h-20 overflow-hidden sm:h-24" aria-hidden="true" data-test="sky">
    <!-- The one that sets fades while the other rises. -->
    <Transition name="body">
      <div :key="phase" class="absolute inset-0">
        <div class="across absolute inset-0" :style="course" data-test="sky-body">
          <div class="arc absolute top-0 left-0 h-full" :style="course">
            <svg v-if="phase === 'DAY'" viewBox="-24 -24 48 48" class="size-10 -translate-1/2 overflow-visible">
              <path v-for="i in 12" :key="i" d="M-2.600 -16 0 -24 2.600 -16Z" fill="#d9362b" :transform="`rotate(${i * 30})`" />
              <circle r="14" fill="#f4c443" stroke="#12283a" stroke-width="1.500" />
            </svg>
            <svg v-else viewBox="0 0 32 32" class="size-10 -translate-1/2">
              <path fill="#ffe9a6" d="M20.500 3.500A13 13 0 1 0 28.500 22a11 11 0 0 1-8-18.500z" />
            </svg>
          </div>
        </div>
      </div>
    </Transition>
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
.across {
  animation: across linear both;
}
.arc {
  animation: arc both;
}
.across,
.arc {
  will-change: transform;
}
@keyframes across {
  from { transform: translateX(4%); }
  to { transform: translateX(96%); }
}
/* Up then down along a sine: fast near the horizon, slow at the top. */
@keyframes arc {
  0% { transform: translateY(74%); animation-timing-function: cubic-bezier(0.61, 1, 0.88, 1); }
  50% { transform: translateY(28%); animation-timing-function: cubic-bezier(0.12, 0, 0.39, 0); }
  100% { transform: translateY(74%); }
}
.body-enter-active,
.body-leave-active {
  transition: opacity var(--fade) ease-in-out;
}
.body-enter-from,
.body-leave-to {
  opacity: 0;
}
</style>
