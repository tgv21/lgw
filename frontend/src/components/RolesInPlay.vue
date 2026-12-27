<script setup lang="ts">
// The roles still in play: how many living players have each role, without saying who. Hidden while the game
// runs when the lobby chose so (the backend then sends no count), or replaced by the size of each team.
import { computed } from 'vue'
import type { Game, GameRole } from '../api/types'
import { roleColor, roleLabel, teamColor, teamCounts } from '../lib/game'

const props = withDefaults(defineProps<{ game: Game; roles?: GameRole[] | null }>(), { roles: null })

const entries = computed(() =>
  Object.entries(props.game.rolesInPlay ?? {})
    .filter(([, count]) => count > 0)
    .map(([role, count]) => ({ role, count })),
)
const baseTeam = (role: string) => props.roles?.find((r) => r.name === role)?.baseTeam ?? null
const teams = computed(() => (!props.game.rolesInPlay && props.game.teamsInPlay ? teamCounts(props.game.teamsInPlay) : null))
const running = computed(() => props.game.status === 'RUNNING')
</script>

<template>
  <div data-test="roles-in-play">
    <h2 class="heading">{{ teams ? 'Camps encore en jeu' : running ? 'Rôles encore en jeu' : 'Rôles restants' }}</h2>
    <template v-if="teams">
      <ul class="mt-2 flex flex-wrap gap-x-4 gap-y-1" data-test="teams-in-play">
        <li v-for="entry in teams" :key="entry.team" class="text-sm" :data-team="entry.team">
          <span class="font-bold">{{ entry.count }}</span> <span :class="teamColor(entry.team)" class="font-bold">{{ entry.label }}</span>
        </li>
      </ul>
      <p class="mt-1 text-xs text-ink-soft">Les rôles exacts sont cachés pour cette partie.</p>
    </template>
    <p v-else-if="!game.rolesInPlay" class="mt-2 text-sm italic text-ink-soft" data-test="composition-hidden">
      La composition est cachée pour cette partie.
    </p>
    <p v-else-if="!entries.length" class="mt-2 text-sm text-ink-soft">Plus personne n'est en vie.</p>
    <ul v-else class="mt-2 flex flex-wrap gap-x-4 gap-y-1">
      <li
        v-for="entry in entries"
        :key="entry.role"
        class="text-sm"
        :data-role="entry.role"
      >
        <span class="font-bold">{{ entry.count }}</span> <span :class="roleColor(entry.role, baseTeam(entry.role))" class="font-bold">{{ roleLabel(entry.role, entry.count > 1) }}</span>
      </li>
    </ul>
  </div>
</template>
