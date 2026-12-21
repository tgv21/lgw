<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { api } from '../api/lgw'
import type { Lobby, LobbyStatus, MapSummary } from '../api/types'
import { session } from '../auth/session'
import { usePolling } from '../composables/usePolling'
import { toast, toastError } from '../composables/useToast'
import { describePlayerCounts, teamColor, teamLabel, TEAMS } from '../lib/game'
import PlayerToken from '../components/PlayerToken.vue'

const props = defineProps<{ id: string }>()
const router = useRouter()

const lobby = ref<Lobby | null>(null)
const maps = ref<MapSummary[]>([])
const busy = ref(false)

const { error } = usePolling(async () => {
  lobby.value = await api.lobby(props.id)
})

onMounted(async () => {
  try {
    maps.value = await api.maps()
  } catch (e) {
    toastError(e)
  }
})

const me = computed(() => session.user?.id)
const isMember = computed(() => lobby.value?.members.some((m) => m.id === me.value) ?? false)
const isHost = computed(() => lobby.value?.hostId === me.value)
const map = computed(() => maps.value.find((m) => m.name === lobby.value?.map))
const waiting = computed(() => lobby.value?.status === 'WAITING')
const ready = computed(() => waiting.value && lobby.value?.problems.length === 0)

// The game started: every member goes to it.
watch(
  () => lobby.value?.gameId,
  (gameId) => {
    if (gameId && isMember.value) {
      router.replace({ name: 'game', params: { id: gameId } })
    }
  },
)

async function run(action: () => Promise<Lobby | null>, message?: string): Promise<Lobby | null | undefined> {
  busy.value = true
  try {
    const result = await action()
    if (result) lobby.value = result
    if (message) toast(message)
    return result
  } catch (e) {
    toastError(e)
  } finally {
    busy.value = false
  }
}

const join = () => run(() => api.joinLobby(props.id), 'Tu as rejoint le salon.')
const start = () => run(() => api.startLobby(props.id))

async function leave() {
  await run(() => api.leaveLobby(props.id))
  router.push({ name: 'lobbies' })
}

function changeMap(name: string) {
  const current = lobby.value
  if (!current) return
  run(() => api.updateLobby(props.id, name, current.customTeams ? current.teams : null))
}

function setCustomTeams(custom: boolean) {
  const current = lobby.value
  if (!current) return
  run(() => api.updateLobby(props.id, current.map, custom ? { ...current.teams } : null))
}

function changeTeam(team: string, delta: number) {
  const current = lobby.value
  if (!current) return
  const teams = { ...current.teams }
  teams[team] = Math.max(0, (teams[team] ?? 0) + delta)
  run(() => api.updateLobby(props.id, current.map, teams))
}

const statusText: Partial<Record<LobbyStatus, string>> = {
  STARTING: 'La partie démarre…',
  STARTED: 'La partie a commencé.',
  CLOSED: 'La partie est terminée : ce salon est fermé.',
}

const teamNames = computed(() => {
  const names = new Set(Object.keys(TEAMS))
  Object.keys(lobby.value?.teams ?? {}).forEach((t) => names.add(t))
  return [...names]
})
</script>

