<script setup lang="ts">
// Whether a player is in the voice channels of the game on Discord: a green or a red disc at the corner of their
// avatar (the parent is `relative`), with a microphone, crossed out or not, for who does not tell the colors apart.
// Nothing when `inVoice`, the players in voice, is unknown (no voice on this server).
import { computed } from 'vue'
import Icon from './Icon.vue'

const props = defineProps<{ playerId: string; inVoice?: string[] | null }>()

const connected = computed(() => props.inVoice?.includes(props.playerId) ?? false)
const label = computed(() => (connected.value ? 'En vocal' : 'Pas en vocal'))
</script>

<template>
  <span
    v-if="inVoice"
    class="absolute -right-1.5 -bottom-1.5 inline-flex size-5 items-center justify-center rounded-full text-xs text-white ring-2 ring-panel"
    :class="connected ? 'bg-voice' : 'bg-wolf-fill'"
    role="img"
    :aria-label="label"
    :title="label"
    data-test="voice"
    :data-connected="connected"
  >
    <Icon :name="connected ? 'mic' : 'micOff'" class="align-baseline!" />
  </span>
</template>
