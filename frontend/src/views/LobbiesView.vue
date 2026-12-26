<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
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

// Joining or creating another lobby abandons the game the player is still alive in: they die there, and their
// role is announced. They are warned, and asked to confirm.
const myGameId = computed(() => lobbies.value.find((l) => l.status === 'STARTED' && l.gameId && isMember(l))?.gameId ?? null)
/** The running game where the player is still alive, if any. */
const aliveIn = ref<string | null>(null)
watch(
  myGameId,
  async (gameId) => {
    aliveIn.value = null
    if (!gameId) return
    try {
      const game = await api.game(gameId)
      const me = game.players.find((p) => p.id === session.user?.id)
      if (gameId === myGameId.value && game.status === 'RUNNING' && me?.alive) aliveIn.value = gameId
    } catch {
      // No warning then: the backend still decides.
    }
  },
  { immediate: true },
)
/** What waits for the confirmation: a lobby id, or `new` for the creation. */
const confirming = ref<string | null>(null)

/** Whether the action may go on now; otherwise asks first for a confirmation. */
function confirmed(target: string): boolean {
  if (!aliveIn.value || confirming.value === target) {
    confirming.value = null
    return true
  }
  confirming.value = target
  return false
}

async function create() {
  if (!confirmed('new')) return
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
  if (!isMember(lobby) && !confirmed(lobby.id)) return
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
  if (confirming.value === lobby.id) return 'Quitter ma partie et rejoindre'
  return isMember(lobby) ? 'Ouvrir' : 'Rejoindre'
}
</script>

<template>
  <div class="grid gap-6 grid-cols-[minmax(0,1fr)] lg:grid-cols-[minmax(0,1fr)_22rem]">
    <section>
      <h1 class="font-display text-5xl leading-none font-medium">Salons</h1>
      <p class="mt-2 text-base text-ink-soft">Rejoins un salon, ou crées-en un et attends tes voisins.</p>

      <div v-if="aliveIn" class="card mt-6 flex flex-wrap items-center gap-4 border-2 border-accent" data-test="running-game">
        <p class="min-w-0 flex-1 text-sm text-ink max-sm:basis-full">
          <span class="font-bold text-accent">Tu joues encore une partie.</span>
          Rejoindre ou créer un autre salon t'y fera mourir, et ton rôle sera révélé à tous.
        </p>
        <RouterLink :to="{ name: 'game', params: { id: aliveIn } }" class="btn-primary">Reprendre la partie</RouterLink>
      </div>

      <p v-if="error" class="mt-6 text-sm text-wolf">Impossible de lire les salons : {{ error.message }}</p>
      <div v-else-if="open.length === 0" class="card mt-6 text-base">
        <p class="heading">Le village dort</p>
        <p class="mt-1 text-ink-soft">Aucun salon ouvert pour l'instant. Crée le premier !</p>
      </div>

      <ul v-if="open.length" class="mt-6 divide-y divide-line rounded-lg bg-panel px-5">
        <li v-for="lobby in open" :key="lobby.id" class="flex flex-wrap items-center gap-4 py-4" :data-lobby="lobby.id">
          <div class="flex -space-x-2 max-sm:basis-full">
            <PlayerToken v-for="m in lobby.members.slice(0, 6)" :id="m.id" :key="m.id" :name="m.name" :avatar-url="m.avatarUrl" />
          </div>
          <div class="min-w-0 flex-1">
            <p class="text-base font-bold">
              Salon de {{ host(lobby)?.name ?? '?' }}
              <span v-if="lobby.status === 'STARTED'" class="ml-2 rounded-sm bg-wolf-fill px-2 py-0.5 text-xs text-white">en jeu</span>
            </p>
            <p class="text-sm text-ink-soft">
              Carte <span class="text-ink">{{ lobby.map }}</span>, {{ lobby.members.length }} joueur{{ lobby.members.length > 1 ? 's' : '' }}
            </p>
          </div>
          <button
            :class="confirming === lobby.id ? 'btn-danger' : 'btn-primary'"
            :disabled="busy"
            @click="enter(lobby)"
            @blur="confirming === lobby.id && (confirming = null)"
          >
            {{ action(lobby) }}
          </button>
        </li>
      </ul>
    </section>

    <aside class="card h-fit">
      <h2 class="heading">Nouveau salon</h2>
      <form class="mt-4 space-y-4" @submit.prevent="create">
        <div>
          <label class="label" for="map">Carte</label>
          <select id="map" v-model="chosenMap" class="input">
            <option v-for="m in maps" :key="m.name" :value="m.name">{{ m.name }} ({{ describePlayerCounts(m.playerCounts) }})</option>
          </select>
          <p v-if="selectedMap" class="mt-2 text-xs text-ink-soft">{{ selectedMap.description }}</p>
          <p v-if="maps.length === 0" class="mt-2 text-xs text-wolf">Aucune carte : le core est-il lancé ?</p>
        </div>
        <button
          class="w-full"
          :class="confirming === 'new' ? 'btn-danger' : 'btn-primary'"
          :disabled="busy || !chosenMap"
          data-test="create"
          @blur="confirming === 'new' && (confirming = null)"
        >
          {{ confirming === 'new' ? 'Quitter ma partie et créer le salon' : 'Créer le salon' }}
        </button>
      </form>
    </aside>
  </div>
</template>
