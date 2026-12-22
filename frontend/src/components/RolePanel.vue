<script setup lang="ts">
// The role of the viewer, then what they can do now.
//
// - The role: its name, the side it wins with, and what it does (for a werewolf, a line with the whole pack).
// - The actions: one block each, a title with the name of the action, then only what is needed to use it (whom,
//   what is still possible, what was done): the marks of the pack at night, the vision of a seer, the protection of
//   the salvateur, the murder of the assassin, the resurrection of the witch, the corpses found on the viewer's place.
//
// Not here: Warwick's flair (on the map), the vote (announced in the log, cast from the list or the map), the place
// of the viewer (on the map). A spectator is told so.
import { computed, ref, watch } from 'vue'
import type { Game, GameRole } from '../api/types'
import {
  ASSASSINATE,
  canAssassinate,
  canProtect,
  canReport,
  canResurrect,
  canSee,
  corpsesOn,
  findPlayer,
  GOSSIP,
  MARK,
  markCounts,
  type MarksByTarget,
  mySecrets,
  NIGHT_SPEED,
  PROTECT,
  protectionOf,
  RESURRECT,
  roleColor,
  roleHasAbility,
  roleLabel,
  SEE,
  SPOT_LONERS,
  teamColor,
  teamLabel,
  todaysSight,
  VILLAGE_IDIOT,
} from '../lib/game'

const props = withDefaults(
  defineProps<{
    game: Game
    meId?: string | null
    roles?: GameRole[] | null
    marks?: MarksByTarget | null
    busy?: boolean
  }>(),
  { meId: null, roles: null, marks: null, busy: false },
)
const emit = defineEmits<{
  see: [playerId: string]
  protect: [playerId: string]
  assassinate: [playerId: string]
  resurrect: [playerId: string]
  report: [playerId: string]
}>()

const me = computed(() => findPlayer(props.game, props.meId))
const running = computed(() => props.game.status === 'RUNNING')
const night = computed(() => props.game.phase === 'NIGHT')
const alive = computed(() => Boolean(running.value && me.value?.alive))
const has = (ability: string) => roleHasAbility(props.roles, me.value?.role, ability)
const nameOf = (id: string | null | undefined) => (id === props.meId ? 'toi' : (findPlayer(props.game, id)?.name ?? id ?? '?'))
const secrets = computed(() => mySecrets(props.game, props.meId))

// --- The role ---

/** What the side of the viewer has to do to win. */
const goal = computed(() => {
  switch (me.value?.team) {
    case 'WEREWOLF':
      return 'élimine les villageois sans te faire démasquer'
    case 'SOLO':
      return 'tu joues seul contre tous : sois le dernier en vie'
    case 'VILLAGER':
      return 'démasque et élimine les loups-garous'
    default:
      return null
  }
})

/** The whole pack, the viewer included, for a werewolf. */
const pack = computed(() =>
  me.value?.team === 'WEREWOLF'
    ? props.game.players.filter((p) => p.team === 'WEREWOLF').map((p) => (p.id === props.meId ? `${p.name} (toi)` : p.name))
    : [],
)

