<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { api } from '../api/lgw'
import type { Game, GameMap, GameRole } from '../api/types'
import { session } from '../auth/session'
import { useLive } from '../composables/useLive'
import { toast, toastError } from '../composables/useToast'
import {
  describeVoteResult,
  findPlayer,
  formatCountdown,
  lastVoteResult,
  MOVE_COOLDOWN_MS,
  NIGHT_KILL,
  phaseLabel,
  phaseLeftMs,
  roleColor,
  roleHasAbility,
  roleLabel,
  teamColor,
  teamLabel,
  VOTE,
} from '../lib/game'
import MapBoard from '../components/MapBoard.vue'
import PlayerList from '../components/PlayerList.vue'
import RolesInPlay from '../components/RolesInPlay.vue'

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
/** The roles of the core: which abilities each role has (who votes). */
const roles = ref<GameRole[]>([])
onMounted(() => {
  clock = setInterval(() => (now.value = Date.now()), 200)
  api.roles().then((list) => (roles.value = list), () => {})
})
onBeforeUnmount(() => clearInterval(clock))

const meId = computed(() => session.user?.id ?? null)
const me = computed(() => findPlayer(game.value, meId.value))
const running = computed(() => game.value?.status === 'RUNNING')
const cooldownLeft = computed(() => Math.max(0, lastMoveAt.value + MOVE_COOLDOWN_MS - now.value))
const night = computed(() => game.value?.phase === 'NIGHT')
const phaseLeft = computed(() => phaseLeftMs(game.value?.phaseEndsAt, now.value))
const usedTonight = computed(() => night.value && devouredOnNight.value === game.value?.day)
const mayVote = computed(() => Boolean(me.value?.alive && roleHasAbility(roles.value, me.value.role, VOTE)))
const myVoteName = computed(() => findPlayer(game.value, me.value?.votedFor)?.name ?? null)
/** Living players, and how many of them voted today. */
const votesToday = computed(() => {
  const living = (game.value?.players ?? []).filter((p) => p.alive)
  return { voted: living.filter((p) => p.voted).length, living: living.length }
})
const lastVote = computed(() => lastVoteResult(game.value))
/** Votes of the last day, most voted first, with the names. */
const lastVoteCounts = computed(() =>
  Object.entries(lastVote.value?.votes ?? {})
    .map(([id, count]) => ({ id, name: findPlayer(game.value, id)?.name ?? id, count }))
    .sort((a, b) => b.count - a.count),
)

// At dusk, the result of the vote is announced (not for the results already there when the page opens).
let seenVotes: number | null = null
watch(
  () => (game.value ? (game.value.voteResults?.length ?? 0) : -1),
  (count) => {
    const result = lastVote.value
    if (seenVotes !== null && count > seenVotes && result) {
      toast(`Fin du jour ${result.day} : ${describeVoteResult(game.value, result)}`)
    }
    seenVotes = count >= 0 ? count : null
  },
)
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

async function vote(target: string) {
  await act(() => api.useAbility(props.id, VOTE, target))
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
          <p v-else class="mt-1 text-sm text-slate-300">
            Démasque et élimine les loups-garous.
            <template v-if="me.role === 'idiot'">Tu joues pour le village, mais tu ne peux pas voter.</template>
          </p>
          <p v-if="running && me.alive && me.role === 'werewolf'" class="mt-2 text-sm" :class="night ? 'text-indigo-300' : 'text-slate-400'" data-test="ability">
            <template v-if="!night">La nuit, tu pourras dévorer un joueur qui se trouve sur ton lieu.</template>
            <template v-else-if="usedTonight">Tu as déjà dévoré cette nuit.</template>
            <template v-else>C'est la nuit : dévore un joueur sur ton lieu (une fois par nuit).</template>
          </p>
          <p v-if="me.alive" class="mt-2 text-sm text-slate-400">Tu es sur <span class="text-slate-200">{{ me.position }}</span>.</p>
        </div>
        <div v-else class="card text-sm text-slate-400">Tu regardes cette partie en spectateur.</div>

        <div v-if="(running && !night) || lastVote" class="card space-y-3" data-test="vote-panel">
          <template v-if="running && !night">
            <h2 class="label">Vote du jour {{ game.day }}</h2>
            <p class="text-sm text-slate-300">
              Le joueur le plus voté est éliminé au crépuscule ; en cas d'égalité, personne. Les votes restent secrets
              jusque-là.
            </p>
            <p class="text-sm text-slate-400" data-test="vote-progress">
              {{ votesToday.voted }} / {{ votesToday.living }} ont voté.
            </p>
            <p v-if="mayVote" class="text-sm" :class="myVoteName ? 'text-moon-300' : 'text-slate-300'" data-test="my-vote-status">
              <template v-if="myVoteName">Tu as voté contre {{ myVoteName }}. Tu peux encore changer d'avis.</template>
              <template v-else>Choisis un joueur dans la liste (« Voter »).</template>
            </p>
          </template>
          <div v-if="lastVote" data-test="last-vote">
            <h3 class="label">Vote du jour {{ lastVote.day }}</h3>
            <p class="mt-1 text-sm text-slate-200">{{ describeVoteResult(game, lastVote) }}</p>
            <ul v-if="lastVoteCounts.length" class="mt-1 space-y-0.5 text-xs text-slate-400">
              <li v-for="entry in lastVoteCounts" :key="entry.id">{{ entry.name }} : {{ entry.count }} voix</li>
            </ul>
          </div>
        </div>

        <div class="card">
          <RolesInPlay :game="game" :roles="roles" />
        </div>

        <div class="card">
          <h2 class="label">Joueurs</h2>
          <PlayerList :game="game" :me-id="meId" :busy="busy" :used-tonight="usedTonight" :roles="roles" @devour="devour" @vote="vote" />
        </div>
      </aside>
    </div>
  </div>
</template>
