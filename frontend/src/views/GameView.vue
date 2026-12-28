<script setup lang="ts">
// A game, as the logged-in player sees it: the map on the left (where they move, and act on the players of their
// place), and on the right a panel with tabs: their role and what to do now, the players, and the log of the
// narrator. The announcements (deaths, votes, end) also pop up as they come.
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { api } from '../api/lgw'
import type { Game, GameMap, GameRole } from '../api/types'
import { session } from '../auth/session'
import { useLive } from '../composables/useLive'
import { toast, toastError } from '../composables/useToast'
import {
  ASSASSINATE,
  DEVOUR,
  GUESS,
  INFECT,
  inPack,
  mySecrets,
  PAIR,
  pendingShot,
  SHOOT,
  findPlayer,
  formatCountdown,
  isElection,
  isNewer,
  MARK,
  type MarksByTarget,
  moveCooldownLeftMs,
  phaseLabel,
  phaseLeftMs,
  PROTECT,
  RESURRECT,
  roleLabel,
  SEE,
  teamColor,
  teamLabel,
  TELEPORT,
  todaysSight,
  VOTE,
} from '../lib/game'
import { createServerClock } from '../lib/clock'
import { describeLogEntry, popsUp } from '../lib/log'
import Icon from '../components/Icon.vue'
import CoupleChat from '../components/CoupleChat.vue'
import GameLog from '../components/GameLog.vue'
import MayorChoice from '../components/MayorChoice.vue'
import PhaseSkip from '../components/PhaseSkip.vue'
import PhaseSky from '../components/PhaseSky.vue'
import MapBoard from '../components/MapBoard.vue'
import PlayerList from '../components/PlayerList.vue'
import RematchButton from '../components/RematchButton.vue'
import RolePanel from '../components/RolePanel.vue'
import RolesInPlay from '../components/RolesInPlay.vue'

const props = defineProps<{ id: string }>()

const game = ref<Game | null>(null)
const map = ref<GameMap | null>(null)
const busy = ref(false)
const lastMoveAt = ref(0)
/** The marks of the pack tonight, for a werewolf; `null` otherwise, or not loaded yet. */
const marks = ref<MarksByTarget | null>(null)
/** The clock of the server, which the dates of the game are read with. */
const serverClock = createServerClock()
const clockOffset = ref(0)
const now = ref(Date.now())

const { error } = useLive<Game>({
  path: () => api.gameEvents(props.id),
  load: () => api.game(props.id),
  onData: (data) => {
    show(data)
    loadMap()
  },
})

/**
 * Shows a state of the game, unless it is older than the one shown: the answer to an action may arrive after a newer
 * live update (e.g. Warwick's flair, counted again right after his move).
 */
function show(data: Game) {
  serverClock.observe(data.serverTime)
  clockOffset.value = serverClock.offset()
  now.value = Date.now() + clockOffset.value
  if (isNewer(game.value, data)) game.value = data
}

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
  clock = setInterval(() => (now.value = Date.now() + clockOffset.value), 200)
  api.roles().then((list) => (roles.value = list), () => {})
})
onBeforeUnmount(() => clearInterval(clock))

const meId = computed(() => session.user?.id ?? null)
const me = computed(() => findPlayer(game.value, meId.value))
const running = computed(() => game.value?.status === 'RUNNING')
const cooldownLeft = computed(() => moveCooldownLeftMs(me.value, now.value, lastMoveAt.value, game.value?.moveCooldownSeconds))
const night = computed(() => game.value?.phase === 'NIGHT')
/** Moves the player has left this phase; `null` when the backend does not say. */
const movesLeft = computed(() => me.value?.movesLeft ?? null)
const phaseLeft = computed(() => phaseLeftMs(game.value?.phaseEndsAt, now.value))

// The day breaks on the whole page, not only on the map: see `data-phase` in style.css. Every other page is at night.
watch(
  () => game.value?.phase,
  (phase) => {
    if (phase === 'DAY') document.documentElement.dataset.phase = 'day'
    else delete document.documentElement.dataset.phase
  },
  { immediate: true },
)
onBeforeUnmount(() => delete document.documentElement.dataset.phase)
/** A player of the pack (dead or alive: a werewolf, the white werewolf, an infected player) follows its marks, at night. */
const seesMarks = computed(() => running.value && night.value && inPack(me.value, roles.value))
/** The dead hunter's last shot, while they may still take it. */
const shot = computed(() => pendingShot(game.value, meId.value, now.value))
const shotLeft = computed(() => (shot.value?.until ? formatCountdown(phaseLeftMs(shot.value.until, now.value)) : null))
/** The couple of the viewer, for a lover (who has a chat with the other one). */
const couple = computed(() => mySecrets(game.value, meId.value).couple)
const lover = computed(() => Boolean(couple.value?.partnerId))
const iWon = computed(() => Boolean(meId.value && game.value?.winners?.includes(meId.value)))
const alive = computed(() => game.value?.players.filter((p) => p.alive).length ?? 0)
const winnerNames = computed(() =>
  (game.value?.players ?? [])
    .filter((p) => game.value?.winners?.includes(p.id))
    .map((p) => p.name)
    .join(', '),
)