/** What the role does, sentence by sentence, from its abilities. */
const description = computed(() => {
  const lines: string[] = []
  if (has(MARK)) lines.push('Chaque nuit, marque avec la meute les joueurs de ton lieu : à l\'aube, le plus marqué est dévoré.')
  if (has(SPOT_LONERS)) lines.push('La nuit, ton flair te montre sur la carte les lieux où un joueur est seul.')
  if (has(SEE)) {
    lines.push(has(GOSSIP)
      ? 'Chaque jour, sonde un joueur pour connaître son rôle ; ce rôle est annoncé à tout le village, sans dire à qui il appartient.'
      : 'Chaque jour, sonde un joueur pour connaître son rôle.')
  }
  if (has(PROTECT)) {
    lines.push('Chaque jour, protège un joueur (toi compris) des loups-garous pour la nuit qui suit, jamais le même deux jours de suite.')
  }
  if (has(VILLAGE_IDIOT)) {
    lines.push(me.value?.roleRevealed
      ? 'Le village sait que tu es l\'idiot : tu ne votes plus.'
      : 'Si le village te désigne une première fois, tu survis mais perds ton droit de vote ; la seconde fois, tu meurs.')
  }
  if (has(ASSASSINATE)) {
    lines.push('La nuit, assassine un joueur de ton lieu, sur-le-champ, en toute discrétion et sans laisser de corps : personne n\'est prévenu. Jamais deux nuits de suite. Le salvateur ne protège pas de toi.')
  }
  if (has(RESURRECT)) {
    lines.push('Une fois dans la partie, de jour comme de nuit, ramène à la vie, en secret, un joueur dont le corps gît sur ton lieu (s\'il y a de la place) ; sinon, signale le corps.')
  }
  if (!lines.length && me.value?.role) lines.push('Tu n\'as aucun pouvoir : observe, discute et vote.')
  return lines
})

/**
 * "Tu te déplaces 2 fois par jour et 3 fois par nuit, avec 20 s d'attente entre deux déplacements.", from the
 * speed of the player (the one of the current phase) and whether their role is faster at night; `null` if unknown.
 */
const speedText = computed(() => {
  const speed = me.value?.speed
  if (speed == null) return null
  const nightBonus = roleHasAbility(props.roles, me.value?.role, NIGHT_SPEED) ? 1 : 0
  const byDay = night.value ? speed - nightBonus : speed
  const byNight = byDay + nightBonus
  const perPhase = byDay === byNight ? `${byDay} fois par jour et par nuit` : `${byDay} fois par jour et ${byNight} fois par nuit`
  return `Tu te déplaces ${perPhase}, avec 20 s d'attente entre deux déplacements.`
})

// --- Marks of the pack ---

/** A werewolf (dead or alive) follows the marks of the pack, at night. */
const seesMarks = computed(() => running.value && night.value && me.value?.team === 'WEREWOLF')
const markList = computed(() => markCounts(props.game, props.marks, props.meId))
/** Number of players the viewer marked tonight. */
const myMarks = computed(
  () => Object.values(props.marks ?? {}).filter((by) => props.meId && by.includes(props.meId)).length,
)

// --- Seer and salvateur ---

/** Who the seer may see, and the salvateur protect, now (the same rules as the buttons of the list and the map). */
const seeTargets = computed(() => props.game.players.filter((p) => canSee(props.game, props.meId, p, props.roles)))
const protectTargets = computed(() => props.game.players.filter((p) => canProtect(props.game, props.meId, p, props.roles)))
const seeChoice = ref('')
const protectChoice = ref('')
// A choice that is no longer possible (dead, already seen, new day...) is dropped.
watch(seeTargets, (targets) => {
  if (!targets.some((p) => p.id === seeChoice.value)) seeChoice.value = ''
})
watch(protectTargets, (targets) => {
  if (!targets.some((p) => p.id === protectChoice.value)) protectChoice.value = ''
})
/** Seer: the vision of today, and every vision, the latest first. */
const sightToday = computed(() => todaysSight(props.game, props.meId))
const sights = computed(() => [...secrets.value.seenRoles].reverse())
/** Salvateur: the protection of today (it holds until dawn) and of yesterday (that player cannot be protected today). */
const protectionToday = computed(() => protectionOf(props.game, props.meId, props.game.day))
const protectionYesterday = computed(() => protectionOf(props.game, props.meId, props.game.day - 1))

// --- Assassin ---

/** Who the assassin may kill now. Confirmed: it cannot be taken back. */
const assassinateTargets = computed(() =>
  props.game.players.filter((p) => canAssassinate(props.game, props.meId, p, props.roles)),
)
const assassinateChoice = ref('')
/** The action waiting for a second click: `assassinate`, or `report:<id>` / `resurrect:<id>` for a corpse. */
const confirming = ref<string | null>(null)
watch(assassinateTargets, (targets) => {
  if (!targets.some((p) => p.id === assassinateChoice.value)) assassinateChoice.value = ''
})
watch(assassinateChoice, () => (confirming.value = null))
/** The murders, the latest first, and whether tonight's (or the coming night's) one is still possible. */
const kills = computed(() => [...(secrets.value.kills ?? [])].reverse())
const killedTonight = computed(() => night.value && (secrets.value.kills ?? []).some((k) => k.day === props.game.day))
const killedLastNight = computed(() => (secrets.value.kills ?? []).some((k) => k.day === props.game.day - 1))

