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
import Icon from './Icon.vue'
import SideEmblem from './SideEmblem.vue'
import RoleAutocomplete from './RoleAutocomplete.vue'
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
  canTeleport,
  corpseOf,
  corpsesOn,
  DEFAULT_MOVE_COOLDOWN_SECONDS,
  describeDuration,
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
  reportCountdown,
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
  COUNT_PLAYERS,
  teamColor,
  teamLabel,
  TELEPORT,
  tonightsTeleport,
  todaysSight,
  VILLAGE_IDIOT,
} from '../lib/game'
import { roleCard } from '../lib/roleCards'

const props = withDefaults(
  defineProps<{
    game: Game
    meId?: string | null
    roles?: GameRole[] | null
    marks?: MarksByTarget | null
    busy?: boolean
    /** Names of the places of the map, for the trickster werewolf. */
    places?: string[] | null
    /** Current time (epoch ms), for the countdown of the hunter's shot. */
    now?: number
  }>(),
  { meId: null, roles: null, marks: null, busy: false, places: null, now: () => Date.now() },
)
const emit = defineEmits<{
  shoot: [playerId: string]
  pair: [first: string, second: string]
  guess: [playerId: string, role: string]
  devour: [playerId: string]
  infect: []
  see: [playerId: string]
  protect: [playerId: string]
  teleport: [place: string]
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

/** The picture of the role, if it has one. */
const card = computed(() => roleCard(me.value?.role))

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
  if (has(COUNT_PLAYERS)) lines.push('La nuit, tu vois sur la carte combien de joueurs se trouvent dans chaque lieu, mais pas qui ils sont.')
  if (has(SEE)) {
    lines.push(has(GOSSIP)
      ? 'Chaque jour, sonde un joueur de ton lieu pour connaître son rôle ; ce rôle est annoncé à tout le village, sans dire à qui il appartient.'
      : 'Chaque jour, sonde un joueur de ton lieu pour connaître son rôle.')
  }
  if (has(PROTECT)) {
    lines.push('Chaque jour, protège un joueur de ton lieu (toi compris) des loups-garous pour la nuit qui suit, jamais le même deux jours de suite.')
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
    lines.push('La première nuit, unis deux joueurs (toi compris) : si l\'un meurt, l\'autre meurt de chagrin. Tu rejoins leur couple, qui gagne seul contre tous, sans mourir avec eux. S\'ils meurent, tu gagnes avec le village ; sans couple formé, tu restes seul.')
  }
  if (has(GUESS)) {
    lines.push('Chaque nuit, nomme le rôle d\'un joueur, où qu\'il soit : si tu as vu juste, il meurt à l\'aube (si tu es encore en vie). Le salvateur ne protège pas de toi.')
  }
  if (has(INFECT)) {
    lines.push('Une fois dans la partie, la nuit, décide que la victime de la meute sera infectée au lieu d\'être tuée : elle rejoint les loups-garous (si tu es encore en vie à l\'aube).')
  }
  if (has(TELEPORT)) {
    lines.push('Une fois par nuit, choisis un lieu, où qu\'il soit : tous les joueurs qui s\'y trouvent, toi compris, sont téléportés chacun sur un lieu au hasard. Ils ne sauront pas que c\'est toi.')
  }
  if (has(DEVOUR)) {
    lines.push('Tu chasses avec la meute, mais tu joues seul : une nuit sur deux, dévore un joueur de ton lieu, qui meurt à l\'aube (si tu es encore en vie). Le salvateur ne protège pas de toi.')
  }
  if (!lines.length && me.value?.role) lines.push('Tu n\'as aucun pouvoir : observe, discute et vote.')
  return lines
})

/**
 * "Tu te déplaces 2 fois par jour et 3 fois par nuit, avec 20 s d'attente entre deux déplacements.", from the
 * settings of the game, the speed of the player (the one of the current phase) and whether their role is faster at night; `null` if unknown.
 */