// The marks are asked again after each change of the game (a mark of the pack is one), and dropped at dawn.
let marksRequest = 0
watch(game, async () => {
  const request = ++marksRequest
  if (!seesMarks.value) {
    marks.value = null
    return
  }
  try {
    const answer = await api.marks(props.id)
    if (request === marksRequest) marks.value = answer.phase === 'NIGHT' ? answer.marks : null
  } catch {
    // Shown again with the next change; the core still decides.
  }
})

// --- Tabs of the side panel ---

type Tab = 'role' | 'players' | 'log' | 'couple'
const tab = ref<Tab | null>(null)
/** The role first for a player, the players for a spectator. */
const currentTab = computed<Tab>(() => tab.value ?? (me.value ? 'role' : 'players'))

const logLength = computed(() => game.value?.log?.length ?? 0)
/** Entries of the log already seen: those there when the page opened, then up to the last look at the log. */
const logSeen = ref<number | null>(null)
watch(
  [logLength, currentTab, () => game.value !== null],
  ([length, current, loaded]) => {
    if (!loaded) return
    if (logSeen.value === null || current === 'log') logSeen.value = length
  },
  { immediate: true },
)
const unread = computed(() => Math.max(0, logLength.value - (logSeen.value ?? logLength.value)))

// The messages of the couple: those of the other lover not read yet (the chat tab not open since).
const coupleMessages = computed(() => couple.value?.messages ?? [])
const coupleSeen = ref<number | null>(null)
watch(
  [() => coupleMessages.value.length, currentTab, () => game.value !== null],
  ([length, current, loaded]) => {
    if (!loaded) return
    if (coupleSeen.value === null || current === 'couple') coupleSeen.value = length
  },
  { immediate: true },
)
const coupleUnread = computed(() =>
  coupleMessages.value.slice(coupleSeen.value ?? coupleMessages.value.length).filter((m) => m.playerId !== meId.value).length,
)

const tabs = computed(() => [
  { id: 'role' as const, label: me.value ? 'Rôle' : 'Spectateur', badge: null as string | null, icon: shot.value ? ('bow' as const) : undefined },
  { id: 'players' as const, label: 'Joueurs', badge: game.value ? `${alive.value}/${game.value.players.length}` : null },
  { id: 'log' as const, label: 'Journal', badge: unread.value ? String(unread.value) : null },
  ...(lover.value ? [{ id: 'couple' as const, label: 'Chat', badge: coupleUnread.value ? String(coupleUnread.value) : null }] : []),
])

// The dead hunter is taken to their role, where they shoot: the shot cannot wait.
watch(
  () => Boolean(shot.value),
  (available) => {
    if (available) tab.value = 'role'
  },
)

// A new message of the other lover pops up, unless the chat is open.
watch(
  () => coupleMessages.value.length,
  (length, previous) => {
    if (previous === undefined || length <= previous || currentTab.value === 'couple') return
    const last = coupleMessages.value[length - 1]
    if (last && last.playerId !== meId.value) {
      toast(`${findPlayer(game.value, last.playerId)?.name ?? 'Ton amour'} : ${last.text.length > 80 ? `${last.text.slice(0, 80)}…` : last.text}`, 'heart')
    }
  },
)

// The log shows the latest announcements at the bottom: opening it scrolls down to them, and so does a new one,
// unless the player scrolled up to read older ones.
const panel = ref<HTMLElement | null>(null)
watch([logLength, currentTab], ([, current], [, previous]) => {
  if (current !== 'log' || !panel.value) return
  const el = panel.value
  const atBottom = el.scrollHeight - el.scrollTop - el.clientHeight < 40
  if (previous !== 'log' || atBottom) {
    nextTick(() => panel.value?.scrollTo({ top: panel.value.scrollHeight }))
  }
})

// --- Announcements, as they come (not those already there when the page opens) ---

