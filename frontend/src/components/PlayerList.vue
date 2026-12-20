<script setup>
// The players of a game: name, team when known, place, alive or dead; kill buttons.
import { ref } from 'vue'
import PlayerToken from './PlayerToken.vue'
import { canKill, teamLabel, TEAMS } from '../lib/game.js'

const props = defineProps({
  game: { type: Object, required: true },
  meId: { type: String, default: null },
  busy: { type: Boolean, default: false },
})
const emit = defineEmits(['kill'])

/** The player whose kill waits for confirmation. */
const confirming = ref(null)

function onKill(player) {
  if (confirming.value === player.id) {
    confirming.value = null
    emit('kill', player.id)
  } else {
    confirming.value = player.id
  }
}
</script>

<template>
  <ul class="divide-y divide-night-700/70">
    <li v-for="player in game.players" :key="player.id" class="flex items-center gap-3 py-2.5" :data-player="player.id">
      <PlayerToken :id="player.id" :name="player.name" :avatar-url="player.avatarUrl" :dead="!player.alive" />
      <div class="min-w-0 flex-1">
        <p class="truncate text-sm font-semibold" :class="!player.alive && 'text-slate-500 line-through'">
          {{ player.name }}
          <span v-if="player.id === meId" class="font-normal text-moon-400">(toi)</span>
        </p>
        <p class="text-xs text-slate-400">
          <span v-if="player.team" :class="TEAMS[player.team]?.color">{{ teamLabel(player.team) }}</span>
          <span v-else class="italic">Rôle inconnu</span>
          ·
          <span v-if="player.alive">{{ player.position }}</span>
          <span v-else class="text-blood-400">mort</span>
        </p>
      </div>
      <button
        v-if="canKill(game, meId, player)"
        class="px-3 py-1.5 text-xs"
        :class="confirming === player.id ? 'btn-danger' : 'btn-ghost'"
        :disabled="busy"
        @click="onKill(player)"
        @blur="confirming = null"
      >
        {{ confirming === player.id ? 'Confirmer ?' : 'Tuer' }}
      </button>
    </li>
  </ul>
</template>