<template>
  <div v-if="!lobby && error" class="card text-center">
    <p class="text-blood-400">{{ error.status === 404 ? "Ce salon n'existe plus." : error.message }}</p>
    <RouterLink :to="{ name: 'lobbies' }" class="btn-ghost mt-4">Retour aux salons</RouterLink>
  </div>

  <div v-else-if="lobby" class="grid gap-6 lg:grid-cols-[1fr_24rem]">
    <section class="space-y-6">
      <div class="flex flex-wrap items-end justify-between gap-4">
        <div>
          <RouterLink :to="{ name: 'lobbies' }" class="text-sm text-slate-400 hover:text-moon-300">← Salons</RouterLink>
          <h1 class="mt-1 font-display text-3xl text-moon-300">Salon sur {{ lobby.map }}</h1>
          <p v-if="map" class="mt-1 text-sm text-slate-400">{{ map.description }} · {{ describePlayerCounts(map.playerCounts) }}</p>
        </div>
        <div class="flex gap-2">
          <button v-if="!isMember && waiting" class="btn-primary" :disabled="busy" @click="join">Rejoindre</button>
          <button v-if="isMember && waiting" class="btn-ghost" :disabled="busy" @click="leave">Quitter</button>
        </div>
      </div>

      <div class="card">
        <h2 class="label">Joueurs ({{ lobby.members.length }})</h2>
        <ul class="mt-3 grid gap-3 sm:grid-cols-2">
          <li v-for="m in lobby.members" :key="m.id" class="flex items-center gap-3 rounded-xl bg-night-800/70 px-3 py-2">
            <PlayerToken :id="m.id" :name="m.name" :avatar-url="m.avatarUrl" />
            <span class="flex-1 truncate font-semibold">{{ m.name }}</span>
            <span v-if="m.id === lobby.hostId" class="text-xs text-moon-400" title="Hôte du salon">👑 hôte</span>
            <span v-if="m.id === me" class="text-xs text-slate-400">toi</span>
          </li>
        </ul>
      </div>

      <div class="card">
        <h2 class="label">Rôles</h2>
        <div class="mt-3 flex flex-wrap gap-3">
          <div v-for="team in teamNames" :key="team" class="flex items-center gap-3 rounded-xl bg-night-800/70 px-4 py-2">
            <span :class="teamColor(team)" class="font-semibold">{{ teamLabel(team, true) }}</span>
            <button v-if="isHost && waiting && lobby.customTeams" class="btn-ghost h-7 w-7 p-0" :disabled="busy" :aria-label="`Un ${teamLabel(team)} de moins`" @click="changeTeam(team, -1)">−</button>
            <span class="w-6 text-center text-lg font-bold" :data-team="team">{{ lobby.teams[team] ?? 0 }}</span>
            <button v-if="isHost && waiting && lobby.customTeams" class="btn-ghost h-7 w-7 p-0" :disabled="busy" :aria-label="`Un ${teamLabel(team)} de plus`" @click="changeTeam(team, 1)">+</button>
          </div>
        </div>
        <p v-if="!lobby.customTeams" class="mt-3 text-xs text-slate-400">
          Répartition automatique : un loup-garou pour 4 joueurs, au moins un.
        </p>
      </div>
    </section>

    <aside class="space-y-6">
      <div v-if="isHost && waiting" class="card space-y-4">
        <h2 class="font-display text-xl text-moon-300">Réglages</h2>
        <div>
          <label class="label" for="lobby-map">Carte</label>
          <select id="lobby-map" class="input" :value="lobby.map" :disabled="busy" @change="changeMap(($event.target as HTMLSelectElement).value)">
            <option v-for="m in maps" :key="m.name" :value="m.name">{{ m.name }} ({{ describePlayerCounts(m.playerCounts) }})</option>
          </select>
        </div>
        <label class="flex items-center gap-2 text-sm">
          <input type="checkbox" class="h-4 w-4 accent-moon-400" :checked="lobby.customTeams" :disabled="busy" @change="setCustomTeams(($event.target as HTMLInputElement).checked)" />
          Choisir les rôles moi-même
        </label>
      </div>

      <div class="card space-y-4">
        <template v-if="waiting">
          <div v-if="lobby.problems.length">
            <h2 class="label">Pour lancer la partie</h2>
            <ul class="mt-2 space-y-1 text-sm text-moon-300">
              <li v-for="problem in lobby.problems" :key="problem">• {{ problem }}</li>
            </ul>
          </div>
          <p v-else class="text-sm text-emerald-300">Tout est prêt.</p>
          <button v-if="isHost" class="btn-primary w-full py-3" :disabled="busy || !ready" @click="start">Lancer la partie</button>
          <p v-else-if="isMember" class="text-sm text-slate-400">En attente de l'hôte…</p>
        </template>
        <template v-else>
          <p class="text-sm text-slate-300">{{ statusText[lobby.status] }}</p>
          <RouterLink v-if="lobby.gameId" :to="{ name: 'game', params: { id: lobby.gameId } }" class="btn-primary w-full">{{ lobby.status === 'CLOSED' ? 'Voir le résultat' : 'Voir la partie' }}</RouterLink>
        </template>
      </div>
    </aside>
  </div>
</template>