const speedText = computed(() => {
  const speed = me.value?.speed
  if (speed == null) return null
  const nightBonus = roleHasAbility(props.roles, me.value?.role, NIGHT_SPEED) ? 1 : 0
  const byDay = night.value ? speed - nightBonus : speed
  const byNight = byDay + nightBonus
  const perPhase = byDay === byNight ? `${byDay} fois par jour et par nuit` : `${byDay} fois par jour et ${byNight} fois par nuit`
  const wait = describeDuration(props.game.moveCooldownSeconds ?? DEFAULT_MOVE_COOLDOWN_SECONDS)
  return `Tu te déplaces ${perPhase}, avec ${wait} d'attente entre deux déplacements.`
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
/** Seer: the vision of today, and every vision, the latest at the bottom. */
const sightToday = computed(() => todaysSight(props.game, props.meId))
const sights = computed(() => secrets.value.seenRoles)
/** Salvateur: the protection of today (it holds until dawn) and of yesterday (that player cannot be protected today). */
const protectionToday = computed(() => protectionOf(props.game, props.meId, props.game.day))
const protectionYesterday = computed(() => protectionOf(props.game, props.meId, props.game.day - 1))

// --- Trickster werewolf ---

const teleportable = computed(() => canTeleport(props.game, props.meId, props.roles))
const placeNames = computed(() => (props.places ?? []).slice().sort((a, b) => a.localeCompare(b, 'fr')))
const teleportChoice = ref('')
watch(teleportable, () => (teleportChoice.value = ''))
const teleportTonight = computed(() => tonightsTeleport(props.game, props.meId))
const teleports = computed(() => secrets.value.teleports ?? [])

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
/** The murders, the latest at the bottom, and whether tonight's (or the coming night's) one is still possible. */
const kills = computed(() => secrets.value.kills ?? [])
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
/** The marks of the last nights, the latest at the bottom. */
const sensed = computed(() => secrets.value.sensedMarks ?? [])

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

/** The growls of the viewer's bear, the latest at the bottom. */
const growls = computed(() =>
  (props.game.log ?? []).filter((entry) => entry.type === 'BEAR_GROWLED' && entry.playerId === props.meId),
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
const guesses = computed(() => secrets.value.guesses ?? [])

// --- White werewolf ---

const devourTargets = computed(() => props.game.players.filter((p) => canDevour(props.game, props.meId, p, props.roles)))
const devourChoice = ref('')
watch(devourTargets, (targets) => {
  if (!targets.some((p) => p.id === devourChoice.value)) devourChoice.value = ''
})
watch(devourChoice, () => (confirming.value = null))
const preys = computed(() => secrets.value.preys ?? [])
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
      reportIn: reportCountdown(corpse, props.now),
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
    <section v-if="shot" class="space-y-2 rounded-md border-2 border-accent p-3" data-test="shoot-panel">
      <h2 class="font-display text-2xl font-medium text-accent"><Icon name="bow" /> Il te reste une balle !</h2>
      <p class="text-sm text-ink">
        Tu es mort, mais tu peux encore abattre un joueur, où qu'il soit.
        <span v-if="shotLeft" class="font-bold text-accent tabular-nums" data-test="shot-left">Encore {{ shotLeft }}.</span>
      </p>
      <form v-if="shootTargets.length" class="flex gap-2" data-test="shoot-form" @submit.prevent="confirmShot">
        <select v-model="shootChoice" class="input min-w-0 flex-1 py-1.5 text-sm" aria-label="Joueur à abattre">
          <option value="" disabled hidden>Choisir ta cible…</option>
          <option v-for="p in shootTargets" :key="p.id" :value="p.id">{{ p.name }}</option>
        </select>
        <button type="submit" class="px-3 py-1.5 text-sm" :class="confirming === 'shoot' ? 'btn-danger' : 'btn-primary'" :disabled="busy || !shootChoice">
          <template v-if="confirming === 'shoot'">Confirmer ?</template><template v-else><Icon name="bow" /> Tirer</template>
        </button>
      </form>
      <p class="text-xs text-ink-soft">Ton tir sera annoncé à tout le village, avec le rôle de ta cible.</p>
    </section>

    <!-- The role -->
    <section v-if="me" data-test="my-role">
      <!-- The card of the role, large, then its name, the side and the pack. -->
      <!-- A role without a picture yet shows the emblem of its side. -->
      <div
        class="mx-auto mb-4 flex aspect-square w-full max-w-64 items-center justify-center overflow-hidden rounded-lg bg-raised"
        :class="teamColor(me.team)"
        :data-role="me.role"
        role="img"
        :aria-label="`Image du rôle ${roleLabel(me.role)}`"
        data-test="role-image"
      >
        <img v-if="card" :src="card" alt="" class="size-full object-cover" />
        <SideEmblem v-else :team="me.team" class="size-32" />
      </div>
      <h2 class="sr-only">Ton rôle</h2>
      <p class="font-display text-4xl leading-none font-medium" :class="roleColor(me.role, me.team)" data-test="role-name">{{ roleLabel(me.role) }}</p>
      <p v-if="me.team" class="mt-2 text-sm text-ink" data-test="role-team">
        Camp : <span class="font-bold" :class="teamColor(me.team)">{{ teamLabel(me.team) }}</span><template v-if="goal">, {{ goal }}.</template>
      </p>
      <p v-if="pack.length" class="mt-1 text-sm text-wolf" data-test="pack">Camp des loups : {{ pack.join(', ') }}</p>
      <p v-if="couple?.partnerId" class="mt-1 text-sm text-couple" data-test="lover">
        <Icon name="heart" /> Amoureux de {{ nameOf(couple.partnerId) }}<template v-if="couple.broken"> (couple brisé)</template>
      </p>
      <p v-else-if="couple" class="mt-1 text-sm text-couple" data-test="couple-member">
        <Icon name="heart" /> Couple de {{ lovers(couple.lovers) }}<template v-if="couple.broken"> (brisé)</template>
      </p>
      <p v-if="secrets.infected != null" class="mt-1 text-sm text-wolf" data-test="infected">
        <Icon name="drop" /> Infecté nuit {{ secrets.infected }} : tu marques avec la meute<template v-if="me.team === 'COUPLE'">, mais tu ne gagnes qu'avec ton couple</template>.
      </p>
      <p v-if="description.length" class="mt-4 text-sm text-ink" data-test="role-description">{{ description.join(' ') }}</p>
      <p v-if="alive && speedText" class="mt-1 text-sm text-ink-soft" data-test="my-speed">{{ speedText }}</p>
      <p v-if="running && !me.alive" class="mt-2 text-sm text-wolf" data-test="dead">
        <template v-if="me.deathCause === 'LEFT'">Tu as quitté la partie : tu es mort.</template>
        <template v-else>Tu es mort.</template>{{ ' ' }}
        <template v-if="myCorpse">
          Ton corps gît encore à {{ myCorpse.place }} : tant qu'il n'a pas été signalé ou n'a pas disparu, tu ne vois rien de
          plus (on pourrait encore te ramener à la vie).
        </template>
        <template v-else>Tu observes la suite en silence.</template>
      </p>
    </section>
    <p v-else class="text-sm text-ink-soft">Tu regardes cette partie en spectateur : tu ne vois que ce qui est annoncé à tous, tout sera révélé à la fin.</p>

    <!-- Marks of the pack -->
    <section v-if="seesMarks" class="action" data-test="marks-panel">
      <h2 class="font-bold"><Icon name="wolf" /> Marquer, nuit {{ game.day }}</h2>
      <ul v-if="markList.length" class="space-y-0.5 text-sm" data-test="marks">
        <li v-for="entry in markList" :key="entry.id">
          <span class="text-wolf">{{ entry.name }}</span>
          <span class="text-ink-soft"> : {{ entry.count }} marque{{ entry.count > 1 ? 's' : '' }}</span>
          <span v-if="entry.mine" class="text-xs text-ink-soft">, dont la tienne</span>
        </li>
      </ul>
      <p v-else class="text-sm text-ink-soft">{{ marks ? 'Personne n\'est marqué.' : 'Chargement des marques…' }}</p>
      <p v-if="me?.alive && myMarks" class="text-xs text-ink-soft">Tu as marqué {{ myMarks }} joueur{{ myMarks > 1 ? 's' : '' }}.</p>
    </section>

    <!-- Seers -->
    <section v-if="alive && has(SEE)" class="action" data-test="see-panel">
      <h2 class="font-bold"><Icon name="eye" /> Sonder, jour {{ game.day }}</h2>
      <p v-if="sightToday" class="text-sm text-dusk" data-test="sight-today">
        {{ nameOf(sightToday.playerId) }} : <span :class="roleColor(sightToday.role)">{{ roleLabel(sightToday.role) }}</span>
      </p>
      <p v-else-if="night" class="text-sm text-ink-soft">Possible demain.</p>
      <form v-else-if="seeTargets.length" class="flex gap-2" data-test="see-form" @submit.prevent="seeChoice && emit('see', seeChoice)">
        <select v-model="seeChoice" class="input min-w-0 flex-1 py-1.5 text-sm" aria-label="Joueur à sonder">
          <option value="" disabled hidden>Choisir un joueur…</option>
          <option v-for="p in seeTargets" :key="p.id" :value="p.id">{{ p.name }}</option>
        </select>
        <button type="submit" class="btn-ghost px-3 py-1.5 text-sm" :disabled="busy || !seeChoice"><Icon name="eye" /> Sonder</button>
      </form>
      <p v-else class="text-sm italic text-ink-soft" data-test="see-nobody">Personne à sonder sur ton lieu.</p>
      <ul v-if="sights.length" class="space-y-0.5 text-sm" data-test="sights">
        <li v-for="sight in sights" :key="sight.day + sight.playerId" class="text-ink-soft">
          Jour {{ sight.day }} : {{ nameOf(sight.playerId) }},
          <span :class="roleColor(sight.role)">{{ roleLabel(sight.role) }}</span>
        </li>
      </ul>
    </section>

    <!-- Salvateur -->
    <section v-if="alive && has(PROTECT)" class="action" data-test="protect-panel">
      <h2 class="font-bold"><Icon name="shield" /> Protéger, {{ night ? 'nuit' : 'jour' }} {{ game.day }}</h2>
      <p v-if="protectionToday" class="text-sm text-village" data-test="protection-today">
        {{ protectionToday.playerId === meId ? 'Toi' : nameOf(protectionToday.playerId) }},
        {{ night ? "jusqu'à l'aube" : 'pour la nuit qui vient' }}
      </p>
      <p v-else-if="night" class="text-sm text-ink-soft">Personne cette nuit.</p>
      <form v-else-if="protectTargets.length" class="flex gap-2" data-test="protect-form" @submit.prevent="protectChoice && emit('protect', protectChoice)">
        <select v-model="protectChoice" class="input min-w-0 flex-1 py-1.5 text-sm" aria-label="Joueur à protéger">
          <option value="" disabled hidden>Choisir un joueur…</option>
          <option v-for="p in protectTargets" :key="p.id" :value="p.id">{{ p.id === meId ? `${p.name} (toi)` : p.name }}</option>
        </select>
        <button type="submit" class="btn-ghost px-3 py-1.5 text-sm" :disabled="busy || !protectChoice"><Icon name="shield" /> Protéger</button>
      </form>
      <p v-else class="text-sm italic text-ink-soft">Personne à protéger sur ton lieu.</p>
      <p v-if="!night && protectionYesterday && !protectionToday" class="text-xs text-ink-soft" data-test="protection-yesterday">
        Hier : {{ nameOf(protectionYesterday.playerId) }} (pas deux jours de suite)
      </p>
    </section>

    <!-- Trickster werewolf -->
    <section v-if="alive && has(TELEPORT)" class="action" data-test="teleport-panel">
      <h2 class="font-bold"><Icon name="teleport" /> Téléporter{{ night ? `, nuit ${game.day}` : '' }}</h2>
      <p v-if="teleportTonight" class="text-sm text-ink" data-test="teleport-tonight">Fait cette nuit. Prochaine fois la nuit suivante.</p>
      <p v-else-if="!night" class="text-sm text-ink-soft">Possible la nuit venue, sur n'importe quel lieu.</p>
      <form v-else-if="teleportable" class="flex gap-2" data-test="teleport-form" @submit.prevent="teleportChoice && emit('teleport', teleportChoice)">
        <select v-model="teleportChoice" class="input min-w-0 flex-1 py-1.5 text-sm" aria-label="Lieu à téléporter">
          <option value="" disabled hidden>Choisir un lieu…</option>
          <option v-for="place in placeNames" :key="place" :value="place">{{ place }}</option>
        </select>
        <button type="submit" class="btn-ghost px-3 py-1.5 text-sm" :disabled="busy || !teleportChoice"><Icon name="teleport" /> Téléporter</button>
      </form>
      <ul v-if="teleports.length" class="space-y-0.5 text-sm" data-test="teleports">
        <li v-for="use in teleports" :key="use.day" class="text-ink-soft">Nuit {{ use.day }} : {{ use.place }}</li>
      </ul>
    </section>

    <!-- Assassin -->
    <section v-if="alive && has(ASSASSINATE)" class="action" data-test="assassin-panel">
      <h2 class="font-bold"><Icon name="dagger" /> Assassiner{{ night ? `, nuit ${game.day}` : '' }}</h2>
      <p v-if="killedTonight" class="text-sm text-solo" data-test="killed-tonight">Fait cette nuit. Prochaine fois dans deux nuits.</p>
      <p v-else-if="killedLastNight" class="text-sm text-ink-soft" data-test="killed-last-night">
        Repos {{ night ? 'cette nuit' : 'la nuit qui vient' }} (pas deux nuits de suite).
      </p>
      <p v-else-if="!night" class="text-sm text-ink-soft">Possible la nuit venue, sur un joueur de ton lieu.</p>
      <form v-else-if="assassinateTargets.length" class="flex gap-2" data-test="assassinate-form" @submit.prevent="confirmAssassination">
        <select v-model="assassinateChoice" class="input min-w-0 flex-1 py-1.5 text-sm" aria-label="Joueur à assassiner">
          <option value="" disabled hidden>Choisir un joueur…</option>
          <option v-for="p in assassinateTargets" :key="p.id" :value="p.id">{{ p.name }}</option>
        </select>
        <button type="submit" class="px-3 py-1.5 text-sm" :class="confirming === 'assassinate' ? 'btn-danger' : 'btn-ghost'" :disabled="busy || !assassinateChoice">
          <template v-if="confirming === 'assassinate'">Confirmer ?</template><template v-else><Icon name="dagger" /> Assassiner</template>
        </button>
      </form>
      <p v-else class="text-sm italic text-ink-soft">Personne d'autre sur ton lieu.</p>
      <ul v-if="kills.length" class="space-y-0.5 text-sm" data-test="kills">
        <li v-for="kill in kills" :key="kill.day + kill.playerId" class="text-ink-soft">Nuit {{ kill.day }} : {{ nameOf(kill.playerId) }}</li>
      </ul>
    </section>

    <!-- Witch -->
    <section v-if="alive && has(RESURRECT)" class="action" data-test="witch-panel">
      <h2 class="font-bold"><Icon name="potion" /> Ressusciter</h2>
      <p v-if="revival" class="text-sm text-solo" data-test="revival">
        Utilisé : {{ nameOf(revival.playerId) }}, jour {{ revival.day }}.
      </p>
      <p v-else class="text-sm text-ink">Disponible une fois, sur un corps de ton lieu.</p>
    </section>

    <!-- Hunter, alive: the marks sensed at dawn -->
    <section v-if="alive && has(SENSE_MARKS)" class="action" data-test="hunter-panel">
      <h2 class="font-bold"><Icon name="paw" /> Flair du chasseur</h2>
      <ul v-if="sensed.length" class="space-y-0.5 text-sm" data-test="sensed-marks">
        <li v-for="sense in sensed" :key="sense.day" :class="sense.marks ? 'text-wolf' : 'text-ink-soft'">
          Nuit {{ sense.day }} : {{ sense.marks ? `${sense.marks} loup${sense.marks > 1 ? 's' : ''} t'${sense.marks > 1 ? 'ont' : 'a'} marqué` : 'personne ne t\'a marqué' }}
        </li>
      </ul>
      <p v-else class="text-sm text-ink-soft">Tu sauras à l'aube combien de loups t'ont marqué.</p>
      <p class="text-xs text-ink-soft"><Icon name="bow" /> À ta mort, tu pourras tirer une fois.</p>
    </section>
    <section v-else-if="running && !me?.alive && shots.length" class="action text-sm text-ink" data-test="shot-done">
      <Icon name="bow" /> Tu as abattu {{ nameOf(shots[0]!.playerId) }}.
    </section>

    <!-- Bear tamer -->
    <section v-if="alive && has(GROWL)" class="action" data-test="bear-panel">
      <h2 class="font-bold"><Icon name="bear" /> Ton ours</h2>
      <ul v-if="growls.length" class="space-y-0.5 text-sm" data-test="growls">
        <li v-for="growl in growls" :key="growl.at" :class="growl.count ? 'text-wolf' : 'text-ink-soft'">
          Jour {{ growl.day }}, {{ growl.place }} : {{ growl.count ? `il grogne ${growl.count} fois` : 'calme' }}
        </li>
      </ul>
      <p v-else class="text-sm text-ink-soft">Dès le matin du jour 2, il grognera une fois par loup présent sur ton lieu (infectés compris, même toi).</p>
    </section>

    <!-- Cupid -->
    <section v-if="running && has(PAIR) && (pairable || pairing)" class="action" data-test="cupid-panel">
      <h2 class="font-bold"><Icon name="heart" /> Unir deux amoureux{{ pairable ? ', nuit 1' : '' }}</h2>
      <p v-if="pairing" class="text-sm text-couple" data-test="pairing">Tu as uni {{ lovers(pairing.lovers) }}.</p>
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
          <template v-if="confirming === 'pair'">Confirmer ? (définitif)</template><template v-else><Icon name="heart" /> Unir</template>
        </button>
        <p class="text-xs text-ink-soft">Seulement cette nuit : passé l'aube, plus de couple possible.</p>
      </form>
    </section>

    <!-- Kira -->
    <section v-if="alive && has(GUESS)" class="action" data-test="kira-panel">
      <h2 class="font-bold"><Icon name="book" /> Deviner un rôle{{ night ? `, nuit ${game.day}` : '' }}</h2>
      <p v-if="guessTonight" class="text-sm text-solo" data-test="guess-tonight">
        Cette nuit : {{ nameOf(guessTonight.playerId) }}, {{ roleLabel(guessTonight.role) }}. Verdict à l'aube.
      </p>
      <p v-else-if="!night" class="text-sm text-ink-soft">Possible la nuit venue, sur n'importe quel joueur.</p>
      <form v-else-if="guessTargets.length" class="space-y-2" data-test="guess-form" @submit.prevent="guessChoice && guessRole && emit('guess', guessChoice, guessRole)">
        <div class="flex gap-2">
          <select v-model="guessChoice" class="input min-w-0 flex-1 py-1.5 text-sm" aria-label="Joueur">
            <option value="" disabled hidden>Joueur…</option>
            <option v-for="p in guessTargets" :key="p.id" :value="p.id">{{ p.name }}</option>
          </select>
          <RoleAutocomplete v-model="guessRole" :roles="guessRoles" placeholder="Tape un rôle…" />
        </div>
        <button type="submit" class="btn-ghost w-full px-3 py-1.5 text-sm" :disabled="busy || !guessChoice || !guessRole"><Icon name="book" /> Écrire ce nom</button>
      </form>
      <ul v-if="guesses.length" class="space-y-0.5 text-sm" data-test="guesses">
        <li v-for="guess in guesses" :key="guess.day + guess.playerId" class="text-ink-soft">
          Nuit {{ guess.day }} : {{ nameOf(guess.playerId) }}, {{ roleLabel(guess.role) }}
        </li>
      </ul>
    </section>

    <!-- White werewolf -->
    <section v-if="alive && has(DEVOUR)" class="action" data-test="white-panel">
      <h2 class="font-bold"><Icon name="wolf" /> Dévorer seul{{ night ? `, nuit ${game.day}` : '' }}</h2>
      <p v-if="preyTonight" class="text-sm text-ink" data-test="prey-tonight">Proie choisie : elle meurt à l'aube. Prochaine fois dans deux nuits.</p>
      <p v-else-if="preyLastNight" class="text-sm text-ink-soft">Repos {{ night ? 'cette nuit' : 'la nuit qui vient' }} (une nuit sur deux).</p>
      <p v-else-if="!night" class="text-sm text-ink-soft">Possible la nuit venue, sur un joueur de ton lieu.</p>
      <form v-else-if="devourTargets.length" class="flex gap-2" data-test="devour-form" @submit.prevent="confirmDevour">
        <select v-model="devourChoice" class="input min-w-0 flex-1 py-1.5 text-sm" aria-label="Joueur à dévorer">
          <option value="" disabled hidden>Choisir un joueur…</option>
          <option v-for="p in devourTargets" :key="p.id" :value="p.id">{{ p.name }}</option>
        </select>
        <button type="submit" class="px-3 py-1.5 text-sm" :class="confirming === 'devour' ? 'btn-danger' : 'btn-ghost'" :disabled="busy || !devourChoice">
          <template v-if="confirming === 'devour'">Confirmer ?</template><template v-else><Icon name="wolf" /> Dévorer</template>
        </button>
      </form>
      <p v-else class="text-sm italic text-ink-soft">Personne d'autre sur ton lieu.</p>
      <ul v-if="preys.length" class="space-y-0.5 text-sm" data-test="preys">
        <li v-for="prey in preys" :key="prey.day + prey.playerId" class="text-ink-soft">Nuit {{ prey.day }} : {{ nameOf(prey.playerId) }}</li>
      </ul>
    </section>

    <!-- Infect father -->
    <section v-if="alive && has(INFECT)" class="action" data-test="infect-panel">
      <h2 class="font-bold"><Icon name="drop" /> Infecter</h2>
      <p v-if="secrets.infection != null" class="text-sm text-wolf" data-test="infection-armed">
        {{ night && secrets.infection === game.day ? "Prête : la victime de la meute sera infectée à l'aube." : `Utilisée (nuit ${secrets.infection}).` }}
      </p>
      <template v-else-if="infectable">
        <button class="w-full px-3 py-1.5 text-sm" :class="confirming === 'infect' ? 'btn-danger' : 'btn-ghost'" :disabled="busy" data-test="infect" @click="confirmInfect">
          <template v-if="confirming === 'infect'">Confirmer ? (une seule fois)</template><template v-else><Icon name="drop" /> Infecter la victime de cette nuit</template>
        </button>
        <p class="text-xs text-ink-soft">Au lieu de mourir, elle rejoindra la meute.</p>
      </template>
      <p v-else class="text-sm text-ink-soft">Disponible une fois, la nuit.</p>
    </section>

    <!-- Corpses found here -->
    <section v-if="corpsesHere.length" class="action" data-test="corpses-panel">
      <h2 class="font-bold"><Icon name="skull" /> Corps sur ton lieu</h2>
      <ul class="space-y-1.5">
        <li v-for="corpse in corpsesHere" :key="corpse.id" class="flex items-center gap-2 text-sm" :data-corpse="corpse.id">
          <span class="min-w-0 flex-1 truncate">{{ corpse.name }}</span>
          <button
            v-if="corpse.reportable"
            class="px-3 py-1 text-xs"
            :class="confirming === `report:${corpse.id}` ? 'btn-danger' : 'btn-ghost'"
            :disabled="busy || corpse.reportIn !== null"
            data-test="corpse-report"
            @click="confirmCorpse('report', corpse.id)"
          >
            <template v-if="confirming === `report:${corpse.id}`">Confirmer ?</template><template v-else><Icon name="bell" /> Signaler<span v-if="corpse.reportIn" class="tabular-nums"> dans {{ corpse.reportIn }}</span></template>
          </button>
          <button
            v-if="corpse.resurrectable"
            class="px-3 py-1 text-xs"
            :class="confirming === `resurrect:${corpse.id}` ? 'btn-primary' : 'btn-ghost'"
            :disabled="busy"
            data-test="corpse-resurrect"
            @click="confirmCorpse('resurrect', corpse.id)"
          >
            <template v-if="confirming === `resurrect:${corpse.id}`">Confirmer ?</template><template v-else><Icon name="potion" /> Ressusciter</template>
          </button>
        </li>
      </ul>
    </section>
  </div>
</template>
