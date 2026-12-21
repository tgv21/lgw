<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { api } from '../api/lgw'
import type { Lobby, MapSummary } from '../api/types'
import { session } from '../auth/session'
import { useLive } from '../composables/useLive'
import { toastError } from '../composables/useToast'
import { describePlayerCounts } from '../lib/game'
import PlayerToken from '../components/PlayerToken.vue'

const router = useRouter()
const lobbies = ref<Lobby[]>([])
const maps = ref<MapSummary[]>([])
const chosenMap = ref('')
const busy = ref(false)

const { error } = useLive<Lobby[]>({
  path: () => api.lobbiesEvents(),
  load: () => api.lobbies(),
  onData: (data) => (lobbies.value = data),
})

onMounted(async () => {
  try {
    maps.value = await api.maps()
    chosenMap.value = maps.value[0]?.name ?? ''
  } catch (e) {
    toastError(e)
  }
})

const selectedMap = computed(() => maps.value.find((m) => m.name === chosenMap.value))
const isMember = (lobby: Lobby) => lobby.members.some((m) => m.id === session.user?.id)
const open = computed(() => lobbies.value.filter((l) => l.status === 'WAITING' || isMember(l)))
const host = (lobby: Lobby) => lobby.members.find((m) => m.id === lobby.hostId)

async function create() {
  busy.value = true
  try {
    const lobby = await api.createLobby(chosenMap.value)
    router.push({ name: 'lobby', params: { id: lobby.id } })
  } catch (e) {
    toastError(e)
  } finally {
    busy.value = false
  }
}

async function enter(lobby: Lobby) {
  if (lobby.status === 'STARTED' && lobby.gameId) {
    router.push({ name: 'game', params: { id: lobby.gameId } })
    return
  }
  busy.value = true
  try {
    if (!isMember(lobby)) {
      await api.joinLobby(lobby.id)
    }
    router.push({ name: 'lobby', params: { id: lobby.id } })
  } catch (e) {
    toastError(e)
  } finally {
    busy.value = false
  }
}

function action(lobby: Lobby) {
  if (lobby.status === 'STARTED') return 'Voir la partie'
  return isMember(lobby) ? 'Ouvrir' : 'Rejoindre'
}
</script>

<template>
  <div class="grid gap-6 lg:grid-cols-[1fr_22rem]">
    <section>
      <h1 class="font-display text-3xl text-moon-300">Salons</h1>
      <p class="mt-1 text-sm text-slate-400">Rejoins un salon, ou crées-en un et attends tes voisins.</p>

      <p v-if="error" class="mt-6 text-sm text-blood-400">Impossible de lire les salons : {{ error.message }}</p>
      <div v-else-if="open.length === 0" class="card mt-6 text-center text-slate-400">
        Aucun salon ouvert pour l'instant. Crée le premier !
      </div>

      <ul class="mt-6 space-y-3">
        <li v-for="lobby in open" :key="lobby.id" class="card flex flex-wrap items-center gap-4" :data-lobby="lobby.id">
          <div class="flex -space-x-2">
            <PlayerToken v-for="m in lobby.members.slice(0, 6)" :id="m.id" :key="m.id" :name="m.name" :avatar-url="m.avatarUrl" />
          </div>
          <div class="min-w-0 flex-1">
            <p class="font-semibold">
              Salon de {{ host(lobby)?.name ?? '?' }}
              <span v-if="lobby.status === 'STARTED'" class="ml-2 rounded-full bg-blood-500/20 px-2 py-0.5 text-xs text-blood-400">en jeu</span>
            </p>
            <p class="text-sm text-slate-400">
              Carte <span class="text-slate-200">{{ lobby.map }}</span> · {{ lobby.members.length }} joueur{{ lobby.members.length > 1 ? 's' : '' }}
            </p>
          </div>
          <button class="btn-primary" :disabled="busy" @click="enter(lobby)">{{ action(lobby) }}</button>
        </li>
      </ul>
    </section>

    <aside class="card h-fit">
      <h2 class="font-display text-xl text-moon-300">Nouveau salon</h2>
      <form class="mt-4 space-y-4" @submit.prevent="create">
        <div>
          <label class="label" for="map">Carte</label>
          <select id="map" v-model="chosenMap" class="input">
            <option v-for="m in maps" :key="m.name" :value="m.name">{{ m.name }} ({{ describePlayerCounts(m.playerCounts) }})</option>
          </select>
          <p v-if="selectedMap" class="mt-2 text-xs text-slate-400">{{ selectedMap.description }}</p>
          <p v-if="maps.length === 0" class="mt-2 text-xs text-blood-400">Aucune carte : le core est-il lancé ?</p>
        </div>
        <button class="btn-primary w-full" :disabled="busy || !chosenMap">Créer le salon</button>
      </form>
    </aside>
  </div>
</template>
