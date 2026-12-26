<script setup lang="ts">
// The village at night, behind the login: the moon, the lit houses, and something that watches from the wood.
import { FIR_CUT_PATH, FIR_PATH } from '../lib/scenery'
import PlaceGlyph from './PlaceGlyph.vue'

/** A row of firs from `from` to `to`, on the line `y`. */
const row = (from: number, to: number, step: number, y: number, size: number) =>
  Array.from({ length: Math.ceil((to - from) / step) }, (_, i) => ({
    x: from + i * step + ((i * 13) % 17),
    y: y + ((i * 11) % 13),
    scale: size + ((i * 7) % 9) * 0.07,
  }))

const far = row(-10, 1460, 27, 432, 0.9)
const near = [...row(-20, 330, 46, 640, 2.4), ...row(1210, 1470, 46, 640, 2.4)]
const houses = [
  { place: 'mill', x: 1130, y: 408, size: 2.7 },
  { place: 'house', x: 700, y: 462, size: 1.7 },
  { place: 'church', x: 850, y: 440, size: 2.9 },
  { place: 'tavern', x: 995, y: 480, size: 2.1 },
  { place: 'farm', x: 1110, y: 528, size: 1.9 },
  { place: 'well', x: 910, y: 540, size: 1.2 },
]
const eyes = [
  { x: 1296, y: 574 },
  { x: 1352, y: 590 },
  { x: 148, y: 582 },
]
</script>

<template>
  <svg viewBox="0 0 1440 640" preserveAspectRatio="xMaxYMax slice" aria-hidden="true">
    <!-- On a narrow screen the form would cover the moon. -->
    <g class="max-sm:hidden">
      <circle cx="1010" cy="190" r="112" fill="#ffe9a6" />
      <path d="M948 150q18-14 34 2t-8 28-34-8 8-22zM1040 228q22-10 32 8t-18 24-28-12 14-20zM1050 128q10-6 16 3t-7 13-15-5 6-11z" fill="#f0cf77" />
    </g>
    <path v-for="fir in far" :key="fir.x" :d="FIR_PATH" :transform="`translate(${fir.x} ${fir.y}) scale(${fir.scale})`" fill="#19405a" />
    <path d="M0 640V436Q360 404 720 440T1440 420V640Z" fill="#19405a" />
    <path d="M0 640V500Q300 540 640 508T1440 500V640Z" fill="#28546a" />
    <g v-for="house in houses" :key="house.place" :transform="`translate(${house.x} ${house.y}) scale(${house.size})`">
      <PlaceGlyph :place="house.place" />
    </g>
    <path d="M0 640V612Q400 566 760 600T1440 606V640Z" fill="#0f2b3b" />
    <g v-for="fir in near" :key="fir.x" :transform="`translate(${fir.x} ${fir.y}) scale(${fir.scale})`">
      <path :d="FIR_PATH" fill="#0f2b3b" />
      <path :d="FIR_CUT_PATH" fill="#1a4354" />
    </g>
    <g v-for="pair in eyes" :key="pair.x" class="eyes" :transform="`translate(${pair.x} ${pair.y})`" fill="#f4c443">
      <path d="M-13-4q8 0 10 6-9 2-10-6zM13-4q-8 0-10 6 9 2 10-6z" />
    </g>
  </svg>
</template>

<style scoped>
/* The eyes blink, now and then. */
.eyes path {
  transform-box: fill-box;
  transform-origin: center;
  animation: blink 7s infinite;
}
.eyes:nth-of-type(even) path {
  animation-delay: -3s;
}
@keyframes blink {
  0%, 94%, 100% { transform: scaleY(1); }
  97% { transform: scaleY(0.05); }
}
</style>
