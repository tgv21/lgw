<script setup lang="ts">
// The emblem of a side, in the frame of the role: a house, the paw of a wolf, a dagger, a heart.
defineProps<{ team: string | null | undefined }>()
</script>

<template>
  <svg viewBox="0 0 48 48" fill="currentColor" aria-hidden="true">
    <template v-if="team === 'WEREWOLF'">
      <ellipse cx="10" cy="22" rx="4.500" ry="6.500" transform="rotate(-22 10 22)" />
      <ellipse cx="19" cy="14" rx="4.700" ry="7" transform="rotate(-8 19 14)" />
      <ellipse cx="29" cy="14" rx="4.700" ry="7" transform="rotate(8 29 14)" />
      <ellipse cx="38" cy="22" rx="4.500" ry="6.500" transform="rotate(22 38 22)" />
      <path d="M24 23c6 0 13 9 12 14-1 6-7 4-12 4s-11 2-12-4c-1-5 6-14 12-14z" />
    </template>
    <path v-else-if="team === 'SOLO'" d="M24 46 19 36V17h10v19zM12 12h24v4H12zM21.500 3h5v8h-5z" />
    <path v-else-if="team === 'COUPLE'" d="M24 42C10 32 5 25 5 17.500 5 11 10 7 15 7c4 0 7 2 9 5.500C26 9 29 7 33 7c5 0 10 4 10 10.500C43 25 38 32 24 42z" />
    <path v-else-if="team" fill-rule="evenodd" d="M4 25 24 6l20 19h-5v17H9V25zM20 42h8V31h-8z" />
  </svg>
</template>
