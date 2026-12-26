<script setup lang="ts">
// The drawing of a place, in the flat colors of a printed village (`--print-…`, style.css): the windows are lit at
// night. To be used inside an <svg>: 48 × 48 around the origin. A place without its own drawing is a house.
defineProps<{ place: string }>()
</script>

<template>
  <g transform="translate(-24 -24)" stroke-linejoin="round" stroke-linecap="round" aria-hidden="true" class="glyph">
    <template v-if="place === 'well'">
      <path class="dark" d="M14 16h3v16h-3zM31 16h3v16h-3z" />
      <path class="roof" d="M8 18 24 6l16 12z" />
      <path class="ink" d="M24 18v7" />
      <path class="dark" d="M21 25h6l-1 5h-4z" />
      <path class="wall" d="M11 31h26v11H11z" />
      <path class="ink" d="M11 36.500h26M20 31v5.500M29 31v5.500M15.500 36.500V42M24.500 36.500V42M33 36.500V42" />
    </template>

    <template v-else-if="place === 'barn'">
      <path class="roof" d="M8 24h32v18H8z" />
      <path class="dark" d="M4 26 10 14 24 6l14 8 6 12h-5L24 12 9 26z" />
      <path class="wall" d="M17 28h14v14H17z" />
      <path class="ink" d="M17 28l14 14M31 28 17 42" />
      <path class="window" d="M21.500 17h5v5h-5z" />
    </template>

    <template v-else-if="place === 'orchard'">
      <path class="dark" d="M12 28h3v14h-3zM33 28h3v14h-3zM22.500 20h3v18h-3z" />
      <circle class="leaf" cx="24" cy="14" r="10" />
      <circle class="leaf" cx="13" cy="25" r="9.500" />
      <circle class="leaf" cx="35" cy="25" r="9.500" />
      <g class="roof">
        <circle cx="21" cy="12" r="2" /><circle cx="28" cy="16" r="2" /><circle cx="10" cy="24" r="2" />
        <circle cx="16" cy="28" r="2" /><circle cx="33" cy="22" r="2" /><circle cx="38" cy="27" r="2" />
      </g>
    </template>

    <template v-else-if="place === 'chapel'">
      <path class="ink" d="M24 1v7M21 3.500h6" />
      <path class="wall" d="M20 11h8v10h-8zM12 26h24v16H12z" />
      <path class="roof" d="M18 12l6-6 6 6zM8 28l16-13 16 13z" />
      <path class="dark" d="M20 42v-7a4 4 0 0 1 8 0v7z" />
      <path class="window" d="M14.500 37v-4a1.700 1.700 0 0 1 3.400 0v4zM30.100 37v-4a1.700 1.700 0 0 1 3.400 0v4z" />
    </template>

    <template v-else-if="place === 'church'">
      <path class="ink" d="M13 0v6M10.500 2.500h5" />
      <path class="wall" d="M20 27h25v15H20zM6 19h14v23H6z" />
      <path class="roof" d="M20 28l4-9h19l4 9z" />
      <path class="roof" d="M4 20l9-15 9 15z" />
      <path class="window" d="M11 29v-4a2 2 0 0 1 4 0v4zM25 37v-3a2 2 0 0 1 4 0v3zM32 37v-3a2 2 0 0 1 4 0v3zM39 37v-3a2 2 0 0 1 4 0v3z" />
      <path class="dark" d="M10 42v-6a3 3 0 0 1 6 0v6z" />
    </template>

    <template v-else-if="place === 'tavern'">
      <path class="wall" d="M6 22h27v20H6z" />
      <path class="ink" d="M6 31h27M15 22v9M24 22v9" />
      <path class="roof" d="M2 24l8-14h19l8 14z" />
      <path class="dark" d="M16.500 42v-8h6v8z" />
      <path class="window" d="M8.500 34h5v4h-5zM25.500 34h5v4h-5z" />
      <path class="ink" d="M33 27h12M41 27v3" />
      <path class="straw" d="M37 30h7v8h-7z" />
      <path class="ink" d="M44 32h2.500v4H44" />
    </template>

    <template v-else-if="place === 'mill'">
      <path class="wall" d="M15 42l3-23h12l3 23z" />
      <path class="roof" d="M16 20l8-10 8 10z" />
      <path class="dark" d="M21 42v-7h6v7z" />
      <path class="window" d="M22 26h4v4h-4z" />
      <g transform="rotate(20 24 18)">
        <path class="ink" d="M24 0v36M6 18h36" />
        <path class="straw" d="M24 1h5v13h-5zM24 22h-5v13h5zM41 18v5H28v-5zM7 18v-5h13v5z" />
      </g>
    </template>

    <template v-else-if="place === 'farm'">
      <path class="wall" d="M5 27h25v15H5z" />
      <path class="roof" d="M1 29l7-13h19l7 13z" />
      <path class="dark" d="M14 42v-9h7v9z" />
      <path class="window" d="M7.500 33h4v4h-4zM23.500 33h4v4h-4z" />
      <path class="straw" d="M31 42q-1-17 8-19 9 2 8 19z" />
      <path class="ink" d="M35 40l2-10M39 41V27M43 40l-2-10" />
    </template>

    <template v-else-if="place === 'forest'">
      <path class="dark" d="M11 36h3v6h-3zM34 36h3v6h-3zM22.500 36h3v8h-3z" />
      <path class="leaf" d="M12.500 10l8 14h-4l5 13h-18l5-13h-4zM35.500 10l8 14h-4l5 13h-18l5-13h-4z" />
      <path class="leaf" d="M24 3l9 16h-4l7 20H12l7-20h-4z" />
    </template>

    <template v-else-if="place === 'river'">
      <path class="water" d="M2 26q5.500-5 11 0t11 0 11 0 11 0v16H2z" />
      <path class="foam" d="M5 32q4-3.500 8 0t8 0M26 37q4-3.500 8 0t8 0" />
      <path class="wall" d="M3 24q21-20 42 0v6h-5q-16-14-32 0H3z" />
      <path class="ink" d="M4 18q20-17 40 0M11 13v7M24 9.500V15M37 13v7" />
    </template>

    <template v-else-if="place === 'cemetery'">
      <path class="wall" d="M5 41V24a6 6 0 0 1 12 0v17zM33 41V29a5.500 5.500 0 0 1 11 0v12z" />
      <path class="ink" d="M8.500 25h5M8.500 29h5M36 31h5" />
      <path class="dark" d="M23 8h4v8h7v4h-7v21h-4V20h-7v-4h7z" />
      <path class="leaf" d="M2 42q5-4 9 0 5-4 10 0 5-4 10 0 6-4 15 0z" />
    </template>

    <template v-else-if="place === 'square'">
      <!-- A fountain: the jet falls into the bowl, the bowl overflows into the basin. -->
      <ellipse class="wall" cx="24" cy="33" rx="21" ry="5.500" />
      <ellipse class="water" cx="24" cy="33.500" rx="17.500" ry="3.500" />
      <path class="wall" d="M21 22h6l2 12.500H19z" />
      <path class="water" d="M13.500 18.500Q9 21 9 33.500M34.500 18.500Q39 21 39 33.500" fill="none" />
      <path class="water" d="M24 16V5M24 6q-7-3-7 10M24 6q7-3 7 10" fill="none" />
      <path class="wall" d="M11 16h26q-1 8.500-13 8.500T11 16z" />
      <path class="wall" d="M3 33a21 5.500 0 0 0 42 0l-2.500 8.500q-18.500 5-37 0z" />
    </template>

    <template v-else>
      <path class="wall" d="M10 24h28v18H10z" />
      <path class="roof" d="M5 26 24 8l19 18z" />
      <path class="dark" d="M21 42v-9h7v9z" />
      <path class="window" d="M13 31h5v5h-5zM31 31h5v5h-5z" />
    </template>
  </g>
</template>

<style scoped>
.dark { fill: var(--print-dark); }
.roof { fill: var(--print-roof); }
.wall { fill: var(--print-wall); }
.straw { fill: var(--print-straw); }
.leaf { fill: var(--print-leaf); }
.window { fill: var(--print-window); }
.water { fill: var(--print-water); }
.water[fill="none"] { fill: none; stroke: var(--print-water); stroke-width: 2.5; }
.foam { fill: none; stroke: var(--print-wall); stroke-width: 1.8; }
.ink { fill: none; stroke: var(--print-dark); stroke-width: 1.6; }
/* The black contour of the engraving. */
.roof, .wall, .straw, .leaf, .water:not([fill]) { stroke: var(--print-dark); stroke-width: 1.4; }
</style>
