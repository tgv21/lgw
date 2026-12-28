<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { onBeforeRouteLeave, useRouter } from 'vue-router'
import { api } from '../api/lgw'
import type { GameRole, Lobby, LobbySettings, LobbyStatus, MapSummary } from '../api/types'
import { session } from '../auth/session'
import { useLive } from '../composables/useLive'
import { toast, toastError } from '../composables/useToast'
import {
  DEFAULT_MOVE_COOLDOWN_SECONDS,
  describeDuration,
  describePlayerCounts,
  FIRST_VOTE_DAY,
  groupRolesByTeam,
  MIN_MOVE_COOLDOWN_SECONDS,
  MIN_PHASE_DURATION_SECONDS,
  roleLabel,
  ROLES,
  teamColor,
  teamCounts,
} from '../lib/game'
import Icon from '../components/Icon.vue'
import PlayerToken from '../components/PlayerToken.vue'
import VoiceBadge from '../components/VoiceBadge.vue'

const props = defineProps<{ id: string }>()
const router = useRouter()

/** The lobby as the backend last sent it. */
const saved = ref<Lobby | null>(null)
/** The settings the host just chose, until the backend has saved them. */
const pending = ref<LobbySettings | null>(null)
/**
 * The lobby shown: the choices of the host at once, over the last state of the backend. Nothing waits for the answer
 * nor is disabled meanwhile, so nothing blinks.
 */
const lobby = computed<Lobby | null>(() => {
  const base = saved.value
  const chosen = pending.value
  if (!base || !chosen) return base
  return {
    ...base,
    map: chosen.map,
    roles: chosen.randomTeams || chosen.balancedRoles ? null : (chosen.roles ?? base.roles ?? automaticRoles(base.members.length)),
    balancedRoles: Boolean(chosen.balancedRoles),
    randomCouple: Boolean(chosen.randomCouple),
    chattySeer: Boolean(chosen.chattySeer),
    randomRoles: Boolean(chosen.randomTeams),
    teams: chosen.randomTeams ?? base.teams,
    customRoles: chosen.roles !== null,
    phaseDurationSeconds: chosen.phaseDurationSeconds ?? base.phaseDurationSeconds,
    moveCooldownSeconds: chosen.moveCooldownSeconds ?? base.moveCooldownSeconds,
    compositionVisible: chosen.compositionVisible ?? base.compositionVisible,
    teamsVisible: chosen.teamsVisible ?? base.teamsVisible,
  }
})
const maps = ref<MapSummary[]>([])
const roles = ref<GameRole[]>([])
const busy = ref(false)

const { error } = useLive<Lobby>({
  path: () => api.lobbyEvents(props.id),
  load: () => api.lobby(props.id),
  onData: (data) => (saved.value = data),
})

