<script setup lang="ts">
// What the viewer needs to play: their role and goal, where they are, and what to do now (the vote by day, the
// marks of the pack at night for a werewolf, the vision of a seer, the protection of the bodyguard, the loners
// spotted by Warwick, the murders of the assassin, the resurrection of the witch, the corpses found on their place,
// to report). A spectator is told so.
import { computed, ref, watch } from 'vue'
import type { Game, GameRole } from '../api/types'
import {
  ASSASSINATE,
  canAssassinate,
  canProtect,
  canReport,
  canResurrect,
  corpsesOn,
  canSee,
  findPlayer,
  FIRST_VOTE_DAY,
  GOSSIP,
  hasAbility,
  isVoteDay,
  lonelyPlaces,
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
  todaysSight,
  VILLAGE_IDIOT,
  VOTE,
} from '../lib/game'
import { formatTime } from '../lib/log'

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

/** Who the seer may see, and the bodyguard protect, now (the same rules as the buttons of the list and the map). */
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

/** The corpses found on the viewer's place, and what they can do with each. */
const corpsesHere = computed(() => {
  if (!running.value || !me.value?.alive) return []
  return corpsesOn(props.game, me.value.position).map((corpse) => {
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

const me = computed(() => findPlayer(props.game, props.meId))
const running = computed(() => props.game.status === 'RUNNING')
const night = computed(() => props.game.phase === 'NIGHT')
const allies = computed(() =>
  me.value?.team === 'WEREWOLF' ? props.game.players.filter((p) => p.team === 'WEREWOLF' && p.id !== props.meId) : [],
)
/** A werewolf (dead or alive) follows the marks of the pack, at night. */
const seesMarks = computed(() => running.value && night.value && me.value?.team === 'WEREWOLF')
const markList = computed(() => markCounts(props.game, props.marks, props.meId))
/** Number of players the viewer marked tonight. */
const myMarks = computed(
  () => Object.values(props.marks ?? {}).filter((by) => props.meId && by.includes(props.meId)).length,
)
const mayVote = computed(() => Boolean(me.value?.alive && hasAbility(me.value, VOTE, props.roles)))
const has = (ability: string) => roleHasAbility(props.roles, me.value?.role, ability)
const nameOf = (id: string | null | undefined) => (id === props.meId ? 'toi' : (findPlayer(props.game, id)?.name ?? id ?? '?'))
const secrets = computed(() => mySecrets(props.game, props.meId))
/** Seer: the vision of today, and every vision, the latest first. */
const sightToday = computed(() => todaysSight(props.game, props.meId))
const sights = computed(() => [...secrets.value.seenRoles].reverse())
/** Bodyguard: the protection of today (it holds until dawn) and of yesterday (that player cannot be protected today). */
const protectionToday = computed(() => protectionOf(props.game, props.meId, props.game.day))
const protectionYesterday = computed(() => protectionOf(props.game, props.meId, props.game.day - 1))
/** Warwick: the loners of the night, when asked. */
const loners = computed(() => secrets.value.loners)
/** The lonely places, without Warwick's own one. */
const lonely = computed(() => lonelyPlaces(props.game, props.meId))
/** Assassin: the murders, the latest first, and whether tonight's (or the coming night's) one is still possible. */
const kills = computed(() => [...(secrets.value.kills ?? [])].reverse())
const killedTonight = computed(() => night.value && (secrets.value.kills ?? []).some((k) => k.day === props.game.day))
const killedLastNight = computed(() => (secrets.value.kills ?? []).some((k) => k.day === props.game.day - 1))
/** Witch: her one resurrection, if done. */
const revival = computed(() => secrets.value.revivals?.[0] ?? null)
const mayHunt = computed(() => Boolean(me.value?.alive && hasAbility(me.value, MARK, props.roles)))
const voteDay = computed(() => isVoteDay(props.game))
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
const myVoteName = computed(() => findPlayer(props.game, me.value?.votedFor)?.name ?? null)
/** Living players, and how many of them voted today. */
const votesToday = computed(() => {
  // The revealed idiot no longer votes: they are not waited for.
  const voters = props.game.players.filter((p) => p.alive && !p.lostAbilities?.includes(VOTE))
  return { voted: voters.filter((p) => p.voted).length, living: voters.length }
})
</script>

<template>
  <div class="space-y-5">
    <section v-if="me" data-test="my-role">
      <p class="label">Ton rôle</p>
      <p class="font-display text-2xl" :class="roleColor(me.role, me.team)">{{ roleLabel(me.role) }}</p>
      <p v-if="!me.alive" class="mt-1 text-sm text-blood-400">
        <template v-if="me.deathCause === 'LEFT'">Tu as quitté la partie : tu es mort.</template>
        <template v-else>Tu es mort.</template>
        Tu observes la suite en silence.
      </p>
      <p v-else-if="me.team === 'SOLO'" class="mt-1 text-sm text-slate-300">
        Tu joues seul, contre tout le monde : sois le dernier en vie pour gagner.
        <template v-if="has(ASSASSINATE)">
          La nuit, tu peux assassiner un joueur de ton lieu, sur-le-champ, en toute discrétion et sans laisser de
          corps : personne n'est prévenu. Jamais deux nuits de suite. Le salvateur ne protège pas de toi.
        </template>
      </p>
      <p v-else-if="me.team === 'WEREWOLF'" class="mt-1 text-sm text-slate-300">
        <template v-if="allies.length">Ta meute : {{ allies.map((p) => p.name).join(', ') }}.</template>
        <template v-else>Tu chasses seul.</template>
        Élimine les villageois sans te faire démasquer.
        <template v-if="has(SPOT_LONERS)">La nuit, ton flair te montre les lieux où un joueur est seul.</template>
      </p>
      <p v-else class="mt-1 text-sm text-slate-300">
        Démasque et élimine les loups-garous.
        <template v-if="has(VILLAGE_IDIOT) && me.roleRevealed">Le village sait que tu es l'idiot : tu ne votes plus.</template>
        <template v-else-if="has(VILLAGE_IDIOT)">
          Si le village te désigne une première fois, tu survis : tu es révélé et tu perds ton droit de vote. Une
          seconde fois, tu meurs.
        </template>
        <template v-if="has(SEE)">
          Chaque jour, tu peux sonder un joueur pour connaître son rôle<template v-if="has(GOSSIP)"> ; ce rôle est
          annoncé à tout le village, sans dire à qui il appartient</template>.
        </template>
        <template v-if="has(RESURRECT)">
          Une fois dans la partie, de jour comme de nuit, tu peux ramener à la vie, en secret, un joueur dont le corps
          gît sur ton lieu (un corps reste un jour), s'il y a encore de la place. Face à un corps, choisis : le
          ressusciter, ou le signaler pour annoncer sa mort.
        </template>
        <template v-if="has(PROTECT)">
          Chaque jour, tu peux protéger un joueur (toi compris) des loups-garous pendant la nuit qui suit, mais jamais
          le même deux jours de suite.
        </template>
      </p>
      <p v-if="running && me.alive" class="mt-2 text-sm text-slate-400">Tu es sur <span class="text-slate-200">{{ me.position }}</span>.</p>
      <p v-if="running && me.alive && speedText" class="mt-1 text-sm text-slate-400" data-test="my-speed">{{ speedText }}</p>
    </section>
    <p v-else class="text-sm text-slate-400">Tu regardes cette partie en spectateur.</p>

    <!-- What to do now -->
    <section v-if="running && mayHunt && !night" class="text-sm text-slate-400" data-test="ability">
      La nuit, tu pourras marquer les joueurs qui se trouvent sur ton lieu<template v-if="has(SPOT_LONERS)"> et
      repérer les joueurs isolés</template>.
    </section>

    <!-- Warwick -->
    <section v-if="running && night && me?.alive && has(SPOT_LONERS)" class="space-y-2 rounded-xl border border-blood-500/40 bg-blood-500/5 p-3" data-test="loners-panel">
      <h2 class="label">Flair de la nuit {{ game.day }}</h2>
      <p class="text-sm text-slate-300">
        Ton flair repère les lieux où un autre joueur se trouve seul : ils sont entourés de rouge sur la carte.
        Il se met à jour tout seul à chaque déplacement et à chaque mort.
      </p>
      <p v-if="loners" class="text-sm" data-test="loners">
        <template v-if="lonely.length">
          👤 Seul sur : <span class="text-blood-400">{{ lonely.join(', ') }}</span>
        </template>
        <span v-else class="text-slate-300">Personne n'est seul en ce moment.</span>
        <span class="text-xs text-slate-500"> · {{ formatTime(loners.at) }}</span>
      </p>
      <p v-else class="text-sm italic text-slate-400">Ton flair s'éveille…</p>
    </section>

    <!-- Seers -->
    <section v-if="running && me?.alive && has(SEE)" class="space-y-2 rounded-xl border border-indigo-400/30 bg-indigo-400/5 p-3" data-test="see-panel">
      <h2 class="label">Vision du jour {{ game.day }}</h2>
      <p v-if="sightToday" class="text-sm text-indigo-200" data-test="sight-today">
        Tu as sondé {{ nameOf(sightToday.playerId) }} : <span :class="roleColor(sightToday.role)">{{ roleLabel(sightToday.role) }}</span>.
        Prochaine vision demain.
      </p>
      <p v-else-if="night" class="text-sm text-slate-400">Tu pourras sonder un joueur demain.</p>
      <template v-else>
        <p class="text-sm text-slate-300">
          Sonde un joueur vivant, où qu'il soit : ici, depuis la liste des joueurs ou sur la carte (🔮 Sonder)<template v-if="has(GOSSIP)"> ;
          tout le village apprendra le rôle vu, sans savoir à qui il appartient</template>.
        </p>
        <form v-if="seeTargets.length" class="flex gap-2" data-test="see-form" @submit.prevent="seeChoice && emit('see', seeChoice)">
          <select v-model="seeChoice" class="input min-w-0 flex-1 py-1.5 text-sm" aria-label="Joueur à sonder">
            <option value="" disabled>Choisir un joueur…</option>
            <option v-for="p in seeTargets" :key="p.id" :value="p.id">{{ p.name }}</option>
          </select>
          <button type="submit" class="btn-ghost px-3 py-1.5 text-sm" :disabled="busy || !seeChoice">🔮 Sonder</button>
        </form>
      </template>
      <ul v-if="sights.length" class="space-y-0.5 text-sm" data-test="sights">
        <li v-for="sight in sights" :key="sight.day + sight.playerId" class="text-slate-400">
          Jour {{ sight.day }} : {{ nameOf(sight.playerId) }},
          <span :class="roleColor(sight.role)">{{ roleLabel(sight.role) }}</span>
        </li>
      </ul>
    </section>

    <!-- Bodyguard -->
    <section v-if="running && me?.alive && has(PROTECT)" class="space-y-2 rounded-xl border border-emerald-400/30 bg-emerald-400/5 p-3" data-test="protect-panel">
      <h2 class="label">Protection {{ night ? 'de la nuit' : 'du jour' }} {{ game.day }}</h2>
      <p v-if="protectionToday" class="text-sm text-emerald-200" data-test="protection-today">
        <template v-if="protectionToday.playerId === meId">Tu te protèges</template>
        <template v-else>Tu protèges {{ nameOf(protectionToday.playerId) }}</template>
        {{ night ? "jusqu'à l'aube" : 'pour la nuit qui vient' }} : si les loups le désignent, personne ne meurt.
      </p>
      <p v-else-if="night" class="text-sm text-slate-400">Personne n'est sous ta protection cette nuit.</p>
      <template v-else>
        <p class="text-sm text-slate-300">
          Protège un joueur vivant (toi compris), où qu'il soit : ici, depuis la liste des joueurs ou sur la carte
          (🛡️ Protéger).
        </p>
        <form v-if="protectTargets.length" class="flex gap-2" data-test="protect-form" @submit.prevent="protectChoice && emit('protect', protectChoice)">
          <select v-model="protectChoice" class="input min-w-0 flex-1 py-1.5 text-sm" aria-label="Joueur à protéger">
            <option value="" disabled>Choisir un joueur…</option>
            <option v-for="p in protectTargets" :key="p.id" :value="p.id">{{ p.id === meId ? `${p.name} (toi)` : p.name }}</option>
          </select>
          <button type="submit" class="btn-ghost px-3 py-1.5 text-sm" :disabled="busy || !protectChoice">🛡️ Protéger</button>
        </form>
      </template>
      <p v-if="!night && protectionYesterday && !protectionToday" class="text-xs text-slate-400" data-test="protection-yesterday">
        Hier, tu as protégé {{ nameOf(protectionYesterday.playerId) }} : pas deux jours de suite.
      </p>
    </section>

    <!-- Assassin -->
    <section v-if="running && me?.alive && has(ASSASSINATE)" class="space-y-2 rounded-xl border border-violet-400/30 bg-violet-400/5 p-3" data-test="assassin-panel">
      <h2 class="label">Assassinat{{ night ? ` de la nuit ${game.day}` : '' }}</h2>
      <p v-if="killedTonight" class="text-sm text-violet-200" data-test="killed-tonight">
        Tu as déjà tué cette nuit. Prochaine occasion dans deux nuits.
      </p>
      <p v-else-if="killedLastNight" class="text-sm text-slate-400" data-test="killed-last-night">
        Tu as tué la nuit dernière : pas deux nuits de suite.<template v-if="night"> Repos cette nuit.</template><template v-else> La nuit qui vient, tu te reposes.</template>
      </p>
      <p v-else-if="!night" class="text-sm text-slate-400">La nuit venue, tu pourras assassiner un joueur de ton lieu.</p>
      <template v-else>
        <p class="text-sm text-slate-300">
          Tue sur-le-champ un joueur de ton lieu : ici, depuis la liste des joueurs ou sur la carte (🗡️ Assassiner).
          Il ne laisse pas de corps, et personne d'autre ne l'apprend.
        </p>
        <form v-if="assassinateTargets.length" class="flex gap-2" data-test="assassinate-form" @submit.prevent="confirmAssassination">
          <select v-model="assassinateChoice" class="input min-w-0 flex-1 py-1.5 text-sm" aria-label="Joueur à assassiner">
            <option value="" disabled>Choisir un joueur…</option>
            <option v-for="p in assassinateTargets" :key="p.id" :value="p.id">{{ p.name }}</option>
          </select>
          <button type="submit" class="px-3 py-1.5 text-sm" :class="confirming === 'assassinate' ? 'btn-danger' : 'btn-ghost'" :disabled="busy || !assassinateChoice">
            {{ confirming === 'assassinate' ? 'Confirmer ?' : '🗡️ Assassiner' }}
          </button>
        </form>
        <p v-else class="text-sm italic text-slate-400">Personne d'autre sur ton lieu.</p>
      </template>
      <ul v-if="kills.length" class="space-y-0.5 text-sm" data-test="kills">
        <li v-for="kill in kills" :key="kill.day + kill.playerId" class="text-slate-400">
          Nuit {{ kill.day }} : {{ nameOf(kill.playerId) }}
        </li>
      </ul>
    </section>

    <!-- Witch -->
    <section v-if="running && me?.alive && has(RESURRECT)" class="space-y-2 rounded-xl border border-violet-400/30 bg-violet-400/5 p-3" data-test="witch-panel">
      <h2 class="label">Résurrection</h2>
      <p v-if="revival" class="text-sm text-violet-200" data-test="revival">
        Jour {{ revival.day }} : tu as ramené {{ nameOf(revival.playerId) }} à la vie. Ton pouvoir est épuisé.
      </p>
      <p v-else class="text-sm text-slate-300">
        Ramène à la vie un joueur dont le corps gît sur ton lieu : dans « Corps sur ton lieu », depuis la liste des
        joueurs, ou en cliquant sur son corps (💀) sur la carte. Une seule fois dans la partie, et seul le joueur
        ramené le saura.
      </p>
    </section>

    <!-- Corpses found here -->
    <section v-if="corpsesHere.length" class="space-y-2 rounded-xl border border-slate-400/30 bg-slate-400/5 p-3" data-test="corpses-panel">
      <h2 class="label">Corps sur ton lieu</h2>
      <p class="text-sm text-slate-300">
        Personne n'a encore signalé ces morts. Signale un corps pour annoncer la mort à tout le village (avec le rôle).
      </p>
      <ul class="space-y-1.5">
        <li v-for="corpse in corpsesHere" :key="corpse.id" class="flex items-center gap-2 text-sm" :data-corpse="corpse.id">
          <span class="min-w-0 flex-1 truncate">💀 {{ corpse.name }}</span>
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

    <section v-if="seesMarks" class="space-y-2 rounded-xl border border-blood-500/40 bg-blood-500/5 p-3" data-test="marks-panel">
      <h2 class="label">Marques de la nuit {{ game.day }}</h2>
      <p class="text-sm text-slate-300" data-test="ability">
        Marque les joueurs de ton lieu (chacun une fois), depuis la carte ou la liste des joueurs. À l'aube, le joueur
        marqué par le plus de loups est dévoré ; en cas d'égalité, le sort tranche. Une marque reste même si la cible
        change de lieu, et ne peut pas être retirée.
      </p>
      <ul v-if="markList.length" class="space-y-0.5 text-sm" data-test="marks">
        <li v-for="entry in markList" :key="entry.id">
          <span class="text-blood-400">{{ entry.name }}</span>
          <span class="text-slate-400"> : {{ entry.by.length }} marque{{ entry.by.length > 1 ? 's' : '' }} ({{ entry.by.join(', ') }})</span>
        </li>
      </ul>
      <p v-else class="text-sm text-slate-400">{{ marks ? "Personne n'est marqué pour l'instant." : 'Chargement des marques…' }}</p>
      <p v-if="me?.alive && myMarks" class="text-xs text-slate-400">Tu as marqué {{ myMarks }} joueur{{ myMarks > 1 ? 's' : '' }}.</p>
    </section>

    <section v-if="running && !night && !voteDay" class="space-y-2 rounded-xl border border-moon-400/30 bg-moon-400/5 p-3" data-test="no-vote-panel">
      <h2 class="label">Jour {{ game.day }} : pas de vote</h2>
      <p class="text-sm text-slate-300">
        Le village fait connaissance : pas de vote le premier jour. Les votes commencent au jour {{ FIRST_VOTE_DAY }}.
      </p>
    </section>

    <section v-if="running && voteDay" class="space-y-2 rounded-xl border border-moon-400/30 bg-moon-400/5 p-3" data-test="vote-panel">
      <h2 class="label">Vote du jour {{ game.day }}</h2>
      <p class="text-sm text-slate-300">
        Le joueur le plus voté est éliminé au crépuscule ; en cas d'égalité, personne. Les votes restent secrets
        jusque-là.
      </p>
      <p class="text-sm text-slate-400" data-test="vote-progress">{{ votesToday.voted }} / {{ votesToday.living }} ont voté.</p>
      <p v-if="mayVote" class="text-sm" :class="myVoteName ? 'text-moon-300' : 'text-slate-300'" data-test="my-vote-status">
        <template v-if="myVoteName">Tu as voté contre {{ myVoteName }}. Tu peux encore changer d'avis.</template>
        <template v-else>Vote depuis la liste des joueurs, ou en passant sur un joueur de ton lieu sur la carte.</template>
      </p>
    </section>
  </div>
</template>
