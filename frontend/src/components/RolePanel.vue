<script setup lang="ts">
// What the viewer needs to play: their role and goal, where they are, and what to do now (the vote by day, the
// marks of the pack at night for a werewolf). A spectator is told so.
import { computed } from 'vue'
import type { Game, GameRole } from '../api/types'
import {
  findPlayer,
  FIRST_VOTE_DAY,
  isVoteDay,
  markCounts,
  type MarksByTarget,
  NIGHT_SPEED,
  roleColor,
  roleHasAbility,
  roleLabel,
  VOTE,
} from '../lib/game'

const props = withDefaults(
  defineProps<{ game: Game; meId?: string | null; roles?: GameRole[] | null; marks?: MarksByTarget | null }>(),
  { meId: null, roles: null, marks: null },
)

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
const mayVote = computed(() => Boolean(me.value?.alive && roleHasAbility(props.roles, me.value.role, VOTE)))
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
  const living = props.game.players.filter((p) => p.alive)
  return { voted: living.filter((p) => p.voted).length, living: living.length }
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
      <p v-else-if="me.team === 'WEREWOLF'" class="mt-1 text-sm text-slate-300">
        <template v-if="allies.length">Ta meute : {{ allies.map((p) => p.name).join(', ') }}.</template>
        <template v-else>Tu chasses seul.</template>
        Élimine les villageois sans te faire démasquer.
      </p>
      <p v-else class="mt-1 text-sm text-slate-300">
        Démasque et élimine les loups-garous.
        <template v-if="me.role === 'idiot'">Tu joues pour le village, mais tu ne peux pas voter.</template>
      </p>
      <p v-if="running && me.alive" class="mt-2 text-sm text-slate-400">Tu es sur <span class="text-slate-200">{{ me.position }}</span>.</p>
      <p v-if="running && me.alive && speedText" class="mt-1 text-sm text-slate-400" data-test="my-speed">{{ speedText }}</p>
    </section>
    <p v-else class="text-sm text-slate-400">Tu regardes cette partie en spectateur.</p>

    <!-- What to do now -->
    <section v-if="running && me?.alive && me.role === 'werewolf' && !night" class="text-sm text-slate-400" data-test="ability">
      La nuit, tu pourras marquer les joueurs qui se trouvent sur ton lieu.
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