onMounted(async () => {
  try {
    ;[maps.value, roles.value] = await Promise.all([api.maps(), api.roles().catch(() => [])])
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
    if (result) saved.value = result
    if (message) toast(message)
    return result
  } catch (e) {
    toastError(e)
  } finally {
    busy.value = false
  }
}

const join = () => run(() => api.joinLobby(props.id), 'Tu as rejoint le salon.')
/** Starts with the settings shown: once they are saved, and not if the backend refused them. */
async function start() {
  if (await saving) await run(() => api.startLobby(props.id))
}

/** Set once the player left with the button: leaving the page then needs no second request. */
let left = false

async function leave() {
  await run(() => api.leaveLobby(props.id))
  left = true
  router.push({ name: 'lobbies' })
}

// Leaving the page leaves the lobby (except to go to its game). Closing the tab is noticed by the backend,
// which removes the members who no longer have the lobby open after a short delay (a reload keeps the place).
onBeforeRouteLeave(async (to) => {
  if (left || !isMember.value || !waiting.value || to.name === 'game') return true
  try {
    await api.leaveLobby(props.id)
  } catch {
    // Already gone, or the backend is down: it will notice the absence.
  }
  return true
})

/** The member the host is about to hand the lobby over to (waiting for a confirmation). */
const handingOver = ref<string | null>(null)

async function handOver(memberId: string) {
  if (handingOver.value !== memberId) {
    handingOver.value = memberId
    return
  }
  handingOver.value = null
  const name = lobby.value?.members.find((m) => m.id === memberId)?.name ?? memberId
  await run(() => api.transferHost(props.id, memberId), `${name} est maintenant l'hôte du salon.`)
}

// Tell a member who becomes the host (the host left, or handed the lobby over).
watch(
  () => lobby.value?.hostId,
  (hostId, previous) => {
    if (previous && hostId && hostId !== previous && hostId === me.value) {
      toast("Tu es maintenant l'hôte du salon : à toi de choisir les réglages et de lancer la partie.")
    }
  },
)

/**
 * Sends the current settings, with `changes`. A saved duration the server no longer accepts (shorter than a minute)
 * is not sent back: the server's default replaces it, so changing the map or the roles still works.
 * The wait between two moves follows a phase that becomes shorter than it.
 */
async function update(changes: Partial<LobbySettings>) {
  const current = lobby.value
  if (!current) return
  const savedDuration = current.phaseDurationSeconds >= MIN_PHASE_DURATION_SECONDS ? current.phaseDurationSeconds : null
  const settings: LobbySettings = {
    map: current.map,
    roles: current.customRoles ? current.roles : null,
    phaseDurationSeconds: savedDuration,
    moveCooldownSeconds: moveCooldown.value,
    compositionVisible: current.compositionVisible,
    teamsVisible: current.teamsVisible ?? false,
    randomTeams: current.randomRoles ? (current.teams ?? {}) : null,
    balancedRoles: current.balancedRoles ?? false,
    randomCouple: current.randomCouple ?? false,
    chattySeer: current.chattySeer ?? false,
    ...changes,
  }
  const longest = settings.phaseDurationSeconds
  if (longest === null) {
    settings.moveCooldownSeconds = null // the server's default phase is not known here: neither is the longest wait
  } else if (settings.moveCooldownSeconds != null && settings.moveCooldownSeconds > longest) {
    settings.moveCooldownSeconds = longest
    showCooldownNotice(`L'attente est ramenée à ${describeDuration(longest)}, la durée d'un jour ou d'une nuit.`)
  }
  // A save already on its way sends these too, once answered: one request at a time, and only the last choices.
  const onItsWay = pending.value !== null
  pending.value = settings
  if (!onItsWay) saving = save()
  await saving
}

/** The save on its way; whether the backend accepted the settings. */
let saving: Promise<boolean> = Promise.resolve(true)

async function save(): Promise<boolean> {
  while (pending.value) {
    const sent = pending.value
    try {
      saved.value = await api.updateLobby(props.id, sent)
      if (pending.value === sent) pending.value = null
    } catch (e) {
      // Back to what the backend has.
      pending.value = null
      cooldownNotice.value = null
      const fields = (e as { fields?: Record<string, string> } | null)?.fields
      if (fields?.phaseDurationSeconds && sent.phaseDurationSeconds !== null) {
        // Refused by the server all the same: the field goes back to the saved duration, said plainly.
        refusePhaseDuration(sent.phaseDurationSeconds)
      } else if (fields?.moveCooldownSeconds && sent.moveCooldownSeconds != null) {
        refuseMoveCooldown(sent.moveCooldownSeconds)
      } else {
        toastError(e)
      }
      return false
    }
  }
  return true
}

const changeMap = (map: string) => update({ map })

/**
 * How the roles are chosen: automatic, one by one by the host, drawn as a balanced composition, or drawn from the size
 * of each team.
 */
type RoleMode = 'auto' | 'custom' | 'balanced' | 'random'
const roleMode = computed<RoleMode>(() => {
  if (lobby.value?.balancedRoles) return 'balanced'
  if (lobby.value?.randomRoles) return 'random'
  return lobby.value?.customRoles ? 'custom' : 'auto'
})

/** The automatic composition, as the backend makes it: one werewolf per 4 players, at least one. */
function automaticRoles(players: number): Record<string, number> {
  const werewolf = Math.max(1, Math.floor(players / 4))
  return { villager: players - werewolf, werewolf }
}

/** The roles shown, or the automatic ones when a balanced draw hides them. */
const startingRoles = () => lobby.value?.roles ?? automaticRoles(lobby.value?.members.length ?? 0)

/** The size of each team of the roles shown, to start from. */
function currentTeams(): Record<string, number> {
  const teams: Record<string, number> = { VILLAGER: 0, WEREWOLF: 0, SOLO: 0 }
  for (const [role, count] of Object.entries(startingRoles())) {
    const team = baseTeam(role) ?? ROLES[role]?.team
    if (team) teams[team] = (teams[team] ?? 0) + count
  }
  return teams
}

function setRoleMode(mode: RoleMode) {
  if (mode === roleMode.value) return
  if (mode === 'random') {
    update({ roles: null, randomTeams: currentTeams(), balancedRoles: false })
    return
  }
  const wasRandom = lobby.value?.randomRoles
  const teams = lobby.value?.teams
  const roles = wasRandom ? { villager: teams?.VILLAGER ?? 0, werewolf: teams?.WEREWOLF ?? 0 } : { ...startingRoles() }
  update({
    roles: mode === 'custom' ? roles : null,
    randomTeams: null,
    balancedRoles: mode === 'balanced',
    // Roles drawn by team are always hidden: back to a visible composition, the default.
    ...(wasRandom ? { compositionVisible: true, teamsVisible: false } : {}),
  })
}

/** With a random couple there is no cupid: those the host chose are taken away. */
function setRandomCouple(randomCouple: boolean) {
  const { cupid, ...roles } = lobby.value?.roles ?? {}
  update(randomCouple && lobby.value?.customRoles && cupid ? { randomCouple, roles } : { randomCouple })
}

function changeTeam(team: string, delta: number) {
  const teams = { ...lobby.value?.teams }
  teams[team] = Math.max(0, (teams[team] ?? 0) + delta)
  update({ randomTeams: teams })
}

function changeRole(role: string, delta: number) {
  const chosen = { ...lobby.value?.roles }
  chosen[role] = Math.max(0, (chosen[role] ?? 0) + delta)
  update({ roles: chosen })
}

// The phase duration field keeps its own value while the host types in it: each update pushed by the backend
// refreshes the lobby and would otherwise put the saved value back in the field.
const phaseDraft = ref<number | string>('')
const editingPhase = ref(false)
watch(
  () => lobby.value?.phaseDurationSeconds,
  (seconds) => {
    if (!editingPhase.value && seconds != null) phaseDraft.value = seconds
  },
  { immediate: true },
)

/** Why the last typed duration was refused, shown under the field; `null` when there is nothing to say. */
const phaseNotice = ref<string | null>(null)
let phaseNoticeTimer: ReturnType<typeof setTimeout> | undefined

/** Puts the saved duration back in the field and says why the typed one (`typed` seconds, if a number) was refused. */
function refusePhaseDuration(typed: number | null) {
  const saved = lobby.value?.phaseDurationSeconds
  if (saved != null) phaseDraft.value = saved
  const what = typed != null && Number.isFinite(typed) ? `${describeDuration(Math.max(0, typed))}, c'est trop court` : 'Durée invalide'
  const back = saved != null ? ` La durée reste à ${describeDuration(saved)}.` : ''
  phaseNotice.value = `${what} : un jour et une nuit durent au moins ${describeDuration(MIN_PHASE_DURATION_SECONDS)}.${back}`
  clearTimeout(phaseNoticeTimer)
  phaseNoticeTimer = setTimeout(() => (phaseNotice.value = null), 8000)
}
onBeforeUnmount(() => clearTimeout(phaseNoticeTimer))

/**
 * Sends the typed duration (on Enter or when leaving the field). One that is not a number, or shorter than a minute
 * (the core would refuse it), is not sent: the field goes back to the saved duration, and a line under it says why.
 */
function commitPhaseDuration() {
  editingPhase.value = false
  const saved = lobby.value?.phaseDurationSeconds
  const text = String(phaseDraft.value).trim()
  const seconds = Math.round(Number(text))
  if (text === '' || !Number.isFinite(seconds) || seconds < MIN_PHASE_DURATION_SECONDS) {
    refusePhaseDuration(text === '' ? null : seconds)
    return
  }
  phaseNotice.value = null
  phaseDraft.value = seconds
  if (seconds !== saved) {
    update({ phaseDurationSeconds: seconds })
  }
}

// The wait between two moves: same behaviour as the phase duration, from a second to the length of a phase.
const moveCooldown = computed(() => lobby.value?.moveCooldownSeconds ?? DEFAULT_MOVE_COOLDOWN_SECONDS)
const cooldownDraft = ref<number | string>('')
const editingCooldown = ref(false)
watch(
  moveCooldown,
  (seconds) => {
    if (!editingCooldown.value) cooldownDraft.value = seconds
  },
  { immediate: true },
)

/** Why the wait is not the one typed, shown under the field; `null` when there is nothing to say. */
const cooldownNotice = ref<string | null>(null)
let cooldownNoticeTimer: ReturnType<typeof setTimeout> | undefined

function showCooldownNotice(text: string) {
  cooldownNotice.value = text
  clearTimeout(cooldownNoticeTimer)
  cooldownNoticeTimer = setTimeout(() => (cooldownNotice.value = null), 8000)
}
onBeforeUnmount(() => clearTimeout(cooldownNoticeTimer))

/** Puts the saved wait back in the field and says why the typed one (`typed` seconds, if a number) was refused. */
function refuseMoveCooldown(typed: number | null) {
  cooldownDraft.value = moveCooldown.value
  const what =
    typed == null || !Number.isFinite(typed)
      ? 'Durée invalide'
      : `${describeDuration(Math.max(0, typed))}, c'est trop ${typed < MIN_MOVE_COOLDOWN_SECONDS ? 'court' : 'long'}`
  const longest = describeDuration(lobby.value?.phaseDurationSeconds ?? 0)
  showCooldownNotice(
    `${what} : l'attente va de ${MIN_MOVE_COOLDOWN_SECONDS} s à ${longest}, la durée d'un jour ou d'une nuit. Elle reste à ${describeDuration(moveCooldown.value)}.`,
  )
}

/** Sends the typed wait (on Enter or when leaving the field), unless it is out of bounds: see `refuseMoveCooldown`. */
function commitMoveCooldown() {
  editingCooldown.value = false
  const text = String(cooldownDraft.value).trim()
  const seconds = Math.round(Number(text))
  const longest = lobby.value?.phaseDurationSeconds ?? 0
  if (text === '' || !Number.isFinite(seconds) || seconds < MIN_MOVE_COOLDOWN_SECONDS || seconds > longest) {
    refuseMoveCooldown(text === '' ? null : seconds)
    return
  }
  cooldownNotice.value = null
  cooldownDraft.value = seconds
  if (seconds !== moveCooldown.value) {
    update({ moveCooldownSeconds: seconds })
  }
}

const statusText: Partial<Record<LobbyStatus, string>> = {
  STARTING: 'La partie démarre…',
  STARTED: 'La partie a commencé.',
  CLOSED: 'La partie est terminée : ce salon est fermé.',
}

/** The roles of the core (else the known ones), and those of the lobby. The chatty seer is a setting, not a choice. */
const roleNames = computed(() => {
  const names = new Set(roles.value.length ? roles.value.map((r) => r.name) : Object.keys(ROLES))
  Object.keys(lobby.value?.roles ?? {}).forEach((r) => names.add(r))
  names.delete('chatty_seer')
  return [...names]
})
const baseTeam = (role: string) => roles.value.find((r) => r.name === role)?.baseTeam ?? null
/** The size of each team, for those the roles are hidden from, if the host chose to show it. */
const hiddenTeams = computed(() => (lobby.value?.teams ? teamCounts(lobby.value.teams) : null))
const teamsTotal = computed(() => (hiddenTeams.value ?? []).reduce((sum, entry) => sum + entry.count, 0))
/** The roles by team: villagers, werewolves, solo. */
const roleGroups = computed(() => groupRolesByTeam(roleNames.value, baseTeam))
</script>

<template>
  <div v-if="!lobby && error" class="card text-center">
    <p class="text-wolf">{{ error.status === 404 ? "Ce salon n'existe plus." : error.message }}</p>
    <RouterLink :to="{ name: 'lobbies' }" class="btn-ghost mt-4">Retour aux salons</RouterLink>
  </div>

  <div v-else-if="lobby" class="grid gap-6 grid-cols-[minmax(0,1fr)] lg:grid-cols-[minmax(0,1fr)_24rem]">
    <section class="space-y-6">
      <div class="flex flex-wrap items-end justify-between gap-4">
        <div>
          <RouterLink :to="{ name: 'lobbies' }" class="text-sm text-ink-soft underline underline-offset-4 hover:text-ink">Retour aux salons</RouterLink>
          <h1 class="mt-2 font-display text-5xl leading-none font-medium">Salon sur {{ lobby.map }}</h1>
          <p v-if="map" class="mt-2 text-base text-ink-soft">{{ map.description }} <span class="whitespace-nowrap">({{ describePlayerCounts(map.playerCounts) }})</span></p>
        </div>
        <div class="flex gap-2">
          <button v-if="!isMember && waiting" class="btn-primary" :disabled="busy" @click="join">Rejoindre</button>
          <button v-if="isMember && waiting" class="btn-ghost" :disabled="busy" @click="leave">Quitter</button>
        </div>
      </div>

      <div class="card">
        <h2 class="heading">Joueurs ({{ lobby.members.length }})</h2>
        <ul class="mt-2 grid gap-x-8 sm:grid-cols-2">
          <li v-for="m in lobby.members" :key="m.id" class="flex items-center gap-3 border-b border-line py-2.5">
            <span class="relative inline-flex">
              <PlayerToken :id="m.id" :name="m.name" :avatar-url="m.avatarUrl" />
              <VoiceBadge :player-id="m.id" :in-voice="lobby.inVoice" />
            </span>
            <span class="flex-1 truncate font-bold">{{ m.name }}</span>
            <span v-if="m.id === lobby.hostId" class="text-xs text-accent" title="Hôte du salon"><Icon name="crown" /> hôte</span>
            <span v-if="m.id === me" class="text-xs text-ink-soft">toi</span>
            <button
              v-if="isHost && waiting && m.id !== me"
              class="px-2 py-1 text-xs"
              :class="handingOver === m.id ? 'btn-primary' : 'btn-ghost'"
              :disabled="busy"
              :title="`Faire de ${m.name} l'hôte du salon`"
              data-test="hand-over"
              @click="handOver(m.id)"
              @blur="handingOver = null"
            >
              <template v-if="handingOver === m.id">Confirmer ?</template><template v-else><Icon name="crown" /> Donner</template>
            </button>
          </li>
        </ul>
      </div>

      <div class="card">
        <h2 class="heading">Rôles</h2>
        <p v-if="lobby.balancedRoles" class="mt-3 text-sm text-ink" data-test="balanced-roles">
          Une composition équilibrée sera tirée au hasard au lancement.
          <template v-if="lobby.compositionVisible">Tout le monde la découvrira au début de la partie.</template>
          <template v-else>Personne ne la connaîtra, pas même l'hôte.</template>
        </p>
        <div v-else-if="lobby.randomRoles" class="mt-3" data-test="random-roles">
          <p class="text-sm text-ink">Les rôles de chaque camp seront tirés au hasard au lancement. Personne ne les connaît, pas même l'hôte.</p>
          <div class="mt-3 max-w-sm">
            <div v-for="entry in hiddenTeams" :key="entry.team" class="flex items-center gap-1.5 border-b border-line py-1.5">
              <span class="min-w-0 flex-1 font-bold" :class="teamColor(entry.team)">{{ entry.label }}</span>
              <button v-if="isHost && waiting" class="btn-ghost size-8 p-0" :aria-label="`${entry.label} : un de moins`" @click="changeTeam(entry.team, -1)">−</button>
              <span class="w-7 text-center text-lg font-bold tabular-nums" :class="!entry.count && 'text-ink-soft'" :data-team-count="entry.team">{{ entry.count }}</span>
              <button v-if="isHost && waiting" class="btn-ghost size-8 p-0" :aria-label="`${entry.label} : un de plus`" @click="changeTeam(entry.team, 1)">+</button>
            </div>
          </div>
          <p class="mt-2 text-xs" :class="teamsTotal === lobby.members.length ? 'text-ink-soft' : 'text-accent'" data-test="teams-total">
            Total : {{ teamsTotal }} pour {{ lobby.members.length }} joueur{{ lobby.members.length > 1 ? 's' : '' }}.
          </p>
        </div>
        <div v-else-if="!lobby.roles" class="mt-3">
          <p class="text-sm italic text-ink-soft" data-test="composition-hidden">
            La composition est cachée : seul l'hôte la connaît.
          </p>
          <ul v-if="hiddenTeams" class="mt-2 flex flex-wrap gap-x-6 gap-y-1" data-test="teams">
            <li v-for="entry in hiddenTeams" :key="entry.team" :data-team="entry.team">
              <span class="font-bold">{{ entry.count }}</span> <span :class="teamColor(entry.team)" class="font-bold">{{ entry.label }}</span>
            </li>
          </ul>
        </div>
        <div v-else class="mt-3 grid gap-x-8 gap-y-6 sm:grid-cols-2">
          <section v-for="group in roleGroups" :key="group.team" :data-team="group.team" :class="group.roles.length > 6 && 'sm:col-span-2'">
            <h3 :class="teamColor(group.team)" class="text-base font-bold">{{ group.label }}</h3>
            <!-- One role a line, its number at the end: the numbers line up. -->
            <div class="grid gap-x-8" :class="group.roles.length > 6 && 'sm:grid-cols-2'">
              <div v-for="role in group.roles" :key="role" class="flex items-center gap-1.5 border-b border-line py-1.5">
                <span :class="lobby.roles[role] ? 'font-bold text-ink' : 'text-ink-soft'" class="min-w-0 flex-1 text-sm">{{ roleLabel(role, true) }}</span>
                <button v-if="isHost && waiting && lobby.customRoles" class="btn-ghost size-8 p-0" :aria-label="`Un ${roleLabel(role)} de moins`" @click="changeRole(role, -1)">−</button>
                <span class="w-7 text-center text-lg font-bold tabular-nums" :class="!lobby.roles[role] && 'text-ink-soft'" :data-role="role">{{ lobby.roles[role] ?? 0 }}</span>
                <button v-if="isHost && waiting && lobby.customRoles" class="btn-ghost size-8 p-0" :aria-label="`Un ${roleLabel(role)} de plus`" @click="changeRole(role, 1)">+</button>
              </div>
            </div>
          </section>
        </div>
        <p v-if="lobby.roles && !lobby.customRoles" class="mt-3 text-xs text-ink-soft">
          Répartition automatique : un loup-garou pour 4 joueurs, au moins un.
        </p>
        <p class="mt-3 text-sm text-ink" data-test="phase-duration">
          La partie commence de jour ; jour et nuit durent {{ describeDuration(lobby.phaseDurationSeconds) }} chacun.
          Le jour 1, le village élit son maire, qui tranche les égalités ; à partir du jour {{ FIRST_VOTE_DAY }}, il vote pour éliminer un suspect. Les loups-garous dévorent la nuit.
        </p>
        <p class="mt-2 text-sm text-ink" data-test="move-cooldown">
          Après un déplacement, un joueur attend {{ describeDuration(moveCooldown) }} avant le suivant.
        </p>
        <p v-if="lobby.randomCouple" class="mt-2 text-sm text-ink" data-test="random-couple">
          Deux joueurs tirés au hasard seront amoureux dès le début : ils gagnent ensemble, contre tous. Il n'y a pas de Cupidon.
        </p>
        <p v-if="lobby.chattySeer && roleMode !== 'auto'" class="mt-2 text-sm text-ink" data-test="chatty-seer">
          S'il y a une Voyante, elle sera bavarde : le rôle qu'elle voit est annoncé à tous, sans dire de qui il s'agit.
        </p>
        <p class="mt-2 text-sm text-ink-soft" data-test="composition">
          <template v-if="lobby.compositionVisible">Pendant la partie, chacun voit combien de joueurs vivants ont chaque rôle.</template>
          <template v-else-if="lobby.randomRoles || (lobby.balancedRoles && lobby.teamsVisible)">Pendant la partie, chacun voit seulement combien de joueurs vivants compte chaque camp.</template>
          <template v-else-if="lobby.teamsVisible">Rôles cachés : {{ isHost ? 'les autres joueurs voient' : 'chacun voit' }} seulement combien de joueurs compte chaque camp, ici et pendant la partie.</template>
          <template v-else-if="isHost && !lobby.balancedRoles">Composition cachée : les autres joueurs ne la voient pas, ni ici ni pendant la partie.</template>
          <template v-else>Les rôles encore en jeu resteront cachés pendant la partie.</template>
        </p>
      </div>
    </section>

    <aside class="space-y-6">
      <div v-if="isHost && waiting" class="card space-y-4">
        <h2 class="heading">Réglages</h2>
        <div>
          <label class="label" for="lobby-map">Carte</label>
          <select id="lobby-map" class="input" :value="lobby.map" @change="changeMap(($event.target as HTMLSelectElement).value)">
            <option v-for="m in maps" :key="m.name" :value="m.name">{{ m.name }} ({{ describePlayerCounts(m.playerCounts) }})</option>
          </select>
        </div>
        <div>
          <label class="label" for="lobby-roles">Choix des rôles</label>
          <select id="lobby-roles" class="input" :value="roleMode" @change="setRoleMode(($event.target as HTMLSelectElement).value as RoleMode)">
            <option value="auto">Automatique (sans rôle spécial)</option>
            <option value="custom">Je choisis chaque rôle</option>
            <option value="balanced">Au hasard et équilibré</option>
            <option value="random">Au hasard et cachés, par camp</option>
          </select>
        </div>
        <label v-if="!lobby.randomRoles" class="flex items-center gap-2 text-sm">
          <input id="lobby-composition" type="checkbox" class="h-4 w-4 accent-glow" :checked="!lobby.compositionVisible" @change="update({ compositionVisible: !($event.target as HTMLInputElement).checked })" />
          Cacher la composition
        </label>
        <label v-if="!lobby.compositionVisible && !lobby.randomRoles" class="flex items-center gap-2 pl-6 text-sm">
          <input id="lobby-teams" type="checkbox" class="h-4 w-4 accent-glow" :checked="lobby.teamsVisible" @change="update({ teamsVisible: ($event.target as HTMLInputElement).checked })" />
          Montrer le nombre de joueurs par camp
        </label>
        <label class="flex items-center gap-2 text-sm">
          <input id="lobby-couple" type="checkbox" class="h-4 w-4 accent-glow" :checked="lobby.randomCouple" @change="setRandomCouple(($event.target as HTMLInputElement).checked)" />
          Couple aléatoire (sans Cupidon)
        </label>
        <label v-if="roleMode !== 'auto'" class="flex items-center gap-2 text-sm">
          <input id="lobby-chatty-seer" type="checkbox" class="h-4 w-4 accent-glow" :checked="lobby.chattySeer" @change="update({ chattySeer: ($event.target as HTMLInputElement).checked })" />
          Voyante bavarde (à la place de la Voyante)
        </label>
        <div>
          <label class="label" for="lobby-phase">Durée d'un jour et d'une nuit, en secondes</label>
          <input id="lobby-phase" type="number" :min="MIN_PHASE_DURATION_SECONDS" step="1" class="input" v-model="phaseDraft" @focus="editingPhase = true" @input="editingPhase = true" @blur="editingPhase = false" @change="commitPhaseDuration" />
          <p v-if="!phaseNotice" class="mt-1 text-xs text-ink-soft">Au moins {{ MIN_PHASE_DURATION_SECONDS }} secondes.</p>
          <p v-if="phaseNotice" class="mt-1 text-xs text-accent" role="status" data-test="phase-notice">{{ phaseNotice }}</p>
        </div>
        <div>
          <label class="label" for="lobby-cooldown">Attente entre deux déplacements, en secondes</label>
          <input id="lobby-cooldown" type="number" :min="MIN_MOVE_COOLDOWN_SECONDS" :max="lobby.phaseDurationSeconds" step="1" class="input" v-model="cooldownDraft" @focus="editingCooldown = true" @input="editingCooldown = true" @blur="editingCooldown = false" @change="commitMoveCooldown" />
          <p v-if="!cooldownNotice" class="mt-1 text-xs text-ink-soft">De {{ MIN_MOVE_COOLDOWN_SECONDS }} à {{ lobby.phaseDurationSeconds }} secondes (la durée d'un jour ou d'une nuit).</p>
          <p v-if="cooldownNotice" class="mt-1 text-xs text-accent" role="status" data-test="cooldown-notice">{{ cooldownNotice }}</p>
        </div>
      </div>

      <div class="card space-y-4">
        <template v-if="waiting">
          <div v-if="lobby.problems.length">
            <h2 class="heading">Pour lancer la partie</h2>
            <ul class="mt-2 space-y-1 list-disc pl-5 text-sm text-ink">
              <li v-for="problem in lobby.problems" :key="problem">{{ problem }}</li>
            </ul>
          </div>
          <p v-else class="text-sm text-village">Tout est prêt.</p>
          <button v-if="isHost" class="btn-primary w-full py-3" :disabled="busy || !ready" @click="start">Lancer la partie</button>
          <p v-else-if="isMember" class="text-sm text-ink-soft">En attente de l'hôte…</p>
        </template>
        <template v-else>
          <p class="text-sm text-ink">{{ statusText[lobby.status] }}</p>
          <RouterLink v-if="lobby.gameId" :to="{ name: 'game', params: { id: lobby.gameId } }" class="btn-primary w-full">{{ lobby.status === 'CLOSED' ? 'Voir le résultat' : 'Voir la partie' }}</RouterLink>
        </template>
      </div>
    </aside>
  </div>
</template>
