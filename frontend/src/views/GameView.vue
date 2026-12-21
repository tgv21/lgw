<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { api } from '../api/lgw'
import type { Game, GameMap } from '../api/types'
import { session } from '../auth/session'
import { useLive } from '../composables/useLive'
import { toastError } from '../composables/useToast'
import {
  findPlayer,
  formatCountdown,
  MOVE_COOLDOWN_MS,
  NIGHT_KILL,
  phaseLabel,
  phaseLeftMs,
  roleColor,
  roleLabel,
  teamColor,
  teamLabel,
} from '../lib/game'
import MapBoard from '../components/MapBoard.vue'
import PlayerList from '../components/PlayerList.vue'

const props = defineProps<{ id: string }>()

const game = ref<Game | null>(null)
const map = ref<GameMap | null>(null)
const busy = ref(false)
const lastMoveAt = ref(0)
/** Day of the night when the viewer last devoured someone (the core allows once per night). */
const devouredOnNight = ref<number | null>(null)
const now = ref(Date.now())

const { error } = useLive<Game>({
  path: () => api.gameEvents(props.id),
  load: () => api.game(props.id),
  onData: (data) => {
    game.value = data
    loadMap()
  },
})

/** The map is read once, with the first state of the game. */
let mapRequested = false
async function loadMap() {
  if (mapRequested) return
  mapRequested = true
  try {
    map.value = await api.gameMap(props.id)
  } catch (e) {
    mapRequested = false
    toastError(e)
  }
}

let clock: ReturnType<typeof setInterval> | undefined
onMounted(() => {
  clock = setInterval(() => (now.value = Date.now()), 200)
})
onBeforeUnmount(() => clearInterval(clock))

const meId = computed(() => session.user?.id ?? null)
const me = computed(() => findPlayer(game.value, meId.value))
const running = computed(() => game.value?.status === 'RUNNING')
const cooldownLeft = computed(() => Math.max(0, lastMoveAt.value + MOVE_COOLDOWN_MS - now.value))
const night = computed(() => game.value?.phase === 'NIGHT')
const phaseLeft = computed(() => phaseLeftMs(game.value?.phaseEndsAt, now.value))
const usedTonight = computed(() => night.value && devouredOnNight.value === game.value?.day)
const allies = computed(() =>
  me.value?.team === 'WEREWOLF'
    ? (game.value?.players ?? []).filter((p) => p.team === 'WEREWOLF' && p.id !== meId.value)
    : [],
)
const iWon = computed(() => Boolean(meId.value && game.value?.winners?.includes(meId.value)))
const alive = computed(() => game.value?.players.filter((p) => p.alive).length ?? 0)
const winnerNames = computed(() =>
  (game.value?.players ?? [])
    .filter((p) => game.value?.winners?.includes(p.id))
    .map((p) => p.name)
    .join(', '),
)

async function act(action: () => Promise<Game>): Promise<boolean> {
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

async function move(place: string) {
  if (await act(() => api.move(props.id, place))) {
    lastMoveAt.value = Date.now()
  }
}

async function devour(target: string) {
  const day = game.value?.day ?? null
  if (await act(() => api.useAbility(props.id, NIGHT_KILL, target))) {
    devouredOnNight.value = day
  }
}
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
      <p class="font-display text-3xl" :class="teamColor(game.winningTeam)">
        Les {{ teamLabel(game.winningTeam, true) }} ont gagné !
      </p>
      <p class="mt-2 text-slate-300">
        {{ iWon ? 'Victoire ! 🌕' : me ? 'Défaite…' : '' }}
        Gagnants : {{ winnerNames }}
      </p>
      <RouterLink :to="{ name: 'lobbies' }" class="btn-primary mt-4">Nouvelle partie</RouterLink>
    </div>
    <div v-else-if="game.status === 'INTERRUPTED'" class="card border-blood-500/60 text-center text-blood-400">
      Partie interrompue : {{ game.interruptionReason }}
    </div>

    <div class="grid gap-6 lg:grid-cols-[1fr_22rem]">
      <section class="card p-3 transition-colors duration-700 sm:p-4" :class="night && running && 'bg-night-950 ring-1 ring-indigo-400/20'" :data-phase="game.phase">
        <div class="flex flex-wrap items-center justify-between gap-2 px-2 pb-2">
          <div class="flex flex-wrap items-baseline gap-3">
            <h1 class="font-display text-2xl text-moon-300">{{ game.map }}</h1>
            <p v-if="running" class="text-sm font-semibold" :class="night ? 'text-indigo-300' : 'text-moon-400'" data-test="phase">
              {{ night ? '🌙' : '☀️' }} {{ phaseLabel(game.phase, game.day) }}
              <span v-if="game.phaseEndsAt" class="font-normal text-slate-400">· {{ night ? 'aube' : 'crépuscule' }} dans {{ formatCountdown(phaseLeft) }}</span>
            </p>
          </div>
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
          <p class="font-display text-2xl" :class="roleColor(me.role, me.team)">{{ roleLabel(me.role) }}</p>
          <p v-if="!me.alive" class="mt-1 text-sm text-blood-400">Tu es mort. Tu observes la suite en silence.</p>
          <p v-else-if="me.team === 'WEREWOLF'" class="mt-1 text-sm text-slate-300">
            <template v-if="allies.length">Ta meute : {{ allies.map((p) => p.name).join(', ') }}.</template>
            <template v-else>Tu chasses seul.</template>
            Élimine les villageois sans te faire démasquer.
          </p>
          <p v-else class="mt-1 text-sm text-slate-300">Démasque et élimine les loups-garous.</p>
          <p v-if="running && me.alive && me.role === 'werewolf'" class="mt-2 text-sm" :class="night ? 'text-indigo-300' : 'text-slate-400'" data-test="ability">
            <template v-if="!night">La nuit, tu pourras dévorer un joueur qui se trouve sur ton lieu.</template>
            <template v-else-if="usedTonight">Tu as déjà dévoré cette nuit.</template>
            <template v-else>C'est la nuit : dévore un joueur sur ton lieu (une fois par nuit).</template>
          </p>
          <p v-if="me.alive" class="mt-2 text-sm text-slate-400">Tu es sur <span class="text-slate-200">{{ me.position }}</span>.</p>
        </div>
        <div v-else class="card text-sm text-slate-400">Tu regardes cette partie en spectateur.</div>

        <div class="card">
          <h2 class="label">Joueurs</h2>
          <PlayerList :game="game" :me-id="meId" :busy="busy" :used-tonight="usedTonight" @devour="devour" />
        </div>
      </aside>
    </div>
  </div>
</template>