let announced: number | null = null
watch(
  () => (game.value ? logLength.value : -1),
  (length) => {
    if (!game.value || length < 0) return
    if (announced !== null && length > announced) {
      for (const entry of (game.value.log ?? []).slice(announced)) {
        if (!popsUp(entry)) continue
        const line = describeLogEntry(game.value, entry, meId.value)
        toast(line.text, line.icon)
      }
    }
    announced = length
  },
)

// --- Actions ---

async function act(action: () => Promise<Game>): Promise<boolean> {
  busy.value = true
  try {
    show(await action())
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
    lastMoveAt.value = Date.now() + clockOffset.value
  }
}

async function mark(target: string) {
  if (await act(() => api.useAbility(props.id, MARK, target))) {
    toast(`Tu as marqué ${findPlayer(game.value, target)?.name ?? target}.`)
  }
}

async function see(target: string) {
  if (await act(() => api.useAbility(props.id, SEE, target))) {
    const sight = todaysSight(game.value, meId.value)
    const name = findPlayer(game.value, target)?.name ?? target
    toast(sight ? `${name} est ${roleLabel(sight.role)}.` : `Tu as sondé ${name}.`, 'eye')
  }
}

async function protect(target: string) {
  if (await act(() => api.useAbility(props.id, PROTECT, target))) {
    toast(target === meId.value ? 'Tu te protèges cette nuit.' : `Tu protèges ${findPlayer(game.value, target)?.name ?? target} cette nuit.`, 'shield')
  }
}

async function teleport(target: string) {
  if (await act(() => api.useAbility(props.id, TELEPORT, target))) {
    toast(`${findPlayer(game.value, target)?.name ?? target} a été envoyé sur un lieu au hasard.`, 'teleport')
  }
}

// The murder and the resurrection are told by the (secret) entry of the log, which pops up like the others.
async function assassinate(target: string) {
  await act(() => api.useAbility(props.id, ASSASSINATE, target))
}

async function resurrect(target: string) {
  await act(() => api.useAbility(props.id, RESURRECT, target))
}

async function shoot(target: string) {
  await act(() => api.useAbility(props.id, SHOOT, target))
}

async function pair(first: string, second: string) {
  if (await act(() => api.useAbility(props.id, PAIR, first, { secondTarget: second }))) {
    const name = (id: string) => (id === meId.value ? 'toi' : (findPlayer(game.value, id)?.name ?? id))
    toast(`${name(first)} et ${name(second)} sont désormais amoureux.`, 'heart')
  }
}

async function guess(target: string, role: string) {
  if (await act(() => api.useAbility(props.id, GUESS, target, { role }))) {
    toast(`${findPlayer(game.value, target)?.name ?? target} : ${roleLabel(role)}. Verdict à l'aube.`, 'book')
  }
}

async function devour(target: string) {
  if (await act(() => api.useAbility(props.id, DEVOUR, target))) {
    toast(`${findPlayer(game.value, target)?.name ?? target} mourra à l'aube.`, 'wolf')
  }
}

async function infect() {
  if (await act(() => api.useAbility(props.id, INFECT))) {
    toast("La victime de la meute sera infectée à l'aube.", 'drop')
  }
}

async function sendCoupleMessage(text: string) {
  await act(() => api.sendCoupleMessage(props.id, text))
}

async function report(corpse: string) {
  await act(() => api.report(props.id, corpse))
}

/** The last vote missing ends the phase: its announcement says it. */
async function skipPhase(skip: boolean) {
  const moment = phaseLabel(game.value?.phase, game.value?.day)
  if ((await act(() => api.skipPhase(props.id, skip))) && skip && moment === phaseLabel(game.value?.phase, game.value?.day)) {
    toast('Vote anonyme compté. La phase se termine dès que tous les vivants ont voté.', 'skip')
  }
}

async function vote(target: string) {
  const election = isElection(game.value)
  if (await act(() => api.useAbility(props.id, VOTE, target))) {
    const name = findPlayer(game.value, target)?.name ?? target
    toast(election ? `Tu votes pour ${name} comme maire.` : `Tu votes contre ${name}.`)
  }
}

async function breakTie(target: string) {
  await act(() => api.breakTie(props.id, target))
}

async function nameSuccessor(target: string) {
  if (await act(() => api.nameSuccessor(props.id, target))) {
    toast(`${findPlayer(game.value, target)?.name ?? target} devient maire.`, 'mayor')
  }
}
</script>

