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
  awaitsBurial,
  canAssassinate,
  canDevour,
  canGuess,
  canInfect,
  canPair,
  canProtect,
  canReport,
  canResurrect,
  canSee,
  canShoot,
  corpseOf,
  corpsesOn,
  DEVOUR,
  findPlayer,
  formatCountdown,
  GOSSIP,
  GROWL,
  GUESS,
  INFECT,
  inPack,
  MARK,
  PAIR,
  pendingShot,
  phaseLeftMs,
  ROLES,
  SENSE_MARKS,
  SHOOT,
  tonightsGuess,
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
    /** Current time (epoch ms), for the countdown of the hunter's shot. */
    now?: number
  }>(),
  { meId: null, roles: null, marks: null, busy: false, now: () => Date.now() },
)
const emit = defineEmits<{
  shoot: [playerId: string]
  pair: [first: string, second: string]
  guess: [playerId: string, role: string]
  devour: [playerId: string]
  infect: []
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
const has = (ability: string) =>
  roleHasAbility(props.roles, me.value?.role, ability) || Boolean(me.value?.gainedAbilities?.includes(ability))
const nameOf = (id: string | null | undefined) => (id === props.meId ? 'toi' : (findPlayer(props.game, id)?.name ?? id ?? '?'))
const secrets = computed(() => mySecrets(props.game, props.meId))

// --- The role ---

/** What the side of the viewer has to do to win. */
const goal = computed(() => {
  switch (me.value?.team) {
    case 'COUPLE':
      return secrets.value.couple?.partnerId
        ? 'toi et ton amour contre tous : soyez les derniers en vie'
        : 'fais gagner le couple que tu as formé : ses amoureux doivent être les derniers en vie'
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

/**
 * The whole pack, the viewer included, for a player who marks with it (a werewolf, the white werewolf, an infected
 * player): the backend shows the others as werewolves.
 */
const pack = computed(() =>
  inPack(me.value, props.roles)
    ? props.game.players
        .filter((p) => p.id === props.meId || p.team === 'WEREWOLF')
        .map((p) => (p.id === props.meId ? `${p.name} (toi)` : p.name))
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
  if (has(SENSE_MARKS)) lines.push('Chaque matin, tu sais combien de loups-garous t\'ont marqué pendant la nuit.')
  if (has(SHOOT)) {
    lines.push('À ta mort, il te reste une balle : pendant la phase de ta mort et la suivante, abats le joueur de ton choix, où qu\'il soit.')
  }
  if (has(GROWL)) {
    lines.push('Chaque matin (dès le jour 2), ton ours grogne devant tout le village s\'il y a des loups-garous sur ton lieu, et dit combien.')
  }
  if (has(PAIR)) {
    lines.push('La première nuit, unis deux joueurs (toi compris) : si l\'un meurt, l\'autre meurt de chagrin. Tu rejoins leur couple, qui gagne seul contre tous, sans mourir avec eux.')
  }
  if (has(GUESS)) {
    lines.push('Chaque nuit, nomme le rôle d\'un joueur, où qu\'il soit : si tu as vu juste, il meurt à l\'aube (si tu es encore en vie). Le salvateur ne protège pas de toi.')
  }
  if (has(INFECT)) {
    lines.push('Une fois dans la partie, la nuit, décide que la victime de la meute sera infectée au lieu d\'être tuée : elle rejoint les loups-garous (si tu es encore en vie à l\'aube).')
  }
  if (has(DEVOUR)) {
    lines.push('Tu chasses avec la meute, mais tu joues seul : une nuit sur deux, dévore un joueur de ton lieu, qui meurt à l\'aube (si tu es encore en vie). Le salvateur ne protège pas de toi.')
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

/** A player of the pack (dead or alive) follows its marks, at night. */
const seesMarks = computed(() => running.value && night.value && inPack(me.value, props.roles))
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

// --- Hunter ---

/** The shot the viewer (a dead hunter) may still take, and the time left. */
const shot = computed(() => pendingShot(props.game, props.meId, props.now))
const shotLeft = computed(() => (shot.value?.until ? formatCountdown(phaseLeftMs(shot.value.until, props.now)) : null))
const shootTargets = computed(() => props.game.players.filter((p) => canShoot(props.game, props.meId, p, props.now)))
const shootChoice = ref('')
watch(shootTargets, (targets) => {
  if (!targets.some((p) => p.id === shootChoice.value)) shootChoice.value = ''
})
watch(shootChoice, () => (confirming.value = null))
const shots = computed(() => secrets.value.shots ?? [])
/** The marks of the last nights, the latest first. */
const sensed = computed(() => [...(secrets.value.sensedMarks ?? [])].reverse())

function confirmShot() {
  const target = shootChoice.value
  if (!target) return
  if (confirming.value !== 'shoot') {
    confirming.value = 'shoot'
    return
  }
  confirming.value = null
  emit('shoot', target)
}

// --- Bear tamer ---

/** The growls of the viewer's bear, the latest first. */
const growls = computed(() =>
  (props.game.log ?? []).filter((entry) => entry.type === 'BEAR_GROWLED' && entry.playerId === props.meId).reverse(),
)

// --- Cupid ---

const pairable = computed(() => canPair(props.game, props.meId, props.roles))
const pairTargets = computed(() => props.game.players.filter((p) => p.alive))
const pairFirst = ref('')
const pairSecond = ref('')
watch([pairFirst, pairSecond], () => (confirming.value = null))
const pairing = computed(() => secrets.value.pairing)

function confirmPair() {
  if (!pairFirst.value || !pairSecond.value || pairFirst.value === pairSecond.value) return
  if (confirming.value !== 'pair') {
    confirming.value = 'pair'
    return
  }
  confirming.value = null
  emit('pair', pairFirst.value, pairSecond.value)
}

// --- Couple ---

const couple = computed(() => secrets.value.couple)
const lovers = (ids: string[] | undefined) => (ids ?? []).map(nameOf).join(' et ')

// --- Kira ---

const guessTargets = computed(() => props.game.players.filter((p) => canGuess(props.game, props.meId, p, props.roles)))
/** The roles Kira may name: those of the core, or the known ones. */
const guessRoles = computed(() =>
  [...(props.roles?.length ? props.roles.map((r) => r.name) : Object.keys(ROLES))].sort((a, b) => roleLabel(a).localeCompare(roleLabel(b))),
)
const guessChoice = ref('')
const guessRole = ref('')
watch(guessTargets, (targets) => {
  if (!targets.some((p) => p.id === guessChoice.value)) guessChoice.value = ''
})
const guessTonight = computed(() => tonightsGuess(props.game, props.meId))
const guesses = computed(() => [...(secrets.value.guesses ?? [])].reverse())

// --- White werewolf ---

const devourTargets = computed(() => props.game.players.filter((p) => canDevour(props.game, props.meId, p, props.roles)))
const devourChoice = ref('')
watch(devourTargets, (targets) => {
  if (!targets.some((p) => p.id === devourChoice.value)) devourChoice.value = ''
})
watch(devourChoice, () => (confirming.value = null))
const preys = computed(() => [...(secrets.value.preys ?? [])].reverse())
const preyTonight = computed(() => night.value && (secrets.value.preys ?? []).some((p) => p.day === props.game.day))
const preyLastNight = computed(() => (secrets.value.preys ?? []).some((p) => p.day === props.game.day - 1))

function confirmDevour() {
  const target = devourChoice.value
  if (!target) return
  if (confirming.value !== 'devour') {
    confirming.value = 'devour'
    return
  }
  confirming.value = null
  emit('devour', target)
}

// --- Infect father ---

const infectable = computed(() => canInfect(props.game, props.meId, props.roles))

function confirmInfect() {
  if (confirming.value !== 'infect') {
    confirming.value = 'infect'
    return
  }
  confirming.value = null
  emit('infect')
}

// --- Dead player waiting for their corpse to go ---

const myCorpse = computed(() => (awaitsBurial(props.game, props.meId) ? corpseOf(props.game, props.meId) : null))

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
    <!-- The dead hunter's last shot: first, it cannot wait. -->
    <section v-if="shot" class="space-y-2 rounded-xl border-2 border-amber-400 bg-amber-400/10 p-3 shadow-lg shadow-amber-500/10" data-test="shoot-panel">
      <h2 class="font-display text-xl text-amber-300">🏹 Il te reste une balle !</h2>
      <p class="text-sm text-slate-200">
        Tu es mort, mais tu peux encore abattre un joueur, où qu'il soit.
        <span v-if="shotLeft" class="font-semibold text-amber-200 tabular-nums" data-test="shot-left">Encore {{ shotLeft }}.</span>
      </p>
      <form v-if="shootTargets.length" class="flex gap-2" data-test="shoot-form" @submit.prevent="confirmShot">
        <select v-model="shootChoice" class="input min-w-0 flex-1 py-1.5 text-sm" aria-label="Joueur à abattre">
          <option value="" disabled hidden>Choisir ta cible…</option>
          <option v-for="p in shootTargets" :key="p.id" :value="p.id">{{ p.name }}</option>
        </select>
        <button type="submit" class="px-3 py-1.5 text-sm" :class="confirming === 'shoot' ? 'btn-danger' : 'btn-primary'" :disabled="busy || !shootChoice">
          {{ confirming === 'shoot' ? 'Confirmer ?' : '🏹 Tirer' }}
        </button>
      </form>
      <p class="text-xs text-slate-400">Ton tir sera annoncé à tout le village, avec le rôle de ta cible.</p>
    </section>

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
          <p v-if="couple?.partnerId" class="mt-1 text-sm text-pink-300" data-test="lover">
            💘 Amoureux de {{ nameOf(couple.partnerId) }}<template v-if="couple.broken"> (couple brisé)</template>
          </p>
          <p v-else-if="couple" class="mt-1 text-sm text-pink-300" data-test="couple-member">
            💘 Couple de {{ lovers(couple.lovers) }}<template v-if="couple.broken"> (brisé)</template>
          </p>
          <p v-if="secrets.infected != null" class="mt-1 text-sm text-blood-400" data-test="infected">
            🦠 Infecté nuit {{ secrets.infected }} : tu marques avec la meute<template v-if="me.team === 'COUPLE'">, mais tu ne gagnes qu'avec ton couple</template>.
          </p>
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
        <template v-if="myCorpse">
          Ton corps gît encore à {{ myCorpse.place }} : tant qu'il n'a pas été signalé ou n'a pas disparu, tu ne vois rien de
          plus (on pourrait encore te ramener à la vie).
        </template>
        <template v-else>Tu observes la suite en silence.</template>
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

    <!-- Hunter, alive: the marks sensed at dawn -->
    <section v-if="alive && has(SENSE_MARKS)" class="space-y-2 rounded-xl border border-amber-400/30 bg-amber-400/5 p-3" data-test="hunter-panel">
      <h2 class="label">🐾 Flair du chasseur</h2>
      <ul v-if="sensed.length" class="space-y-0.5 text-sm" data-test="sensed-marks">
        <li v-for="sense in sensed" :key="sense.day" :class="sense.marks ? 'text-blood-400' : 'text-slate-400'">
          Nuit {{ sense.day }} : {{ sense.marks ? `${sense.marks} loup${sense.marks > 1 ? 's' : ''} t'${sense.marks > 1 ? 'ont' : 'a'} marqué` : 'personne ne t\'a marqué' }}
        </li>
      </ul>
      <p v-else class="text-sm text-slate-400">Tu sauras à l'aube combien de loups t'ont marqué.</p>
      <p class="text-xs text-slate-400">🏹 À ta mort, tu pourras tirer une fois.</p>
    </section>
    <section v-else-if="running && !me?.alive && shots.length" class="rounded-xl border border-amber-400/30 bg-amber-400/5 p-3 text-sm text-slate-300" data-test="shot-done">
      🏹 Tu as abattu {{ nameOf(shots[0]!.playerId) }}.
    </section>

    <!-- Bear tamer -->
    <section v-if="alive && has(GROWL)" class="space-y-2 rounded-xl border border-amber-700/40 bg-amber-700/5 p-3" data-test="bear-panel">
      <h2 class="label">🐻 Ton ours</h2>
      <ul v-if="growls.length" class="space-y-0.5 text-sm" data-test="growls">
        <li v-for="growl in growls" :key="growl.at" :class="growl.count ? 'text-blood-400' : 'text-slate-400'">
          Jour {{ growl.day }}, {{ growl.place }} : {{ growl.count ? `il grogne (${growl.count} loup${growl.count > 1 ? 's' : ''})` : 'calme' }}
        </li>
      </ul>
      <p v-else class="text-sm text-slate-400">Il grognera dès le matin du jour 2, selon les loups présents sur ton lieu.</p>
    </section>

    <!-- Cupid -->
    <section v-if="running && has(PAIR) && (pairable || pairing)" class="space-y-2 rounded-xl border border-pink-400/40 bg-pink-400/5 p-3" data-test="cupid-panel">
      <h2 class="label">💘 Unir deux amoureux{{ pairable ? ' · nuit 1' : '' }}</h2>
      <p v-if="pairing" class="text-sm text-pink-200" data-test="pairing">Tu as uni {{ lovers(pairing.lovers) }}.</p>
      <form v-else class="space-y-2" data-test="pair-form" @submit.prevent="confirmPair">
        <div class="flex gap-2">
          <select v-model="pairFirst" class="input min-w-0 flex-1 py-1.5 text-sm" aria-label="Premier amoureux">
            <option value="" disabled hidden>Premier…</option>
            <option v-for="p in pairTargets" :key="p.id" :value="p.id" :disabled="p.id === pairSecond">{{ p.id === meId ? `${p.name} (toi)` : p.name }}</option>
          </select>
          <select v-model="pairSecond" class="input min-w-0 flex-1 py-1.5 text-sm" aria-label="Second amoureux">
            <option value="" disabled hidden>Second…</option>
            <option v-for="p in pairTargets" :key="p.id" :value="p.id" :disabled="p.id === pairFirst">{{ p.id === meId ? `${p.name} (toi)` : p.name }}</option>
          </select>
        </div>
        <button type="submit" class="w-full px-3 py-1.5 text-sm" :class="confirming === 'pair' ? 'btn-primary' : 'btn-ghost'" :disabled="busy || !pairFirst || !pairSecond">
          {{ confirming === 'pair' ? 'Confirmer ? (définitif)' : '💘 Unir' }}
        </button>
        <p class="text-xs text-slate-400">Seulement cette nuit : passé l'aube, plus de couple possible.</p>
      </form>
    </section>

    <!-- Kira -->
    <section v-if="alive && has(GUESS)" class="space-y-2 rounded-xl border border-violet-400/30 bg-violet-400/5 p-3" data-test="kira-panel">
      <h2 class="label">📓 Deviner un rôle{{ night ? ` · nuit ${game.day}` : '' }}</h2>
      <p v-if="guessTonight" class="text-sm text-violet-200" data-test="guess-tonight">
        Cette nuit : {{ nameOf(guessTonight.playerId) }}, {{ roleLabel(guessTonight.role) }}. Verdict à l'aube.
      </p>
      <p v-else-if="!night" class="text-sm text-slate-400">Possible la nuit venue, sur n'importe quel joueur.</p>
      <form v-else-if="guessTargets.length" class="space-y-2" data-test="guess-form" @submit.prevent="guessChoice && guessRole && emit('guess', guessChoice, guessRole)">
        <div class="flex gap-2">
          <select v-model="guessChoice" class="input min-w-0 flex-1 py-1.5 text-sm" aria-label="Joueur">
            <option value="" disabled hidden>Joueur…</option>
            <option v-for="p in guessTargets" :key="p.id" :value="p.id">{{ p.name }}</option>
          </select>
          <select v-model="guessRole" class="input min-w-0 flex-1 py-1.5 text-sm" aria-label="Rôle">
            <option value="" disabled hidden>Rôle…</option>
            <option v-for="r in guessRoles" :key="r" :value="r">{{ roleLabel(r) }}</option>
          </select>
        </div>
        <button type="submit" class="btn-ghost w-full px-3 py-1.5 text-sm" :disabled="busy || !guessChoice || !guessRole">📓 Écrire ce nom</button>
      </form>
      <ul v-if="guesses.length" class="space-y-0.5 text-sm" data-test="guesses">
        <li v-for="guess in guesses" :key="guess.day + guess.playerId" class="text-slate-400">
          Nuit {{ guess.day }} : {{ nameOf(guess.playerId) }}, {{ roleLabel(guess.role) }}
        </li>
      </ul>
    </section>

    <!-- White werewolf -->
    <section v-if="alive && has(DEVOUR)" class="space-y-2 rounded-xl border border-slate-200/30 bg-slate-200/5 p-3" data-test="white-panel">
      <h2 class="label">🐺 Dévorer seul{{ night ? ` · nuit ${game.day}` : '' }}</h2>
      <p v-if="preyTonight" class="text-sm text-slate-200" data-test="prey-tonight">Proie choisie : elle meurt à l'aube. Prochaine fois dans deux nuits.</p>
      <p v-else-if="preyLastNight" class="text-sm text-slate-400">Repos {{ night ? 'cette nuit' : 'la nuit qui vient' }} (une nuit sur deux).</p>
      <p v-else-if="!night" class="text-sm text-slate-400">Possible la nuit venue, sur un joueur de ton lieu.</p>
      <form v-else-if="devourTargets.length" class="flex gap-2" data-test="devour-form" @submit.prevent="confirmDevour">
        <select v-model="devourChoice" class="input min-w-0 flex-1 py-1.5 text-sm" aria-label="Joueur à dévorer">
          <option value="" disabled hidden>Choisir un joueur…</option>
          <option v-for="p in devourTargets" :key="p.id" :value="p.id">{{ p.name }}</option>
        </select>
        <button type="submit" class="px-3 py-1.5 text-sm" :class="confirming === 'devour' ? 'btn-danger' : 'btn-ghost'" :disabled="busy || !devourChoice">
          {{ confirming === 'devour' ? 'Confirmer ?' : '🐺 Dévorer' }}
        </button>
      </form>
      <p v-else class="text-sm italic text-slate-400">Personne d'autre sur ton lieu.</p>
      <ul v-if="preys.length" class="space-y-0.5 text-sm" data-test="preys">
        <li v-for="prey in preys" :key="prey.day + prey.playerId" class="text-slate-400">Nuit {{ prey.day }} : {{ nameOf(prey.playerId) }}</li>
      </ul>
    </section>

    <!-- Infect father -->
    <section v-if="alive && has(INFECT)" class="space-y-2 rounded-xl border border-lime-400/30 bg-lime-400/5 p-3" data-test="infect-panel">
      <h2 class="label">🦠 Infecter</h2>
      <p v-if="secrets.infection != null" class="text-sm text-lime-200" data-test="infection-armed">
        {{ night && secrets.infection === game.day ? "Prête : la victime de la meute sera infectée à l'aube." : `Utilisée (nuit ${secrets.infection}).` }}
      </p>
      <template v-else-if="infectable">
        <button class="w-full px-3 py-1.5 text-sm" :class="confirming === 'infect' ? 'btn-danger' : 'btn-ghost'" :disabled="busy" data-test="infect" @click="confirmInfect">
          {{ confirming === 'infect' ? 'Confirmer ? (une seule fois)' : '🦠 Infecter la victime de cette nuit' }}
        </button>
        <p class="text-xs text-slate-400">Au lieu de mourir, elle rejoindra la meute.</p>
      </template>
      <p v-else class="text-sm text-slate-400">Disponible une fois, la nuit.</p>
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
