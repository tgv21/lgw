<script setup lang="ts">
// The players of a game: name, role when known, place when seen, alive or dead (and by whom, when known);
// the werewolf's "Dévorer" buttons at night.
import { ref } from 'vue'
import type { Game, Player } from '../api/types'
import PlayerToken from './PlayerToken.vue'
import { canDevour, findPlayer, isHidden, roleColor, roleLabel } from '../lib/game'

const props = withDefaults(defineProps<{ game: Game; meId?: string | null; busy?: boolean; usedTonight?: boolean }>(), {
  meId: null,
  busy: false,
  usedTonight: false,
})
const emit = defineEmits<{ devour: [playerId: string] }>()

/** The player whose devouring waits for confirmation. */
const confirming = ref<string | null>(null)

function onDevour(player: Player) {
  if (confirming.value === player.id) {
    confirming.value = null
    emit('devour', player.id)
  } else {
    confirming.value = player.id
  }
}

function killerName(player: Player): string | null {
  if (!player.killedBy) return null
  return player.killedBy === props.meId ? 'toi' : (findPlayer(props.game, player.killedBy)?.name ?? player.killedBy)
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
          <span v-if="player.role" :class="roleColor(player.role, player.team)">{{ roleLabel(player.role) }}</span>
          <span v-else class="italic">Rôle inconnu</span>
          ·
          <span v-if="isHidden(player)" class="italic">lieu inconnu</span>
          <span v-else-if="player.alive">{{ player.position }}</span>
          <span v-else class="text-blood-400">mort<template v-if="killerName(player)"> (tué par {{ killerName(player) }})</template></span>
        </p>
      </div>
      <button
        v-if="canDevour(game, meId, player, usedTonight)"
        class="px-3 py-1.5 text-xs"
        :class="confirming === player.id ? 'btn-danger' : 'btn-ghost'"
        :disabled="busy"
        @click="onDevour(player)"
        @blur="confirming = null"
      >
        {{ confirming === player.id ? 'Confirmer ?' : 'Dévorer' }}
      </button>
    </li>
  </ul>
</template>