<template>
  <div v-if="!game && error" class="card text-center">
    <p class="text-wolf">{{ error.status === 404 ? "Cette partie n'existe pas." : error.message }}</p>
    <RouterLink :to="{ name: 'lobbies' }" class="btn-ghost mt-4">Retour aux salons</RouterLink>
  </div>

  <div v-else-if="game" class="space-y-6">
    <!-- End of the game -->
    <div
      v-if="game.status === 'ENDED'"
      class="card border-2 border-accent text-center"
      data-test="game-over"
    >
      <p class="font-display text-4xl font-medium" :class="teamColor(game.winningTeam)">
        <template v-if="!game.winningTeam">Égalité : personne ne gagne</template>
        <template v-else-if="game.winningTeam === 'SOLO'">{{ iWon ? 'Tu as' : winnerNames + ' a' }} gagné seul !</template>
        <template v-else-if="game.winningTeam === 'COUPLE'">Le couple a gagné !</template>
        <template v-else>Les {{ teamLabel(game.winningTeam, true) }} ont gagné !</template>
      </p>
      <p class="mt-2 text-ink">
        <template v-if="!game.winningTeam">Les derniers joueurs sont morts en même temps.</template>
        <template v-else>
          {{ iWon ? 'Victoire !' : me ? 'Défaite…' : '' }}
          Gagnants : {{ winnerNames }}
        </template>
      </p>
      <div class="mt-4 flex flex-wrap justify-center gap-3">
        <RematchButton v-if="me" :game-id="id" />
        <RouterLink :to="{ name: 'lobbies' }" :class="me ? 'btn-ghost' : 'btn-primary'">Retour à l'accueil</RouterLink>
      </div>
    </div>
    <div v-else-if="game.status === 'INTERRUPTED'" class="card border-wolf text-center text-wolf">
      <p>Partie interrompue : {{ game.interruptionReason }}</p>
      <RematchButton v-if="me" :game-id="id" class="mt-4" />
    </div>

    <!-- The dead hunter: hard to miss, it only lasts until the end of the next phase. -->
    <button
      v-if="shot"
      type="button"
      class="card flex w-full items-center gap-3 border-2 border-accent text-left"
      data-test="shoot-banner"
      @click="tab = 'role'"
    >
      <Icon name="bow" class="text-4xl text-accent" />
      <span class="min-w-0 flex-1">
        <span class="block font-display text-2xl font-medium text-accent">Tu es mort, mais il te reste une balle</span>
        <span class="block text-sm text-ink">
          Choisis ta cible dans l'onglet Rôle (ou la liste des joueurs).
          <span v-if="shotLeft" class="font-bold text-accent tabular-nums">Encore {{ shotLeft }}.</span>
        </span>
      </span>
    </button>

    <MayorChoice :game="game" :me-id="meId" :busy="busy" :now="now" @break-tie="breakTie" @successor="nameSuccessor" />

    <div class="grid grid-cols-[minmax(0,1fr)] gap-4 lg:grid-cols-[minmax(0,1fr)_24rem] lg:gap-6">
      <!-- The map -->
      <section class="card h-fit overflow-clip p-0" :data-phase="game.phase">
        <PhaseSky :phase="game.phase" :ends-at="running ? game.phaseEndsAt : null" :duration-ms="game.phaseDurationSeconds * 1000" :clock-offset="clockOffset" />
        <!-- Fixed height, never wrapping: the map below must not move when the texts change. -->
        <div class="px-4 py-2.5 sm:px-5">
          <div class="flex h-9 items-baseline justify-between gap-3 whitespace-nowrap">
            <p v-if="running" class="flex min-w-0 items-baseline gap-3" data-test="phase">
              <span class="font-display text-3xl leading-none font-medium">{{ phaseLabel(game.phase, game.day) }}</span>
              <span v-if="game.phaseEndsAt" class="truncate text-ink-soft">{{ night ? 'aube' : 'crépuscule' }} dans <span class="font-bold text-ink tabular-nums">{{ formatCountdown(phaseLeft) }}</span></span>
            </p>
            <h1 class="truncate text-sm text-ink-soft" :class="running && 'max-sm:sr-only'">Carte <span class="font-bold">{{ game.map }}</span>, {{ alive }} vivant{{ alive > 1 ? 's' : '' }}</h1>
          </div>
          <div v-if="running && me?.alive" class="gap-3 space-y-2 sm:flex sm:h-9 sm:items-center sm:justify-between sm:space-y-0">
            <p class="line-clamp-2 h-[2.8rem] min-w-0 text-sm sm:block sm:h-[1.4rem] sm:truncate" data-test="move-hint">
              <span v-if="movesLeft === 0" class="text-accent">Plus de déplacement avant {{ night ? "l'aube" : 'la nuit' }}. Choisis un joueur pour agir.</span>
              <span v-else-if="cooldownLeft > 0" class="text-accent tabular-nums">Déplacement possible dans {{ Math.ceil(cooldownLeft / 1000) }} s<template v-if="movesLeft !== null">, encore {{ movesLeft }} cette {{ night ? 'nuit' : 'journée' }}</template></span>
              <span v-else class="text-ink-soft"><template v-if="movesLeft !== null">Encore {{ movesLeft }} déplacement{{ movesLeft > 1 ? 's' : '' }} cette {{ night ? 'nuit' : 'journée' }}. </template>Choisis un lieu en pointillés, ou un joueur pour agir.</span>
            </p>
            <PhaseSkip v-if="game.phaseSkip" :phase="game.phase" :skip="game.phaseSkip" :busy="busy" class="shrink-0" @vote="skipPhase" />
          </div>
        </div>
        <MapBoard
          v-if="map"
          :map="map"
          :game="game"
          :me-id="meId"
          :cooldown-left="cooldownLeft"
          :moves-left="movesLeft"
          :busy="busy"
          :marks="marks"
          :roles="roles"
          :now="now"
          @move="move"
          @shoot="shoot"
          @devour="devour"
          @vote="vote"
          @mark="mark"
          @see="see"
          @protect="protect"
          @teleport="teleport"
          @assassinate="assassinate"
          @resurrect="resurrect"
          @report="report"
        />
        <p v-else class="p-8 text-center text-ink-soft">Chargement de la carte…</p>
      </section>

      <!--
        Side panel. On large screens, exactly the height of the map: the panel is laid over its cell (absolute), so
        its content never makes the row taller and scrolls inside. Stacked on small screens, a fixed height.
      -->
      <aside class="relative h-[36rem] lg:h-auto lg:min-h-[28rem]" data-test="side-panel">
        <div class="card absolute inset-0 flex flex-col p-0">
          <nav class="flex shrink-0 border-b border-line" role="tablist">
            <button
              v-for="t in tabs"
              :key="t.id"
              role="tab"
              :aria-selected="currentTab === t.id"
              class="relative flex flex-1 items-center justify-center gap-1.5 px-3 py-3 font-bold"
              :class="currentTab === t.id ? 'text-accent' : 'text-ink-soft hover:text-ink'"
              :data-tab="t.id"
              @click="tab = t.id"
            >
              {{ t.label }}
              <Icon v-if="'icon' in t && t.icon" :name="t.icon" class="text-accent" data-test="tab-icon" />
              <span
                v-if="t.badge"
                class="rounded-full px-1.5 text-xs"
                :class="t.id === 'log' ? 'bg-wolf-fill text-white' : 'bg-raised text-ink'"
                :data-test="`tab-badge-${t.id}`"
              >{{ t.badge }}</span>
              <span v-if="currentTab === t.id" class="absolute inset-x-0 -bottom-px h-1 bg-glow" />
            </button>
          </nav>
  
          <div ref="panel" class="min-h-0 flex-1 overflow-y-auto p-5" role="tabpanel">
            <RolePanel v-if="currentTab === 'role'" :game="game" :me-id="meId" :roles="roles" :marks="marks" :busy="busy" :now="now" @shoot="shoot" @pair="pair" @guess="guess" @devour="devour" @infect="infect" @see="see" @protect="protect" @teleport="teleport" @assassinate="assassinate" @resurrect="resurrect" @report="report" />
            <div v-else-if="currentTab === 'players'" class="space-y-5">
              <RolesInPlay :game="game" :roles="roles" />
              <div>
                <h2 class="heading">Joueurs</h2>
                <PlayerList :game="game" :me-id="meId" :busy="busy" :marks="marks" :roles="roles" :now="now" @shoot="shoot" @devour="devour" @mark="mark" @vote="vote" @see="see" @protect="protect" @teleport="teleport" @assassinate="assassinate" @resurrect="resurrect" @report="report" @successor="nameSuccessor" />
              </div>
            </div>
            <CoupleChat v-else-if="currentTab === 'couple'" :game="game" :me-id="meId" :busy="busy" @send="sendCoupleMessage" />
            <GameLog v-else :game="game" :me-id="meId" />
          </div>
        </div>
      </aside>
    </div>
  </div>
</template>