function confirmAssassination() {
  const target = assassinateChoice.value
  if (!target) return
  if (confirming.value !== 'assassinate') {
    confirming.value = 'assassinate'
    return
  }
  confirming.value = null
  emit('assassinate', target)
}

// --- Witch and corpses ---

/** Witch: her one resurrection, if done. */
const revival = computed(() => secrets.value.revivals?.[0] ?? null)

/** The corpses found on the viewer's place, and what they can do with each. */
const corpsesHere = computed(() => {
  if (!alive.value) return []
  return corpsesOn(props.game, me.value?.position).map((corpse) => {
    const player = findPlayer(props.game, corpse.playerId)
    return {
      id: corpse.playerId,
      name: player?.name ?? corpse.playerId,
      reportable: canReport(props.game, props.meId, corpse),
      resurrectable: canResurrect(props.game, props.meId, player, props.roles),
    }
  })
})

function confirmCorpse(action: 'report' | 'resurrect', id: string) {
  const key = `${action}:${id}`
  if (confirming.value !== key) {
    confirming.value = key
    return
  }
  confirming.value = null
  if (action === 'report') emit('report', id)
  else emit('resurrect', id)
}
</script>

<template>
  <div class="space-y-5">
    <!-- The role -->
    <section v-if="me" data-test="my-role">
      <!-- The name, the side and the pack on the left; the picture of the role in the top right corner. -->
      <div class="flex items-start gap-3">
        <div class="min-w-0 flex-1">
          <p class="label">Ton rôle</p>
          <p class="font-display text-2xl" :class="roleColor(me.role, me.team)" data-test="role-name">{{ roleLabel(me.role) }}</p>
          <p v-if="me.team" class="mt-1 text-sm text-slate-300" data-test="role-team">
            Camp : <span class="font-semibold" :class="teamColor(me.team)">{{ teamLabel(me.team) }}</span><template v-if="goal"> — {{ goal }}.</template>
          </p>
          <p v-if="pack.length" class="mt-1 text-sm text-blood-400" data-test="pack">Camp des loups : {{ pack.join(', ') }}</p>
        </div>
        <!-- Picture of the role: an empty frame for now. -->
        <div
          class="size-24 shrink-0 rounded-xl border-2 border-night-600"
          :data-role="me.role"
          role="img"
          :aria-label="`Image du rôle ${roleLabel(me.role)}`"
          data-test="role-image"
        />
      </div>
      <p v-if="description.length" class="mt-4 text-sm text-slate-300" data-test="role-description">{{ description.join(' ') }}</p>
      <p v-if="alive && speedText" class="mt-1 text-sm text-slate-400" data-test="my-speed">{{ speedText }}</p>
      <p v-if="running && !me.alive" class="mt-2 text-sm text-blood-400" data-test="dead">
        <template v-if="me.deathCause === 'LEFT'">Tu as quitté la partie : tu es mort.</template>
        <template v-else>Tu es mort.</template>
        Tu observes la suite en silence.
      </p>
    </section>
    <p v-else class="text-sm text-slate-400">Tu regardes cette partie en spectateur.</p>

    <!-- Marks of the pack -->
    <section v-if="seesMarks" class="space-y-2 rounded-xl border border-blood-500/40 bg-blood-500/5 p-3" data-test="marks-panel">
      <h2 class="label">🐺 Marquer · nuit {{ game.day }}</h2>
      <ul v-if="markList.length" class="space-y-0.5 text-sm" data-test="marks">
        <li v-for="entry in markList" :key="entry.id">
          <span class="text-blood-400">{{ entry.name }}</span>
          <span class="text-slate-400"> : {{ entry.by.length }} marque{{ entry.by.length > 1 ? 's' : '' }} ({{ entry.by.join(', ') }})</span>
        </li>
      </ul>
      <p v-else class="text-sm text-slate-400">{{ marks ? 'Personne n\'est marqué.' : 'Chargement des marques…' }}</p>
      <p v-if="me?.alive && myMarks" class="text-xs text-slate-400">Tu as marqué {{ myMarks }} joueur{{ myMarks > 1 ? 's' : '' }}.</p>
    </section>

    <!-- Seers -->
    <section v-if="alive && has(SEE)" class="space-y-2 rounded-xl border border-indigo-400/30 bg-indigo-400/5 p-3" data-test="see-panel">
      <h2 class="label">🔮 Sonder · jour {{ game.day }}</h2>
      <p v-if="sightToday" class="text-sm text-indigo-200" data-test="sight-today">
        {{ nameOf(sightToday.playerId) }} : <span :class="roleColor(sightToday.role)">{{ roleLabel(sightToday.role) }}</span>
      </p>
      <p v-else-if="night" class="text-sm text-slate-400">Possible demain.</p>
      <form v-else-if="seeTargets.length" class="flex gap-2" data-test="see-form" @submit.prevent="seeChoice && emit('see', seeChoice)">
        <select v-model="seeChoice" class="input min-w-0 flex-1 py-1.5 text-sm" aria-label="Joueur à sonder">
          <option value="" disabled hidden>Choisir un joueur…</option>
          <option v-for="p in seeTargets" :key="p.id" :value="p.id">{{ p.name }}</option>
        </select>
        <button type="submit" class="btn-ghost px-3 py-1.5 text-sm" :disabled="busy || !seeChoice">🔮 Sonder</button>
      </form>
      <ul v-if="sights.length" class="space-y-0.5 text-sm" data-test="sights">
        <li v-for="sight in sights" :key="sight.day + sight.playerId" class="text-slate-400">
          Jour {{ sight.day }} : {{ nameOf(sight.playerId) }},
          <span :class="roleColor(sight.role)">{{ roleLabel(sight.role) }}</span>
        </li>
      </ul>
    </section>

    <!-- Salvateur -->
    <section v-if="alive && has(PROTECT)" class="space-y-2 rounded-xl border border-emerald-400/30 bg-emerald-400/5 p-3" data-test="protect-panel">
      <h2 class="label">🛡️ Protéger · {{ night ? 'nuit' : 'jour' }} {{ game.day }}</h2>
      <p v-if="protectionToday" class="text-sm text-emerald-200" data-test="protection-today">
        {{ protectionToday.playerId === meId ? 'Toi' : nameOf(protectionToday.playerId) }},
        {{ night ? "jusqu'à l'aube" : 'pour la nuit qui vient' }}
      </p>
      <p v-else-if="night" class="text-sm text-slate-400">Personne cette nuit.</p>
      <form v-else-if="protectTargets.length" class="flex gap-2" data-test="protect-form" @submit.prevent="protectChoice && emit('protect', protectChoice)">
        <select v-model="protectChoice" class="input min-w-0 flex-1 py-1.5 text-sm" aria-label="Joueur à protéger">
          <option value="" disabled hidden>Choisir un joueur…</option>
          <option v-for="p in protectTargets" :key="p.id" :value="p.id">{{ p.id === meId ? `${p.name} (toi)` : p.name }}</option>
        </select>
        <button type="submit" class="btn-ghost px-3 py-1.5 text-sm" :disabled="busy || !protectChoice">🛡️ Protéger</button>
      </form>
      <p v-if="!night && protectionYesterday && !protectionToday" class="text-xs text-slate-400" data-test="protection-yesterday">
        Hier : {{ nameOf(protectionYesterday.playerId) }} (pas deux jours de suite)
      </p>
    </section>

    <!-- Assassin -->
    <section v-if="alive && has(ASSASSINATE)" class="space-y-2 rounded-xl border border-violet-400/30 bg-violet-400/5 p-3" data-test="assassin-panel">
      <h2 class="label">🗡️ Assassiner{{ night ? ` · nuit ${game.day}` : '' }}</h2>
      <p v-if="killedTonight" class="text-sm text-violet-200" data-test="killed-tonight">Fait cette nuit. Prochaine fois dans deux nuits.</p>
      <p v-else-if="killedLastNight" class="text-sm text-slate-400" data-test="killed-last-night">
        Repos {{ night ? 'cette nuit' : 'la nuit qui vient' }} (pas deux nuits de suite).
      </p>
      <p v-else-if="!night" class="text-sm text-slate-400">Possible la nuit venue, sur un joueur de ton lieu.</p>
      <form v-else-if="assassinateTargets.length" class="flex gap-2" data-test="assassinate-form" @submit.prevent="confirmAssassination">
        <select v-model="assassinateChoice" class="input min-w-0 flex-1 py-1.5 text-sm" aria-label="Joueur à assassiner">
          <option value="" disabled hidden>Choisir un joueur…</option>
          <option v-for="p in assassinateTargets" :key="p.id" :value="p.id">{{ p.name }}</option>
        </select>
        <button type="submit" class="px-3 py-1.5 text-sm" :class="confirming === 'assassinate' ? 'btn-danger' : 'btn-ghost'" :disabled="busy || !assassinateChoice">
          {{ confirming === 'assassinate' ? 'Confirmer ?' : '🗡️ Assassiner' }}
        </button>
      </form>
      <p v-else class="text-sm italic text-slate-400">Personne d'autre sur ton lieu.</p>
      <ul v-if="kills.length" class="space-y-0.5 text-sm" data-test="kills">
        <li v-for="kill in kills" :key="kill.day + kill.playerId" class="text-slate-400">Nuit {{ kill.day }} : {{ nameOf(kill.playerId) }}</li>
      </ul>
    </section>

    <!-- Witch -->
    <section v-if="alive && has(RESURRECT)" class="space-y-2 rounded-xl border border-violet-400/30 bg-violet-400/5 p-3" data-test="witch-panel">
      <h2 class="label">✨ Ressusciter</h2>
      <p v-if="revival" class="text-sm text-violet-200" data-test="revival">
        Utilisé : {{ nameOf(revival.playerId) }}, jour {{ revival.day }}.
      </p>
      <p v-else class="text-sm text-slate-300">Disponible une fois, sur un corps de ton lieu.</p>
    </section>

    <!-- Corpses found here -->
    <section v-if="corpsesHere.length" class="space-y-2 rounded-xl border border-slate-400/30 bg-slate-400/5 p-3" data-test="corpses-panel">
      <h2 class="label">💀 Corps sur ton lieu</h2>
      <ul class="space-y-1.5">
        <li v-for="corpse in corpsesHere" :key="corpse.id" class="flex items-center gap-2 text-sm" :data-corpse="corpse.id">
          <span class="min-w-0 flex-1 truncate">{{ corpse.name }}</span>
          <button
            v-if="corpse.reportable"
            class="px-3 py-1 text-xs"
            :class="confirming === `report:${corpse.id}` ? 'btn-danger' : 'btn-ghost'"
            :disabled="busy"
            data-test="corpse-report"
            @click="confirmCorpse('report', corpse.id)"
          >
            {{ confirming === `report:${corpse.id}` ? 'Confirmer ?' : '📢 Signaler' }}
          </button>
          <button
            v-if="corpse.resurrectable"
            class="px-3 py-1 text-xs"
            :class="confirming === `resurrect:${corpse.id}` ? 'btn-primary' : 'btn-ghost'"
            :disabled="busy"
            data-test="corpse-resurrect"
            @click="confirmCorpse('resurrect', corpse.id)"
          >
            {{ confirming === `resurrect:${corpse.id}` ? 'Confirmer ?' : '✨ Ressusciter' }}
          </button>
        </li>
      </ul>
    </section>
  </div>
</template>
