<script setup lang="ts">
// The roles still in play: how many living players have each role, without saying who. Hidden while the game
// runs when the lobby chose so (the backend then sends no count).
import { computed } from 'vue'
import type { Game, GameRole } from '../api/types'
import { roleColor, roleLabel } from '../lib/game'

const props = withDefaults(defineProps<{ game: Game; roles?: GameRole[] | null }>(), { roles: null })

const entries = computed(() =>
  Object.entries(props.game.rolesInPlay ?? {})
    .filter(([, count]) => count > 0)
    .map(([role, count]) => ({ role, count })),
)
const baseTeam = (role: string) => props.roles?.find((r) => r.name === role)?.baseTeam ?? null
const running = computed(() => props.game.status === 'RUNNING')
</script>

<template>
  <div data-test="roles-in-play">
    <h2 class="label">{{ running ? 'Rôles encore en jeu' : 'Rôles restants' }}</h2>
    <p v-if="!game.rolesInPlay" class="mt-2 text-sm italic text-slate-400" data-test="composition-hidden">
      La composition est cachée pour cette partie.
    </p>
    <p v-else-if="!entries.length" class="mt-2 text-sm text-slate-400">Plus personne n'est en vie.</p>
    <ul v-else class="mt-2 flex flex-wrap gap-2">
      <li
        v-for="entry in entries"
        :key="entry.role"
        class="rounded-xl bg-night-800/70 px-3 py-1.5 text-sm"
        :data-role="entry.role"
      >
        <span class="font-bold">{{ entry.count }}</span> <span :class="roleColor(entry.role, baseTeam(entry.role))" class="font-semibold">{{ roleLabel(entry.role, entry.count > 1) }}</span>
      </li>
    </ul>
  </div>
</template>
