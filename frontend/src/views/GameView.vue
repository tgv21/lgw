<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { api } from '../api/lgw.js'
import { session } from '../auth/session.js'
import { usePolling } from '../composables/usePolling.js'
import { toastError } from '../composables/useToast.js'
import { findPlayer, MOVE_COOLDOWN_MS, teamLabel, TEAMS } from '../lib/game.js'
import MapBoard from '../components/MapBoard.vue'
import PlayerList from '../components/PlayerList.vue'

const props = defineProps({ id: { type: String, required: true } })

const game = ref(null)
const map = ref(null)
const busy = ref(false)
const lastMoveAt = ref(0)
const now = ref(Date.now())

const { error } = usePolling(async () => {
  game.value = await api.game(props.id)
  if (!map.value) {
    map.value = await api.gameMap(props.id)
  }
})

let clock
onMounted(() => {
  clock = setInterval(() => (now.value = Date.now()), 200)
})
onBeforeUnmount(() => clearInterval(clock))

const meId = computed(() => session.user?.id)
const me = computed(() => findPlayer(game.value, meId.value))
const running = computed(() => game.value?.status === 'RUNNING')
const cooldownLeft = computed(() => Math.max(0, lastMoveAt.value + MOVE_COOLDOWN_MS - now.value))
const allies = computed(() =>
  me.value?.team === 'WEREWOLF'
    ? game.value.players.filter((p) => p.team === 'WEREWOLF' && p.id !== meId.value)
    : [],
)
const iWon = computed(() => game.value?.winners?.includes(meId.value))
const alive = computed(() => game.value?.players.filter((p) => p.alive).length ?? 0)

async function act(action) {
  busy.value = true
  try {
    game.value = await action()
    return true
  } catch (e) {
    toastError(e)
    return false
  } finally {
    busy.value = false
  }
}

async function move(place) {
  if (await act(() => api.move(props.id, place))) {
    lastMoveAt.value = Date.now()
  }
}

const kill = (target) => act(() => api.kill(props.id, target))
</script>

<template>
  <div v-if="!game && error" class="card text-center">
    <p class="text-blood-400">{{ error.status === 404 ? "Cette partie n'existe pas." : error.message }}</p>
    <RouterLink :to="{ name: 'lobbies' }" class="btn-ghost mt-4">Retour aux salons</RouterLink>
  </div>

  <div v-else-if="game" class="space-y-6">
    <!-- End of the game -->
    <div
      v-if="game.status === 'ENDED'"
      class="card border-moon-400/60 text-center"
      data-test="game-over"
    >
      <p class="font-display text-3xl" :class="TEAMS[game.winningTeam]?.color">
        Les {{ teamLabel(game.winningTeam, true) }} ont gagné !
      </p>
      <p class="mt-2 text-slate-300">
        {{ iWon ? 'Victoire ! 🌕' : me ? 'Défaite…' : '' }}
        Gagnants : {{ game.players.filter((p) => game.winners.includes(p.id)).map((p) => p.name).join(', ') }}
      </p>
      <RouterLink :to="{ name: 'lobbies' }" class="btn-primary mt-4">Nouvelle partie</RouterLink>
    </div>
    <div v-else-if="game.status === 'INTERRUPTED'" class="card border-blood-500/60 text-center text-blood-400">
      Partie interrompue : {{ game.interruptionReason }}
    </div>

    <div class="grid gap-6 lg:grid-cols-[1fr_22rem]">
      <section class="card p-3 sm:p-4">
        <div class="flex flex-wrap items-center justify-between gap-2 px-2 pb-2">
          <h1 class="font-display text-2xl text-moon-300">{{ game.map }}</h1>
          <p class="text-sm text-slate-400">
            {{ alive }} vivant{{ alive > 1 ? 's' : '' }}
            <template v-if="running && me?.alive">
              ·
              <span v-if="cooldownLeft > 0" class="text-moon-300">déplacement possible dans {{ Math.ceil(cooldownLeft / 1000) }} s</span>
              <span v-else>clique sur un lieu en pointillés pour t'y rendre</span>
            </template>
          </p>
        </div>
        <MapBoard v-if="map" :map="map" :game="game" :me-id="meId" :cooldown-left="cooldownLeft" :busy="busy" @move="move" />
        <p v-else class="p-8 text-center text-slate-400">Chargement de la carte…</p>
      </section>

      <aside class="space-y-6">
        <div v-if="me" class="card" data-test="my-role">
          <p class="label">Ton rôle</p>
          <p class="font-display text-2xl" :class="TEAMS[me.team]?.color">{{ teamLabel(me.team) }}</p>
          <p v-if="!me.alive" class="mt-1 text-sm text-blood-400">Tu es mort. Tu observes la suite en silence.</p>
          <p v-else-if="me.team === 'WEREWOLF'" class="mt-1 text-sm text-slate-300">
            <template v-if="allies.length">Ta meute : {{ allies.map((p) => p.name).join(', ') }}.</template>
            <template v-else>Tu chasses seul.</template>
            Élimine les villageois sans te faire démasquer.
          </p>
          <p v-else class="mt-1 text-sm text-slate-300">Démasque et élimine les loups-garous.</p>
          <p v-if="me.alive" class="mt-2 text-sm text-slate-400">Tu es sur <span class="text-slate-200">{{ me.position }}</span>.</p>
        </div>
        <div v-else class="card text-sm text-slate-400">Tu regardes cette partie en spectateur.</div>

        <div class="card">
          <h2 class="label">Joueurs</h2>
          <PlayerList :game="game" :me-id="meId" :busy="busy" @kill="kill" />
        </div>
      </aside>
    </div>
  </div>
</template>
