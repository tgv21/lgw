<script setup lang="ts">
// The players of a game: name, role when known, place when seen, alive or dead (and how, when known), who
// voted today; the "Voter" buttons by day and the werewolf's "Dévorer" buttons at night.
import { ref } from 'vue'
import type { Game, GameRole, Player } from '../api/types'
import PlayerToken from './PlayerToken.vue'
import { canDevour, canVote, deathLabel, findPlayer, isHidden, roleColor, roleLabel } from '../lib/game'

const props = withDefaults(
  defineProps<{ game: Game; meId?: string | null; busy?: boolean; usedTonight?: boolean; roles?: GameRole[] | null }>(),
  {
    meId: null,
    busy: false,
    usedTonight: false,
    roles: null,
  },
)
const emit = defineEmits<{ devour: [playerId: string]; vote: [playerId: string] }>()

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

/** Against whom the viewer voted today. */
const myVote = () => findPlayer(props.game, props.meId)?.votedFor ?? null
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
          <span v-else class="text-blood-400">mort<template v-if="deathLabel(game, player, meId)"> ({{ deathLabel(game, player, meId) }})</template></span>
          <template v-if="game.status === 'RUNNING' && game.phase === 'DAY' && player.alive && player.voted">
            · <span class="text-moon-300" data-test="voted">a voté</span>
          </template>
        </p>
      </div>
      <span v-if="myVote() === player.id && game.status === 'RUNNING'" class="text-xs font-semibold text-moon-300" data-test="my-vote">🗳️ ton vote</span>
      <button
        v-if="canVote(game, meId, player, roles)"
        class="btn-ghost px-3 py-1.5 text-xs"
        :disabled="busy"
        data-test="vote"
        @click="emit('vote', player.id)"
      >
        {{ myVote() ? 'Voter plutôt' : 'Voter' }}
      </button>
      <button
        v-if="canDevour(game, meId, player, usedTonight)"
        class="px-3 py-1.5 text-xs"
        :class="confirming === player.id ? 'btn-danger' : 'btn-ghost'"
        :disabled="busy"
        data-test="devour"
        @click="onDevour(player)"
        @blur="confirming = null"
      >
        {{ confirming === player.id ? 'Confirmer ?' : 'Dévorer' }}
      </button>
    </li>
  </ul>
</template>
