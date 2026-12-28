<script setup lang="ts">
// What the mayor has to choose now: during a tie, which of the tied players is eliminated (the others are told that the
// mayor decides); once dead, and their corpse gone, who takes their place (drawn at
// random when the time is up). A choice is final: it is confirmed.
import { computed, ref, watch } from 'vue'
import type { Game, Player } from '../api/types'
import { canNameSuccessor, findPlayer, formatCountdown, isMayor, phaseLeftMs } from '../lib/game'
import Icon from './Icon.vue'

const props = defineProps<{ game: Game; meId?: string | null; busy?: boolean; now: number }>()
const emit = defineEmits<{ breakTie: [playerId: string]; successor: [playerId: string] }>()

type Choice = 'tie' | 'successor'

const running = computed(() => props.game.status === 'RUNNING')
const tied = computed(() => (running.value ? (props.game.mayor?.tied ?? []) : []))
const choice = computed<Choice | null>(() => {
  if (tied.value.length && isMayor(props.game, props.meId) && findPlayer(props.game, props.meId)?.alive) return 'tie'
  return running.value && props.game.mayor?.successionEndsAt ? 'successor' : null
})
const timeLeft = computed(() =>
  formatCountdown(phaseLeftMs(choice.value === 'successor' ? props.game.mayor?.successionEndsAt : props.game.phaseEndsAt, props.now)),
)
const candidates = computed<Player[]>(() =>
  props.game.players.filter((p) => (choice.value === 'tie' ? p.alive && tied.value.includes(p.id) : canNameSuccessor(props.game, props.meId, p))),
)
const nameOf = (id: string) => (id === props.meId ? 'toi' : (findPlayer(props.game, id)?.name ?? id))

/** The player waiting for confirmation. */
const confirming = ref<string | null>(null)
watch(choice, () => (confirming.value = null))

function choose(playerId: string) {
  if (confirming.value !== playerId) {
    confirming.value = playerId
    return
  }
  confirming.value = null
  if (choice.value === 'tie') emit('breakTie', playerId)
  else emit('successor', playerId)
}
</script>

<template>
  <section v-if="choice || tied.length" class="card flex items-start gap-3 border-2 border-accent" role="status" data-test="mayor-choice">
    <Icon name="mayor" class="text-4xl text-accent" />
    <div class="min-w-0 flex-1">
      <h2 class="font-display text-2xl font-medium text-accent">
        {{ choice === 'tie' ? 'Égalité : à toi de trancher' : choice === 'successor' ? 'Choisis le prochain maire' : 'Égalité : le maire tranche' }}
      </h2>
      <p class="text-sm text-ink">
        <template v-if="choice === 'tie'">Choisis qui est éliminé. Sans choix de ta part, personne ne l'est.</template>
        <template v-else-if="choice === 'successor'">Tu es mort : désigne le joueur vivant qui te remplace. Sans choix de ta part, il sera tiré au sort.</template>
        <template v-else>{{ nameOf(game.mayor!.playerId) }} choisit qui est éliminé : {{ tied.map(nameOf).join(', ') }}.</template>
        <span class="font-bold text-accent tabular-nums" aria-live="off">{{ ' ' }}Encore {{ timeLeft }}.</span>
      </p>
      <div v-if="choice" class="mt-3 flex flex-wrap gap-2">
        <button
          v-for="player in candidates"
          :key="player.id"
          type="button"
          class="px-3 py-1.5 text-sm"
          :class="confirming !== player.id ? 'btn-ghost' : choice === 'tie' ? 'btn-danger' : 'btn-primary'"
          :disabled="busy"
          :data-candidate="player.id"
          @click="choose(player.id)"
          @blur="confirming = null"
        >
          {{ confirming === player.id ? `Confirmer ${player.name} ?` : player.name }}<template v-if="player.id === meId && confirming !== player.id"> (toi)</template>
        </button>
      </div>
    </div>
  </section>
</template>
